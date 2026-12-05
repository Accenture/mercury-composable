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

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The {@code exec_time} of the HTTP client's trace record is the time the client took: from the request
 * it received to the answer it had, which is the HTTP exchange.
 * <p>
 * The client answers after its worker has returned, so the time the worker measured was the time to
 * start the exchange. The peer of these tests answers after {@link #PEER_DELAY_MS}, and every record
 * of the client holds at least that.
 * <p>
 * The record of a request-response call exists only where the client is taken off
 * {@code skip.rpc.tracing}; this module's test configuration sets the parameter to an empty value.
 */
class HttpClientExecTimeTest extends TestBase {
    private static final String TRACE_FORWARDER = "distributed.trace.forwarder";
    private static final String CLIENT = AsyncHttpClient.ASYNC_HTTP_REQUEST;
    private static final String CALLBACK = "http.client.exec.time.callback";
    private static final String EXEC_TIME = "trace.exec_time";
    private static final long PEER_DELAY_MS = 300;
    private static final long WAIT_MS = 10000;
    private static final long QUIET_MS = 500;
    private static HttpServer peer;
    private static String slow;

    @BeforeAll
    static void startPeer() throws IOException {
        peer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        peer.createContext("/slow", exchange -> {
            try {
                Thread.sleep(PEER_DELAY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{\"hello\":\"world\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("content-type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        peer.start();
        slow = "http://127.0.0.1:" + peer.getAddress().getPort();
    }

    @AfterAll
    static void stopPeer() {
        peer.stop(0);
    }

    @Test
    void aRequestResponseCallRecordsTheTimeOfTheExchange() throws InterruptedException, ExecutionException {
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(16);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, recordsOf(traceId, records), 1);
        try {
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /client/exec/rpc");
            EventEnvelope response = po.request(new EventEnvelope().setTo(CLIENT)
                    .setBody(slowRequest().toMap()), WAIT_MS).get();
            assertEquals(200, response.getStatus());
            // the answer that the caller reads says how long the client took
            assertTrue(response.getExecutionTime() >= PEER_DELAY_MS, () -> "answer: " + response.getExecutionTime());
            List<MultiLevelMap> client = clientRecords(records);
            assertEquals(1, client.size(), () -> describe(client));
            float execTime = number(client.getFirst().getElement(EXEC_TIME));
            float roundTrip = number(client.getFirst().getElement("trace.round_trip"));
            assertTrue(execTime >= PEER_DELAY_MS, () -> describe(client));
            assertTrue(execTime <= roundTrip, () -> describe(client));
        } finally {
            platform.release(TRACE_FORWARDER);
        }
    }

    @Test
    void aCallWithAReplyRouteRecordsTheTimeOfTheExchange() throws InterruptedException {
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(16);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, recordsOf(traceId, records), 1);
        platform.registerPrivate(CALLBACK, (LambdaFunction) (headers, input, instance) -> null, 1);
        try {
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /client/exec/callback");
            po.send(new EventEnvelope().setTo(CLIENT).setReplyTo(CALLBACK).setBody(slowRequest().toMap()));
            List<MultiLevelMap> all = drain(records);
            List<MultiLevelMap> client = all.stream().filter(HttpClientExecTimeTest::isClient).toList();
            // one record for the client's span, written by the client when it has its answer
            assertEquals(1, client.size(), () -> describe(all));
            MultiLevelMap written = client.getFirst();
            assertTrue(number(written.getElement(EXEC_TIME)) >= PEER_DELAY_MS, () -> describe(client));
            assertEquals(slow + "/slow", written.getElement("annotations.destination"));
            assertEquals("unit.test", written.getElement("trace.from"));
            assertEquals(true, written.getElement("trace.success"));
            assertEquals(200, written.getElement("trace.status"));
            assertNotNull(written.getElement("trace.start"));
            // the function that receives the answer is the child of the client's span
            MultiLevelMap received = all.stream().filter(r -> CALLBACK.equals(r.getElement("trace.service")))
                    .findFirst().orElse(null);
            assertNotNull(received, () -> describe(all));
            assertEquals(written.getElement("trace.span_id"), received.getElement("trace.parent_span_id"));
        } finally {
            platform.release(CALLBACK);
            platform.release(TRACE_FORWARDER);
        }
    }

    @Test
    void aFailedCallWithAReplyRouteWritesOneRecord() throws InterruptedException {
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(16);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, recordsOf(traceId, records), 1);
        platform.registerPrivate(CALLBACK, (LambdaFunction) (headers, input, instance) -> null, 1);
        try {
            // nothing listens on port 1, so the connection is refused
            AsyncHttpRequest refused = new AsyncHttpRequest().setMethod("GET")
                    .setTargetHost("http://127.0.0.1:1").setUrl("/slow");
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /client/exec/refused");
            po.send(new EventEnvelope().setTo(CLIENT).setReplyTo(CALLBACK).setBody(refused.toMap()));
            List<MultiLevelMap> client = clientRecords(records);
            assertEquals(1, client.size(), () -> describe(client));
            assertEquals("http://127.0.0.1:1/slow", client.getFirst().getElement("annotations.destination"));
            // the record's verdict is the execution's, as before: the client ran, whatever became of the call
            assertEquals(true, client.getFirst().getElement("trace.success"));
            assertEquals(200, client.getFirst().getElement("trace.status"));
        } finally {
            platform.release(CALLBACK);
            platform.release(TRACE_FORWARDER);
        }
    }

    @Test
    void aCallWithoutAReplyRouteRecordsTheTimeOfTheExchange() throws InterruptedException {
        String traceId = Utility.getInstance().getUuid();
        BlockingQueue<MultiLevelMap> records = new ArrayBlockingQueue<>(16);
        Platform platform = Platform.getInstance();
        platform.registerPrivate(TRACE_FORWARDER, recordsOf(traceId, records), 1);
        try {
            PostOffice po = PostOffice.trackable("unit.test", traceId, "TEST /client/exec/one-way");
            po.send(new EventEnvelope().setTo(CLIENT).setBody(slowRequest().toMap()));
            List<MultiLevelMap> client = clientRecords(records);
            assertEquals(1, client.size(), () -> describe(client));
            assertTrue(number(client.getFirst().getElement(EXEC_TIME)) >= PEER_DELAY_MS, () -> describe(client));
        } finally {
            platform.release(TRACE_FORWARDER);
        }
    }

    private static AsyncHttpRequest slowRequest() {
        return new AsyncHttpRequest().setMethod("GET").setTargetHost(slow).setUrl("/slow");
    }

    private static boolean isClient(MultiLevelMap trace) {
        return CLIENT.equals(trace.getElement("trace.service"));
    }

    private static float number(Object value) {
        return value instanceof Number n ? n.floatValue() : -1.0f;
    }

    private static String describe(List<MultiLevelMap> traces) {
        return traces.stream().map(t -> String.valueOf(t.getMap())).toList().toString();
    }

    /**
     * The client's records of the trace, once the trace has gone quiet.
     */
    private static List<MultiLevelMap> clientRecords(BlockingQueue<MultiLevelMap> records)
            throws InterruptedException {
        return drain(records).stream().filter(HttpClientExecTimeTest::isClient).toList();
    }

    /**
     * Every record of the trace: wait for the first, then until no further record arrives.
     */
    private static List<MultiLevelMap> drain(BlockingQueue<MultiLevelMap> records) throws InterruptedException {
        List<MultiLevelMap> result = new ArrayList<>();
        MultiLevelMap next = records.poll(WAIT_MS, TimeUnit.MILLISECONDS);
        while (next != null) {
            result.add(next);
            next = records.poll(QUIET_MS, TimeUnit.MILLISECONDS);
        }
        return result;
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
}
