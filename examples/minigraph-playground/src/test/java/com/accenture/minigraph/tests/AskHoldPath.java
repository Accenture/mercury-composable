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

package com.accenture.minigraph.tests;

import com.accenture.minigraph.start.MainApp;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.MultiLevelMap;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * What the tests of the three graphs on the hold path of RFC-0022 share: the application with its embedded Redis,
 * a request on a graph's own endpoint with or without the resume token, and a reply as a gateway sends it.
 */
final class AskHoldPath {
    static final String TYPE = "type";
    static final String MESSAGE = "message";
    static final String QUESTION = "question";
    static final String ANSWER = "answer";
    static final String NOTIFICATION = "notification";
    static final String QUESTION_ID = "question_id";
    static final String WAITING = "waiting";
    static final Map<String, Object> JANE = Map.of("kind", "human", "id", "jane.doe", "via", "unit-test");
    static final Map<String, Object> PILOT = Map.of("kind", "ai", "id", "autopilot", "via", "unit-test");
    private static final long TIMEOUT = 10000;

    private AskHoldPath() {
        // shared helpers
    }

    /** Start the application once, on the embedded Redis. */
    static String start() throws IOException {
        EmbeddedRedis.start();
        MainApp.main(new String[0]);
        return "http://127.0.0.1:" + AppConfigReader.getInstance().getProperty("rest.server.port");
    }

    /** A request on a graph's endpoint: a new run or a poll without a token, a reply with one. */
    static EventEnvelope post(String target, String graph, String cid, Map<String, Object> body, String token)
            throws TimeoutException {
        var request = new AsyncHttpRequest().setMethod("POST").setTargetHost(target)
                .setUrl("/api/graph/" + graph)
                .setBody(body)
                .setHeader("Content-Type", "application/json")
                .setHeader("Accept", "application/json")
                .setHeader("X-Correlation-Id", cid);
        if (token != null) {
            request.setHeader(MockAskPublisher.TOKEN_HEADER, token);
        }
        var event = new EventEnvelope().setTo("async.http.request").setBody(request);
        var po = PostOffice.trackable("unit.test",
                String.format("%032x", Math.abs(cid.hashCode())), "TEST /graph/" + graph);
        return po.asyncRequest(event, TIMEOUT).await(TIMEOUT, TimeUnit.MILLISECONDS);
    }

    /** The body of a reply: one answer for each item, and the gateway's statement of who answered. */
    static Map<String, Object> reply(List<Map<String, Object>> answers, Map<String, Object> by) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answers", answers);
        body.put("answered_by", by);
        return body;
    }

    static Map<String, Object> answer(String id, Object value) {
        return Map.of("id", id, "value", value);
    }

    @SuppressWarnings("unchecked")
    static MultiLevelMap body(EventEnvelope response) {
        assertInstanceOf(Map.class, response.getBody(), String.valueOf(response.getBody()));
        return new MultiLevelMap((Map<String, Object>) response.getBody());
    }

    /** The one question of a transaction that the question topic holds, with the headers it was published with. */
    static Map<String, Object> theQuestion(String cid, String graph) {
        var records = MockAskPublisher.recordsFor(cid).stream().filter(r -> QUESTION.equals(r.get(TYPE))).toList();
        assertEquals(1, records.size(), "a question is published once: " + records);
        var rec = records.getFirst();
        assertEquals(MockAskPublisher.QUESTION_TOPIC, rec.get("topic"));
        assertEquals("ask-person/1", rec.get("spec"));
        assertEquals(graph, rec.get("graph_id"));
        return MockAskPublisher.messagesFor(cid, QUESTION).getFirst();
    }

    /** What a caller is told while a question waits: its id and its expiry, and never the token. */
    static void assertWaiting(EventEnvelope response, Map<String, Object> question, String token) {
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var body = body(response);
        assertEquals(WAITING, body.getElement(TYPE), String.valueOf(body.getMap()));
        assertEquals(question.get("id"), body.getElement(QUESTION_ID));
        assertEquals(question.get("expires_at"), body.getElement("expires_at"));
        assertFalse(String.valueOf(body.getMap()).contains(token), "the staged reply never holds the token");
    }

    /** A refused reply: the refusal's status and reason, the question as it was, and nothing published. */
    static void assertRefused(EventEnvelope response, int status, String reason, Map<String, Object> question) {
        assertEquals(status, response.getStatus(), String.valueOf(response.getBody()));
        var body = body(response);
        assertEquals(reason, body.getElement(MESSAGE), String.valueOf(body.getMap()));
        assertEquals(WAITING, body.getElement(TYPE), "the question still waits");
        assertEquals(question.get("id"), body.getElement(QUESTION_ID));
    }
}
