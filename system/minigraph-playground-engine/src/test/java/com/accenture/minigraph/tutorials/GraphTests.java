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

package com.accenture.minigraph.tutorials;

import com.accenture.minigraph.start.PlaygroundLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.MultiLevelMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class GraphTests {
    private static final Logger log = LoggerFactory.getLogger(GraphTests.class);
    private static final String ASYNC_HTTP_CLIENT = "async.http.request";
    private static final long TIMEOUT = 8000;
    private static String target;

    @BeforeAll
    static void beforeAll() {
        PlaygroundLoader.main(new String[0]);
        var config = AppConfigReader.getInstance();
        var port = config.getProperty("rest.server.port");
        target = "http://localhost:" + port;
    }

    @SuppressWarnings("unchecked")
    @Test
    void healthCheck() throws ExecutionException, InterruptedException {
        var request = new AsyncHttpRequest();
        request.setMethod("GET").setTargetHost(target).setUrl("/health").setHeader("accept", "application/json");
        var po = PostOffice.trackable("unit.test", "2000", "TEST /health/check");
        var event = new EventEnvelope().setBody(request).setTo(ASYNC_HTTP_CLIENT);
        var response = po.request(event, TIMEOUT).get();
        assertInstanceOf(Map.class, response.getBody());
        var mm = new MultiLevelMap((Map<String, Object>) response.getBody());
        assertEquals(200, response.getStatus());
        assertEquals("minigraph-playground", mm.getElement("name"));
        assertEquals("mini-graph service", mm.getElement("dependency[0].service"));
    }

    @Test
    void tutorial1() throws TimeoutException {
        var result = runTutorial(1, Map.of());
        assertEquals("hello world", result);
        log.info("Tutorial 1 works");
    }

    @Test
    void tutorial2() throws TimeoutException {
        var result = runTutorial(2, Map.of("hello", "world"));
        assertEquals(Map.of("hello", "world"), result);
        log.info("Tutorial 2 works");
    }

    @Test
    void tutorial3() throws TimeoutException {
        var result = runTutorial(3, Map.of("person_id", 100));
        assertEquals(Map.of("name", "Peter", "address", "100 World Blvd"), result);
        log.info("Tutorial 3 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial3Negative() throws TimeoutException {
        var result = runTutorial(3, Map.of("person_id", 10));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Profile 10 not found", mm.getElement("message"));
        assertEquals(400, mm.getElement("status"));
        assertEquals("error", mm.getElement("type"));
        log.info("Tutorial 3 fails");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial4() throws TimeoutException {
        var result = runTutorial(4, Map.of("a", 100, "b", 200));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("a < b", mm.getElement("message"));
        assertEquals(300.0, mm.getElement("sum"));
        assertEquals(true, mm.getElement("less_than"));
        log.info("Tutorial 4 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial5() throws TimeoutException {
        var result = runTutorial(5, Map.of("person1", 100, "person2", 200));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertInstanceOf(List.class, mm.getElement("profile"));
        var list = (List<Map<String, Object>>) mm.getElement("profile");
        assertEquals(2, list.size());
        for (Map<String, Object> profile : list) {
            var name = profile.get("name");
            var address = profile.get("address");
            assertTrue(name.equals("Peter") || name.equals("Mary"));
            if ("Peter".equals(name)) {
                assertEquals("100 World Blvd", address);
            }
            if ("Mary".equals(name)) {
                assertEquals("200 World Blvd", address);
            }
        }
        log.info("Tutorial 5 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial6() throws TimeoutException {
        var result = runTutorial(6, Map.of("person_id", 100));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("name"));
        assertEquals("100 World Blvd", mm.getElement("address"));
        assertInstanceOf(List.class, mm.getElement("accounts"));
        var list = (List<Map<String, Object>>) mm.getElement("accounts");
        assertEquals(5, list.size());
        for (Map<String, Object> account : list) {
            var type = account.get("type");
            var id = account.get("id");
            var balance = account.get("balance");
            assertTrue(id.equals("a101") || id.equals("b202") || id.equals("c303") || id.equals("d400") || id.equals("e500"));
            if ("a101".equals(id)) {
                assertEquals("Saving", type);
                assertEquals(25032.13, balance);
            }
            if ("b202".equals(id)) {
                assertEquals("Current", type);
                assertEquals(6020.68, balance);
            }
            if ("c303".equals(id)) {
                assertEquals("C/D", type);
                assertEquals(120000.0, balance);
            }
            if ("d400".equals(id)) {
                assertEquals("apple", type);
                assertEquals(6000.0, balance);
            }
            if ("e500".equals(id)) {
                assertEquals("google", type);
                assertEquals(8200.0, balance);
            }
        }
        log.info("Tutorial 6 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial7() throws TimeoutException {
        var data = new HashMap<String, Object>();
        data.put("profile",
                Map.of("name", "Peter", "address1", "100 World Blvd", "address2", "New York"));
        var result = runTutorial(7, data);
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("name"));
        assertEquals("world", mm.getElement("hello"));
        assertEquals("100 World Blvd", mm.getElement("address[0]"));
        assertEquals("New York", mm.getElement("address[1]"));
        log.info("Tutorial 7 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial8() throws TimeoutException {
        var text = """
                {
                  "profile": {
                    "name": "Peter",
                    "account": [
                      {
                        "id": "100",
                        "amount": 18000.30,
                        "description": "Time deposit",
                        "type": "C/D"
                      },
                      {
                        "id": "200",
                        "amount": 62050.80,
                        "description": "Saving account",
                        "type": "Saving"
                      }
                    ]
                  }
                }
                """;
        var data = SimpleMapper.getInstance().getMapper().readValue(text, Map.class);
        var result = runTutorial(8, data);
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("name"));
        assertInstanceOf(List.class, mm.getElement("account"));
        var list = (List<Map<String, Object>>) mm.getElement("account");
        assertEquals(2, list.size());
        assertEquals(18000.3, mm.getElement("account[0].amount"));
        assertEquals(62050.8, mm.getElement("account[1].amount"));
        assertEquals("100", mm.getElement("account[0].id"));
        assertEquals("200", mm.getElement("account[1].id"));
        assertEquals("C/D", mm.getElement("account[0].type"));
        assertEquals("Saving", mm.getElement("account[1].type"));
        log.info("Tutorial 8 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial9() throws TimeoutException {
        var result = runTutorial(9, Map.of("a", 10, "b", 20));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals(30.0, mm.getElement("sum"));
        log.info("Tutorial 9 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial10() throws TimeoutException {
        var result = runTutorial(10, Map.of("person_id", 100));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("name"));
        assertEquals("100 World Blvd", mm.getElement("address"));
        log.info("Tutorial 10 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial11() throws TimeoutException {
        var result = runTutorial(11, Map.of("hello", "world", "message", "this is a good day"));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("world", mm.getElement("hello"));
        assertEquals("this is a good day", mm.getElement("message"));
        log.info("Tutorial 11 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial12() throws TimeoutException {
        var result = runTutorial(12, Map.of("person_id", 100, "exception", true));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("name"));
        assertEquals("100 World Blvd", mm.getElement("address"));
        log.info("Tutorial 12 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial13() throws TimeoutException {
        // graph.task invoking the AsyncHttpClient (async.http.request) - the input mapping
        // stages 'model.person_id' and resolves it as a dynamic variable in the url
        var result = runTutorial(13, Map.of("person_id", 100));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("100", mm.getElement("profile.id"));
        assertEquals("Peter", mm.getElement("profile.name"));
        assertEquals("100 World Blvd", mm.getElement("profile.address"));
        log.info("Tutorial 13 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void tutorial113() throws TimeoutException {
        var result = runTutorial(113, Map.of("person_id", 100, "exception", true));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("name"));
        assertEquals("100 World Blvd", mm.getElement("address"));
        log.info("Tutorial 113 works");
    }

    @SuppressWarnings("unchecked")
    @Test
    void highFrequencyCase() throws TimeoutException {
        var result = runTutorial(114, Map.of("person_id", 100, "exception", true));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals(400, mm.getElement("status"));
        assertEquals("Node fetcher executed too frequently", mm.getElement("message"));
        log.info("High frequency detected");
    }

    @SuppressWarnings("unchecked")
    @Test
    void joinBarrierWaitsForRetryingBranch() throws TimeoutException {
        // Join + RESET interplay: a join barrier must not count a branch whose
        // skill FAILED into its exception= route (skillRun is success-only), and
        // RESET clears the completion mark with the guard and state. Branch A
        // fails on the exception flag and retries through pause (300 ms) ->
        // recover-a while branch B reaches the join first - before the fix, the
        // join fired prematurely off the failed-run mark and silently lost
        // branch A from the output.
        var result = runGraph("unit-test-join-retry", Map.of("person_id", 100, "exception", true));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("Peter", mm.getElement("a-name"));
        assertEquals("B", mm.getElement("b"));
        log.info("Join barrier waits for a retrying branch");
    }

    @SuppressWarnings("unchecked")
    @Test
    void chainedJoinCountsOnlyAFiredUpstreamJoin() throws TimeoutException {
        // Chained joins: an upstream join that evaluated and SANK is still in
        // skillRun (its skill ran fine), so the downstream join must judge it
        // by the OUTCOME it recorded, not the run mark. Topology: slow-pre at
        // 200 ms feeds slow-x, and together with fast-y they feed j-one, which
        // chains into j-two alongside pace-z at 100 milliseconds. Timing: fast-y makes
        // j-one evaluate-and-sink at about 1 ms while pace-z reaches j-two at
        // about 100 milliseconds. Before the fix, j-two counted the sunk j-one off its
        // run mark, fired prematurely, and lost branch X.
        var result = runGraph("unit-test-join-chain", Map.of("probe", true));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        assertEquals("X", mm.getElement("x"));
        assertEquals("Y", mm.getElement("y"));
        assertEquals("Z", mm.getElement("z"));
        log.info("Chained join counts only a fired upstream join");
    }

    @Test
    @SuppressWarnings("unchecked")
    void fetcherCacheKeyUsesDictionaryDeclaredInputsOnly() throws TimeoutException {
        // Parity guard (finding F6, mirrored in the Rust port): the provider cache key
        // is built from the DICTIONARY-DECLARED inputs only. Two fetchers call the same
        // provider through different dictionaries that declare the same input
        // (person_id) while each fetcher stages a different undeclared parameter
        // (extra=alpha vs extra=beta). Correct behavior: one provider call, second
        // fetch served from cache. A regression to keying on the whole staged fetch
        // map would make it two calls.
        long before = com.accenture.minigraph.mock.CacheCounter.current();
        var result = runGraph("unit-test-cache-key", Map.of("person_id", 100));
        assertInstanceOf(Map.class, result);
        var mm = new MultiLevelMap((Map<String, Object>) result);
        long after = com.accenture.minigraph.mock.CacheCounter.current();
        assertEquals(1, after - before,
                "the provider must be called exactly once - the second fetch reads the cache");
        assertEquals(mm.getElement("count1"), mm.getElement("count2"),
                "both fetches must see the same cached response");
        log.info("Fetcher cache key is scoped to dictionary-declared inputs");
    }

    @Test
    @SuppressWarnings("unchecked")
    void requestHeaderLogMasksTheAuthorizationHeader() throws TimeoutException {
        // The provider declares demo-auth before log-request-headers: the first inserts the
        // Authorization header, the second logs the request's headers into the fetcher's
        // header.request section, which a mapper node then copies to the output.
        var result = runGraph("unit-test-request-headers", Map.of("person_id", 100));
        assertInstanceOf(Map.class, result);
        var body = (Map<String, Object>) result;
        // the provider received the header with its value
        assertEquals("Bearer fetcher", body.get("auth"));
        assertInstanceOf(Map.class, body.get("request_headers"));
        var logged = (Map<String, Object>) body.get("request_headers");
        // the log shows that the header was inserted, and holds *** in place of its value
        assertEquals("***", logged.get("Authorization"));
        assertEquals("application/json", logged.get("accept"));
        assertEquals("application/json", logged.get("content-type"));
        // no entry of the log holds the token, which is the fetcher's node name
        assertTrue(logged.values().stream().noneMatch(value -> String.valueOf(value).contains("fetcher")),
                "the log must not hold the token - " + logged.keySet());
        log.info("The request-header log masks the Authorization header");
    }

    private Object runGraph(String graphId, Map<String, Object> input) throws TimeoutException {
        var request = new AsyncHttpRequest().setMethod("POST").setTargetHost(target)
                .setBody(input).setHeader("Content-Type", "application/json")
                .setHeader("Accept", "application/json")
                .setUrl("/api/graph/" + graphId);
        var event = new EventEnvelope().setTo("async.http.request").setBody(request);
        var po = PostOffice.trackable("unit.test", String.format("%032x", 999), "TEST /graph/" + graphId);
        var response = po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
        if (response.hasError()) {
            log.error("RunGraph HTTP-{} - {}", response.getStatus(), response.getBody());
        }
        return response.getBody();
    }

    private Object runTutorial(int chapter, Map<String, Object> input) throws TimeoutException {
        var request = new AsyncHttpRequest().setMethod(input.isEmpty()? "GET" : "POST").setTargetHost(target);
        if (!input.isEmpty()) {
            request.setBody(input).setHeader("Content-Type", "application/json");
        }
        request.setHeader("Accept", "application/json");
        request.setUrl("/api/graph/tutorial-"+chapter);
        var event = new EventEnvelope().setTo("async.http.request").setBody(request);
        // use a W3C-compatible 32-hex trace ID (chapter encoded in the trailing digits) so the
        // tutorial exercises traceparent propagation across the HTTP boundary
        var traceId = String.format("%032x", chapter);
        var po = PostOffice.trackable("unit.test", traceId, "TEST /chapter/"+chapter);
        var response = po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
        if (response.hasError()) {
            log.error("RunTutorial HTTP-{} - {}", response.getStatus(), response.getBody());
        }
        return response.getBody();
    }
}
