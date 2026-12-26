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

package com.accenture.minigraph.rest;

import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.EventStreamWriter;
import org.platformlambda.core.system.PostOffice;

import java.util.Map;

/**
 * The stream relay of the Inbox page: {@code GET /api/inbox/events}, a {@code stream: true} entry of
 * rest.yaml, is forwarded to the dashboard's {@code inbox.events} with the caller's reply lane, so the
 * dashboard's events reach the browser as Server-Sent Events.
 * <p>
 * The function sends one event and returns. The dashboard's function writes its stream to the reply lane of
 * the request - through the Event-over-HTTP call that carried the request to it - and this application's
 * HTTP edge renders each event as it arrives. A reply that is no stream - a refusal before the stream opens -
 * completes the request as any reply does. The idle allowance until the stream's head arrives is the
 * timeout of the entry; the dashboard's head then sets its own for the stream.
 * <p>
 * It is registered by the same switch as {@link InboxRelay}, {@code inbox.ui.enabled}.
 */
@PreLoad(route = InboxStreamRelay.ROUTE, instances = 50)
@EventInterceptor
@OptionalService(InboxRelay.ENABLED)
public class InboxStreamRelay implements TypedLambdaFunction<EventEnvelope, Void> {
    /** the relay's route: the dashboard's stream function behind the relay's prefix */
    static final String ROUTE = "relay.inbox.events";
    private static final String ACCEPT = "accept";
    private static final String TEXT_EVENT_STREAM = "text/event-stream";
    private static final String X_TTL = "x-ttl";
    private static final String MY_ROUTE = "my_route";

    @Override
    public Void handleEvent(Map<String, String> headers, EventEnvelope request, int instance) {
        var target = InboxRelay.targetOf(headers.get(MY_ROUTE));
        if (target == null) {
            new EventStreamWriter(request).fail(new AppException(404, "Resource not found"));
            return null;
        }
        var po = new PostOffice(headers, instance);
        if (!InboxRelay.reachable(po, target)) {
            new EventStreamWriter(request).fail(InboxRelay.notConfigured(target));
            return null;
        }
        // the request goes as it came; the caller's reply lane becomes the dashboard's reply route
        po.send(new EventEnvelope().setTo(target).setBody(request.getRawBody())
                .setReplyTo(request.getReplyTo())
                .setCorrelationId(request.getCorrelationId())
                // the opt-in for a stream over Event-over-HTTP
                .setHeader(ACCEPT, TEXT_EVENT_STREAM)
                // the idle allowance on both hops until the dashboard's head sets the stream's own
                .setHeader(X_TTL, String.valueOf(InboxRelay.timeoutOf(request.getRawBody()))));
        return null;
    }
}
