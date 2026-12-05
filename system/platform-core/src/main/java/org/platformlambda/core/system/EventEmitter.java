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

package org.platformlambda.core.system;

import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.eventbus.EventBus;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.automation.services.HttpRouter;
import org.platformlambda.core.models.*;
import org.platformlambda.core.services.TemporaryInbox;
import org.platformlambda.core.spi.InvocationObservers;
import org.platformlambda.core.spi.InvocationScope;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.ConfigReader;
import org.platformlambda.core.util.Utility;
import org.platformlambda.core.util.W3cTrace;
import org.platformlambda.core.websocket.common.MultipartPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Intentional singleton
 */
@SuppressWarnings("java:S6548")
public class EventEmitter {
    private static final Logger log = LoggerFactory.getLogger(EventEmitter.class);
    public static final int ONE_MILLISECOND = 1000000;
    public static final String CLOUD_CONNECTOR = "cloud.connector";
    public static final String CLOUD_SERVICES = "cloud.services";
    public static final String RPC = "rpc";
    // Engine-managed envelope tag carrying the business correlation-id across touch points and
    // Event-over-HTTP hops. Metadata is never transported as envelope headers - the worker injects
    // the my_correlation_id key into the function's input header copy from this tag at delivery.
    public static final String BUSINESS_CID_TAG = "my_cid";
    private static final String MISSING_ROUTING_PATH = "Missing routing path";
    private static final String MISSING_EVENT = "Missing outgoing event";
    private static final long ASYNC_EVENT_HTTP_TIMEOUT = 60 * 1000L; // assume 60 seconds
    private static final String EVENT_HTTP_PREFIX = "event.http[";
    private static final String TASK_EXECUTOR = "task.executor";
    private static final String EVENT_MANAGER = "event.script.manager";
    private static final String TYPE = "type";
    private static final String ERROR = "error";
    private static final String MESSAGE = "message";
    private static final String X_EVENT_API = "x-event-api";
    // x-event-api marker of the streaming-capable relay (progressive SSE consumption)
    private static final String STREAM_RELAY = "stream";
    private static final String TEXT_EVENT_STREAM = "text/event-stream";
    private static final String X_NO_STREAM = "x-small-payload-as-bytes";
    private static final String HTTP = "http";
    private static final String HTTPS = "https";
    private static final String HTTP_OR_HTTPS = "Protocol must be http or https";
    private static final String NO_CREDENTIAL_IN_TARGET = "Event-over-HTTP target must not contain a user id " +
            "or a password - send an access token or an API key in a request header";
    private static final String POST = "POST";
    private static final String CONTENT_TYPE = "content-type";
    private static final String APPLICATION_OCTET_STREAM = "application/octet-stream";
    private static final String ACCEPT = "accept";
    private static final String X_TTL = "x-ttl";
    private static final String X_ASYNC = "x-async";
    private static final String X_TRACE_ID = "x-trace-id";
    private static final String X_EVENT_FORMAT = "x-event-format";
    private static final String EVENT_HTTP_FORMAT_PROPERTY = "event.over.http.format";
    private static final String COMPACT_FORMAT = "compact";
    private static final String STANDARD_FORMAT = "standard";
    private static final String ROUTE_SUBSTITUTION = "route.substitution";
    private static final String ROUTE_SUBSTITUTION_YAML = "yaml.route.substitution";
    private static final String ROUTE_SUBSTITUTION_FEATURE = "application.feature.route.substitution";
    private static final String EVENT_OVER_HTTP_YAML = "yaml.event.over.http";
    private static final String MULTICAST_YAML = "yaml.multicast";
    private static final String JOURNAL_YAML = "yaml.journal";
    private static final String APP_GROUP_PREFIX = "monitor-";
    private static final ConcurrentMap<String, FutureEvent> futureEvents = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, String> reRoutes = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, String> eventHttpTargets = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Map<String, String>> eventHttpHeaders = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, TraceInfo> traces = new ConcurrentHashMap<>();
    // The same live TraceInfo, keyed by worker thread, for an engine helper that a function
    // constructs on its worker thread. Such a helper has neither the route nor the instance to look
    // the trace up by - the stream writer is one. Removed together with the ref-keyed entry
    // when the worker returns, in stopTracing.
    private static final ConcurrentMap<Long, TraceInfo> currentTraces = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, ConcurrentMap<String, String>> cloudRoutes = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Long> cloudOrigins = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Boolean> journaledRoutes = new ConcurrentHashMap<>();
    private boolean multicastEnabled = false;
    private boolean journalEnabled = false;
    private boolean eventHttpEnabled = false;
    private static final EventEmitter INSTANCE = new EventEmitter();

    private EventEmitter() {
        Platform platform = Platform.getInstance();
        AppConfigReader config = AppConfigReader.getInstance();
        String multicast = config.getProperty(MULTICAST_YAML);
        if (multicast != null) {
            platform.getVirtualThreadExecutor().submit(() -> {
                try {
                    ConfigReader reader = new ConfigReader(multicast);
                    loadMulticast(multicast, reader);
                    multicastEnabled = true;
                    log.info("Loaded multicast config from {}", multicast);
                } catch (IllegalArgumentException e) {
                    log.error("Unable to load multicast config - {}", e.getMessage());
                }
            });
        }
        String journal = config.getProperty(JOURNAL_YAML);
        if (journal != null) {
            platform.getVirtualThreadExecutor().submit(() -> {
                try {
                    ConfigReader reader = new ConfigReader(journal);
                    loadJournalRoutes(reader);
                    journalEnabled = true;
                    log.info("Loaded journal config from {}", journal);
                } catch (IllegalArgumentException e) {
                    log.error("Unable to load journal config - {}", e.getMessage());
                }
            });
        }
        String eventHttpConfig = config.getProperty(EVENT_OVER_HTTP_YAML);
        if (eventHttpConfig != null) {
            platform.getVirtualThreadExecutor().submit(() -> {
                try {
                    ConfigReader reader = new ConfigReader(eventHttpConfig);
                    loadHttpRoutes(eventHttpConfig, reader);
                    eventHttpEnabled = true;
                    log.info("Loaded event-over-http config from {}", eventHttpConfig);
                } catch (IllegalArgumentException e) {
                    log.error("Unable to load event-over-http config - {}", e.getMessage());
                }

            });
        }
        // load route substitution table if any
        if ("true".equals(config.getProperty(ROUTE_SUBSTITUTION_FEATURE, "false"))) {
            platform.getVirtualThreadExecutor().submit(this::loadRouteSubstitution);
        }
    }

    public static EventEmitter getInstance() {
        return INSTANCE;
    }

    public String getId() {
        return Platform.getInstance().getOrigin();
    }

    public boolean isMulticastEnabled() {
        return multicastEnabled;
    }

    public boolean isJournalEnabled() {
        return journalEnabled;
    }
    public boolean isEventHttpConfigEnabled() {
        return eventHttpEnabled;
    }

    public ConcurrentMap<String, ConcurrentMap<String, String>> getCloudRoutes() {
        return cloudRoutes;
    }

    public ConcurrentMap<String, Long> getCloudOrigins() {
        return cloudOrigins;
    }

    public boolean isJournaled(String route) {
        return journaledRoutes.getOrDefault(route, false);
    }

    public List<String> getJournaledRoutes() {
        return new ArrayList<>(journaledRoutes.keySet());
    }

    private void loadJournalRoutes(ConfigReader reader) {
        Object o = reader.get("journal");
        if (o == null) {
            log.warn("Missing 'journal' section");
        } else if (o instanceof List<?> entries) {
            for (int i=0; i < entries.size(); i++) {
                String route = reader.getProperty("journal["+i+"]");
                journaledRoutes.put(route, true);
            }
            log.info("Total {} route{} will be recorded in journal", journaledRoutes.size(),
                    journaledRoutes.size() == 1? "" : "s");
        } else {
            log.warn("Invalid 'journal' section - it must be a list of route names");
        }
    }
    
