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

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.Kv;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.*;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.ManagedCache;
import org.platformlambda.core.util.SimpleCache;
import org.platformlambda.core.util.Utility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.NumberFormat;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.platformlambda.core.util.common.PlatformConstants.ENV_INSTANCES_PREFIX;

@PreLoad(route=ActuatorServices.SERVICE_NAMES, instances=5, envInstances = ActuatorServices.ENV_INSTANCE_PROPERTY)
public class ActuatorServices implements TypedLambdaFunction<EventEnvelope, Object> {
    public static final String ACTUATOR_SERVICES = "actuator.services";
    public static final String INFO_ACTUATOR = "info.actuator.service";
    public static final String HEALTH_ACTUATOR = "health.actuator.service";
    public static final String LIVENESS_ACTUATOR = "liveness.actuator.service";
    public static final String ROUTES_ACTUATOR_SERVICE = "routes.actuator.service";
    public static final String LIB_ACTUATOR = "lib.actuator.service";
    public static final String ENV_ACTUATOR = "env.actuator.service";
    public static final String SERVICE_NAMES = ACTUATOR_SERVICES + "," + INFO_ACTUATOR + "," + ENV_ACTUATOR + "," +
                                                ROUTES_ACTUATOR_SERVICE + "," + LIB_ACTUATOR + "," +
                                                HEALTH_ACTUATOR + "," + LIVENESS_ACTUATOR;
    // one knob tunes the whole actuator family - all route aliases share this class's worker pool size
    public static final String ENV_INSTANCE_PROPERTY = ENV_INSTANCES_PREFIX + ACTUATOR_SERVICES;
    private static final Logger log = LoggerFactory.getLogger(ActuatorServices.class);
    private static final Utility util = Utility.getInstance();
    private static final SimpleCache cache = SimpleCache.createCache("health.info", 5000);
    // the routing table changes infrequently - cache the rendered routing view for 10 minutes
    private static final ManagedCache localRoutingCache =
            ManagedCache.createCache("local.routing.info", 10 * 60 * 1000L);
    private static final String LOCAL_ROUTING = "local.routing";
    private static final String GET = "GET";
    private static final String MY_ROUTE = "my_route";
    private static final String TYPE = "type";
    private static final String INFO = "info";
    private static final String INFO_PREFIX = "info/";
    private static final String ROUTES = "routes";
    private static final String LIB = "lib";
    private static final String ENV = "env";
    private static final String HEALTH = "health";
    private static final String HEALTH_STATUS = "health_status";
    private static final String LIVENESS_PROBE = "livenessprobe";
    private static final String ACCEPT = "accept";
    private static final String REQUIRED_SERVICES = "mandatory.health.dependencies";
    private static final String OPTIONAL_SERVICES = "optional.health.dependencies";
    private static final String ROUTE = "route";
    private static final String MESSAGE = "message";
    private static final String STATUS = "status";
    private static final String ORIGIN = "origin";
    private static final String NAME = "name";
    private static final String STATUS_CODE = "status_code";
    private static final String REQUIRED = "required";
    private static final String DEPENDENCY = "dependency";
    private static final String NOT_FOUND = "not found";
    private static final String PLEASE_CHECK = "Please check - ";
    private static final String CONTENT_TYPE = "content-type";
    private static final String APPLICATION_JSON = "application/json";
    private static final String APPLICATION_XML = "application/xml";
    private static final String APP_DESCRIPTION = "info.app.description";
    private static final String JAVA_VERSION = "java.version";
    private static final String QUERY = "query";
    private static final String APP = "app";
    private static final String VERSION = "version";
    private static final String DESCRIPTION = "description";
    private static final String JAVA = "java";
    private static final String MEMORY = "memory";
    private static final String MAX = "max";
    private static final String USED = "used";
    private static final String FREE = "free";
    private static final String MORE = "more";
    private static final String INSTANCE = "instance";
    private static final String PERSONALITY = "personality";
    private static final String NETWORK = "network";
    private static final String ROUTING = "routing";
    private static final String DOWNLOAD = "download";
    private static final String CLOUD_CONNECTOR = "cloud.connector";
    private static final String LIBRARY = "library";
    private static final String ROUTE_SUBSTITUTION = "route_substitution";
    private static final String TIME = "time";
    private static final String START = "start";
    private static final String CURRENT = "current";
    private static final String UP_TIME = "uptime";
    private static final String SHOW_ENV = "show.env.variables";
    private static final String SHOW_PROPERTIES = "show.application.properties";
    private static final String SYSTEM_ENV = "environment";
    private static final String APP_PROPS = "properties";
    private static final String JOURNAL = "journal";
    private static final String STREAMS = "streams";
    private static final String ADDITIONAL_INFO = "additional.info";
    private static final AtomicBoolean healthStatus = new AtomicBoolean(true);
    private final List<String> requiredServices;
    private final List<String> optionalServices;
    private final String appDescription;
    private final boolean isServiceMonitor;
    private final boolean hasCloudConnector;

