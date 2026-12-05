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

import com.accenture.minigraph.common.LogCapture;
import com.accenture.minigraph.common.TaskServer;
import com.accenture.minigraph.services.GraphExceptionHandler;
import com.accenture.minigraph.services.GraphExecutor;
import com.accenture.minigraph.start.PlaygroundLoader;
import com.accenture.minigraph.websocket.server.GraphUserInterface;
import com.accenture.minigraph.websocket.server.JsonPathHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.Utility;
import org.platformlambda.core.websocket.server.WsEnvelope;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A refusal names the key and not the value, and three lines of this module write what an operator
 * needs and not a payload (RFC-0019): a refused {@code server.url} passes through
 * {@code Utility.maskUrl}, a malformed {@code server.header[]} entry is named by its position, the
 * line of an aborted traversal holds the status and the error text and names a structured error
 * body by its kind and size, as the line of the graph's exception handler does, and an event of an
 * unknown type is named by its type.
 * <p>
 * The values of this test are placeholder words, not credentials.
 */
class RefusalsAndSmallLinesTest {
    private static final String ASYNC_HTTP_CLIENT = "async.http.request";
    private static final String ABORTED = "Graph traversal aborted: ";
    private static final String GRAPH = "unit-test-aborted-1";
    private static final String TASK_GRAPH = "unit-test-aborted-2";
    private static final String HANDLER_LINE = "User defined exception handler received from ";
    private static final String PLACEHOLDER = "placeholder";
    private static final long TIMEOUT = 8000;
    private static String port;

    @BeforeAll
    static void setup() {
        PlaygroundLoader.main(new String[0]);
        port = AppConfigReader.getInstance().getProperty("rest.server.port");
    }

    @Test
    void aRefusedServerUrlPassesThroughTheRule() {
        assertNull(TaskServer.checkUrl("https://127.0.0.1:8100/api/event"));
        assertEquals("'server.url' must be an absolute http or https URL, not 'ftp://***@127.0.0.1/files'",
                TaskServer.checkUrl("ftp://someone:placeholder@127.0.0.1/files?token=placeholder"));
        // the reason, and not the parser's message, which repeats the text as written
        assertEquals("'server.url' is not a URL - Illegal character in path, 'http://***@127.0.0.1/a b'",
                TaskServer.checkUrl("http://someone:placeholder@127.0.0.1/a b?token=placeholder"));
    }

    @Test
    void aMalformedServerHeaderIsNamedByItsPosition() {
        assertNull(TaskServer.checkHeaders(List.of("accept: application/json", "x-api-key: placeholder-key")));
        // the second entry lacks its colon: it is named by its position, and its text is not written
        assertEquals("'server.header[1]' is not 'name: value'",
                TaskServer.checkHeaders(List.of("accept: application/json", "x-api-key placeholder-key")));
        assertEquals("'server.header[0]' is not 'name: value'",
                TaskServer.checkHeaders(List.of(": placeholder-key")));
    }

    @Test
    void anAbortedTraversalWritesTheStatusAndTheErrorText() throws TimeoutException, InterruptedException {
        try (LogCapture capture = new LogCapture(GraphExecutor.class)) {
            EventEnvelope response = runGraph(GRAPH, "text");
            assertEquals(409, response.getStatus(), String.valueOf(response.getBody()));
            String line = capture.await(ABORTED, TIMEOUT);
            assertTrue(line.contains(ABORTED + "status=409, error=the order is closed"), line);
        }
    }

    @Test
    void aStructuredErrorBodyIsNamedByItsKindAndSize() throws TimeoutException, InterruptedException {
        try (LogCapture capture = new LogCapture(GraphExecutor.class)) {
            EventEnvelope response = runGraph(GRAPH, "map");
            assertEquals(422, response.getStatus(), String.valueOf(response.getBody()));
            // the caller receives the error body as before
            assertTrue(response.getBody() instanceof Map<?, ?> body
                    && "placeholder-account".equals(body.get("account")), String.valueOf(response.getBody()));
            String map = capture.await(ABORTED + "status=422", TIMEOUT);
            assertTrue(map.contains(ABORTED + "status=422, error body not written (a map of 2 keys)"), map);
            assertEquals(502, runGraph(GRAPH, "list").getStatus());
            String list = capture.await(ABORTED + "status=502", TIMEOUT);
            assertTrue(list.contains(ABORTED + "status=502, error body not written (a list of 3 items)"), list);
            assertEquals(503, runGraph(GRAPH, "none").getStatus());
            String none = capture.await(ABORTED + "status=503", TIMEOUT);
            assertTrue(none.contains(ABORTED + "status=503, no error text"), none);
            for (String line : capture.lines()) {
                assertFalse(line.contains(PLACEHOLDER), line);
            }
        }
    }