    private void loadMulticast(String file, ConfigReader reader) {
        Object o = reader.get("multicast");
        if (o instanceof List<?> items) {
            for (int i=0; i < items.size(); i++) {
                loadLocalPubSub(reader, i);
            }
        } else {
            log.error("Invalid config {} - the multicast section should be a list of source and targets", file);
        }
    }

    @SuppressWarnings("unchecked")
    private void loadLocalPubSub(ConfigReader reader, int i) {
        String source = reader.getProperty("multicast["+i+"].source");
        List<String> targets = (List<String>) reader.get("multicast["+i+"].targets");
        if (source != null && targets != null && !source.isEmpty() && !targets.isEmpty()) {
            List<String> targetList = new ArrayList<>(targets);
            targetList.remove(source);
            Set<String> members = new HashSet<>(targetList);
            if (members.size() < targets.size()) {
                log.warn("Multicast config error - {} -> {} becomes {} -> {}",
                        source, targets, source, members);
            }
            LocalPubSub ps = LocalPubSub.getInstance();
            ps.createTopic(source);
            for (String member: members) {
                ps.subscribe(source, member);
            }
        }
    }

    private void loadHttpRoutes(String file, ConfigReader reader) {
        Utility util = Utility.getInstance();
        Object o = reader.get("event.http");
        if (o instanceof List<?> entries) {
            for (int i=0; i < entries.size(); i++) {
                String route = reader.getProperty(EVENT_HTTP_PREFIX+i+"].route");
                String target = reader.getProperty(EVENT_HTTP_PREFIX+i+"].target");
                if (route != null && target != null && !route.isEmpty() && !target.isEmpty()) {
                    if (util.validServiceName(route)) {
                        loadEventHttpEntry(reader, route, target, i);
                    } else {
                        log.error("Invalid Event over HTTP config entry - check route {}", route);
                    }
                }
            }
            log.info("Total {} event-over-http target{} configured", eventHttpTargets.size(),
                    eventHttpTargets.size() == 1? "" : "s");
        } else {
            log.error("Invalid config {} - the event.http section should be a list of route and target", file);
        }
    }

    /**
     * An Event-over-HTTP target as a line writes it: without a user id, a password, a query string
     * or a fragment. The request is sent to the target as configured.
     *
     * @param target as configured
     * @return the text to write
     */
    private String written(String target) {
        return Utility.getInstance().maskUrl(target);
    }

    private void loadEventHttpEntry(ConfigReader reader, String route, String target, int i) {
        String targetWritten = written(target);
        try {
            new URI(target);
            eventHttpTargets.put(route, target);
            int headerCount = 0;
            Object h = reader.get(EVENT_HTTP_PREFIX+i+"].headers");
            if (h instanceof Map<?, ?> m) {
                Map<String, String> headers = new HashMap<>();
                for (Object k: m.keySet()) {
                    headers.put(k.toString(), reader.getProperty(EVENT_HTTP_PREFIX+i+"].headers."+k));
                    headerCount++;
                }
                eventHttpHeaders.put(route, headers);
            }
            log.info("Event-over-HTTP {} -> {} with {} header{}", route, targetWritten,
                    headerCount, headerCount == 1? "" : "s");
        } catch (URISyntaxException e) {
            log.error("Invalid Event over HTTP config entry - check target {}", targetWritten);
        }
    }

    private void loadRouteSubstitution() {
        AppConfigReader config = AppConfigReader.getInstance();
        String location = config.getProperty(ROUTE_SUBSTITUTION_YAML);
        if (location != null) {
            try {
                // try loading from given location(s)
                ConfigReader reader = getRouteSubstitutionConfig(location);
                loadRouteSubstitutionData(reader);
            } catch (IllegalArgumentException e) {
                log.error("Unable to load route substitution entries - {}", e.getMessage());
            }
        } else {
            // load route substitution list from application.properties
            Utility util = Utility.getInstance();
            List<String> substitutionList = util.split(config.getProperty(ROUTE_SUBSTITUTION, ""), ", ");
            for (String entry : substitutionList) {
                int colon = entry.indexOf(':');
                String route = entry.substring(0, colon).trim();
                String replacement = entry.substring(colon + 1).trim();
                addRouteSubstitution(entry, route, replacement);
            }
        }
    }

    private void loadRouteSubstitutionData(ConfigReader reader) {
        Object o = reader.get(ROUTE_SUBSTITUTION);
        if (o instanceof List<?> items) {
            for (int i=0; i < items.size(); i++) {
                String entry = reader.getProperty(ROUTE_SUBSTITUTION+"["+i+"]");
                int sep = entry.indexOf("->");
                if (sep == -1) {
                    log.error("Invalid route substitution entry {}", entry);
                } else {
                    String route = entry.substring(0, sep).trim();
                    String replacement = entry.substring(sep+2).trim();
                    addRouteSubstitution(entry, route, replacement);
                }
            }
        } else {
            throw new IllegalArgumentException("route.substitution should be a list of strings");
        }
    }

    private void addRouteSubstitution(String entry, String original, String replacement) {
        try {
            addRouteSubstitution(original, replacement);
        } catch (IllegalArgumentException e) {
            log.error("Unable to add route substitution {} - {}", entry, e.getMessage());
        }
    }

    private void addRouteSubstitution(String original, String replacement) {
        Utility util = Utility.getInstance();
        if (util.validServiceName(original) && util.validServiceName(replacement)
                && original.contains(".") && replacement.contains(".")) {
            if (!original.equals(replacement) && !replacement.equals(reRoutes.get(original))) {
                if (reRoutes.containsKey(replacement)) {
                    throw new IllegalArgumentException("Nested route substitution not supported");
                } else {
                    reRoutes.put(original, replacement);
                    log.info("Route substitution: {} -> {}", original, replacement);
                }
            }
        } else {
            throw new IllegalArgumentException("Invalid route names");
        }
    }

    private ConfigReader getRouteSubstitutionConfig(String location) {
        List<String> paths = Utility.getInstance().split(location, ", ");
        for (String p: paths) {
            try {
                ConfigReader config = new ConfigReader(p);
                log.info("Loaded route substitutions from {}", p);
                return config;
            } catch (IllegalArgumentException e) {
                log.warn("Skip {} - {}", p, e.getMessage());
            }
        }
        throw new IllegalArgumentException("Route substitutions not found in "+paths);
    }

    /**
     * IMPORTANT: This method is reserved by the system. User application MUST NOT access this.
     * @param route name
     * @param instance for the worker serving this transaction
     * @return trace info
     */
    public TraceInfo getTrace(String route, int instance) {
        if (route == null) {
            return null;
        }
        String ref = Thread.currentThread().threadId() + "/" + instance + "/" + route;
        return traces.get(ref);
    }

    /**
     * IMPORTANT: This method is reserved by the system. User application MUST NOT access this.
     * @param route name
     * @param traceId to identify a transaction
     * @param tracePath for the transaction
     * @param parentSpanId OTel span-ID of the caller (null for root span)
     * @param instance for the worker serving this transaction
     * @return ref for the thread or coroutine
     */
    public String startTracing(String route, String traceId, String tracePath, String parentSpanId, int instance) {
        long threadId = Thread.currentThread().threadId();
        String ref = threadId + "/" + instance + "/" + route;
        if (route != null && route.contains(".")) {
            TraceInfo trace = new TraceInfo(route, traceId, tracePath, parentSpanId);
            traces.put(ref, trace);
            currentTraces.put(threadId, trace);
        }
        return ref;
    }

    /**
     * The trace of the function executing on the CURRENT worker thread, or null outside a
     * traced execution (or on another thread - a Mono/Flux completion, a spawned task).
     * <p>
     * For a function, {@code PostOffice.getTrace()} is the API; this accessor serves engine
     * helpers that a function constructs on its worker thread without passing its PostOffice.
     *
     * @return the live trace info, or null
     */
    public TraceInfo getCurrentTrace() {
        return currentTraces.get(Thread.currentThread().threadId());
    }

