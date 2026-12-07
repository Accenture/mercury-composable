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

package org.platformlambda.core.services;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.platformlambda.common.TestBase;
import org.platformlambda.core.logging.JsonLogger;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.Utility;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The trace record of a traced function is written whatever the log level says (RFC-0019): whether a
 * request is traced is decided by its REST entry, and not by a level.
 */
class TraceRecordLevelTest extends TestBase {
    private static final String TELEMETRY = Telemetry.class.getName();
    private static final String TRACE_PATH = "TEST /trace/record/level";
    private static final long WAIT_MS = 10000;

    @SuppressWarnings("unchecked")
    @Test
    void theTraceRecordIsWrittenWhenItsLoggerAndTheRootAreOff() throws ExecutionException, InterruptedException {
        try (RecordCapture capture = new RecordCapture()) {
            // the control: a line of the same logger that asks the level is not written
            var asksTheLevel = LoggerFactory.getLogger(Telemetry.class);
            assertFalse(asksTheLevel.isErrorEnabled(), "the logger of the trace record must be off for this test");
            PostOffice po = new PostOffice("unit.test", "30100", TRACE_PATH);
            EventEnvelope request = new EventEnvelope().setTo(HELLO_WORLD).setBody("hello");
            EventEnvelope response = po.request(request, WAIT_MS).get();
            assertEquals(200, response.getStatus());
            Map<String, Object> written = capture.awaitRecord();
            assertFalse(written.isEmpty(), "no trace record was written while its logger was off");
            // the record is the line it was: its level, and its source the function that writes it
            assertEquals("INFO", written.get("level"));
            String source = String.valueOf(written.get("source"));
            assertTrue(source.startsWith(TELEMETRY + ".handleEvent(Telemetry.java:"), source);
            // and the JSON formats keep it as a structured object
            Map<String, Object> message = assertInstanceOf(Map.class, written.get("message"));
            Map<String, Object> trace = assertInstanceOf(Map.class, message.get("trace"));
            assertEquals(TRACE_PATH, trace.get("path"));
            assertEquals(HELLO_WORLD, trace.get("service"));
        }
    }

    /**
     * Keeps what the JSON formats would write for each line of the trace record's logger, while that
     * logger and the root are off.
     */
    private static final class RecordCapture extends JsonLogger implements AutoCloseable {
        private static final long POLL_INTERVAL_MS = 50;
        private final List<Map<String, Object>> lines = new CopyOnWriteArrayList<>();
        private final Level rootLevel;

        RecordCapture() {
            super("capture-trace-record-" + System.nanoTime(), null, null, true, Property.EMPTY_ARRAY);
            start();
            var context = (LoggerContext) LogManager.getContext(false);
            this.rootLevel = context.getConfiguration().getRootLogger().getLevel();
            context.getLogger(TELEMETRY).addAppender(this);
            Configurator.setRootLevel(Level.OFF);
            Configurator.setLevel(TELEMETRY, Level.OFF);
        }

        @Override
        public void append(LogEvent event) {
            lines.add(getJson(event));
        }

        /** The trace record of the test's request, or an empty map when none arrived in time. */
        Map<String, Object> awaitRecord() {
            long deadline = System.currentTimeMillis() + WAIT_MS;
            while (true) {
                for (Map<String, Object> line : lines) {
                    if (line.get("message") instanceof Map<?, ?> message
                            && message.get("trace") instanceof Map<?, ?> trace
                            && HELLO_WORLD.equals(trace.get("service")) && TRACE_PATH.equals(trace.get("path"))) {
                        return line;
                    }
                }
                if (System.currentTimeMillis() >= deadline) {
                    return Map.of();
                }
                Utility.getInstance().sleep(POLL_INTERVAL_MS);
            }
        }

        @Override
        public void close() {
            Configurator.setRootLevel(rootLevel);
            Configurator.setLevel(TELEMETRY, Level.INFO);
            var context = (LoggerContext) LogManager.getContext(false);
            context.getLogger(TELEMETRY).removeAppender(this);
            stop();
        }
    }
}
