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

import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.PostOffice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Publishes through a route, by default {@code simple.kafka.notification} of {@code minimalist-kafka}: a
 * {@code topic} header, the other headers as the record's headers, the message as the body, and an answer when
 * the broker has acknowledged the record. The extension therefore links no Kafka client, and an installation
 * without Kafka binds another function with the same contract to {@code ask.publish.route}.
 * <p>
 * The PostOffice is the calling function's own, so the publish carries that function's span as its parent.
 */
public class PlatformPublisher implements Publisher {
    private static final Logger log = LoggerFactory.getLogger(PlatformPublisher.class);
    private static final String TOPIC = "topic";
    private static final long TIMEOUT_MS = 10000;
    private final PostOffice po;
    private final String route;

    /**
     * @param po the calling function's post office
     * @param route the route of the function that publishes
     */
    public PlatformPublisher(PostOffice po, String route) {
        this.po = po;
        this.route = route;
    }

    @Override
    public boolean publish(String topic, Map<String, String> headers, Map<String, Object> message) {
        var event = new EventEnvelope().setTo(route).setBody(message);
        headers.forEach(event::setHeader);
        event.setHeader(TOPIC, topic);
        try {
            var response = po.request(event, TIMEOUT_MS).get();
            if (response.hasError()) {
                // the status alone: the publisher's own text may name a broker
                log.warn("{} did not publish to topic {} - status {}", route, topic, response.getStatus());
                return false;
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("{} did not publish to topic {} - interrupted", route, topic);
            return false;
        } catch (ExecutionException | IllegalArgumentException e) {
            // an unknown route is an IllegalArgumentException of the post office
            log.warn("{} did not publish to topic {} - {}", route, topic, e.getClass().getSimpleName());
            return false;
        }
    }
}
