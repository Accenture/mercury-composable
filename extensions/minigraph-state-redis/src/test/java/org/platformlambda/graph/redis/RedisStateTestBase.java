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

import io.lettuce.core.cluster.api.sync.RedisClusterCommands;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.util.Utility;
import org.platformlambda.redis.RedisBackend;
import org.platformlambda.redis.RedisBackendFactory;
import org.platformlambda.redis.RedisConfig;
import redis.embedded.RedisServer;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Starts an embedded Redis (real redis-server binary, macOS arm64/amd64 and Linux
 * covered - no Docker) on a fixed high port and boots the platform once, so the
 * two state-store functions register through the normal PreLoad classpath scan.
 * Port 16380 avoids both a local Redis on 6379 and the sync-over-async test
 * suite's 16379 when the reactor builds in parallel.
 * <p>
 * {@code -Dstate.test.redis=host:port} points the tests at a server that is already running - a
 * regular Redis, the primary of a pair with a replica, or a node of a Redis Cluster - in place of
 * the embedded one. The store then finds the topology by itself, as an application's default does,
 * and the same tests run on it.
 */
public abstract class RedisStateTestBase {
    protected static final String DATA_DIR = "/tmp/graph-state-redis";
    protected static final int REDIS_PORT = 16380;
    private static final String EXTERNAL_REDIS = "state.test.redis";
    private static final AtomicBoolean started = new AtomicBoolean(false);
    // a second connection to the same server, through the shared backend so that it reads a key on
    // whichever node holds it: the tests look at the store's keys from outside the store
    private static RedisBackend<String> rawBackend;
    protected static RedisClusterCommands<String, String> raw;
    /** Whether the server under test is a Redis Cluster. */
    protected static boolean clusterServer;

    @BeforeAll
    static void startInfrastructure() throws Exception {
        if (started.compareAndSet(false, true)) {
            var host = "127.0.0.1";
            var port = REDIS_PORT;
            var external = System.getProperty(EXTERNAL_REDIS, "").trim();
            if (external.isEmpty()) {
                startEmbeddedRedis();
            } else {
                int colon = external.lastIndexOf(':');
                host = external.substring(0, colon);
                port = Utility.getInstance().str2int(external.substring(colon + 1));
                // a system property is read before the configuration files
                System.setProperty("redis.host", host);
                System.setProperty("redis.port", String.valueOf(port));
            }
            rawBackend = RedisBackendFactory.create(new RedisConfig(host, port, "", "", false, 0, 5000,
                    true, false, ""));
            raw = rawBackend.commands();
            clusterServer = rawBackend.cluster();
            AutoStart.main(new String[0]);
        }
    }

    private static void startEmbeddedRedis() throws Exception {
        var dir = new File(DATA_DIR);
        Utility.getInstance().cleanupDir(dir);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("Unable to create " + DATA_DIR);
        }
        var redisServer = RedisServer.newRedisServer()
                .port(REDIS_PORT)
                .setting("dir " + DATA_DIR)
                .setting("save \"\"")
                .setting("appendonly no")
                .build();
        redisServer.start();
    }

    @AfterAll
    static void keepRunning() {
        // the embedded server and platform stay up for the whole JVM (shared across
        // test classes); the JVM teardown reclaims them
    }
}
