/*

    Copyright 2018-2026 Accenture Technology

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

package org.platformlambda.redis;

import io.lettuce.core.RedisConnectionException;
import io.lettuce.core.api.StatefulConnection;
import io.lettuce.core.cluster.api.async.RedisClusterAsyncCommands;
import io.lettuce.core.cluster.api.sync.RedisClusterCommands;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The shared, multiplexed command connection of both topologies - <b>reset after a command timeout, and
 * after a {@code READONLY} reply</b>.
 * <p>
 * Lettuce reconnects a dropped connection on its own exponential backoff, capped at 30 seconds. After an
 * outage longer than that cap, a pod could serve up to ~30 s of command timeouts while {@code redis.health}
 * - which probes on a fresh connection - was already green (distributed-cache interop, Finding 4,
 * 2026-09-20). Maintainer ruling (2026-09-21): reset the shared connection when a command times out, so
 * recovery is bounded by the command timeout ({@code redis.timeout.ms}) instead of the reconnect backoff.
 * <p>
 * <b>The rule.</b> A timeout on a connection that is <em>not open</em> (Lettuce is between reconnect
 * attempts) resets it at once. A timeout on an <em>open</em> connection - a slow or hung server - resets it
 * on the {@value #OPEN_CONNECTION_TIMEOUTS_BEFORE_RESET}nd consecutive timeout, so one slow command on a
 * healthy connection does not drop every command in flight; a reply clears the count. A reset closes the old
 * connection (Lettuce stops its own reconnect attempts) and the <em>next</em> command opens a new one. While
 * Redis is still down that connect fails fast - {@code 503 Redis unavailable} from {@link RedisFailure} - a
 * more honest answer than waiting out another timeout; a connect attempt that just failed is not repeated
 * for {@value #CONNECT_RETRY_HOLD_MS} ms, so a burst of callers does not become a connect storm.
 * <p>
 * <b>The second rule: a {@code READONLY} reply.</b> A regular Redis with replicas fails over by promoting a
 * replica, and a managed service then moves its primary endpoint to it. Where the old primary stays up as a
 * replica and this connection stays open - a planned failover, a role swap - every write on it is refused
 * with {@code READONLY}, for as long as the connection lives; nothing times out, so the first rule never
 * applies (live probe of 2026-12-18: 30 of 30 writes refused over 15 s). So a {@code READONLY} reply resets
 * the connection too, and the blocking facade sends the refused command once more on the new connection,
 * which is opened through the endpoint and so reaches the new primary. The server refused the command before
 * running it, so nothing was written and sending it again cannot apply it twice. A connection that is
 * younger than {@value #READ_ONLY_RESET_HOLD_MS} ms is kept: its endpoint still leads to the read-only
 * server, and one reconnect per window is enough until the endpoint has moved. On the asynchronous facade
 * the reply resets the connection and the caller sees the refusal, since a pipelined batch is the caller's
 * to send again.
 * <p>
 * Consumers capture {@link #commands()} / {@link #async()} once at construction. Both are stable facades that
 * resolve the live connection per call, so a captured {@code RedisClusterCommands} keeps working across
 * resets. The blocking facade sees its own timeouts; a caller that awaits pipelined futures itself (the
 * cache's {@code MPUT}) reports one through {@link #onCommandTimeout()}, and the same rule applies.
 */
abstract class ResettableRedisBackend<V, C extends StatefulConnection<String, V>> implements RedisBackend<V> {
    private static final Logger log = LoggerFactory.getLogger(ResettableRedisBackend.class);
    /** A timeout on an OPEN connection resets it on this many consecutive timeouts. */
    static final int OPEN_CONNECTION_TIMEOUTS_BEFORE_RESET = 2;
    /** A failed connect attempt is not repeated within this window; callers get the recent failure. */
    static final long CONNECT_RETRY_HOLD_MS = 250;
    private static final long CONNECT_RETRY_HOLD_NANOS = TimeUnit.MILLISECONDS.toNanos(CONNECT_RETRY_HOLD_MS);
    /** A connection younger than this is not reset by a READONLY reply: its endpoint has not moved yet. */
    static final long READ_ONLY_RESET_HOLD_MS = 1000;
    private static final long READ_ONLY_RESET_HOLD_NANOS = TimeUnit.MILLISECONDS.toNanos(READ_ONLY_RESET_HOLD_MS);

