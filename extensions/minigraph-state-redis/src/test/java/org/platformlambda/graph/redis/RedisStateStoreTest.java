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

import io.lettuce.core.cluster.SlotHash;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract tests for the Redis state store, exercised THROUGH the event system so the
 * whole path is real: PreLoad auto-registration, MsgPack transit of the persistence
 * envelope, SETEX with native expiry, and atomic GETDEL consumption.
 */
class RedisStateStoreTest extends RedisStateTestBase {
    private static final String PERSIST = "v1.redis.persist.model";
    private static final String RETRIEVE = "v1.redis.retrieve.model";
    private static final String GRAPH_ID = "order-workflow";
    private static final long TIMEOUT = 8000;

    @Test
    void functionsRegisterAutomaticallyFromClasspath() {
        // the deployment story: include the jar and the two functions self-register
        var platform = Platform.getInstance();
        assertTrue(platform.hasRoute(PERSIST), PERSIST + " must self-register");
        assertTrue(platform.hasRoute(RETRIEVE), RETRIEVE + " must self-register");
    }

    @SuppressWarnings("unchecked")
    @Test
    void persistRetrieveRoundTripWithConsume() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        var envelope = sampleEnvelope(cid, 30);
        var stored = request(PERSIST, "put", envelope);
        assertEquals(200, stored.getStatus());
        assertEquals(true, new MultiLevelMap((Map<String, Object>) stored.getBody()).getElement("stored"));
        // native expiry is set, under the graph-scoped key
        var ttl = raw.ttl("graph:" + GRAPH_ID + ":" + cid);
        assertTrue(ttl > 0 && ttl <= 30, "unexpected ttl: " + ttl);
        // retrieve returns the record with full fidelity, including binary values
        var restored = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
        assertEquals(200, restored.getStatus());
        var restoredRecord = new MultiLevelMap((Map<String, Object>) restored.getBody());
        assertEquals("step-1", restoredRecord.getElement("node"));
        assertEquals(42, restoredRecord.getElement("model.amount"));
        assertEquals("approval", restoredRecord.getElement("model.nested.stage"));
        assertArrayEquals(new byte[]{1, 2, 3}, (byte[]) restoredRecord.getElement("model.binary"));
        assertEquals(true, restoredRecord.getElement("run.step-1"));
        // the record is consumed atomically - a duplicate resume finds nothing
        var again = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
        assertEquals(200, again.getStatus());
        assertTrue(((Map<String, Object>) again.getBody()).isEmpty(), "the record must be consumed on read");
        assertNull(raw.get("graph:" + GRAPH_ID + ":" + cid));
    }

    @SuppressWarnings("unchecked")
    @Test
    void sameCorrelationIdIsIsolatedPerGraph() throws TimeoutException {
        // the field scenario: one business transaction crosses multiple domains and
        // subgraphs - each graph suspends under its own record, so the shared business
        // correlation ID never collides across graphs
        var cid = Utility.getInstance().getUuid();
        var parent = sampleEnvelope(cid, 30);
        parent.put("graph", "orchestrator");
        parent.put("node", "dispatch");
        var child = sampleEnvelope(cid, 30);
        child.put("graph", "shipping-path");
        child.put("node", "carrier-checkpoint");
        assertEquals(200, request(PERSIST, "put", parent).getStatus());
        assertEquals(200, request(PERSIST, "put", child).getStatus());
        // consuming the subgraph's record leaves the parent's record untouched
        var restoredChild = request(RETRIEVE, "get", Map.of("cid", cid, "graph", "shipping-path"));
        assertEquals("carrier-checkpoint",
                new MultiLevelMap((Map<String, Object>) restoredChild.getBody()).getElement("node"));
        assertNotNull(raw.get("graph:orchestrator:" + cid),
                "the parent record must survive the subgraph's resume");
        var restoredParent = request(RETRIEVE, "get", Map.of("cid", cid, "graph", "orchestrator"));
        assertEquals("dispatch",
                new MultiLevelMap((Map<String, Object>) restoredParent.getBody()).getElement("node"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void sameCorrelationIdIsIsolatedPerForEachIteration() throws TimeoutException {
        // THE defect this feature exists for: a parent fans out to N copies of ONE subgraph with
        // for_each, and every copy inherits the parent's business correlation ID by design - so
        // without the iteration segment they all write graph:{id}:{cid} and only the last survives,
        // concurrently, at random. Same graph, same cid, different iteration.
        var cid = Utility.getInstance().getUuid();
        var phone = sampleEnvelope(cid, 30);
        phone.put("index", "0");
        phone.put("node", "await-phone-approval");
        var laptop = sampleEnvelope(cid, 30);
        laptop.put("index", "1");
        laptop.put("node", "await-laptop-approval");
        assertEquals(200, request(PERSIST, "put", phone).getStatus());
        assertEquals(200, request(PERSIST, "put", laptop).getStatus());
        // two records, not one - the pre-fix behavior left exactly one
        assertNotNull(raw.get("graph:" + GRAPH_ID + ":" + cid + ":0"));
        assertNotNull(raw.get("graph:" + GRAPH_ID + ":" + cid + ":1"));
        // and each iteration resumes its OWN workflow, not its neighbor's
        var restoredPhone = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID, "index", "0"));
        assertEquals("await-phone-approval",
                new MultiLevelMap((Map<String, Object>) restoredPhone.getBody()).getElement("node"));
        var restoredLaptop = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID, "index", "1"));
        assertEquals("await-laptop-approval",
                new MultiLevelMap((Map<String, Object>) restoredLaptop.getBody()).getElement("node"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void anIndexedRecordDoesNotDisturbTheUnindexedKey() throws TimeoutException {
        // backward compatibility: a single delegation writes the two-segment key it always has,
        // and an indexed sibling neither overwrites nor shadows it
        var cid = Utility.getInstance().getUuid();
        var plain = sampleEnvelope(cid, 30);
        plain.put("node", "single-delegation");
        var indexed = sampleEnvelope(cid, 30);
        indexed.put("index", "0");
        indexed.put("node", "iteration-zero");
        assertEquals(200, request(PERSIST, "put", plain).getStatus());
        assertEquals(200, request(PERSIST, "put", indexed).getStatus());
        assertNotNull(raw.get("graph:" + GRAPH_ID + ":" + cid), "the two-segment key stands");
        // a lookup WITHOUT an index must not find the indexed record, and vice versa
        var restoredPlain = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
        assertEquals("single-delegation",
                new MultiLevelMap((Map<String, Object>) restoredPlain.getBody()).getElement("node"));
        var restoredIndexed = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID, "index", "0"));
        assertEquals("iteration-zero",
                new MultiLevelMap((Map<String, Object>) restoredIndexed.getBody()).getElement("node"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void aChangedIterationCountMissesRatherThanRestoringTheWrongItem() throws TimeoutException {
        // the declared constraint's failure mode, pinned: an item inserted or removed shifts
        // positions, and the shifted iteration simply finds nothing and starts fresh. A miss is
        // already defined behavior (model.run=fresh) - what must never happen is a silent hit
        // on another item's record.
        var cid = Utility.getInstance().getUuid();
        var suspended = sampleEnvelope(cid, 30);
        suspended.put("index", "1");
        suspended.put("node", "await-approval");
        assertEquals(200, request(PERSIST, "put", suspended).getStatus());
        var shifted = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID, "index", "2"));
        assertEquals(200, shifted.getStatus());
        assertTrue(((Map<String, Object>) shifted.getBody()).isEmpty(),
                "a shifted position must MISS, never restore another item's state");
    }

    @SuppressWarnings("unchecked")
    @Test
    void scriptedConsumeGivesTheSameContractOnPre62Servers() throws TimeoutException {
        // enterprise Redis versions are outside our control (managed AWS/Azure/GCP servers; the
        // redis-standalone Windows binary is 5.0.14): the pre-6.2 strategy replaces GETDEL with one
        // script that pairs GET with DEL. A script works on every server and on a Redis Cluster, so
        // the fallback is exercised for real against the server under test - same contract, both
        // strategies.
        RedisStateConnection.overrideConsumeStrategy(false);
        try {
            var cid = Utility.getInstance().getUuid();
            assertEquals(200, request(PERSIST, "put", sampleEnvelope(cid, 30)).getStatus());
            var restored = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
            assertEquals(200, restored.getStatus());
            var restoredRecord = new MultiLevelMap((Map<String, Object>) restored.getBody());
            assertEquals("step-1", restoredRecord.getElement("node"));
            assertArrayEquals(new byte[]{1, 2, 3}, (byte[]) restoredRecord.getElement("model.binary"));
            // consumed atomically by the script - a duplicate resume finds nothing
            var again = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
            assertEquals(200, again.getStatus());
            assertTrue(((Map<String, Object>) again.getBody()).isEmpty(),
                    "the record must be consumed on read by the scripted strategy");
            assertNull(raw.get("graph:" + GRAPH_ID + ":" + cid));
        } finally {
            RedisStateConnection.overrideConsumeStrategy(true);
        }
    }

    @Test
    void theStoreFollowsTheTopologyOfItsServer() throws TimeoutException {
        // the store connects on its first command, so make one, then compare what it chose with what
        // the server says of itself. With the embedded server that is a regular Redis; with
        // -Dstate.test.redis pointing at a cluster node it is a Redis Cluster.
        var cid = Utility.getInstance().getUuid();
        assertEquals(200, request(PERSIST, "put", sampleEnvelope(cid, 30)).getStatus());
        assertEquals(200, request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID)).getStatus());
        var reported = raw.info("cluster").contains("cluster_enabled:1");
        assertEquals(reported, clusterServer, "the test's own connection follows the server");
        assertEquals(reported, RedisStateConnection.cluster(), "the store follows the server");
    }

    @SuppressWarnings("unchecked")
    @Test
    void recordsRoundTripWhereverTheirKeysLive() throws TimeoutException {
        // forty correlation ids give forty keys. On a regular Redis they live on one server; on a
        // Redis Cluster their slots belong to different nodes, and every command must reach the node
        // that owns its key - for the write, for the read from outside, and for both consume strategies.
        var util = Utility.getInstance();
        var slots = new HashSet<Integer>();
        for (int i = 0; i < 40; i++) {
            var cid = util.getUuid();
            var key = "graph:" + GRAPH_ID + ":" + cid;
            slots.add(SlotHash.getSlot(key));
            RedisStateConnection.overrideConsumeStrategy(i % 2 == 0);
            try {
                assertEquals(200, request(PERSIST, "put", sampleEnvelope(cid, 30)).getStatus());
                assertNotNull(raw.get(key), "the record is readable on the node that holds it");
                var restored = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
                assertEquals(200, restored.getStatus());
                assertEquals("step-1", ((Map<String, Object>) restored.getBody()).get("node"));
                assertNull(raw.get(key), "the record is consumed");
            } finally {
                RedisStateConnection.overrideConsumeStrategy(true);
            }
        }
        // forty random keys in one slot of 16384 would make the test say nothing about a cluster
        assertTrue(slots.size() > 30, "the keys are spread over the slots: " + slots.size());
    }

    @Test
    void redisVersionIsExtractedFromInfoOutput() {
        assertEquals("6.2.7", RedisStateConnection.redisVersion(
                "# Server\r\nredis_version:6.2.7\r\nredis_mode:standalone\r\n"));
        assertEquals("5.0.14.1", RedisStateConnection.redisVersion("redis_version:5.0.14.1\r\n"));
        assertEquals("unknown", RedisStateConnection.redisVersion("# Server\r\nredis_mode:standalone\r\n"));
    }

    @Test
    void getdelNeedsRedis62OrLater() {
        assertTrue(RedisStateConnection.supportsGetdel("6.2.0"));
        assertTrue(RedisStateConnection.supportsGetdel("6.2.7"));
        assertTrue(RedisStateConnection.supportsGetdel("7.4.1"));
        assertTrue(RedisStateConnection.supportsGetdel("8.0"));
        assertFalse(RedisStateConnection.supportsGetdel("6.0.9"));
        assertFalse(RedisStateConnection.supportsGetdel("5.0.14.1"));   // the Windows binary
        assertFalse(RedisStateConnection.supportsGetdel("3.0.504"));
        // an unparseable version selects the scripted fallback, which works everywhere
        assertFalse(RedisStateConnection.supportsGetdel("unknown"));
        assertFalse(RedisStateConnection.supportsGetdel("x.y.z"));
        assertFalse(RedisStateConnection.supportsGetdel("7"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void absentCorrelationIdIsANormalEmptyResult() throws TimeoutException {
        var response = request(RETRIEVE, "get",
                Map.of("cid", Utility.getInstance().getUuid(), "graph", GRAPH_ID));
        assertEquals(200, response.getStatus());
        assertTrue(((Map<String, Object>) response.getBody()).isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void expiredRecordIsGone() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        assertEquals(200, request(PERSIST, "put", sampleEnvelope(cid, 1)).getStatus());
        Utility.getInstance().sleep(1300);
        var response = request(RETRIEVE, "get", Map.of("cid", cid, "graph", GRAPH_ID));
        assertEquals(200, response.getStatus());
        assertTrue(((Map<String, Object>) response.getBody()).isEmpty(), "the record must expire natively");
    }

    @Test
    void wrongRequestTypeIsRejected() throws TimeoutException {
        var response = request(PERSIST, "get", sampleEnvelope(Utility.getInstance().getUuid(), 30));
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Type must be put"));
    }

    @Test
    void missingCorrelationIdIsRejected() throws TimeoutException {
        var response = request(PERSIST, "put", Map.of("ttl", 30));
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Missing cid"));
    }

    @Test
    void missingGraphIdIsRejected() throws TimeoutException {
        // a cid-only record would collapse every graph's records into one shared key
        // space - both store functions fail fast so the contract violation is loud
        var stored = request(PERSIST, "put",
                Map.of("cid", Utility.getInstance().getUuid(), "ttl", 30));
        assertNotEquals(200, stored.getStatus());
        assertTrue(String.valueOf(stored.getBody()).contains("Missing graph"));
        var restored = request(RETRIEVE, "get", Map.of("cid", Utility.getInstance().getUuid()));
        assertNotEquals(200, restored.getStatus());
        assertTrue(String.valueOf(restored.getBody()).contains("Missing graph"));
    }

    @Test
    void invalidTtlIsRejected() throws TimeoutException {
        var response = request(PERSIST, "put",
                Map.of("cid", Utility.getInstance().getUuid(), "graph", GRAPH_ID));
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Invalid ttl"));
    }

    private Map<String, Object> sampleEnvelope(String cid, int ttlSeconds) {
        var model = new HashMap<String, Object>();
        model.put("amount", 42);
        model.put("binary", new byte[]{1, 2, 3});
        model.put("nested", Map.of("stage", "approval"));
        var envelope = new HashMap<String, Object>();
        envelope.put("cid", cid);
        envelope.put("graph", GRAPH_ID);
        envelope.put("node", "step-1");
        envelope.put("ttl", ttlSeconds);
        envelope.put("model", model);
        envelope.put("seen", Map.of("root", true, "resume", true, "step-1", true));
        envelope.put("run", Map.of("resume", true, "step-1", true));
        return envelope;
    }

    private EventEnvelope request(String route, String type, Map<String, Object> body) throws TimeoutException {
        var po = PostOffice.trackable("unit.test", Utility.getInstance().getUuid(), "TEST /state/store");
        var event = new EventEnvelope().setTo(route).setHeader("type", type).setBody(body);
        return po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
    }
}
