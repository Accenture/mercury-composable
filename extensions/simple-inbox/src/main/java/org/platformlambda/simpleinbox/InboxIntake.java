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

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The target of both topics in {@code kafka-flow-adapter.yaml}: a message of the question topic or of the notify
 * topic is handed to the {@link SimpleInbox}, which writes it into the folder. A comment of another gateway
 * becomes a line of its question's file; a comment that this gateway published comes back here, as every
 * message of the notify topic does, and changes nothing.
 * <p>
 * A {@code task://} target is invoked directly by the flow adapter with the decoded record as the body. A message
 * that the inbox refuses - another version of the format, a question that has no command - and a folder that
 * cannot be written fail the invocation, so the adapter retries and then writes the record to the binding's
 * dead-letter topic.
 * <p>
 * The log line names the type, the outcome and the file. It never holds the message: a question carries its
 * resume token, and its text, an answer's and a comment's may be personal data (ADR-0040).
 */
@PreLoad(route = InboxIntake.ROUTE, instances = 10)
public class InboxIntake implements TypedLambdaFunction<Object, Map<String, Object>> {
    public static final String ROUTE = "simple.inbox.intake";
    private static final Logger log = LoggerFactory.getLogger(InboxIntake.class);
    private static final int UNAVAILABLE = 503;
    private final SimpleInbox inbox;

    public InboxIntake() {
        this(SimpleInbox.shared());
    }

    InboxIntake(SimpleInbox inbox) {
        this.inbox = inbox;
    }

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Object input, int instance)
            throws AppException {
        SimpleInbox.Outcome outcome;
        try {
            outcome = inbox.intake(input, Instant.now());
        } catch (IOException e) {
            var kind = e.getClass().getSimpleName();
            var reason = e.getMessage();
            log.error("The inbox folder could not be written - {}: {}", kind, reason);
            throw new AppException(UNAVAILABLE, "the inbox folder could not be written");
        }
        var type = input instanceof Map<?, ?> message ? String.valueOf(message.get("type")) : "message";
        if (outcome.file() == null) {
            log.info("A message of type {} is {}", type, outcome.outcome());
        } else {
            log.info("A message of type {} is {}: {}", type, outcome.outcome(), outcome.file());
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("outcome", outcome.outcome());
        if (outcome.file() != null) {
            result.put("file", outcome.file());
        }
        return result;
    }
}
