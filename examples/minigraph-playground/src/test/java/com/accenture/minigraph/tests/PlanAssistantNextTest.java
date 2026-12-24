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
import static com.accenture.minigraph.tests.AskHoldPath.TYPE;
import static com.accenture.minigraph.tests.AskHoldPath.answer;
import static com.accenture.minigraph.tests.AskHoldPath.assertRefused;
import static com.accenture.minigraph.tests.AskHoldPath.assertWaiting;
import static com.accenture.minigraph.tests.AskHoldPath.body;
import static com.accenture.minigraph.tests.AskHoldPath.reply;
import static com.accenture.minigraph.tests.AskHoldPath.theQuestion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plan-assistant-next demo graph end to end: the ask row of the agent loop on the hold path of RFC-0022. The
 * model's question for the owner becomes one choice item of a question on the question topic - its options as
 * values and labels, so a gateway that does not know the graph renders it - and the owner's answer goes back to the
 * model as the call's result. The screening is both: a person or the auto-pilot agent answers, whoever is first.
 */
class PlanAssistantNextTest {
    private static final String GRAPH = "plan-assistant-next";
    private static final String TASK = "task";
    private static final String MIGRATION = "Plan the payment-service migration";
    private static String target;

    @BeforeAll
    static void beforeAll() throws IOException {
        target = AskHoldPath.start();
    }

    @Test
    void theOwnerPicksAPlanOnTheTopicAndTheAssistantWritesIt() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        // run 1: the model drafts the plans and asks - the ask row waits, as one choice on the question topic
        var asked = post(cid, Map.of(TASK, MIGRATION), null);
        var question = theQuestion(cid, GRAPH);
        var token = MockAskPublisher.tokenOf(question);
        assertWaiting(asked, question, token);
        var item = new MultiLevelMap(items(question).getFirst());
        assertEquals("choice", item.getElement("kind"), "options make a choice");
        assertTrue(String.valueOf(item.getElement("prompt")).contains("payment-service migration"));
        var options = options(item);
        assertEquals(3, options.size(), String.valueOf(options));
        options.forEach(o -> assertEquals(o.get("value"), o.get("label"), "a model's option is its own label"));
        assertEquals("both", question.get("screening"));
        assertEquals(1, question.get("turn"), "the question is asked on the first model turn");
        // run 2: an answer that is not one of the options is refused, and the question stays open
        var callId = String.valueOf(item.getElement("id"));
        assertRefused(post(cid, reply(List.of(answer(callId, "Something else entirely")), JANE), token), 400,
                "item '" + callId + "' takes the value of one of its options", question);
        // run 3: the owner picks - the answer is the ask call's result and the model writes the plan
        var chosen = String.valueOf(options.get(1).get("value"));
        var decided = post(cid, reply(List.of(answer(callId, chosen)), JANE), token);
        assertEquals(200, decided.getStatus(), String.valueOf(decided.getBody()));
        var plan = body(decided);
        assertEquals(ANSWER, plan.getElement(TYPE), String.valueOf(plan.getMap()));
        assertEquals("resume", plan.getElement("run"));
        var text = String.valueOf(plan.getElement(MESSAGE));
        assertTrue(text.contains("the owner chose " + chosen) && text.contains("Steps:"), text);
        assertEquals(List.of(QUESTION, ANSWER, NOTIFICATION),
                MockAskPublisher.recordsFor(cid).stream().map(r -> r.get(TYPE)).toList());
        var notified = MockAskPublisher.messagesFor(cid, NOTIFICATION).getFirst();
        assertEquals("The planning assistant wrote the plan", notified.get("summary"));
        assertTrue(String.valueOf(notified.get("details")).contains(chosen), String.valueOf(notified));
    }

    @Test
    void theAutoPilotAgentMayAnswerAQuestionScreenedBoth() throws TimeoutException {
        var cid = Utility.getInstance().getUuid();
        post(cid, Map.of(TASK, "Rotate the signing keys"), null);
        var question = theQuestion(cid, GRAPH);
        var item = new MultiLevelMap(items(question).getFirst());
        var chosen = String.valueOf(options(item).getFirst().get("value"));
        var decided = post(cid, reply(List.of(answer(String.valueOf(item.getElement("id")), chosen)), PILOT),
                MockAskPublisher.tokenOf(question));
        assertEquals(200, decided.getStatus(), String.valueOf(decided.getBody()));
        assertEquals(ANSWER, body(decided).getElement(TYPE));
        assertEquals(PILOT, MockAskPublisher.messagesFor(cid, ANSWER).getFirst().get("answered_by"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Map<String, Object> question) {
        return (List<Map<String, Object>>) question.get("items");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> options(MultiLevelMap item) {
        return (List<Map<String, Object>>) item.getElement("options");
    }

    private static EventEnvelope post(String cid, Map<String, Object> body, String token) throws TimeoutException {
        return AskHoldPath.post(target, GRAPH, cid, body, token);
    }
}
