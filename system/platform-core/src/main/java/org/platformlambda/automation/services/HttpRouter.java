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

package org.platformlambda.automation.services;

import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import org.platformlambda.automation.config.RoutingEntry;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.automation.models.*;
import org.platformlambda.automation.util.CustomContentTypeResolver;
import org.platformlambda.automation.util.MimeTypeResolver;
import org.platformlambda.automation.util.SimpleHttpUtility;
import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.annotations.ZeroTracing;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.spi.InvocationObservers;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.serializers.SimpleXmlParser;
import org.platformlambda.core.services.Telemetry;
import org.platformlambda.core.models.TraceInfo;
import org.platformlambda.core.system.*;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.CryptoApi;
import org.platformlambda.core.util.Utility;
import org.platformlambda.core.util.W3cTrace;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * This is reserved for system use.
 * DO NOT use this directly in your application code.
 */
public class HttpRouter {
    private static final Logger log = LoggerFactory.getLogger(HttpRouter.class);
    private static final ReentrantLock SAFETY = new ReentrantLock();
    private static final AtomicBoolean LOADED = new AtomicBoolean(false);
    private static final CustomContentTypeResolver resolver = CustomContentTypeResolver.getInstance();
    private static final CryptoApi crypto = new CryptoApi();
    private static final SimpleXmlParser xmlReader = new SimpleXmlParser();
    private static final Utility util = Utility.getInstance();
    private static final SimpleHttpUtility httpUtil = SimpleHttpUtility.getInstance();
    private static final String HTTP_REQUEST = "http.request";
    private static final String AUTH_HANDLER = "http.auth.handler";
    private static final String CONTENT_TYPE = "Content-Type";
    private static final String CONTENT_LEN = "Content-Length";
    private static final String X_NO_STREAM = "x-small-payload-as-bytes";
    private static final String X_TTL = "x-ttl";
    private static final String APPLICATION_FORM_URLENCODED = "application/x-www-form-urlencoded";
    private static final String MULTIPART_FORM_DATA = "multipart/form-data";
    private static final String APPLICATION_JSON = "application/json";
    private static final String APPLICATION_XML = "application/xml";
    private static final String APPLICATION_OCTET_STREAM = "application/octet-stream";
    private static final String X_RAW_XML = "x-raw-xml";
    private static final String TEXT_HTML = "text/html";
    private static final String TEXT_PLAIN = "text/plain";
    private static final String PROTOCOL = "x-forwarded-proto";
    private static final String HTTPS = "https";
    private static final String COOKIE = "cookie";
    private static final String OPTIONS = "OPTIONS";
    private static final String GET = "GET";
    private static final String PUT = "PUT";
    private static final String POST = "POST";
    private static final String PATCH = "PATCH";
    private static final String INDEX_HTML = "index.html";
    private static final String HTML_EXT = ".html";
    private static final String CLASSPATH = "classpath:";
    private static final String FILEPATH = "file:";
    private static final String ETAG = "ETag";
    private static final String IF_NONE_MATCH = "If-None-Match";
    private static final int BUFFER_SIZE = 4 * 1024;
    private static final long FILTER_TIMEOUT = 10000;
    private static final byte[] NOTHING = new byte[0];
    private static final String SIGNATURE = "/" + util.getUuid();
    private static final File SIGNATURE_FOLDER = new File(SIGNATURE);
    private static final Path SIGNATURE_FOLDER_PATH = SIGNATURE_FOLDER.toPath();
    // requestId -> context
    private static final ConcurrentMap<String, AsyncContextHolder> contexts = new ConcurrentHashMap<>();
    // Configurable HTTP trace-id header recognized/emitted alongside W3C "traceparent"; default X-Trace-Id.
    private static final String DEFAULT_TRACE_ID_HEADER = "X-Trace-Id";
    private static String traceIdHeader = DEFAULT_TRACE_ID_HEADER;
    // Configurable HTTP correlation-id header (enterprise-specific); default X-Correlation-Id.
    private static String businessCorrelationIdHeader;
    // Configurable traceparent header name (http.traceparent.header): an escape hatch for an
    // intermediary (e.g. an API gateway) that strips the standard W3C "traceparent" header. When
    // customized, the same W3C-format value travels under BOTH names on outbound calls, and inbound
    // resolution reads the custom name first with the standard header as fallback. Read at class-load
    // so a client-only application (no rest-automation server) resolves the same name.
    private static String traceparentHeader = AppConfigReader.getInstance()
            .getProperty("http.traceparent.header", W3cTrace.TRACEPARENT);
    // Read-only reserved header exposing the business correlation-id to the target function.
    // Package-private so the HttpAuth handler (same package) can stamp it on the post-auth forward.
    static final String MY_CORRELATION_ID = "my_correlation_id";
    private static String staticFolder;
    private static String resourceFolder;

    public HttpRouter() {
        initialize();
    }

    public static void initialize() {
        SAFETY.lock();
        try {
            if (!LOADED.get()) {
                LOADED.set(true);
                Platform platform = Platform.getInstance();
                AppConfigReader config = AppConfigReader.getInstance();
                businessCorrelationIdHeader = config.getProperty("http.correlation.id.header", "X-Correlation-Id");
                log.info("Correlation-id HTTP header is '{}'", businessCorrelationIdHeader);
                traceIdHeader = config.getProperty("http.trace.id.header", DEFAULT_TRACE_ID_HEADER);
                log.info("Trace-id HTTP header is '{}'", traceIdHeader);
                traceparentHeader = config.getProperty("http.traceparent.header", W3cTrace.TRACEPARENT);
                log.info("Traceparent HTTP header is '{}'", traceparentHeader);
                String folder = config.getProperty("spring.web.resources.static-locations",
                        config.getProperty("static.html.folder", "classpath:/public"));
                if (folder.endsWith("/")) {
                    folder = folder.substring(0, folder.length()-1);
                }
                if (folder.startsWith(CLASSPATH)) {
                    resourceFolder = folder.substring(CLASSPATH.length());
                } else if (folder.startsWith(FILEPATH)) {
                    staticFolder = folder.substring(FILEPATH.length());
                } else if (folder.startsWith("/")) {
                    staticFolder = folder;
                } else {
                    log.warn("Static content folder must start with {} or {}", CLASSPATH, FILEPATH);
                }
                // initialize mime-type and custom content-type resolvers
                MimeTypeResolver.getInstance().init();
                CustomContentTypeResolver.getInstance().init();
                // register authentication handler
                platform.registerPrivate(AUTH_HANDLER, new HttpAuth(), 200);
            }
        } finally {
            SAFETY.unlock();
        }
    }


