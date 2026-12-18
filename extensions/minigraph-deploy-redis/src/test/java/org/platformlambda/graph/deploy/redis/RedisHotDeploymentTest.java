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

import com.accenture.minigraph.models.CompiledGraphs;
import com.accenture.minigraph.start.EngineRestart;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.Utility;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * One instance of a graph application - the engine booted with {@code graph.hot.store=redis}, its store
 * installed and its subscription started by the extension's own start-up classes - beside another instance
 * of the same application, which here is a second store and a second subscriber over the same Redis.
 */
class RedisHotDeploymentTest extends RedisDeployTestBase {
    private static final long TIMEOUT = 8000;
    private static final String STORE = "redis graphset:{" + APP_NAMESPACE + "}";
    private static final String JSON = "application/json";
    private static final byte[] NOTHING = "{}".getBytes(StandardCharsets.UTF_8);
    private final List<AutoCloseable> opened = new ArrayList<>();
    private final List<String> heard = new CopyOnWriteArrayList<>();
    private RedisDeploymentStore other;

    @BeforeEach
    void anotherInstance() throws Exception {
        await("this instance to be subscribed and reconciled", () -> healthStatus() == 200);
        other = storeOf(APP_NAMESPACE, "pod-other");
        opened.add(other);
        var subscriber = new DeploymentSubscriber(other, new DeploymentSubscriber.Target() {
            @Override
            public void reconcile() {
                // the other instance is only listened to
            }

            @Override
            public void event(String op, String set, String origin) {
                heard.add(op + " " + set + " " + origin);
            }
        });
        opened.add(subscriber);
        subscriber.start();
        await("the other instance's subscription", subscriber::isReconciled);
    }

    @AfterEach
    void leaveNothing() throws Exception {
        var subscriber = RedisDeployment.subscriber();
        if (!subscriber.isSubscribed()) {
            subscriber.resubscribe(true);
        }
        await("the subscription after the test", subscriber::isReconciled);
        // the store holds nothing, and a sync leaves this instance with nothing
        clear(APP_NAMESPACE);
        assertEquals(200, post("/api/graph-set/sync", NOTHING, JSON).status());
        for (var resource : opened) {
            resource.close();
        }
    }

