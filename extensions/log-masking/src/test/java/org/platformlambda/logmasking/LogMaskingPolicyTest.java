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

package org.platformlambda.logmasking;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rewrite policy at work in the three log4j2 files that the module ships, with the sample rules:
 * what a line, a structured message, an attached exception and a trace record look like once the
 * engine's appenders have written them.
 */
class LogMaskingPolicyTest {
    private static final Logger log = LoggerFactory.getLogger(LogMaskingPolicyTest.class);
    private static final String TEXT_FORMAT = "/log-masking/log4j2.xml";
    private static final String JSON_FORMAT = "/log-masking/log4j2-json.xml";
    private static final String COMPACT_FORMAT = "/log-masking/log4j2-compact.xml";
    private static final String RULES = "classpath:/log-masking.yaml";
    private static final String ADDRESS = "someone@example.com";
    private static final String SECRET = "sample-word";
    private static final String MASKED_ADDRESS = "<e-mail>";
    private static final String CUSTOMER = "peter@customer.example.com";
    private static final List<String> FORMATS = List.of(TEXT_FORMAT, JSON_FORMAT, COMPACT_FORMAT);
    private static final String THIS_CLASS = LogMaskingPolicyTest.class.getName();
    private static final String STAND_IN = MaskedThrowable.class.getSimpleName();
    private static final String ROUTE = "log.masking.demo";
    private static final String TRACE_PATH = "TEST /log/masking";
    private static final String MESSAGE = "message";
    private static final String SOURCE = "source";
    private static final long WAIT_MS = 10000;

    @BeforeAll
    static void startPlatform() {
        // a start in this JVM must never end it, whatever an earlier test left behind
        LogMaskingStartup.onRefusal(() -> { });
        LogMasking.reset();
        AutoStart.main(new String[0]);
        LambdaFunction annotated = (headers, input, instance) -> {
            new PostOffice(headers, instance).annotateTrace("user", ADDRESS);
            return input;
        };
        Platform.getInstance().registerPrivate(ROUTE, annotated, 1);
    }

    @AfterEach
    void forget() {
        LogMasking.reset();
    }

    @Test
    void aLineIsMaskedInTheTextFormatAndKeepsItsSource() throws URISyntaxException {
        try (Capture capture = new Capture(TEXT_FORMAT)) {
            int here = new Throwable().getStackTrace()[0].getLineNumber();
            log.info("user {} signed in", ADDRESS);
            String line = capture.lineWith("signed in");
            assertTrue(line.endsWith("user " + MASKED_ADDRESS + " signed in"), line);
            // the line's source is still the caller, one line below the marker
            assertTrue(line.contains(" INFO  " + THIS_CLASS + ":" + (here + 1) + " - "), line);
            assertFalse(capture.text().contains(ADDRESS), capture.text());
        }
    }

    @Test
    void aStructuredMessageStaysStructuredInTheJsonFormat() throws URISyntaxException {
        try (Capture capture = new Capture(JSON_FORMAT)) {
            Map<String, Object> content = new LinkedHashMap<>();
            content.put("user", ADDRESS);
            content.put("attempt", 2);
            log.info("{}", content);
            Map<String, Object> written = capture.recordWith("attempt");
            Map<?, ?> message = assertInstanceOf(Map.class, written.get(MESSAGE));
            assertEquals(MASKED_ADDRESS, message.get("user"));
            assertEquals(2, ((Number) message.get("attempt")).intValue());
            assertEquals("INFO", written.get("level"));
            String source = String.valueOf(written.get(SOURCE));
            assertTrue(source.startsWith(THIS_CLASS + ".aStructuredMessageStaysStructuredInTheJsonFormat("), source);
            // the application's own map is the one it was
            assertEquals(ADDRESS, content.get("user"));
            assertFalse(capture.text().contains(ADDRESS), capture.text());
        }
    }

    @Test
    void aLineIsMaskedInTheCompactFormat() throws URISyntaxException {
        try (Capture capture = new Capture(COMPACT_FORMAT)) {
            log.warn("login failed for password={} at the gateway", SECRET);
            Map<String, Object> written = capture.recordWith("at the gateway");
            assertEquals("login failed for password=*** at the gateway", written.get(MESSAGE));
            assertEquals("WARN", written.get("level"));
            assertFalse(capture.text().contains(SECRET), capture.text());
        }
    }

    @Test
    void theMessageOfAnExceptionAndOfItsCauseIsMaskedAndTheFramesStay() throws URISyntaxException {
        try (Capture capture = new Capture(COMPACT_FORMAT)) {
            var cause = new IllegalArgumentException("password=" + SECRET + " was refused");
            var failure = new IllegalStateException("login failed for " + ADDRESS, cause);
            log.error("unable to sign in", failure);
            Map<String, Object> written = capture.recordWith("unable to sign in");
            List<?> stack = assertInstanceOf(List.class, written.get("stack"));
            assertEquals("java.lang.IllegalStateException: login failed for " + MASKED_ADDRESS, stack.getFirst());
            assertTrue(stack.contains("Caused by: java.lang.IllegalArgumentException: password=*** was refused"),
                    stack.toString());
            assertTrue(stack.stream().anyMatch(frame -> String.valueOf(frame).startsWith("at " + THIS_CLASS + ".")),
                    stack.toString());
            assertFalse(capture.text().contains(ADDRESS), capture.text());
            assertFalse(capture.text().contains(SECRET), capture.text());
            assertFalse(capture.text().contains(STAND_IN), capture.text());
            // the application's own exception is the one it was
            assertEquals("login failed for " + ADDRESS, failure.getMessage());
        }
    }

