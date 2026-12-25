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

package org.platformlambda.simpleinbox;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.platformlambda.core.exception.AppException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two functions as the flow adapter and the timer reach them, and what the vector file does not hold: a
 * folder that cannot be written, the record of a comment that the sweep publishes, a publisher that fails, and
 * the most answers and comments that are kept.
 */
class InboxFunctionsTest {
    private static final ZoneId ZONE = ZoneId.of("+01:00");
    private static final Instant NOW = Instant.parse("2026-12-22T07:30:21Z");
    private static final String QUESTION_ID = "7f3a9c2e5b1d4f60a8c3e7d2b9f41a06";
    private static final String FILE = "20261222-083020-001-contract-review.md";
    private static final String OUTCOME = "outcome";
    private static final String EXPIRED = "expired";
    private static final String COMMENTS = "comments";
    private static final String TOPIC = "reviews-notify";
    @TempDir
    Path temp;

    private static Map<String, Object> question(String id, String expiresAt) {
        var message = new HashMap<String, Object>();
        message.put("spec", "ask-person/1");
        message.put("type", "question");
        message.put("id", id);
        message.put("time", "2026-12-22T07:30:20.001Z");
        message.put("graph_id", "contract-review");
        message.put("correlation_id", "contract101");
        message.put("description", "Contract review: a clause needs the owner's decision");
        message.put("summary", "Clause 14 differs from the template");
        message.put("items", List.of(Map.of("id", "go", "kind", "yes_no", "prompt", "May the contract be sent?")));
        message.put("screening", "human");
        message.put("expires_at", expiresAt);
        message.put("resume", Map.of("method", "POST", "url", "http://127.0.0.1:8085/api/graph/contract-review",
                "headers", Map.of("X-Correlation-Id", "contract101", "X-Resume-Token", "v1.a-placeholder")));
        return message;
    }

    private static Map<String, Object> answer(String id, String questionId) {
        var message = new HashMap<String, Object>();
        message.put("spec", "ask-person/1");
        message.put("type", "answer");
        message.put("id", id);
        message.put("time", "2026-12-22T08:02:11.482Z");
        message.put("graph_id", "contract-review");
        message.put("correlation_id", "contract101");
        message.put("question_id", questionId);
        message.put("answers", List.of(Map.of("id", "go", "value", true)));
        message.put("answered_by", Map.of("kind", "human", "id", "jane.doe", "via", "inbox-dashboard"));
        return message;
    }

    private static Map<String, Object> comment(String id, String questionId) {
        var message = new HashMap<String, Object>();
        message.put("spec", "ask-person/1");
        message.put("type", "comment");
        message.put("id", id);
        message.put("time", "2026-12-22T08:10:05.250Z");
        message.put("graph_id", "contract-review");
        message.put("correlation_id", "contract101");
        message.put("question_id", questionId);
        message.put("text", "Agreed with legal");
        message.put("by", Map.of("kind", "human", "id", "jane.doe", "via", "inbox-dashboard"));
        return message;
    }

    private static String hex(int number) {
        return String.format("%032x", number);
    }

    @Test
    void theIntakeAnswersWithTheOutcomeAndTheFile() throws AppException, IOException {
        var folder = temp.resolve("inbox");
        var intake = new InboxIntake(new SimpleInbox(folder, ZONE));
        var written = intake.handleEvent(Map.of(), question(QUESTION_ID, "2099-01-01T00:00:00Z"), 1);
        assertEquals(Map.of(OUTCOME, "written", "file", FILE), written);
        var text = Files.readString(folder.resolve(FILE), StandardCharsets.UTF_8);
        assertTrue(text.contains("State: open"), "a question that has not expired is open");
        assertTrue(text.contains("X-Resume-Token: v1.a-placeholder"), "the command carries the token");
        var again = intake.handleEvent(Map.of(), question(QUESTION_ID, "2099-01-01T00:00:00Z"), 1);
        assertEquals(Map.of(OUTCOME, "unchanged", "file", FILE), again);
        var ignored = intake.handleEvent(Map.of(), Map.of("spec", "ask-person/1", "type", "reminder"), 1);
        assertEquals(Map.of(OUTCOME, "ignored"), ignored);
    }

