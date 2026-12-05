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
import com.accenture.minigraph.start.PlaygroundLoader;
import com.accenture.minigraph.websocket.server.GraphUserInterface;
import com.accenture.minigraph.websocket.server.JsonPathHandler;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.websocket.server.WsEnvelope;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.Utility;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The URLs this module writes to a log line or a trace annotation (RFC-0019) pass through
 * {@code Utility.maskUrl}: a user id and password are written as ***, and the query string and a
 * fragment are left out. The names of a fetcher's parameters stay, since the line writes them by
 * themselves; a path parameter is part of the path and stays.
 * <p>
 * The request itself is never changed: the provider receives its query parameter as before.
 */
class WrittenUrlTest {
    private static final String ASYNC_HTTP_CLIENT = "async.http.request";
    private static final String FORWARDER = "distributed.trace.forwarder";
    private static final String TRACE = "trace";
    private static final String ANNOTATIONS = "annotations";
    private static final String ID = "id";
    private static final long TIMEOUT = 8000;
    private static final long POLL_INTERVAL_MS = 50;
    // traceId -> the annotations of each trace record of that trace
    private static final ConcurrentMap<String, List<Map<String, Object>>> ANNOTATED = new ConcurrentHashMap<>();
    private static String port;

    @BeforeAll
    static void setup() {
        PlaygroundLoader.main(new String[0]);
        port = AppConfigReader.getInstance().getProperty("rest.server.port");
        // this class keeps its own forwarder for its run: another test class registers one when none exists
        LambdaFunction forwarder = (headers, body, instance) -> {
            if (body instanceof Map<?, ?> dataset && dataset.get(TRACE) instanceof Map<?, ?> metrics
                    && metrics.get(ID) != null && dataset.get(ANNOTATIONS) instanceof Map<?, ?> annotations) {
                Map<String, Object> copy = new HashMap<>();
                annotations.forEach((k, v) -> copy.put(String.valueOf(k), v));
                ANNOTATED.computeIfAbsent(String.valueOf(metrics.get(ID)), k -> new CopyOnWriteArrayList<>())
                        .add(copy);
            }
            return null;
        };
        Platform.getInstance().registerPrivate(FORWARDER, forwarder, 1);
    }

    @AfterAll
    static void teardown() {
        Platform.getInstance().release(FORWARDER);
    }

    @Test
    void theFetcherLinesAndAnnotationsHoldNoQueryString() throws TimeoutException, InterruptedException {
        String traceId = Utility.getInstance().getUuid();
        String written = "GET http://127.0.0.1:" + port + "/api/mdm/profile/100";
        try (LogCapture capture = new LogCapture(GraphApiFetcher.class)) {
            EventEnvelope response = runGraph("unit-test-written-url-1", traceId,
                    Map.of("person_id", 100, "items", List.of(100, 100)));
            // the provider answered: the request went out with its path and query parameters
            assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
            String single = capture.await(", with [person_id], ttl=", TIMEOUT);
            assertTrue(single.startsWith(written + ", with [person_id], ttl="), single);
            String fanOut = capture.await(", for each [person_id], parallel=2, ttl=", TIMEOUT);
            assertTrue(fanOut.startsWith(written + ", for each [person_id], parallel=2, ttl="), fanOut);
        }
        // one annotation for the single call and one for the fan-out, both the same text
        assertEquals(Set.of(written), annotationValues(traceId, "url", 2));
    }

    @Test
    void theServerUrlAnnotationHoldsNoUserIdPasswordOrQueryString() throws TimeoutException, InterruptedException {
        String traceId = Utility.getInstance().getUuid();
        EventEnvelope response = runGraph("unit-test-written-url-2", traceId, Map.of("hello", "world"));
        // an Event-over-HTTP target with a user id and a password is refused before the call, so the
        // node fails; the annotation is written before that
        assertEquals(400, response.getStatus(), String.valueOf(response.getBody()));
        assertEquals(Set.of("http://***@127.0.0.1:" + port + "/api/event"),
                annotationValues(traceId, "server.url", 1));
    }

    @Test
    void theOpenLineOfTheJsonPathSessionHoldsNoQueryString() throws InterruptedException {
        try (LogCapture capture = new LogCapture(JsonPathHandler.class)) {
            new JsonPathHandler().handleEvent(openEvent("ws.900001.1"), null, 1);
            assertEquals("Started ws.900001.1.in, ws.900001.1.out, ip=127.0.0.1, path=/ws/unit/test, token=unit",
                    capture.await("Started ws.900001.1.in", 0));
        }
    }

    @Test
    void theOpenLineOfThePlaygroundSessionHoldsNoQueryString() throws InterruptedException {
        Platform platform = Platform.getInstance();
        String txPath = "ws.900002.1.out";
        // the function greets the session through its outbound route
        platform.registerPrivate(txPath, (LambdaFunction) (headers, body, instance) -> null, 1);
        GraphUserInterface function = new GraphUserInterface();
        try (LogCapture capture = new LogCapture(GraphUserInterface.class)) {
            function.handleEvent(openEvent("ws.900002.1"), null, 1);
            assertEquals("Started ws.900002.1.in, ws.900002.1.out, ip=127.0.0.1, path=/ws/unit/test, token=unit",
                    capture.await("Started ws.900002.1.in", 0));
        } finally {
            function.handleEvent(Map.of(WsEnvelope.TYPE, WsEnvelope.CLOSE, WsEnvelope.ROUTE, "ws.900002.1.in",
                    WsEnvelope.TOKEN, "unit"), null, 1);
            platform.release(txPath);
        }
    }

    private static Map<String, String> openEvent(String session) {
        return Map.of(WsEnvelope.TYPE, WsEnvelope.OPEN, WsEnvelope.ROUTE, session + ".in",
                WsEnvelope.TX_PATH, session + ".out", WsEnvelope.IP, "127.0.0.1",
                WsEnvelope.PATH, "/ws/unit/test", WsEnvelope.QUERY, "view=full", WsEnvelope.TOKEN, "unit");
    }

    /**
     * The values of one annotation in the trace records of a trace, once the expected number arrived.
     */
    private static Set<Object> annotationValues(String traceId, String key, int expected)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + TIMEOUT;
        while (true) {
            List<Object> values = ANNOTATED.getOrDefault(traceId, List.of()).stream()
                    .filter(annotations -> annotations.containsKey(key))
                    .map(annotations -> annotations.get(key)).toList();
            if (values.size() >= expected || System.currentTimeMillis() >= deadline) {
                assertEquals(expected, values.size(), "records with the annotation '" + key + "'");
                return new HashSet<>(values);
            }
            Thread.sleep(POLL_INTERVAL_MS);
        }
    }

    private static EventEnvelope runGraph(String graphId, String traceId, Map<String, Object> body)
            throws TimeoutException {
        AsyncHttpRequest request = new AsyncHttpRequest().setMethod("POST")
                .setTargetHost("http://127.0.0.1:" + port)
                .setBody(body).setHeader("Content-Type", "application/json")
                .setHeader("Accept", "application/json").setUrl("/api/graph/" + graphId);
        EventEnvelope event = new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(request);
        PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /graph/" + graphId);
        return po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
    }
}
