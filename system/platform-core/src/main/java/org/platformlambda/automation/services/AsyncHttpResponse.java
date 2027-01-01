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

import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServerResponse;
import org.platformlambda.automation.config.RoutingEntry;
import org.platformlambda.automation.models.AsyncContextHolder;
import org.platformlambda.automation.models.HeaderInfo;
import org.platformlambda.automation.util.SimpleHttpUtility;
import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.serializers.SimpleXmlWriter;
import org.platformlambda.core.system.FluxConsumer;
import org.platformlambda.core.system.EventStreamWriter;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.Utility;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * This is reserved for system use.
 * DO NOT use this directly in your application code.
 */
@EventInterceptor
public class AsyncHttpResponse implements TypedLambdaFunction<EventEnvelope, Void> {
    private static final Logger log = LoggerFactory.getLogger(AsyncHttpResponse.class);
    private static final SimpleXmlWriter xmlWriter = new SimpleXmlWriter();
    private static final String APPLICATION_JSON = "application/json";
    private static final String APPLICATION_XML = "application/xml";
    private static final String TEXT_HTML = "text/html";
    private static final String TEXT_PLAIN = "text/plain";
    private static final String HEAD = "HEAD";
    private static final String X_STREAM_ID = "x-stream-id";
    private static final String X_TTL = "x-ttl";
    private static final String STREAM_PREFIX = "stream.";
    private static final String INPUT_STREAM_SUFFIX = ".in";
    private static final String SET_COOKIE = "Set-Cookie";
    private static final String CONTENT_TYPE = "Content-Type";
    private static final String LOWER_CONTENT_TYPE = "content-type";
    private static final String OCTET_STREAM = "application/octet-stream";
    private static final String CONTENT_LEN = "Content-Length";
    private static final String HTML_START = "<html><body><pre>\n";
    private static final String HTML_END = "\n</pre></body></html>";
    private static final String RESULT = "result";
    private static final String FRAMES = "frames";
    private static final String ACCEPT_ANY = "*/*";

    private final ConcurrentMap<String, AsyncContextHolder> contexts;

    public AsyncHttpResponse(ConcurrentMap<String, AsyncContextHolder> contexts) {
        this.contexts = contexts;
    }

    @Override
    public Void handleEvent(Map<String, String> headers, EventEnvelope event, int instance) {
        String requestId = event.getCorrelationId();
        if (requestId == null) {
            return null;
        }
        AsyncContextHolder holder = contexts.get(requestId);
        if (holder == null) {
            return null;
        }
        holder.touch();
        // multi-shot streaming response? (x-event-stream: data | eof | exception)
        String streamSignal = EventStreamRenderer.getSignal(event);
        if (streamSignal != null && !HEAD.equals(holder.method)) {
            trackStreamFrames(headers, instance, holder, streamSignal);
        }
        EventEnvelope.Format envelopeFormat = holder.envelopeStreamFormat.get();
        if (envelopeFormat != null && !HEAD.equals(holder.method)) {
            // Event-over-HTTP streaming relay context (/api/event with an SSE-accepting
            // caller): stream events render as the envelope-mode wire dialect, while a
            // single-shot reply renders as the classic packed-envelope response so a
            // non-streaming target stays byte-identical to the RPC path
            if (streamSignal != null) {
                EventStreamRenderer.handleEnvelopeMode(requestId, holder, event, streamSignal);
                return null;
            }
            event = packedSingleShot(event, envelopeFormat);
        }
        if (streamSignal != null && !HEAD.equals(holder.method)) {
            EventStreamRenderer.handle(requestId, holder, event, streamSignal);
            return null;
        }
        HttpServerResponse response = holder.request.response();
        if (response.headWritten()) {
            // a single-shot reply after a stream committed the head (a flow's timeout after its run streamed
            // progress, for example): the head cannot change, and the stream's own terminal ends the response
            log.warn("Single-shot reply to {} dropped - its streaming response has already started", requestId);
            return null;
        }
        setBusinessCorrelationIdHeader(response, holder);
        boolean isHeadMethod = HEAD.equals(holder.method);
        var md = new HttpResMetadata();
        md.contentType = isHeadMethod? "?" : null;
        updateHeadersAndContentType(response, holder, event, md, isHeadMethod);
        // is this an exception?
        if (handleException(requestId, holder, event)) {
            return null;
        }
        // Except HEAD method, HTTP response may have a body
        if (!isHeadMethod && handleContent(requestId, response, event, holder, md)) {
            return null;
        }
        HttpRouter.closeContext(requestId);
        response.end();
        return null;
    }