    @Test
    void anExceptionIsMaskedInTheTextFormatToo() throws URISyntaxException {
        try (Capture capture = new Capture(TEXT_FORMAT)) {
            var failure = new IllegalStateException("login failed for " + ADDRESS);
            log.error("unable to sign in", failure);
            String text = capture.text();
            // the exception prints under its own class name, with the masked text and its own frames
            assertTrue(text.lines().anyMatch(("java.lang.IllegalStateException: login failed for " + MASKED_ADDRESS)
                    ::equals), text);
            assertTrue(text.contains("at " + THIS_CLASS + ".anExceptionIsMaskedInTheTextFormatToo("), text);
            assertFalse(text.contains(ADDRESS), text);
            assertFalse(text.contains(STAND_IN), text);
        }
    }

    @Test
    void theTraceRecordPassesThroughTheRulesAndKeepsItsShape()
            throws URISyntaxException, ExecutionException, InterruptedException {
        try (Capture capture = new Capture(COMPACT_FORMAT)) {
            PostOffice po = new PostOffice("unit.test", "40100", TRACE_PATH);
            EventEnvelope response = po.request(new EventEnvelope().setTo(ROUTE).setBody("hello"), WAIT_MS).get();
            assertEquals(200, response.getStatus());
            Map<String, Object> written = capture.awaitTraceRecord(ROUTE, WAIT_MS);
            assertFalse(written.isEmpty(), "no trace record of " + ROUTE + " was written");
            Map<?, ?> message = assertInstanceOf(Map.class, written.get(MESSAGE));
            Map<?, ?> trace = assertInstanceOf(Map.class, message.get("trace"));
            assertEquals(TRACE_PATH, trace.get("path"));
            assertEquals("40100", trace.get("id"));
            Map<?, ?> annotations = assertInstanceOf(Map.class, message.get("annotations"));
            assertEquals(MASKED_ADDRESS, annotations.get("user"));
            assertEquals("INFO", written.get("level"));
            String source = String.valueOf(written.get(SOURCE));
            assertTrue(source.startsWith("org.platformlambda.core.services.Telemetry.handleEvent("), source);
        }
    }

    @Test
    void aTextMessageWithAParameterIsMaskedInEveryFormat() throws URISyntaxException {
        var customerEmail = CUSTOMER;
        for (String format : FORMATS) {
            try (Capture capture = new Capture(format)) {
                log.info("customer {} granted with premium class", customerEmail);
                String text = capture.text();
                assertTrue(text.contains("customer " + MASKED_ADDRESS + " granted with premium class"), text);
                assertFalse(text.contains(customerEmail), text);
            }
        }
    }

    @Test
    void aMapMessageIsMaskedInTheTextFormat() throws URISyntaxException {
        var customerEmail = CUSTOMER;
        var keyValues = Map.of("customer", customerEmail, "class", "premium");
        try (Capture capture = new Capture(TEXT_FORMAT)) {
            log.info("{}", keyValues);
            String line = capture.lineWith("premium");
            assertTrue(line.contains("customer=" + MASKED_ADDRESS), line);
            assertTrue(line.contains("class=premium"), line);
            assertFalse(capture.text().contains(customerEmail), capture.text());
        }
        // the map that the application logged is the one it was
        assertEquals(customerEmail, keyValues.get("customer"));
    }

    @Test
    void aMapMessageIsMaskedInTheJsonFormatsAndStaysAMap() throws URISyntaxException {
        var customerEmail = CUSTOMER;
        var keyValues = Map.of("customer", customerEmail, "class", "premium");
        for (String format : List.of(JSON_FORMAT, COMPACT_FORMAT)) {
            try (Capture capture = new Capture(format)) {
                log.info("{}", keyValues);
                Map<String, Object> written = capture.recordWith("premium");
                Map<?, ?> message = assertInstanceOf(Map.class, written.get(MESSAGE));
                assertEquals(Map.of("customer", MASKED_ADDRESS, "class", "premium"), message);
                assertFalse(capture.text().contains(customerEmail), capture.text());
            }
        }
        assertEquals(customerEmail, keyValues.get("customer"));
    }

    @Test
    void aLineThatNoRuleChangesIsTheEventItWas() {
        LogMasking policy = LogMasking.createPolicy(RULES);
        LogEvent event = eventOf("Reactive HTTP server running on port-8085");
        assertSame(event, policy.rewrite(event));
        LogMasking.Status status = LogMasking.status();
        assertNotNull(status);
        assertEquals(4, status.rules());
        assertEquals(8192, status.maxLength());
        assertEquals(RULES, status.location());
        assertEquals(null, status.refusal());
    }

