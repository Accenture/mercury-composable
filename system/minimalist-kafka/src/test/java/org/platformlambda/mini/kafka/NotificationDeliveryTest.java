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

package org.platformlambda.mini.kafka;

import org.apache.kafka.clients.producer.Callback;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.services.Telemetry;
import org.platformlambda.core.spi.InvocationCarrier;
import org.platformlambda.core.spi.InvocationContinuation;
import org.platformlambda.core.spi.InvocationInfo;
import org.platformlambda.core.spi.InvocationObserver;
import org.platformlambda.core.spi.InvocationObservers;
import org.platformlambda.core.spi.InvocationScope;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.util.MultiLevelMap;
import org.platformlambda.core.util.Utility;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When the notification function lets its worker go, and when it answers its caller.
 * <p>
 * The Kafka client here acknowledges a record only when the test says so, and the caller gives a reply
 * address as a flow's task does. No broker is involved.
 */
class NotificationDeliveryTest {
    private static final String TOPIC = "delivery.test.topic";
    private static final byte[] PAYLOAD = "payload".getBytes(StandardCharsets.UTF_8);
    private static final long WAIT_MS = 5000;

    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACE_FORWARDER = "distributed.trace.forwarder";
    private static final long HOLD_MS = 300;
    private static final String HOP_TAG = "hop_tag";

    private final List<String> routes = new ArrayList<>();
    private final List<InvocationObserver> observers = new ArrayList<>();

    /**
     * The trace records of this class's calls go where an application's go. A test class that starts the
     * whole application has registered the route; where none has run before this one, it is registered here.
     */
    @BeforeEach
    void telemetry() {
        Platform platform = Platform.getInstance();
        if (!platform.hasRoute(Telemetry.DISTRIBUTED_TRACING)) {
            platform.registerPrivate(Telemetry.DISTRIBUTED_TRACING, new Telemetry(), 1);
            routes.add(Telemetry.DISTRIBUTED_TRACING);
        }
    }

    @AfterEach
    void releaseRoutes() {
        observers.forEach(InvocationObservers::unregister);
        observers.clear();
        Platform platform = Platform.getInstance();
        for (String route : routes) {
            if (platform.hasRoute(route)) {
                platform.release(route);
            }
        }
        routes.clear();
    }

    /** A Kafka client that keeps a record in flight until the test completes or fails it. */
    private static MockProducer<String, byte[]> heldProducer() {
        return new MockProducer<>(false, null, new StringSerializer(), new ByteArraySerializer());
    }

    /** The shipped function with the publisher of a test's own Kafka client. */
    private static class TestNotification extends SimpleKafkaNotification {
        private final KafkaRequestPublisher publisher;

        TestNotification(MockProducer<String, byte[]> producer) {
            this.publisher = new KafkaRequestPublisher(producer);
        }

        @Override
        protected KafkaRequestPublisher publisher() {
            return publisher;
        }
    }

    /** Stands in for the caller's reply address: it keeps the answers it receives. */
    private static class Answers implements TypedLambdaFunction<EventEnvelope, Void> {
        private final List<EventEnvelope> received = new CopyOnWriteArrayList<>();

        @Override
        public Void handleEvent(Map<String, String> headers, EventEnvelope input, int instance) {
            received.add(input);
            return null;
        }

        boolean await(int count) {
            return NotificationDeliveryTest.await(() -> received.size() >= count);
        }
    }

    /**
     * Stands in for an APM agent: it keeps what the engine tells it about one route's hops, and it tags an
     * outgoing event with the state of the sending thread - inside the hop, inside the hop's continuation, or
     * outside both, where an agent has no trace to link the event to.
     */
    private static class Hops implements InvocationObserver {
        private final String route;
        private final List<String> seen = new CopyOnWriteArrayList<>();
        private final ThreadLocal<String> open = new ThreadLocal<>();

        Hops(String route) {
            this.route = route;
        }

