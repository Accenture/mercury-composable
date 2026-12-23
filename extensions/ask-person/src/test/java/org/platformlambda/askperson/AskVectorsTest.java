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

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.util.ConfigReader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Runs the shared vector file {@code ask-person-vectors.json} - the contract of RFC-0022 as cases - against the
 * protocol, with a recorder in the publisher's place, the clock of each case and the ids each case gives. No broker
 * runs and nothing waits on real time. The Rust crate and, for the messages, the language packs run the same file.
 */
class AskVectorsTest {
    private static final Map<String, Object> VECTORS = load();
    private static final String CASES = "cases";
    private static final String NAME = "name";
    private static final String STATUS = "status";
    private static final String REASON = "reason";
    private static final String EXPECT = "expect";
    private static final String TOKEN = "token";
    private static final String SIGNING_TEXTS = "signing_texts";

    /** The publisher of a case: it records what it is handed, or acknowledges nothing. */
    private static final class Recorder implements Publisher {
        private final boolean fails;
        private final List<Map<String, Object>> published = new ArrayList<>();

        private Recorder(boolean fails) {
            this.fails = fails;
        }

        @Override
        public boolean publish(String topic, Map<String, String> headers, Map<String, Object> message) {
            if (fails) {
                return false;
            }
            var entry = new LinkedHashMap<String, Object>();
            entry.put("topic", topic);
            entry.put("headers", headers);
            entry.put("message", message);
            published.add(entry);
            return true;
        }
    }

