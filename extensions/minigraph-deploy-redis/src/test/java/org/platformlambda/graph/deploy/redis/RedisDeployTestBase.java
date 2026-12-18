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

import com.accenture.minigraph.common.GraphSet;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import org.junit.jupiter.api.BeforeAll;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.util.Utility;
import org.platformlambda.redis.RedisConfig;
import redis.embedded.RedisServer;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Starts Redis and boots the platform once: the engine with hot deployment on and its durable copy in Redis,
 * so the store is installed and the subscription started through the normal start-up.
 * <p>
 * Redis is an embedded server (the real redis-server binary, no Docker) on port 16385, with an append-only
 * file so that a stop and a start keep the data. {@code -Ddeploy.test.redis=host:port} points the tests at
 * a server that is already running - a current Redis, or a Redis Cluster node. The tests that stop and start
 * Redis are then skipped, unless {@code -Ddeploy.test.redis.stop} and {@code -Ddeploy.test.redis.start} give
 * the two shell commands that do it, for a server that keeps its data across them.
 */
abstract class RedisDeployTestBase {
    protected static final String DATA_DIR = "/tmp/graph-deploy-redis-test";
    protected static final int REDIS_PORT = 16385;
    protected static final String APP_NAMESPACE = "minigraph-deploy-redis-test";
    protected static final String ENGINE = "http://127.0.0.1:8396";
    private static final AtomicBoolean started = new AtomicBoolean(false);
    private static final HttpClient http = HttpClient.newHttpClient();
    private static RedisServer redisServer;
    protected static String redisHost = "127.0.0.1";
    protected static int redisPort = REDIS_PORT;
    protected static boolean embedded = true;
    protected static boolean stoppable = true;
    private static String stopCommand;
    private static String startCommand;
    protected static RedisClient rawClient;
    protected static StatefulRedisConnection<String, String> raw;

    protected record Answer(int status, String body) {
        @SuppressWarnings("unchecked")
        Map<String, Object> json() {
            return SimpleMapper.getInstance().getMapper().readValue(body, Map.class);
        }
    }

    @BeforeAll
    static void startInfrastructure() throws Exception {
        if (started.compareAndSet(false, true)) {
            var dir = new File(DATA_DIR);
            Utility.getInstance().cleanupDir(dir);
            if (!new File(dir, "redis").mkdirs()) {
                throw new IllegalStateException("Unable to create " + DATA_DIR);
            }
            var external = System.getProperty("deploy.test.redis");
            if (external == null) {
                startRedis(REDIS_PORT);
            } else {
                embedded = false;
                stopCommand = System.getProperty("deploy.test.redis.stop");
                startCommand = System.getProperty("deploy.test.redis.start");
                stoppable = stopCommand != null && startCommand != null;
                redisHost = external.substring(0, external.lastIndexOf(':'));
                redisPort = Integer.parseInt(external.substring(external.lastIndexOf(':') + 1));
                // a system property is read before the configuration files
                System.setProperty("graph.hot.redis.host", redisHost);
                System.setProperty("graph.hot.redis.port", String.valueOf(redisPort));
            }
            rawClient = RedisClient.create("redis://" + redisHost + ":" + redisPort);
            raw = rawClient.connect();
            clear(APP_NAMESPACE);
            AutoStart.main(new String[0]);
        }
    }

    static RedisServer startRedis(int port) throws IOException {
        var server = RedisServer.newRedisServer()
                .port(port)
                .setting("dir " + DATA_DIR + "/redis")
                .setting("save \"\"")
                .setting("appendonly yes")
                .setting("appendfilename port-" + port + ".aof")
                .setting("appendfsync always")
                .build();
        server.start();
        if (port == REDIS_PORT) {
            redisServer = server;
        }
        return server;
    }

    static void stopRedis() throws IOException, InterruptedException {
        if (embedded) {
            redisServer.stop();
        } else {
            shell(stopCommand);
        }
    }

    static void restartRedis() throws IOException, InterruptedException {
        if (embedded) {
            startRedis(REDIS_PORT);
        } else {
            shell(startCommand);
        }
    }

    private static void shell(String command) throws IOException, InterruptedException {
        var exit = new ProcessBuilder("/bin/sh", "-c", command).inheritIO().start().waitFor();
        if (exit != 0) {
            throw new IOException("'" + command + "' ended with " + exit);
        }
    }

    static String keyOf(String namespace, String name) {
        return "graphset:{" + namespace + "}:" + name;
    }

    static void clear(String namespace) {
        raw.sync().del(keyOf(namespace, "records"), keyOf(namespace, "packs"), keyOf(namespace, "owners"));
    }

    static RedisConfig redisConfig() {
        // cluster detection on, as an application's default: the same tests then run against a Cluster node
        return new RedisConfig(redisHost, redisPort, "", "", false, 0, 2000, true, false, "");
    }

    static RedisDeploymentStore storeOf(String namespace, String origin) {
        return new RedisDeploymentStore(RedisDeployTestBase::redisConfig, namespace, origin);
    }

    static void await(String what, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 45000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                fail("timed out waiting for " + what);
            }
            Thread.sleep(50);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> graph(String id, String answer) {
        return SimpleMapper.getInstance().getMapper().readValue("""
                {"nodes": [
                  {"alias": "root", "types": ["Root"],
                   "properties": {"purpose": "a set held in the Redis deployment store", "name": "%s"}},
                  {"alias": "end", "types": ["End"],
                   "properties": {"skill": "graph.data.mapper", "mapping": ["text(%s) -> output.body"]}}],
                 "connections": [{"source": "root", "target": "end",
                                  "relations": [{"type": "done", "properties": {}}]}]}
                """.formatted(id, answer), Map.class);
    }

    /** A set named after its main graph, with the subgraphs given. */
    static byte[] pack(String setName, String version, String answer, String... subgraphs) {
        Map<String, Map<String, Object>> graphs = new LinkedHashMap<>();
        graphs.put(setName, graph(setName, answer));
        for (var id : subgraphs) {
            graphs.put(id, graph(id, "sub"));
        }
        return GraphSet.pack(setName, Map.of("version", version), graphs);
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A set's record as an engine writes it - what another instance commits with its package. */
    static String recordText(String setName, String version, String sha256, List<String> graphs) {
        var sb = new StringBuilder();
        sb.append("# Written by the hot-deploy functions - rewritten at every change of this set; do not edit\n");
        sb.append("set: '").append(setName).append("'\n");
        sb.append("version: '").append(version).append("'\n");
        sb.append("sha256: '").append(sha256).append("'\n");
        sb.append("deployed_at: '2026-12-18T00:00:00.000Z'\n");
        sb.append("graphs:\n");
        graphs.forEach(id -> sb.append("  - '").append(id).append("'\n"));
        sb.append("files:\n");
        sb.append("  - '").append(setName).append(".pack'\n");
        graphs.forEach(id -> sb.append("  - '").append(id).append(".json'\n"));
        return sb.toString();
    }

    static Answer post(String path, byte[] body, String contentType) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(ENGINE + path))
                .header("Content-Type", contentType).header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Answer(response.statusCode(), response.body());
    }

    static Answer get(String path) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(ENGINE + path))
                .header("Accept", "application/json").GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Answer(response.statusCode(), response.body());
    }

    static Answer deploy(byte[] pack) throws IOException, InterruptedException {
        return post("/api/graph-set/deploy", pack, "application/octet-stream");
    }

    static Answer run(String graphId) throws IOException, InterruptedException {
        return post("/api/graph/" + graphId, "{}".getBytes(StandardCharsets.UTF_8), "application/json");
    }
}
