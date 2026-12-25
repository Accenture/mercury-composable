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

import java.util.List;
import java.util.Map;

/**
 * What a consumer of the two topics does with a message (RFC-0022 section 9.1): it accepts a message of a type it
 * knows, ignores a field it does not know and a message whose type it does not know, and refuses another major
 * version. A gateway written in Java - the Simple inbox is one - calls it before it reads a message.
 * <p>
 * The engine publishes a question, an answer and a notification. A comment is a gateway's message (section 9.7):
 * the engine neither publishes nor reads one, and a gateway finds here what a comment needs.
 */
public final class MessageCheck {
    public static final String SPEC = "ask-person/1";
    public static final String QUESTION = "question";
    public static final String ANSWER = "answer";
    public static final String NOTIFICATION = "notification";
    public static final String COMMENT = "comment";
    private static final String SPEC_FIELD = "spec";
    private static final String TYPE_FIELD = "type";
    private static final List<String> COMMON = List.of("id", "time", "graph_id", "correlation_id");
    private static final Map<String, List<String>> NEEDS = Map.of(
            QUESTION, List.of("description", "summary", "items", "screening", "expires_at", "resume"),
            ANSWER, List.of("question_id", "answers", "answered_by"),
            NOTIFICATION, List.of("summary"),
            COMMENT, List.of("question_id", "text", "by"));

    private MessageCheck() { }

    /** What to do with a message. */
    public enum Verdict { ACCEPT, IGNORE, REFUSE }

    /**
     * @param verdict what to do with the message
     * @param reason why it is refused, or null
     */
    public record Result(Verdict verdict, String reason) { }

    /**
     * @param message a message as it was read from a topic
     * @return whether to accept it, ignore it or refuse it
     */
    public static Result of(Map<String, Object> message) {
        if (!(message.get(SPEC_FIELD) instanceof String spec) || spec.isBlank()) {
            return refuse("the message names no spec");
        }
        if (!SPEC.equals(spec)) {
            return refuse(spec + " is not a version this consumer reads");
        }
        if (!(message.get(TYPE_FIELD) instanceof String type) || !NEEDS.containsKey(type)) {
            return new Result(Verdict.IGNORE, null);
        }
        for (var field : COMMON) {
            if (message.get(field) == null) {
                return refuse(article(type) + " needs " + field);
            }
        }
        for (var field : NEEDS.get(type)) {
            if (message.get(field) == null) {
                return refuse(article(type) + " needs " + field);
            }
        }
        return new Result(Verdict.ACCEPT, null);
    }

    private static Result refuse(String reason) {
        return new Result(Verdict.REFUSE, reason);
    }

    private static String article(String type) {
        return (ANSWER.equals(type) ? "an " : "a ") + type;
    }
}