    /**
     * IMPORTANT: This method is reserved by the system. User application MUST NOT access this.
     * @param ref for the thread or coroutine
     * @return current trace info before it is stopped
     */
    public TraceInfo stopTracing(String ref) {
        if (ref != null) {
            TraceInfo trace = traces.get(ref);
            if (trace != null) {
                traces.remove(ref);
                currentTraces.remove(Thread.currentThread().threadId(), trace);
                return trace;
            }
        }
        return null;
    }

    /**
     * Service discovery
     *
     * @param to destination
     * @return actor, websocket txPaths or null
     * @throws IllegalArgumentException in case route is not found
     */
    public TargetRoute discover(String to) {
        Platform platform = Platform.getInstance();
        if (to.contains("@")) {
            var target = resolveTargetRoute(to);
            if (target != null) {
                return target;
            }
        } else {
            if (platform.hasRoute(to)) {
                return new TargetRoute(platform.getManager(to), false);
            } else {
                TargetRoute cloud = getCloudRoute();
                if (cloud != null && exists(to)) {
                    return cloud;
                }
            }
        }
        throw new IllegalArgumentException("Route "+to+" not found");
    }

    private TargetRoute resolveTargetRoute(String to) {
        Platform platform = Platform.getInstance();
        int at = to.indexOf('@');
        String origin = to.substring(at+1);
        String target = to.substring(0, at);
        if (origin.equals(platform.getOrigin())) {
            if (platform.hasRoute(target)) {
                return new TargetRoute(platform.getManager(target), false);
            }
        } else {
            TargetRoute cloud = getCloudRoute();
            if (cloud != null && (origin.startsWith(APP_GROUP_PREFIX) || cloudOrigins.containsKey(origin))) {
                return cloud;
            }
        }
        return null;
    }

    public TargetRoute getCloudRoute() {
        Platform platform = Platform.getInstance();
        if (platform.hasRoute(CLOUD_CONNECTOR)) {
            return new TargetRoute(platform.getManager(CLOUD_CONNECTOR), true);
        }
        return null;
    }

    /**
     * Broadcast an event to a target service that may exist in multiple servers
     *
     * @param to target route
     * @param parameters for the event
     * @throws IllegalArgumentException in case of invalid route
     */
    public void broadcast(String to, Kv... parameters) {
        broadcast(asEnvelope(to, null, parameters));
    }

    /**
     * Broadcast an event to a target service that may exist in multiple servers
     *
     * @param to target route
     * @param body message payload
     * @throws IllegalArgumentException in case of invalid route
     */
    public void broadcast(String to, Object body) {
        if (body instanceof Kv kv) {
            // in case if a single KV is sent
            Kv[] keyValue = new Kv[1];
            keyValue[0] = kv;
            broadcast(asEnvelope(to, null, keyValue));
        } else {
            broadcast(asEnvelope(to, body));
        }
    }

    /**
     * Broadcast an event to a target service that may exist in multiple servers
     *
     * @param to target route
     * @param body message payload
     * @param parameters for the event
     * @throws IllegalArgumentException in case of invalid route
     */
    public void broadcast(String to, Object body, Kv... parameters) {
        broadcast(asEnvelope(to, body, parameters));
    }

    /**
     * Send an event to a target service in multiple servers
     *
     * @param to target route
     * @param parameters for the event
     * @throws IllegalArgumentException in case of invalid route
     */
    public void send(String to, Kv... parameters) {
        send(asEnvelope(to, null, parameters));
    }

    /**
     * Send an event to a target service
     *
     * @param to target route
     * @param body message payload
     * @throws IllegalArgumentException in case of invalid route
     */
    public void send(String to, Object body) {
        if (body instanceof Kv kv) {
            // in case if a single KV is sent
            Kv[] keyValue = new Kv[1];
            keyValue[0] = kv;
            send(asEnvelope(to, null, keyValue));
        } else {
            send(asEnvelope(to, body));
        }
    }

    /**
     * Send an event to a target service
     *
     * @param to target route
     * @param body message payload
     * @param parameters for the event
     * @throws IllegalArgumentException in case of invalid route
     */
    public void send(String to, Object body, Kv... parameters) {
        send(asEnvelope(to, body, parameters));
    }

    public EventEnvelope asEnvelope(String to, Object body, Kv... parameters) {
        EventEnvelope event = new EventEnvelope().setTo(to).setBody(body);
        if (parameters != null) {
            for (Kv kv: parameters) {
                if (kv.key != null && kv.value != null) {
                    event.setHeader(kv.key, kv.value);
                }
            }
        }
        return event;
    }

    /**
     * Schedule a future event
     *
     * @param event envelope
     * @param future time
     * @return eventId of the scheduled delivery
     */
    public String sendLater(final EventEnvelope event, Date future) {
        String destination = event.getTo();
        if (destination == null) {
            throw new IllegalArgumentException(MISSING_ROUTING_PATH);
        }
        String to = substituteRouteIfAny(destination);
        event.setTo(to);
        long now = System.currentTimeMillis();
        long futureMs = future.getTime();
        long interval = Math.max(1, futureMs - now);
        log.debug("Future event to {} in {} ms", to, interval);
        // schedule the event delivery
        Vertx vertx = Platform.getInstance().getVertx();
        long taskId = vertx.setTimer(interval, id -> {
            futureEvents.remove(event.getId());
            EventEmitter.getInstance().send(event);
        });
        futureEvents.put(event.getId(), new FutureEvent(event.getTo(), taskId, future));
        return event.getId();
    }

    /**
     * Cancel a future event
     *
     * @param id of the scheduled event
     */
    public void cancelFutureEvent(String id) {
        FutureEvent event = futureEvents.get(id);
        if (event != null) {
            Vertx vertx = Platform.getInstance().getVertx();
            vertx.cancelTimer(event.taskId());
            futureEvents.remove(id);
            log.debug("Cancel future event {}, {}", event.to(), event.getTime());
        }
    }

    /**
     * Find all future events
     *
     * @return a list of targets that have scheduled events
     */
    public List<String> getAllFutureEvents() {
        List<String> result = new ArrayList<>();
        for (var entry: futureEvents.entrySet()) {
            String to = entry.getValue().to();
            if (!result.contains(to)) {
                result.add(to);
            }
        }
        return result;
    }

