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

package org.platformlambda.askperson;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.Utility;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The three functions through the platform: each registers itself from the classpath scan, reads the application's
 * configuration and publishes through the route that {@code ask.publish.route} names - here a recorder, as an
 * installation without Kafka binds a publisher of its own. The path {@code graph.task} uses is exercised: the
 * headers of the graph context, the request and response codec, and a refusal that reaches the caller with its
 * status.
 */
class AskPlatformTest {
    private static final String PUBLISHER = "test.ask.publisher";
    private static final String OFFLINE = "offline";
    private static final String HEADERS = "headers";
    private static final String BODY = "body";
    private static final String GRAPH = "contract-review";
    private static final String CID = "contract101";
    private static final String TOPIC = "topic";
    private static final String TYPE = "type";
    private static final String QUESTION_TOPIC = "questions-test";
    private static final String NOTIFY_TOPIC = "answers-test";
    private static final List<Map<String, Object>> PUBLISHED = new CopyOnWriteArrayList<>();
    private static String signingText;
    private static String previousText;

    @BeforeAll
    static void boot() throws InterruptedException {
        // The values that the two references of the test's application.properties resolve to. A reference is
        // resolved once, when the configuration is first loaded - by whichever test class runs first - so the
        // build puts both into the test JVM before any class loads (pom.xml). A run outside Maven, where this
        // class is the first to load the configuration, gives them a value here.
        signingText = referenceValue("ask.test.signing.text", "current-");
        previousText = referenceValue("ask.test.previous.text", "previous-");
        AutoStart.main(new String[0]);
        var platform = Platform.getInstance();
        for (var route : List.of("ask.person", "ask.answer", "notify.person")) {
            BlockingQueue<Boolean> ready = new ArrayBlockingQueue<>(1);
            platform.waitForProvider(route, 20).onSuccess(ready::add);
            assertEquals(Boolean.TRUE, ready.poll(20, TimeUnit.SECONDS), route + " did not register itself");
        }
        platform.registerPrivate(PUBLISHER,
                (TypedLambdaFunction<Map<String, Object>, Object>) (headers, input, instance) -> {
                    if (OFFLINE.equals(headers.get(TOPIC))) {
                        throw new AppException(500, "broker offline");
                    }
                    PUBLISHED.add(Map.of(HEADERS, Map.copyOf(headers), BODY, input));
                    return true;
                }, 1);
    }

    @BeforeEach
    void reset() {
        PUBLISHED.clear();
    }

    @Test
    void aQuestionIsAskedAnsweredAndFollowedByANotification() throws Exception {
        var asked = call("ask.person", "ask", null, question());
        assertEquals(200, asked.getStatus(), String.valueOf(asked.getError()));
        var result = body(asked);
        var question = map(PUBLISHED.getFirst().get(BODY));
        assertEquals(QUESTION_TOPIC, headers(0).get(TOPIC));
        assertEquals("question", headers(0).get(TYPE));
        assertEquals(AskProtocol.SPEC, headers(0).get("spec"));
        assertEquals(GRAPH, headers(0).get("graph_id"));
        assertEquals(result.get(AskProtocol.QUESTION_ID), question.get("id"));
        var resume = map(question.get("resume"));
        assertEquals("https://graphs.example.com/api/graph/" + GRAPH, resume.get("url"));
        var link = map(resume.get(HEADERS));
        assertEquals(CID, link.get("X-Correlation-Id"));

        var reply = new HashMap<String, Object>();
        reply.put("question", result.get("question"));
        reply.put("correlation_id", CID);
        reply.put("token", link.get(AskProtocol.RESUME_TOKEN_HEADER));
        reply.put("answers", List.of(Map.of("id", "ok", "value", true)));
        reply.put(AskProtocol.ANSWERED_BY, Map.of("kind", "human", "id", "jane.doe", "via", "unit-test"));
        var answered = call("ask.answer", "answer", null, reply);
        assertEquals(200, answered.getStatus(), String.valueOf(answered.getError()));
        assertEquals(Boolean.TRUE, body(answered).get(AskProtocol.ACCEPTED));
        assertEquals(NOTIFY_TOPIC, headers(1).get(TOPIC));
        assertEquals("answer", headers(1).get(TYPE));
        assertEquals(question.get("id"), map(PUBLISHED.get(1).get(BODY)).get(AskProtocol.QUESTION_ID));

        var notified = call("notify.person", "report", null,
                Map.of("correlation_id", CID, "summary", "The report was sent"));
        assertEquals(200, notified.getStatus(), String.valueOf(notified.getError()));
        assertEquals("notification", headers(2).get(TYPE));
        assertEquals(body(notified).get("id"), map(PUBLISHED.get(2).get(BODY)).get("id"));
    }

