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
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.ReusableMessageFactory;
import org.apache.logging.log4j.spi.ExtendedLogger;

import java.util.Map;

/**
 * Writes a trace record whatever the log level says (RFC-0019).
 * <p>
 * Whether a request is traced is decided by the {@code tracing} flag of its REST entry, and not by a
 * log level. The record is therefore handed to the logger of the class that writes it past the level
 * check. It still passes through that logger and its appenders, so a filter or a rewrite step that an
 * installation puts there sees it.
 * <p>
 * The message is built by the logger's own message factory, as a line written through SLF4J is, so the
 * JSON formats keep the record as a structured object. The record's source is the caller of this class.
 * <p>
 * What can still stop the record is a deliberate step and not a level: a filter on the logger or on its
 * appender, or a configuration without an appender.
 */
final class TraceRecordWriter {
    private static final String FQCN = TraceRecordWriter.class.getName();
    private static final String ONE_PARAMETER = "{}";
    private final ExtendedLogger logger;

    /**
     * @param source the class whose logger writes the record
     */
    TraceRecordWriter(Class<?> source) {
        this.logger = LogManager.getContext(false).getLogger(source.getName());
    }

    /**
     * Write one record at INFO, whatever the level of the logger says.
     *
     * @param dataset the record: the trace metrics and, when there are any, the annotations
     */
    void write(Map<String, Object> dataset) {
        Message message = logger.getMessageFactory().newMessage(ONE_PARAMETER, dataset);
        try {
            logger.logMessage(FQCN, Level.INFO, null, message, null);
        } finally {
            // a message of the logger's factory may be a reused one, which is given back here
            ReusableMessageFactory.release(message);
        }
    }
}
