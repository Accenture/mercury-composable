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

package com.accenture.minigraph.start;

import com.accenture.minigraph.common.GraphSet;
import com.accenture.minigraph.models.CompiledGraphs;
import com.accenture.minigraph.start.HotDeployment.Refused;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.serializers.CanonicalPackager;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hot deployment with a deployment store in place of the shared folder (RFC-0021, WP1): the engine's side of the
 * seam, over a store double in memory. A deployment is committed to the store between the gate and the swap; a
 * store that cannot be reached refuses and leaves nothing; an instance's own reconcile loads and never removes;
 * a sync removes; an announcement is confirmed against the store; and an unknown graph id is 503 until the
 * instance has read the store, 404 from then on. Each test uses a folder and graph ids of its own.
 */
class HotDeploymentStoreTest {
    private static final long TIMEOUT = 10000;
    private static final String UNREACHABLE = "the deployment store cannot be reached";
    private static String target;
    private final List<String> registered = new ArrayList<>();
    private final MemoryStore store = new MemoryStore();
    @TempDir
    Path tmp;
    private String hotLocation;

    /**
     * The store double: two maps and the list of what it announced. A commit notes whether the set was served
     * already when it ran, which is how a test sees that the commit comes before the swap.
     */
    static final class MemoryStore implements DeploymentStore {
        private final Map<String, String> records = new TreeMap<>();
        private final Map<String, byte[]> packs = new HashMap<>();
        private final Map<String, String> owners = new HashMap<>();
        private final List<String> announced = new ArrayList<>();
        private final Map<String, Boolean> servedAtCommit = new HashMap<>();
        private boolean down;

        private void reach() throws Unavailable {
            if (down) {
                throw new Unavailable("connection refused by the test's store");
            }
        }

        @Override
        public String describe() {
            return "memory:unit-test";
        }

        @Override
        public Map<String, String> records() throws Unavailable {
            reach();
            return new TreeMap<>(records);
        }

        @Override
        public String recordOf(String set) throws Unavailable {
            reach();
            return records.get(set);
        }

        @Override
        public byte[] packOf(String set) throws Unavailable {
            reach();
            return packs.get(set);
        }

        @Override
        public String commit(String set, String sha256, String recordText, byte[] pack, List<String> graphs)
                throws Unavailable, Conflict {
            reach();
            Map<String, String> taken = new TreeMap<>();
            for (var id : graphs) {
                var owner = owners.get(id);
                if (owner != null && !owner.equals(set)) {
                    taken.put(id, owner);
                }
            }
            if (!taken.isEmpty()) {
                throw new Conflict(taken);
            }
            servedAtCommit.put(set, CompiledGraphs.graphExists(set));
            var before = records.get(set);
            if (before != null && before.contains(sha256)) {
                return before;
            }
            owners.values().removeIf(set::equals);
            graphs.forEach(id -> owners.put(id, set));
            packs.put(set, pack);
            records.put(set, recordText);
            announced.add((before == null? "add " : "update ") + set);
            return before;
        }

        @Override
        public String remove(String set) throws Unavailable {
            reach();
            var before = records.remove(set);
            if (before != null) {
                packs.remove(set);
                owners.values().removeIf(set::equals);
                announced.add("delete " + set);
            }
            return before;
        }

        @Override
        public void announceSync() throws Unavailable {
            reach();
            announced.add("sync");
        }

        /** The store loses a set, and nothing is announced - as when the store's data is lost. */
        private void lose(String set) {
            records.remove(set);
            packs.remove(set);
            owners.values().removeIf(set::equals);
        }

        /** Another instance's deployment arrives in this store, and this instance has not heard of it. */
        private void take(MemoryStore other, String set) {
            records.put(set, other.records.get(set));
            packs.put(set, other.packs.get(set));
            owners.values().removeIf(set::equals);
            other.owners.forEach((id, owner) -> {
                if (owner.equals(set)) {
                    owners.put(id, set);
                }
            });
        }
    }

