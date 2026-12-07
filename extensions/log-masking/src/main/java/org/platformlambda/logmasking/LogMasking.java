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

import org.apache.logging.log4j.core.Core;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.rewrite.RewritePolicy;
import org.apache.logging.log4j.core.config.plugins.Plugin;
import org.apache.logging.log4j.core.config.plugins.PluginAttribute;
import org.apache.logging.log4j.core.config.plugins.PluginFactory;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.core.impl.MutableLogEvent;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.ParameterizedMessage;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.status.StatusLogger;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The elective filter of the application log (RFC-0019): a rewrite policy for log4j2's own
 * {@code Rewrite} appender that applies the rules of a {@code log-masking.yaml} file to a line before
 * an appender writes it.
 * <pre>{@code
 * <Rewrite name="Masked">
 *     <AppenderRef ref="JsonLogger"/>
 *     <LogMasking rules="classpath:/log-masking.yaml"/>
 * </Rewrite>
 * }</pre>
 * What it reads: a line's message - a text, or each text value of a structured message, whose keys
 * are not touched - and the text of an attached exception and of its causes. What it does not reach:
 * the {@code context} block that the JSON appenders add, the frames of a stack trace, and a line that
 * does not pass through the logger.
 * <p>
 * Rules that cannot be read mask nothing, so the policy then withholds every line and says why in
 * its place, and {@link LogMaskingStartup} stops the start of the application.
 */
@Plugin(name = "LogMasking", category = Core.CATEGORY_NAME, elementType = "rewritePolicy", printObject = true)
public final class LogMasking implements RewritePolicy {
    private static final AtomicReference<Status> LATEST = new AtomicReference<>();
    private static final String ONE_PARAMETER = "{}";
    private static final String WITHHELD = " - this line is withheld";
    private static final int MAX_CAUSES = 32;
    private static final String CAUSES_MARK = "[log-masking: causes deeper than " + MAX_CAUSES + " levels]";

    private final MaskingRules rules;
    private final String refusal;

    private LogMasking(MaskingRules rules, String refusal) {
        this.rules = rules;
        this.refusal = refusal;
    }

    /**
     * The factory that log4j2 calls for a {@code LogMasking} element.
     *
     * @param rules where the rule file is, with the prefix {@code classpath:} or {@code file:};
     *              {@code classpath:/log-masking.yaml} when the attribute is left out
     * @return the policy; with rules that cannot be read, one that withholds every line
     */
    @PluginFactory
    public static LogMasking createPolicy(@PluginAttribute("rules") String rules) {
        String location = rules == null || rules.isBlank() ? MaskingRules.DEFAULT_LOCATION : rules.trim();
        try {
            MaskingRules loaded = MaskingRules.load(location);
            LATEST.set(new Status(location, loaded.size(), loaded.maxLength(), null));
            return new LogMasking(loaded, null);
        } catch (RuntimeException e) {
            String reason = e instanceof IllegalArgumentException ? e.getMessage()
                    : "log-masking: " + location + ": the rule file cannot be used - " + e;
            LATEST.set(new Status(location, 0, 0, reason));
            // the status logger writes to the console whatever the configuration is
            StatusLogger.getLogger().error(reason);
            return new LogMasking(null, reason);
        }
    }

    @Override
    public LogEvent rewrite(LogEvent source) {
        if (rules == null) {
            return new Log4jLogEvent.Builder(source).setMessage(new SimpleMessage(refusal + WITHHELD))
                    .setThrown(null).build();
        }
        Message message = source.getMessage();
        Message masked = masked(message);
        Throwable thrown = source.getThrown();
        Throwable maskedThrown = masked(thrown, 0);
        if (masked == message && maskedThrown == thrown) {
            return source;
        }
        Log4jLogEvent.Builder builder = new Log4jLogEvent.Builder(source);
        if (masked != message) {
            builder.setMessage(masked);
        }
        if (maskedThrown != thrown) {
            builder.setThrown(maskedThrown);
        }
        return builder.build();
    }

    /**
     * A structured message is one that the engine's JSON appenders keep structured: the format
     * {@code {}} with a map as its parameter. It leaves here in that shape, with the same keys.
     */
    private Message masked(Message message) {
        if (message == null) {
            return null;
        }
        Object[] parameters = message.getParameters();
        if (ONE_PARAMETER.equals(patternOf(message)) && parameters != null && parameters.length > 0
                && parameters[0] instanceof Map<?, ?> content) {
            Object written = rules.maskValues(content);
            return written == content ? message : new ParameterizedMessage(ONE_PARAMETER, written);
        }
        String text = message.getFormattedMessage();
        String written = rules.mask(text);
        return written == null || written.equals(text) ? message : new SimpleMessage(written);
    }

    /**
     * The pattern of a message, for the two kinds that the engine's JSON appenders read one from: a
     * parameterized message, and the event that log4j2 reuses, which stands in for its own message.
     * Each defines its {@code getFormat()} as the pattern. The method of the {@code Message}
     * interface is not asked: it is deprecated, since its meaning differs between implementations.
     */
    private static String patternOf(Message message) {
        if (message instanceof ParameterizedMessage parameterized) {
            return parameterized.getFormat();
        }
        return message instanceof MutableLogEvent reused ? reused.getFormat() : null;
    }

    /**
     * The text of an exception, and of its causes and suppressed exceptions, passes through the rules.
     * An exception that no rule changes is the one it was; one that a rule changes is written through a
     * stand-in with the masked text and the same frames, since an exception's own text cannot be set.
     */
    private Throwable masked(Throwable thrown, int depth) {
        if (thrown == null) {
            return null;
        }
        if (depth >= MAX_CAUSES) {
            return new MaskedThrowable(CAUSES_MARK, null, new StackTraceElement[0], new Throwable[0]);
        }
        String text = thrown.toString();
        String written = rules.mask(text);
        Throwable cause = thrown.getCause();
        Throwable maskedCause = masked(cause, depth + 1);
        Throwable[] suppressed = thrown.getSuppressed();
        Throwable[] maskedSuppressed = masked(suppressed, depth);
        if (written.equals(text) && maskedCause == cause && maskedSuppressed == suppressed) {
            return thrown;
        }
        return new MaskedThrowable(written, maskedCause, thrown.getStackTrace(), maskedSuppressed);
    }

    private Throwable[] masked(Throwable[] suppressed, int depth) {
        Throwable[] written = suppressed;
        for (int i = 0; i < suppressed.length; i++) {
            Throwable masked = masked(suppressed[i], depth + 1);
            if (masked != suppressed[i]) {
                if (written == suppressed) {
                    written = suppressed.clone();
                }
                written[i] = masked;
            }
        }
        return written;
    }

    /** @return what the latest configuration made of its rule file, or null when none named the step */
    static Status status() {
        return LATEST.get();
    }

    /** Forget the latest configuration (for the tests). */
    static void reset() {
        LATEST.set(null);
    }

    /**
     * What a configuration made of its rule file.
     *
     * @param location  of the rule file
     * @param rules     the number of rules read
     * @param maxLength the bound on the text a pattern runs against
     * @param refusal   why the rules cannot be used, or null when they were read
     */
    record Status(String location, int rules, int maxLength, String refusal) { }
}