    /** One connection, its consecutive-timeout count and when it was opened - replaced as a unit on reset. */
    private record Slot<C>(C connection, AtomicInteger timeouts, long openedAt) {
        Slot(C connection) {
            this(connection, new AtomicInteger(), System.nanoTime());
        }
    }

    private final Supplier<C> opener;
    private final Function<C, RedisClusterCommands<String, V>> syncApi;
    private final Function<C, RedisClusterAsyncCommands<String, V>> asyncApi;
    private final AtomicReference<Slot<C>> slot = new AtomicReference<>();
    private final AtomicInteger resets = new AtomicInteger();
    // a ReentrantLock, not 'synchronized': a virtual thread blocking in a synchronized block pins its carrier
    // on Java 21 (JEP 491 lifts that in JDK 24+), and a connect can block briefly
    private final ReentrantLock lock = new ReentrantLock();
    private final RedisClusterCommands<String, V> sync;
    private final RedisClusterAsyncCommands<String, V> async;
    private final AtomicReference<RuntimeException> lastConnectFailure = new AtomicReference<>();
    private volatile long lastConnectAttempt;
    private volatile boolean closed;

    /**
     * @param opener   opens a new command connection (the first one is opened here, eagerly, so construction
     *                 still fails fast when Redis is unreachable)
     * @param syncApi  the connection's blocking command API
     * @param asyncApi the connection's asynchronous command API
     */
    @SuppressWarnings("unchecked")
    protected ResettableRedisBackend(Supplier<C> opener,
                                     Function<C, RedisClusterCommands<String, V>> syncApi,
                                     Function<C, RedisClusterAsyncCommands<String, V>> asyncApi) {
        this.opener = opener;
        this.syncApi = syncApi;
        this.asyncApi = asyncApi;
        this.slot.set(new Slot<>(opener.get()));
        ClassLoader loader = getClass().getClassLoader();
        this.sync = (RedisClusterCommands<String, V>) Proxy.newProxyInstance(loader,
                new Class<?>[] {RedisClusterCommands.class},
                (proxy, method, args) -> invoke(proxy, method, args, true));
        this.async = (RedisClusterAsyncCommands<String, V>) Proxy.newProxyInstance(loader,
                new Class<?>[] {RedisClusterAsyncCommands.class},
                (proxy, method, args) -> invoke(proxy, method, args, false));
    }

    @Override
    public RedisClusterCommands<String, V> commands() {
        return sync;
    }

    @Override
    public RedisClusterAsyncCommands<String, V> async() {
        return async;
    }

    @Override
    public void onCommandTimeout() {
        Slot<C> current = slot.get();
        if (current != null) {
            timedOut(current);
        }
    }

    /** @return how many times the shared connection has been reset (diagnostics and tests). */
    public int resets() {
        return resets.get();
    }

    /** @return {@code true} while the shared connection is open (channel active). */
    @SuppressWarnings("resource")   // the connection is long-lived and owned by its slot; reset and close() release it
    public boolean connected() {
        Slot<C> current = slot.get();
        return current != null && current.connection().isOpen();
    }

    @Override
    public void close() {
        closed = true;
        Slot<C> current = slot.getAndSet(null);
        if (current != null) {
            current.connection().close();
        }
    }

    private Object invoke(Object proxy, Method method, Object[] args, boolean blocking) {
        if (method.getDeclaringClass() == Object.class) {
            return switch (method.getName()) {
                case "toString" -> (blocking ? "sync" : "async") + " command facade of " + this;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
            };
        }
        Slot<C> current = current();
        try {
            return send(current, method, args, blocking);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (blocking && RedisFailure.isReadOnly(cause) && readOnly(current)) {
                // the server refused the command before running it, so nothing was written: it is sent once
                // more, on a new connection that is opened through the endpoint
                return sendAgain(method, args);
            }
            if (blocking && RedisFailure.isTimeout(cause)) {
                timedOut(current);
            }
            throw rethrow(cause);
        }
    }

    /** Send one command on a connection; a reply on the blocking facade restarts its timeout count. */
    private Object send(Slot<C> current, Method method, Object[] args, boolean blocking)
            throws InvocationTargetException {
        Object target = blocking ? syncApi.apply(current.connection()) : asyncApi.apply(current.connection());
        try {
            Object result = method.invoke(target, args);
            if (blocking) {
                // a reply arrived: the connection is answering, so the consecutive-timeout count restarts
                current.timeouts().set(0);
            } else if (result instanceof CompletionStage<?> reply) {
                // an asynchronous reply is the caller's to await: a READONLY among them still resets the
                // connection, so that the next command is sent to the new primary
                reply.whenComplete((value, failure) -> {
                    if (failure != null && RedisFailure.isReadOnly(failure)) {
                        readOnly(current);
                    }
                });
            }
            return result;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Unable to invoke " + method.getName(), e);
        }
    }

