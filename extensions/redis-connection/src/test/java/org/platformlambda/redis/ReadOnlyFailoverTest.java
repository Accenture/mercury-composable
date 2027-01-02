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

import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisFuture;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.cluster.api.sync.RedisClusterCommands;
import io.lettuce.core.codec.StringCodec;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.util.Utility;
import redis.embedded.RedisServer;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The READONLY rule of the shared command connection: a regular Redis with a replica fails over, the old
 * primary stays up as a read-only replica, and the connection to it stays open - a role swap. Every write on
 * that connection is refused with READONLY, so the reply resets the connection and the blocking facade sends
 * the command once more on a new one.
 * <p>
 * Two embedded servers are the primary and its replica. The backend's opener follows a switch, which stands
 * for a managed primary endpoint: a new connection goes where the endpoint points, an open one stays where
 * it is.
 * <p>
 * The two servers replicate from the role swap on and not before it: the first one then takes over the
 * second one's data in the background. Each test therefore starts with the same value on both, as a primary
 * and its replica hold it, so that what a read on the first server returns does not depend on when that
 * sync ends.
 */
class ReadOnlyFailoverTest extends RedisTestBase {
    // a fixed high port beside the fixtures of this module (16381), the cache (16383) and the stores (16385)
    private static final int SECOND_PORT = 16384;
    private static final String SECOND_DATA_DIR = "/tmp/redis-conn-second";
    private static final String READ_ONLY = "READONLY";
    private static RedisServer secondServer;
    private static RedisClient secondClient;
    private static StatefulRedisConnection<String, String> first;
    private static StatefulRedisConnection<String, String> second;
    private final AtomicBoolean endpointMoved = new AtomicBoolean();
    private EndpointBackend backend;

    /** A backend whose new connection goes where the endpoint points. */
    private static final class EndpointBackend
            extends ResettableRedisBackend<String, StatefulRedisConnection<String, String>> {
        EndpointBackend(RedisClient before, RedisClient after, AtomicBoolean moved) {
            super(() -> (moved.get() ? after : before).connect(StringCodec.UTF8),
                    StatefulRedisConnection::sync, StatefulRedisConnection::async);
        }

        @Override
        public StatefulRedisPubSubConnection<String, String> openPubSub() {
            throw new UnsupportedOperationException("no subscription in this test");
        }

        @Override
        public boolean cluster() {
            return false;
        }
    }

    // S5443: a fixed /tmp path is intentional for this test fixture (wiped before each run).
    @SuppressWarnings("java:S5443")
    @BeforeAll
    static void startTheSecondServer() throws IOException {
        File dir = new File(SECOND_DATA_DIR);
        Utility.getInstance().cleanupDir(dir);
        if (!dir.mkdirs()) {
            throw new IllegalStateException("Unable to create " + SECOND_DATA_DIR);
        }
        secondServer = RedisServer.newRedisServer()
                .port(SECOND_PORT)
                .setting("dir " + SECOND_DATA_DIR)
                .setting("save \"\"")
                .setting("appendonly no")
                .build();
        secondServer.start();
        secondClient = RedisClient.create("redis://127.0.0.1:" + SECOND_PORT);
        first = redisClient.connect();
        second = secondClient.connect();
    }

    @AfterAll
    static void stopTheSecondServer() throws IOException {
        first.close();
        second.close();
        secondClient.shutdown();
        secondServer.stop();
    }

    @BeforeEach
    void connect() {
        endpointMoved.set(false);
        backend = new EndpointBackend(redisClient, secondClient, endpointMoved);
        backend.commands().set("failover-test", "before");
        // a replica holds its primary's data. The role swap starts a full sync in the background, which ends
        // some milliseconds to a tenth of a second later: with the same value on both servers, a read on the
        // old primary returns it before that sync has ended and after
        second.sync().set("failover-test", "before");
        // a connection that is refused right after it was opened is kept: let this one grow past the window
        Utility.getInstance().sleep(ResettableRedisBackend.READ_ONLY_RESET_HOLD_MS + 100);
    }

    @AfterEach
    void restore() {
        backend.close();
        first.sync().replicaofNoOne();
        second.sync().replicaofNoOne();
    }

    /** The failover: the second server is the primary and the first one its read-only replica. */
    private void swapRoles() {
        second.sync().replicaofNoOne();
        first.sync().replicaof("127.0.0.1", SECOND_PORT);
        assertTrue(first.sync().info("replication").contains("role:slave"), "the old primary is a replica");
    }

    @Test
    void aRoleSwapUnderAnOpenConnectionIsFollowedWithoutAFailedCommand() {
        RedisClusterCommands<String, String> commands = backend.commands();
        swapRoles();
        endpointMoved.set(true);
        // refused by the old primary, then sent once more through the endpoint: the caller sees the reply
        assertEquals("OK", commands.set("failover-test", "after"));
        assertEquals(1, backend.resets(), "the READONLY reply reset the connection");
        assertEquals("after", second.sync().get("failover-test"), "the write reached the new primary");
        assertEquals("after", commands.get("failover-test"));
        assertEquals("OK", commands.set("failover-test", "again"));
        assertEquals(1, backend.resets(), "the new connection is the live one");
        assertTrue(backend.connected());
    }

