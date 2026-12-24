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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.util.Utility;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

import static com.accenture.minigraph.tests.AskHoldPath.ANSWER;
import static com.accenture.minigraph.tests.AskHoldPath.JANE;
import static com.accenture.minigraph.tests.AskHoldPath.MESSAGE;
import static com.accenture.minigraph.tests.AskHoldPath.NOTIFICATION;
import static com.accenture.minigraph.tests.AskHoldPath.QUESTION;
import static com.accenture.minigraph.tests.AskHoldPath.QUESTION_ID;
import static com.accenture.minigraph.tests.AskHoldPath.TYPE;
import static com.accenture.minigraph.tests.AskHoldPath.answer;
import static com.accenture.minigraph.tests.AskHoldPath.assertRefused;
import static com.accenture.minigraph.tests.AskHoldPath.assertWaiting;
import static com.accenture.minigraph.tests.AskHoldPath.body;
import static com.accenture.minigraph.tests.AskHoldPath.reply;
import static com.accenture.minigraph.tests.AskHoldPath.theQuestion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The contract-review demo graph end to end: a deterministic graph that asks a person on the hold path of RFC-0022.
 * The three functions of the {@code ask-person} extension, the engine's suspend and resume on a real (embedded)
 * Redis and the graph's decisions are the real ones; {@link MockAskPublisher} stands in for the broker, and the
 * test plays the gateway: it reads the question from the question topic and sends the reply to the resume link.
 */
class ContractReviewTest {
    private static final String GRAPH = "contract-review";
    private static final Map<String, Object> CLAUSE = Map.of("contract", "C-2041", "clause", 14,
            "supplier_wording", "The supplier's liability is limited to the contract value.");
    private static final List<Map<String, Object>> DECISION = List.of(
            answer("wording", "supplier"), answer("note", "Accepted as drafted"));
    private static String target;

    @BeforeAll
    static void beforeAll() throws IOException {
        target = AskHoldPath.start();
    }

    @AfterEach
    void brokerUp() {
        MockAskPublisher.FAILING.clear();
    }

