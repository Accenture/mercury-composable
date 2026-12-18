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
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.redis.RedisConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The store's two scripts, its keys and its subscriber against Redis, in a namespace of each test's own - so
 * the booted engine, which follows the application's namespace, takes no part.
 */
class RedisDeploymentStoreTest extends RedisDeployTestBase {
    private static final String A = "unit-a";
    private static final String B = "unit-b";
    private static final String SHARED = "unit-shared";
    private static final byte[] PACK_1 = "the first package".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PACK_2 = "the second package".getBytes(StandardCharsets.UTF_8);
    private final List<Map<String, Object>> announced = new CopyOnWriteArrayList<>();
    private final List<AutoCloseable> opened = new ArrayList<>();
    private String namespace;
    private RedisDeploymentStore store;

    /** What a subscriber was told, in order. */
    private static final class Recorder implements DeploymentSubscriber.Target {
        private final List<String> events = new CopyOnWriteArrayList<>();
        private final AtomicInteger reconciles = new AtomicInteger();

        @Override
        public void reconcile() {
            reconciles.incrementAndGet();
        }

        @Override
        public void event(String op, String set, String origin) {
            events.add(op + " " + set + " " + origin);
        }
    }

    /**
     * A target whose every reconcile waits until the test lets it end.
     */
    private static final class Held implements DeploymentSubscriber.Target {
        private final AtomicInteger entered = new AtomicInteger();
        private final Semaphore end = new Semaphore(0);