    @Test
    void theExceptionHandlerNamesAStructuredErrorBodyByItsKindAndSize() throws TimeoutException, InterruptedException {
        // a node of a built-in skill that fails writes no aborted record: the graph's exception handler
        // writes the failure, where the application runs with app.env=dev, the default
        try (LogCapture capture = new LogCapture(GraphExceptionHandler.class)) {
            EventEnvelope refused = runGraph(TASK_GRAPH, "map");
            assertEquals(422, refused.getStatus(), String.valueOf(refused.getBody()));
            // the caller receives the error body as before
            assertTrue(refused.getBody() instanceof Map<?, ?> body
                    && "placeholder-account".equals(body.get("account")), String.valueOf(refused.getBody()));
            // the task's two keys and the node's target
            assertEquals(HANDLER_LINE + "previous task, rc=422, error body not written (a map of 3 keys)",
                    capture.await("rc=422", TIMEOUT));
            assertEquals(409, runGraph(TASK_GRAPH, "text").getStatus());
            // the engine's own error keeps its text and its target
            assertEquals(HANDLER_LINE + "previous task, rc=409, error=the order is closed, target=v1.failing.task",
                    capture.await("rc=409", TIMEOUT));
        }
    }

    @Test
    void theExceptionHandlerWritesAnErrorTextAndItsStack() throws InterruptedException {
        GraphExceptionHandler handler = new GraphExceptionHandler();
        try (LogCapture capture = new LogCapture(GraphExceptionHandler.class)) {
            handler.handleEvent(Map.of(), Map.of("status", 500, "message", "the provider is away",
                    "task", "unit.task", "stack", "at unit.Test"), 1);
            assertEquals(HANDLER_LINE + "unit.task, rc=500, error=the provider is away, stack=at unit.Test",
                    capture.await("rc=500", 0));
            handler.handleEvent(Map.of(), Map.of("status", 502,
                    "message", List.of("placeholder-one", "placeholder-two")), 1);
            assertEquals(HANDLER_LINE + "previous task, rc=502, error body not written (a list of 2 items)",
                    capture.await("rc=502", 0));
            // a map that is not the engine's own error is a payload, whatever its keys
            Object answer = handler.handleEvent(Map.of(), Map.of("status", 400,
                    "message", Map.of("type", "placeholder-type", "message", "placeholder-text")), 1);
            assertEquals(HANDLER_LINE + "previous task, rc=400, error body not written (a map of 2 keys)",
                    capture.await("rc=400", 0));
            // the handler's answer is not changed
            assertEquals(Map.of("type", "placeholder-type", "message", "placeholder-text", "status", 400), answer);
            for (String line : capture.lines()) {
                assertFalse(line.contains(PLACEHOLDER), line);
            }
        }
    }

    @Test
    void anEventOfAnUnknownTypeIsNamedByItsType() throws InterruptedException {
        Map<String, String> headers = Map.of(WsEnvelope.TYPE, "unit-kind", WsEnvelope.ROUTE, "ws.900003.1.in",
                WsEnvelope.TOKEN, "placeholder-token", WsEnvelope.QUERY, "key=placeholder");
        try (LogCapture capture = new LogCapture(GraphUserInterface.class)) {
            new GraphUserInterface().handleEvent(headers, "placeholder-body", 1);
            assertEquals("Invalid event - unknown type unit-kind", capture.await("Invalid event", 0));
        }
        try (LogCapture capture = new LogCapture(JsonPathHandler.class)) {
            new JsonPathHandler().handleEvent(headers, "placeholder-body", 1);
            assertEquals("Invalid event - unknown type unit-kind", capture.await("Invalid event", 0));
        }
    }

    private static EventEnvelope runGraph(String graph, String kind) throws TimeoutException {
        AsyncHttpRequest request = new AsyncHttpRequest().setMethod("POST")
                .setTargetHost("http://127.0.0.1:" + port)
                .setBody(Map.of("kind", kind)).setHeader("Content-Type", "application/json")
                .setHeader("Accept", "application/json").setUrl("/api/graph/" + graph);
        EventEnvelope event = new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(request);
        PostOffice po = PostOffice.trackable("unit.test", Utility.getInstance().getUuid(), "TEST /graph/" + graph);
        return po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
    }
}