    /**
     * The configured HTTP correlation-id header name (default X-Correlation-Id). Used by AsyncHttpClient
     * to propagate the business correlation-id to a downstream HTTP service.
     *
     * @return the correlation-id header name
     */
    public static String getCorrelationIdHeader() {
        return businessCorrelationIdHeader;
    }

    /**
     * The trace-id header name (default X-Trace-Id, configurable via http.trace.id.header). Used by
     * AsyncHttpClient to propagate the current trace-id to downstream HTTP calls.
     *
     * @return the trace-id header name
     */
    public static String getTraceIdHeader() {
        return traceIdHeader;
    }

    /**
     * The traceparent header name (default "traceparent", configurable via http.traceparent.header).
     * When customized, outbound HTTP calls stamp the W3C trace context under this name in addition
     * to the standard header, so the context survives an intermediary that strips "traceparent".
     *
     * @return the traceparent header name
     */
    public static String getTraceparentHeader() {
        return traceparentHeader;
    }

    public ConcurrentMap<String, AsyncContextHolder> getContexts() {
        return contexts;
    }

    static String getReplyRoute(String requestId) {
        // a streaming endpoint replies through the dedicated single-instance lane checked
        // out for this request, so segment order is guaranteed end-to-end while different
        // requests stream concurrently through their own lanes
        AsyncContextHolder holder = contexts.get(requestId);
        String lane = holder != null ? holder.streamLane.get() : null;
        return (lane != null ? lane : AsyncHttpClient.ASYNC_HTTP_RESPONSE)
                + "@" + Platform.getInstance().getOrigin();
    }

    public static void closeContext(String requestId) {
        closeContext(requestId, 0, null);
    }

    /**
     * Start the deadline of a request context that has just been opened. The request is ended
     * with a 408 when it has been idle for its timeout - the endpoint's, or the idle allowance
     * of a stream - by a timer of its own, so the answer comes at the timeout.
     *
     * @param requestId the context id
     * @param holder the context
     */
    public static void watchContext(String requestId, AsyncContextHolder holder) {
        holder.watch(idle -> expireContext(requestId, holder, idle));
    }

    private static void expireContext(String requestId, AsyncContextHolder holder, long idle) {
        if (contexts.get(requestId) != holder) {
            return;
        }
        log.warn("Async HTTP Context {} timeout for {} ms", requestId, idle);
        String message = "Timeout for " + (holder.timeout.get() / 1000) + " seconds";
        String lane = holder.streamLane.get();
        if (holder.eventStream != null && lane != null) {
            // a streaming response times out in-band through the SAME ordered
            // lane as its segments, so the timeout cannot overtake them -
            // the body is the exception contract's {status, message} shape
            try {
                EventEmitter.getInstance().send(new EventEnvelope()
                        .setTo(lane)
                        .setCorrelationId(requestId).setStatus(408)
                        .setHeader(EventStreamWriter.X_EVENT_STREAM, EventStreamWriter.EXCEPTION)
                        .setBody(Map.of("type", "error", "status", 408, "message", message)));
            } catch (IllegalArgumentException e) {
                log.error("Unable to time out event stream {} - {}", requestId, e.getMessage());
            }
        } else {
            httpUtil.sendError(requestId, holder.request, 408, message);
        }
    }

    /**
     * Close a request context: release its reply lane and, for a traced endpoint, emit the
     * edge's round-trip trace record - the span that covers the whole HTTP request, from
     * receipt to the completed response.
     *
     * @param requestId the context id
     * @param status the response status when the caller knows it before writing the response
     *               (an edge error or timeout), or 0 to read it from the response
     * @param error the error message for a failed request, if any
     */
    public static void closeContext(String requestId, int status, String error) {
        AsyncContextHolder holder = contexts.remove(requestId);
        if (holder != null) {
            holder.unwatch();
            // the atomic claim in the holder guarantees the lane is released exactly once,
            // even against a concurrent dynamic lane binding (bindEnvelopeStream)
            String lane = holder.claimLaneRelease();
            if (lane != null) {
                EventStreamRenderer.releaseLane(lane);
            }
            if (status >= 400) {
                holder.markError(status, error);
            }
            recordRoundTrip(holder, status);
        }
    }

    /**
     * The status a round-trip record reports: a failure marked on the context wins (an in-band
     * stream failure, an edge error), then the status the caller is about to write, else the
     * status the response already carries.
     *
     * @param holder the closed request context
     * @param status the caller-supplied status, or 0
     * @return the HTTP-style status of the round trip
     */
    private static int roundTripStatus(AsyncContextHolder holder, int status) {
        int marked = holder.errorStatus.get();
        if (marked > 0) {
            return marked;
        }
        return status > 0 ? status : holder.request.response().getStatusCode();
    }

