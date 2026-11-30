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

package com.accenture.minigraph.tasks;

import com.accenture.minigraph.start.PlaygroundLoader;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end tests of the 'graph.task' skill - a graph node that invokes a composable
 * function (TypedLambdaFunction registered with PreLoad) through its route name.
 */
class GraphTaskTest {
    private static final Logger log = LoggerFactory.getLogger(GraphTaskTest.class);
    private static final String ASYNC_HTTP_CLIENT = "async.http.request";
    private static final long TIMEOUT = 8000;
    private static String target;
    private static HttpServer stubPeer;

    @BeforeAll
    static void beforeAll() throws IOException {
        PlaygroundLoader.main(new String[0]);
        var config = AppConfigReader.getInstance();
        var port = config.getProperty("rest.server.port");
        target = "http://localhost:" + port;
        startStubPeer(Utility.getInstance().str2int(config.getProperty("stub.peer.port", "8391")));
    }

    @AfterAll
    static void afterAll() {
        if (stubPeer != null) {
            stubPeer.stop(0);
        }
    }

    /**
     * A minimal polyglot peer: an /api/event endpoint that decodes the relayed
     * event envelope and answers with a standard-format reply envelope - the
     * same wire contract a Python or Node.js function host speaks.
     */
    private static void startStubPeer(int port) throws IOException {
        stubPeer = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        stubPeer.createContext("/api/event", exchange -> {
            var request = new EventEnvelope(exchange.getRequestBody().readAllBytes());
            var reply = new EventEnvelope().setBody(Map.of(
                    "language", "stub",
                    "route", String.valueOf(request.getTo()),
                    "echo", request.getBody() instanceof Map? request.getBody() : Map.of(),
                    "authorization", String.valueOf(exchange.getRequestHeaders().getFirst("authorization")),
                    "note", String.valueOf(exchange.getRequestHeaders().getFirst("x-hot-note"))));
            var payload = reply.toBytes(EventEnvelope.Format.STANDARD);
            exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(200, payload.length);
            try (var out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        stubPeer.start();
    }

    @Test
    void wholeBodyMergeAndHeaders() throws TimeoutException {
        var response = runGraph("unit-test-task-1", Map.of("hello", "world", "amount", 5),
                                Map.of("x-demo", "sunshine"));
        assertEquals(200, response.getStatus());
        assertInstanceOf(Map.class, response.getBody());
        var mm = bodyMap(response);
        // 'input.body -> *' seeds the whole body and 'int(100) -> amount' merges over it
        assertEquals("world", mm.getElement("received.hello"));
        assertEquals(100, mm.getElement("received.amount"));
        // 'input.header.x-demo -> header.hello' becomes a request header of the function
        assertEquals("sunshine", mm.getElement("hello_header"));
        assertEquals(200.0, mm.getElement("doubled"));
        // 'text(alpha) -> model.token' stages a model variable (Event Script parity) and the
        // next entry references it as a dynamic variable into a composite body path
        assertEquals("Bearer alpha", mm.getElement("received.nested.auth"));
        // the function's response header is mapped to the graph output header
        assertEquals("demo", response.getHeader("x-task"));
        log.info("graph.task whole-body merge and header mapping work");
    }

    @Test
    void dynamicModelVariableWithHttpClient() throws TimeoutException {
        // tutorial-13: 'input.body.person_id -> model.person_id' stages the model variable,
        // 'text(/api/mdm/profile/{model.person_id}) -> url' resolves it, and
        // 'text(http://127.0.0.1:${rest.server.port:8080}) -> host' proves that CompileGraph
        // resolved the environment variable when the deployed model was loaded
        var response = runGraph("tutorial-13", Map.of("person_id", 100), Map.of());
        assertEquals(200, response.getStatus());
        assertInstanceOf(Map.class, response.getBody());
        var mm = bodyMap(response);
        assertEquals("100", mm.getElement("profile.id"));
        assertEquals("Peter", mm.getElement("profile.name"));
        // 'text(5000) -> headers.x-ttl' sets the HTTP timeout and rides the wire as the
        // X-TTL request header - the mock echoes what it observed
        assertEquals("5000", mm.getElement("observed_ttl"));
        log.info("graph.task dynamic model variable resolved into the AsyncHttpClient url");
    }

    @Test
    void unknownProfileReturnsError() throws TimeoutException {
        // the mock mdm service throws for an unknown person id and the graph
        // returns the error as its output
        var response = runGraph("tutorial-13", Map.of("person_id", 999), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Profile 999 not found"),
                "unexpected error response: " + response.getBody());
        log.info("graph.task propagates the HTTP error for an unknown profile");
    }

    @Test
    void modelMetadataImmutableInInputMapping() throws TimeoutException {
        // an input mapping entry must not overwrite engine-managed model metadata -
        // the deployment gate rejects the graph so it answers 404 as if nonexistent
        // (the runtime guard in GraphTask covers single-node execution of drafts and
        // is unit-tested in GraphLambdaFunctionGuardTest)
        var response = runGraph("unit-test-task-6", Map.of("hello", "world"), Map.of());
        assertEquals(404, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("not found"),
                "unexpected error response: " + response.getBody());
        log.info("graph.task input mapping with a reserved model target is rejected at the gate");
    }

    @Test
    void fieldMappingToPoJoFunction() throws TimeoutException {
        var response = runGraph("unit-test-task-2", Map.of("name", "apple", "amount", 7), Map.of());
        assertEquals(200, response.getStatus());
        assertInstanceOf(Map.class, response.getBody());
        var mm = bodyMap(response);
        assertEquals("apple", mm.getElement("name"));
        assertEquals(14, mm.getElement("total"));
        log.info("graph.task field mapping to a PoJo function works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void forEachForkJoin() throws TimeoutException {
        var response = runGraph("unit-test-task-3", Map.of("items", List.of(1, 2, 3)), Map.of());
        assertEquals(200, response.getStatus());
        assertInstanceOf(List.class, response.getBody());
        var results = (List<Map<String, Object>>) response.getBody();
        assertEquals(3, results.size());
        var doubled = results.stream().map(m -> m.get("doubled")).toList();
        assertTrue(doubled.containsAll(List.of(2.0, 4.0, 6.0)));
        log.info("graph.task for_each fork-join works");
    }

    @Test
    void exceptionHandlerNode() throws TimeoutException {
        var response = runGraph("unit-test-task-4", Map.of("hello", "world"), Map.of());
        assertEquals(200, response.getStatus());
        assertInstanceOf(Map.class, response.getBody());
        var mm = bodyMap(response);
        assertEquals("recovered", mm.getElement("message"));
        assertEquals(400, mm.getElement("status"));
        log.info("graph.task exception handler routing works");
    }

    @Test
    void foreignRouteViaEventOverHttp() throws TimeoutException {
        // 'polyglot.stub.function' is not registered locally - it resolves through the
        // declarative event-over-http map (yaml.event.over.http) to the stub peer, the
        // way python/node.js polyglot functions join a 'knowledge graph'
        var response = runGraph("unit-test-task-7", Map.of("text", "polyglot"), Map.of());
        assertEquals(200, response.getStatus());
        assertInstanceOf(Map.class, response.getBody());
        var mm = bodyMap(response);
        assertEquals("stub", mm.getElement("language"));
        assertEquals("polyglot.stub.function", mm.getElement("route"));
        assertEquals("polyglot", mm.getElement("echo.text"));
        log.info("graph.task reached a foreign route through the event-over-http map");
    }

    @Test
    void missingTaskRouteFailsFast() throws TimeoutException {
        var response = runGraph("unit-test-task-5", Map.of("hello", "world"), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("does not exist"),
                "unexpected error response: " + response.getBody());
        log.info("graph.task fails fast for a missing route");
    }

    @Test
    void invalidOutputMappingSurfacesAsError() throws TimeoutException {
        // an output-mapping LHS may only be a constant or a result./model./<node>. element.
        // An illegal 'input.*' LHS throws while handling the task response, INSIDE the async
        // completion callback - before guardedCompletion the Mono never terminated, so the
        // caller waited out its TTL with no error logged; now it returns the mapping error
        var response = runGraph("unit-test-task-8", Map.of("hello", "world"), Map.of());
        assertNotEquals(200, response.getStatus());
        var error = String.valueOf(response.getBody());
        // the message names the node and the offending mapping, and points at the input-side-only rule
        assertTrue(error.contains(
                "Invalid output mapping 'input.body.hello -> output.body.echo' in node bad-output-task"),
                "unexpected error response: " + error);
        assertTrue(error.contains("'input.*' is valid only on the input side"),
                "message should name the input-side-only rule: " + error);
        log.info("graph.task invalid output mapping surfaces as an error instead of a timeout");
    }

    @Test
    void staticDecisionTableIsGraphData() throws TimeoutException {
        // unit-test-task-9: the decision table is a skill-less DecisionTable node whose values are
        // JSON arrays written as text ('keys=[ "a", "b" ]'). Every node's properties land in the
        // state machine at instantiation, so 'state-rules -> table' hands the WHOLE table to a
        // generic lookup function in one input entry (the function reconstructs the lists with
        // SimpleMapper); a sibling node carries the same table as one JSON text property that
        // 'f:json(state-rules-json.table)' parses at mapping time. Nothing about the table is
        // compiled into the function.
        var response = runGraph("unit-test-task-9", Map.of("state", "TX"), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("community-property", mm.getElement("rule"));
        assertEquals("community-property", mm.getElement("rule_from_json"));
        response = runGraph("unit-test-task-9", Map.of("state", "NY"), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        assertEquals("separate-property", mm.getElement("rule"));
        assertEquals("separate-property", mm.getElement("rule_from_json"));
        // a key the table does not know is the function's own 404, returned as the graph output
        response = runGraph("unit-test-task-9", Map.of("state", "ZZ"), Map.of());
        assertEquals(404, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("No rule for ZZ"),
                "unexpected error response: " + response.getBody());
        log.info("graph.task static decision table is graph data, not function code");
    }

    @Test
    void staticDecisionTableCommonCaseNeedsNoFunction() throws TimeoutException {
        // unit-test-lookup-1: the common case of the same table - a graph.data.mapper decision node
        // resolves the rule in ONE entry, 'f:lookup(state-rules, input.body.state, text(unknown))',
        // the optional third argument being the default for a miss; no composable function is
        // involved. The plugin reads the node's JSON-text values (keys=[ "a", "b" ]) directly.
        var response = runGraph("unit-test-lookup-1", Map.of("state", "TX"), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("community-property", mm.getElement("rule"));
        assertEquals("TX", mm.getElement("state"));
        response = runGraph("unit-test-lookup-1", Map.of("state", "ny"), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        // values are compared as text, case-insensitively
        assertEquals("separate-property", mm.getElement("rule"));
        // a miss returns the third argument
        response = runGraph("unit-test-lookup-1", Map.of("state", "ZZ"), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        assertEquals("unknown", mm.getElement("rule"));
        // probe of the null-source rule shared with Event Script (#453): a null source CLEARS a
        // model.* target - 'text(preset)' then an absent 'input.body.missing' leaves no model.probe,
        // so a default for a model variable is supplied by the plugin's third argument (or a later
        // f:defaultValue), never by default-then-overlay ...
        assertEquals("removed", mm.getElement("probe"));
        // ... while any other target is left untouched by a null source: 'text(kept)' survives the
        // absent overlay on output.body.kept
        assertEquals("kept", mm.getElement("kept"));
        log.info("graph.data.mapper + f:lookup resolves a static decision table without a function");
    }

    @Test
    void rangeLookupPlacesAValueInABandFromADataMapperDecisionNode() throws Exception {
        // unit-test-range-lookup-1: f:rangeLookup(loyalty-tiers, input.body.annual_spend, text(unknown)) places a
        // spend in a money band (exact decimals; the upper bound belongs to the next band) and
        // f:rangeLookup(cut-off, input.body.instructed_at) a
        // time in a window (ISO-8601 text); both tables are skill-less nodes, no composable function is involved
        var response = runGraph("unit-test-range-lookup-1",
                Map.of("annual_spend", "12500.75", "instructed_at", "15:30"), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("gold", mm.getElement("tier"));
        assertEquals("same_day", mm.getElement("processing"));
        assertEquals("12500.75", mm.getElement("annual_spend"));
        response = runGraph("unit-test-range-lookup-1",
                Map.of("annual_spend", 2499.99, "instructed_at", "16:00"), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        assertEquals("standard", mm.getElement("tier"));
        assertEquals("next_day", mm.getElement("processing"));
        // a miss without a default is a null source: the output.body target is left unset
        response = runGraph("unit-test-range-lookup-1", Map.of("annual_spend", 0, "instructed_at", ""), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        assertEquals("standard", mm.getElement("tier"));
        assertNull(mm.getElement("processing"));
    }

    @Test
    void rangeBoundsAreTypedByTheNotation() throws TimeoutException {
        // unit-test-range-bounds-1: the band the lookup chose is read back through a dynamic key -
        // f:minRange(loyalty-tiers.{model.tier}, int(0)) and f:maxRange(loyalty-tiers.{model.tier}) - and its
        // bounds are typed by the notation: whole numbers for a money band, exact decimal text for a fee band, text
        // for a time or a quoted code; a graph.math node computes the distance to the next tier from the upper bound
        var response = runGraph("unit-test-range-bounds-1",
                Map.of("annual_spend", "12500.75", "product_code", "0450"), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("gold", mm.getElement("tier"));
        assertEquals(10000L, ((Number) mm.getElement("tier_from")).longValue());
        assertEquals(25000L, ((Number) mm.getElement("tier_to")).longValue());
        assertEquals("16:00", mm.getElement("same_day_until"));
        assertEquals("12499.25", mm.getElement("to_next_tier"));
        // a quoted zero-padded code table compares as written and its bound stays text; a decimal bound is its exact
        // text, and f:double converts it for a floating-point output value
        assertEquals("legacy", mm.getElement("product_line"));
        assertEquals("1000", mm.getElement("current_from"));
        assertEquals("7.5", mm.getElement("mid_to_text"));
        assertEquals(7.5, mm.getElement("mid_to"));
    }

    @Test
    void rangeBoundsOfAnOpenEndAnswerTheDefaultOrNothing() throws TimeoutException {
        // unit-test-range-bounds-1: the lower end of the standard band is open, so the default 0 answers
        var response = runGraph("unit-test-range-bounds-1", Map.of("annual_spend", 100), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("standard", mm.getElement("tier"));
        assertEquals(0L, ((Number) mm.getElement("tier_from")).longValue());
        assertEquals(2500L, ((Number) mm.getElement("tier_to")).longValue());
        assertEquals("2400", mm.getElement("to_next_tier"));
        // the upper end of the platinum band is open: no bound, no distance - the math node took its ELSE path
        response = runGraph("unit-test-range-bounds-1", Map.of("annual_spend", 30000), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        assertEquals("platinum", mm.getElement("tier"));
        assertEquals(25000L, ((Number) mm.getElement("tier_from")).longValue());
        assertFalse(mm.exists("tier_to"));
        assertFalse(mm.exists("to_next_tier"));
    }

    @Test
    void rangeBoundsOfAMissedBandStayUnset() throws TimeoutException {
        // unit-test-range-bounds-1: a miss - no spend in the request - names the default tier, and the band read back
        // through the dynamic key is nothing: a null range answers null, never the default, so tier_from and tier_to
        // stay unset, the math node takes its ELSE path, and the run never aborts
        var response = runGraph("unit-test-range-bounds-1", Map.of("product_code", "0450"), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("unknown", mm.getElement("tier"));
        assertFalse(mm.exists("tier_from"));
        assertFalse(mm.exists("tier_to"));
        assertFalse(mm.exists("to_next_tier"));
        assertEquals("legacy", mm.getElement("product_line"));
    }

    @Test
    void datePluginsComputeADueDateAndTheDaysApart() throws TimeoutException {
        // unit-test-date-arithmetic-1: f:addDays(input.body.invoice_date, input.body.term_days) gives the due date,
        // and f:daysBetween counts the whole days between it and the payment date - the earlier date excluded, the
        // later one included - with the same answer in either order
        var response = runGraph("unit-test-date-arithmetic-1",
                Map.of("invoice_date", "2027-01-15", "term_days", 15, "paid_on", "2027-02-02"), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var mm = bodyMap(response);
        assertEquals("2027-01-30", mm.getElement("due_date"));
        assertEquals("2027-01-29", mm.getElement("last_day_before_due"));
        assertEquals(3, ((Number) mm.getElement("days_apart")).intValue());
        assertEquals(3, ((Number) mm.getElement("days_apart_swapped")).intValue());
        assertEquals(15, ((Number) mm.getElement("term_check")).intValue());
        // the terms may arrive as text, and a payment before the due date is counted the same way
        response = runGraph("unit-test-date-arithmetic-1",
                Map.of("invoice_date", "2028-02-15", "term_days", "14", "paid_on", "2028-02-28"), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        mm = bodyMap(response);
        assertEquals("2028-02-29", mm.getElement("due_date"));
        assertEquals(1, ((Number) mm.getElement("days_apart")).intValue());
        assertEquals(1, ((Number) mm.getElement("days_apart_swapped")).intValue());
    }

    @Test
    void datePluginsRefuseADateWithATime() throws TimeoutException {
        // unit-test-date-arithmetic-1: a date is YYYY-MM-DD only, so a date-time aborts the run with the reason
        var response = runGraph("unit-test-date-arithmetic-1",
                Map.of("invoice_date", "2027-01-15T00:00:00Z", "term_days", 15, "paid_on", "2027-02-02"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Expected a date written as YYYY-MM-DD"),
                String.valueOf(response.getBody()));
    }

    @Test
    void datePluginsRefuseAMissingRequestField() throws TimeoutException {
        // unit-test-date-arithmetic-1: an absent request field reaches the plugin as null, which is refused by name -
        // the run aborts with the reason instead of leaving the due date unset
        var response = runGraph("unit-test-date-arithmetic-1",
                Map.of("term_days", 15, "paid_on", "2027-02-02"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains(
                "Expected a date written as YYYY-MM-DD, with no time and no time zone, in addDays - got null"),
                String.valueOf(response.getBody()));
        // the days are a request field too
        response = runGraph("unit-test-date-arithmetic-1",
                Map.of("invoice_date", "2027-01-15", "paid_on", "2027-02-02"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("The days of addDays must be a whole number - got null"),
                String.valueOf(response.getBody()));
    }

    @Test
    void datePluginsComputeTheEndOfATermAndTheMonthsUsed() throws TimeoutException {
        // unit-test-date-arithmetic-2: f:addMonths(input.body.start_date, input.body.term_months) gives the end of the
        // term and, with a negative number, the notice date before it. f:monthsBetween and f:yearsBetween count the
        // whole months and years completed between two dates, with the same answer in either order
        var response = runGraph("unit-test-date-arithmetic-2",
                Map.of("start_date", "2026-06-01", "term_months", 24, "as_of", "2027-05-31"), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var mm = bodyMap(response);
        assertEquals("2028-06-01", mm.getElement("end_date"));
        assertEquals("2028-03-01", mm.getElement("notice_date"));
        assertEquals("2027-06-01", mm.getElement("first_anniversary"));
        // the twelfth month and the first year are complete on 2027-06-01, a day after the date asked about
        assertEquals(11, ((Number) mm.getElement("months_used")).intValue());
        assertEquals(11, ((Number) mm.getElement("months_used_swapped")).intValue());
        assertEquals(12, ((Number) mm.getElement("months_remaining")).intValue());
        assertEquals(24, ((Number) mm.getElement("term_check")).intValue());
        assertEquals(0, ((Number) mm.getElement("years_used")).intValue());
        assertEquals(0, ((Number) mm.getElement("years_used_swapped")).intValue());
        // a whole year later the same request counts 23 months and one year
        response = runGraph("unit-test-date-arithmetic-2",
                Map.of("start_date", "2026-06-01", "term_months", 24, "as_of", "2028-05-31"), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        mm = bodyMap(response);
        assertEquals(23, ((Number) mm.getElement("months_used")).intValue());
        assertEquals(0, ((Number) mm.getElement("months_remaining")).intValue());
        assertEquals(1, ((Number) mm.getElement("years_used")).intValue());
        assertEquals(1, ((Number) mm.getElement("years_used_swapped")).intValue());
    }

    @Test
    void datePluginsEndATermOnTheLastDayOfAShorterMonth() throws TimeoutException {
        // unit-test-date-arithmetic-2: 29 February plus 12 months is 28 February, the last day of a month that lacks
        // day 29. The months may arrive as text. The day of the month is kept going back, so the notice date is the
        // 28th. The end date does not reach day 29, so the term counts 11 whole months and no whole year
        var response = runGraph("unit-test-date-arithmetic-2",
                Map.of("start_date", "2028-02-29", "term_months", "12", "as_of", "2029-02-28"), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var mm = bodyMap(response);
        assertEquals("2029-02-28", mm.getElement("end_date"));
        assertEquals("2028-11-28", mm.getElement("notice_date"));
        assertEquals("2029-02-28", mm.getElement("first_anniversary"));
        assertEquals(11, ((Number) mm.getElement("term_check")).intValue());
        assertEquals(11, ((Number) mm.getElement("months_used")).intValue());
        assertEquals(0, ((Number) mm.getElement("months_remaining")).intValue());
        assertEquals(0, ((Number) mm.getElement("years_used")).intValue());
    }

    @Test
    void monthAndYearPluginsRefuseWhatTheDayPluginsRefuse() throws TimeoutException {
        // unit-test-date-arithmetic-2: a date-time, an absent request field, which reaches the plugin as null, and a
        // fraction of a month each abort the run with the reason
        var response = runGraph("unit-test-date-arithmetic-2",
                Map.of("start_date", "2026-06-01T00:00:00Z", "term_months", 24, "as_of", "2027-05-31"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Expected a date written as YYYY-MM-DD"),
                String.valueOf(response.getBody()));
        response = runGraph("unit-test-date-arithmetic-2", Map.of("term_months", 24, "as_of", "2027-05-31"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains(
                "Expected a date written as YYYY-MM-DD, with no time and no time zone, in addMonths - got null"),
                String.valueOf(response.getBody()));
        response = runGraph("unit-test-date-arithmetic-2",
                Map.of("start_date", "2026-06-01", "as_of", "2027-05-31"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains(
                "The months of addMonths must be a whole number - got null"), String.valueOf(response.getBody()));
        response = runGraph("unit-test-date-arithmetic-2",
                Map.of("start_date", "2026-06-01", "term_months", 1.5, "as_of", "2027-05-31"), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains(
                "The months of addMonths must be a whole number - got 1.5"), String.valueOf(response.getBody()));
    }

    @Test
    void mappingSourceResolvesDynamicVariablesVerbatim() throws TimeoutException {
        // unit-test-mapping-1: a {namespace.key} reference inside a mapping source resolves before the
        // source is read - a key segment of a keyed table, a list index, text in a constant and a plugin
        // argument - and the value goes in verbatim. A '!', '>', '&&' or '==' in a text constant does not
        // make the source a boolean expression, so nothing is quoted; a JSONPath filter is the one place
        // a text value is quoted, so that it reads as a string literal in the query
        var people = List.of(Map.of("name", "Peter", "team", "blue"), Map.of("name", "Paul", "team", "red"),
                Map.of("name", "Mary", "team", "blue"));
        var response = runGraph("unit-test-mapping-1", Map.of("state", "CA", "name", "Peter", "rival", "Paul",
                "index", 2, "items", List.of("a", "b", "c"), "people", people, "team", "blue"), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("39538223", mm.getElement("population"));
        assertEquals("c", mm.getElement("item"));
        assertEquals("population=39538223", mm.getElement("label"));
        assertEquals("Hello Peter!", mm.getElement("greeting"));
        assertEquals("Peter > Paul", mm.getElement("versus"));
        assertEquals("Peter && Paul == friends", mm.getElement("pair"));
        // the same rendering in a graph.math MAPPING statement, beside a CONDITION that keeps its quoting rules
        assertEquals("Hi Peter!", mm.getElement("statement"));
        assertEquals(true, mm.getElement("in_range"));
        // an unresolved reference renders the text null: in a constant it reads as null, and a composed key
        // misses, so the null-source rule leaves the output target untouched
        assertEquals("miss=null", mm.getElement("miss"));
        assertEquals("kept", mm.getElement("kept"));
        assertEquals(List.of("Peter", "Mary"), mm.getElement("team"));
        // a composed key is a plain key path, so it is case-sensitive (f:lookup compares case-insensitively)
        response = runGraph("unit-test-mapping-1", Map.of("state", "ca", "name", "Peter", "rival", "Paul",
                "index", 0, "items", List.of("a"), "people", people, "team", "blue"), Map.of());
        assertEquals(200, response.getStatus());
        mm = bodyMap(response);
        assertFalse(mm.exists("population"));
        assertEquals("a", mm.getElement("item"));
        log.info("a mapping source resolves its dynamic variables verbatim");
    }

    @Test
    void aValueSubstitutedIntoJsonPathIsCheckedWhereItLands() throws TimeoutException {
        // unit-test-jsonpath-2 (shared with the Rust engine): a reference in a JSONPath source is substituted
        // before the query is parsed, each value checked where it lands (RFC-0010) - a quote and a trailing
        // backslash are escaped inside the author's literal and in the literal a bare filter value becomes, so
        // they stay text; the graph.math CONDITION quotes the same value with its backslash escaped
        for (var team : List.of("it's", "back\\")) {
            var people = List.of(Map.of("name", "Ann", "team", team), Map.of("name", "Bob", "team", "blue"));
            var response = runGraph("unit-test-jsonpath-2", Map.of("data", Map.of("item", "found"),
                    "key", "item", "team", team, "people", people), Map.of());
            assertEquals(200, response.getStatus(), team);
            var mm = bodyMap(response);
            assertEquals("found", mm.getElement("by_key"));
            assertEquals(List.of("Ann"), mm.getElement("in_literal"), team);
            assertEquals(List.of("Ann"), mm.getElement("in_filter"), team);
            assertEquals(true, mm.getElement("same"), team);
        }
        // a value that would add a wildcard to the query fails the mapping by name
        var response = runGraph("unit-test-jsonpath-2", Map.of("data", Map.of("item", "found"),
                "key", "*", "team", "blue", "people", List.of()), Map.of());
        assertEquals(400, response.getStatus());
        assertTrue(String.valueOf(response.getError()).contains("Cannot substitute {input.body.key} into " +
                "'$.input.body.data.{input.body.key}' - '*' is not a key path"), String.valueOf(response.getError()));
    }

    @Test
    void jsonPathSourceTakesTheMercuryShape() throws TimeoutException {
        // unit-test-jsonpath-1 (shared with the Rust engine, which shapes its JSONPath results the same way):
        // Mercury shapes a $. result by the kind of path, not the number of matches. A definite path yields the
        // value, or null when it is absent; an indefinite path always yields a list - one match is a one-element
        // list and none an empty list - unless a member name before its first indefinite step is missing, which
        // yields null, so the null-source rule leaves an output target untouched
        var people = List.of(Map.of("name", "Peter", "team", "blue"), Map.of("name", "Paul", "team", "red"),
                Map.of("name", "Mary", "team", "blue"));
        var response = runGraph("unit-test-jsonpath-1", Map.of("people", people), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals("Paul", mm.getElement("definite"));
        assertEquals(List.of("Paul"), mm.getElement("one_match"));
        assertEquals(List.of(), mm.getElement("no_match"));
        assertEquals(List.of("Peter", "Paul", "Mary"), mm.getElement("wildcard"));
        assertEquals(List.of("Peter"), mm.getElement("slice"));
        assertEquals(List.of("blue", "red", "blue"), mm.getElement("deep_scan"));
        assertEquals(List.of(), mm.getElement("missing_leaf"));
        assertEquals(List.of(), mm.getElement("missing_index"));
        assertEquals("kept", mm.getElement("missing_name"));
        assertEquals("kept", mm.getElement("definite_missing"));
        log.info("a JSONPath mapping source takes the Mercury shape");
    }

    @Test
    void mathExpressionNamesTheUnresolvedVariable() throws TimeoutException {
        // unit-test-math-1 (issue #453): the seed's overlay 'input.body.threshold -> model.threshold'
        // clears the model variable when the input is absent and 'model.factor' is never set, so the
        // COMPUTE over {model.threshold} * {model.factor} resolves neither. The failure names every
        // unresolved variable, joined by 'or' - not the rendered text 'null'.
        var response = runGraph("unit-test-math-1", Map.of(), Map.of());
        assertNotEquals(200, response.getStatus());
        var error = String.valueOf(response.getBody());
        assertTrue(error.contains("Unknown identifier: model.threshold or model.factor"), error);
        assertTrue(error.contains("{model.threshold} * {model.factor}"), error);
        // one resolved: only the other is named
        response = runGraph("unit-test-math-1", Map.of("factor", 2), Map.of());
        assertNotEquals(200, response.getStatus());
        error = String.valueOf(response.getBody());
        assertTrue(error.contains("Unknown identifier: model.threshold ("), error);
        // the evaluator's own 'Unknown identifier: null' - a variable holding the TEXT "null" passes
        // the pre-check and renders as the identifier null - is pinpointed by re-rendering the
        // selectors: the culprit alone is named
        response = runGraph("unit-test-math-1", Map.of("threshold", "null", "factor", 2), Map.of());
        assertNotEquals(200, response.getStatus());
        error = String.valueOf(response.getBody());
        assertTrue(error.contains("Unknown identifier: model.threshold ("), error);
        assertFalse(error.contains("model.threshold or model.factor"), error);
        // with both inputs supplied the same expression computes
        response = runGraph("unit-test-math-1", Map.of("threshold", 5.5, "factor", 2), Map.of());
        assertEquals(200, response.getStatus());
        var mm = bodyMap(response);
        assertEquals(11.0, mm.getElement("doubled"));
    }

    @Test
    void conditionStoresADeclaredBoolean() throws TimeoutException {
        // unit-test-math-2 case 1: CONDITION evaluates a boolean whatever operators it carries - a
        // comparison, a bare boolean variable, a boolean operation over a prior result - and stores it
        var response = runGraph("unit-test-math-2", Map.of("case", 1, "a", 1, "b", 2, "flag", true), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var mm = bodyMap(response);
        assertEquals(true, mm.getElement("ok"));
        assertEquals(true, mm.getElement("same"));
        assertEquals(true, mm.getElement("gate"));
        response = runGraph("unit-test-math-2", Map.of("case", 1, "a", 3, "b", 2, "flag", false), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        mm = bodyMap(response);
        assertEquals(false, mm.getElement("ok"));
        assertEquals(false, mm.getElement("same"));
        assertEquals(false, mm.getElement("gate"));
    }

    @Test
    void booleanOperandIsRejectedByNameWhereverANumberIsNeeded() throws TimeoutException {
        // a JSON boolean in a numeric slot never computes as 1 or 0 - arithmetic (case 2), a relational
        // comparison (case 6) and a bare boolean COMPUTE result (case 7) all fail naming the selector
        for (int c : new int[] {2, 6, 7}) {
            var response = runGraph("unit-test-math-2", Map.of("case", c, "flag", true), Map.of());
            assertNotEquals(200, response.getStatus(), "case " + c);
            var error = String.valueOf(response.getBody());
            assertTrue(error.contains("Boolean operand: model.flag (true)"), "case " + c + ": " + error);
            assertTrue(error.contains("CONDITION"), "case " + c + ": " + error);
        }
        var response = runGraph("unit-test-math-2", Map.of("case", 6, "flag", false), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody())
                        .contains("Boolean operand: model.flag (false) in '{model.flag} < 1'"),
                String.valueOf(response.getBody()));
    }

    @Test
    void unknownFunctionOverflowAndDivisionByZeroFailByName() throws TimeoutException {
        // case 4: a misspelled function is rejected by name, never a silent no-op
        var response = runGraph("unit-test-math-2", Map.of("case", 4, "a", 1, "b", 2), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Unknown function: mn"),
                String.valueOf(response.getBody()));
        // case 3: an overflow to infinity fails naming the operator instead of traveling on as 'Infinity'
        response = runGraph("unit-test-math-2", Map.of("case", 3, "big", 1e308), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Arithmetic overflow in '*' (result Infinity)"),
                String.valueOf(response.getBody()));
        // case 5: a division by zero is an error, not an infinite amount - and the same expression computes
        response = runGraph("unit-test-math-2", Map.of("case", 5, "a", 1, "b", 0), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("Division by zero or arithmetic overflow in '/'"),
                String.valueOf(response.getBody()));
        response = runGraph("unit-test-math-2", Map.of("case", 5, "a", 1, "b", 4), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var mm = bodyMap(response);
        assertEquals(0.25, mm.getElement("x"));
    }

    @Test
    void helpFileFollowsNamingConvention() {
        // 'describe skill graph.task' resolves the file name by replacing dots with hyphens
        assertNotNull(GraphTaskTest.class.getResourceAsStream("/help/help graph-task.md"),
                "help file for graph.task is missing");
    }

    @Test
    void theProviderNamedOnTheNodeWinsAndGetsTheDefaultPath() throws TimeoutException {
        // 'v1.demo.task' exists locally, but the node names its provider: the call goes to the stub peer, and
        // the URL without a path gets /api/event (RFC-0017, D16)
        var response = runGraph("unit-test-task-10", Map.of("text", "remote"), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var mm = bodyMap(response);
        assertEquals("stub", mm.getElement("language"));
        assertEquals("v1.demo.task", mm.getElement("route"));
        assertEquals("remote", mm.getElement("echo.text"));
        log.info("graph.task called the provider named on the node");
    }

    @Test
    void theProvidersHeadersTravelOncePerForEachElement() throws TimeoutException {
        var response = runGraph("unit-test-task-11", Map.of("items", List.of(1, 2, 3)), Map.of());
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        assertInstanceOf(List.class, response.getBody(), String.valueOf(response.getBody()));
        var results = (List<?>) response.getBody();
        assertEquals(3, results.size());
        for (var item : results) {
            var mm = new MultiLevelMap(asMap(item));
            assertEquals("stub", mm.getElement("language"));
            assertEquals("polyglot.header.function", mm.getElement("route"));
            assertEquals("Bearer unit-token", mm.getElement("authorization"));
            assertEquals("provider", mm.getElement("note"));
        }
        log.info("graph.task sent the node's transport headers once per element");
    }

    @Test
    void aWrongRouteAtTheProviderIsTheNodesError() throws TimeoutException {
        // the provider is this engine's own /api/event, which serves its local routes only
        var response = runGraph("unit-test-task-12", Map.of("hello", "world"), Map.of());
        assertNotEquals(200, response.getStatus());
        assertTrue(String.valueOf(response.getBody()).contains("no.such.function.hot"),
                "unexpected error response: " + response.getBody());
        log.info("graph.task surfaced the provider's 404 as the node's error");
    }

    private static MultiLevelMap bodyMap(EventEnvelope response) {
        return new MultiLevelMap(asMap(response.getBody()));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        assertInstanceOf(Map.class, value, String.valueOf(value));
        return (Map<String, Object>) value;
    }

    private EventEnvelope runGraph(String graphId, Map<String, Object> body, Map<String, String> headers)
                                    throws TimeoutException {
        var request = new AsyncHttpRequest().setMethod(body.isEmpty()? "GET" : "POST").setTargetHost(target);
        if (!body.isEmpty()) {
            request.setBody(body).setHeader("Content-Type", "application/json");
        }
        request.setHeader("Accept", "application/json");
        headers.forEach(request::setHeader);
        request.setUrl("/api/graph/" + graphId);
        var event = new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(request);
        var po = PostOffice.trackable("unit.test", util32HexTraceId(graphId), "TEST /graph/" + graphId);
        var response = po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
        if (response.hasError()) {
            log.warn("HTTP-{} - {}", response.getStatus(), response.getBody());
        }
        return response;
    }

    private String util32HexTraceId(String seed) {
        return String.format("%032x", Math.abs(seed.hashCode()));
    }
}
