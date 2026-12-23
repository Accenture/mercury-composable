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

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.util.Utility;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A stand-in for the publisher of the ask-a-person protocol (RFC-0022): the test configuration binds it to
 * {@code ask.publish.route}, where an application binds {@code simple.kafka.notification}. It takes what the three
 * functions of the {@code ask-person} extension publish - the topic in a header, the type, the spec and the graph
 * as headers, the message as the body - records it and answers as a broker that acknowledged the record.
 * {@link #FAILING} makes it fail for a message type, as a broker that is down would, so the graphs' handlers are
 * exercised: a question that cannot be published stops the run, an answer that cannot be published is refused and
 * the question stays open, and a notification that cannot be published never stops a run.
 */
@PreLoad(route = "mock.ask.publisher", instances = 10)
public class MockAskPublisher implements TypedLambdaFunction<Map<String, Object>, Object> {
    public static final String QUESTION_TOPIC = "ask-person";
    public static final String NOTIFY_TOPIC = "notify-person";
    public static final String TOKEN_HEADER = "X-Resume-Token";
    /** Every record taken, in order: the topic, the three headers and the message. */
    public static final List<Map<String, Object>> PUBLISHED = new CopyOnWriteArrayList<>();
    /** The message types that the publisher fails for: question, answer, notification. */
    public static final Set<String> FAILING = ConcurrentHashMap.newKeySet();
    private static final String TYPE = "type";
    private static final String MESSAGE = "message";

    static {
        // The signing text of this run, ask.token.key, set when the classpath scan loads this function and so
        // before any graph runs. It is a system property and not a reference in the test's configuration: a
        // system property is read whenever the key is, while a reference is resolved once, when the
        // configuration is first loaded - by then nothing has set its value
        System.setProperty("ask.token.key", "test-" + Utility.getInstance().getUuid());
    }

    /** The records of one transaction, in the order they were taken. */
    public static List<Map<String, Object>> recordsFor(String correlationId) {
        return PUBLISHED.stream().filter(r -> correlationId.equals(message(r).get("correlation_id"))).toList();
    }

    /** The messages of one type of one transaction, in the order they were taken. */
    public static List<Map<String, Object>> messagesFor(String correlationId, String type) {
        return recordsFor(correlationId).stream().filter(r -> type.equals(r.get(TYPE)))
                .map(MockAskPublisher::message).toList();
    }

    /** The token of a question's resume link, which only a reader of the question topic holds. */
    @SuppressWarnings("unchecked")
    public static String tokenOf(Map<String, Object> question) {
        var resume = (Map<String, Object>) question.get("resume");
        return String.valueOf(((Map<String, Object>) resume.get("headers")).get(TOKEN_HEADER));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> message(Map<String, Object> rec) {
        return (Map<String, Object>) rec.get(MESSAGE);
    }

    @Override
    public Object handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        var type = headers.get(TYPE);
        if (FAILING.contains(type)) {
            throw new AppException(503, "the broker is down");
        }
        if (headers.get("topic") == null || type == null || input == null) {
            throw new AppException(400, "a record needs a topic header, a type header and a message");
        }
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("topic", headers.get("topic"));
        rec.put(TYPE, type);
        rec.put("spec", headers.get("spec"));
        rec.put("graph_id", headers.get("graph_id"));
        rec.put(MESSAGE, input);
        PUBLISHED.add(rec);
        return true;
    }
}