    /**
     * Emit the round-trip trace record of a traced request. Its service name is the edge
     * itself, "http.request", which is the same marker the first function carries as "from".
     * So a trace's root span covers the whole request rather than the first function's own
     * execution, and OpenTelemetry forwarders map this record (and only this record) to a
     * SERVER span. An in-band stream failure keeps the committed HTTP status on the wire but
     * reports its own status here.
     *
     * @param holder the closed request context
     * @param status the caller-supplied status, or 0
     */
    private static void recordRoundTrip(AsyncContextHolder holder, int status) {
        String traceId = holder.traceId.get();
        String spanId = holder.spanId.get();
        if (traceId == null || spanId == null) {
            return;
        }
        EventEmitter po = EventEmitter.getInstance();
        if (!po.exists(Telemetry.DISTRIBUTED_TRACING)) {
            return;
        }
        int finalStatus = roundTripStatus(holder, status);
        Map<String, Object> metrics = new HashMap<>();
        metrics.put("origin", Platform.getInstance().getOrigin());
        metrics.put("id", traceId);
        metrics.put("service", HTTP_REQUEST);
        metrics.put("path", holder.tracePath.get());
        metrics.put("start", util.date2str(new Date(holder.startTime)));
        metrics.put("exec_time", holder.elapsedMs());
        metrics.put("status", finalStatus);
        if (finalStatus >= 400) {
            metrics.put("success", false);
            String error = holder.error.get();
            metrics.put("exception", error == null ? "status=" + finalStatus : error);
        } else {
            metrics.put("success", true);
        }
        metrics.put("span_id", spanId);
        String parentSpanId = holder.parentSpanId.get();
        if (parentSpanId != null) {
            metrics.put("parent_span_id", parentSpanId);
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put("trace", metrics);
        payload.put("annotations", new HashMap<>());
        try {
            po.send(new EventEnvelope().setTo(Telemetry.DISTRIBUTED_TRACING).setBody(payload));
        } catch (IllegalArgumentException e) {
            log.error("Unable to send to {}", Telemetry.DISTRIBUTED_TRACING, e);
        }
    }

    /**
     * Bind an envelope-mode event stream to a live request context - the Event-over-HTTP
     * streaming relay ("/api/event" with a caller that accepts text/event-stream).
     * Reuses the reply lane already checked out when the endpoint is stream-enabled,
     * otherwise checks out a lane dynamically so plain RPC traffic never consumes one.
     *
     * @param requestId the edge request correlation id
     * @param format the requester's envelope serialization format for the wire frames
     * @param timeoutMs idle allowance between stream events
     * @return the reply lane's route name, or null when the context is gone or the pool is exhausted
     */
    public static String bindEnvelopeStream(String requestId, EventEnvelope.Format format, long timeoutMs) {
        AsyncContextHolder holder = contexts.get(requestId);
        if (holder == null) {
            return null;
        }
        if (holder.streamLane.get() == null) {
            String lane = EventStreamRenderer.checkoutLane();
            if (lane == null) {
                return null;
            }
            holder.streamLane.set(lane);
        }
        holder.envelopeStreamFormat.set(format);
        holder.setTimeout(timeoutMs);
        if (!contexts.containsKey(requestId)) {
            // the context closed while binding - undo through the atomic claim
            String lane = holder.claimLaneRelease();
            if (lane != null) {
                EventStreamRenderer.releaseLane(lane);
            }
            return null;
        }
        return holder.streamLane.get();
    }

    /**
     * @param requestId the edge request correlation id
     * @return true when the request context is still open
     */
    public static boolean hasContext(String requestId) {
        return requestId != null && contexts.containsKey(requestId);
    }

    public void handleEvent(AssignedRoute route, String requestId, int status, String error) {
        AsyncContextHolder holder = contexts.get(requestId);
        if (holder != null) {
            HttpServerRequest request = holder.request;
            String uri = util.getDecodedUri(request.path());
            HttpServerResponse response = request.response();
            if (error != null) {
                if (!(GET.equals(request.method().name()) && status == 404 &&
                        handleNotFound(requestId, uri, request, response))) {
                    httpUtil.sendError(requestId, request, status, error);
                }
            } else {
                try {
                    routeRequest(requestId, route, holder);
                } catch (AppException e) {
                    httpUtil.sendError(requestId, request, e.getStatus(), e.getMessage());
                }
            }
        }
    }

    private boolean handleNotFound(String requestId, String uri, HttpServerRequest request, HttpServerResponse response) {
        EtagFile file = getStaticFile(uri);
        if (file != null) {
            RoutingEntry restConfig = RoutingEntry.getInstance();
            boolean noCache = matchedElement(restConfig.getNoCachePages(), uri);
            SimpleHttpFilter filter = restConfig.getRequestFilter();
            if (filter != null && needFilter(filter, uri) &&
                    handleFilter(requestId, filter, uri, file, noCache, request, response)) {
                return true;
            }
            sendStaticFile(requestId, file, noCache, request, response);
            return true;
        }
        return false;
    }

    @SuppressWarnings("rawtypes")
    private boolean handleFilter(String requestId, SimpleHttpFilter filter, String uri, EtagFile file, boolean noCache,
                                 HttpServerRequest request, HttpServerResponse response) {
        EventEmitter po = EventEmitter.getInstance();
        if (po.exists(filter.service)) {
            try {
                var event = new EventEnvelope()
                        .setTo(filter.service).setBody(createHttpRequest(request, uri));
                po.asyncRequest(event, FILTER_TIMEOUT, false)
                        .onSuccess(filtered -> {
                            // this allows the filter to set HTTP response headers
                            Map<String, String> headers = filtered.getHeaders();
                            headers.forEach(response::putHeader);
                            // this allows the filter to send redirect-url or throw exception
                            if (filtered.getStatus() == 200) {
                                sendStaticFile(requestId, file, noCache, request, response);
                            } else {
                                response.setStatusCode(filtered.getStatus());
                                Object body = filtered.getRawBody();
                                final byte[] content = switch (body) {
                                    case null -> NOTHING;
                                    case String s -> util.getUTF(s);
                                    case byte[] bytes -> bytes;
                                    case Map m -> SimpleMapper.getInstance().getMapper().writeValueAsBytes(m);
                                    default -> util.getUTF(String.valueOf(body));
                                };
                                if (content.length > 0) {
                                    response.write(Buffer.buffer(content));
                                }
                                closeContext(requestId);
                                response.end();
                            }
                        });
                return true;
            } catch (IllegalArgumentException e) {
                log.error("Unable to filter static content HTTP-GET {} - {}",
                        filter.service, e.getMessage());
            }
        } else {
            log.warn("Static content filter {} ignored because it does not exist", filter.service);
        }
        return false;
    }

    private boolean needFilter(SimpleHttpFilter filter, String path) {
        boolean pathFound = matchedElement(filter.pathList, path);
        boolean exclusionFound = matchedElement(filter.exclusionList, path);
        return pathFound && !exclusionFound;
    }

    private boolean matchedElement(List<String> elements, String path) {
        for (String p: elements) {
            if (p.endsWith("*")) {
                if (path.startsWith(p.substring(0, p.length()-1))) {
                    return true;
                }
            } else if (p.startsWith("*")) {
                if (path.endsWith(p.substring(1))) {
                    return true;
                }
            } else {
                if (path.equals(p)) {
                    return true;
                }
            }
        }
        return false;
    }

    private AsyncHttpRequest createHttpRequest(HttpServerRequest request, String path) {
        AsyncHttpRequest req = new AsyncHttpRequest();
        String queryString = request.query();
        if (queryString != null) {
            req.setQueryString(queryString);
        }
        req.setUrl(path);
        req.setMethod(request.method().name());
        req.setSecure(HTTPS.equals(request.getHeader(PROTOCOL)));
        MultiMap params = request.params();
        for (String key: params.names()) {
            List<String> values = params.getAll(key);
            if (values.size() == 1) {
                req.setQueryParameter(key, values.getFirst());
            }
            if (values.size() > 1) {
                req.setQueryParameter(key, values);
            }
        }
        boolean hasCookies = false;
        MultiMap headerMap = request.headers();
        for (String key: headerMap.names()) {
            String value = headerMap.get(key);
            if (COOKIE.equalsIgnoreCase(key)) {
                hasCookies = true;
            } else {
                req.setHeader(key, value);
            }
        }
        if (hasCookies) {
            setCookies(request, req);
        }
        return req.setRemoteIp(request.remoteAddress().hostAddress());
    }

    private void setCookies(HttpServerRequest request, AsyncHttpRequest req) {
        Set<Cookie> cookies = request.cookies();
        for (Cookie c : cookies) {
            // the line names the cookie and the kind of fault, and never repeats the cookie's value
            String fault = AsyncHttpRequest.cookieFault(c.getName(), c.getValue());
            if (fault == null) {
                req.setCookie(c.getName(), c.getValue());
            } else {
                log.warn("Invalid cookie {} ignored during filtering - {}", c.getName(), fault);
            }
        }
    }

    private void sendStaticFile(String requestId, EtagFile file, boolean noCache,
                                HttpServerRequest request, HttpServerResponse response) {
        response.putHeader(CONTENT_TYPE, getFileContentType(file.getName()));
        if (noCache) {
            response.putHeader("Cache-Control", "no-cache, no-store");
            response.putHeader("Pragma", "no-cache");
            response.putHeader("Expires", "Thu, 01 Jan 1970 00:00:00 GMT");
            response.putHeader(CONTENT_LEN, String.valueOf(file.content.length));
            response.write(Buffer.buffer(file.content));
        } else {
            String ifNoneMatch = request.getHeader(IF_NONE_MATCH);
            if (file.sameTag(ifNoneMatch)) {
                response.setStatusCode(304);
                response.putHeader(CONTENT_LEN, "0");
            } else {
                response.putHeader(ETAG, file.eTag);
                response.putHeader(CONTENT_LEN, String.valueOf(file.content.length));
                response.write(Buffer.buffer(file.content));
            }
        }
        closeContext(requestId);
        response.end();
    }

    /**
     * This is a very primitive way to resolve content-type for proper loading of
     * HTML, CSS and JavaScript contents by a browser.
     * <p>
     * It is not intended to be a comprehensive MIME type resolver.
     *
     * @param filename from the URI path
     * @return content type
     */
    private String getFileContentType(String filename) {
        if (filename.contains(".") && !filename.endsWith(".")) {
            String ext = filename.substring(filename.lastIndexOf('.')+1).toLowerCase();
            String contentType = MimeTypeResolver.getInstance().getMimeType(ext);
            if (contentType != null) {
                return contentType;
            }
        }
        return APPLICATION_OCTET_STREAM;
    }

    /**
     * Retrieve a static file from HTML resource folder
     * <p>
     * Since the incoming HTTP request is protected by the util.getDecodedUri(path) method,
     * the additional "path traversal" guarantees that it can catch such an attack even when
     * the gatekeeper logic misses it.
     *
     * @param uriPath relative to HTML folder
     * @return file in eTag format
     */
    private EtagFile getStaticFile(String uriPath) {
        // trim trailing white space because the normalize() function does not allow that in Windows OS
        List<String> parts = util.split(uriPath.trim(), "/\\");
        StringBuilder sb = new StringBuilder();
        if (parts.isEmpty()) {
            sb.append('/');
        } else {
            for (String p : parts) {
                sb.append('/');
                sb.append(p);
            }
        }
        String normalized = sb.toString();
        final Path tp;
        try {
            tp = new File(SIGNATURE_FOLDER, normalized).toPath().normalize();
        } catch(InvalidPathException e) {
            return null;
        }
        if (!tp.startsWith(SIGNATURE_FOLDER_PATH)) {
            log.error("Reject path traversal attack - {}", uriPath);
            return null;
        }
        // convert Windows path to regular Unix path
        String relativePath = tp.toString().substring(SIGNATURE.length()).replace("\\", "/");
        // assume ".html" if filename does not have a file extension
        String filename = parts.isEmpty()? INDEX_HTML : parts.getLast();
        if (normalized.endsWith("/")) {
            relativePath += INDEX_HTML;
            filename = INDEX_HTML;
        } else if (!filename.contains(".")) {
            relativePath += HTML_EXT;
            filename += HTML_EXT;
        }
        EtagFile result = null;
        if (resourceFolder != null) {
            result = getResourceFile(relativePath);
        }
        if (staticFolder != null) {
            result = getLocalFile(relativePath);
        }
        if (result != null) {
            result.setName(filename);
        }
        return result;
    }

    private EtagFile getResourceFile(String relativePath) {
        String resPath = resourceFolder + (relativePath.startsWith("/")? relativePath : "/%s".formatted(relativePath));
        InputStream in = this.getClass().getResourceAsStream(resPath);
        if (in != null) {
            byte[] b = util.stream2bytes(in);
            return new EtagFile(util.bytes2hex(crypto.getSHA256(b)), b);
        }
        return null;
    }

    private EtagFile getLocalFile(String relativePath) {
        File f = new File(staticFolder, relativePath);
        if (f.exists() && !f.isDirectory()) {
            byte[] b = util.file2bytes(f);
            return new EtagFile(util.bytes2hex(crypto.getSHA256(b)), b);
        }
        return null;
    }

    private void routeRequest(String requestId, AssignedRoute route, AsyncContextHolder holder) {
        HttpServerRequest request = holder.request;
        String uri = util.getDecodedUri(request.path());
        String method = request.method().name();
        holder.setUrl(uri).setResHeaderId(route.info.responseTransformId).setMethod(method);
        if (OPTIONS.equals(method)) {
            handleOptionsMethod(requestId, request, route);
            return;
        }
        insertCorsHeaders(request.response(), route);
        // check if target service is available
        EventEmitter po = EventEmitter.getInstance();
        if (!po.exists(route.info.primary)) {
            throw new AppException(503, "Service " + route.info.primary + " not reachable");
        }
        if (route.info.streamResponse) {
            // a streaming endpoint borrows a dedicated ordered reply lane for the lifetime
            // of the request - an empty pool means the system is at full streaming capacity
            String lane = EventStreamRenderer.checkoutLane();
            if (lane == null) {
                throw new AppException(503, "Streaming response pool exhausted");
            }
            holder.streamLane.set(lane);
        }
        String authService = getReachableAuthService(po, request, route);
        AsyncHttpRequest req = prepareHttpRequest(request, route, uri);
        // Ensure the request carries a business correlation-id; generate a fresh one at the edge if absent.
        // This is independent of tracing so a correlation-id is always available to flows and functions.
        // A per-endpoint 'correlation.id.header' in rest.yaml overrides the global name (impedance
        // matching for an upstream that uses its own header convention).
        String cidHeaderName = route.info.correlationIdHeader != null
                ? route.info.correlationIdHeader : businessCorrelationIdHeader;
        String businessCorrelationId = req.getHeader(cidHeaderName);
        final boolean generatedCid = businessCorrelationId == null;
        if (generatedCid) {
            businessCorrelationId = util.getUuid();
            req.setHeader(cidHeaderName, businessCorrelationId);
        }
        TraceContext trace = resolveTraceContext(request, route, req, uri,
                                                 cidHeaderName, generatedCid, businessCorrelationId);
        // remember the resolved correlation-id so the response writer echoes it back to the caller
        holder.setCorrelation(cidHeaderName, trace.businessCorrelationId());
        final HttpRequestEvent requestEvent = new HttpRequestEvent(requestId, route, authService,
                                                                    trace.traceId(), trace.tracePath());
        // the edge's round-trip span: minted at receipt, closed when the response completes
        // (closeContext), with the inbound traceparent's span as ITS parent - so the first
        // function parents onto the edge and the whole request is one span tree
        String edgeSpan = null;
        if (trace.traceId() != null) {
            edgeSpan = TraceInfo.newSpanId();
            holder.setTrace(trace.traceId(), trace.tracePath(), edgeSpan, trace.parentSpanId());
        }
        requestEvent.setParentSpanId(edgeSpan);
        requestEvent.setBusinessCorrelationId(trace.businessCorrelationId());
        // load HTTP body
        if (POST.equals(method) || PUT.equals(method) || PATCH.equals(method)) {
            handlePayload(request, route, requestEvent, req);
        } else {
            sendRequestToService(request, requestEvent.setHttpRequest(req));
        }
    }

    /**
     * Resolve the optional authentication service for the endpoint and verify it is reachable.
     *
     * @param po event emitter for service discovery
     * @param request HTTP
     * @param route the assigned route
     * @return the authentication service route, or null when the endpoint has none configured
     */
    private String getReachableAuthService(EventEmitter po, HttpServerRequest request, AssignedRoute route) {
        if (route.info.defaultAuthService == null) {
            return null;
        }
        String authService = getAuthService(request, route);
        if (!po.exists(authService)) {
            throw new AppException(503, "Service " + authService + " not reachable");
        }
        return authService;
    }

    /**
     * Distributed trace context resolved at ingress, together with the effective business
     * correlation-id (which the legacy conflation rule below may align with the trace id).
     */
    private record TraceContext(String traceId, String tracePath, String parentSpanId,
                                String businessCorrelationId) { }

    /**
     * The trace path of an inbound request: the method, a space and the URI path.
     * <p>
     * The query string is left out, and so is a fragment where a client sends one: the path is cut
     * at a '#' of the request line. A '#' that was percent-encoded is part of the path and stays.
     * The request itself is not changed, so a function reads its query parameters as before.
     *
     * @param request HTTP
     * @param uri decoded request URI
     * @return the trace path
     */
    private String tracePathOf(HttpServerRequest request, String uri) {
        String rawPath = request.path();
        int hash = rawPath == null? -1 : rawPath.indexOf('#');
        String path = hash == -1? uri : util.getDecodedUri(rawPath.substring(0, hash));
        return request.method().name() + " " + path;
    }

    /**
     * Resolve the trace context for a traced endpoint: effective trace id (an inbound W3C
     * "traceparent" wins and contributes the caller's span as our parent), the trace path,
     * and the effective business correlation-id.
     * <p>
     * Legacy conflation config: when the trace-id and correlation-id share ONE header name
     * (e.g. http.trace.id.header=X-Correlation-Id for a gateway that only passes that header),
     * an absent shared header must yield ONE id, not two - otherwise the generated traceparent
     * and the shared header would carry different ids on the outbound hop. The trace id (which
     * also honors an inbound traceparent) is authoritative; the correlation-id adopts it.
     *
     * @param request HTTP
     * @param route the assigned route
     * @param req the prepared AsyncHttpRequest to be forwarded to the target service
     * @param uri decoded request URI
     * @param cidHeaderName the effective correlation-id header name
     * @param generatedCid true when the correlation-id was generated at the edge (header absent)
     * @param businessCorrelationId the correlation-id resolved so far
     * @return the trace context (all-null trace fields when the endpoint is not traced)
     */
    private TraceContext resolveTraceContext(HttpServerRequest request, AssignedRoute route, AsyncHttpRequest req,
                                             String uri, String cidHeaderName, boolean generatedCid,
                                             String businessCorrelationId) {
        if (!route.info.tracing) {
            return new TraceContext(null, null, null, businessCorrelationId);
        }
        String tracePath = tracePathOf(request, uri);
        // W3C trace context: continue an upstream trace and adopt the caller's span as our parent
        String[] traceParent = parseInboundTraceparent(request, route);
        String headerTraceId = traceParent.length > 0? null : getTraceIdHeader(request, route.info.traceIdHeader);
        if (traceParent.length == 0 && headerTraceId == null) {
            // an APM agent already tracing this request: continue its trace as if the caller had sent it
            traceParent = W3cTrace.parse(InvocationObservers.traceparent());
        }
        String traceId = traceParent.length > 0? traceParent[0] :
                Objects.requireNonNullElseGet(headerTraceId, util::getUuid);
        String parentSpanId = traceParent.length > 0? traceParent[1] : null;
        String traceHeaderName = route.info.traceIdHeader != null ? route.info.traceIdHeader : traceIdHeader;
        if (generatedCid && traceHeaderName.equalsIgnoreCase(cidHeaderName)) {
            businessCorrelationId = traceId;
            req.setHeader(cidHeaderName, traceId);
        }
        return new TraceContext(traceId, tracePath, parentSpanId, businessCorrelationId);
    }

    /**
     * Parse the inbound W3C trace context. The standard "traceparent" header always wins; the
     * custom name (per-endpoint 'traceparent.header' in rest.yaml, else the global
     * http.traceparent.header) is read only when the standard header is absent or malformed.
     * Rationale: a well-formed standard traceparent means the caller already speaks the
     * W3C/OpenTelemetry standard - a proprietary header alongside it is residual and safely ignored.
     *
     * @param request HTTP
     * @param route the assigned route
     * @return a 2-element array of {trace-id, parent-span-id}, or an empty array when absent/invalid
     */
    private String[] parseInboundTraceparent(HttpServerRequest request, AssignedRoute route) {
        String[] parsed = W3cTrace.parse(request.getHeader(W3cTrace.TRACEPARENT));
        if (parsed.length == 0) {
            String name = route.info.traceparentHeader != null ? route.info.traceparentHeader : traceparentHeader;
            if (!W3cTrace.TRACEPARENT.equalsIgnoreCase(name)) {
                parsed = W3cTrace.parse(request.getHeader(name));
            }
        }
        return parsed;
    }

    private void handlePayload(HttpServerRequest request, AssignedRoute route,
                               HttpRequestEvent requestEvent, AsyncHttpRequest req) {
        String method = request.method().name();
        String contentType = resolver.getContentType(request.getHeader(CONTENT_TYPE));
        if (contentType == null) {
            contentType = "?";
        }
        if (contentType.startsWith(MULTIPART_FORM_DATA) && POST.equals(method) && route.info.upload) {
            handleMultiPartContent(request, route, requestEvent, req);
        } else if (contentType.startsWith(APPLICATION_JSON)) {
            handleJsonContent(request, requestEvent, req);
        } else if (contentType.startsWith(APPLICATION_XML)) {
            handleXmlContent(request, requestEvent, req);
        } else if (APPLICATION_FORM_URLENCODED.equals(contentType) ||
                contentType.startsWith(TEXT_HTML) || contentType.startsWith(TEXT_PLAIN)) {
            handleTextContent(request, requestEvent, req, contentType);
        } else {
            handleBinaryContent(request, route, requestEvent, req);
        }
    }

    private void handleJsonContent(HttpServerRequest request, HttpRequestEvent requestEvent, AsyncHttpRequest req) {
        var complete = new AtomicBoolean(false);
        request.bodyHandler(block -> {
            var requestBody = new ByteArrayOutputStream();
            byte[] b = block.getBytes(0, block.length());
            requestBody.write(b, 0, b.length);
            if (complete.get()) {
                String text = util.getUTF(requestBody.toByteArray());
                String trimmed = text.trim();
                try {
                    if (trimmed.isEmpty()) {
                        req.setBody(new HashMap<>());
                    } else if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                        req.setBody(SimpleMapper.getInstance().getMapper().readValue(text, Map.class));
                    } else if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                        req.setBody(SimpleMapper.getInstance().getMapper().readValue(text, List.class));
                    } else {
                        req.setBody(text);
                    }
                } catch(Exception e) {
                    req.setBody(text);
                }
                sendRequestToService(request, requestEvent.setHttpRequest(req));
            }
        }).endHandler(done -> complete.set(true));
    }

    private void handleXmlContent(HttpServerRequest request, HttpRequestEvent requestEvent, AsyncHttpRequest req) {
        var complete = new AtomicBoolean(false);
        var requestBody = new ByteArrayOutputStream();
        var rawXml = "true".equals(request.getHeader(X_RAW_XML));
        request.bodyHandler(block -> {
            byte[] b = block.getBytes(0, block.length());
            requestBody.write(b, 0, b.length);
            if (complete.get()) {
                String text = util.getUTF(requestBody.toByteArray());
                if (rawXml) {
                    req.setBody(text);
                } else {
                    try {
                        req.setBody(text.isEmpty()? new HashMap<>() : xmlReader.parse(text));
                    } catch (Exception e) {
                        req.setBody(text);
                    }
                }
                sendRequestToService(request, requestEvent.setHttpRequest(req));
            }
        }).endHandler(done -> complete.set(true));
    }

    private void handleTextContent(HttpServerRequest request, HttpRequestEvent requestEvent,
                                   AsyncHttpRequest req, String contentType) {
        var complete = new AtomicBoolean(false);
        var requestBody = new ByteArrayOutputStream();
        var urlEncode = APPLICATION_FORM_URLENCODED.equals(contentType);
        request.bodyHandler(block -> {
            byte[] b = block.getBytes(0, block.length());
            requestBody.write(b, 0, b.length);
            if (complete.get()) {
                String text = util.getUTF(requestBody.toByteArray());
                if (urlEncode) {
                    Map<String, String> kv = httpUtil.decodeQueryString(text);
                    for (Map.Entry<String, String> entry: kv.entrySet()) {
                        req.setQueryParameter(entry.getKey(), entry.getValue());
                    }
                } else {
                    req.setBody(text);
                }
                sendRequestToService(request, requestEvent.setHttpRequest(req));
            }
        }).endHandler(done -> complete.set(true));
    }

    private void handleMultiPartContent(HttpServerRequest request, AssignedRoute route,
                                        HttpRequestEvent requestEvent, AsyncHttpRequest req) {
        // Multipart content may contain one or more files
        final AtomicInteger total = new AtomicInteger();
        final List<String> streamIds = new ArrayList<>();
        final List<String> fileNames = new ArrayList<>();
        final List<String> contentTypes = new ArrayList<>();
        final List<Integer> fileSizes = new ArrayList<>();
        request.uploadHandler(upload -> {
            final AtomicInteger fileLen = new AtomicInteger();
            final StreamHolder stream = new StreamHolder(route.info.timeoutSeconds);
            fileNames.add(upload.filename());
            contentTypes.add(upload.contentType());
            upload.handler(block -> {
                int len = block.length();
                if (len > 0) {
                    fileLen.addAndGet(len);
                    total.addAndGet(len);
                    pipeHttpInputToStream(stream.getPublisher(), block, len);
                }
            }).endHandler(end -> {
                fileSizes.add(fileLen.get());
                streamIds.add(stream.getStreamId());
                stream.close();
            });
        }).endHandler(end -> {
            req.setStreamRoutes(streamIds).setContentLength(total.get())
                .setFileNames(fileNames).setFileContentTypes(contentTypes).setFileSizes(fileSizes);
            sendRequestToService(request, requestEvent.setHttpRequest(req));
        });
        request.resume();
    }

    private void handleBinaryContent(HttpServerRequest request, AssignedRoute route,
                                     HttpRequestEvent requestEvent, AsyncHttpRequest req) {
        /*
         * Input is not JSON, XML or TEXT.
         *
         * If content-length is not given, the payload size is variable.
         * The "x-small-payload-as-bytes" header allows the system to
         * render variable size payload as a fix length content.
         */
        var contentLen = util.str2int(request.getHeader(CONTENT_LEN));
        var noStream = "true".equals(request.getHeader(X_NO_STREAM));
        if (noStream || contentLen > 0) {
            handleFixedLengthContent(request, requestEvent, req);
        } else {
            var complete = new AtomicBoolean(false);
            var total = new AtomicInteger();
            var stream = new StreamHolder(route.info.timeoutSeconds);
            request.bodyHandler(block -> {
                int len = block.length();
                if (len > 0) {
                    total.addAndGet(len);
                    pipeHttpInputToStream(stream.getPublisher(), block, len);
                }
                if (complete.get()) {
                    int size = total.get();
                    req.setContentLength(size);
                    if (size > 0) {
                        req.setStreamRoute(stream.getStreamId())
                                .setHeader(X_TTL, String.valueOf(stream.getPublisher().getTimeToLive()));
                    }
                    stream.close();
                    sendRequestToService(request, requestEvent.setHttpRequest(req));
                }
            }).endHandler(end -> complete.set(true));
        }
    }

    private void handleFixedLengthContent(HttpServerRequest request,
                                          HttpRequestEvent requestEvent, AsyncHttpRequest req) {
        final AtomicBoolean complete = new AtomicBoolean(false);
        final ByteArrayOutputStream requestBody = new ByteArrayOutputStream();
        request.bodyHandler(block -> {
            byte[] b = block.getBytes(0, block.length());
            requestBody.write(b, 0, b.length);
            if (complete.get()) {
                req.setBody(requestBody.toByteArray());
                sendRequestToService(request, requestEvent.setHttpRequest(req));
            }
        }).endHandler(done -> complete.set(true));
    }

    private AsyncHttpRequest prepareHttpRequest(HttpServerRequest request, AssignedRoute route, String uri) {
        var method = request.method().name();
        var req = new AsyncHttpRequest();
        String queryString = request.query();
        if (queryString != null) {
            req.setQueryString(queryString);
        }
        req.setUrl(httpUtil.normalizeUrl(uri, route.info.urlRewrite));
        if (route.info.host != null) {
            req.setTargetHost(route.info.host);
            req.setTrustAllCert(route.info.trustAllCert);
        }
        req.setMethod(method);
        req.setSecure(HTTPS.equals(request.getHeader(PROTOCOL)));
        req.setTimeoutSeconds(route.info.timeoutSeconds);
        if (!route.arguments.isEmpty()) {
            for (String p: route.arguments.keySet()) {
                req.setPathParameter(p, route.arguments.get(p));
            }
        }
        MultiMap params = request.params();
        for (String key: params.names()) {
            List<String> values = params.getAll(key);
            if (values.size() == 1) {
                req.setQueryParameter(key, values.getFirst());
            }
            if (values.size() > 1) {
                req.setQueryParameter(key, values);
            }
        }
        Map<String, String> headers = new HashMap<>();
        setRequestCookies(request, req, headers);
        RoutingEntry re = RoutingEntry.getInstance();
        if (route.info.requestTransformId != null) {
            headers = httpUtil.filterHeaders(re.getRequestHeaderInfo(route.info.requestTransformId), headers);
        }
        for (Map.Entry<String, String> entry: headers.entrySet()) {
            req.setHeader(entry.getKey(), entry.getValue());
        }
        if (route.info.flowId != null) {
            req.setHeader("x-flow-id", route.info.flowId);
        }
        req.setRemoteIp(request.remoteAddress().hostAddress());
        return req;
    }

    private void setRequestCookies(HttpServerRequest request, AsyncHttpRequest req, Map<String, String> headers) {
        boolean hasCookies = false;
        MultiMap headerMap = request.headers();
        for (String key: headerMap.names()) {
            // Single-value HTTP header is assumed
            String value = headerMap.get(key);
            if (COOKIE.equalsIgnoreCase(key)) {
                hasCookies = true;
            } else {
                headers.put(key.toLowerCase(), value);
            }
        }
        if (hasCookies) {
            Set<Cookie> cookies = request.cookies();
            for (Cookie c : cookies) {
                String fault = AsyncHttpRequest.cookieFault(c.getName(), c.getValue());
                if (fault == null) {
                    req.setCookie(c.getName(), c.getValue());
                } else {
                    log.warn("Invalid cookie {} ignored during routing - {}", c.getName(), fault);
                }
            }
        }
    }

    private String getAuthService(HttpServerRequest request, AssignedRoute route) {
        List<String> authHeaders = route.info.getAuthHeaders();
        for (String h: authHeaders) {
            String v = request.getHeader(h);
            if (v != null) {
                String svc = route.info.getAuthService(h);
                if (svc == null) {
                    svc = route.info.getAuthService(h, v);
                }
                if (svc != null) {
                    return svc;
                }
            }
        }
        return route.info.defaultAuthService;
    }

    private void insertCorsHeaders(HttpServerResponse response, AssignedRoute route) {
        if (route.info.corsId != null) {
            CorsInfo corsInfo = RoutingEntry.getInstance().getCorsInfo(route.info.corsId);
            if (corsInfo != null && !corsInfo.headers.isEmpty()) {
                for (String ch : corsInfo.headers.keySet()) {
                    String prettyHeader = getHeaderCase(ch);
                    if (prettyHeader != null) {
                        response.putHeader(prettyHeader, corsInfo.headers.get(ch));
                    }
                }
            }
        }
    }

    private void handleOptionsMethod(String requestId, HttpServerRequest request, AssignedRoute route) {
        if (route.info.corsId == null) {
            throw new AppException(405, "Method not allowed");
        } else {
            CorsInfo corsInfo = RoutingEntry.getInstance().getCorsInfo(route.info.corsId);
            if (corsInfo != null && !corsInfo.options.isEmpty()) {
                HttpServerResponse response = request.response();
                for (String ch : corsInfo.options.keySet()) {
                    String prettyHeader = getHeaderCase(ch);
                    if (prettyHeader != null) {
                        response.putHeader(prettyHeader, corsInfo.options.get(ch));
                    }
                }
                closeContext(requestId);
                response.setStatusCode(204).end();
            } else {
                throw new AppException(405, "Method not allowed");
            }
        }
    }

    public void sendRequestToService(HttpServerRequest request, HttpRequestEvent requestEvent) {
        var po = EventEmitter.getInstance();
        if (requestEvent.authService != null) {
            try {
                po.send(AUTH_HANDLER, requestEvent.toMap());
            } catch (IllegalArgumentException e) {
                httpUtil.sendError(requestEvent.requestId, request,400, e.getMessage());
            }
        } else {
            EventEnvelope event = new EventEnvelope();
            event.setTo(requestEvent.primary).setFrom(HTTP_REQUEST)
                    .setCorrelationId(requestEvent.requestId).setBody(requestEvent.httpRequest)
                    .setReplyTo(getReplyRoute(requestEvent.requestId));
            // Business correlation-id is carried on the engine-managed envelope tag, never as a header.
            // the worker injects my_correlation_id into the target function's input copy at delivery
            if (requestEvent.getBusinessCorrelationId() != null) {
                event.addTag(EventEmitter.BUSINESS_CID_TAG, requestEvent.getBusinessCorrelationId());
            }
            // enable distributed tracing if needed
            if (requestEvent.tracing) {
                event.setTrace(requestEvent.traceId, requestEvent.tracePath);
                if (requestEvent.getParentSpanId() != null) {
                    event.setSpanId(requestEvent.getParentSpanId());
                }
            }
            try {
                po.send(event);
                // copying to secondary services if any
                if (requestEvent.services.size() > 1) {
                    copyToSecondaryTarget(requestEvent);
                }
            } catch (IllegalArgumentException e) {
                httpUtil.sendError(requestEvent.requestId, request, 400, e.getMessage());
            }
        }
    }

    private void copyToSecondaryTarget(HttpRequestEvent requestEvent) {
        for (String secondary : requestEvent.services) {
            if (!secondary.equals(requestEvent.primary)) {
                copyEventTo(secondary, requestEvent);
            }
        }
    }

    private void copyEventTo(String secondary, HttpRequestEvent requestEvent) {
        EventEnvelope copy = new EventEnvelope().setTo(secondary).setFrom(HTTP_REQUEST)
                .setBody(requestEvent.httpRequest);
        if (requestEvent.getBusinessCorrelationId() != null) {
            copy.addTag(EventEmitter.BUSINESS_CID_TAG, requestEvent.getBusinessCorrelationId());
        }
        if (requestEvent.tracing) {
            copy.setTrace(requestEvent.traceId, requestEvent.tracePath);
            if (requestEvent.getParentSpanId() != null) {
                copy.setSpanId(requestEvent.getParentSpanId());
            }
        }
        try {
            EventEmitter.getInstance().send(copy);
        } catch (Exception e) {
            log.warn("Unable to copy event to {} - {}", copy.getTo(), e.getMessage());
        }
    }

    private void pipeHttpInputToStream(EventPublisher publisher, Buffer block, int len) {
        if (block != null && len > 0) {
            try {
                byte[] data = block.getBytes(0, len);
                if (data.length > BUFFER_SIZE) {
                    int bytesRead = 0;
                    byte[] buffer = new byte[BUFFER_SIZE];
                    ByteArrayInputStream in = new ByteArrayInputStream(data);
                    while (bytesRead < data.length) {
                        int n = in.read(buffer);
                        bytesRead += n;
                        publisher.publish(buffer, 0, n);
                    }
                } else {
                    publisher.publish(data);
                }
            } catch (IOException e) {
                log.error("Unexpected error while reading HTTP input stream", e);
            }
        }
    }

    /**
     * Get the trace ID from the effective trace-id HTTP request header. The endpoint's
     * 'trace.id.header' override wins over the global http.trace.id.header (default X-Trace-Id).
     * At the call site the precedence is: a well-formed W3C "traceparent", this header, the trace
     * context of an APM agent already tracing the request (a live invocation observer), a fresh ID.
     *
     * @param request HTTP
     * @param headerOverride the endpoint's trace-id header override, or null for the global name
     * @return the trace ID, or null when the header is absent
     */
    private String getTraceIdHeader(HttpServerRequest request, String headerOverride) {
        return request.getHeader(headerOverride != null ? headerOverride : traceIdHeader);
    }

    private String getHeaderCase(String header) {
        var sb = new StringBuilder();
        var parts = util.split(header, "-");
        for (String p: parts) {
            sb.append(p.substring(0, 1).toUpperCase());
            if (p.length() > 1) {
                sb.append(p.substring(1).toLowerCase());
            }
            sb.append('-');
        }
        return sb.isEmpty() ? null : sb.substring(0, sb.length()-1);
    }
}