    @Test
    void aClauseIsRequired() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        var response = post(cid, Map.of("contract", "C-2041"), null);
        assertEquals(400, response.getStatus());
        assertEquals("rejected", body(response).getElement(TYPE));
        assertTrue(MockAskPublisher.recordsFor(cid).isEmpty(), "nobody is asked");
    }

    @Test
    void aClauseIsDecidedByItsOwner() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        // run 1: the graph asks and suspends; the question is on the topic, with the resume link and its token
        var asked = post(cid, CLAUSE, null);
        var question = theQuestion(cid, GRAPH);
        var token = MockAskPublisher.tokenOf(question);
        assertWaiting(asked, question, token);
        assertEquals("fresh", body(asked).getElement("run"));
        assertTheQuestion(question, cid);
        // run 2: the caller polls without a token - the same wait, and nothing is published
        assertWaiting(post(cid, Map.of("note", "just checking"), null), question, token);
        // run 3: a reply whose choice is a label, not an option's value - refused, and the question stays open
        assertRefused(post(cid, reply(List.of(answer("wording", "Keep the template"), answer("note", "ok")), JANE),
                token), 400, "item 'wording' takes the value of one of its options", question);
        // run 4: a reply with a token that this installation did not sign
        assertRefused(post(cid, reply(DECISION, JANE), token.substring(0, token.length() - 4) + "AAAA"),
                401, "the token's signature is invalid", question);
        assertEquals(1, MockAskPublisher.recordsFor(cid).size(), "a poll and a refusal publish nothing");
        // run 5: the owner's reply - accepted, published, applied
        var decided = post(cid, reply(DECISION, JANE), token);
        assertEquals(200, decided.getStatus(), String.valueOf(decided.getBody()));
        var result = body(decided);
        assertEquals("decided", result.getElement(TYPE), String.valueOf(result.getMap()));
        assertEquals("supplier", result.getElement("wording"));
        assertEquals("Accepted as drafted", result.getElement("note"));
        assertEquals("jane.doe", result.getElement("answered_by.id"));
        assertEquals("resume", result.getElement("run"));
        assertAnsweredAndReported(cid, question);
        // run 6: the same reply again finds nothing waiting, and starts nothing
        var late = post(cid, reply(DECISION, JANE), token);
        assertEquals(409, late.getStatus(), String.valueOf(late.getBody()));
        assertEquals("already-answered", body(late).getElement(TYPE));
        assertEquals(3, MockAskPublisher.recordsFor(cid).size(), "a late reply publishes nothing");
    }

    @Test
    void aQuestionThatCannotBePublishedStopsTheRun() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        MockAskPublisher.FAILING.add(QUESTION);
        var failed = post(cid, CLAUSE, null);
        assertEquals(503, failed.getStatus(), String.valueOf(failed.getBody()));
        var body = body(failed);
        assertEquals("error", body.getElement(TYPE));
        assertEquals("the question could not be published to topic 'ask-person'", body.getElement(MESSAGE));
        assertEquals("ask", body.getElement("source"));
        // nothing was suspended: the same transaction without a clause is a fresh run, and it is rejected
        MockAskPublisher.FAILING.clear();
        var again = post(cid, Map.of("contract", "C-2041"), null);
        assertEquals(400, again.getStatus(), String.valueOf(again.getBody()));
        assertEquals("rejected", body(again).getElement(TYPE));
    }

    @Test
    void anAnswerThatCannotBePublishedIsRefusedAndTheQuestionStaysOpen() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        post(cid, CLAUSE, null);
        var question = theQuestion(cid, GRAPH);
        var token = MockAskPublisher.tokenOf(question);
        MockAskPublisher.FAILING.add(ANSWER);
        assertRefused(post(cid, reply(DECISION, JANE), token), 503,
                "the answer could not be published to topic 'notify-person'", question);
        // the broker is back: the same reply is accepted
        MockAskPublisher.FAILING.clear();
        var decided = post(cid, reply(DECISION, JANE), token);
        assertEquals(200, decided.getStatus(), String.valueOf(decided.getBody()));
        assertEquals("decided", body(decided).getElement(TYPE));
    }

    @Test
    void aNotificationThatCannotBePublishedNeverStopsTheRun() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        post(cid, CLAUSE, null);
        var question = theQuestion(cid, GRAPH);
        MockAskPublisher.FAILING.add(NOTIFICATION);
        var decided = post(cid, reply(DECISION, JANE), MockAskPublisher.tokenOf(question));
        assertEquals(200, decided.getStatus(), String.valueOf(decided.getBody()));
        assertEquals("decided", body(decided).getElement(TYPE));
        assertEquals(1, MockAskPublisher.messagesFor(cid, ANSWER).size());
        assertTrue(MockAskPublisher.messagesFor(cid, NOTIFICATION).isEmpty());
    }

    /** The question as the topic holds it: the author's texts, the items of the dataset node, the resume link. */
    private static void assertTheQuestion(Map<String, Object> question, String cid) {
        assertEquals(cid, question.get("correlation_id"));
        assertEquals("ask", question.get("node"));
        assertEquals("Contract review: a clause needs the owner's decision", question.get("description"));
        assertEquals("Clause 14 of contract C-2041 differs from the template", question.get("summary"));
        assertEquals(CLAUSE.get("supplier_wording"), question.get("details"));
        assertEquals("both", question.get("screening"));
        assertEquals(Map.of("contract", "C-2041", "clause", 14), question.get("context"));
        var items = (List<?>) question.get("items");
        assertEquals(List.of("wording", "note"), items.stream().map(i -> ((Map<?, ?>) i).get("id")).toList());
        var resume = (Map<?, ?>) question.get("resume");
        assertEquals("POST", resume.get("method"));
        assertEquals("https://graphs.example.com/api/graph/" + GRAPH, resume.get("url"));
        assertEquals(cid, ((Map<?, ?>) resume.get("headers")).get("X-Correlation-Id"));
    }

    /** After the accepted reply: the answer and then the notification, both on the notify topic. */
    private static void assertAnsweredAndReported(String cid, Map<String, Object> question) {
        var records = MockAskPublisher.recordsFor(cid);
        assertEquals(List.of(QUESTION, ANSWER, NOTIFICATION), records.stream().map(r -> r.get(TYPE)).toList());
        records.stream().skip(1).forEach(r -> assertEquals(MockAskPublisher.NOTIFY_TOPIC, r.get("topic")));
        var answered = MockAskPublisher.messagesFor(cid, ANSWER).getFirst();
        assertEquals(question.get("id"), answered.get(QUESTION_ID));
        assertEquals("answer", answered.get("node"));
        assertEquals(JANE, answered.get("answered_by"));
        assertEquals(DECISION, answered.get("answers"));
        var notified = MockAskPublisher.messagesFor(cid, NOTIFICATION).getFirst();
        assertEquals(question.get("id"), notified.get(QUESTION_ID));
        assertEquals("report", notified.get("node"));
        assertEquals("Clause 14 of contract C-2041 is decided", notified.get("summary"));
        assertEquals("Accepted as drafted", notified.get("details"));
        assertNotNull(notified.get("id"));
    }

    private static EventEnvelope post(String cid, Map<String, Object> body, String token) throws TimeoutException {
        return AskHoldPath.post(target, GRAPH, cid, body, token);
    }
}