    @Test
    void everyKeyIsReadFromAConfigurationFile() {
        // each key is set in the test's application.properties; a key under another that holds a value would
        // have turned that value into a map, and the function would have read its default or nothing
        var settings = AskSettings.fromConfig();
        assertEquals(signingText, settings.tokenKey());
        assertEquals(previousText, settings.previousKey());
        assertEquals("https://graphs.example.com/api/graph/" + AskSettings.GRAPH_ID, settings.resumeUrl());
        assertEquals(QUESTION_TOPIC, settings.questionTopic());
        assertEquals(NOTIFY_TOPIC, settings.notifyTopic());
        assertEquals(PUBLISHER, settings.publishRoute());
    }

    @Test
    void aTokenSignedWithThePreviousTextIsAcceptedDuringARotation() throws Exception {
        var asked = body(call("ask.person", "ask", null, question()));
        long expiry = Instant.parse(String.valueOf(asked.get(AskProtocol.EXPIRES_AT))).getEpochSecond();
        var payload = new ResumeToken.Payload(GRAPH, CID, String.valueOf(asked.get(AskProtocol.QUESTION_ID)), expiry);
        var reply = new HashMap<String, Object>();
        reply.put("question", asked.get("question"));
        reply.put("correlation_id", CID);
        reply.put("token", ResumeToken.issue(payload, previousText.getBytes(StandardCharsets.UTF_8)));
        reply.put("answers", List.of(Map.of("id", "ok", "value", false)));
        reply.put(AskProtocol.ANSWERED_BY, Map.of("kind", "human", "id", "jane.doe", "via", "unit-test"));
        var answered = call("ask.answer", "answer", null, reply);
        assertEquals(200, answered.getStatus(), String.valueOf(answered.getError()));
        assertEquals(Boolean.TRUE, body(answered).get(AskProtocol.ACCEPTED));
        // and a text that is neither the current nor the previous one signs nothing
        reply.put("token", ResumeToken.issue(payload, "another-installation".getBytes(StandardCharsets.UTF_8)));
        var refused = call("ask.answer", "answer", null, reply);
        assertEquals(401, refused.getStatus());
        assertEquals("the token's signature is invalid", refused.getError());
    }

    @Test
    void anIterationIsRefusedBeforeAnythingIsPublished() throws Exception {
        var refused = call("ask.person", "ask", "0", question());
        assertEquals(400, refused.getStatus());
        assertTrue(String.valueOf(refused.getError()).startsWith("ask.person does not run in a for_each iteration"),
                String.valueOf(refused.getError()));
        assertTrue(PUBLISHED.isEmpty());
    }

    @Test
    void aQuestionThatCannotBePublishedFailsTheNode() throws Exception {
        var input = question();
        input.put(TOPIC, OFFLINE);
        var failed = call("ask.person", "ask", null, input);
        assertEquals(503, failed.getStatus());
        assertEquals("the question could not be published to topic '" + OFFLINE + "'", failed.getError());
        assertTrue(PUBLISHED.isEmpty());
    }

    @Test
    void aRequestWithoutATokenIsNotAReply() throws Exception {
        var held = call("ask.answer", "answer", null, Map.of("correlation_id", CID));
        assertEquals(200, held.getStatus(), String.valueOf(held.getError()));
        assertEquals(Boolean.FALSE, body(held).get(AskProtocol.ACCEPTED));
        assertTrue(PUBLISHED.isEmpty());
    }

    @Test
    void aPublishRouteThatIsNotThereAnswersNoPublish() {
        var po = new PostOffice("unit.test", "trace-ask-person", "TEST /ask-person");
        var publisher = new PlatformPublisher(po, "no.such.publisher");
        assertFalse(publisher.publish("ask-person", Map.of(TYPE, "question"), Map.of("id", "q1")));
    }

    private static String referenceValue(String name, String prefix) {
        var value = System.getProperty(name);
        if (value == null) {
            value = prefix + Utility.getInstance().getUuid();
            System.setProperty(name, value);
        }
        return value;
    }

    private static Map<String, Object> question() {
        var input = new HashMap<String, Object>();
        input.put("correlation_id", CID);
        input.put("description", "Daily report");
        input.put("summary", "The report is ready to send");
        input.put("items", List.of(Map.of("id", "ok", "kind", "yes_no", "prompt", "Send the report?")));
        input.put("ttl", "5m");
        return input;
    }

    private static EventEnvelope call(String route, String node, String iteration, Map<String, Object> input)
            throws ExecutionException, InterruptedException {
        var event = new EventEnvelope().setTo(route).setBody(input)
                .setHeader(AskProtocol.X_GRAPH_ID, GRAPH).setHeader(AskProtocol.X_NODE, node);
        if (iteration != null) {
            event.setHeader(AskProtocol.X_ITERATION_INDEX, iteration);
        }
        var po = new PostOffice("unit.test", "trace-ask-person", "TEST /ask-person");
        return po.request(event, 15000).get();
    }

    private static Map<String, Object> body(EventEnvelope response) {
        return map(response.getBody());
    }

    private static Map<String, Object> headers(int index) {
        return map(PUBLISHED.get(index).get(HEADERS));
    }

    /** A value that is not an object fails the cast, and so the test. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }
}