    @Test
    void aServerThatStaysReadOnlyIsRefusedAndCostsOneReconnectPerWindow() {
        RedisClusterCommands<String, String> commands = backend.commands();
        swapRoles();
        // the endpoint has not moved yet: the new connection reaches the same read-only server
        RedisCommandExecutionException refused = assertThrows(RedisCommandExecutionException.class,
                () -> commands.set("failover-test", "refused"));
        assertTrue(refused.getMessage().startsWith(READ_ONLY), refused.getMessage());
        assertEquals(1, backend.resets());
        assertThrows(RedisCommandExecutionException.class, () -> commands.set("failover-test", "refused"));
        assertEquals(1, backend.resets(), "a connection just opened is kept: no reconnect per command");
        // a function replies 503, as for a Redis that cannot be reached: the caller may try again
        AppException classified = RedisFailure.classify(refused);
        assertNotNull(classified, "a READONLY refusal is classified");
        assertEquals(503, classified.getStatus());
        assertTrue(classified.getMessage().startsWith("Redis unavailable - " + READ_ONLY), classified.getMessage());
        // a read is served by the replica and resets nothing
        assertEquals("before", commands.get("failover-test"));
        assertEquals(1, backend.resets());
        // the endpoint moves, and the first write past the window follows it
        endpointMoved.set(true);
        Utility.getInstance().sleep(ResettableRedisBackend.READ_ONLY_RESET_HOLD_MS + 100);
        assertEquals("OK", commands.set("failover-test", "after"));
        assertEquals(2, backend.resets());
        assertEquals("after", second.sync().get("failover-test"));
    }

    @Test
    void aRefusedAsynchronousCommandResetsTheConnectionForTheNextOne() throws InterruptedException {
        swapRoles();
        endpointMoved.set(true);
        // a pipelined command is the caller's to await and to send again: it sees the refusal
        RedisFuture<String> reply = backend.async().set("failover-test", "pipelined");
        ExecutionException failed = assertThrows(ExecutionException.class, () -> reply.get(5, TimeUnit.SECONDS));
        assertTrue(RedisFailure.isReadOnly(failed), String.valueOf(failed.getCause()));
        long deadline = System.currentTimeMillis() + 5000;
        while (backend.resets() == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(1, backend.resets(), "the refusal reset the connection");
        assertEquals("OK", backend.commands().set("failover-test", "after"));
        assertEquals("after", second.sync().get("failover-test"));
    }

    @Test
    void aScriptRefusedAtItsFirstWriteIsFollowedAsACommandIs() {
        // a server older than Redis 7 - the embedded one is 6.2 - wraps the refusal in the script's error:
        // ERR Error running script (...): ... -READONLY You can't write against a read only replica.
        RedisClusterCommands<String, String> commands = backend.commands();
        String push = "return redis.call('RPUSH', KEYS[1], ARGV[1])";
        String[] keys = {"failover-list"};
        swapRoles();
        // the endpoint has not moved yet: the refusal is the server's, and it is the READONLY one
        RedisCommandExecutionException refused = assertThrows(RedisCommandExecutionException.class,
                () -> commands.eval(push, ScriptOutputType.INTEGER, keys, "refused"));
        assertTrue(RedisFailure.isReadOnly(refused), refused.getMessage());
        assertEquals(1, backend.resets(), "the refusal reset the connection");
        AppException classified = RedisFailure.classify(refused);
        assertNotNull(classified, "a script's READONLY refusal is classified");
        assertEquals(503, classified.getStatus());
        assertEquals("Redis unavailable - READONLY You can't write against a read only replica.",
                classified.getMessage());
        // the endpoint moves: the script that the old primary refuses is sent once more, and runs once
        endpointMoved.set(true);
        Utility.getInstance().sleep(ResettableRedisBackend.READ_ONLY_RESET_HOLD_MS + 100);
        assertEquals(1L, (Long) commands.eval(push, ScriptOutputType.INTEGER, keys, "one"));
        assertEquals(2, backend.resets());
        assertEquals(List.of("one"), second.sync().lrange("failover-list", 0, -1),
                "the script ran once, on the new primary");
        second.sync().del("failover-list");
    }

    @Test
    void anotherCommandErrorIsNoFailover() {
        RedisClusterCommands<String, String> commands = backend.commands();
        // WRONGTYPE is the server's answer to a wrong command, not a refusal of a write
        RedisCommandExecutionException wrong = assertThrows(RedisCommandExecutionException.class,
                () -> commands.lpush("failover-test", "x"));
        assertTrue(wrong.getMessage().startsWith("WRONGTYPE"), wrong.getMessage());
        assertEquals(0, backend.resets());
        assertEquals(null, RedisFailure.classify(wrong));
    }
}
