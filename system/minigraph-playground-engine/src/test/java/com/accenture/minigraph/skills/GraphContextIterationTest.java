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

package com.accenture.minigraph.skills;

import com.accenture.minigraph.start.PlaygroundLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * The graph context of a task request says when the request is one iteration of a {@code for_each} (RFC-0022 section
 * 4.1), end to end through the HTTP stack: {@code x-iteration-index} is absent for an ordinary request, it is the
 * element's position when the node itself carries {@code for_each}, and it is the run's position when the graph runs
 * as one iteration of a parent's fan-out. A function that must not run in an iteration reads it.
 */
class GraphContextIterationTest {
    private static final String ASYNC_HTTP_CLIENT = "async.http.request";
    private static final long TIMEOUT = 20000;
    private static final String PLAIN = "unit-test-context-1";
    private static final String TASK_FAN_OUT = "unit-test-context-2";
    private static final String EXTENSION_FAN_OUT = "unit-test-context-3";
    private static final String AUTHOR_MAPPED = "unit-test-context-4";
    private static final String ITEMS = "items";
    private static final String ITEM = "item";
    private static final String GRAPH = "graph";
    private static final String NODE = "node";
    private static final String ITERATION = "iteration";
    private static final String RESULTS = "results";
    private static String target;

    @BeforeAll
    static void beforeAll() {
        PlaygroundLoader.main(new String[0]);
        target = "http://localhost:" + AppConfigReader.getInstance().getProperty("rest.server.port");
    }

    @Test
    void anOrdinaryRequestCarriesNoIterationIndex() throws Exception {
        var response = runGraph(PLAIN, Map.of(ITEM, "a"));
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var body = body(response);
        assertEquals(PLAIN, body.getElement(GRAPH));
        assertEquals("work", body.getElement(NODE));
        assertEquals("a", body.getElement(ITEM));
        assertFalse(body.exists(ITERATION), "the header is absent outside a for_each");
    }

    @Test
    void anElementOfTheNodesOwnFanOutCarriesItsPosition() throws Exception {
        var items = List.of("a", "b", "c", "d", "e");
        var response = runGraph(TASK_FAN_OUT, Map.of(ITEMS, items));
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var body = body(response);
        // the aggregated result follows the source list, so element i is at position i
        for (int i = 0; i < items.size(); i++) {
            var element = RESULTS + "[" + i + "].";
            assertEquals(items.get(i), body.getElement(element + ITEM));
            assertEquals(String.valueOf(i), body.getElement(element + ITERATION));
            assertEquals(TASK_FAN_OUT, body.getElement(element + GRAPH));
            assertEquals("fan-out", body.getElement(element + NODE));
        }
    }

    @Test
    void aTaskInsideASubgraphIterationCarriesTheRunsPosition() throws Exception {
        var items = List.of("a", "b", "c");
        var response = runGraph(EXTENSION_FAN_OUT, Map.of(ITEMS, items));
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var body = body(response);
        for (int i = 0; i < items.size(); i++) {
            var element = RESULTS + "[" + i + "].";
            assertEquals(items.get(i), body.getElement(element + ITEM));
            assertEquals(String.valueOf(i), body.getElement(element + ITERATION));
            // the task is the subgraph's own node, so the context names the subgraph
            assertEquals(PLAIN, body.getElement(element + GRAPH));
            assertEquals("work", body.getElement(element + NODE));
        }
    }

    @Test
    void anAuthorsOwnMappingDoesNotStateAnIteration() throws Exception {
        // the node maps text(7) to the header: outside a for_each the engine removes it
        var response = runGraph(AUTHOR_MAPPED, Map.of(ITEM, "a"));
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var body = body(response);
        assertEquals("a", body.getElement(ITEM));
        assertFalse(body.exists(ITERATION), "the engine alone states an iteration");
    }

    @SuppressWarnings("unchecked")
    private static MultiLevelMap body(EventEnvelope response) {
        assertInstanceOf(Map.class, response.getBody(), String.valueOf(response.getBody()));
        return new MultiLevelMap((Map<String, Object>) response.getBody());
    }

    private static EventEnvelope runGraph(String graphId, Map<String, Object> body) throws TimeoutException {
        var request = new AsyncHttpRequest().setMethod("POST").setTargetHost(target)
                .setUrl("/api/graph/" + graphId).setBody(body)
                .setHeader("Content-Type", "application/json")
                .setHeader("Accept", "application/json")
                .setHeader("X-Correlation-Id", Utility.getInstance().getUuid());
        var event = new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(request);
        var po = PostOffice.trackable("unit.test", Utility.getInstance().getUuid(), "TEST /graph/" + graphId);
        var response = po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
        assertNotEquals(404, response.getStatus(), graphId + " must be deployed");
        return response;
    }
}