    private static EventEnvelope health() {
        try {
            var po = PostOffice.trackable("unit.test", Utility.getInstance().getUuid(), "TEST /deployment/health");
            var event = new EventEnvelope().setTo(DeploymentHealth.ROUTE).setHeader("type", "health");
            return po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static int healthStatus() {
        return health().getStatus();
    }

    private static int statusOf(String graphId) {
        try {
            return run(graphId).status();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String bodyOf(String graphId) {
        try {
            return run(graphId).body();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void commitElsewhere(String set, String version, byte[] bytes, String... subgraphs) throws Exception {
        List<String> graphs = new ArrayList<>(List.of(set));
        graphs.addAll(List.of(subgraphs));
        var digest = sha256(bytes);
        other.commit(set, digest, recordText(set, version, digest, graphs), bytes, graphs);
    }

    /** This instance leaves the channel, as when its connection is cut: it hears nothing until it joins again. */
    private static void cutTheSubscription() throws InterruptedException {
        var subscriber = RedisDeployment.subscriber();
        subscriber.resubscribe(false);
        await("the subscription to end", () -> !subscriber.isSubscribed());
    }

    private static void joinAgain() throws InterruptedException {
        var subscriber = RedisDeployment.subscriber();
        subscriber.resubscribe(true);
        await("the reconcile after the subscription", subscriber::isReconciled);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> statusBySet() throws Exception {
        var list = get("/api/graph-set/deployed");
        assertEquals(200, list.status(), list.body());
        assertEquals(STORE, list.json().get("store"));
        Map<String, String> result = new TreeMap<>();
        for (var row : (List<Map<String, Object>>) list.json().get("sets")) {
            result.put(String.valueOf(row.get("set")), String.valueOf(row.get("status")));
        }
        return result;
    }

    @Test
    void aSetDeployedHereIsCommittedToTheStoreAndAnnouncedToTheOthers() throws Exception {
        var set = "it-deploy";
        var origin = Platform.getInstance().getOrigin();
        var first = pack(set, "1", "one");
        var deployed = deploy(first);
        assertEquals(200, deployed.status(), deployed.body());
        assertEquals(true, deployed.json().get("changed"));
        assertEquals("one", bodyOf(set));
        // the store holds the package and the record, where another instance reads them
        assertArrayEquals(first, other.packOf(set));
        assertTrue(other.recordOf(set).contains(sha256(first)));
        await("the add, heard " + heard, () -> heard.size() == 1);
        assertEquals("add " + set + " " + origin, heard.getFirst());
        // the same bytes again change nothing and announce nothing; a new version is an update
        assertEquals(false, deploy(first).json().get("changed"));
        var second = pack(set, "2", "two");
        var replaced = deploy(second);
        assertEquals(Map.of("version", "1", "sha256", sha256(first)), replaced.json().get("replaced"));
        assertEquals("two", bodyOf(set));
        await("the update, heard " + heard, () -> heard.size() == 2);
        assertEquals("update " + set + " " + origin, heard.get(1));
        assertEquals(Map.of(set, "deployed"), statusBySet());
        // an undeploy removes the store's entry and is announced
        var removed = post("/api/graph-set/undeploy/" + set, NOTHING, JSON);
        assertEquals(200, removed.status(), removed.body());
        assertNull(other.recordOf(set));
        assertNull(other.packOf(set));
        await("the delete, heard " + heard, () -> heard.size() == 3);
        assertEquals("delete " + set + " " + origin, heard.get(2));
        assertEquals(404, statusOf(set));
        assertEquals(404, post("/api/graph-set/undeploy/" + set, NOTHING, JSON).status());
    }

    @Test
    void aSetAnotherInstanceCommitsIsLoadedHereThenReplacedThenRemoved() throws Exception {
        var set = "it-follow";
        commitElsewhere(set, "1", pack(set, "1", "one"));
        await("the set to be served here", () -> statusOf(set) == 200);
        assertEquals("one", bodyOf(set));
        assertEquals(Map.of(set, "deployed"), statusBySet());
        commitElsewhere(set, "2", pack(set, "2", "two"));
        await("the new version to be served here", () -> "two".equals(bodyOf(set)));
        other.remove(set);
        await("the set to be gone here", () -> statusOf(set) == 404);
        assertEquals(Map.of(), statusBySet());
    }

    @Test
    void aGraphIdAnotherInstancesSetOwnsIsRefusedByTheStore() throws Exception {
        var first = "it-own-a";
        var second = "it-own-b";
        var shared = "it-own-shared";
        // this instance does not hear of the other's deployment, so its own registry does not hold the owner
        cutTheSubscription();
        commitElsewhere(first, "1", pack(first, "1", "a", shared), shared);
        var refused = deploy(pack(second, "1", "b", shared));
        assertEquals(409, refused.status(), refused.body());
        assertEquals("graph id " + shared + " is owned by set " + first + " in " + STORE,
                refused.json().get("message"));
        assertNull(other.recordOf(second));
        assertEquals(404, statusOf(second));
        // joined again, this instance loads the owner
        joinAgain();
        assertEquals("a", bodyOf(first));
    }

    @Test
    void aDeleteMissedWhileTheSubscriptionWasCutKeepsTheSetUntilASync() throws Exception {
        var set = "it-missed";
        assertEquals(200, deploy(pack(set, "1", "kept")).status());
        cutTheSubscription();
        other.remove(set);
        joinAgain();
        // the reconcile loads and never removes: a deletion this instance missed and a lost store look the same
        assertEquals("kept", bodyOf(set));
        assertEquals(Map.of(set, "deployed on this instance only - the store holds no record of it"),
                statusBySet());
        // the health function reports the difference, and the application's health endpoint stays up
        var differs = health();
        assertEquals(503, differs.getStatus());
        assertEquals("this instance differs from " + STORE + " - refused [], running without a record in the"
                + " store [" + set + "]; read GET /api/graph-set/deployed, then POST /api/graph-set/sync",
                differs.getError());
        assertEquals(200, get("/health").status());
        // the administrator's sync, issued on another instance and announced to this one
        other.announceSync();
        await("the set to be removed by the sync", () -> statusOf(set) == 404);
        assertEquals(200, healthStatus());
    }

    @Test
    void aStoreThatLostItsSetsRemovesNothingUntilTheSyncEntryIsCalled() throws Exception {
        var one = "it-lost-a";
        var two = "it-lost-b";
        assertEquals(200, deploy(pack(one, "1", "a")).status());
        assertEquals(200, deploy(pack(two, "1", "b")).status());
        // the store comes back empty, and nothing is announced
        clear(APP_NAMESPACE);
        cutTheSubscription();
        joinAgain();
        assertEquals("a", bodyOf(one));
        assertEquals("b", bodyOf(two));
        heard.clear();
        var sync = post("/api/graph-set/sync", NOTHING, JSON);
        assertEquals(200, sync.status(), sync.body());
        assertEquals(List.of(one, two), sync.json().get("removed"));
        assertEquals(List.of(), sync.json().get("loaded"));
        assertEquals(List.of(), sync.json().get("replaced"));
        assertEquals(Map.of(), sync.json().get("refused"));
        assertEquals(STORE, sync.json().get("store"));
        assertEquals(404, statusOf(one));
        assertEquals(404, statusOf(two));
        // every instance is told
        await("the sync, heard " + heard, () -> !heard.isEmpty());
        assertEquals("sync null " + Platform.getInstance().getOrigin(), heard.getFirst());
    }

    @Test
    void theHealthFunctionFollowsTheSubscription() throws Exception {
        var healthy = health();
        assertEquals(200, healthy.getStatus());
        assertEquals(Map.of("status", "subscribed and reconciled", "store", STORE), healthy.getBody());
        var po = PostOffice.trackable("unit.test", Utility.getInstance().getUuid(), "TEST /deployment/info");
        var info = po.asyncRequest(new EventEnvelope().setTo(DeploymentHealth.ROUTE).setHeader("type", "info"),
                TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
        assertEquals(Map.of("service", "graph.deployment", "href", STORE), info.getBody());
        cutTheSubscription();
        var cut = health();
        assertEquals(503, cut.getStatus());
        assertEquals("not subscribed to " + STORE + " - left the channel", cut.getError());
        joinAgain();
        assertEquals(200, healthStatus());
    }

    @Test
    void redisStoppedWhileTheInstanceRuns() throws Exception {
        assumeTrue(stoppable, "this test stops and starts Redis");
        var set = "it-outage";
        assertEquals(200, deploy(pack(set, "1", "served")).status());
        var unreachable = "the deployment store cannot be reached - Redis at " + redisHost + ":" + redisPort;
        stopRedis();
        try {
            await("the subscription to drop", () -> !RedisDeployment.subscriber().isSubscribed());
            // the instance serves what it has, and an unknown id is 404: it has read the store before
            assertEquals("served", bodyOf(set));
            assertEquals(404, statusOf("it-outage-unknown"));
            // every entry is refused with the reason
            var deploy = deploy(pack("it-outage-new", "1", "new"));
            assertEquals(503, deploy.status(), deploy.body());
            assertTrue(String.valueOf(deploy.json().get("message")).startsWith(unreachable), deploy.body());
            assertEquals(404, statusOf("it-outage-new"));
            assertEquals(503, post("/api/graph-set/undeploy/" + set, NOTHING, JSON).status());
            assertEquals(503, get("/api/graph-set/deployed").status());
            assertEquals(503, post("/api/graph-set/sync", NOTHING, JSON).status());
            assertEquals(503, healthStatus());
            assertEquals(200, get("/health").status());
        } finally {
            restartRedis();
        }
        // the Redis client reconnects and subscribes again, and the reconcile follows
        await("the subscription after Redis returned", () -> healthStatus() == 200);
        assertEquals("served", bodyOf(set));
        assertEquals(200, deploy(pack("it-outage-new", "1", "new")).status());
        assertEquals("new", bodyOf("it-outage-new"));
    }

    @Test
    void anInstanceThatStartsWhileRedisIsDownGetsItsSetsWhenRedisReturns() throws Exception {
        assumeTrue(stoppable, "this test stops and starts Redis");
        var set = "it-start";
        assertEquals(200, deploy(pack(set, "1", "started")).status());
        stopRedis();
        try {
            await("the subscription to drop", () -> !RedisDeployment.subscriber().isSubscribed());
            // a new process: an empty registry, and the start-up steps with a store that cannot be read
            CompiledGraphs.removeGraph(set);
            EngineRestart.restart();
            var pending = run(set);
            assertEquals(503, pending.status(), pending.body());
            assertEquals("this instance has not yet read its deployment store (" + STORE
                    + ") - its hot-deployed graphs are not registered yet, retry", pending.json().get("message"));
            assertEquals(503, statusOf("it-start-unknown"));
        } finally {
            restartRedis();
        }
        // the subscription is established again, the reconcile loads the set, and an unknown id is 404
        await("the set after Redis returned", () -> statusOf(set) == 200);
        assertEquals("started", bodyOf(set));
        assertEquals(404, statusOf("it-start-unknown"));
    }
}