    @FunctionalInterface
    private interface Call {
        Map<String, Object> apply(AskProtocol protocol, Map<String, String> headers, Map<String, Object> input)
                throws AppException;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> load() {
        try (InputStream in = AskVectorsTest.class.getResourceAsStream("/vectors/ask-person-vectors.json")) {
            if (in == null) {
                throw new IllegalStateException("ask-person-vectors.json is missing");
            }
            var text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return SimpleMapper.getInstance().getMapper().readValue(text, Map.class);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value == null ? Map.of() : (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> cases(String section, String key) {
        return (List<Map<String, Object>>) map(VECTORS.get(section)).get(key);
    }

    private static List<byte[]> keys(Object texts) {
        var keys = new ArrayList<byte[]>();
        for (var text : (List<?>) texts) {
            keys.add(String.valueOf(text).getBytes(StandardCharsets.UTF_8));
        }
        return keys;
    }

    private static AskSettings settings(Map<String, Object> replaced) {
        var merged = new HashMap<>(map(VECTORS.get("settings")));
        merged.putAll(replaced);
        return new AskSettings(text(merged, "token_key"), text(merged, "previous_key"), text(merged, "resume_url"),
                text(merged, "question_topic"), text(merged, "notify_topic"), "test.publisher",
                text(merged, "correlation_header"));
    }

    private static String text(Map<String, Object> map, String key) {
        return String.valueOf(map.get(key));
    }

    @Test
    void theFileNamesItsSpec() {
        assertEquals(AskProtocol.SPEC, VECTORS.get("spec"));
    }

    @TestFactory
    Stream<DynamicTest> aTokenIsIssued() {
        return cases(TOKEN, "issue").stream().map(c -> DynamicTest.dynamicTest(text(c, NAME), () -> {
            var payload = map(c.get("payload"));
            var issued = ResumeToken.issue(new ResumeToken.Payload(text(payload, "g"), text(payload, "c"),
                    text(payload, "q"), ((Number) payload.get("e")).longValue()),
                    text(c, "signing_text").getBytes(StandardCharsets.UTF_8));
            assertEquals(c.get(TOKEN), issued);
        }));
    }

    @TestFactory
    Stream<DynamicTest> aTokenIsVerified() {
        return cases(TOKEN, "verify").stream().map(c -> DynamicTest.dynamicTest(text(c, NAME), () -> {
            var token = text(c, TOKEN);
            var keys = keys(c.get(SIGNING_TEXTS));
            if (c.get(STATUS) == null) {
                var payload = ResumeToken.verify(token, keys);
                assertEquals(Json.canonical(c.get("payload")), Json.canonical(payload.toMap()));
            } else {
                var refused = assertThrows(AppException.class, () -> ResumeToken.verify(token, keys));
                assertEquals(((Number) c.get(STATUS)).intValue(), refused.getStatus());
                assertEquals(c.get(REASON), refused.getMessage());
            }
        }));
    }

    @TestFactory
    Stream<DynamicTest> askPerson() {
        return cases("ask", CASES).stream().map(c ->
                DynamicTest.dynamicTest(text(c, NAME), () -> run(c, AskProtocol::ask)));
    }

    @TestFactory
    Stream<DynamicTest> askAnswer() {
        return cases("answer", CASES).stream().map(c ->
                DynamicTest.dynamicTest(text(c, NAME), () -> run(c, AskProtocol::answer)));
    }

    @TestFactory
    Stream<DynamicTest> notifyPerson() {
        return cases("notify", CASES).stream().map(c ->
                DynamicTest.dynamicTest(text(c, NAME), () -> run(c, AskProtocol::notifyPerson)));
    }

    @TestFactory
    Stream<DynamicTest> aConsumerReadsAMessage() {
        return cases("consume", CASES).stream().map(c -> DynamicTest.dynamicTest(text(c, NAME), () -> {
            var result = MessageCheck.of(map(c.get("message")));
            assertEquals(text(c, EXPECT), result.verdict().name().toLowerCase());
            assertEquals(c.get(REASON), result.reason());
        }));
    }

    @Test
    void whatAskPersonReturnsHoldsNoToken() throws AppException {
        var c = cases("ask", CASES).getFirst();
        var recorder = new Recorder(false);
        var ids = new ArrayDeque<>(strings(c.get("ids")));
        long now = Instant.parse(text(c, "now")).toEpochMilli();
        var protocol = new AskProtocol(settings(Map.of()), recorder, () -> now, ids::remove);
        var result = protocol.ask(strings(map(c.get("headers"))), map(c.get("input")));
        var resume = map(map(recorder.published.getFirst().get("message")).get("resume"));
        var token = text(map(resume.get("headers")), AskProtocol.RESUME_TOKEN_HEADER);
        assertTrue(token.startsWith(ResumeToken.VERSION + "."));
        // the graph keeps the result in its model, and the model is persisted by a suspension
        assertFalse(Json.canonical(result).contains(token), "the token is not kept in the model");
        assertFalse(Json.canonical(result).contains("resume"));
    }

    @Test
    void aKeyThatIsNotSetHasItsDefault() {
        var settings = AskSettings.from(new ConfigReader().load(Map.of("rest.server.port", "8100")));
        assertEquals("ask-person", settings.questionTopic());
        assertEquals("notify-person", settings.notifyTopic());
        assertEquals("simple.kafka.notification", settings.publishRoute());
        assertEquals("X-Correlation-Id", settings.correlationHeader());
        assertEquals("http://127.0.0.1:8100/api/graph/" + AskSettings.GRAPH_ID, settings.resumeUrl());
        // no signing text: ask.person issues no token, and says which key is missing
        assertTrue(settings.signingKeys().isEmpty());
    }

    private static void run(Map<String, Object> c, Call call) {
        var recorder = new Recorder("fails".equals(c.get("publisher")));
        var ids = new ArrayDeque<>(strings(c.get("ids")));
        long now = Instant.parse(text(c, "now")).toEpochMilli();
        var protocol = new AskProtocol(settings(map(c.get("settings"))), recorder, () -> now, ids::remove);
        var headers = strings(map(c.get("headers")));
        var input = map(c.get("input"));
        var expect = map(c.get(EXPECT));
        if (expect.get(STATUS) == null) {
            try {
                var result = call.apply(protocol, headers, input);
                assertEquals(Json.canonical(expect.get("result")), Json.canonical(result));
                assertEquals(Json.canonical(expect.get("published")), Json.canonical(recorder.published));
            } catch (AppException e) {
                fail("refused with " + e.getStatus() + ": " + e.getMessage());
            }
            return;
        }
        var refused = assertThrows(AppException.class, () -> call.apply(protocol, headers, input));
        assertEquals(((Number) expect.get(STATUS)).intValue(), refused.getStatus(), refused.getMessage());
        assertEquals(expect.get(REASON), refused.getMessage());
        assertTrue(recorder.published.isEmpty(), "a refusal publishes nothing");
        if (input.get(TOKEN) instanceof String token && token.length() > 8) {
            assertFalse(refused.getMessage().contains(token), "a refusal never holds the token");
        }
    }

    private static List<String> strings(Object list) {
        var strings = new ArrayList<String>();
        for (var value : (List<?>) list) {
            strings.add(String.valueOf(value));
        }
        return strings;
    }

    private static Map<String, String> strings(Map<String, Object> map) {
        var strings = new HashMap<String, String>();
        map.forEach((k, v) -> strings.put(k, String.valueOf(v)));
        return strings;
    }
}