    @Test
    void aRecordThatIsNoJsonObjectIsRefused() {
        var intake = new InboxIntake(new SimpleInbox(temp.resolve("inbox"), ZONE));
        var bytes = "not json".getBytes(StandardCharsets.UTF_8);
        var refusal = assertThrows(AppException.class, () -> intake.handleEvent(Map.of(), bytes, 1));
        assertEquals(400, refusal.getStatus());
        assertEquals("the message is not a JSON object", refusal.getMessage());
        assertFalse(Files.exists(temp.resolve("inbox")), "a refused message creates nothing");
    }

    @Test
    void aFolderThatCannotBeWrittenFailsTheInvocation() throws IOException {
        var blocked = temp.resolve("a-file");
        Files.writeString(blocked, "this is a file, so no folder can be made of it");
        var intake = new InboxIntake(new SimpleInbox(blocked.resolve("inbox"), ZONE));
        var message = question(QUESTION_ID, "2099-01-01T00:00:00Z");
        var failure = assertThrows(AppException.class, () -> intake.handleEvent(Map.of(), message, 1));
        assertEquals(503, failure.getStatus());
        assertEquals("the inbox folder could not be written", failure.getMessage());
    }

    @Test
    void theSweepFunctionMarksAQuestionWhoseExpiryHasPassed() throws AppException, IOException {
        var folder = temp.resolve("inbox");
        var inbox = new SimpleInbox(folder, ZONE);
        inbox.intake(question(QUESTION_ID, "2026-12-22T08:00:00Z"), NOW);
        var sweep = new InboxSweep(inbox, TOPIC, (topic, headers, message) -> true);
        assertEquals(Map.of(EXPIRED, List.of(FILE), COMMENTS, 0), sweep.handleEvent(Map.of(), Map.of(), 1));
        assertTrue(Files.readString(folder.resolve(FILE), StandardCharsets.UTF_8).contains("State: expired"));
        assertEquals(Map.of(EXPIRED, List.of(), COMMENTS, 0), sweep.handleEvent(Map.of(), Map.of(), 1));
    }

    @Test
    void theSweepFunctionPublishesAComment() throws AppException, IOException {
        var folder = temp.resolve("inbox");
        var inbox = new SimpleInbox(folder, ZONE);
        inbox.intake(question(QUESTION_ID, "2099-01-01T00:00:00Z"), NOW);
        Files.writeString(folder.resolve(FILE), Files.readString(folder.resolve(FILE), StandardCharsets.UTF_8)
                + "\n- 2026-12-22 08:41 autopilot (ai): @human the knowledge base holds no earlier decision\n",
                StandardCharsets.UTF_8);
        var records = new ArrayList<Map<String, Object>>();
        var sweep = new InboxSweep(inbox, TOPIC, (topic, headers, message) -> {
            records.add(Map.of("topic", topic, "headers", headers, "message", message));
            return true;
        });
        assertEquals(Map.of(EXPIRED, List.of(), COMMENTS, 1), sweep.handleEvent(Map.of(), Map.of(), 1));
        assertEquals(1, records.size());
        assertEquals(TOPIC, records.getFirst().get("topic"));
        assertEquals(Map.of("type", "comment", "spec", "ask-person/1", "graph_id", "contract-review"),
                records.getFirst().get("headers"), "the record's headers repeat the type, the spec and the graph");
        var message = InboxMessage.mapOf(records.getFirst().get("message"));
        assertEquals("comment", message.get("type"));
        assertEquals(QUESTION_ID, message.get("question_id"));
        assertEquals("contract101", message.get("correlation_id"));
        assertEquals("2026-12-22T07:41:00.000Z", message.get("time"));
        assertEquals("@human the knowledge base holds no earlier decision", message.get("text"));
        assertEquals(Map.of("kind", "ai", "id", "autopilot", "via", "simple-inbox"), message.get("by"));
        assertEquals("human", message.get("refer_to"));
        assertEquals("comment", InboxMessage.read(message), "what the inbox publishes is what a gateway accepts");
        assertEquals(Map.of(EXPIRED, List.of(), COMMENTS, 0), sweep.handleEvent(Map.of(), Map.of(), 1));
        assertEquals(1, records.size(), "a comment is published once");
    }