    /**
     * Mirror the classic Event-over-HTTP RPC reply wire: the whole result envelope
     * rides as a serialized byte body with an octet-stream content type
     *
     * @param result the target function's single-shot reply
     * @param format the requester's envelope serialization format
     * @return the wire-level envelope for the classic rendering path
     */
    private EventEnvelope packedSingleShot(EventEnvelope result, EventEnvelope.Format format) {
        return new EventEnvelope()
                .setHeader(LOWER_CONTENT_TYPE, OCTET_STREAM)
                .setBody(result.toBytes(format));
    }

    /**
     * A stream is traced at its head and its tail, never per token: the producer stamps the
     * trace on the first segment and on the terminal, so this lane's data-segment executions
     * emit no record. The terminal's record carries how many data segments the stream rendered.
     *
     * @param headers the lane's input headers (PostOffice bootstrap)
     * @param instance the lane instance
     * @param holder the request context
     * @param signal data, eof or exception
     */
    private void trackStreamFrames(Map<String, String> headers, int instance,
                                   AsyncContextHolder holder, String signal) {
        if (EventStreamWriter.DATA.equals(signal)) {
            holder.dataFrames.incrementAndGet();
        } else {
            new PostOffice(headers, instance).annotateTrace(FRAMES, String.valueOf(holder.dataFrames.get()));
        }
    }

    private void setBusinessCorrelationIdHeader(HttpServerResponse response, AsyncContextHolder holder) {
        // echo the request's business correlation-id (inbound or edge-generated) so the
        // caller can correlate; a function-provided response header of the same name wins
        if (holder.cidHeaderName != null && holder.businessCorrelationId != null) {
            response.putHeader(holder.cidHeaderName, holder.businessCorrelationId);
        }
    }

    private long getReadTimeout(String timeoutOverride, long contextTimeout) {
        if (timeoutOverride == null) {
            return contextTimeout;
        }
        // convert to milliseconds
        long timeout = Utility.getInstance().str2long(timeoutOverride) * 1000;
        return timeout > 0? timeout : contextTimeout;
    }

    private boolean handleException(String requestId, AsyncContextHolder holder, EventEnvelope event) {
        var httpUtil = SimpleHttpUtility.getInstance();
        var status = event.getStatus();
        /*
         * status range 100: used for HTTP protocol handshake
         * status range 200: normal responses
         * status range 300: redirection or unchanged content
         * status ranges 400 and 500: HTTP exceptions
         */
        if (status >= 400 && event.getHeaders().isEmpty() && event.getRawBody() instanceof String rawBody) {
            String message = rawBody.trim();
            // make sure it does not look like JSON or XML
            if (!message.startsWith("{") && !message.startsWith("[") && !message.startsWith("<")) {
                httpUtil.sendError(requestId, holder.request, status, message);
                return true;
            }
        }
        return false;
    }

