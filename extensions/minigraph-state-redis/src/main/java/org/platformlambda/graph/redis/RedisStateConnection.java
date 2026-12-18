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

package org.platformlambda.graph.redis;

import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.cluster.api.sync.RedisClusterCommands;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.redis.RedisBackend;
import org.platformlambda.redis.RedisBackendFactory;
import org.platformlambda.redis.RedisConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Lazily initialized, shared Redis connection for the graph state-store functions.
 * <p>
 * The connection is the shared {@code redis-connection} backend, so the store runs on a regular Redis
 * (one primary, with or without replicas) and on a Redis Cluster alike: {@code redis.cluster.detect=auto},
 * the default, asks the server which one it is, and otherwise {@code redis.cluster.mode} decides. Every
 * operation of the store is on one key, so on a cluster the client sends it to the node that owns the
 * key's slot and no command spans two slots.
 * <p>
 * The connection is created on first use, so an application that includes this extension boots normally
 * even when Redis is unreachable - the first suspend or resume then fails loudly instead, and the next one
 * tries again. Once it is open, the backend reconnects after an outage and resets a connection that stops
 * answering.
 * <p>
 * Configuration keys (shared with the cache, the sync-over-async extension and the deployment store, so an
 * application configures Redis once): 'redis.host', 'redis.port', 'redis.username', 'redis.password',
 * 'redis.ssl', 'redis.database', 'redis.timeout.ms', 'redis.cluster.detect', 'redis.cluster.mode' and
 * 'redis.cluster.nodes' - all resolvable through the usual ${ENV_VAR:default} substitution, e.g.
 * redis.password=${REDIS_PASSWORD:}.
 */