        @Override
        public InvocationScope begin(InvocationInfo info, InvocationCarrier carrier) {
            if (!route.equals(info.route())) {
                return null;
            }
            seen.add("begin");
            open.set("hop");
            return new InvocationScope() {
                @Override
                public void end() {
                    seen.add("end");
                    open.remove();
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
            open.set("continuation");
            return new InvocationScope() {
                @Override
                public void error(String message) {
                    seen.add("resumed-error: " + message);
                }

                @Override
                public void end() {
                    seen.add("resumed-end");
                    open.remove();
                }
            };
        }

        @Override
        public void send(InvocationInfo info, InvocationCarrier carrier) {
            if (info.route().startsWith("delivery.test.")) {
                String state = open.get();
                carrier.set(HOP_TAG, state == null ? "outside" : state);
            }
        }

        boolean await(String event) {
            return NotificationDeliveryTest.await(() -> seen.contains(event));
        }
    }

    private Hops observe(String route) {
        Hops hops = new Hops(route);
        InvocationObservers.register(hops);
        observers.add(hops);
        return hops;
    }

    private String register(TypedLambdaFunction<?, ?> function, int instances) {
        String route = "delivery.test." + Utility.getInstance().getUuid();
        Platform.getInstance().registerPrivate(route, function, instances);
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

    private static EventEnvelope request(String route, String replyTo, String cid) {
        EventEnvelope event = new EventEnvelope().setTo(route).setHeader(KafkaHeaders.TOPIC, TOPIC).setBody(PAYLOAD);
        return replyTo == null ? event : event.setReplyTo(replyTo).setCorrelationId(cid);
    }

    /**
     * One worker, two requests, and a Kafka client that has acknowledged nothing: both records are with the
     * client, so the worker did not wait for the first acknowledgement, and neither caller has an answer.
     * Each caller is answered when its record is acknowledged.
     */
    @Test
    void theWorkerIsFreeAtHandOverAndTheCallerIsAnsweredOnDelivery() {
        MockProducer<String, byte[]> producer = heldProducer();
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        EventEmitter po = EventEmitter.getInstance();
        po.send(request(route, replyTo, "first"));
        po.send(request(route, replyTo, "second"));
        assertTrue(await(() -> producer.history().size() == 2),
                "the one worker was held by the first record: " + producer.history().size() + " handed over");
        Utility.getInstance().sleep(200);
        assertEquals(0, answers.received.size(), "a caller was answered before its record was acknowledged");
        assertTrue(producer.completeNext());
        assertTrue(producer.completeNext());
        assertTrue(answers.await(2), "the callers were not answered on delivery");
        Set<String> cids = answers.received.stream().map(EventEnvelope::getCorrelationId).collect(Collectors.toSet());
        assertEquals(Set.of("first", "second"), cids);
        for (EventEnvelope answer : answers.received) {
            assertEquals(200, answer.getStatus());
            assertEquals(route, answer.getFrom());
        }
    }

    @Test
    void aFailedDeliveryIsAnsweredWithItsError() {
        MockProducer<String, byte[]> producer = heldProducer();
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        EventEmitter.getInstance().send(request(route, replyTo, "failed"));
        assertTrue(await(() -> producer.history().size() == 1));
        assertTrue(producer.errorNext(new IllegalStateException("broker down")));
        assertTrue(answers.await(1), "the caller was not told of the failed delivery");
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(500, answer.getStatus());
        assertEquals("failed", answer.getCorrelationId());
        assertTrue(String.valueOf(answer.getError()).contains("broker down"), "the answer: " + answer.getError());
    }

    /** A record that the Kafka client refuses when it is handed over is answered by the worker, as before. */
    @Test
    void anErrorAtHandOverIsAnswered() {
        MockProducer<String, byte[]> producer = heldProducer();
        producer.sendException = new IllegalStateException("producer is closed");
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        EventEmitter.getInstance().send(request(route, replyTo, "refused"));
        assertTrue(answers.await(1), "the caller was not told of the refused record");
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(500, answer.getStatus());
        assertTrue(String.valueOf(answer.getError()).contains("producer is closed"),
                "the answer: " + answer.getError());
    }

    /**
     * A record that the Kafka client fails before it returns - one too large for the client - reports the
     * failure on the worker's own thread. The caller is answered with that error, once.
     */
    @Test
    void aRecordThatTheClientFailsAtOnceIsAnsweredWithItsError() {
        MockProducer<String, byte[]> producer = new MockProducer<>(true, null, new StringSerializer(),
                new ByteArraySerializer()) {
            @Override
            public synchronized Future<RecordMetadata> send(ProducerRecord<String, byte[]> producerRecord,
                                                            Callback callback) {
                // the client reports a record that it cannot take through the callback, before send returns
                callback.onCompletion(null, new IllegalStateException("record is too large"));
                return CompletableFuture.completedFuture(null);
            }
        };
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        EventEmitter.getInstance().send(request(route, replyTo, "too-large"));
        assertTrue(answers.await(1), "the caller was not answered");
        Utility.getInstance().sleep(200);
        assertEquals(1, answers.received.size(), "the caller was answered twice");
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(500, answer.getStatus());
        assertTrue(String.valueOf(answer.getError()).contains("record is too large"),
                "the answer: " + answer.getError());
    }

    /** A subclass for another cluster answers for itself too: the worker must not answer in its place. */
    @Test
    void aSubclassIsAnEventInterceptor() {
        assertNotNull(TestNotification.class.getAnnotation(EventInterceptor.class));
    }

    /** A caller that gave no reply address cannot be told, so the failure is in the log. */
    @Test
    void aFailedDeliveryWithoutAReplyAddressIsLogged() {
        MockProducer<String, byte[]> producer = heldProducer();
        String route = register(new TestNotification(producer), 1);
        try (LogCapture logs = new LogCapture(KafkaRequestPublisher.class)) {
            EventEmitter.getInstance().send(request(route, null, null));
            assertTrue(await(() -> producer.history().size() == 1));
            assertTrue(producer.errorNext(new IllegalStateException("broker down")));
            String line = logs.await("Failed to publish to topic " + TOPIC, WAIT_MS);
            assertFalse(line.isEmpty(), "a failed delivery left no line in the log");
            assertTrue(line.contains("broker down"), line);
        }
    }

    /** The answer of a traced call carries the function's span, so the caller's next step has a parent. */
    @Test
    void theAnswerOfATracedCallCarriesTheSpan() {
        MockProducer<String, byte[]> producer = heldProducer();
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        EventEnvelope traced = request(route, replyTo, "traced").setTrace(TRACE_ID, "POST /api/delivery/test");
        EventEmitter.getInstance().send(traced);
        assertTrue(await(() -> producer.history().size() == 1));
        assertTrue(producer.completeNext());
        assertTrue(answers.await(1), "the caller was not answered");
        EventEnvelope answer = answers.received.getFirst();
        assertEquals(200, answer.getStatus());
        assertEquals(TRACE_ID, answer.getTraceId());
        assertNotNull(answer.getSpanId(), "the answer carries no span");
        assertTrue(answer.getExecutionTime() >= 0);
    }

    /**
     * An APM agent's view (a live invocation observer). The agent's hop ends when the function returns, as it
     * must on the worker's thread. The answer on delivery is sent inside the continuation of that hop, on the
     * thread that learns of the delivery, so the answer is linked to the hop and the caller's next step stays
     * in the agent's trace.
     */
    @Test
    void anAgentsHopIsResumedForTheAnswerOnDelivery() {
        MockProducer<String, byte[]> producer = heldProducer();
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        Hops hops = observe(route);
        EventEmitter.getInstance().send(request(route, replyTo, "observed").setTrace(TRACE_ID, "POST /api/test"));
        assertTrue(await(() -> producer.history().size() == 1));
        assertTrue(hops.await("end"), "the hop did not end when the function returned: " + hops.seen);
        assertEquals(List.of("begin", "detach", "end"), List.copyOf(hops.seen));
        assertTrue(producer.completeNext());
        assertTrue(answers.await(1), "the caller was not answered");
        assertTrue(hops.await("resumed-end"), "the continuation was not closed: " + hops.seen);
        assertEquals(List.of("begin", "detach", "end", "resume", "resumed-end"), List.copyOf(hops.seen));
        assertEquals("continuation", answers.received.getFirst().getTag(HOP_TAG),
                "the answer was sent outside the hop's continuation");
    }

    /** A failed delivery is the continuation's error, so the agent shows the failure on the hop. */
    @Test
    void anAgentsContinuationCarriesAFailedDelivery() {
        MockProducer<String, byte[]> producer = heldProducer();
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        Hops hops = observe(route);
        EventEmitter.getInstance().send(request(route, replyTo, "observed").setTrace(TRACE_ID, "POST /api/test"));
        assertTrue(await(() -> producer.history().size() == 1));
        assertTrue(producer.errorNext(new IllegalStateException("broker down")));
        assertTrue(answers.await(1), "the caller was not answered");
        assertTrue(hops.await("resumed-end"), "the continuation was not closed: " + hops.seen);
        assertEquals(List.of("begin", "detach", "end", "resume", "resumed-error: broker down", "resumed-end"),
                List.copyOf(hops.seen));
        assertEquals(500, answers.received.getFirst().getStatus());
    }

    /** A record refused at hand-over is answered by the worker; the continuation is closed, never left open. */
    @Test
    void anAgentsContinuationIsClosedWhenTheHandOverThrows() {
        MockProducer<String, byte[]> producer = heldProducer();
        producer.sendException = new IllegalStateException("producer is closed");
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        Hops hops = observe(route);
        EventEmitter.getInstance().send(request(route, replyTo, "observed").setTrace(TRACE_ID, "POST /api/test"));
        assertTrue(answers.await(1), "the caller was not told of the refused record");
        assertTrue(hops.await("end"), "the hop did not end: " + hops.seen);
        assertEquals(1, hops.seen.stream().filter("resume"::equals).count(), "the hop: " + hops.seen);
        assertTrue(hops.seen.contains("resumed-end"), "the continuation was left open: " + hops.seen);
        assertEquals(1, answers.received.size());
    }

    /** Without a reply address there is no answer to send, so nothing is resumed. */
    @Test
    void anAgentsHopIsNotDetachedWithoutAReplyAddress() {
        MockProducer<String, byte[]> producer = heldProducer();
        String route = register(new TestNotification(producer), 1);
        Hops hops = observe(route);
        EventEmitter.getInstance().send(request(route, null, null).setTrace(TRACE_ID, "POST /api/test"));
        assertTrue(await(() -> producer.history().size() == 1));
        assertTrue(hops.await("end"));
        assertTrue(producer.completeNext());
        Utility.getInstance().sleep(200);
        assertEquals(List.of("begin", "end"), List.copyOf(hops.seen));
    }

    /**
     * A call that is no request-response, as a flow's task is: the function writes its own trace record, when
     * the delivery is known and with the time until then. The worker, which returned long before, writes none.
     */
    @Test
    @SuppressWarnings("unchecked")
    void theTraceRecordOfACallWithAReplyAddressIsWrittenOnDelivery() {
        MockProducer<String, byte[]> producer = heldProducer();
        Answers answers = new Answers();
        String replyTo = register(answers, 5);
        String route = register(new TestNotification(producer), 1);
        String traceId = Utility.getInstance().getUuid();
        List<MultiLevelMap> records = new CopyOnWriteArrayList<>();
        LambdaFunction forwarder = (headers, input, instance) -> {
            MultiLevelMap written = new MultiLevelMap((Map<String, Object>) input);
            if (traceId.equals(written.getElement("trace.id")) && route.equals(written.getElement("trace.service"))) {
                records.add(written);
            }
            return null;
        };
        Platform.getInstance().registerPrivate(TRACE_FORWARDER, forwarder, 1);
        routes.add(TRACE_FORWARDER);
        EventEmitter.getInstance().send(request(route, replyTo, "recorded").setTrace(traceId, "POST /api/test"));
        assertTrue(await(() -> producer.history().size() == 1));
        Utility.getInstance().sleep(HOLD_MS);
        assertEquals(0, records.size(), "the record was written before the delivery was known: "
                + records.stream().map(MultiLevelMap::getMap).toList());
        assertTrue(producer.completeNext());
        assertTrue(await(() -> !records.isEmpty()), "no trace record was written on delivery");
        Utility.getInstance().sleep(200);
        assertEquals(1, records.size(), "the function's execution has one record");
        MultiLevelMap written = records.getFirst();
        assertEquals(true, written.getElement("trace.success"));
        assertEquals(200, written.getElement("trace.status"));
        assertTrue(written.getElement("trace.exec_time") instanceof Number time && time.floatValue() >= HOLD_MS,
                "the record's time is not the time until the delivery: " + written.getElement("trace.exec_time"));
        assertTrue(answers.await(1), "the caller was not answered");
    }
}