    @Test
    void aRuleFileThatIsNotThereWithholdsEveryLine() {
        LogMasking policy = LogMasking.createPolicy("classpath:/no-such-rules.yaml");
        LogMasking.Status status = LogMasking.status();
        assertNotNull(status);
        assertNotNull(status.refusal());
        assertTrue(status.refusal().contains("classpath:/no-such-rules.yaml"), status.refusal());
        String written = policy.rewrite(eventOf("user " + ADDRESS + " signed in")).getMessage().getFormattedMessage();
        assertTrue(written.startsWith("log-masking: "), written);
        assertTrue(written.contains("classpath:/no-such-rules.yaml"), written);
        assertFalse(written.contains(ADDRESS), written);
    }

    @Test
    void aPatternThatDoesNotCompileWithholdsEveryLineAndNamesItsRule() {
        LogMasking policy = LogMasking.createPolicy("classpath:/refused-rules.yaml");
        LogMasking.Status status = LogMasking.status();
        assertNotNull(status);
        assertNotNull(status.refusal());
        assertTrue(status.refusal().contains("'masking.rules[1]' (open group)"), status.refusal());
        LogEvent rewritten = policy.rewrite(eventOf("user " + ADDRESS + " signed in"));
        assertFalse(rewritten.getMessage().getFormattedMessage().contains(ADDRESS));
        assertEquals(Level.INFO, rewritten.getLevel());
    }

    @Test
    void thePolicyReadsTheDefaultRuleFileWhenNoneIsNamed() {
        LogMasking.createPolicy(null);
        LogMasking.Status status = LogMasking.status();
        assertNotNull(status);
        assertEquals(MaskingRules.DEFAULT_LOCATION, status.location());
        assertEquals(4, status.rules());
    }

    private static LogEvent eventOf(String text) {
        return Log4jLogEvent.newBuilder().setLoggerName(THIS_CLASS).setLevel(Level.INFO)
                .setMessage(new SimpleMessage(text)).build();
    }

    /**
     * Sends what the appenders print to a buffer while one of the shipped log4j2 files is in force,
     * and puts the standard output and the configuration back when it closes.
     */
    private static final class Capture implements AutoCloseable {
        private static final long POLL_INTERVAL_MS = 50;
        private final PrintStream original = System.out;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        Capture(String shippedFile) throws URISyntaxException {
            System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
            // a console appender keeps the stream it started with for as long as a configuration with a
            // console is in force, so a configuration without one comes first
            context().setConfigLocation(locationOf(JSON_FORMAT));
            context().setConfigLocation(locationOf(shippedFile));
        }

        private static URI locationOf(String shippedFile) throws URISyntaxException {
            return Objects.requireNonNull(LogMasking.class.getResource(shippedFile)).toURI();
        }

        private static LoggerContext context() {
            return (LoggerContext) LogManager.getContext(false);
        }

        String text() {
            return buffer.toString(StandardCharsets.UTF_8);
        }

        String lineWith(String part) {
            return text().lines().filter(line -> line.contains(part)).findFirst()
                    .orElseThrow(() -> new AssertionError("no line with '" + part + "' in:\n" + text()));
        }

        Map<String, Object> recordWith(String part) {
            return records().stream().filter(written -> String.valueOf(written.get(MESSAGE)).contains(part))
                    .findFirst().orElseThrow(() -> new AssertionError("no record with '" + part + "' in:\n" + text()));
        }

        Map<String, Object> awaitTraceRecord(String service, long waitMs) throws InterruptedException {
            long deadline = System.currentTimeMillis() + waitMs;
            while (true) {
                for (Map<String, Object> written : records()) {
                    if (written.get(MESSAGE) instanceof Map<?, ?> message
                            && message.get("trace") instanceof Map<?, ?> trace
                            && service.equals(trace.get("service"))) {
                        return written;
                    }
                }
                if (System.currentTimeMillis() >= deadline) {
                    return Map.of();
                }
                Thread.sleep(POLL_INTERVAL_MS);
            }
        }

        /** The JSON records in the buffer: one line each in the compact format, several in the pretty one. */
        @SuppressWarnings("unchecked")
        private List<Map<String, Object>> records() {
            List<Map<String, Object>> records = new ArrayList<>();
            StringBuilder pending = new StringBuilder();
            for (String line : text().lines().toList()) {
                boolean compact = pending.isEmpty() && line.startsWith("{") && line.endsWith("}");
                if (compact || (!pending.isEmpty() && "}".equals(line))) {
                    pending.append(line);
                    records.add(SimpleMapper.getInstance().getMapper().readValue(pending.toString(), Map.class));
                    pending.setLength(0);
                } else if (!pending.isEmpty() || "{".equals(line)) {
                    pending.append(line);
                }
            }
            return records;
        }

        @Override
        public void close() throws URISyntaxException {
            System.setOut(original);
            // the same two steps back, so that the console of the default configuration writes to the
            // standard output again
            context().setConfigLocation(locationOf(JSON_FORMAT));
            context().setConfigLocation(null);
        }
    }
}