class RedisStateConnection {
    private static final Logger log = LoggerFactory.getLogger(RedisStateConnection.class);
    // one shared namespace so a workflow suspended by one application instance
    // can resume on any other instance sharing the same Redis
    private static final String KEY_NAMESPACE = "graph:";
    private static final String REDIS_VERSION = "redis_version:";
    private static final String UNKNOWN = "unknown";
    /** String keys (UTF-8) and the record as opaque MsgPack bytes. */
    private static final RedisCodec<String, byte[]> CODEC = RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE);
    /**
     * GET and DEL as one script on one key, for a server without GETDEL. A script runs as a whole, so the
     * pair is atomic on a regular Redis and on a Redis Cluster, where the client sends the script to the
     * node that owns the key. (A MULTI/EXEC transaction is tied to one connection to one node, and the
     * cluster client offers none.)
     */
    static final String CONSUME_SCRIPT =
            "local v = redis.call('GET', KEYS[1]) if v then redis.call('DEL', KEYS[1]) end return v";
    // a ReentrantLock, not synchronized: the build targets Java 21, where a virtual thread blocking in a synchronized
    // section pins its carrier - and connecting blocks on the socket under this lock
    private static final ReentrantLock SAFETY = new ReentrantLock();
    // an AtomicReference, not a volatile object field (Sonar S3077): read without the lock on the fast path
    private static final AtomicReference<RedisBackend<byte[]>> BACKEND = new AtomicReference<>();
    // Whether the connected server supports GETDEL (Redis 6.2+). Enterprise deployments rarely
    // control their managed Redis version (AWS/Azure/GCP), and the redis-standalone Windows binary
    // is 5.0.14 - detected once per connection from INFO server.
    private static volatile boolean nativeGetdel = true;

    private RedisStateConnection() {}

    /**
     * Compose the store key: {@code graph:{graph_id}:{cid}}, or
     * {@code graph:{graph_id}:{cid}:{index}} for one iteration of a {@code for_each} fan-out.
     * <p>
     * The graph ID scopes the record, so the same business correlation ID may suspend
     * independently in each domain's graph and in each subgraph - a resume only ever sees its own
     * graph's record. The index scopes it one level further, because every iteration of a fan-out
     * inherits the parent's correlation ID by design and would otherwise share one record.
     * <p>
     * The index is appended ONLY when there is one. Every other record keeps the two-segment key it
     * has always had, so a single delegation is unaffected and records written before this feature
     * stay reachable.
     *
     * @param graphId the graph that owns the record
     * @param cid the business correlation ID
     * @param index the for_each iteration index, or null when there is none
     * @return the Redis key
     */
    static String storeKey(String graphId, String cid, String index) {
        var key = KEY_NAMESPACE + graphId + ":" + cid;
        return index == null || index.isBlank() ? key : key + ":" + index.trim();
    }

    /**
     * The store's commands, on the shared backend - opened on first use (double-checked under the lock).
     * A backend that cannot be opened is not kept: the failure reaches the caller and the next call
     * tries again, with the configuration and the topology read afresh.
     *
     * @return the command interface that a regular Redis and a Redis Cluster have in common
     */
    static RedisClusterCommands<String, byte[]> commands() {
        RedisBackend<byte[]> current = BACKEND.get();
        if (current == null) {
            SAFETY.lock();
            try {
                current = BACKEND.get();
                if (current == null) {
                    current = connect();
                    BACKEND.set(current);
                }
            } finally {
                SAFETY.unlock();
            }
        }
        return current.commands();
    }

    /**
     * Consume-on-retrieve: return the record under the key and delete it ATOMICALLY - the
     * at-most-once resume guarantee (a duplicate resume request must find nothing). A Redis 6.2+
     * server uses native GETDEL; an older server gets the same guarantee from one script that pairs
     * GET with DEL (scripts are supported since Redis 2.6). Either is one command on one key, so it
     * holds on a regular Redis and on a Redis Cluster. The strategy is chosen per connection from
     * INFO server.
     *
     * @param key the fully-prefixed record key
     * @return the stored value, or null when absent or expired
     */
    static byte[] consume(String key) {
        var cmd = commands();
        if (nativeGetdel) {
            return cmd.getdel(key);
        }
        return cmd.eval(CONSUME_SCRIPT, ScriptOutputType.VALUE, key);
    }

    /**
     * Extract the server version from {@code INFO server} output, or "unknown" when absent.
     * Visible for testing.
     */
    static String redisVersion(String serverInfo) {
        for (String line : serverInfo.split("\n")) {
            if (line.startsWith(REDIS_VERSION)) {
                return line.substring(REDIS_VERSION.length()).trim();
            }
        }
        return UNKNOWN;
    }

    /**
     * GETDEL needs Redis 6.2 or later; an unparseable version selects the scripted fallback,
     * which works on every server. Visible for testing.
     */
    static boolean supportsGetdel(String version) {
        var parts = version.split("\\.");
        if (parts.length < 2) {
            return false;
        }
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            return major > 6 || (major == 6 && minor >= 2);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Force the consume strategy (true = native GETDEL, false = the script). Visible for testing. */
    static void overrideConsumeStrategy(boolean useGetdel) {
        nativeGetdel = useGetdel;
    }

    /** @return true when the store's backend is open and talks to a Redis Cluster. Visible for testing. */
    static boolean cluster() {
        RedisBackend<byte[]> current = BACKEND.get();
        return current != null && current.cluster();
    }

    private static RedisBackend<byte[]> connect() {
        RedisConfig config = RedisConfig.from(AppConfigReader.getInstance());
        // the factory opens the first connection, so an unreachable Redis fails here and nothing is kept
        RedisBackend<byte[]> backend = RedisBackendFactory.create(config, CODEC);
        // version-aware consume strategy: enterprise Redis versions are outside our control,
        // so detect GETDEL support (6.2+) instead of assuming it
        String version;
        try {
            version = redisVersion(backend.commands().info("server"));
        } catch (RuntimeException e) {
            // e.g. a managed server restricting INFO: the scripted fallback works everywhere
            version = UNKNOWN;
        }
        nativeGetdel = supportsGetdel(version);
        // connect() runs once under the lock for a backend that is kept, so this registers once
        Platform.getInstance().onShutdown(RedisStateConnection::shutdown);
        String topology = backend.cluster() ? "a Redis Cluster" : "database " + config.database();
        log.info("Graph state store connected to Redis at {}:{} ({}, Redis {}, consume via {})",
                config.host(), config.port(), topology, version, nativeGetdel ? "GETDEL" : "scripted GET+DEL");
        return backend;
    }

    private static void shutdown() {
        SAFETY.lock();
        try {
            RedisBackend<byte[]> backend = BACKEND.getAndSet(null);
            if (backend != null) {
                backend.close();
            }
        } catch (Exception e) {
            log.debug("Ignorable error while closing the graph state store's Redis backend - {}", e.getMessage());
        } finally {
            SAFETY.unlock();
        }
    }
}