    public ActuatorServices() {
        var config = AppConfigReader.getInstance();
        appDescription = config.getProperty(APP_DESCRIPTION, Platform.getInstance().getName());
        isServiceMonitor = "true".equalsIgnoreCase(config.getProperty("service.monitor", "false"));
        hasCloudConnector = !"none".equals(config.getProperty(EventEmitter.CLOUD_CONNECTOR, "none"));
        requiredServices = util.split(config.getProperty(REQUIRED_SERVICES, ""), ", ");
        optionalServices = util.split(config.getProperty(OPTIONAL_SERVICES, ""), ", ");
        if (!requiredServices.isEmpty()) {
            log.info("Mandatory service dependencies - {}", requiredServices);
        }
        if (!optionalServices.isEmpty()) {
            log.info("Optional services dependencies - {}", optionalServices);
        }
    }
    
    @Override
    public Object handleEvent(Map<String, String> headers, EventEnvelope input, int instance) throws Exception {
        if (input.getRawBody() instanceof Map) {
            AsyncHttpRequest request = new AsyncHttpRequest(input.getRawBody());
            if (GET.equals(request.getMethod())) {
                handleRequestFromHttp(request, headers);
            }
        }
        // for MinimalistHttpHandler, the request will come as an event directly
        var type = headers.get(TYPE);
        if (HEALTH_STATUS.equals(type) && input.getBody() instanceof Boolean status) {
            healthStatus.set(status);
            return true;
        }
        if (LIVENESS_PROBE.equals(type)) {
            if (healthStatus.get()) {
                return EventEnvelope.of().setBody("OK").setHeader(CONTENT_TYPE, "text/plain");
            } else {
                return EventEnvelope.of().setBody("Unhealthy. Please check '/health' endpoint.")
                                        .setStatus(400).setHeader(CONTENT_TYPE, "text/plain");
            }
        }
        if (HEALTH.equals(type)) {
            return handleHealth(headers);
        }
        if (INFO.equals(type) || LIB.equals(type) || ROUTES.equals(type) || ENV.equals(type)) {
            return handleInfo(headers);
        }
        throw new AppException(404, "Resource not found");
    }

    private void handleRequestFromHttp(AsyncHttpRequest request, Map<String, String> headers) {
        var reqHeaders = request.getHeaders();
        // preserve HTTP headers
        if (!reqHeaders.isEmpty()) {
            headers.putAll(reqHeaders);
        }
        // retrieve different information according to target route, therefore avoiding hardcode of URLs
        var myRoute = headers.get(MY_ROUTE);
        if (INFO_ACTUATOR.equals(myRoute)) {
            headers.put(TYPE, INFO);
        }
        if (LIB_ACTUATOR.equals(myRoute)) {
            headers.put(TYPE, LIB);
        }
        if (ROUTES_ACTUATOR_SERVICE.equals(myRoute)) {
            headers.put(TYPE, ROUTES);
        }
        if (ENV_ACTUATOR.equals(myRoute)) {
            headers.put(TYPE, ENV);
        }
        if (HEALTH_ACTUATOR.equals(myRoute) || ACTUATOR_SERVICES.equals(myRoute)) {
            headers.put(TYPE, HEALTH);
        }
        if (LIVENESS_ACTUATOR.equals(myRoute)) {
            headers.put(TYPE, LIVENESS_PROBE);
        }
    }

