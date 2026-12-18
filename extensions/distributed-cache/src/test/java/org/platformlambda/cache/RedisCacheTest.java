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

package org.platformlambda.cache;

import io.lettuce.core.cluster.api.sync.RedisClusterCommands;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisCommandTimeoutException;
import io.lettuce.core.RedisConnectionException;
import io.lettuce.core.cluster.api.async.RedisClusterAsyncCommands;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import org.platformlambda.core.exception.AppException;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.redis.RedisBackend;
import org.platformlambda.redis.StandaloneRedisBackend;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@code v1.cache.redis} function contract: action dispatch, the header/body shapes per action, opaque
 * byte[] values (with the String convenience), TTL-header handling, and the error cases. The store is a real
 * one over an embedded Redis, injected through the function's test seam.
 */
class RedisCacheTest extends RedisTestBase {

    private static final long DEFAULT_TTL = 60;
    private static final long TIMEOUT_MS = 2000;
    private static final int INSTANCE = 1;

    private static RedisBackend<byte[]> backend;
    private static RedisClusterCommands<String, byte[]> raw;
    private static RedisCache function;

    @BeforeAll
    static void connect() {
        backend = new StandaloneRedisBackend<>(redisClient, CacheRuntime.CODEC, false);
        raw = backend.commands();
        RedisCacheStore store = new RedisCacheStore(backend, "", DEFAULT_TTL, TIMEOUT_MS);
        function = new RedisCache(() -> store);
    }

    @AfterAll
    static void disconnect() {
        if (backend != null) {
            backend.close();
        }
    }

