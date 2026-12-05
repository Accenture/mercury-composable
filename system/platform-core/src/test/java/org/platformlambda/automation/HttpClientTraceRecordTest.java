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

package org.platformlambda.automation;

import org.junit.jupiter.api.Test;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.common.TestBase;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The trace record of a request-response call to the HTTP client holds what the client's own
 * execution wrote: its {@code destination} annotation and its span.
 * <p>
 * The client answers after its worker has returned, so the worker never stamps that answer with the
 * trace context, as it does for a function that returns its answer. The record of a request-response
 * call is built from the answer, so the client applies the context it captured on the worker thread.
 * <p>
 * That record exists only where the client is taken off {@code skip.rpc.tracing}, whose default lists
 * it; this module's test configuration sets the parameter to an empty value.
 */
class HttpClientTraceRecordTest extends TestBase {
    private static final String TRACE_FORWARDER = "distributed.trace.forwarder";
    private static final String LOCAL_HOST = "http://127.0.0.1:";
    private static final String SPAN_FORMAT = "[0-9a-f]{16}";
    private static final long WAIT_MS = 10000;

    @Test
    void aRequestResponseCallRecordsTheClientsAnnotationAndSpan() throws InterruptedException, ExecutionException {
        AsyncHttpRequest request = new AsyncHttpRequest().setMethod("GET")
                .setTargetHost(LOCAL_HOST + port).setUrl("/api/trace/path/100");
        Outcome outcome = call(request);
        assertEquals(200, outcome.response.getStatus());
        assertEquals(LOCAL_HOST + port + "/api/trace/path/100",
                outcome.trace.getElement("annotations.destination"), () -> String.valueOf(outcome.trace.getMap()));
        assertTrue(String.valueOf(outcome.trace.getElement("trace.span_id")).matches(SPAN_FORMAT),
                () -> String.valueOf(outcome.trace.getMap()));
        // the annotation belongs to the record: the answer that the caller reads holds none
        assertTrue(outcome.response.getAnnotations().isEmpty());
    }

    @Test
    void aFailedCallRecordsTheClientsAnnotationAndSpanToo() throws InterruptedException, ExecutionException {
        // nothing listens on port 1, so the connection is refused
        AsyncHttpRequest request = new AsyncHttpRequest().setMethod("GET")
                .setTargetHost(LOCAL_HOST + "1").setUrl("/api/trace/path/100");
        Outcome outcome = call(request);
        assertNotEquals(200, outcome.response.getStatus());
        assertEquals(LOCAL_HOST + "1/api/trace/path/100",
                outcome.trace.getElement("annotations.destination"), () -> String.valueOf(outcome.trace.getMap()));
        assertTrue(String.valueOf(outcome.trace.getElement("trace.span_id")).matches(SPAN_FORMAT),
                () -> String.valueOf(outcome.trace.getMap()));
    }

    @Test
    void aCallbacksSpanIsTheChildOfTheClientsSpan() throws InterruptedException {
        // called with a reply route, the client's worker writes the client's record itself; the answer
        // carries the client's span, so the function that receives it is its child in the trace
        String callback = "http.client.answer.callback";
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(8);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, recordsOf(traceId, records), 1);
        platform.registerPrivate(callback, (LambdaFunction) (headers, input, instance) -> null, 1);
        try {
            AsyncHttpRequest request = new AsyncHttpRequest().setMethod("GET")
                    .setTargetHost(LOCAL_HOST + port).setUrl("/api/trace/path/100");
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /client/callback");
            po.send(new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST).setReplyTo(callback)
                    .setBody(request.toMap()));
            Map<String, MultiLevelMap> byService = new HashMap<>();
            while (!byService.containsKey(callback) || !byService.containsKey(AsyncHttpClient.ASYNC_HTTP_REQUEST)) {
                MultiLevelMap trace = records.poll(WAIT_MS, TimeUnit.MILLISECONDS);
                assertNotNull(trace, () -> "expect the records of the client and of the callback, got " + byService);
                byService.put(String.valueOf(trace.getElement("trace.service")), trace);
            }
            Object clientSpan = byService.get(AsyncHttpClient.ASYNC_HTTP_REQUEST).getElement("trace.span_id");
            assertTrue(String.valueOf(clientSpan).matches(SPAN_FORMAT));
            assertEquals(clientSpan, byService.get(callback).getElement("trace.parent_span_id"),
                    () -> String.valueOf(byService.get(callback).getMap()));
        } finally {
            platform.release(callback);
            platform.release(TRACE_FORWARDER);
        }
    }

    /**
     * Call the HTTP client as a request-response under a trace of its own, and take the client's
     * trace record from the trace forwarder.
     */
    private Outcome call(AsyncHttpRequest request) throws InterruptedException, ExecutionException {
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(8);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, recordsOf(traceId, records), 1);
        try {
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /client/answer");
            EventEnvelope response = po.request(new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST)
                    .setBody(request.toMap()), WAIT_MS).get();
            MultiLevelMap trace;
            do {
                trace = records.poll(WAIT_MS, TimeUnit.MILLISECONDS);
                assertNotNull(trace, "expect the HTTP client's trace record");
            } while (!AsyncHttpClient.ASYNC_HTTP_REQUEST.equals(trace.getElement("trace.service")));
            return new Outcome(response, trace);
        } finally {
            platform.release(TRACE_FORWARDER);
        }
    }

    /**
     * A trace forwarder that keeps the records of one trace.
     */
    @SuppressWarnings("unchecked")
    private static LambdaFunction recordsOf(String traceId, BlockingQueue<MultiLevelMap> records) {
        return (headers, input, instance) -> {
            MultiLevelMap trace = new MultiLevelMap((Map<String, Object>) input);
            if (traceId.equals(trace.getElement("trace.id"))) {
                records.add(trace);
            }
            return null;
        };
    }

    private record Outcome(EventEnvelope response, MultiLevelMap trace) { }
}
