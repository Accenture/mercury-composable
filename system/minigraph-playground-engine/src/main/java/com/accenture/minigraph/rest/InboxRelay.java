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

import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.PostOffice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The relay of the Inbox page: a call of the page under {@code /api/inbox/} is forwarded to the function of
 * the Inbox dashboard that serves it, and the dashboard's reply is returned as it came.
 * <p>
 * The Inbox dashboard runs in a language pack. An entry of rest.yaml cannot name a function of another
 * process, so each call of the dashboard's API is bound to this function under a route of its own: the
 * dashboard's function behind {@code relay.} - {@code relay.inbox.messages} forwards to
 * {@code inbox.messages}. The request travels as REST automation built it, so the dashboard's function
 * receives what its own rest.yaml would give it, and the route reaches the dashboard through the
 * Event-over-HTTP map ({@code yaml.event.over.http}) as any function of a language pack does.
 * <p>
 * The engine relays and does not decide. It holds no inbox data, reads no header and knows nobody: the
 * dashboard resolves who is at the page from the request, on this path as on its own. The switch
 * {@code inbox.ui.enabled}, off by default, registers the relay and makes {@link GetUiConfig} name the inbox
 * among the application's modules; with it off the entries of rest.yaml are skipped and answer 404.
 */
@PreLoad(route = InboxRelay.ROUTES, instances = 50)
@OptionalService(InboxRelay.ENABLED)
public class InboxRelay implements TypedLambdaFunction<Map<String, Object>, EventEnvelope> {
    private static final Logger log = LoggerFactory.getLogger(InboxRelay.class);
    /** the switch for the relay, which also names the inbox among the application's modules */
    public static final String ENABLED = "inbox.ui.enabled";
    /** a relay's route is the route of the dashboard's function behind this prefix */
    static final String PREFIX = "relay.";
    /** one route for each call of the Inbox Dashboard API that answers once */
    static final String ROUTES = "relay.inbox.config, relay.inbox.messages, relay.inbox.message, " +
            "relay.inbox.answer, relay.inbox.comment, relay.inbox.transcripts, relay.inbox.transcript";
    private static final String MY_ROUTE = "my_route";
    private static final int DEFAULT_TIMEOUT_SECONDS = 30;

    public InboxRelay() {
        report(unmapped());
    }

    /**
     * The dashboard's routes that the two relays stand for: the calls that answer once, then the stream.
     *
     * @return the dashboard's routes, in the order of the relays' routes
     */
    static List<String> targets() {
        var targets = new ArrayList<String>();
        // the stream's route is the other relay's, and its target needs the map as these do
        for (String route : (ROUTES + ", " + InboxStreamRelay.ROUTE).split(",")) {
            targets.add(targetOf(route.trim()));
        }
        return targets;
    }

    /**
     * The dashboard's routes that the Event-over-HTTP map does not name.
     *
     * @return the routes without a target, in the order of the relays' routes
     */
    static List<String> unmapped() {
        var emitter = EventEmitter.getInstance();
        return targets().stream().filter(target -> emitter.getEventHttpTarget(target) == null).toList();
    }

    private static void report(List<String> unmapped) {
        if (unmapped.isEmpty()) {
            log.info("Inbox relay on - the dashboard's routes are in the Event-over-HTTP map");
        } else {
            log.warn("Inbox relay on, and yaml.event.over.http names no target for {} - " +
                    "a call for one answers 503 unless the route is local", unmapped);
        }
    }

    /**
     * The dashboard's function that a relay's route stands for.
     *
     * @param route the route this function was called by
     * @return the route without the relay's prefix, or null when it is not a relay's route
     */
    static String targetOf(String route) {
        return route != null && route.startsWith(PREFIX) && route.length() > PREFIX.length()?
                route.substring(PREFIX.length()) : null;
    }

    /**
     * A target can be reached when the Event-over-HTTP map names it or this application holds the route.
     *
     * @param po the caller's PostOffice
     * @param target the dashboard's route
     * @return true when an event to the target has somewhere to go
     */
    static boolean reachable(PostOffice po, String target) {
        return EventEmitter.getInstance().getEventHttpTarget(target) != null || po.exists(target);
    }

    /**
     * The refusal for a target that has nowhere to go: it names the route to configure and no address.
     *
     * @param target the dashboard's route
     * @return the exception to answer with
     */
    static AppException notConfigured(String target) {
        return new AppException(503, "The inbox dashboard is not configured - map the route " + target +
                " in yaml.event.over.http");
    }

    /**
     * How long a relayed call may take: the timeout of its entry in rest.yaml.
     *
     * @param request the request as REST automation built it
     * @return the time in milliseconds
     */
    static long timeoutOf(Object request) {
        var seconds = new AsyncHttpRequest(request).getTimeoutSeconds();
        return 1000L * (seconds > 0? seconds : DEFAULT_TIMEOUT_SECONDS);
    }

    @Override
    public EventEnvelope handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws Exception {
        var target = targetOf(headers.get(MY_ROUTE));
        if (target == null) {
            throw new AppException(404, "Resource not found");
        }
        var po = new PostOffice(headers, instance);
        if (!reachable(po, target)) {
            throw notConfigured(target);
        }
        // the request goes as it came, and a reply that does not arrive in time comes back as a 408
        var reply = po.request(new EventEnvelope().setTo(target).setBody(input), timeoutOf(input), false).get();
        // status, headers and body as the dashboard set them: REST automation renders them as the
        // dashboard's own would
        return new EventEnvelope().setStatus(reply.getStatus()).setHeaders(reply.getHeaders())
                                    .setBody(reply.getRawBody());
    }
}
