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

package com.accenture.minigraph.rest;

import com.accenture.minigraph.mock.InboxDirect;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.system.EventStreamWriter;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The relay of the Inbox page (RFC-0024): a call under {@code /api/inbox/} reaches the dashboard's function
 * as REST automation built it, the reply comes back as the dashboard set it, and the stream reaches the caller
 * as Server-Sent Events.
 * <p>
 * The dashboard is a set of stand-ins that this test registers under the dashboard's own routes. They answer
 * as the language packs' functions do: a JSON text under its content type, a status of their own, or a refusal.
 * The list and the stream are reached over Event-over-HTTP, through this application's own event endpoint;
 * the others are local.
 */
class InboxRelayTest {
    private static final HttpClient client = HttpClient.newHttpClient();
    private static final ConcurrentMap<String, Map<String, Object>> SEEN = new ConcurrentHashMap<>();
    private static final LinkedBlockingQueue<EventEnvelope> COLLECTED = new LinkedBlockingQueue<>();
    private static final String JSON = "application/json";
    private static final String USER_HEADER = "X-Inbox-User";
    private static final String CONFIG_REPLY = "{\"auth\":\"none\",\"title\":\"Inbox\",\"oauth2\":null}";
    private static final String LIST_REPLY = "{\"messages\":[],\"next\":null,\"more\":false}";
    private static final String COLLECTOR = "test.inbox.collector";
    private static String target;

    /** A function of the dashboard: it keeps the request it is given and answers as its route does. */
    private record Dashboard(String route) implements TypedLambdaFunction<Map<String, Object>, Object> {
        @Override
        public Object handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
                throws AppException {
            SEEN.put(route, input);
            var request = new AsyncHttpRequest(input);
            return switch (route) {
                case "inbox.config" -> json(200, CONFIG_REPLY);
                case "inbox.messages" -> json(200, LIST_REPLY);
                case "inbox.message" -> oneMessage(request.getPathParameter("id"));
                case "inbox.comment" -> comment(request);
                default -> json(200, "{\"route\":\"" + route + "\"}");
            };
        }

        private static EventEnvelope json(int status, String text) {
            return new EventEnvelope().setStatus(status).setHeader("content-type", JSON).setBody(text);
        }

        private static EventEnvelope oneMessage(String id) throws AppException {
            if ("missing".equals(id)) {
                throw new AppException(404, "message missing is not in the inbox");
            }
            return json(200, "{\"message\":{\"id\":\"" + id + "\"},\"answer\":null}");
        }

        private static EventEnvelope comment(AsyncHttpRequest request) throws AppException {
            if (request.getBody() instanceof Map<?, ?> body && "broker down".equals(body.get("text"))) {
                throw new AppException(503, "the comment could not be published");
            }
            return json(201, "{\"comment\":{\"seq\":3},\"message\":null}");
        }
    }

    /** The dashboard's stream: it refuses a caller it does not know, or opens the stream and tells two events. */
    @EventInterceptor
    private static class DashboardStream implements TypedLambdaFunction<EventEnvelope, Void> {
        @Override
        public Void handleEvent(Map<String, String> headers, EventEnvelope event, int instance) {
            var request = new AsyncHttpRequest(event.getRawBody());
            SEEN.put("inbox.events", request.toMap());
            var out = new EventStreamWriter(event);
            if ("nobody".equals(request.getHeader(USER_HEADER))) {
                out.fail(new AppException(401, "sign-in required - a bearer access token"));
                return null;
            }
            out.first(200, "text/event-stream", 86400);
            out.write("ready", "{\"seq\":7}");
            out.write("message", "{\"seq\":8,\"id\":\"q-1\"}");
            out.close();
            return null;
        }
    }

    /** Where a relay that is called directly sends its reply. */
    private static class Collector implements TypedLambdaFunction<EventEnvelope, Void> {
        @Override
        public Void handleEvent(Map<String, String> headers, EventEnvelope event, int instance) {
            COLLECTED.add(event);
            return null;
        }
    }

