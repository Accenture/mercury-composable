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
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import org.platformlambda.redis.RedisBackend;
import org.platformlambda.redis.RedisBackendFactory;
import org.platformlambda.redis.RedisConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * The deployment store of RFC-0021 in Redis: the hot-deployed graph sets of one application, held in place
 * of a hot folder that every instance mounts.
 * <pre>
 * graphset:{namespace}:records   hash   set name -> the set's record, the text of its deployed.yaml
 * graphset:{namespace}:packs     hash   set name -> the package's bytes
 * graphset:{namespace}:owners    hash   graph id -> the set that owns it
 * graphset:{namespace}:events    channel   {"op": "add|update|delete|sync", "set": ..., "sha256": ..., "origin": ...}
 * </pre>
 * No key expires. The braces are a hash tag, so the three hashes are in one slot of a Redis Cluster, as a
 * script over them needs. A change is one script: it writes the package and the record and publishes the
 * event, or removes both and publishes, so a reader never finds a record without its package and no change
 * is left unannounced because an instance stopped between the write and the publish. The script reads the
 * store's record first, so the store - not the view of the instance that took the upload, which may be an
 * event behind - decides whether an upload is an {@code add}, an {@code update} or the bytes already
 * deployed, and whether a graph id of the set is owned by another set.
 * <p>
 * The connection is opened at the first command, from a configuration that is read then and not before: an
 * application may publish the Redis credential after its functions are loaded. A Redis that cannot be
 * reached is {@link DeploymentStore.Unavailable} with the reason, and the next command tries again.
 */
