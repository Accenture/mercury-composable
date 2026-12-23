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
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;

import static com.accenture.minigraph.tests.AskHoldPath.ANSWER;
import static com.accenture.minigraph.tests.AskHoldPath.JANE;
import static com.accenture.minigraph.tests.AskHoldPath.MESSAGE;
import static com.accenture.minigraph.tests.AskHoldPath.NOTIFICATION;
import static com.accenture.minigraph.tests.AskHoldPath.PILOT;
import static com.accenture.minigraph.tests.AskHoldPath.QUESTION;
import static com.accenture.minigraph.tests.AskHoldPath.QUESTION_ID;
import static com.accenture.minigraph.tests.AskHoldPath.TYPE;
import static com.accenture.minigraph.tests.AskHoldPath.assertRefused;
import static com.accenture.minigraph.tests.AskHoldPath.assertWaiting;
import static com.accenture.minigraph.tests.AskHoldPath.body;
import static com.accenture.minigraph.tests.AskHoldPath.reply;
import static com.accenture.minigraph.tests.AskHoldPath.theQuestion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The order-assistant-next demo graph end to end: the order assistant's agent loop on the hold path of RFC-0022.
 * The model turns are scripted by {@link MockLlmChat}; the loop, the tool routes, the three functions of the
 * {@code ask-person} extension and the suspension on a real (embedded) Redis are the real ones. The refund, a
 * marked write, becomes one yes-or-no item of a question on the question topic, recorded by
 * {@link MockAskPublisher}; the test plays the gateway and sends the supervisor's reply to the resume link.
 */
class OrderAssistantNextTest {
    private static final String GRAPH = "order-assistant-next";
    private static final String ASKED = "question";
    private static final String CALLS = "calls";
    private static final String TURN = "turn";
    /**
     * The demo's order book is shared by every test of this JVM and refunds an order once. This class refunds one
     * lost order, which no other test refunds; every other scenario here ends without a refund.
     */
    private static final String REFUNDED = "ORD-1004";
    private static final String NOT_REFUNDED = "ORD-1002";
    private static String target;

    @BeforeAll
    static void beforeAll() throws IOException {
        target = AskHoldPath.start();
    }

    @AfterEach
    void everythingUp() {
        MockAskPublisher.FAILING.clear();
        MockLlmChat.DOWN.set(false);
    }