    @BeforeAll
    static void setup() {
        AutoStart.main(new String[0]);
        target = "http://127.0.0.1:" + AppConfigReader.getInstance().getProperty("rest.server.port");
        var platform = Platform.getInstance();
        // inbox.transcripts is left out: nothing holds it until its own test registers it
        for (var route : List.of("inbox.config", "inbox.messages", "inbox.message", "inbox.answer",
                "inbox.comment", "inbox.transcript")) {
            platform.register(route, new Dashboard(route), 5);
        }
        platform.register("inbox.events", new DashboardStream(), 5);
        platform.registerPrivate(COLLECTOR, new Collector(), 1);
    }

    private static HttpRequest.Builder to(String path) {
        return HttpRequest.newBuilder(URI.create(target + path)).header(USER_HEADER, "jane.doe");
    }

    private static HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(to(path).GET().build());
    }

    private static HttpResponse<String> post(String path, String body) throws IOException, InterruptedException {
        return send(to(path).header("Content-Type", JSON).POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> error(HttpResponse<String> response) {
        return SimpleMapper.getInstance().getMapper().readValue(response.body(), Map.class);
    }

    private static void assertRefusal(int status, String message, HttpResponse<String> response) {
        assertEquals(status, response.statusCode());
        var body = error(response);
        assertEquals("error", body.get("type"));
        assertEquals(status, ((Number) body.get("status")).intValue());
        assertEquals(message, body.get("message"));
    }

    @Test
    void aRelaysRouteStandsForTheDashboardsFunction() {
        assertEquals("inbox.messages", InboxRelay.targetOf("relay.inbox.messages"));
        assertEquals("inbox.events", InboxRelay.targetOf(InboxStreamRelay.ROUTE));
        assertNull(InboxRelay.targetOf("inbox.messages"));
        assertNull(InboxRelay.targetOf("relay."));
        assertNull(InboxRelay.targetOf(""));
        assertNull(InboxRelay.targetOf(null));
    }

    @Test
    void theSwitchRegistersOneRouteForEachCallOfTheApi() {
        // inbox.ui.enabled=true in the test configuration
        var platform = Platform.getInstance();
        var routes = List.of(InboxRelay.ROUTES.split(",\\s*"));
        assertEquals(List.of("relay.inbox.config", "relay.inbox.messages", "relay.inbox.message",
                "relay.inbox.answer", "relay.inbox.comment", "relay.inbox.transcripts",
                "relay.inbox.transcript"), routes);
        for (var route : routes) {
            assertTrue(platform.hasRoute(route), route);
        }
        assertTrue(platform.hasRoute(InboxStreamRelay.ROUTE));
    }

    @Test
    void aTimeoutIsTheOneOfTheEntry() {
        assertEquals(60000L, InboxRelay.timeoutOf(new AsyncHttpRequest().setTimeoutSeconds(60).toMap()));
        assertEquals(30000L, InboxRelay.timeoutOf(new AsyncHttpRequest().toMap()));
        assertEquals(30000L, InboxRelay.timeoutOf(null));
    }

    @Test
    void aRouteIsReachableThroughTheMapOrInThisApplication() {
        var po = PostOffice.trackable("unit.test", "100", "TEST /inbox/relay");
        // mapped in the test's event-over-http.yaml
        assertTrue(InboxRelay.reachable(po, "inbox.events"));
        // a local stand-in
        assertTrue(InboxRelay.reachable(po, "inbox.config"));
        assertFalse(InboxRelay.reachable(po, "inbox.nowhere"));
        var refusal = InboxRelay.notConfigured("inbox.nowhere");
        assertEquals(503, refusal.getStatus());
        assertEquals("The inbox dashboard is not configured - map the route inbox.nowhere in yaml.event.over.http",
                refusal.getMessage());
    }

    @Test
    void theReportAtStartupListsTheRoutesThatTheMapDoesNotName() {
        // what the two relays stand for: the calls that answer once, and the stream
        assertEquals(List.of("inbox.config", "inbox.messages", "inbox.message", "inbox.answer", "inbox.comment",
                "inbox.transcripts", "inbox.transcript", "inbox.events"), InboxRelay.targets());
        // the test's event-over-http.yaml maps the list and the stream
        assertEquals(List.of("inbox.config", "inbox.message", "inbox.answer", "inbox.comment",
                "inbox.transcripts", "inbox.transcript"), InboxRelay.unmapped());
    }

    @Test
    void aReplyComesBackAsTheDashboardSetIt() throws IOException, InterruptedException {
        var response = get("/api/inbox/config");
        assertEquals(200, response.statusCode());
        assertEquals(JSON, response.headers().firstValue("content-type").orElse(""));
        // the text is the dashboard's, byte for byte: its null stays a null
        assertEquals(CONFIG_REPLY, response.body());
        // the entry's own headers apply, and the API is not opened to another origin
        assertEquals("no-cache, no-store", response.headers().firstValue("cache-control").orElse(""));
        assertTrue(response.headers().firstValue("access-control-allow-origin").isEmpty());
    }

    @Test
    void theDashboardReceivesTheRequestAsRestAutomationBuiltIt() throws IOException, InterruptedException {
        var query = "/q-1?mark=a&mark=b&since=5";
        // the caller names its correlation id, so that REST automation gives neither request one of its own
        var relayed = send(to("/api/inbox/messages" + query).header("Authorization", "Bearer placeholder")
                .header("X-Correlation-Id", "c-100").GET().build());
        assertEquals(200, relayed.statusCode());
        assertEquals("{\"message\":{\"id\":\"q-1\"},\"answer\":null}", relayed.body());
        var direct = send(to("/api/direct/messages" + query).header("Authorization", "Bearer placeholder")
                .header("X-Correlation-Id", "c-100").GET().build());
        assertEquals(200, direct.statusCode());
        var behindTheRelay = new HashMap<>(SEEN.get("inbox.message"));
        var boundDirectly = new HashMap<>(InboxDirect.seen());
        assertEquals("/api/inbox/messages/q-1", behindTheRelay.remove("url"));
        assertEquals("/api/direct/messages/q-1", boundDirectly.remove("url"));
        // everything else is equal: the method, the headers, the parameters, the address, the timeout
        assertEquals(boundDirectly, behindTheRelay);
        var request = new AsyncHttpRequest(SEEN.get("inbox.message"));
        assertEquals("GET", request.getMethod());
        assertEquals("q-1", request.getPathParameter("id"));
        assertEquals(List.of("a", "b"), request.getQueryParameters("mark"));
        assertEquals("5", request.getQueryParameter("since"));
        assertEquals("jane.doe", request.getHeader(USER_HEADER));
        assertEquals("Bearer placeholder", request.getHeader("authorization"));
        assertEquals(30, request.getTimeoutSeconds());
    }

    @Test
    void aCallOverTheWireArrivesAndAnswersTheSame() throws IOException, InterruptedException {
        // inbox.messages is in the Event-over-HTTP map, so this call leaves through the event endpoint
        var response = get("/api/inbox/messages?state=open&limit=2");
        assertEquals(200, response.statusCode());
        assertEquals(JSON, response.headers().firstValue("content-type").orElse(""));
        assertEquals(LIST_REPLY, response.body());
        var request = new AsyncHttpRequest(SEEN.get("inbox.messages"));
        assertEquals("/api/inbox/messages", request.getUrl());
        assertEquals("open", request.getQueryParameter("state"));
        assertEquals("2", request.getQueryParameter("limit"));
        assertEquals("jane.doe", request.getHeader(USER_HEADER));
    }

    @Test
    void aRefusalIsAnErrorOfTheApi() throws IOException, InterruptedException {
        assertRefusal(404, "message missing is not in the inbox", get("/api/inbox/messages/missing"));
        assertRefusal(503, "the comment could not be published",
                post("/api/inbox/messages/q-1/comments", "{\"text\":\"broker down\"}"));
    }

    @Test
    void aPostCarriesItsBodyAndTheReplyItsStatus() throws IOException, InterruptedException {
        var comment = post("/api/inbox/messages/q-1/comments", "{\"text\":\"please look\",\"refer_to\":\"sam.lee\"}");
        assertEquals(201, comment.statusCode());
        assertEquals("{\"comment\":{\"seq\":3},\"message\":null}", comment.body());
        var commented = new AsyncHttpRequest(SEEN.get("inbox.comment"));
        assertEquals("POST", commented.getMethod());
        assertEquals("q-1", commented.getPathParameter("id"));
        assertEquals(Map.of("text", "please look", "refer_to", "sam.lee"), commented.getBody());

        var answer = post("/api/inbox/messages/q-2/answer", "{\"answers\":[{\"id\":\"approve\",\"value\":true}]}");
        assertEquals(200, answer.statusCode());
        var answered = new AsyncHttpRequest(SEEN.get("inbox.answer"));
        assertEquals("q-2", answered.getPathParameter("id"));
        assertEquals(Map.of("answers", List.of(Map.of("id", "approve", "value", true))), answered.getBody());
        assertEquals(60, answered.getTimeoutSeconds());
    }

    @Test
    void aRouteWithNowhereToGoAnswers503AndNamesTheRoute() throws IOException, InterruptedException {
        assertRefusal(503, "The inbox dashboard is not configured - map the route inbox.transcripts in " +
                "yaml.event.over.http", get("/api/inbox/transcripts"));
        // the answer follows the configuration at the time of the call
        Platform.getInstance().register("inbox.transcripts", new Dashboard("inbox.transcripts"), 5);
        var response = get("/api/inbox/transcripts");
        assertEquals(200, response.statusCode());
        assertEquals("{\"route\":\"inbox.transcripts\"}", response.body());
    }

    @Test
    void theStreamReachesTheCallerAsServerSentEvents() throws IOException, InterruptedException {
        var response = send(to("/api/inbox/events?since=5").header("Accept", "text/event-stream")
                .header("Last-Event-ID", "7").GET().build());
        assertEquals(200, response.statusCode());
        assertEquals("text/event-stream", response.headers().firstValue("content-type").orElse(""));
        assertEquals("no", response.headers().firstValue("x-accel-buffering").orElse(""));
        var lines = response.body().lines().filter(line -> !line.isBlank() && !line.startsWith(":")).toList();
        assertEquals(List.of("event: ready", "data: {\"seq\":7}",
                "event: message", "data: {\"seq\":8,\"id\":\"q-1\"}"), lines.subList(0, 4));
        assertEquals("event: done", lines.get(4));
        // the dashboard's function saw the device's own cursor and who is at the page
        var request = new AsyncHttpRequest(SEEN.get("inbox.events"));
        assertEquals("/api/inbox/events", request.getUrl());
        assertEquals("5", request.getQueryParameter("since"));
        assertEquals("7", request.getHeader("last-event-id"));
        assertEquals("jane.doe", request.getHeader(USER_HEADER));
    }

    @Test
    void aRefusalBeforeTheStreamOpensIsAnOrdinaryError() throws IOException, InterruptedException {
        var response = send(HttpRequest.newBuilder(URI.create(target + "/api/inbox/events"))
                .header(USER_HEADER, "nobody").header("Accept", "text/event-stream").GET().build());
        assertRefusal(401, "sign-in required - a bearer access token", response);
    }

    @Test
    void aStreamRelayWithNowhereToGoFailsItsCaller() throws InterruptedException {
        COLLECTED.clear();
        var request = new EventEnvelope().setBody(new AsyncHttpRequest().setMethod("GET").toMap())
                .setReplyTo(COLLECTOR).setCorrelationId("c-1");
        new InboxStreamRelay().handleEvent(Map.of("my_route", "relay.inbox.nowhere"), request, 1);
        var failed = COLLECTED.poll(5, TimeUnit.SECONDS);
        assertNotNull(failed);
        assertEquals(503, failed.getStatus());
        assertEquals("c-1", failed.getCorrelationId());
        assertInstanceOf(Map.class, failed.getBody());
        assertEquals("The inbox dashboard is not configured - map the route inbox.nowhere in yaml.event.over.http",
                ((Map<?, ?>) failed.getBody()).get("message"));
        // a route that is no relay's has no dashboard function to stand for
        new InboxStreamRelay().handleEvent(Map.of("my_route", "inbox.events"), request, 1);
        var notFound = COLLECTED.poll(5, TimeUnit.SECONDS);
        assertNotNull(notFound);
        assertEquals(404, notFound.getStatus());
    }
}