    private void updateHeadersAndContentType(HttpServerResponse response, AsyncContextHolder holder,
                                             EventEnvelope event, HttpResMetadata md, boolean isHead) {
        var httpUtil = SimpleHttpUtility.getInstance();
        if (event.getStatus() != 200) {
            response.setStatusCode(event.getStatus());
        }
        if (!event.getHeaders().isEmpty()) {
            updateHeaders(response, event, md, isHead);
        }
        if (holder.resHeaderId != null) {
            HeaderInfo hi = RoutingEntry.getInstance().getResponseHeaderInfo(holder.resHeaderId);
            md.resHeaders = httpUtil.filterHeaders(hi, md.resHeaders);
        }
        for (Map.Entry<String, String> kv : md.resHeaders.entrySet()) {
            String prettyHeader = httpUtil.getHeaderCase(kv.getKey());
            if (prettyHeader != null) {
                response.putHeader(prettyHeader, md.resHeaders.get(kv.getKey()));
            }
        }
        if (md.contentType == null) {
            updateContentType(response, holder, md);
        }
    }

    private void updateHeaders(HttpServerResponse response, EventEnvelope event, HttpResMetadata md, boolean isHead) {
        var httpUtil = SimpleHttpUtility.getInstance();
        var evtHeaders = event.getHeaders();
        for (Map.Entry<String, String> kv : evtHeaders.entrySet()) {
            String h = kv.getKey();
            String key = h.toLowerCase();
            String value = evtHeaders.get(h);
            /*
             * 1. "stream" and "timeout" are reserved as stream ID and read timeout in seconds
             * 2. "trace_id" and "trace_path" should be dropped from HTTP response headers
             */
            if (X_STREAM_ID.equals(key) && value.startsWith(STREAM_PREFIX) &&
                    value.contains(INPUT_STREAM_SUFFIX)) {
                md.streamId = value;
            } else if (X_TTL.equalsIgnoreCase(key)) {
                md.streamTimeout = value;
            } else if (CONTENT_TYPE.equalsIgnoreCase(key)) {
                if (!isHead) {
                    md.contentType = value.toLowerCase();
                    response.putHeader(CONTENT_TYPE, md.contentType);
                }
            } else if (SET_COOKIE.equalsIgnoreCase(key)) {
                httpUtil.setCookies(response, value);
            } else {
                md.resHeaders.put(key, value);
            }
        }
    }

    private void updateContentType(HttpServerResponse response, AsyncContextHolder holder, HttpResMetadata md) {
        var accept = holder.accept;
        if (accept == null) {
            md.contentType = "?";
            // content-type header will not be provided
        } else if (accept.contains(TEXT_HTML)) {
            md.contentType = TEXT_HTML;
            response.putHeader(CONTENT_TYPE, TEXT_HTML);
        } else if (accept.contains(APPLICATION_XML)) {
            md.contentType = APPLICATION_XML;
            response.putHeader(CONTENT_TYPE, APPLICATION_XML);
        } else if (accept.contains(APPLICATION_JSON) || accept.contains(ACCEPT_ANY)) {
            md.contentType = APPLICATION_JSON;
            response.putHeader(CONTENT_TYPE, APPLICATION_JSON);
        } else {
            md.contentType = TEXT_PLAIN;
            response.putHeader(CONTENT_TYPE, TEXT_PLAIN);
        }
    }

    private boolean handleContent(String requestId, HttpServerResponse response, EventEnvelope event,
                          AsyncContextHolder holder, HttpResMetadata md) {
        var util = Utility.getInstance();
        md.responseBody = event.getRawBody();
        if (md.streamId != null) {
            handleStreamContent(requestId, response, holder, md);
            return true;
        } else if (md.responseBody instanceof Map) {
            handleMapContent(response, md);
        } else if (md.responseBody instanceof List) {
            handleArrayContent(response, md);
        } else if (md.responseBody instanceof String str) {
            byte[] payload = util.getUTF(str);
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        } else if (md.responseBody instanceof byte[] payload) {
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        } else if (md.responseBody != null) {
            byte[] payload = util.getUTF(md.responseBody.toString());
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        }
        return false;
    }