    @Test
    void aDeliveredOrderIsAnsweredAndNobodyIsTold() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        var response = post(cid, Map.of(ASKED, "Where is my order ORD-1001?"), null);
        assertEquals(200, response.getStatus(), String.valueOf(response.getBody()));
        var answer = body(response);
        assertEquals(ANSWER, answer.getElement(TYPE));
        assertTrue(String.valueOf(answer.getElement(MESSAGE)).contains("delivered"));
        assertEquals(Map.of("x-graph-id", GRAPH, "x-node", "assist"), MockLlmChat.lastGraphContext());
        assertTrue(MockAskPublisher.recordsFor(cid).isEmpty(), "a run that asked nobody tells nobody");
    }

    @Test
    void aLostShipmentWaitsForTheSupervisorOnTheTopic() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        // run 1: the model checks the order and the shipment, then asks for the refund - the marked write waits
        var asked = post(cid, Map.of(ASKED, "My order " + REFUNDED + " never arrived. Can you help?"), null);
        var question = theQuestion(cid, GRAPH);
        var token = MockAskPublisher.tokenOf(question);
        assertWaiting(asked, question, token);
        assertEquals(2, body(asked).getElement(TURN), "the refund is asked for on the second model turn");
        var callId = assertTheRefundIsAsked(question, cid);
        assertEquals(question.get("items"), body(asked).getElement("items"), "the caller sees what waits");
        // run 2: the caller polls - the same wait, and nothing is published
        assertWaiting(post(cid, Map.of("note", "just checking"), null), question, token);
        // run 3: the auto-pilot agent answers a question that the graph screens for a person
        assertRefused(post(cid, reply(List.of(decision(callId, true, "Looks fine")), PILOT), token), 403,
                "an answer of kind ai is refused for a question screened human", question);
        assertEquals(1, MockAskPublisher.recordsFor(cid).size(), "a poll and a refusal publish nothing");
        // run 4: the supervisor approves - the loop runs the call it showed and the model answers
        var decided = post(cid, reply(List.of(decision(callId, true, "Checked with the carrier")), JANE), token);
        assertEquals(200, decided.getStatus(), String.valueOf(decided.getBody()));
        assertRefundIssued(body(decided));
        assertAnsweredAndReported(cid, question, "refund RF-");
        // run 5: the same reply again finds nothing waiting, and starts no conversation
        var late = post(cid, reply(List.of(decision(callId, true, "again")), JANE), token);
        assertEquals(409, late.getStatus(), String.valueOf(late.getBody()));
        assertEquals("already-answered", body(late).getElement(TYPE));
        assertEquals(3, MockAskPublisher.recordsFor(cid).size(), "a late reply publishes nothing");
    }

    @Test
    void aDeclinedRefundGoesBackToTheModelWithWhoDecided() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        post(cid, Map.of(ASKED, "Order " + NOT_REFUNDED + " is lost, I want my money back."), null);
        var question = theQuestion(cid, GRAPH);
        var callId = String.valueOf(items(question).getFirst().get("id"));
        var decided = body(post(cid, reply(List.of(decision(callId, false, "The customer prefers a replacement")),
                JANE), MockAskPublisher.tokenOf(question)));
        assertEquals(ANSWER, decided.getElement(TYPE), String.valueOf(decided.getMap()));
        var text = String.valueOf(decided.getElement(MESSAGE));
        // the note reaches the model with who decided and when in front of it, as ADR-0039 wrote it
        assertTrue(text.contains("could not issue") && text.contains("[jane.doe at ")
                && text.contains("] The customer prefers a replacement"), text);
        assertEquals("refused", calls(decided).getLast().get("status"), String.valueOf(calls(decided)));
    }

    @Test
    void aQuestionThatCannotBePublishedStopsTheRun() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        MockAskPublisher.FAILING.add(QUESTION);
        var failed = post(cid, Map.of(ASKED, "My order " + NOT_REFUNDED + " never arrived."), null);
        assertEquals(503, failed.getStatus(), String.valueOf(failed.getBody()));
        assertEquals("the question could not be published to topic 'ask-person'", body(failed).getElement(MESSAGE));
        assertEquals("ask", body(failed).getElement("source"));
        assertTrue(MockAskPublisher.recordsFor(cid).isEmpty());
    }

    @Test
    void aLoopThatFailsAfterTheAnswerEndsTheRunAndReportsIt() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        post(cid, Map.of(ASKED, "My order " + NOT_REFUNDED + " never arrived. Can you help?"), null);
        var question = theQuestion(cid, GRAPH);
        var callId = String.valueOf(items(question).getFirst().get("id"));
        // the answer is accepted and published; then the model cannot be reached. The supervisor declines here,
        // so that this test issues no refund: the order book is shared by every test of this JVM
        MockLlmChat.DOWN.set(true);
        var failed = post(cid, reply(List.of(decision(callId, false, "Not now")), JANE),
                MockAskPublisher.tokenOf(question));
        assertEquals(503, failed.getStatus(), String.valueOf(failed.getBody()));
        assertEquals("error", body(failed).getElement(TYPE));
        // the graph does not ask again - the approved call may have run - and the person is told
        assertEquals(List.of(QUESTION, ANSWER, NOTIFICATION),
                MockAskPublisher.recordsFor(cid).stream().map(r -> r.get(TYPE)).toList());
        var notified = MockAskPublisher.messagesFor(cid, NOTIFICATION).getFirst();
        assertEquals("The order assistant failed, and the run ended", notified.get("summary"));
        assertEquals(question.get("id"), notified.get(QUESTION_ID));
    }

    /** The question as the topic holds it: one yes-or-no item for the marked write, with the call as its context. */
    private static String assertTheRefundIsAsked(Map<String, Object> question, String cid) {
        assertEquals(cid, question.get("correlation_id"));
        assertEquals("ask", question.get("node"));
        assertEquals(2, question.get(TURN));
        assertEquals("human", question.get("screening"), "a refund is a supervisor's decision");
        assertEquals("Customer-support assistant: a refund waits for a supervisor", question.get("description"));
        assertNotNull(question.get("conversation"), "the transcript's conversation id");
        var items = items(question);
        assertEquals(1, items.size(), String.valueOf(items));
        var refund = new MultiLevelMap(items.getFirst());
        assertEquals("yes_no", refund.getElement("kind"));
        assertEquals("issue_refund", refund.getElement("prompt"));
        assertEquals("issue_refund", refund.getElement("context.name"));
        assertEquals("demo.refund.issue", refund.getElement("context.route"));
        assertEquals(REFUNDED, refund.getElement("context.input.order_id"));
        assertEquals(240.0, ((Number) refund.getElement("context.input.amount")).doubleValue());
        return String.valueOf(refund.getElement("id"));
    }

    private static void assertRefundIssued(MultiLevelMap answer) {
        assertEquals(ANSWER, answer.getElement(TYPE), String.valueOf(answer.getMap()));
        assertEquals("resume", answer.getElement("run"));
        assertEquals(3, answer.getElement(TURN));
        var text = String.valueOf(answer.getElement(MESSAGE));
        assertTrue(text.contains("refund RF-") && text.contains("240.0 USD"), text);
        assertEquals(List.of("issue_refund"), calls(answer).stream().map(c -> c.get("name")).toList());
        assertEquals("ok", calls(answer).getFirst().get("status"), String.valueOf(calls(answer)));
    }

    /** After the accepted reply: the answer and then the outcome, both on the notify topic. */
    private static void assertAnsweredAndReported(String cid, Map<String, Object> question, String outcome) {
        var records = MockAskPublisher.recordsFor(cid);
        assertEquals(List.of(QUESTION, ANSWER, NOTIFICATION), records.stream().map(r -> r.get(TYPE)).toList());
        var answered = MockAskPublisher.messagesFor(cid, ANSWER).getFirst();
        assertEquals(question.get("id"), answered.get(QUESTION_ID));
        assertEquals(JANE, answered.get("answered_by"));
        assertEquals(2, answered.get(TURN), "the answer carries the turn of its question");
        var notified = MockAskPublisher.messagesFor(cid, NOTIFICATION).getFirst();
        assertEquals("report", notified.get("node"));
        assertEquals("The order assistant answered the customer", notified.get("summary"));
        assertTrue(String.valueOf(notified.get("details")).contains(outcome), String.valueOf(notified));
        assertEquals(question.get("id"), notified.get(QUESTION_ID));
    }

    private static Map<String, Object> decision(String id, boolean approved, String note) {
        return Map.of("id", id, "value", approved, "note", note);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> question) {
        return (List<Map<String, Object>>) question.get("items");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calls(MultiLevelMap body) {
        return (List<Map<String, Object>>) body.getElement(CALLS);
    }

    private static EventEnvelope post(String cid, Map<String, Object> body, String token) throws TimeoutException {
        return AskHoldPath.post(target, GRAPH, cid, body, token);
    }
}
