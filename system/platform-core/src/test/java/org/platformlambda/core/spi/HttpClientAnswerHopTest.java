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

package org.platformlambda.core.spi;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.common.TestBase;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.EventStreamWriter;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.util.Utility;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The HTTP client answers its caller inside the hop that a live invocation observer opened for it.
 * <p>
 * The client is an event interceptor that answers after its worker has returned, from the thread that
 * completes the HTTP exchange. An agent links the caller's next step to the answer only when the answer
 * leaves while the agent has the hop, or the hop's continuation, open on the sending thread. So the
 * client hands the hop over when it starts and resumes it for its answer, as the worker does for a
 * function that returns a Mono.
 */
class HttpClientAnswerHopTest extends TestBase {
    private static final String CLIENT = AsyncHttpClient.ASYNC_HTTP_REQUEST;
    private static final String PREFIX = "client.hop.test.";
    private static final String HOP_TAG = "hop_tag";
    private static final String CALLER = "the caller's tag";
    private static final long PEER_DELAY_MS = 200;
    private static final long WAIT_MS = 10000;
    private static HttpServer peer;
    private static String peerHost;
    private final List<InvocationObserver> observers = new ArrayList<>();
    private final List<String> routes = new ArrayList<>();

    @BeforeAll
    static void startPeer() throws IOException {
        peer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        peer.createContext("/hello", exchange -> {
            Utility.getInstance().sleep(PEER_DELAY_MS);
            byte[] body = "{\"hello\":\"world\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("content-type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        peer.createContext("/sse", exchange -> {
            Utility.getInstance().sleep(PEER_DELAY_MS);
            exchange.getResponseHeaders().add("content-type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write("data: one\n\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                Utility.getInstance().sleep(100);
                out.write("data: two\n\n".getBytes(StandardCharsets.UTF_8));
            }
        });
        peer.start();
        peerHost = "http://127.0.0.1:" + peer.getAddress().getPort();
    }

    @AfterAll
    static void stopPeer() {
        peer.stop(0);
    }

    @AfterEach
    void cleanup() {
        observers.forEach(InvocationObservers::unregister);
        observers.clear();
        InvocationObservers.reload();
        routes.forEach(Platform.getInstance()::release);
        routes.clear();
    }

    /** Stands in for the caller's reply address: it keeps the events it receives. */
    private static class Answers implements TypedLambdaFunction<EventEnvelope, Void> {
        private final List<EventEnvelope> received = new CopyOnWriteArrayList<>();

        @Override
        public Void handleEvent(Map<String, String> headers, EventEnvelope input, int instance) {
            received.add(input);
            return null;
        }

        boolean await(int count) {
            return HttpClientAnswerHopTest.await(() -> received.size() >= count);
        }
    }

    /**
     * Stands in for an APM agent: it keeps what the engine tells it about the client's hops of one trace.
     * It tags the request with the caller's tag, and an event to the caller's reply address with the state
     * of the sending thread - inside the hop, inside the hop's continuation, or outside both, where an agent
     * has no trace to link the event to.
     */
    private static class Hops implements InvocationObserver {
        private final String traceId;
        private final List<String> seen = new CopyOnWriteArrayList<>();
        private final ThreadLocal<Deque<String>> open = ThreadLocal.withInitial(ArrayDeque::new);

        Hops(String traceId) {
            this.traceId = traceId;
        }

        @Override
        public InvocationScope begin(InvocationInfo info, InvocationCarrier carrier) {
            if (!CLIENT.equals(info.route()) || !traceId.equals(info.traceId())) {
                return null;
            }
            seen.add("begin");
            open.get().push("hop");
            return new InvocationScope() {
                @Override
                public void error(String message) {
                    seen.add("error: " + message);
                }

                @Override
                public void end() {
                    seen.add("end");
                    open.get().pop();
                }

                @Override
                public InvocationContinuation detach() {
                    seen.add("detach");
                    return Hops.this::resumed;
                }
            };
        }

        private InvocationScope resumed() {
            seen.add("resume");
            open.get().push("continuation");
            return new InvocationScope() {
                @Override
                public void error(String message) {
                    seen.add("resumed-error");
                }

                @Override
                public void end() {
                    seen.add("resumed-end");
                    open.get().pop();
                }
            };
        }

        @Override
        public void send(InvocationInfo info, InvocationCarrier carrier) {
            if (!traceId.equals(info.traceId())) {
                return;
            }
            if (CLIENT.equals(info.route())) {
                carrier.set(HOP_TAG, CALLER);
            } else if (info.route().startsWith(PREFIX)) {
                String state = open.get().peek();
                carrier.set(HOP_TAG, state == null ? "outside" : state);
            }
        }

        boolean await(String event) {
            return HttpClientAnswerHopTest.await(() -> seen.contains(event));
        }

        long count(String event) {
            return seen.stream().filter(event::equals).count();
        }
    }

    private Hops observe(String traceId) {
        Hops hops = new Hops(traceId);
        InvocationObservers.register(hops);
        observers.add(hops);
        return hops;
    }

    private String register(Answers answers) {
        String route = PREFIX + Utility.getInstance().getUuid();
        Platform.getInstance().registerPrivate(route, answers, 1);
        routes.add(route);
        return route;
    }

    private static boolean await(BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + WAIT_MS;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            Utility.getInstance().sleep(20);
        }
        return true;
    }

    private static AsyncHttpRequest get(String host, String url) {
        return new AsyncHttpRequest().setMethod("GET").setTargetHost(host).setUrl(url);
    }

    private static EventEnvelope call(AsyncHttpRequest request, String replyTo, String traceId) {
        EventEnvelope event = new EventEnvelope().setTo(CLIENT).setBody(request.toMap())
                .setTrace(traceId, "TEST /client/hop");
        return replyTo == null ? event : event.setReplyTo(replyTo).setCorrelationId(traceId);
    }

    /** The hop ends when the client's worker returns, and its continuation is open while the answer leaves. */
    @Test
    void theHopIsResumedForTheAnswer() {
        String traceId = Utility.getInstance().getUuid();
        Answers answers = new Answers();
        String replyTo = register(answers);
        Hops hops = observe(traceId);
        EventEmitter.getInstance().send(call(get(peerHost, "/hello"), replyTo, traceId));
        assertTrue(answers.await(1), "the caller was not answered");
        assertTrue(hops.await("resumed-end"), "the continuation was not closed: " + hops.seen);
        assertEquals(List.of("begin", "detach", "end", "resume", "resumed-end"), List.copyOf(hops.seen));
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(200, answer.getStatus());
        assertEquals("continuation", answer.getTag(HOP_TAG), "the answer was sent outside the hop's continuation");
    }

    /** A call that fails is the continuation's error, so the agent shows the failure on the hop. */
    @Test
    void theContinuationCarriesAFailedCall() {
        String traceId = Utility.getInstance().getUuid();
        Answers answers = new Answers();
        String replyTo = register(answers);
        Hops hops = observe(traceId);
        // nothing listens on port 1, so the connection is refused
        EventEmitter.getInstance().send(call(get("http://127.0.0.1:1", "/hello"), replyTo, traceId));
        assertTrue(answers.await(1), "the caller was not answered");
        assertTrue(hops.await("resumed-end"), "the continuation was not closed: " + hops.seen);
        assertEquals(List.of("begin", "detach", "end", "resume", "resumed-error", "resumed-end"),
                List.copyOf(hops.seen));
        EventEnvelope answer = answers.received.getFirst();
        assertTrue(answer.getStatus() >= 400, "the answer: " + answer.getStatus());
        assertEquals("continuation", answer.getTag(HOP_TAG));
    }

    /**
     * A request that the client refuses before the exchange starts is answered by the worker thread, while
     * the function still runs: the answer leaves inside the hop itself, and the continuation is closed.
     */
    @Test
    void aRequestRefusedBeforeTheExchangeIsAnsweredInsideTheHop() {
        String traceId = Utility.getInstance().getUuid();
        Answers answers = new Answers();
        String replyTo = register(answers);
        Hops hops = observe(traceId);
        AsyncHttpRequest refused = new AsyncHttpRequest().setMethod("TRACE").setTargetHost(peerHost).setUrl("/hello");
        EventEmitter.getInstance().send(call(refused, replyTo, traceId));
        assertTrue(answers.await(1), "the caller was not answered");
        assertTrue(hops.await("end"), "the hop did not end: " + hops.seen);
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(405, answer.getStatus());
        assertEquals("hop", answer.getTag(HOP_TAG), "the answer was sent outside the hop");
        assertEquals(1, hops.count("resume"), "the hop: " + hops.seen);
        assertTrue(hops.seen.contains("resumed-end"), "the continuation was left open: " + hops.seen);
        assertEquals("end", hops.seen.getLast(), "the hop: " + hops.seen);
    }

    /** Without a reply address there is no answer to send, so nothing is resumed. */
    @Test
    void theHopIsNotDetachedWithoutAReplyAddress() {
        String traceId = Utility.getInstance().getUuid();
        Hops hops = observe(traceId);
        EventEmitter.getInstance().send(call(get(peerHost, "/hello"), null, traceId));
        assertTrue(hops.await("end"));
        Utility.getInstance().sleep(PEER_DELAY_MS + 300);
        assertEquals(List.of("begin", "end"), List.copyOf(hops.seen));
    }

    /**
     * The answer of a progressive stream is its head: the first segment leaves inside the continuation, and
     * the continuation is resumed once. The segments after it are sent as before.
     */
    @Test
    void theHeadOfAProgressiveStreamLeavesInsideTheContinuation() {
        String traceId = Utility.getInstance().getUuid();
        Answers answers = new Answers();
        String replyTo = register(answers);
        Hops hops = observe(traceId);
        AsyncHttpRequest request = get(peerHost, "/sse").setHeader("accept", "text/event-stream")
                .setTimeoutSeconds(10);
        EventEmitter.getInstance().send(call(request, replyTo, traceId));
        assertTrue(answers.await(3), "expect two data segments and the end of the stream: " + answers.received);
        List<EventEnvelope> segments = List.copyOf(answers.received);
        assertEquals("one", segments.get(0).getRawBody());
        assertEquals("continuation", segments.get(0).getTag(HOP_TAG), "the head was sent outside the continuation");
        assertEquals("two", segments.get(1).getRawBody());
        // a data segment after the head carries no trace, so the agent is not asked about it
        assertNull(segments.get(1).getTag(HOP_TAG));
        assertEquals(EventStreamWriter.EOF, segments.get(2).getHeaders().get(EventStreamWriter.X_EVENT_STREAM));
        assertEquals(List.of("begin", "detach", "end", "resume", "resumed-end"), List.copyOf(hops.seen));
    }

    /**
     * The negative control of a tracing check, with the client as the unlinked route: the client's hop sees
     * no incoming tag, and its answer keeps the caller's tag, so the caller's next step stays in the
     * caller's trace. The answer carries the request's tags for that, as the answer of any other function
     * does.
     */
    @Test
    void theNegativeControlsAnswerKeepsTheCallersTag() {
        String traceId = Utility.getInstance().getUuid();
        Answers answers = new Answers();
        String replyTo = register(answers);
        Hops hops = observe(traceId);
        InvocationObservers.configure(null, null, CLIENT);
        EventEmitter.getInstance().send(call(get(peerHost, "/hello"), replyTo, traceId));
        assertTrue(answers.await(1), "the caller was not answered");
        assertEquals(CALLER, answers.received.getFirst().getTag(HOP_TAG));
        // the client's own node ends before the answer leaves, so no thread context carries its trace on
        assertEquals(List.of("begin", "detach", "end", "resume", "resumed-end"), List.copyOf(hops.seen));
    }

    /** The answer carries the request's tags, as the answer of any other function does. */
    @Test
    void theAnswerCarriesTheRequestsTags() {
        Answers answers = new Answers();
        String replyTo = register(answers);
        EventEnvelope request = new EventEnvelope().setTo(CLIENT).setBody(get(peerHost, "/hello").toMap())
                .setReplyTo(replyTo).addTag("my_tag", "kept");
        EventEmitter.getInstance().send(request);
        assertTrue(answers.await(1), "the caller was not answered");
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(200, answer.getStatus());
        assertEquals("kept", answer.getTag("my_tag"));
    }
}