    /**
     * Get future events for a target
     *
     * @param to target
     * @return event ID list
     */
    public List<String> getFutureEvents(String to) {
        if (to == null || to.isEmpty()) {
            throw new IllegalArgumentException("Missing 'to'");
        }
        List<String> result = new ArrayList<>();
        for (var entry: futureEvents.entrySet()) {
            FutureEvent event = entry.getValue();
            if (event.to().equals(to)) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    /**
     * Given an event ID, return the scheduled time
     *
     * @param id of the future event
     * @return scheduled time
     */
    public Date getFutureEventTime(String id) {
        FutureEvent event = futureEvents.get(id);
        return event != null? event.time() : null;
    }

    /**
     * Broadcast to multiple target services
     *
     * @param event to the target
     * @throws IllegalArgumentException if invalid route or missing parameters
     */
    public void broadcast(EventEnvelope event) {
        send(event.setBroadcastLevel(1));
    }

    public Map<String, String> getRouteSubstitutionList() {
        return reRoutes;
    }

    public String substituteRouteIfAny(String to) {
        if (to != null) {
            int slash = to.indexOf('@');
            if (slash > 0) {
                String replacement = reRoutes.get(to.substring(0, slash));
                return replacement != null? replacement+to.substring(slash) : to;
            } else {
                String replacement = reRoutes.get(to);
                return replacement != null? replacement : to;
            }
        } else {
            throw new IllegalArgumentException("Missing to");
        }
    }

    public String getEventHttpTarget(String route) {
        int slash = route.indexOf('@');
        return eventHttpTargets.get(slash == -1? route : route.substring(0, slash));
    }

    /**
     * Resolve the envelope serialization format for an outgoing Event-over-HTTP
     * call. A per-call "x-event-format" header (including one declared per target
     * in yaml.event.over.http) overrides the application default from the
     * "event.over.http.format" property. The default is the language-neutral
     * STANDARD format; "compact" selects the classic single-character-key format
     * as a fallback for peers that have not upgraded yet.
     */
    private EventEnvelope.Format httpEventFormat(Map<String, String> headers) {
        if (headers != null) {
            for (Map.Entry<String, String> kv : headers.entrySet()) {
                if (X_EVENT_FORMAT.equalsIgnoreCase(kv.getKey())) {
                    return parseEventFormat(kv.getValue());
                }
            }
        }
        return parseEventFormat(AppConfigReader.getInstance()
                .getProperty(EVENT_HTTP_FORMAT_PROPERTY, STANDARD_FORMAT));
    }

    private EventEnvelope.Format parseEventFormat(String value) {
        if (COMPACT_FORMAT.equalsIgnoreCase(value)) {
            return EventEnvelope.Format.COMPACT;
        }
        if (!STANDARD_FORMAT.equalsIgnoreCase(value)) {
            log.warn("Unknown event envelope format '{}' - using {}", value, STANDARD_FORMAT);
        }
        return EventEnvelope.Format.STANDARD;
    }

    public Map<String, String> getEventHttpHeaders(String route) {
        int slash = route.indexOf('@');
        return eventHttpHeaders.get(slash == -1? route : route.substring(0, slash));
    }

    /**
     * Send an event to a target service
     *
     * @param input event to the target
     * @throws IllegalArgumentException if invalid route or missing parameters
     */
    public void send(final EventEnvelope input) {
        var event = input.copy();
        String destination = event.getTo();
        if (destination == null) {
            throw new IllegalArgumentException(MISSING_ROUTING_PATH);
        }
        event.setTo(substituteRouteIfAny(destination));
        // a live invocation observer tags the engine's own copy before the event leaves this thread
        InvocationObservers.send(event);
        var targetHttp = event.getHeader(X_EVENT_API) == null? getEventHttpTarget(event.getTo()) : null;
        if (targetHttp != null) {
            sendWithEventHttp(event, event.getTo(), targetHttp);
            return;
        }
        TargetRoute target = discover(event.getTo());
        if (target.cloud()) {
            /*
             * If broadcast, set broadcast level to 3 because the event will be sent
             * to the target by the cloud connector directly
             */
            MultipartPayload.getInstance().outgoing(target.manager(),
                    event.getBroadcastLevel() > 0? event.setBroadcastLevel(3) : event);
        } else {
            routeEventSameMemorySpace(event, target);
        }
    }

    private void routeEventSameMemorySpace(EventEnvelope event, TargetRoute target) {
        Platform platform = Platform.getInstance();
        EventBus system = platform.getEventSystem();
        if (platform.isCloudSelected() && event.getBroadcastLevel() == 1 && !CLOUD_CONNECTOR.equals(event.getTo())) {
            TargetRoute cloud = getCloudRoute();
            if (cloud != null) {
                if (cloud.cloud()) {
                    MultipartPayload.getInstance().outgoing(cloud.manager(), event.setBroadcastLevel(3));
                }
            } else {
                system.send(target.manager().getRoute(), event.setBroadcastLevel(3).toBytes());
            }
        } else {
            sendWithEventBus(event, target);
        }
    }

    private void sendWithEventBus(EventEnvelope event, TargetRoute target) {
        EventBus system = Platform.getInstance().getEventSystem();
        // also set broadcast-level to 3 to propagate broadcast in event-over-http use case
        EventEnvelope out = event.getBroadcastLevel() > 0? event.setBroadcastLevel(3) : event;
        String route = target.manager().getRoute();
        /*
         * The "event.script.manager" and "task.executor" are reserved function route names
         * for Event Script. The system will run them directly using virtual threads for
         * performance optimization.
         *
         * Since these two functions are event routers themselves, functional isolation,
         * serialization and I/O immutability are guaranteed.
         */
        if (TASK_EXECUTOR.equals(route) || EVENT_MANAGER.equals(route)) {
            runTaskExecutor(out, route, target.manager().getService().getFunction());
        } else {
            system.send(route, out.toBytes());
        }
    }

    private void sendWithEventHttp(EventEnvelope event, String to, String targetHttp) {
        String callback = event.getReplyTo();
        if (callback != null && acceptsEventStream(event)) {
            relayEventStream(event, to, targetHttp, callback);
            return;
        }
        String eventApiType = callback == null? "async" : "callback";
        event.setReplyTo(null);
        EventEnvelope forwardEvent = EventEnvelope.of(event.toMap()).setHeader(X_EVENT_API, eventApiType);
        Future<EventEnvelope> response = asyncRequest(forwardEvent, ASYNC_EVENT_HTTP_TIMEOUT,
                getEventHttpHeaders(to), targetHttp, callback != null);
        response.onSuccess(evt -> {
            if (callback != null) {
                // Send the RPC response from the remote target service to the callback
                evt.setTo(callback).setReplyTo(null).setFrom(to)
                        .setTrace(event.getTraceId(), event.getTracePath())
                        .setCorrelationId(event.getCorrelationId());
                try {
                    send(evt);
                } catch (IllegalArgumentException e) {
                    String targetWritten = written(targetHttp);
                    log.error("Error in sending callback event {} from {} to {} - {}",
                            to, targetWritten, callback, e.getMessage());
                }
            } else {
                if (evt.getStatus() != 202) {
                    String targetWritten = written(targetHttp);
                    log.error("Error in sending async event {} to {} - status={}, error={}",
                            to, targetWritten, evt.getStatus(), evt.getError());
                }
            }
        });
    }

    /**
     * The event-level opt-in for progressive streaming over Event-over-HTTP:
     * the outbound event declares the header "accept: text/event-stream"
     *
     * @param event the outbound event
     * @return true when the caller accepts a progressive event stream
     */
    private boolean acceptsEventStream(EventEnvelope event) {
        for (Map.Entry<String, String> kv : event.getHeaders().entrySet()) {
            if (ACCEPT.equalsIgnoreCase(kv.getKey())) {
                String value = kv.getValue();
                return value != null && value.contains(TEXT_EVENT_STREAM);
            }
        }
        return false;
    }

    /**
     * Streaming-capable Event-over-HTTP relay (callback mode with the accept opt-in):
     * the POST advertises Accept: text/event-stream and the caller's reply route and
     * correlation id pass through to the HTTP client, which consumes the peer's SSE
     * response progressively and forwards each decoded event to the callback. A peer
     * that answers single-shot (the target does not stream, or an older engine) falls
     * back to the classic callback delivery. The event's x-ttl header (milliseconds,
     * default 60 seconds) is the idle allowance between stream events on both hops.
     *
     * @param event the outbound event (a copy - safe to mutate)
     * @param to the target route
     * @param targetHttp the peer's event endpoint
     * @param callback the caller's reply route
     */
    private void relayEventStream(EventEnvelope event, String to, String targetHttp, String callback) {
        final URI url;
        try {
            url = new URI(targetHttp);
        } catch (URISyntaxException e) {
            // the exception's message repeats the URL it was given, so the line writes its reason
            String targetWritten = written(targetHttp);
            log.error("Unable to relay event stream {} to {} - {}", to, targetWritten, e.getReason());
            return;
        }
        String ttlHeader = null;
        for (Map.Entry<String, String> kv : event.getHeaders().entrySet()) {
            if (X_TTL.equalsIgnoreCase(kv.getKey())) {
                ttlHeader = kv.getValue();
            }
        }
        long ttlMs = ttlHeader == null?
                ASYNC_EVENT_HTTP_TIMEOUT : Math.max(1000L, Utility.getInstance().str2long(ttlHeader));
        event.setReplyTo(null);
        EventEnvelope forwardEvent = EventEnvelope.of(event.toMap()).setHeader(X_EVENT_API, STREAM_RELAY);
        AsyncHttpRequest req = new AsyncHttpRequest();
        req.setMethod(POST);
        req.setHeader(CONTENT_TYPE, APPLICATION_OCTET_STREAM);
        req.setHeader(X_NO_STREAM, "true");
        req.setHeader(ACCEPT, TEXT_EVENT_STREAM);
        req.setHeader(X_TTL, String.valueOf(ttlMs));
        Map<String, String> securityHeaders = getEventHttpHeaders(to);
        if (securityHeaders != null) {
            for (Map.Entry<String, String> kv : securityHeaders.entrySet()) {
                if (!X_EVENT_FORMAT.equalsIgnoreCase(kv.getKey())) {
                    req.setHeader(kv.getKey(), kv.getValue());
                }
            }
        }
        setTraceHeaders(req, forwardEvent);
        req.setUrl(url.getPath());
        req.setTargetHost(getTargetFromUrl(url));
        byte[] b = forwardEvent.toBytes(httpEventFormat(securityHeaders));
        req.setBody(b);
        req.setContentLength(b.length);
        // the client's per-read idle allowance - one extra second so the peer's
        // in-band 408, sent AT the deadline, wins the race
        req.setTimeoutSeconds((int) (ttlMs / 1000) + 1);
        EventEnvelope request = new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST)
                .setBody(req).setHeader(X_EVENT_API, STREAM_RELAY)
                .setReplyTo(callback).setCorrelationId(event.getCorrelationId())
                .setFrom(to);
        if (event.getTraceId() != null) {
            request.setTraceId(event.getTraceId());
            request.setTracePath(event.getTracePath());
            // the client leg is a traced callback-mode execution: it parents onto the
            // sender's span - the same span the traceparent header carries to the peer -
            // so the outbound call sits under its caller instead of floating in the trace
            request.setSpanId(event.getSpanId());
        }
        send(request);
    }

    @SuppressWarnings("unchecked")
    private void runTaskExecutor(EventEnvelope event, String route, Object f) {
        Platform.getInstance().getVirtualThreadExecutor().submit(() -> {
            // Event Script's two routers bypass the WorkerHandler, so a live invocation observer brackets
            // them here - otherwise the linkage between the flow's tasks would break at every step
            InvocationScope scope = InvocationObservers.begin(event, route, 1);
            String error = null;
            try {
                if (f instanceof TypedLambdaFunction<?, ?>) {
                    TypedLambdaFunction<EventEnvelope, Void> task = (TypedLambdaFunction<EventEnvelope, Void>) f;
                    task.handleEvent(event.getHeaders(), event, 1);
                } else {
                    throw new IllegalArgumentException("Not a TypedLambdaFunction");
                }
            } catch (Exception e) {
                error = e.getMessage() == null? e.getClass().getSimpleName() : e.getMessage();
                log.error("Unable to execute event script - {}", e.getMessage());
            } finally {
                InvocationObservers.close(scope, error);
            }
        });
    }

    /**
     * This method allows your app to send an async or RPC request to another application instance
     * <p>
     * You can retrieve result from the future's
     * onSuccess(EventEnvelope event)
     * <p>
     *     Note that onFailure is not required because exceptions are returned as regular event.
     * <p>
     * IMPORTANT: This is an asynchronous RPC using Future.
     * If you want sequential non-blocking RPC, please use the request API
     *
     * @param input event to be sent to a peer application instance
     * @param timeout to abort the request
     * @param headers optional security headers such as "Authorization"
     * @param eventEndpoint fully qualified URL such as http: //domain:port/api/event
     * @param rpc if true, the target service will return a response.
     *            Otherwise, the response has a status of 202 to indicate that the event is delivered.
     * @return response event
     * @throws IllegalArgumentException in case of routing error
     */
    public Future<EventEnvelope> asyncRequest(final EventEnvelope input, long timeout,
                                              Map<String, String> headers,
                                              String eventEndpoint, boolean rpc) {
        var event = input.copy();
        String destination = event.getTo();
        if (destination == null) {
            throw new IllegalArgumentException(MISSING_ROUTING_PATH);
        }
        // a live invocation observer tags the engine's own copy, which is serialized into the HTTP body
        InvocationObservers.send(event);
        final URI url;
        try {
            url = new URI(eventEndpoint);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        AsyncHttpRequest req = new AsyncHttpRequest();
        req.setMethod(POST);
        req.setHeader(CONTENT_TYPE, APPLICATION_OCTET_STREAM);
        req.setHeader(X_NO_STREAM, "true");
        req.setHeader(ACCEPT, "*/*");
        req.setHeader(X_TTL, String.valueOf(Math.max(100L, timeout)));
        if (!rpc) {
            req.setHeader(X_ASYNC, "true");
        }
        // optional HTTP request headers ("x-event-format" is a client-side
        // serialization instruction - consumed here, not sent to the peer)
        if (headers != null) {
            for (Map.Entry<String, String> kv : headers.entrySet()) {
                if (!X_EVENT_FORMAT.equalsIgnoreCase(kv.getKey())) {
                    req.setHeader(kv.getKey(), kv.getValue());
                }
            }
        }
        setTraceHeaders(req, event);
        req.setUrl(url.getPath());
        req.setTargetHost(getTargetFromUrl(url));
        byte[] b = event.toBytes(httpEventFormat(headers));
        req.setBody(b);
        req.setContentLength(b.length);
        EventEnvelope request = new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST).setBody(req);
        if (event.getFrom() != null) {
            request.setFrom(event.getFrom());
        }
        if (event.getTraceId() != null) {
            request.setTraceId(event.getTraceId());
        }
        if (event.getTracePath() != null) {
            request.setTracePath(event.getTracePath());
        }
        return Future.future(promise -> submitAsyncRequest(promise, request, timeout));
    }

    /**
     * Propagate the trace context of an event-over-HTTP call: X-Trace-Id plus the W3C "traceparent"
     * (traceId + spanId) if available. When a custom traceparent header name is configured
     * (http.traceparent.header), the same value is stamped under that name too, so the trace context
     * survives an intermediary that strips the standard header.
     *
     * @param req the HTTP request to the peer's /api/event endpoint
     * @param event the outgoing event carrying the current trace context
     */
    private void setTraceHeaders(AsyncHttpRequest req, EventEnvelope event) {
        String eventTraceId = event.getTraceId();
        if (eventTraceId != null) {
            req.setHeader(X_TRACE_ID, eventTraceId);
            String traceParent = W3cTrace.format(eventTraceId, event.getSpanId());
            if (traceParent != null) {
                req.setHeader(W3cTrace.TRACEPARENT, traceParent);
                String customTraceparent = HttpRouter.getTraceparentHeader();
                if (!W3cTrace.TRACEPARENT.equalsIgnoreCase(customTraceparent)) {
                    req.setHeader(customTraceparent, traceParent);
                }
            }
        }
    }

    private void submitAsyncRequest(Promise<EventEnvelope> promise, EventEnvelope request, long timeout) {
        try {
            // add 100 ms to make sure it does not time out earlier than the target service
            Future<EventEnvelope> res = asyncRequest(request, Math.max(100L, timeout)+100L);
            res.onSuccess(evt -> {
                Object o = evt.getBody();
                if (o instanceof byte[]) {
                    try {
                        EventEnvelope response = new EventEnvelope((byte[]) evt.getBody());
                        promise.complete(response);
                    } catch (IllegalArgumentException e) {
                        // response is not a packed EventEnvelope
                        promise.complete(new EventEnvelope()
                                .setStatus(400).setBody("Did you configure rest.yaml correctly? " +
                                        "Invalid result set - "+e.getMessage()));
                    }
                } else {
                    handleFutureResponse(promise, evt);
                }
            });
            res.onFailure(e -> promise.complete(new EventEnvelope().setStatus(408).setBody(e.getMessage())));
        } catch (IllegalArgumentException e) {
            Platform.getInstance().getVirtualThreadExecutor().submit(() ->
                    promise.complete(new EventEnvelope().setStatus(400).setBody(e.getMessage())));
        }
    }

    @SuppressWarnings("unchecked")
    private void handleFutureResponse(Promise<EventEnvelope> promise, EventEnvelope evt) {
        if (evt.getStatus() >= 400 && evt.getBody() instanceof Map) {
            Map<String, Object> data = (Map<String, Object>) evt.getBody();
            if (ERROR.equals(data.get(TYPE)) && data.containsKey(MESSAGE) &&
                    data.get(MESSAGE) instanceof String) {
                EventEnvelope error = new EventEnvelope()
                        .setStatus(evt.getStatus()).setBody(data.get(MESSAGE));
                promise.complete(error);
            } else {
                promise.complete(evt);
            }
        } else {
            promise.complete(evt);
        }
    }

    /**
     * This method allows your app to send an RPC request to another application instance
     * <p>
     * You can retrieve result using future.get()
     * <p>
     *     Note that timeout is returned as a regular event with status=408
     *
     * @param input event to be sent to a peer application instance
     * @param timeout to abort the request
     * @param headers optional security headers such as "Authorization"
     * @param eventEndpoint fully qualified URL such as http: //domain:port/api/event
     * @param rpc if true, the target service will return a response.
     *            Otherwise, the response has a status of 202 to indicate that the event is delivered.
     * @return response event
     * @throws IllegalArgumentException in case of routing error
     */
    public java.util.concurrent.Future<EventEnvelope> request(final EventEnvelope input, long timeout,
                                                     Map<String, String> headers, String eventEndpoint, boolean rpc) {
        return eRequest(input, timeout, headers, eventEndpoint, rpc);
    }

    /**
     * This method allows your app to send an RPC request to another application instance
     * <p>
     * You can retrieve result using future.get() or future.thenAccept(evt -> f)
     * <p>
     *     Note that timeout is returned as a regular event with status=408
     *
     * @param input event to be sent to a peer application instance
     * @param timeout to abort the request
     * @param headers optional security headers such as "Authorization"
     * @param eventEndpoint fully qualified URL such as http: //domain:port/api/event
     * @param rpc if true, the target service will return a response.
     *            Otherwise, the response has a status of 202 to indicate that the event is delivered.
     * @return response event
     * @throws IllegalArgumentException in case of routing error
     */
    public CompletableFuture<EventEnvelope> eRequest(final EventEnvelope input, long timeout,
                                                     Map<String, String> headers, String eventEndpoint, boolean rpc) {
        var event = input.copy();
        String destination = event.getTo();
        if (destination == null) {
            throw new IllegalArgumentException(MISSING_ROUTING_PATH);
        }
        // a live invocation observer tags the engine's own copy, which is serialized into the HTTP body
        InvocationObservers.send(event);
        final URI url;
        try {
            url = new URI(eventEndpoint);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        AsyncHttpRequest req = new AsyncHttpRequest();
        req.setMethod(POST);
        req.setHeader(CONTENT_TYPE, APPLICATION_OCTET_STREAM);
        req.setHeader(X_NO_STREAM, "true");
        req.setHeader(ACCEPT, "*/*");
        req.setHeader(X_TTL, String.valueOf(Math.max(100L, timeout)));
        if (!rpc) {
            req.setHeader(X_ASYNC, "true");
        }
        // optional HTTP request headers ("x-event-format" is a client-side
        // serialization instruction - consumed here, not sent to the peer)
        if (headers != null) {
            for (Map.Entry<String, String> kv : headers.entrySet()) {
                if (!X_EVENT_FORMAT.equalsIgnoreCase(kv.getKey())) {
                    req.setHeader(kv.getKey(), kv.getValue());
                }
            }
        }
        setTraceHeaders(req, event);
        req.setUrl(url.getPath());
        req.setTargetHost(getTargetFromUrl(url));
        byte[] b = event.toBytes(httpEventFormat(headers));
        req.setBody(b);
        req.setContentLength(b.length);
        EventEnvelope apiRequest = new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST).setBody(req);
        if (event.getFrom() != null) {
            apiRequest.setFrom(event.getFrom());
        }
        if (event.getTraceId() != null) {
            apiRequest.setTraceId(event.getTraceId());
        }
        if (event.getTracePath() != null) {
            apiRequest.setTracePath(event.getTracePath());
        }
        CompletableFuture<EventEnvelope> future = new CompletableFuture<>();
        // add 100 ms to make sure it does not time out earlier than the target service
        eRequest(apiRequest, Math.max(100L, timeout)+100L, false)
                .thenAccept(evt -> submitRequest(future, evt));
        return future;
    }

    @SuppressWarnings("unchecked")
    private void submitRequest(CompletableFuture<EventEnvelope> future, EventEnvelope evt) {
        Object o = evt.getBody();
        if (o instanceof byte[]) {
            try {
                EventEnvelope response = new EventEnvelope((byte[]) evt.getBody());
                future.complete(response);
            } catch (IllegalArgumentException e) {
                // response is not a packed EventEnvelope
                future.complete(new EventEnvelope()
                        .setStatus(400).setBody("Did you configure rest.yaml correctly? " +
                                "Invalid result set - "+e.getMessage()));
            }
        } else {
            if (evt.getStatus() >= 400 && evt.getBody() instanceof Map) {
                Map<String, Object> data = (Map<String, Object>) evt.getBody();
                if (ERROR.equals(data.get(TYPE)) && data.containsKey(MESSAGE) &&
                        data.get(MESSAGE) instanceof String) {
                    EventEnvelope error = new EventEnvelope()
                            .setStatus(evt.getStatus()).setBody(data.get(MESSAGE));
                    future.complete(error);
                } else {
                    future.complete(evt);
                }
            } else {
                future.complete(evt);
            }
        }
    }

    private String getTargetFromUrl(URI url) {
        final boolean secure;
        String protocol = url.getScheme();
        if (HTTP.equals(protocol)) {
            secure = false;
        } else if (HTTPS.equals(protocol)) {
            secure = true;
        } else {
            throw new IllegalArgumentException(HTTP_OR_HTTPS);
        }
        // An Event-over-HTTP target holds no user id and no password: a peer that needs authentication
        // takes an access token or an API key in a request header. The request is refused by a text
        // that names the fault and never the target.
        String authority = url.getRawAuthority();
        if (authority != null && authority.contains("@")) {
            throw new IllegalArgumentException(NO_CREDENTIAL_IN_TARGET);
        }
        String host = url.getHost().trim();
        if (host.isEmpty()) {
            throw new IllegalArgumentException("Unable to resolve target host as domain or IP address");
        }
        int port = url.getPort();
        if (port < 0) {
            port = secure? 443 : 80;
        }
        return protocol+"://"+host+":"+port;
    }

    /**
     * Send a request asynchronously with a future result
     * <p>
     * You can retrieve result from the future's
     * onSuccess(EventEnvelope event)
     * onFailure(Throwable timeoutException)
     * <p>
     * IMPORTANT: This is an asynchronous RPC using Future.
     * If you want sequential non-blocking RPC, please use the request API
     *
     * @param event to the target
     * @param timeout in milliseconds
     * @return future results
     * @throws IllegalArgumentException in case of routing error
     */
    public Future<EventEnvelope> asyncRequest(final EventEnvelope event, long timeout) {
        return asyncRequest(event, timeout, true);
    }

    /**
     * Send a request asynchronously with a future result
     * <p>
     * You can retrieve result from the future's
     * onSuccess(EventEnvelope event)
     * onFailure(Throwable timeoutException)
     * <p>
     * IMPORTANT: This is an asynchronous RPC using Future.
     * If you want sequential non-blocking RPC, please use the request API
     *
     * @param input event to the target
     * @param timeout in milliseconds
     * @param timeoutException if true, return TimeoutException in onFailure method. Otherwise, return timeout event.
     * @return future result
     * @throws IllegalArgumentException in case of routing error
     */
    public Future<EventEnvelope> asyncRequest(final EventEnvelope input, long timeout, boolean timeoutException) {
        var event = input.copy();
        String destination = event.getTo();
        if (destination == null) {
            throw new IllegalArgumentException(MISSING_ROUTING_PATH);
        }
        String to = substituteRouteIfAny(destination);
        event.setTo(to);
        var targetHttp = event.getHeader(X_EVENT_API) == null? getEventHttpTarget(to) : null;
        if (targetHttp != null) {
            EventEnvelope forwardEvent = EventEnvelope.of(event.toMap()).setHeader(X_EVENT_API, "asyncRequest");
            return asyncRequest(forwardEvent, timeout, getEventHttpHeaders(to), targetHttp, true);
        }
        // a live invocation observer tags the engine's own copy (the Event-over-HTTP branch above tags its own)
        InvocationObservers.send(event);
        Platform platform = Platform.getInstance();
        TargetRoute target = discover(to);
        AsyncInbox inbox = new AsyncInbox(to, event, timeout, timeoutException);
        event.setCorrelationId(inbox.getCorrelationId());
        event.setReplyTo(TemporaryInbox.TEMPORARY_INBOX + "@" + platform.getOrigin());
        event.addTag(RPC, timeout);
        event.setBroadcastLevel(0);
        if (target.cloud()) {
            MultipartPayload.getInstance().outgoing(target.manager(), event);
        } else {
            platform.getEventSystem().send(target.manager().getRoute(), event.toBytes());
        }
        return inbox.getFuture();
    }

    /**
     * Future request API for RPC
     * <p>
     * You can retrieve result using future.get()
     *
     * @param event to the target
     * @param timeout in milliseconds
     * @return future results
     * @throws IllegalArgumentException in case of routing error
     */
    public java.util.concurrent.Future<EventEnvelope> request(final EventEnvelope event, long timeout) {
        return eRequest(event, timeout, true);
    }

    /**
     * Future request API for RPC
     * <p>
     * You can retrieve result using future.get() or future.thenAccept(evt -> f)
     *
     * @param event to the target
     * @param timeout in milliseconds
     * @return future results
     * @throws IllegalArgumentException in case of routing error
     */
    public CompletableFuture<EventEnvelope> eRequest(final EventEnvelope event, long timeout) {
        return eRequest(event, timeout, true);
    }

    /**
     * Future request API for RPC
     * <p>
     * You can retrieve result using future.get()
     *
     * @param input event to the target
     * @param timeout in milliseconds
     * @param timeoutException if true, throws TimeoutException wrapped in an ExecutionException with future.get().
     *                         Otherwise, return timeout as a regular event.
     * @return future result
     * @throws IllegalArgumentException in case of routing error
     */
    public java.util.concurrent.Future<EventEnvelope> request(final EventEnvelope input, long timeout, boolean timeoutException) {
        return eRequest(input, timeout, timeoutException);
    }

    /**
     * Future request API for RPC
     * <p>
     * You can retrieve result using future.get() or future.thenAccept(evt -> f)
     *
     * @param input event to the target
     * @param timeout in milliseconds
     * @param timeoutException if true, throws TimeoutException wrapped in an ExecutionException with future.get().
     *                         Otherwise, return timeout as a regular event.
     * @return future result
     * @throws IllegalArgumentException in case of routing error
     */
    public CompletableFuture<EventEnvelope> eRequest(final EventEnvelope input, long timeout, boolean timeoutException) {
        var event = input.copy();
        String destination = event.getTo();
        if (destination == null) {
            throw new IllegalArgumentException(MISSING_ROUTING_PATH);
        }
        String to = substituteRouteIfAny(destination);
        event.setTo(to);
        var targetHttp = event.getHeader(X_EVENT_API) == null? getEventHttpTarget(to) : null;
        if (targetHttp != null) {
            EventEnvelope forwardEvent = EventEnvelope.of(event.toMap()).setHeader(X_EVENT_API, "request");
            return eRequest(forwardEvent, timeout, getEventHttpHeaders(to), targetHttp, true);
        }
        // a live invocation observer tags the engine's own copy (the Event-over-HTTP branch above tags its own)
        InvocationObservers.send(event);
        Platform platform = Platform.getInstance();
        TargetRoute target = discover(to);
        FutureInbox inbox = new FutureInbox(to, event, timeout, timeoutException);
        event.setCorrelationId(inbox.getCorrelationId());
        event.setReplyTo(TemporaryInbox.TEMPORARY_INBOX + "@" + platform.getOrigin());
        event.addTag(RPC, timeout);
        event.setBroadcastLevel(0);
        if (target.cloud()) {
            MultipartPayload.getInstance().outgoing(target.manager(), event);
        } else {
            platform.getEventSystem().send(target.manager().getRoute(), event.toBytes());
        }
        return inbox.getFuture();
    }

    /**
     * Send parallel requests asynchronously with a future result (fork-n-join)
     * <p>
     * You can retrieve result from the future's
     * onSuccess(EventEnvelope event)
     * onFailure(Throwable timeoutException)
     * <p>
     * IMPORTANT: This is an asynchronous RPC using Future.
     * If you want sequential non-blocking RPC, please use the request API
     *
     * @param events list of envelopes
     * @param timeout in milliseconds
     * @return future list of results
     * @throws IllegalArgumentException in case of error
     */
    public Future<List<EventEnvelope>> asyncRequest(final List<EventEnvelope> events, long timeout) {
        return asyncRequest(events, timeout, true);
    }

    /**
     * Send parallel requests asynchronously with a future result (fork-n-join)
     * <p>
     * You can retrieve result from the future's
     * onSuccess(EventEnvelope event)
     * onFailure(Throwable timeoutException)
     * <p>
     * IMPORTANT: This is an asynchronous RPC using Future.
     * If you want sequential non-blocking RPC, please use the request API
     *
     * @param events list of envelopes
     * @param timeout in milliseconds
     * @param timeoutException if true, send timeout exception to onFailure method when some services do not respond.
     * @return future list of results (partial or complete)
     * @throws IllegalArgumentException in case of error
     */
    public Future<List<EventEnvelope>> asyncRequest(final List<EventEnvelope> events, long timeout,
                                                    boolean timeoutException) {
        if (events == null || events.isEmpty()) {
            throw new IllegalArgumentException(MISSING_EVENT);
        }
        EventEnvelope first = events.getFirst();
        String from = first.getFrom();
        String traceId = first.getTraceId();
        String tracePath = first.getTracePath();
        AsyncMultiInbox inbox = new AsyncMultiInbox(events.size(), from, traceId, tracePath,
                first.getSpanId(), timeout, timeoutException);
        String cid = inbox.getCorrelationId();
        Platform platform = Platform.getInstance();
        EventBus system = platform.getEventSystem();
        String replyTo = TemporaryInbox.TEMPORARY_INBOX + "@" + platform.getOrigin();
        int seq = 0;
        for (EventEnvelope input: events) {
            var event = input.copy();
            seq++;
            String sequencedCid = cid + "-" + seq;
            String destination = event.getTo();
            if (destination == null) {
                throw new IllegalArgumentException(MISSING_ROUTING_PATH);
            }
            String to = substituteRouteIfAny(destination);
            event.setTo(to);
            // propagate trace
            event.setFrom(from).setTraceId(traceId).setTracePath(tracePath);
            event.setReplyTo(replyTo).addTag(RPC, timeout).setBroadcastLevel(0);
            String originalCid = event.getCorrelationId();
            event.setCorrelationId(sequencedCid);
            inbox.setCorrelation(sequencedCid, new InboxCorrelation(to, originalCid));
            TargetRoute target = discover(to);
            if (target.cloud()) {
                MultipartPayload.getInstance().outgoing(target.manager(), event);
            } else {
                system.send(target.manager().getRoute(), event.toBytes());
            }
        }
        return inbox.getFuture();
    }

    /**
     * Future request API for sending parallel requests (Fork-n-join)
     * <p>
     * You can retrieve results using future.get()
     *
     * @param events list of envelopes
     * @param timeout in milliseconds. If timeout, throws TimeoutException
     *                wrapped in an ExecutionException with future.get().
     * @return future list of results (partial or complete)
     * @throws IllegalArgumentException in case of error
     */
    public java.util.concurrent.Future<List<EventEnvelope>> request(final List<EventEnvelope> events, long timeout) {
        return eRequest(events, timeout, true);
    }

    /**
     * Future request API for sending parallel requests (Fork-n-join)
     * <p>
     * You can retrieve results using future.get() or future.thenAccept(evt -> f)
     *
     * @param events list of envelopes
     * @param timeout in milliseconds. If timeout, throws TimeoutException
     *                wrapped in an ExecutionException with future.get().
     * @return future list of results (partial or complete)
     * @throws IllegalArgumentException in case of error
     */
    public CompletableFuture<List<EventEnvelope>> eRequest(final List<EventEnvelope> events, long timeout) {
        return eRequest(events, timeout, true);
    }

    /**
     * Future request API for sending parallel requests (Fork-n-join)
     * <p>
     * You can retrieve results using future.get()
     *
     * @param events list of envelopes
     * @param timeout in milliseconds
     * @param timeoutException if true, throws TimeoutException wrapped in an ExecutionException with future.get().
     *                         Otherwise, return partial results that are successful.
     * @return future list of results (partial or complete)
     * @throws IllegalArgumentException in case of error
     */
    public java.util.concurrent.Future<List<EventEnvelope>> request(final List<EventEnvelope> events, long timeout,
                                                           boolean timeoutException) {
        return eRequest(events, timeout, timeoutException);
    }

    /**
     * Future request API for sending parallel requests (Fork-n-join)
     * <p>
     * You can retrieve results using future.get() or future.thenAccept(evt -> f)
     *
     * @param events list of envelopes
     * @param timeout in milliseconds
     * @param timeoutException if true, throws TimeoutException wrapped in an ExecutionException with future.get().
     *                         Otherwise, return partial results that are successful.
     * @return future list of results (partial or complete)
     * @throws IllegalArgumentException in case of error
     */
    public CompletableFuture<List<EventEnvelope>> eRequest(final List<EventEnvelope> events, long timeout,
                                                           boolean timeoutException) {
        if (events == null || events.isEmpty()) {
            throw new IllegalArgumentException(MISSING_EVENT);
        }
        EventEnvelope first = events.getFirst();
        String from = first.getFrom();
        String traceId = first.getTraceId();
        String tracePath = first.getTracePath();
        FutureMultiInbox inbox = new FutureMultiInbox(events.size(), from, traceId, tracePath,
                first.getSpanId(), timeout, timeoutException);
        String cid = inbox.getCorrelationId();
        Platform platform = Platform.getInstance();
        EventBus system = platform.getEventSystem();
        String replyTo = TemporaryInbox.TEMPORARY_INBOX + "@" + platform.getOrigin();
        int seq = 0;
        for (EventEnvelope input: events) {
            var event = input.copy();
            seq++;
            String sequencedCid = cid + "-" + seq;
            String destination = event.getTo();
            if (destination == null) {
                throw new IllegalArgumentException(MISSING_ROUTING_PATH);
            }
            String to = substituteRouteIfAny(destination);
            event.setTo(to);
            // propagate trace
            event.setFrom(from).setTraceId(traceId).setTracePath(tracePath);
            event.setReplyTo(replyTo).addTag(RPC, timeout).setBroadcastLevel(0);
            String originalCid = event.getCorrelationId();
            event.setCorrelationId(sequencedCid);
            inbox.setCorrelation(sequencedCid, new InboxCorrelation(to, originalCid));
            TargetRoute target = discover(to);
            if (target.cloud()) {
                MultipartPayload.getInstance().outgoing(target.manager(), event);
            } else {
                system.send(target.manager().getRoute(), event.toBytes());
            }
        }
        return inbox.getFuture();
    }

    /**
     * Check if all routes in a list exist
     *
     * @param routes list of service route names
     * @return true or false
     */
    public boolean exists(String... routes) {
        if (routes == null || routes.length == 0) {
            return false;
        }
        if (routes.length == 1) {
            return routeExists(routes[0]);
        }
        for (String r: routes) {
            if (!routeExists(r)) {
                return false;
            }
        }
        return true;
    }
    /**
     * Check if a route or origin-ID exists.
     * <p>
     * The response should be instantaneous using a distributed routing table.
     *
     * @param route name of the target service
     * @return true or false
     */
    private boolean routeExists(String route) {
        if (route == null) {
            return false;
        }
        Platform platform = Platform.getInstance();
        if (route.equals(platform.getOrigin())) {
            return true;
        }
        String destination = substituteRouteIfAny(route);
        if (platform.hasRoute(destination)) {
            return true;
        }
        // check if the remote service is reachable
        if (platform.isCloudSelected() &&
                (platform.hasRoute(ServiceDiscovery.SERVICE_QUERY) || platform.hasRoute(CLOUD_CONNECTOR))) {
            if (destination.contains(".")) {
                ConcurrentMap<String, String> targets = cloudRoutes.get(destination);
                return targets != null && !targets.isEmpty();
            } else {
                return cloudOrigins.containsKey(destination);
            }
        }
        return false;
    }

    /**
     * Search for all application instances that contain the service route
     *
     * @param route for a service
     * @return list of application instance IDs (aka originId)
     */
    public Future<List<String>> search(String route) {
        return search(route, false);
    }

    /**
     * Search for all application instances that contain the service route
     *
     * @param route for a service
     * @param remoteOnly if true, search only from service registry. Otherwise, check local registry too.
     * @return list of application instance IDs (i.e. originId)
     */
    public Future<List<String>> search(String route, boolean remoteOnly) {
        return Future.future(promise -> {
            Platform platform = Platform.getInstance();
            String actualRoute = substituteRouteIfAny(route);
            if (!remoteOnly && platform.hasRoute(actualRoute)) {
                platform.getVirtualThreadExecutor().submit(() ->
                        promise.complete(Collections.singletonList(platform.getOrigin())));
            } else if (platform.isCloudSelected()) {
                searchCloud(promise, actualRoute);
            } else {
                platform.getVirtualThreadExecutor().submit(() -> promise.complete(Collections.emptyList()));
            }
        });
    }

    @SuppressWarnings("unchecked")
    private void searchCloud(Promise<List<String>> promise, String actualRoute) {
        Platform platform = Platform.getInstance();
        try {
            if (platform.hasRoute(ServiceDiscovery.SERVICE_QUERY) || platform.hasRoute(CLOUD_CONNECTOR)) {
                EventEnvelope event = new EventEnvelope().setTo(ServiceDiscovery.SERVICE_QUERY)
                        .setHeader(ServiceDiscovery.TYPE, ServiceDiscovery.SEARCH)
                        .setHeader(ServiceDiscovery.ROUTE, actualRoute);
                Future<EventEnvelope> response = asyncRequest(event, 3000);
                response.onSuccess(evt -> {
                    if (evt.getBody() instanceof List) {
                        promise.complete((List<String>) evt.getBody());
                    } else {
                        promise.complete(Collections.emptyList());
                    }
                });
                response.onFailure(promise::fail);
            }
        } catch (IllegalArgumentException e) {
            platform.getVirtualThreadExecutor().submit(() -> promise.fail(e));
        }
    }
}