    @BeforeAll
    static void setup() {
        PlaygroundLoader.main(new String[0]);
        target = "http://localhost:" + AppConfigReader.getInstance().getProperty("rest.server.port");
    }

    @BeforeEach
    void startWithTheStore() {
        hotLocation = "file:" + tmp.resolve("deploy");
        startAnInstance(store, hotLocation);
        assertTrue(HotDeployment.isEnabled());
        assertEquals("memory:unit-test", HotDeployment.storeDescription());
    }

    @AfterEach
    void forgetTheTestGraphs() {
        // the registry is shared by every test in this JVM
        registered.forEach(CompiledGraphs::removeGraph);
        HotDeployment.setStore(null);
        HotDeployment.reset();
    }

    /** The startup sequence of an instance: the store installed, configured before the manifests, read after. */
    private static void startAnInstance(DeploymentStore deploymentStore, String location) {
        HotDeployment.setStore(deploymentStore);
        HotDeployment.configure(true, location, 0);
        HotDeployment.reconcileAll();
    }

    /** Another instance of the application: its own empty working copy, and a registry without the sets. */
    private void becomeAnotherInstance(DeploymentStore deploymentStore, String folderName, String... ids) {
        for (var id : ids) {
            CompiledGraphs.removeGraph(id);
        }
        hotLocation = "file:" + tmp.resolve(folderName);
        startAnInstance(deploymentStore, hotLocation);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> graph(String id, String answer) {
        return SimpleMapper.getInstance().getMapper().readValue("""
                {"nodes": [
                  {"alias": "root", "types": ["Root"],
                   "properties": {"purpose": "a set deployed through a store", "name": "%s"}},
                  {"alias": "end", "types": ["End"],
                   "properties": {"skill": "graph.data.mapper", "mapping": ["text(%s) -> output.body"]}}],
                 "connections": [{"source": "root", "target": "end",
                                  "relations": [{"type": "done", "properties": {}}]}]}
                """.formatted(id, answer), Map.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> graphWithoutEnd(String id) {
        return SimpleMapper.getInstance().getMapper().readValue("""
                {"nodes": [{"alias": "root", "types": ["Root"],
                            "properties": {"purpose": "no end node", "name": "%s"}}],
                 "connections": []}
                """.formatted(id), Map.class);
    }

    private static byte[] pack(String setName, String version, String answer) {
        Map<String, Map<String, Object>> graphs = new LinkedHashMap<>();
        graphs.put(setName, graph(setName, answer));
        return GraphSet.pack(setName, Map.of("version", version), graphs);
    }

    /** A set that holds its main graph and one subgraph. */
    private static byte[] packWith(String setName, String subgraph) {
        Map<String, Map<String, Object>> graphs = new LinkedHashMap<>();
        graphs.put(setName, graph(setName, "main"));
        graphs.put(subgraph, graph(subgraph, "sub"));
        return GraphSet.pack(setName, Map.of("version", "1"), graphs);
    }

    private HotDeployment.Deployment deploy(byte[] bytes, String id) throws Refused {
        registered.add(id);
        return HotDeployment.deploy(bytes, null);
    }

    private Path folder() {
        return Path.of(hotLocation.substring("file:".length()));
    }

    private static EventEnvelope run(String graphId) throws Exception {
        var request = new AsyncHttpRequest().setMethod("POST").setTargetHost(target)
                .setUrl("/api/graph/" + graphId).setBody(Map.of())
                .setHeader("Content-Type", "application/json").setHeader("Accept", "application/json");
        var po = PostOffice.trackable("unit.test", String.format("%032x", graphId.hashCode()),
                "TEST /graph/" + graphId);
        return po.asyncRequest(new EventEnvelope().setTo("async.http.request").setBody(request), TIMEOUT)
                .await(TIMEOUT, TimeUnit.MILLISECONDS);
    }

    private static List<String> filesIn(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private static Map<String, String> statusBySet() throws Refused {
        Map<String, String> result = new TreeMap<>();
        HotDeployment.list().forEach(row -> result.put(row.set(), row.status()));
        return result;
    }

    /**
     * This instance runs version 1 of one set and a second set; the store holds version 2 of the first, a third
     * set this instance never heard of, and no record of the second. The store's other content was deployed by
     * another instance, into a store of its own, and arrives here unannounced.
     */
    private void divergeFromTheStore(String kept, String onlyHere, String onlyInStore) throws Refused {
        var elsewhere = new MemoryStore();
        becomeAnotherInstance(elsewhere, "elsewhere");
        deploy(pack(kept, "2", "v2"), kept);
        deploy(pack(onlyInStore, "1", "new"), onlyInStore);
        becomeAnotherInstance(store, "here", kept, onlyInStore);
        deploy(pack(kept, "1", "v1"), kept);
        deploy(pack(onlyHere, "1", "local"), onlyHere);
        store.take(elsewhere, kept);
        store.take(elsewhere, onlyInStore);
        store.lose(onlyHere);
    }

    @Test
    void aDeploymentIsCommittedToTheStoreBeforeItIsServed() throws Exception {
        var id = "unit-store-first";
        var bytes = pack(id, "1", "first");
        var deployment = deploy(bytes, id);
        assertTrue(deployment.changed());
        assertNull(deployment.replaced());
        // the commit ran while the set was not yet served: the swap follows it
        assertEquals(Boolean.FALSE, store.servedAtCommit.get(id));
        assertArrayEquals(bytes, store.packs.get(id));
        assertTrue(store.records.get(id).contains(deployment.sha256()));
        assertEquals(List.of("add " + id), store.announced);
        assertEquals("first", run(id).getBody());
        // this instance's own record is the text the store holds
        assertEquals(store.records.get(id), Files.readString(HotDeployment.recordPath(folder(), id)));
        // the same bytes again: the store's record decides, nothing is written and nothing announced
        var again = deploy(bytes, id);
        assertFalse(again.changed());
        assertEquals(List.of("add " + id), store.announced);
        // another version: the store's previous record is what it replaced
        var next = deploy(pack(id, "2", "second"), id);
        assertTrue(next.changed());
        assertEquals("1", next.replaced().version());
        assertEquals(deployment.sha256(), next.replaced().sha256());
        assertEquals(List.of("add " + id, "update " + id), store.announced);
        assertEquals("second", run(id).getBody());
    }

    @Test
    void aStoreThatCannotBeReachedRefusesAndLeavesNothing() throws Exception {
        var id = "unit-store-refused";
        var bytes = pack(id, "1", "x");
        store.down = true;
        var refused = assertThrows(Refused.class, () -> deploy(bytes, id));
        assertEquals(503, refused.getStatus());
        assertTrue(refused.getMessage().contains(UNREACHABLE), refused.getMessage());
        assertFalse(CompiledGraphs.graphExists(id));
        assertEquals(List.of(), filesIn(folder()));
        assertTrue(store.records.isEmpty());
        assertTrue(store.announced.isEmpty());
        // a set that is served keeps being served while the store is away, and no change is taken
        store.down = false;
        deploy(bytes, id);
        store.down = true;
        assertEquals(503, assertThrows(Refused.class, () -> HotDeployment.undeploy(id)).getStatus());
        assertEquals(503, assertThrows(Refused.class, HotDeployment::list).getStatus());
        assertEquals(503, assertThrows(Refused.class, HotDeployment::sync).getStatus());
        assertEquals("x", run(id).getBody());
        assertEquals(List.of("add " + id), store.announced);
    }

    @Test
    void aSetTheGateRefusesNeverReachesTheStore() throws Exception {
        var id = "unit-store-half";
        var noEnd = "unit-store-half-no-end";
        // packed without the packager's own check, so the refusal is the deployment gate's
        var builder = CanonicalPackager.builder().manifest(GraphSet.SET, id);
        builder.add(id + ".json", graph(id, "x"));
        builder.add(noEnd + ".json", graphWithoutEnd(noEnd));
        var bytes = builder.build();
        var refused = assertThrows(Refused.class, () -> deploy(bytes, id));
        assertEquals(400, refused.getStatus());
        assertTrue(refused.getMessage().contains(noEnd), refused.getMessage());
        assertTrue(store.servedAtCommit.isEmpty());
        assertTrue(store.records.isEmpty());
        assertEquals(List.of(), filesIn(folder()));
        assertFalse(CompiledGraphs.graphExists(id));
    }

    @Test
    void anUndeploymentIsTheStoresAndIsAnnounced() throws Exception {
        var id = "unit-store-gone";
        deploy(pack(id, "1", "x"), id);
        var removed = HotDeployment.undeploy(id);
        assertEquals(List.of(id), removed.graphs());
        assertEquals("1", removed.version());
        assertFalse(store.records.containsKey(id));
        assertFalse(store.packs.containsKey(id));
        assertEquals(List.of("add " + id, "delete " + id), store.announced);
        assertEquals(404, run(id).getStatus());
        assertEquals(List.of(), filesIn(folder()));
        // the store holds no record of it: 404, and nothing announced
        assertEquals(404, assertThrows(Refused.class, () -> HotDeployment.undeploy(id)).getStatus());
        assertEquals(2, store.announced.size());
    }

    @Test
    void anotherInstanceLoadsFromTheStoreWhenItStarts() throws Exception {
        var id = "unit-store-started";
        deploy(pack(id, "3", "from the store"), id);
        becomeAnotherInstance(store, "second", id);
        // nothing was announced to it and its folder was empty: the start read the store
        var set = CompiledGraphs.getGraphSet(id);
        assertEquals("3", set == null? null : set.version());
        assertEquals("from the store", run(id).getBody());
        assertEquals(List.of(id + ".deployed.yaml", id + ".json", id + ".pack"), filesIn(folder()));
        assertEquals(Map.of(id, "deployed"), statusBySet());
    }

    @Test
    void anInstancesOwnReconcileLoadsAndNeverRemoves() throws Exception {
        var kept = "unit-store-rec-kept";
        var onlyHere = "unit-store-rec-here";
        var onlyInStore = "unit-store-rec-store";
        divergeFromTheStore(kept, onlyHere, onlyInStore);
        assertEquals(Map.of(kept, "not deployed - this instance runs another version (SHA-256 "
                        + GraphSetLoader.sha256(pack(kept, "1", "v1")) + ")",
                onlyInStore, "not deployed - not registered on this instance",
                onlyHere, "deployed on this instance only - the store holds no record of it"), statusBySet());
        var result = HotDeployment.reconcileWithStore();
        assertEquals(List.of(onlyInStore), result.loaded());
        assertEquals(List.of(kept), result.replaced());
        assertEquals(List.of(), result.removed());
        assertEquals(List.of(onlyHere), result.unknown());
        assertEquals("v2", run(kept).getBody());
        assertEquals("new", run(onlyInStore).getBody());
        // the set the store lost is kept: a deletion this instance missed and a lost store look the same
        assertEquals("local", run(onlyHere).getBody());
        // a second pass finds nothing to do
        var again = HotDeployment.reconcileWithStore();
        assertEquals(List.of(), again.loaded());
        assertEquals(List.of(), again.replaced());
    }

    @Test
    void aSyncMakesTheInstanceEqualToTheStore() throws Exception {
        var kept = "unit-store-sync-kept";
        var onlyHere = "unit-store-sync-here";
        var onlyInStore = "unit-store-sync-store";
        divergeFromTheStore(kept, onlyHere, onlyInStore);
        store.announced.clear();
        var result = HotDeployment.sync();
        assertEquals(List.of("sync"), store.announced);
        assertEquals(List.of(onlyInStore), result.loaded());
        assertEquals(List.of(kept), result.replaced());
        assertEquals(List.of(onlyHere), result.removed());
        assertEquals(List.of(), result.unknown());
        assertEquals(Map.of(), result.refused());
        assertEquals("v2", run(kept).getBody());
        assertEquals("new", run(onlyInStore).getBody());
        assertEquals(404, run(onlyHere).getStatus());
        assertFalse(Files.exists(folder().resolve(onlyHere + ".pack")));
        assertEquals(Map.of(kept, "deployed", onlyInStore, "deployed"), statusBySet());
    }

    @Test
    void anAnnouncementIsConfirmedAgainstTheStore() throws Exception {
        var id = "unit-store-event";
        deploy(pack(id, "1", "v1"), id);
        // a delete that a new deployment of the name has overtaken: the store holds a record, the set stays
        HotDeployment.onEvent("delete", id);
        assertEquals("v1", run(id).getBody());
        // an add for a set the store does not hold, and an operation nobody knows: nothing
        HotDeployment.onEvent("add", "unit-store-event-none");
        HotDeployment.onEvent("rename", id);
        assertFalse(CompiledGraphs.graphExists("unit-store-event-none"));
        // another instance replaced the set: the event names it, the store's record is what is loaded
        var elsewhere = new MemoryStore();
        becomeAnotherInstance(elsewhere, "elsewhere", id);
        deploy(pack(id, "2", "v2"), id);
        becomeAnotherInstance(store, "back", id);
        assertEquals("v1", run(id).getBody());
        store.take(elsewhere, id);
        HotDeployment.onEvent("update", id);
        assertEquals("v2", run(id).getBody());
        // while the store is away an event changes nothing and raises nothing
        store.down = true;
        assertDoesNotThrow(() -> HotDeployment.onEvent("delete", id));
        assertEquals("v2", run(id).getBody());
        store.down = false;
        // the store no longer holds the set: the delete is taken
        store.lose(id);
        HotDeployment.onEvent("delete", id);
        assertEquals(404, run(id).getStatus());
        assertEquals(List.of(), filesIn(folder()));
    }

    @Test
    void aGraphIdAnotherSetOwnsInTheStoreIsRefusedByTheStore() throws Exception {
        var first = "unit-store-own-a";
        var second = "unit-store-own-b";
        var shared = "unit-store-own-shared";
        registered.add(shared);
        deploy(packWith(first, shared), first);
        // an instance that has not read the store yet: its registry does not hold the first set, so its own
        // ownership check passes - as when two sets are uploaded to two instances at one moment
        store.down = true;
        becomeAnotherInstance(store, "late", first, shared);
        store.down = false;
        assertFalse(CompiledGraphs.graphExists(shared));
        var announcedBefore = List.copyOf(store.announced);
        var bytes = packWith(second, shared);
        var refused = assertThrows(Refused.class, () -> HotDeployment.deploy(bytes, null));
        assertEquals(409, refused.getStatus());
        assertEquals("graph id " + shared + " is owned by set " + first + " in memory:unit-test",
                refused.getMessage());
        // nothing changed: no record, no announcement, no registration, no file in the working copy
        assertNull(store.records.get(second));
        assertEquals(announcedBefore, store.announced);
        assertFalse(CompiledGraphs.graphExists(second));
        assertEquals(List.of(), filesIn(folder()));
        // the owner's own ids are free to it, and a removed set frees them for another
        HotDeployment.undeploy(first);
        deploy(bytes, second);
        assertEquals("main", run(second).getBody());
    }

    @Test
    void anOwnershipRefusalReadsTheSameWhereverItIsDecided() throws Exception {
        var first = "unit-store-word-a";
        var second = "unit-store-word-b";
        var shared = "unit-store-word-shared";
        registered.add(shared);
        deploy(packWith(first, shared), first);
        var bytes = packWith(second, shared);
        // this instance runs the owner, so its own registry refuses - in the store's words, not its folder's
        var here = assertThrows(Refused.class, () -> HotDeployment.deploy(bytes, null));
        assertEquals(409, here.getStatus());
        assertEquals("graph id " + shared + " is owned by set " + first + " in memory:unit-test", here.getMessage());
        assertFalse(here.getMessage().contains(hotLocation), here.getMessage());
        // an instance that has not heard of the owner: the store refuses, and the text is the same
        store.down = true;
        becomeAnotherInstance(store, "words", first, shared);
        store.down = false;
        var elsewhere = assertThrows(Refused.class, () -> HotDeployment.deploy(bytes, null));
        assertEquals(409, elsewhere.getStatus());
        assertEquals(here.getMessage(), elsewhere.getMessage());
        // the store loses the owner and this instance still runs it: the owner is not said to be in the store
        HotDeployment.reconcileWithStore();
        store.lose(first);
        HotDeployment.reconcileWithStore();
        assertEquals(List.of(first), HotDeployment.onlyHere());
        var kept = assertThrows(Refused.class, () -> HotDeployment.deploy(bytes, null));
        assertEquals(409, kept.getStatus());
        assertEquals("graph id " + shared + " is owned by set " + first
                + ", deployed on this instance only - the store holds no record of it", kept.getMessage());
        // a sync removes the set nobody records, and the id is free
        HotDeployment.sync();
        deploy(bytes, second);
        assertEquals("main", run(second).getBody());
    }

    @Test
    void theInstanceTellsWhatDiffersFromTheStore() throws Exception {
        var kept = "unit-store-diff-kept";
        var onlyHere = "unit-store-diff-here";
        var onlyInStore = "unit-store-diff-store";
        divergeFromTheStore(kept, onlyHere, onlyInStore);
        // the store holds the record of the kept set's version 2 and has lost its package
        var lost = store.packs.remove(kept);
        assertEquals(List.of(), HotDeployment.onlyHere(), "not known before the store is read");
        HotDeployment.reconcileWithStore();
        assertEquals(List.of(onlyHere), HotDeployment.onlyHere());
        assertEquals(Map.of(kept, "the store holds the set's record and not its package"),
                HotDeployment.refusals());
        // the package arrives and is announced: the refusal is over
        store.packs.put(kept, lost);
        HotDeployment.onEvent("update", kept);
        assertEquals(Map.of(), HotDeployment.refusals());
        assertEquals("v2", run(kept).getBody());
        // a sync removes the set the store does not hold, so nothing is left that differs
        HotDeployment.sync();
        assertEquals(List.of(), HotDeployment.onlyHere());
        assertEquals(404, run(onlyHere).getStatus());
    }

    @Test
    void anUnknownIdIs503UntilTheStoreIsReadAnd404After() throws Exception {
        var id = "unit-store-late";
        deploy(pack(id, "1", "late"), id);
        store.down = true;
        becomeAnotherInstance(store, "late", id);
        // the instance started while the store was away: what its manifests hold is served
        assertTrue(CompiledGraphs.graphExists("tutorial-1"));
        var pending = run(id);
        assertEquals(503, pending.getStatus());
        assertTrue(String.valueOf(pending.getBody()).contains("has not yet read its deployment store"),
                String.valueOf(pending.getBody()));
        assertEquals(503, run("unit-store-never-deployed").getStatus());
        store.down = false;
        var result = HotDeployment.reconcileWithStore();
        assertEquals(List.of(id), result.loaded());
        assertEquals("late", run(id).getBody());
        assertEquals(404, run("unit-store-never-deployed").getStatus());
        // a later outage changes nothing for an instance that has read the store
        store.down = true;
        assertEquals(404, run("unit-store-never-deployed").getStatus());
        assertEquals("late", run(id).getBody());
    }

    @Test
    void theStartClearsTheWorkingCopyOfAPreviousRun() throws Exception {
        var id = "unit-store-stale";
        deploy(pack(id, "1", "stale"), id);
        assertEquals(3, filesIn(folder()).size());
        // the same folder at the next start, as in a container restarted in place - and the store lost the set
        store.lose(id);
        CompiledGraphs.removeGraph(id);
        startAnInstance(store, hotLocation);
        assertFalse(CompiledGraphs.graphExists(id));
        assertEquals(List.of(), filesIn(folder()));
        assertEquals(404, run(id).getStatus());
    }
}