        @Override
        public void reconcile() {
            entered.incrementAndGet();
            try {
                end.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void event(String op, String set, String origin) {
            // the test that holds a reconcile publishes no event
        }
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void open(TestInfo info) {
        namespace = "unit-" + info.getTestMethod().orElseThrow().getName();
        clear(namespace);
        store = storeOf(namespace, "pod-a");
        opened.add(store);
        // the channel as Redis delivers it, so the event is read as it was published
        StatefulRedisPubSubConnection<String, String> listener = rawClient.connectPubSub();
        listener.addListener(new RedisPubSubAdapter<>() {
            @Override
            public void message(String channel, String message) {
                announced.add(SimpleMapper.getInstance().getMapper().readValue(message, Map.class));
            }
        });
        listener.sync().subscribe(store.channel());
        opened.add(listener);
    }

    @AfterEach
    void close() throws Exception {
        for (var resource : opened) {
            resource.close();
        }
        clear(namespace);
    }

    private String commit(String set, byte[] pack, String... graphs) throws Exception {
        var digest = sha256(pack);
        return store.commit(set, digest, recordText(set, "1", digest, List.of(graphs)), pack, List.of(graphs));
    }

    private void awaitAnnounced(int count) throws InterruptedException {
        await(count + " events, got " + announced, () -> announced.size() >= count);
    }

    @Test
    void aCommitWritesTheRecordAndThePackageAndAnnouncesAnAdd() throws Exception {
        assertNull(commit(A, PACK_1, A), "the store held no record of the set");
        var digest = sha256(PACK_1);
        assertEquals(recordText(A, "1", digest, List.of(A)), store.recordOf(A));
        assertArrayEquals(PACK_1, store.packOf(A));
        assertEquals(Map.of(A, recordText(A, "1", digest, List.of(A))), store.records());
        awaitAnnounced(1);
        assertEquals(Map.of("op", "add", "set", A, "sha256", digest, "origin", "pod-a"), announced.getFirst());
        // a set the store does not hold reads as nothing, not as a failure
        assertNull(store.recordOf(B));
        assertNull(store.packOf(B));
    }

    @Test
    void theSameBytesAgainWriteNothingAndAnnounceNothing() throws Exception {
        commit(A, PACK_1, A);
        var first = store.recordOf(A);
        // another instance uploads the same bytes: its record carries another time, and the store keeps its own
        var digest = sha256(PACK_1);
        var later = recordText(A, "1", digest, List.of(A)).replace("T00:00:00.000Z", "T09:09:09.000Z");
        var other = storeOf(namespace, "pod-b");
        opened.add(other);
        assertEquals(first, other.commit(A, digest, later, PACK_1, List.of(A)), "the record the store holds");
        assertEquals(first, store.recordOf(A));
        // a later event shows that the second commit published none before it
        store.announceSync();
        awaitAnnounced(2);
        assertEquals("add", announced.get(0).get("op"));
        assertEquals("sync", announced.get(1).get("op"));
    }

    @Test
    void aNewVersionIsAnUpdateAndReturnsTheRecordItReplaced() throws Exception {
        commit(A, PACK_1, A);
        var before = store.recordOf(A);
        assertEquals(before, commit(A, PACK_2, A));
        assertArrayEquals(PACK_2, store.packOf(A));
        assertTrue(store.recordOf(A).contains(sha256(PACK_2)));
        awaitAnnounced(2);
        assertEquals(Map.of("op", "update", "set", A, "sha256", sha256(PACK_2), "origin", "pod-a"),
                announced.get(1));
    }

    @Test
    void aGraphIdAnotherSetOwnsIsRefusedAndNothingIsWritten() throws Exception {
        commit(A, PACK_1, A, SHARED);
        var conflict = assertThrows(DeploymentStore.Conflict.class, () -> commit(B, PACK_2, B, SHARED));
        assertEquals(Map.of(SHARED, A), conflict.owners());
        assertNull(store.recordOf(B));
        assertNull(store.packOf(B));
        // the owner's own ids are free to it: a new version of the first set keeps the shared graph
        commit(A, PACK_2, A, SHARED);
        assertThrows(DeploymentStore.Conflict.class, () -> commit(B, PACK_2, B, SHARED));
        // a version that no longer holds the graph frees its id
        commit(A, PACK_1, A);
        assertNull(commit(B, PACK_2, B, SHARED));
        // and now the first set cannot take it back
        var back = assertThrows(DeploymentStore.Conflict.class, () -> commit(A, PACK_2, A, SHARED));
        assertEquals(Map.of(SHARED, B), back.owners());
        awaitAnnounced(4);
        assertEquals(List.of("add", "update", "update", "add"), announced.stream().map(e -> e.get("op")).toList());
    }

    @Test
    void aRemovalDeletesTheRecordThePackageAndTheOwnershipAndAnnouncesADelete() throws Exception {
        commit(A, PACK_1, A, SHARED);
        var held = store.recordOf(A);
        assertEquals(held, store.remove(A));
        assertNull(store.recordOf(A));
        assertNull(store.packOf(A));
        assertEquals(Map.of(), store.records());
        awaitAnnounced(2);
        assertEquals(Map.of("op", "delete", "set", A, "origin", "pod-a"), announced.get(1));
        // no marker of the deletion stays: the three hashes are gone, and the ids are free for another set
        assertEquals(0, raw.sync().exists(keyOf(namespace, "records"), keyOf(namespace, "packs"),
                keyOf(namespace, "owners")));
        assertNull(commit(B, PACK_2, B, SHARED));
        // a set the store does not hold: nothing removed, nothing announced
        assertNull(store.remove(A));
        store.announceSync();
        awaitAnnounced(4);
        assertEquals(List.of("add", "delete", "add", "sync"), announced.stream().map(e -> e.get("op")).toList());
    }

    @Test
    void theKeysCarryTheNamespaceInOneHashTagAndNeverExpire() throws Exception {
        commit(A, PACK_1, A);
        for (var name : List.of("records", "packs", "owners")) {
            var key = "graphset:{" + namespace + "}:" + name;
            assertEquals("hash", raw.sync().type(key), key);
            assertEquals(-1, raw.sync().ttl(key), key + " has no expiry");
        }
        assertEquals("graphset:{" + namespace + "}:events", store.channel());
        assertEquals("redis graphset:{" + namespace + "}", store.describe());
        // another application on the same Redis has a namespace, and sets, of its own
        var elsewhere = storeOf(namespace + "-other", "pod-z");
        opened.add(elsewhere);
        assertEquals(Map.of(), elsewhere.records());
        assertTrue(RedisDeploymentStore.isValidNamespace("my-application.v2"));
        assertFalse(RedisDeploymentStore.isValidNamespace("with}brace"));
        assertFalse(RedisDeploymentStore.isValidNamespace("with blank"));
        assertFalse(RedisDeploymentStore.isValidNamespace(""));
    }

    @Test
    void aStoreThatCannotBeReachedSaysWhy() {
        // nothing listens on this port
        var nowhere = new RedisDeploymentStore(
                () -> new RedisConfig("127.0.0.1", 16399, "", false, 0, 1000), namespace, "pod-a");
        opened.add(nowhere);
        var down = assertThrows(DeploymentStore.Unavailable.class, nowhere::records);
        assertTrue(down.getMessage().contains("16399"), down.getMessage());
        assertThrows(DeploymentStore.Unavailable.class, () -> nowhere.recordOf(A));
        assertThrows(DeploymentStore.Unavailable.class, () -> nowhere.remove(A));
        assertThrows(DeploymentStore.Unavailable.class, nowhere::announceSync);
        var digest = sha256(PACK_1);
        var graphs = List.of(A);
        var text = recordText(A, "1", digest, graphs);
        assertThrows(DeploymentStore.Unavailable.class, () -> nowhere.commit(A, digest, text, PACK_1, graphs));
    }

    @Test
    void aSubscriberIsToldEveryEventAndReconcilesAtEverySubscription() throws Exception {
        var recorder = new Recorder();
        var other = storeOf(namespace, "pod-b");
        opened.add(other);
        var subscriber = new DeploymentSubscriber(other, recorder);
        opened.add(subscriber);
        assertFalse(subscriber.isSubscribed());
        subscriber.start();
        await("the first subscription and its reconcile", subscriber::isReconciled);
        assertEquals(1, recorder.reconciles.get());
        assertNull(subscriber.problem());
        commit(A, PACK_1, A);
        commit(A, PACK_2, A);
        store.remove(A);
        store.announceSync();
        await("four events, got " + recorder.events, () -> recorder.events.size() == 4);
        assertEquals(List.of("add " + A + " pod-a", "update " + A + " pod-a", "delete " + A + " pod-a",
                "sync null pod-a"), recorder.events);
        // the channel is left and joined again, as a connection that drops and returns: a reconcile follows
        subscriber.resubscribe(false);
        await("the subscription to end", () -> !subscriber.isSubscribed());
        assertTrue(subscriber.problem().contains("not subscribed"), subscriber.problem());
        commit(B, PACK_1, B);
        subscriber.resubscribe(true);
        await("the second reconcile", () -> recorder.reconciles.get() == 2 && subscriber.isReconciled());
        assertEquals(4, recorder.events.size(), "the event published while the channel was left is not delivered");
    }

    @Test
    void aReconcileThatEndsAfterItsSubscriptionWasLostChangesNothing() throws Exception {
        var held = new Held();
        var other = storeOf(namespace, "pod-b");
        opened.add(other);
        var subscriber = new DeploymentSubscriber(other, held);
        opened.add(subscriber);
        subscriber.start();
        await("the reconcile of the first subscription", () -> held.entered.get() == 1);
        // the channel is left while that reconcile runs: the instance is not subscribed, and says why
        subscriber.resubscribe(false);
        await("the subscription to end", () -> !subscriber.isSubscribed());
        assertEquals("not subscribed to " + other.describe() + " - left the channel", subscriber.problem());
        // it is joined again, so a second reconcile waits behind the first, which now ends
        subscriber.resubscribe(true);
        await("the second subscription", subscriber::isSubscribed);
        held.end.release();
        await("the reconcile of the second subscription", () -> held.entered.get() == 2);
        // the first reconcile followed a subscription that is gone, so it changed nothing: the instance is
        // not reconciled until the reconcile of the live subscription has finished, and it still says why
        assertFalse(subscriber.isReconciled());
        assertEquals("subscribed to " + other.describe() + ", and the reconcile that follows is not finished",
                subscriber.problem());
        held.end.release();
        await("the second reconcile to end", subscriber::isReconciled);
        assertNull(subscriber.problem());
        // a subscriber that is closed is not subscribed, and says so
        subscriber.close();
        assertFalse(subscriber.isSubscribed());
        assertEquals("not subscribed to " + other.describe() + " - the subscription is closed",
                subscriber.problem());
    }

    @Test
    void aSubscriberTriesAgainUntilRedisIsThereAndAfterItCameBack() throws Exception {
        // a Redis of this test's own, started late - an embedded server, whatever the other tests run on
        int port = 16386;
        var recorder = new Recorder();
        var late = new RedisDeploymentStore(
                () -> new RedisConfig("127.0.0.1", port, "", false, 0, 1000), namespace, "pod-late");
        opened.add(late);
        var subscriber = new DeploymentSubscriber(late, recorder);
        opened.add(subscriber);
        subscriber.start();
        await("the first failed attempt", () -> subscriber.problem().contains(String.valueOf(port)));
        assertFalse(subscriber.isSubscribed());
        assertEquals(0, recorder.reconciles.get());
        // Redis arrives: the subscriber's own retry subscribes, and the reconcile follows
        var server = startRedis(port);
        try {
            await("the subscription after Redis started", subscriber::isReconciled);
            assertEquals(1, recorder.reconciles.get());
            // Redis goes and returns: the client's reconnection subscribes again, and a reconcile follows
            server.stop();
            await("the subscription to drop", () -> !subscriber.isSubscribed());
            assertTrue(subscriber.problem().contains("the connection dropped"), subscriber.problem());
            server = startRedis(port);
            await("the subscription after Redis returned", () -> recorder.reconciles.get() == 2);
            assertTrue(subscriber.isSubscribed());
        } finally {
            subscriber.close();
            late.close();
            server.stop();
        }
    }
}