    /** The one further attempt after a READONLY reply, on the connection that the reset made room for. */
    private Object sendAgain(Method method, Object[] args) {
        Slot<C> fresh = current();
        try {
            return send(fresh, method, args, true);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (RedisFailure.isTimeout(cause)) {
                timedOut(fresh);
            }
            throw rethrow(cause);
        }
    }

    /**
     * Rethrow the command's own exception unchanged - the facade is transparent, so a Lettuce timeout reaches
     * the caller as the {@code RedisCommandTimeoutException} it was, never wrapped. (Lettuce's command APIs
     * throw unchecked exceptions only; the type parameter lets the compiler accept the rethrow as such.)
     */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException rethrow(Throwable failure) throws T {
        throw (T) failure;
    }

    /** The live connection - opened on demand after a reset; double-checked under the lock. */
    private Slot<C> current() {
        Slot<C> current = slot.get();
        if (current != null) {
            return current;
        }
        lock.lock();
        try {
            current = slot.get();
            if (current != null) {
                return current;
            }
            if (closed) {
                throw new RedisConnectionException("Redis backend is closed");
            }
            RuntimeException recent = lastConnectFailure.get();
            if (recent != null && System.nanoTime() - lastConnectAttempt < CONNECT_RETRY_HOLD_NANOS) {
                // hold back a connect storm: one attempt per hold window, the others share its outcome
                throw new RedisConnectionException(recent.getMessage(), recent);
            }
            lastConnectAttempt = System.nanoTime();
            try {
                current = new Slot<>(opener.get());
            } catch (RuntimeException e) {
                lastConnectFailure.set(e);
                throw e;
            }
            lastConnectFailure.set(null);
            slot.set(current);
            log.info("Redis connection re-established after reset #{}", resets.get());
            return current;
        } finally {
            lock.unlock();
        }
    }

    /**
     * The server of this connection answered {@code READONLY}: it has become a read-only replica.
     *
     * @return {@code true} when the connection is no longer the live one - reset here, or by another caller
     *         that met the same reply - so that a command sent now goes out on a new connection;
     *         {@code false} when the connection is too young to reset and stays
     */
    @SuppressWarnings("resource")   // the refused connection is released right here on reset
    private boolean readOnly(Slot<C> failed) {
        if (System.nanoTime() - failed.openedAt() < READ_ONLY_RESET_HOLD_NANOS) {
            // a connection just opened that is refused already leads to the same read-only server: the
            // endpoint has not moved yet. Keeping it costs one reconnect per window, not one per command
            return false;
        }
        // one reset per connection instance, however many callers were refused on it concurrently
        if (slot.compareAndSet(failed, null)) {
            resets.incrementAndGet();
            log.warn("Redis connection reset after a READONLY reply - its server is now a read-only replica; "
                    + "the next command reconnects through the endpoint");
            try {
                failed.connection().close();
            } catch (RuntimeException e) {
                log.debug("Ignorable error while closing the read-only Redis connection - {}", e.getMessage());
            }
        }
        return true;
    }

    @SuppressWarnings("resource")   // the timed-out connection is released right here on reset
    private void timedOut(Slot<C> failed) {
        boolean open = failed.connection().isOpen();
        int count = failed.timeouts().incrementAndGet();
        if (open && count < OPEN_CONNECTION_TIMEOUTS_BEFORE_RESET) {
            log.warn("Redis command timed out on an open connection ({} of {}) - connection kept",
                    count, OPEN_CONNECTION_TIMEOUTS_BEFORE_RESET);
            return;
        }
        // one reset per connection instance, however many callers timed out on it concurrently
        if (slot.compareAndSet(failed, null)) {
            resets.incrementAndGet();
            log.warn("Redis connection reset after a command timeout ({}) - the next command reconnects",
                    open ? count + " consecutive timeouts on an open connection" : "connection not open");
            try {
                failed.connection().close();
            } catch (RuntimeException e) {
                log.debug("Ignorable error while closing the timed-out Redis connection - {}", e.getMessage());
            }
        }
    }
}
