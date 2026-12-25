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

import org.platformlambda.askperson.MessageCheck;
import org.platformlambda.askperson.PlatformPublisher;
import org.platformlambda.askperson.Publisher;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.AppConfigReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Marks the open questions whose expiry has passed, and publishes the comments that a person or an agent wrote
 * into the files of the questions that wait (RFC-0022 sections 9.6 and 9.7). Nobody announces an expiry, and a
 * comment is a line in a file, so the application sends this function an event on a timer; the files are read
 * and written here, on a virtual thread, and never on the timer's event loop.
 * <p>
 * A comment goes to the topic of {@code simple.inbox.comment.topic}, the notify topic, through
 * {@code simple.kafka.notification}, so that the other gateways show it. One that the broker did not take stays
 * unpublished and goes to the next sweep, and the comments behind it wait with it.
 * <p>
 * The log line names the question and the topic. It never holds a comment's text, which may be personal data
 * (ADR-0040).
 */
@PreLoad(route = InboxSweep.ROUTE)
public class InboxSweep implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {
    public static final String ROUTE = "simple.inbox.sweep";
    public static final String TOPIC_KEY = "simple.inbox.comment.topic";
    public static final String DEFAULT_TOPIC = "notify-person";
    private static final Logger log = LoggerFactory.getLogger(InboxSweep.class);
    private static final String PUBLISH_ROUTE = "simple.kafka.notification";
    private static final int UNAVAILABLE = 503;
    private final SimpleInbox inbox;
    private final String topic;
    private final Publisher publisher;

    public InboxSweep() {
        this(SimpleInbox.shared(), topicOf(AppConfigReader.getInstance().getProperty(TOPIC_KEY)), null);
    }

    /**
     * @param inbox the folder
     * @param topic where a comment goes
     * @param publisher what publishes, or null for the platform's {@code simple.kafka.notification}
     */
    InboxSweep(SimpleInbox inbox, String topic, Publisher publisher) {
        this.inbox = inbox;
        this.topic = topic;
        this.publisher = publisher;
    }

    /** The topic of the comments: the notify topic of the protocol when the configuration names none. */
    static String topicOf(String configured) {
        return configured == null || configured.isBlank() ? DEFAULT_TOPIC : configured.trim();
    }

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        SimpleInbox.Swept swept;
        try {
            swept = inbox.sweep(Instant.now());
        } catch (IOException e) {
            var kind = e.getClass().getSimpleName();
            var reason = e.getMessage();
            log.error("The inbox folder could not be read - {}: {}", kind, reason);
            throw new AppException(UNAVAILABLE, "the inbox folder could not be read");
        }
        swept.expired().forEach(file -> log.info("A question has expired: {}", file));
        var result = new LinkedHashMap<String, Object>();
        result.put("expired", swept.expired());
        result.put("comments", swept.comments().isEmpty() ? 0 : publish(swept, headers, instance));
        return result;
    }

    /** Publishes the comments in their order and stops at the first that the publisher did not take. */
    private int publish(SimpleInbox.Swept swept, Map<String, String> headers, int instance) {
        var through = publisher != null ? publisher
                : new PlatformPublisher(new PostOffice(headers, instance), PUBLISH_ROUTE);
        int done = 0;
        for (var comment : swept.comments()) {
            var question = comment.get(InboxMessage.QUESTION_ID);
            var recordHeaders = Map.of("type", MessageCheck.COMMENT, "spec", MessageCheck.SPEC,
                    InboxMessage.GRAPH_ID, String.valueOf(comment.get(InboxMessage.GRAPH_ID)));
            if (!through.publish(topic, recordHeaders, comment)) {
                log.warn("A comment on question {} was not published to topic {} - the next sweep tries again",
                        question, topic);
                break;
            }
            inbox.published(comment);
            done++;
            log.info("A comment on question {} is published to topic {}", question, topic);
        }
        return done;
    }
}