    private Object handleInfo(Map<String, String> headers) throws ExecutionException, InterruptedException {
        var platform = Platform.getInstance();
        var acceptHeader = headers.getOrDefault(ACCEPT, "?");
        var accept = acceptHeader.startsWith(APPLICATION_XML)? APPLICATION_XML : APPLICATION_JSON;
        var result = new HashMap<String, Object>();
        var app = new HashMap<String, Object>();
        result.put(APP, app);
        app.put(NAME, platform.getName());
        app.put(VERSION, util.getVersion());
        app.put(DESCRIPTION, appDescription);
        var appId = platform.getAppId();
        if (appId != null) {
            app.put(INSTANCE, appId);
        }
        switch (headers.get(TYPE)) {
            case ROUTES -> handleInfoRoute(result);
            case LIB -> result.put(LIBRARY, util.getLibraryList());
            case ENV -> result.put(ENV, getEnv());
            case null, default -> {
                // java VM information
                var jvm = new HashMap<String, Object>();
                result.put(JAVA, jvm);
                jvm.put(VERSION, System.getProperty(JAVA_VERSION));
                // memory usage
                var runtime = Runtime.getRuntime();
                var number = NumberFormat.getInstance();
                var maxMemory = runtime.maxMemory();
                var allocatedMemory = runtime.totalMemory();
                var freeMemory = runtime.freeMemory();
                var memory = new HashMap<String, Object>();
                result.put(MEMORY, memory);
                memory.put(MAX, number.format(maxMemory));
                memory.put(FREE, number.format(freeMemory));
                memory.put(USED, number.format(allocatedMemory - freeMemory));
                /*
                 * check streams resources if any
                 */
                result.put(STREAMS, ObjectStreamIO.getStreamCount());
                var more = getAdditionalInfo();
                if (more != null) {
                    result.put(MORE, more);
                }
                result.put(ORIGIN, platform.getOrigin());
                result.put(PERSONALITY, ServerPersonality.getInstance().getType().name());
                var time = new HashMap<String, Object>();
                var now = new Date();
                time.put(START, util.getLocalTimestamp(platform.getStartTime()));
                time.put(CURRENT, util.getLocalTimestamp(now.getTime()));
                result.put(TIME, time);
                result.put(UP_TIME, util.elapsedTime(now.getTime() - platform.getStartTime()));
            }
        }
        return new EventEnvelope().setHeader(CONTENT_TYPE, accept).setBody(result);
    }

    private void handleInfoRoute(Map<String, Object> result) throws ExecutionException, InterruptedException {
        var po = EventEmitter.getInstance();
        // network routing table is not available in presence monitor
        if (!isServiceMonitor) {
            var networkRoutes = getRoutingTable();
            if (!networkRoutes.isEmpty()) {
                result.put(NETWORK, networkRoutes);
            }
        }
        result.put(ROUTING, getLocalRouting());
        var journaledRoutes = po.getJournaledRoutes();
        if (journaledRoutes.size() > 1) {
            journaledRoutes.sort(Comparator.naturalOrder());
        }
        if (!journaledRoutes.isEmpty()) {
            result.put(JOURNAL, journaledRoutes);
        }
        var substitutions = po.getRouteSubstitutionList();
        if (!substitutions.isEmpty()) {
            result.put(ROUTE_SUBSTITUTION, substitutions);
        }
    }

    private Object getAdditionalInfo() throws ExecutionException, InterruptedException {
        if (Platform.getInstance().hasRoute(ADDITIONAL_INFO)) {
            var po = EventEmitter.getInstance();
            var req = new EventEnvelope().setTo(ADDITIONAL_INFO).setHeader(TYPE, QUERY);
            var res = po.eRequest(req, 5000).get();
            return res.getBody();
        } else {
            return null;
        }
    }

