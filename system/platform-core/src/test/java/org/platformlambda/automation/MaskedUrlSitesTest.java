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

package org.platformlambda.automation;

import org.junit.jupiter.api.Test;
import org.platformlambda.automation.config.RoutingEntry;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.common.LogCapture;
import org.platformlambda.common.TestBase;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.ConfigReader;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;
import org.platformlambda.core.websocket.client.PersistentWsClient;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The trace path the HTTP edge writes, and the URLs this module writes to a log line or a trace
 * annotation (RFC-0019): the trace path is the method and the URI path, and a URL passes through
 * {@code Utility.maskUrl}, so a user id and password are written as *** and the query string and a
 * fragment are left out.
 * <p>
 * The request itself is never changed: a function reads its query parameters as before.
 */
class MaskedUrlSitesTest extends TestBase {
    private static final String TRACE_FORWARDER = "distributed.trace.forwarder";
    private static final String USER_INFO = "someone:placeholder";
    private static final String LOCAL_HOST = "http://127.0.0.1:";
    private static final String MASKED_HOST = "http://***@127.0.0.1:";
    private static final String CALLBACK = "masked.url.callback";
    private static final String APPLICATION_REST_CONFIG = "classpath:/rest.yaml";
    private static final Pattern TRACE_PATH = Pattern.compile("\"tracePath\"\\s*:\\s*\"([^\"]*)\"");
    private static final long WAIT_MS = 10000;

    @SuppressWarnings("unchecked")
    @Test
    void theTracePathOfAnInboundRequestHoldsNoQueryString() throws InterruptedException {
        EventEnvelope response = httpGet(LOCAL_HOST + port, "/api/trace/path/100?view=full&page=2",
                Map.of("accept", "application/json"));
        assertNotNull(response);
        assertEquals(200, response.getStatus());
        Map<String, Object> probe = (Map<String, Object>) response.getBody();
        assertEquals("GET /api/trace/path/100", probe.get("tracePath"));
        // the request is not changed: the function reads its query parameters as before
        assertEquals(Map.of("view", "full", "page", "2"), probe.get("query"));
    }

    @Test
    void theTracePathIsCutAtAFragment() throws IOException {
        // a browser sends no fragment, so the request line is written by hand
        String response = rawGet("/api/trace/path/100#top");
        var found = TRACE_PATH.matcher(response);
        assertTrue(found.find(), response);
        assertEquals("GET /api/trace/path/100", found.group(1));
    }

    @SuppressWarnings("unchecked")
    @Test
    void theDestinationAnnotationPassesThroughTheRule() throws InterruptedException {
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(4);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, (LambdaFunction) (headers, input, instance) -> {
            MultiLevelMap trace = new MultiLevelMap((Map<String, Object>) input);
            if (traceId.equals(trace.getElement("trace.id"))
                    && AsyncHttpClient.ASYNC_HTTP_REQUEST.equals(trace.getElement("trace.service"))) {
                records.add(trace);
            }
            return null;
        }, 1);
        platform.registerPrivate(CALLBACK, (LambdaFunction) (headers, input, instance) -> null, 1);
        try {
            // a fragment and no query string: the annotation was cut at a question mark only.
            // The client is called with a callback, as the Event-over-HTTP relay calls it: its own
            // trace record, which holds the annotation, is written when no caller waits for an answer.
            AsyncHttpRequest request = new AsyncHttpRequest().setMethod("GET")
                    .setTargetHost(LOCAL_HOST + port)
                    .setUrl("/api/trace/path/100#view=full");
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /masked/destination");
            po.send(new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST).setReplyTo(CALLBACK)
                    .setBody(request.toMap()));
            MultiLevelMap trace = records.poll(WAIT_MS, TimeUnit.MILLISECONDS);
            assertNotNull(trace, "expect the HTTP client's trace record");
            assertEquals(LOCAL_HOST + port + "/api/trace/path/100",
                    trace.getElement("annotations.destination"), () -> String.valueOf(trace.getMap()));
        } finally {
            platform.release(TRACE_FORWARDER);
            platform.release(CALLBACK);
        }
    }

    @Test
    void anEventOverHttpFailureLineMasksItsTarget() throws InterruptedException {
        // event-over-http.yaml maps this route to a target with a user id, a password and a query string
        try (LogCapture capture = new LogCapture(EventEmitter.class)) {
            EventEmitter.getInstance().send(new EventEnvelope().setTo("mock.masked.target").setBody("hello"));
            String line = capture.await("Error in sending async event mock.masked.target", WAIT_MS);
            assertTrue(line.contains(" to http://***@127.0.0.1:" + port + "/api/hello/stream - status="), line);
        }
    }

    @Test
    void aRestEntryLineMasksItsRelayTarget() throws InterruptedException {
        RoutingEntry routing = RoutingEntry.getInstance();
        String written = MASKED_HOST + port;
        try (LogCapture capture = new LogCapture(RoutingEntry.class)) {
            routing.load(new ConfigReader("classpath:/masked-relay.yaml"));
            String entry = capture.await("GET /api/masked/relay/* -> ", 0);
            assertTrue(entry.contains(" -> [" + written + "], timeout=10s"), entry);
            String warning = capture.await("trust_all_cert=true for ", 0);
            assertTrue(warning.contains("trust_all_cert=true for " + written + " is not relevant"), warning);
        } finally {
            // load() adds to the routing table of the process: the application's entries are loaded again
            routing.load(new ConfigReader(APPLICATION_REST_CONFIG));
        }
    }

    @Test
    void theWebSocketClientLinesMaskTheirTargets() throws InterruptedException {
        // the first target is not a URI, the second is refused for its protocol: the client tries
        // them five seconds apart, and nothing is connected before it is closed
        PersistentWsClient client = new PersistentWsClient((headers, input, instance) -> null,
                List.of("ws://" + USER_INFO + "@127.0.0.1:1/ws/a b?view=full",
                        "http://" + USER_INFO + "@127.0.0.1:1/ws/c?view=full"));
        try (LogCapture capture = new LogCapture(PersistentWsClient.class)) {
            client.start();
            String started = capture.await("Started - ", WAIT_MS);
            assertTrue(started.contains("[ws://***@127.0.0.1:1/ws/a b, http://***@127.0.0.1:1/ws/c]"), started);
            // the reason is written, and not the exception's message, which repeats the URL
            assertEquals("Invalid target URL ws://***@127.0.0.1:1/ws/a b - Illegal character in path",
                    capture.await("Invalid target URL ws://", WAIT_MS));
            assertEquals("Invalid target URL http://***@127.0.0.1:1/ws/c - protocol must be ws:// or wss://",
                    capture.await("Invalid target URL http://", WAIT_MS));
        } finally {
            client.close();
        }
    }

    private String rawGet(String target) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout((int) WAIT_MS);
            String request = "GET " + target + " HTTP/1.1\r\nHost: 127.0.0.1\r\n"
                    + "Accept: application/json\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