/**
 * This is reserved for system use.
 * DO NOT use this directly in your application code.
 */
@ZeroTracing
@EventInterceptor
class HttpAuth implements LambdaFunction {
    private static final String HTTP_REQUEST = "http.request";

    @Override
    public Object handleEvent(Map<String, String> headers, Object input, int instance) {
        if (input instanceof EventEnvelope incomingEvent) {
            var po = EventEmitter.getInstance();
            var event = new HttpRequestEvent(incomingEvent.getBody());
            if (event.authService != null && event.requestId != null &&
                    event.httpRequest != null && !event.httpRequest.isEmpty()) {
                AsyncHttpRequest req = new AsyncHttpRequest(event.httpRequest);
                EventEnvelope authRequest = new EventEnvelope();
                // the AsyncHttpRequest is sent as a map
                authRequest.setTo(event.authService).setBody(event.httpRequest);
                // distributed tracing required?
                if (event.tracing) {
                    authRequest.setFrom(HTTP_REQUEST);
                    authRequest.setTrace(event.traceId, event.tracePath);
                    if (event.getParentSpanId() != null) {
                        authRequest.setSpanId(event.getParentSpanId());
                    }
                }
                po.asyncRequest(authRequest, event.timeout)
                        .onSuccess(response -> handleAuthResponse(response, event, req))
                        .onFailure(e -> sendError(event, 408, e.getMessage()));
            }
        }
        return null;
    }