    private void handleStreamContent(String requestId, HttpServerResponse response,
                                     AsyncContextHolder holder, HttpResMetadata md) {
        var mapContent = new AtomicBoolean(true);
        List<Map<?, ?>> listOfMap = new ArrayList<>();
        response.setChunked(true);
        FluxConsumer<Object> flux = new FluxConsumer<>(md.streamId, getReadTimeout(md.streamTimeout, holder.timeout.get()));
        flux.consume(data -> {
            switch (data) {
                case byte[] b when b.length > 0 -> {
                    response.write(Buffer.buffer(b));
                    mapContent.set(false);
                }
                case String text when !text.isEmpty() -> {
                    response.write(text);
                    mapContent.set(false);
                }
                case Map<?,?> map -> listOfMap.add(map);
                default -> { /* no-op */ }
            }
        }, e -> {
            var message = e.getMessage() == null ? "null" : e.getMessage().replace('"', '\'');
            Map<String, Object> error = new HashMap<>();
            error.put("status", 500);
            error.put("message", message);
            error.put("type", "error");
            var text = SimpleMapper.getInstance().getMapper().writeValueAsString(error);
            var content = md.contentType.startsWith(TEXT_HTML)? HTML_START + text + HTML_END : text;
            response.setStatusCode(500);
            response.setChunked(false);
            response.putHeader(CONTENT_LEN, String.valueOf(content.length()));
            response.write(content);
            HttpRouter.closeContext(requestId);
            response.end();
        }, () ->{
            if (mapContent.get()) {
                var mapper = SimpleMapper.getInstance().getMapper();
                var text = listOfMap.isEmpty()? "[]" : mapper.writeValueAsString(listOfMap);
                var content = md.contentType.startsWith(TEXT_HTML)? HTML_START + text + HTML_END : text;
                response.setChunked(false);
                response.putHeader(CONTENT_LEN, String.valueOf(content.length()));
                response.write(content);
            }
            HttpRouter.closeContext(requestId);
            response.end();
        });
    }

    private void handleMapContent(HttpServerResponse response, HttpResMetadata md) {
        var util = Utility.getInstance();
        if (md.contentType.startsWith(TEXT_HTML)) {
            byte[] start = util.getUTF(HTML_START);
            byte[] payload = SimpleMapper.getInstance().getMapper().writeValueAsBytes(md.responseBody);
            byte[] end = util.getUTF(HTML_END);
            response.putHeader(CONTENT_LEN, String.valueOf(start.length+payload.length+end.length));
            response.write(HTML_START);
            response.write(Buffer.buffer(payload));
            response.write(HTML_END);
        } else if (md.contentType.startsWith(APPLICATION_XML)) {
            byte[] payload = util.getUTF(xmlWriter.write(RESULT, md.responseBody));
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        } else {
            byte[] payload = SimpleMapper.getInstance().getMapper().writeValueAsBytes(md.responseBody);
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        }
    }

    private void handleArrayContent(HttpServerResponse response, HttpResMetadata md) {
        var util = Utility.getInstance();
        if (md.contentType.startsWith(TEXT_HTML)) {
            byte[] start = util.getUTF(HTML_START);
            byte[] payload = SimpleMapper.getInstance().getMapper().writeValueAsBytes(md.responseBody);
            byte[] end = util.getUTF(HTML_END);
            response.putHeader(CONTENT_LEN, String.valueOf(start.length+payload.length+end.length));
            response.write(HTML_START);
            response.write(Buffer.buffer(payload));
            response.write(HTML_END);
        } else if (md.contentType.startsWith(APPLICATION_XML)) {
            // xml must be delivered as a map
            Map<String, Object> map = new HashMap<>();
            map.put(RESULT, md.responseBody);
            byte[] payload = util.getUTF(xmlWriter.write(RESULT, map));
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        } else {
            byte[] payload = SimpleMapper.getInstance().getMapper().writeValueAsBytes(md.responseBody);
            response.putHeader(CONTENT_LEN, String.valueOf(payload.length));
            response.write(Buffer.buffer(payload));
        }
    }

    private static class HttpResMetadata {
        Object responseBody = null;
        String streamTimeout = null;
        String streamId = null;
        String contentType = null;
        Map<String, String> resHeaders = new HashMap<>();
    }
}
