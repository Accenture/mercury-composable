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

package org.platformlambda.graph.deploy.redis;

import com.accenture.minigraph.start.DeploymentStore;
import io.lettuce.core.RedisChannelHandler;
import io.lettuce.core.RedisConnectionStateListener;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import org.platformlambda.core.serializers.SimpleMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An instance's subscription to the changes of the deployment store (RFC-0021).
 * <p>
 * It subscribes until it is subscribed: a Redis that is not there at the start is tried again with a delay
 * that doubles up to half a minute, and a connection that drops later is re-established by the Redis client,
 * which subscribes again. Whenever the subscription is established - by either of the two - the instance
 * reconciles: it subscribes first and reads the store second, so a change between the two is not lost. An
 * event is confirmed against the store by the engine before anything moves.
 * <p>
 * The callbacks of the Redis client run on its event loop, so nothing is done there: a reconcile and each
 * event are handed to one worker thread, which keeps them in the order they arrived.
 */
final class DeploymentSubscriber implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(DeploymentSubscriber.class);
    private static final long FIRST_DELAY_MS = 1000;
    private static final long LONGEST_DELAY_MS = 30000;
    private static final String NOT_STARTED = "the subscription is not started";
    private static final String CLOSED = "the subscription is closed";

    /**
     * What the instance knows of its subscription, held as one value: a reader sees the parts together, so
     * an instance that is not subscribed or not reconciled always has its reason.
     *
     * @param subscription the count of the subscriptions so far - a reconcile that was started for an earlier
     *                     one changes nothing when it ends
     * @param subscribed true while the channel is subscribed on a live connection
     * @param reconciled true once the reconcile that follows this subscription has finished
     * @param problem why the instance is not subscribed or not reconciled, null exactly when it is both
     */
    private record State(long subscription, boolean subscribed, boolean reconciled, String problem) {
        /**
         * @return true while the given subscription is the one that is established
         */
        boolean isLive(long given) {
            return subscribed && subscription == given;
        }
    }

    /**
     * What the subscriber drives: the engine, or a test's recorder.
     */
    interface Target {
        /**
         * The subscription is established: load what the store holds.
         *
         * @throws DeploymentStore.Unavailable when the store cannot be read - the subscriber tries again
         */
        void reconcile() throws DeploymentStore.Unavailable;

        /**
         * @param op add, update, delete or sync
         * @param set the set, for every operation but sync
         * @param origin the instance that published the event
         */
        void event(String op, String set, String origin);
    }

    private final RedisDeploymentStore store;
    private final Target target;
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(Thread.ofVirtual().name("graph-deploy-events").factory());
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicReference<State> state = new AtomicReference<>(new State(0, false, false, NOT_STARTED));
    private final AtomicReference<StatefulRedisPubSubConnection<String, byte[]>> connection = new AtomicReference<>();

    DeploymentSubscriber(RedisDeploymentStore store, Target target) {
        this.store = store;
        this.target = target;
    }

    /**
     * Subscribe on a thread of its own, so an application starts whether or not Redis is there.
     */
    void start() {
        Thread.ofVirtual().name("graph-deploy-subscribe").start(this::subscribeUntilSubscribed);
    }

    /**
     * @return true while the channel is subscribed on a live connection
     */
    boolean isSubscribed() {
        return state.get().subscribed();
    }

    /**
     * @return true once the reconcile that follows the latest subscription has finished
     */
    boolean isReconciled() {
        return state.get().reconciled();
    }

    /**
     * The one read that says whether the instance is healthy: the answer and its reason are one value.
     *
     * @return why the instance is not subscribed or not reconciled, or null when it is both
     */
    String problem() {
        return state.get().problem();
    }

    private void subscribeUntilSubscribed() {
        long delay = FIRST_DELAY_MS;
        boolean reported = false;
        while (!closed.get()) {
            try {
                var pubsub = store.openPubSub();
                pubsub.addListener(new Events());
                pubsub.addListener(new Liveness());
                connection.set(pubsub);
                pubsub.sync().subscribe(store.channel());
                return;
            } catch (RuntimeException e) {
                var reason = store.reasonOf(e);
                lost(reason);
                if (!reported) {
                    reported = true;
                    log.warn("Deployment store {} cannot be reached - {}. This instance serves what it has and"
                            + " tries again until it is subscribed", store.describe(), reason);
                }
                closeConnection();
                pause(delay);
                delay = Math.min(delay * 2, LONGEST_DELAY_MS);
            }
        }
    }

    /**
     * @param subscription the subscription that this reconcile follows
     */
    private void reconcile(long subscription) {
        long delay = FIRST_DELAY_MS;
        while (!closed.get() && state.get().isLive(subscription)) {
            try {
                target.reconcile();
                found(subscription, true, null);
                return;
            } catch (DeploymentStore.Unavailable e) {
                found(subscription, false,
                        "subscribed to " + store.describe() + " and not reconciled - " + e.getMessage());
                log.warn("Deployment store {} is subscribed and cannot be read - {}; trying again",
                        store.describe(), e.getMessage());
                pause(delay);
                delay = Math.min(delay * 2, LONGEST_DELAY_MS);
            }
        }
    }

    /**
     * What a reconcile found, kept only while the subscription that it follows is the live one: a reconcile
     * that ends after its subscription was lost, or after a later one was established, changes nothing.
     */
    private void found(long subscription, boolean reconciled, String problem) {
        state.updateAndGet(now -> now.isLive(subscription)
                ? new State(subscription, true, reconciled, problem) : now);
    }

    private void handle(byte[] message) {
        try {
            var event = SimpleMapper.getInstance().getMapper()
                    .readValue(new String(message, StandardCharsets.UTF_8), Map.class);
            var op = event.get("op");
            var set = event.get("set");
            var origin = event.get("origin");
            target.event(op == null? null : String.valueOf(op), set == null? null : String.valueOf(set),
                    origin == null? "" : String.valueOf(origin));
        } catch (RuntimeException e) {
            log.warn("Deployment event ignored - it is not an event of {}: {}", store.describe(),
                    store.reasonOf(e));
        }
    }

    private void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            closed.set(true);
        }
    }

    /**
     * Leave the channel and join it again: what a connection that drops and returns does, at a test's command.
     *
     * @param join true to subscribe, false to unsubscribe
     */
    void resubscribe(boolean join) {
        var pubsub = connection.get();
        if (pubsub != null) {
            if (join) {
                pubsub.sync().subscribe(store.channel());
            } else {
                pubsub.sync().unsubscribe(store.channel());
            }
        }
    }

    private void closeConnection() {
        var pubsub = connection.getAndSet(null);
        if (pubsub != null) {
            pubsub.close();
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            lost(CLOSED);
            closeConnection();
            worker.shutdownNow();
        }
    }

    private final class Events extends RedisPubSubAdapter<String, byte[]> {
        @Override
        public void subscribed(String channel, long count) {
            // the first subscription, and each one the Redis client makes again after its own reconnection
            long subscription = state.updateAndGet(now -> new State(now.subscription() + 1, true, false,
                    "subscribed to " + store.describe() + ", and the reconcile that follows is not finished"))
                    .subscription();
            log.info("Subscribed to {} - reconciling", channel);
            worker.execute(() -> reconcile(subscription));
        }

        @Override
        public void unsubscribed(String channel, long count) {
            lost("left the channel");
        }

        @Override
        public void message(String channel, byte[] message) {
            worker.execute(() -> handle(message));
        }
    }

    private final class Liveness implements RedisConnectionStateListener {
        @Override
        public void onRedisConnected(RedisChannelHandler<?, ?> handler, SocketAddress address) {
            // subscribed() follows when the client has subscribed again
        }

        @Override
        public void onRedisDisconnected(RedisChannelHandler<?, ?> handler) {
            if (!closed.get()) {
                lost("the connection dropped");
                log.warn("Subscription to {} dropped - this instance serves what it has; the Redis client"
                        + " reconnects, and a reconcile follows", store.describe());
            }
        }

        @Override
        public void onRedisExceptionCaught(RedisChannelHandler<?, ?> handler, Throwable cause) {
            // a connection error is followed by a disconnect, which is what is reported
        }
    }

    private void lost(String how) {
        state.updateAndGet(now -> new State(now.subscription(), false, false,
                "not subscribed to " + store.describe() + " - " + how));
    }
}