    @Test
    void aCommentThatThePublisherDidNotTakeWaitsWithTheOnesBehindIt() throws AppException, IOException {
        var folder = temp.resolve("inbox");
        var inbox = new SimpleInbox(folder, ZONE);
        inbox.intake(question(QUESTION_ID, "2099-01-01T00:00:00Z"), NOW);
        Files.writeString(folder.resolve(FILE), Files.readString(folder.resolve(FILE), StandardCharsets.UTF_8)
                + "\n- 2026-12-22 08:41 jane.doe: first\n- 2026-12-22 08:42 jane.doe: second\n"
                + "- 2026-12-22 08:43 jane.doe: third\n", StandardCharsets.UTF_8);
        var texts = new ArrayList<Object>();
        var down = new InboxSweep(inbox, TOPIC, (topic, headers, message) -> {
            texts.add(message.get("text"));
            return texts.size() < 2;
        });
        assertEquals(Map.of(EXPIRED, List.of(), COMMENTS, 1), down.handleEvent(Map.of(), Map.of(), 1));
        assertEquals(List.of("first", "second"), texts, "the sweep stops at the comment that was not taken");
        texts.clear();
        var up = new InboxSweep(inbox, TOPIC, (topic, headers, message) -> texts.add(message.get("text")));
        assertEquals(Map.of(EXPIRED, List.of(), COMMENTS, 2), up.handleEvent(Map.of(), Map.of(), 1));
        assertEquals(List.of("second", "third"), texts, "the next sweep publishes what waited, and not the first");
    }

    @Test
    void theTopicOfTheCommentsIsTheNotifyTopicWhenNoneIsNamed() {
        assertEquals("notify-person", InboxSweep.topicOf(null));
        assertEquals("notify-person", InboxSweep.topicOf("  "));
        assertEquals("reviews-notify", InboxSweep.topicOf(" reviews-notify "));
    }

    @Test
    void ofTheCommentsThatAreKeptTheOldestGoesWhenAnotherComes() throws AppException, IOException {
        var folder = temp.resolve("inbox");
        var inbox = new SimpleInbox(folder, ZONE);
        for (int i = 0; i <= SimpleInbox.KEPT_MOST; i++) {
            assertEquals("kept", inbox.intake(comment(hex(7000 + i), hex(i)), NOW).outcome());
        }
        assertEquals("kept", inbox.intake(comment(hex(7001), hex(1)), NOW).outcome(), "a redelivery is kept once");
        var first = inbox.intake(question(hex(0), "2099-01-01T00:00:00Z"), NOW);
        var second = inbox.intake(question(hex(1), "2099-01-01T00:00:00Z"), NOW);
        assertFalse(Files.readString(folder.resolve(first.file())).contains("[inbox-dashboard]"),
                "the comment that was kept first is gone");
        var text = Files.readString(folder.resolve(second.file()));
        assertEquals(1, text.split("\\[inbox-dashboard] jane.doe \\(human\\): Agreed with legal", -1).length - 1,
                "the next one is still kept, and written once");
    }

    @Test
    void ofTheAnswersThatAreKeptTheOldestGoesWhenAnotherComes() throws AppException, IOException {
        var folder = temp.resolve("inbox");
        var inbox = new SimpleInbox(folder, ZONE);
        for (int i = 0; i <= SimpleInbox.KEPT_MOST; i++) {
            assertEquals("kept", inbox.intake(answer(hex(5000 + i), hex(i)), NOW).outcome());
        }
        var first = inbox.intake(question(hex(0), "2099-01-01T00:00:00Z"), NOW);
        var second = inbox.intake(question(hex(1), "2099-01-01T00:00:00Z"), NOW);
        assertTrue(Files.readString(folder.resolve(first.file())).contains("State: open"),
                "the answer that was kept first is gone");
        assertTrue(Files.readString(folder.resolve(second.file())).contains("State: answered"),
                "the next one is still kept");
    }
}
