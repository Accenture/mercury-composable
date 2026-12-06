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
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.appender.rewrite.RewriteAppender;
import org.apache.logging.log4j.core.config.AppenderRef;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the filter costs: lines per second through a logger without the module and through one with
 * the sample rules. The appender behind both formats each message and writes nowhere, so the figures
 * are the cost of the logger and of the rules, and not of a console. The page of the module states
 * what a run of this test measured.
 */
class LogMaskingCostTest {
    private static final Logger log = LoggerFactory.getLogger(LogMaskingCostTest.class);
    private static final String PLAIN = "log.masking.cost.plain";
    private static final String MASKED = "log.masking.cost.masked";
    private static final String CUSTOMER = "peter@customer.example.com";
    private static final int WARM_UP = 60_000;
    private static final int LINES = 300_000;
    private static final long FLOOR_PER_SECOND = 10_000;

    @AfterEach
    void forget() {
        LogMasking.reset();
    }

    @Test
    void theSampleRulesCostIsMeasured() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        Configuration config = context.getConfiguration();
        Sink plainSink = new Sink("log-masking-cost-plain");
        Sink maskedSink = new Sink("log-masking-cost-masked");
        plainSink.start();
        maskedSink.start();
        config.addAppender(maskedSink);
        RewriteAppender rewrite = RewriteAppender.createAppender("log-masking-cost-rewrite", "true",
                new AppenderRef[] {AppenderRef.createAppenderRef(maskedSink.getName(), null, null)}, config,
                LogMasking.createPolicy("classpath:/log-masking.yaml"), null);
        rewrite.start();
        config.addLogger(PLAIN, loggerOf(PLAIN, plainSink));
        config.addLogger(MASKED, loggerOf(MASKED, rewrite));
        context.updateLoggers();
        try {
            write(LoggerFactory.getLogger(PLAIN), WARM_UP);
            write(LoggerFactory.getLogger(MASKED), WARM_UP);
            long plain = write(LoggerFactory.getLogger(PLAIN), LINES);
            long masked = write(LoggerFactory.getLogger(MASKED), LINES);
            assertEquals(WARM_UP + LINES, plainSink.lines.get());
            assertEquals(WARM_UP + LINES, maskedSink.lines.get());
            // the rules were at work: the masked lines are shorter than the plain ones
            assertTrue(maskedSink.characters.get() < plainSink.characters.get());
            log.info("log-masking cost: {} lines per second without the module, {} with the sample rules",
                    plain, masked);
            assertTrue(masked > FLOOR_PER_SECOND, masked + " lines per second with the sample rules");
        } finally {
            config.removeLogger(PLAIN);
            config.removeLogger(MASKED);
            context.updateLoggers();
            rewrite.stop();
            plainSink.stop();
            maskedSink.stop();
        }
    }

    /** One line in three of each kind: nothing to mask, a text with an address, a structured message. */
    private static long write(Logger logger, int lines) {
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("path", "GET /api/profile/100");
        trace.put("service", "hello.world");
        trace.put("id", "5f0e9c1c7a2f4c0b9d0c1b2a3f4e5d6c");
        trace.put("success", true);
        trace.put("status", 200);
        trace.put("exec_time", 0.25);
        Map<String, Object> structured = Map.of("trace", trace, "annotations", Map.of("customer", CUSTOMER));
        long start = System.nanoTime();
        for (int i = 0; i < lines; i += 3) {
            logger.info("Reactive HTTP server running on port-{}", 8085);
            logger.info("customer {} granted with premium class", CUSTOMER);
            logger.info("{}", structured);
        }
        long elapsed = Math.max(1, System.nanoTime() - start);
        return lines * 1_000_000_000L / elapsed;
    }

    private static LoggerConfig loggerOf(String name, Appender appender) {
        LoggerConfig logger = new LoggerConfig(name, Level.INFO, false);
        logger.addAppender(appender, Level.INFO, null);
        return logger;
    }

    /** Formats each message, as a layout would, and keeps only the counts. */
    private static final class Sink extends AbstractAppender {
        private final AtomicLong lines = new AtomicLong();
        private final AtomicLong characters = new AtomicLong();

        Sink(String name) {
            super(name, null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            lines.incrementAndGet();
            characters.addAndGet(event.getMessage().getFormattedMessage().length());
        }
    }
}