    @BeforeEach
    void flush() {
        raw.flushall();
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, String> headers(String... kv) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put(kv[i], kv[i + 1]);
        }
        return map;
    }

    @Test
    void putReturnsTrueAndGetRoundTrips() {
        assertEquals(Boolean.TRUE,
                function.handleEvent(headers("action", "PUT", "key", "k1"), bytes("hi"), INSTANCE));
        assertArrayEquals(bytes("hi"),
                (byte[]) function.handleEvent(headers("action", "GET", "key", "k1"), null, INSTANCE));
    }

    @Test
    void actionIsCaseInsensitive() {
        function.handleEvent(headers("action", "put", "key", "k1"), bytes("v"), INSTANCE);
        assertArrayEquals(bytes("v"),
                (byte[]) function.handleEvent(headers("action", "get", "key", "k1"), null, INSTANCE));
    }

    @Test
    void getMissReturnsNull() {
        assertNull(function.handleEvent(headers("action", "GET", "key", "absent"), null, INSTANCE));
    }

    @Test
    void aStringBodyIsStoredAsUtf8Bytes() {
        function.handleEvent(headers("action", "PUT", "key", "k1"), "text-value", INSTANCE);
        assertArrayEquals(bytes("text-value"),
                (byte[]) function.handleEvent(headers("action", "GET", "key", "k1"), null, INSTANCE));
    }

    @Test
    void ttlHeaderIsHonoured() {
        function.handleEvent(headers("action", "PUT", "key", "k1", "ttl", "30s"), bytes("v"), INSTANCE);
        long ttl = raw.ttl("k1");
        assertTrue(ttl > 0 && ttl <= 30, "the 30s ttl header must bound the key's TTL, got " + ttl);
    }

    @Test
    void deleteReturnsCount() {
        function.handleEvent(headers("action", "PUT", "key", "k1"), bytes("v"), INSTANCE);
        assertEquals(1L, function.handleEvent(headers("action", "DELETE", "key", "k1"), null, INSTANCE));
    }

    @Test
    void putIfNotPresentReturnsBoolean() {
        assertEquals(Boolean.TRUE,
                function.handleEvent(headers("action", "PUT_IF_NOT_PRESENT", "key", "k1"), bytes("a"), INSTANCE));
        assertEquals(Boolean.FALSE,
                function.handleEvent(headers("action", "PUT_IF_NOT_PRESENT", "key", "k1"), bytes("b"), INSTANCE));
    }

    @Test
    @SuppressWarnings("unchecked")
    void mgetReturnsAMapOfPresentKeys() {
        function.handleEvent(headers("action", "PUT", "key", "a"), bytes("1"), INSTANCE);
        function.handleEvent(headers("action", "PUT", "key", "c"), bytes("3"), INSTANCE);
        Object result = function.handleEvent(headers("action", "MGET"), List.of("a", "b", "c"), INSTANCE);
        assertInstanceOf(Map.class, result);
        Map<String, byte[]> found = (Map<String, byte[]>) result;
        assertEquals(2, found.size());
        assertArrayEquals(bytes("1"), found.get("a"));
        assertFalse(found.containsKey("b"));
    }

    @Test
    void mputWritesEveryEntryThenReadsBack() {
        Map<String, byte[]> entries = Map.of("a", bytes("1"), "b", bytes("2"));
        assertEquals(Boolean.TRUE, function.handleEvent(headers("action", "MPUT"), entries, INSTANCE));
        assertArrayEquals(bytes("1"),
                (byte[]) function.handleEvent(headers("action", "GET", "key", "a"), null, INSTANCE));
        assertArrayEquals(bytes("2"),
                (byte[]) function.handleEvent(headers("action", "GET", "key", "b"), null, INSTANCE));
    }

    @Test
    void listPushPopLen() {
        assertEquals(1L, function.handleEvent(headers("action", "LIST_PUSH", "key", "q"), bytes("first"), INSTANCE));
        assertEquals(2L, function.handleEvent(headers("action", "LIST_PUSH", "key", "q"), bytes("second"), INSTANCE));
        assertEquals(2L, function.handleEvent(headers("action", "LIST_LEN", "key", "q"), null, INSTANCE));
        assertArrayEquals(bytes("first"),
                (byte[]) function.handleEvent(headers("action", "LIST_POP", "key", "q"), null, INSTANCE));
    }

    @Test
    void missingActionIsRejected() {
        Map<String, String> noAction = headers("key", "k1");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> function.handleEvent(noAction, null, INSTANCE));
        assertTrue(error.getMessage().contains("action"));
    }

    @Test
    void unsupportedActionIsRejected() {
        Map<String, String> unsupported = headers("action", "INCR", "key", "k1");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> function.handleEvent(unsupported, null, INSTANCE));
        assertTrue(error.getMessage().contains("INCR"));
    }

    @Test
    void putWithoutAValueIsRejected() {
        Map<String, String> put = headers("action", "PUT", "key", "k1");
        assertThrows(IllegalArgumentException.class,
                () -> function.handleEvent(put, null, INSTANCE));
    }

    @Test
    void mgetWithoutAListBodyIsRejected() {
        Map<String, String> mget = headers("action", "MGET");
        assertThrows(IllegalArgumentException.class,
                () -> function.handleEvent(mget, "not-a-list", INSTANCE));
    }

    /**
     * Redis client failures are classified for the caller (Java/Rust interop drive, 2026-09-20): a command
     * timeout is a 408 with Lettuce's message, an unreachable Redis a 503 "Redis unavailable - ...", and a
     * genuine command error from the server stays unclassified (the platform's default mapping applies).
     */
    @Test
    void aPipelineTimeoutIsA408AndIsReportedToTheBackend() {
        // MPUT awaits its pipelined futures itself, so the connection facade cannot see that timeout: the
        // store reports it (the connection-reset rule applies) and throws the same 408 as a blocking timeout
        java.util.concurrent.atomic.AtomicInteger reports = new java.util.concurrent.atomic.AtomicInteger();
        RedisCache slowPipeline =
                new RedisCache(() -> new RedisCacheStore(pendingBackend(reports), "", DEFAULT_TTL, 50));
        Map<String, Object> entries = new HashMap<>();
        entries.put("a", "1".getBytes(StandardCharsets.UTF_8));
        entries.put("b", "2".getBytes(StandardCharsets.UTF_8));
        Map<String, String> mput = Map.of("action", "MPUT");
        AppException timeout = assertThrows(AppException.class,
                () -> slowPipeline.handleEvent(mput, entries, INSTANCE));
        assertEquals(408, timeout.getStatus());
        assertEquals("MPUT timed out after 50ms for 2 entries", timeout.getMessage());
        assertEquals(1, reports.get(), "the store reported the pipeline timeout to the backend once");
    }

    @Test
    void aWriteRefusedByAReadOnlyReplicaIsA503() {
        // a failover that swaps the roles leaves a connection open on the old primary, now a read-only
        // replica: until the endpoint has moved, a write is refused with READONLY - a 503 for the caller,
        // as for a Redis that cannot be reached, for a single PUT, for a pipelined MPUT and for a list push,
        // which is a script: the embedded server is older than Redis 7 and wraps a script's refusal in the
        // script's error
        Map<String, Object> entries = new HashMap<>();
        entries.put("a", "1".getBytes(StandardCharsets.UTF_8));
        entries.put("b", "2".getBytes(StandardCharsets.UTF_8));
        Map<String, String> put = headers("action", "PUT", "key", "k1");
        Map<String, String> mput = Map.of("action", "MPUT");
        try (var control = redisClient.connect()) {
            // the embedded server as the replica of a primary that does not answer: read-only at once
            control.sync().replicaof("127.0.0.1", 1);
            try {
                AppException single = assertThrows(AppException.class,
                        () -> function.handleEvent(put, bytes("v"), INSTANCE));
                assertEquals(503, single.getStatus());
                assertTrue(single.getMessage().startsWith("Redis unavailable - READONLY"), single.getMessage());
                AppException pipelined = assertThrows(AppException.class,
                        () -> function.handleEvent(mput, entries, INSTANCE));
                assertEquals(503, pipelined.getStatus());
                assertTrue(pipelined.getMessage().startsWith("Redis unavailable - READONLY"),
                        pipelined.getMessage());
                AppException scripted = assertThrows(AppException.class,
                        () -> function.handleEvent(headers("action", "LIST_PUSH", "key", "q"), bytes("first"),
                                INSTANCE));
                assertEquals(503, scripted.getStatus());
                assertEquals("Redis unavailable - READONLY You can't write against a read only replica.",
                        scripted.getMessage());
            } finally {
                control.sync().replicaofNoOne();
            }
        }
        // the server is a primary again: the same calls are accepted
        assertEquals(Boolean.TRUE, function.handleEvent(put, bytes("v"), INSTANCE));
        function.handleEvent(mput, entries, INSTANCE);
        assertArrayEquals(bytes("v"),
                (byte[]) function.handleEvent(headers("action", "GET", "key", "k1"), null, INSTANCE));
        assertEquals(1L, function.handleEvent(headers("action", "LIST_PUSH", "key", "q"), bytes("first"),
                INSTANCE));
    }

    @Test
    void redisFailuresAreClassifiedForTheCaller() {
        RedisCache down = new RedisCache(() -> {
            throw new RedisConnectionException("Unable to connect to 127.0.0.1:1");
        });
        Map<String, String> getK1 = headers("action", "GET", "key", "k1");
        AppException unavailable = assertThrows(AppException.class,
                () -> down.handleEvent(getK1, null, INSTANCE));
        assertEquals(503, unavailable.getStatus());
        assertEquals("Redis unavailable - Unable to connect to 127.0.0.1:1", unavailable.getMessage());
        RedisCache slow = new RedisCache(() -> new RedisCacheStore(
                failingBackend(new RedisCommandTimeoutException("Command timed out after 1 second(s)")),
                "", DEFAULT_TTL, TIMEOUT_MS));
        AppException timeout = assertThrows(AppException.class,
                () -> slow.handleEvent(getK1, null, INSTANCE));
        assertEquals(408, timeout.getStatus());
        assertEquals("Command timed out after 1 second(s)", timeout.getMessage());
        RedisCache wrongType = new RedisCache(() -> new RedisCacheStore(
                failingBackend(new RedisCommandExecutionException(
                        "WRONGTYPE Operation against a key holding the wrong kind of value")),
                "", DEFAULT_TTL, TIMEOUT_MS));
        assertThrows(RedisCommandExecutionException.class,
                () -> wrongType.handleEvent(getK1, null, INSTANCE));
    }

    /**
     * A backend whose async pipeline never answers - the MPUT await times out - and which counts the
     * timeout reports it receives through {@link RedisBackend#onCommandTimeout()}.
     */
    @SuppressWarnings("unchecked")
    private static RedisBackend<byte[]> pendingBackend(java.util.concurrent.atomic.AtomicInteger reports) {
        io.lettuce.core.RedisFuture<Object> never = (io.lettuce.core.RedisFuture<Object>) Proxy.newProxyInstance(
                RedisCacheTest.class.getClassLoader(), new Class<?>[] {io.lettuce.core.RedisFuture.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "await", "isDone", "isCancelled", "isCompletedExceptionally" -> false;
                    // LettuceFutures.awaitAll calls get(timeout, unit) per future and reads a TimeoutException
                    // as "not completed in time"
                    case "get" -> throw new java.util.concurrent.TimeoutException("never completes");
                    case "getError" -> null;
                    case "toString" -> "never-completing RedisFuture";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        // every async command answers the never-completing future - the Object methods answer for the proxy itself
        var async = (RedisClusterAsyncCommands<String, byte[]>) Proxy.newProxyInstance(
                RedisCacheTest.class.getClassLoader(), new Class<?>[] {RedisClusterAsyncCommands.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "toString" -> "never-answering RedisClusterAsyncCommands";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> never;
                });
        // the store captures commands() at construction, so hand out a facade that fails only when used
        RedisClusterCommands<String, byte[]> unused = (RedisClusterCommands<String, byte[]>) Proxy.newProxyInstance(
                RedisCacheTest.class.getClassLoader(), new Class<?>[] {RedisClusterCommands.class},
                (proxy, method, args) -> {
                    throw new UnsupportedOperationException("blocking commands are not used by MPUT");
                });
        return new RedisBackend<>() {
            @Override
            public RedisClusterCommands<String, byte[]> commands() {
                return unused;
            }

            @Override
            public RedisClusterAsyncCommands<String, byte[]> async() {
                return async;
            }

            @Override
            public StatefulRedisPubSubConnection<String, byte[]> openPubSub() {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean cluster() {
                return false;
            }

            @Override
            public void onCommandTimeout() {
                reports.incrementAndGet();
            }

            @Override
            public void close() {
                // nothing to release
            }
        };
    }

    /** A backend whose every command fails with the given exception - what the store sees during an outage. */
    @SuppressWarnings("unchecked")
    private static RedisBackend<byte[]> failingBackend(RuntimeException failure) {
        RedisClusterCommands<String, byte[]> commands = (RedisClusterCommands<String, byte[]>) Proxy.newProxyInstance(
                RedisCacheTest.class.getClassLoader(), new Class<?>[] {RedisClusterCommands.class},
                (proxy, method, args) -> {
                    throw failure;
                });
        return new RedisBackend<>() {
            @Override
            public RedisClusterCommands<String, byte[]> commands() {
                return commands;
            }

            @Override
            public RedisClusterAsyncCommands<String, byte[]> async() {
                throw failure;
            }

            @Override
            public StatefulRedisPubSubConnection<String, byte[]> openPubSub() {
                throw failure;
            }

            @Override
            public boolean cluster() {
                return false;
            }

            @Override
            public void close() {
                // nothing to release
            }
        };
    }
}