public final class RedisDeploymentStore implements DeploymentStore, AutoCloseable {
    private static final RedisCodec<String, byte[]> CODEC = RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE);
    private static final String CONFLICT = "conflict";
    /**
     * KEYS: records, packs, owners. ARGV: set, digest, record, package, origin, channel, then the graph ids.
     * Returns {'conflict', id, owner, ...}, {'same', record}, {'add'} or {'update', record}.
     */
    private static final String COMMIT = """
            local records, packs, owners = KEYS[1], KEYS[2], KEYS[3]
            local set, digest = ARGV[1], ARGV[2]
            local taken = {}
            for i = 7, #ARGV do
              local owner = redis.call('HGET', owners, ARGV[i])
              if owner and owner ~= set then
                taken[#taken + 1] = ARGV[i]
                taken[#taken + 1] = owner
              end
            end
            if #taken > 0 then
              table.insert(taken, 1, 'conflict')
              return taken
            end
            local held = redis.call('HGET', records, set)
            if held and string.find(held, digest, 1, true) then
              return {'same', held}
            end
            local all = redis.call('HGETALL', owners)
            for i = 1, #all, 2 do
              if all[i + 1] == set then
                redis.call('HDEL', owners, all[i])
              end
            end
            for i = 7, #ARGV do
              redis.call('HSET', owners, ARGV[i], set)
            end
            redis.call('HSET', packs, set, ARGV[4])
            redis.call('HSET', records, set, ARGV[3])
            local op = held and 'update' or 'add'
            redis.call('PUBLISH', ARGV[6], cjson.encode({op = op, set = set, sha256 = digest, origin = ARGV[5]}))
            if held then
              return {op, held}
            end
            return {op}
            """;
    /**
     * KEYS: records, packs, owners. ARGV: set, origin, channel. Returns the record that was removed, or nil.
     */
    private static final String REMOVE = """
            local records, packs, owners = KEYS[1], KEYS[2], KEYS[3]
            local set = ARGV[1]
            local held = redis.call('HGET', records, set)
            if not held then
              return false
            end
            redis.call('HDEL', records, set)
            redis.call('HDEL', packs, set)
            local all = redis.call('HGETALL', owners)
            for i = 1, #all, 2 do
              if all[i + 1] == set then
                redis.call('HDEL', owners, all[i])
              end
            end
            redis.call('PUBLISH', ARGV[3], cjson.encode({op = 'delete', set = set, origin = ARGV[2]}))
            return held
            """;
    private final Supplier<RedisConfig> config;
    private final String namespace;
    private final String origin;
    private final String records;
    private final String packs;
    private final String owners;
    private final String channel;
    // a ReentrantLock, not synchronized: a virtual thread must not pin its carrier while it connects
    private final ReentrantLock lock = new ReentrantLock();
    private final AtomicReference<String> endpoint = new AtomicReference<>("not configured");
    private RedisBackend<byte[]> backend;

    /**
     * @param config the connection settings, read each time a connection is opened
     * @param namespace the scope of the keys and the channel - the application's name unless configured
     * @param origin this instance, named in the events it publishes
     */
    public RedisDeploymentStore(Supplier<RedisConfig> config, String namespace, String origin) {
        this.config = config;
        this.namespace = namespace;
        this.origin = origin;
        var scope = "graphset:{" + namespace + "}:";
        this.records = scope + "records";
        this.packs = scope + "packs";
        this.owners = scope + "owners";
        this.channel = scope + "events";
    }

    /**
     * A namespace becomes a hash tag, so it holds no brace and no white space.
     *
     * @param namespace the configured scope
     * @return true when the keys can be built from it
     */
    public static boolean isValidNamespace(String namespace) {
        return namespace != null && !namespace.isEmpty()
                && namespace.chars().noneMatch(c -> c == '{' || c == '}' || Character.isWhitespace(c));
    }

    @Override
    public String describe() {
        return "redis graphset:{" + namespace + "}";
    }

    /**
     * @return the channel the changes are announced on
     */
    public String channel() {
        return channel;
    }

    /**
     * @return a pub/sub connection of its own, which the caller closes
     */
    StatefulRedisPubSubConnection<String, byte[]> openPubSub() {
        return backend().openPubSub();
    }

    private RedisBackend<byte[]> backend() {
        lock.lock();
        try {
            if (backend == null) {
                var settings = config.get();
                endpoint.set(settings.host() + ":" + settings.port());
                backend = RedisBackendFactory.create(settings, CODEC);
            }
            return backend;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Map<String, String> records() throws Unavailable {
        Map<String, String> result = new TreeMap<>();
        reach(() -> backend().commands().hgetall(records)).forEach((set, text) -> result.put(set, text(text)));
        return result;
    }

    @Override
    public String recordOf(String set) throws Unavailable {
        return text(reach(() -> backend().commands().hget(records, set)));
    }

    @Override
    public byte[] packOf(String set) throws Unavailable {
        return reach(() -> backend().commands().hget(packs, set));
    }

    @Override
    public String commit(String set, String sha256, String recordText, byte[] pack, List<String> graphs)
            throws Unavailable, Conflict {
        List<byte[]> arguments = new ArrayList<>(List.of(bytes(set), bytes(sha256), bytes(recordText), pack,
                bytes(origin), bytes(channel)));
        graphs.forEach(id -> arguments.add(bytes(id)));
        var values = arguments.toArray(new byte[0][]);
        List<Object> reply = reach(() -> backend().commands().eval(COMMIT, ScriptOutputType.MULTI, keys(), values));
        if (CONFLICT.equals(text(reply.getFirst()))) {
            Map<String, String> taken = new TreeMap<>();
            for (int i = 1; i + 1 < reply.size(); i += 2) {
                taken.put(text(reply.get(i)), text(reply.get(i + 1)));
            }
            throw new Conflict(taken);
        }
        return reply.size() > 1? text(reply.get(1)) : null;
    }

    @Override
    public String remove(String set) throws Unavailable {
        byte[] removed = reach(() -> backend().commands().eval(REMOVE, ScriptOutputType.VALUE, keys(),
                bytes(set), bytes(origin), bytes(channel)));
        return text(removed);
    }

    @Override
    public void announceSync() throws Unavailable {
        var event = bytes("{\"op\":\"sync\",\"origin\":\"" + origin + "\"}");
        reach(() -> backend().commands().publish(channel, event));
    }

    private String[] keys() {
        return new String[] {records, packs, owners};
    }

    private <T> T reach(Supplier<T> command) throws Unavailable {
        try {
            return command.get();
        } catch (RuntimeException e) {
            throw new Unavailable(reasonOf(e));
        }
    }

    /**
     * @param failure what a Redis command or a connection attempt threw
     * @return the Redis this store was told to use and the root cause, for an answer and a log line: the host
     *         and the port as configured, and the cause's own words - never the connection's credential
     */
    String reasonOf(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        var message = cause.getMessage();
        return "Redis at " + endpoint.get() + " - "
                + (message == null || message.isBlank()? cause.getClass().getSimpleName() : message);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(Object value) {
        return value instanceof byte[] bytes? new String(bytes, StandardCharsets.UTF_8) : null;
    }

    @Override
    public void close() {
        lock.lock();
        try {
            if (backend != null) {
                backend.close();
                backend = null;
            }
        } finally {
            lock.unlock();
        }
    }
}
