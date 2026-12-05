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

package com.accenture.minigraph.common;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Property;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Keeps the lines one class writes while a test runs, as the text that reaches the log:
 * the message with its parameters filled in.
 * <p>
 * Use it in a try-with-resources block, so that the appender is removed when the test ends.
 */
public class LogCapture extends AbstractAppender implements AutoCloseable {
    private static final long POLL_INTERVAL_MS = 50;
    private final List<String> lines = new CopyOnWriteArrayList<>();
    private final String loggerName;

    public LogCapture(Class<?> source) {
        super("capture-" + source.getSimpleName() + "-" + System.nanoTime(), null, null, true, Property.EMPTY_ARRAY);
        this.loggerName = source.getName();
        start();
        Configurator.setLevel(loggerName, Level.INFO);
        var context = (LoggerContext) LogManager.getContext(false);
        context.getLogger(loggerName).addAppender(this);
    }

    @Override
    public void append(LogEvent event) {
        // a message may be reused by the logger, so its text is taken here
        lines.add(event.getMessage().getFormattedMessage());
    }

    /**
     * The first line that holds the given text, waiting for it up to the given time.
     *
     * @param text that the line holds
     * @param waitMs the longest time to wait for the line
     * @return the line, or an empty text when none arrived in time
     * @throws InterruptedException when the wait is interrupted
     */
    public String await(String text, long waitMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + waitMs;
        while (true) {
            for (String line : lines) {
                if (line.contains(text)) {
                    return line;
                }
            }
            if (System.currentTimeMillis() >= deadline) {
                return "";
            }
            Thread.sleep(POLL_INTERVAL_MS);
        }
    }

    /**
     * Every line written so far, in the order it was written.
     *
     * @return a copy of the lines
     */
    public List<String> lines() {
        return List.copyOf(lines);
    }

    @Override
    public void close() {
        var context = (LoggerContext) LogManager.getContext(false);
        context.getLogger(loggerName).removeAppender(this);
        stop();
    }
}