    private Object getEnv() {
        var result = new HashMap<String, Object>();
        var reader = AppConfigReader.getInstance();
        var envVars = util.split(reader.getProperty(SHOW_ENV, ""), ", ");
        var properties = util.split(reader.getProperty(SHOW_PROPERTIES, ""), ", ");
        var eMap = new HashMap<String, Object>();
        if (!envVars.isEmpty()) {
            for (String key:  envVars) {
                var v = System.getenv(key);
                eMap.put(key, v == null? "" : v);
            }
        }
        result.put(SYSTEM_ENV, eMap);
        var pMap = new HashMap<String, Object>();
        if (!properties.isEmpty()) {
            for (String key: properties) {
                var v = reader.getProperty(key);
                pMap.put(key, v == null? "" : v);
            }
        }
        result.put(APP_PROPS, pMap);
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getRoutingTable() throws ExecutionException, InterruptedException {
        var platform = Platform.getInstance();
        var po = EventEmitter.getInstance();
        if (hasCloudConnector && (platform.hasRoute(ServiceDiscovery.SERVICE_QUERY) ||
                                  platform.hasRoute(CLOUD_CONNECTOR))) {
            var req = new EventEnvelope().setTo(ServiceDiscovery.SERVICE_QUERY)
                        .setHeader(TYPE, DOWNLOAD).setHeader(ORIGIN, platform.getOrigin());
            var res = po.eRequest(req, 5000).get();
            if (res.getRawBody() instanceof Map) {
                return (Map<String, Object>) res.getRawBody();
            }
        }
        return Collections.emptyMap();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getLocalRouting() {
        // the routing table changes infrequently - cache the rendered view briefly
        // to skip repeated computation under actuator polling
        Object cached = localRoutingCache.get(LOCAL_ROUTING);
        if (cached instanceof Map) {
            return (Map<String, Object>) cached;
        }
        var publicRoutes = new HashMap<String, Integer>();
        var privateRoutes = new HashMap<String, Integer>();
        var map = Platform.getInstance().getLocalRoutingTable();
        for (var entry: map.entrySet()) {
            var service = entry.getValue();
            if (service.isPrivate()) {
                privateRoutes.put(entry.getKey(), service.getConcurrency());
            } else {
                publicRoutes.put(entry.getKey(), service.getConcurrency());
            }
        }
        var result = new HashMap<String, Object>();
        result.put("public", compressRouteFamilies(publicRoutes));
        result.put("private", compressRouteFamilies(privateRoutes));
        localRoutingCache.put(LOCAL_ROUTING, result);
        return result;
    }

    /**
     * Render pool-style route families compactly. Routes that differ only by a trailing
     * numeric suffix (e.g. async.http.response.stream.0 ... async.http.response.stream.499)
     * collapse into one display entry ("async.http.response.stream.0 - 499") when the
     * numbering is contiguous and every member has the same concurrency. Irregular
     * families and singletons render individually. This is display-only - the underlying
     * routing table is unchanged.
     *
     * @param routes route name to concurrency
     * @return display map with route families compressed
     */
    private Map<String, Object> compressRouteFamilies(Map<String, Integer> routes) {
        var result = new HashMap<String, Object>();
        var families = new HashMap<String, TreeMap<Integer, Integer>>();
        for (var entry : routes.entrySet()) {
            String route = entry.getKey();
            int dot = route.lastIndexOf('.');
            String suffix = dot > 0 ? route.substring(dot + 1) : "";
            // canonical digits only (no leading zeros) so individual names are preserved exactly
            if (!suffix.isEmpty() && suffix.length() < 10 &&
                    suffix.chars().allMatch(Character::isDigit) &&
                    suffix.equals(String.valueOf(util.str2int(suffix)))) {
                families.computeIfAbsent(route.substring(0, dot + 1), k -> new TreeMap<>())
                        .put(util.str2int(suffix), entry.getValue());
            } else {
                result.put(route, entry.getValue());
            }
        }
        for (var family : families.entrySet()) {
            var members = family.getValue();
            int min = members.firstKey();
            int max = members.lastKey();
            boolean uniform = new HashSet<>(members.values()).size() == 1;
            if (members.size() > 1 && uniform && members.size() == max - min + 1) {
                result.put(family.getKey() + min + " - " + max, members.firstEntry().getValue());
            } else {
                for (var member : members.entrySet()) {
                    result.put(family.getKey() + member.getKey(), member.getValue());
                }
            }
        }
        return result;
    }
    
    private Object handleHealth(Map<String, String> headers) throws ExecutionException, InterruptedException {
        var platform = Platform.getInstance();
        var po = EventEmitter.getInstance();
        var up = true;
        var result = new HashMap<String, Object>();
        var dependency = new ArrayList<Map<String, Object>>();
        checkServices(dependency, optionalServices, false);
        if (!checkServices(dependency, requiredServices, true)) {
            up = false;
        }
        // save the current health status
        po.send(ACTUATOR_SERVICES, up, new Kv(TYPE, HEALTH_STATUS));
        // checkServices will update the "dependency" service list
        result.put(DEPENDENCY, dependency);
        if (dependency.isEmpty()) {
            result.put(MESSAGE, "Did you forget to define mandatory.health.dependencies or optional.health.dependencies");
        }
        result.put(STATUS, up? "UP" : "DOWN");
        result.put(ORIGIN, platform.getOrigin());
        result.put(NAME, platform.getName());
        var response = new EventEnvelope().setHeader(CONTENT_TYPE, APPLICATION_JSON)
                                .setBody(result).setStatus(up? 200 : 400);
        var accept = headers.getOrDefault(ACCEPT, "?");
        if (accept.startsWith(APPLICATION_XML)) {
            response.setHeader(CONTENT_TYPE, APPLICATION_XML);
        } else {
            response.setHeader(CONTENT_TYPE, APPLICATION_JSON);
        }
        return response;
    }

    private boolean checkServices(List<Map<String, Object>> dependency, List<String> services, boolean required)
                                    throws ExecutionException, InterruptedException {
        var up = true;
        for (String route: services) {
            var m = new HashMap<String, Object>();
            m.put(ROUTE, route);
            m.put(REQUIRED, required);
            dependency.add(m);
            try {
                if (isServiceUnhealthy(route, m)) {
                    up = false;
                }
            } catch (IllegalArgumentException e) {
                up = false;
                if (e.getMessage().contains(NOT_FOUND)) {
                    m.put(STATUS_CODE, 404);
                    m.put(MESSAGE, PLEASE_CHECK + e.getMessage());
                } else {
                    m.put(STATUS_CODE, 500);
                    m.put(MESSAGE, e.getMessage());
                }
            }
        }
        return up;
    }

    @SuppressWarnings("unchecked")
    private boolean isServiceUnhealthy(String route, Map<String, Object> map)
                                        throws ExecutionException, InterruptedException {
        var po = EventEmitter.getInstance();
        var key = INFO_PREFIX + route;
        if (!cache.exists(key)) {
            var req = new EventEnvelope().setTo(route).setHeader(TYPE, INFO);
            var res = po.eRequest(req, 3000).get();
            if (res.getBody() instanceof Map) {
                cache.put(key, res.getBody());
            }
        }
        var info = cache.get(key);
        if (info instanceof Map) {
            map.putAll((Map<String, Object>) info);
        }
        var req = new EventEnvelope().setTo(route).setHeader(TYPE, HEALTH);
        var res = po.eRequest(req, 10000).get();
        map.put(STATUS_CODE, res.getStatus());
        // only accept text or Map
        if (res.getRawBody() instanceof String || res.getRawBody() instanceof Map) {
            map.put(MESSAGE, res.getRawBody());
        }
        return res.getStatus() != 200;
    }
}