    private void handleAuthResponse(EventEnvelope response, HttpRequestEvent event, AsyncHttpRequest req) {
        if (Boolean.TRUE.equals(response.getBody())) {
            var po = EventEmitter.getInstance();
            /*
             * Upon successful authentication,
             * the authentication service may save session information as headers
             * (auth headers are converted to lower case for case insensitivity)
             */
            var authResHeaders = response.getHeaders();
            for (Map.Entry<String, String> entry : authResHeaders.entrySet()) {
                req.setSessionInfo(entry.getKey(), entry.getValue());
            }
            // forward request to target service(s)
            var forward = new EventEnvelope();
            forward.setTo(event.primary).setBody(req)
                    .setCorrelationId(event.requestId)
                    .setReplyTo(HttpRouter.getReplyRoute(event.requestId));
            // expose the business correlation-id to the target function (and downstream via PostOffice)
            if (event.getBusinessCorrelationId() != null) {
                forward.setHeader(HttpRouter.MY_CORRELATION_ID, event.getBusinessCorrelationId());
            }
            // enable distributed tracing if needed
            if (event.tracing) {
                forward.setFrom(event.authService);
                forward.setTrace(event.traceId, event.tracePath);
                if (event.getParentSpanId() != null) {
                    forward.setSpanId(event.getParentSpanId());
                }
            }
            try {
                po.send(forward);
            } catch (IllegalArgumentException e) {
                sendError(event, 400, e.getMessage());
            }
        } else {
            sendError(event, 401, "Unauthorized");
        }
    }

    private void sendError(HttpRequestEvent evt, int status, String message) {
        var po = EventEmitter.getInstance();
        var event = new EventEnvelope();
        Map<String, Object> result = new HashMap<>();
        result.put("status", status);
        result.put("message", message);
        result.put("type", "error");
        event.setTo(AsyncHttpClient.ASYNC_HTTP_RESPONSE).setCorrelationId(evt.requestId).setStatus(status).setBody(result);
        // enable distributed tracing if needed
        if (evt.tracing) {
            event.setFrom(evt.authService);
            event.setTrace(evt.traceId, evt.tracePath);
        }
        po.send(event);
    }
}
