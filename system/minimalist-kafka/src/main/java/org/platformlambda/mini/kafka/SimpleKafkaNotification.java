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

import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.annotations.KernelThreadRunner;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TraceInfo;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.serializers.SimpleMapper;
import org.platformlambda.core.spi.InvocationContinuation;
import org.platformlambda.core.spi.InvocationObservers;
import org.platformlambda.core.spi.InvocationScope;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.system.WorkerHandler;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.W3cTrace;
import org.platformlambda.mini.kafka.schema.ResolvedSchema;
import org.platformlambda.mini.kafka.schema.SchemaCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kafka Notification Function - a minimalist composable function that publishes a Post Office event to a
 * Kafka topic. It reads the {@code topic} header (required) and the optional {@code partition} header
 * for routing, forwards every other event header as a Kafka header (byte[]), and uses the event body as
 * the Kafka message body - byte[] verbatim, or a Map/List automatically serialized to JSON bytes (see
 * {@link #toBytes}, the outbound symmetry of the flow adapter's inbound {@code serializer: 'json'};
 * NON-schema topics only - the schema-registry path keeps its byte[] JSON-document contract).
 * It wraps the shared, thread-safe {@link KafkaRequestPublisher} singleton.
 *
 * <p><b>Trace propagation.</b> Rather than forwarding the caller's (now-stale) traceparent, it stamps a
 * fresh W3C {@code traceparent} built from this function's <i>own</i> current span. Therefore, the consuming side
 * adopts this span as the parent of the next hop - keeping the trace continuous across the Kafka boundary.
 * A live invocation observer's tags for the outgoing message travel too, as {@link KafkaHeaders#OBSERVER_TAG_PREFIX}
 * headers, so an APM agent's trace continues on the consuming side.</p>
 *
 * <p>byte[] is the wire form for headers and body so no custom Kafka serializer/deserializer is needed.
 * This is the minimalist building block; richer encodings (e.g. a Confluent Schema Registry) layer on
 * top, and the Map/List JSON convenience above is plain SimpleMapper - not a Kafka serde.</p>
 *
 * <p><b>The worker is free once the record is with the Kafka client, and the function answers its caller
 * itself.</b> It is an event interceptor: it hands the record to the client, which keeps it in its buffer and
 * sends it with others, and returns, so the worker takes the next event without waiting for a broker. A caller
 * that gave a reply address - {@code po.request}, or a flow's task - is answered from the client's delivery
 * callback, with an empty body when the broker has acknowledged the record or with the failure as an error. So
 * such a caller learns whether the publishing succeeded, a publishing failure reaches a flow's exception
 * handler, and the number of records in flight is bounded by the client's buffer ({@code buffer.memory}; a
 * full buffer holds the worker up to {@code max.block.ms}) and not by the number of workers. A caller without
 * a reply address ({@code po.send}) is not answered; a failed delivery is in the log either way.</p>
 *
 * <p><b>{@code kafka.publishing.answer.on.delivery} (default {@code true}).</b> With {@code false} a caller is
 * answered as soon as the Kafka client has accepted the record, without waiting for the broker: the fastest
 * path for bulk work whose sender awaits each answer, since the sender is then slowed only by the client's
 * buffer. A record that the client refuses at once is still answered with its error; a delivery that fails
 * later is logged and its caller is not told. See {@link #answerOnDelivery()}.</p>
 *
 * <p><b>{@code @KernelThreadRunner}.</b> When the Schema Registry is used, this function builds Confluent
 * serializers, which use {@code synchronized} internally and are not thread-safe. Running on a kernel thread
 * (rather than a virtual thread) avoids pinning a virtual-thread carrier on those {@code synchronized}
 * sections, and each worker instance is single-flight. Therefore, each instance keeps its <b>own</b>
 * {@link SchemaCodec.Encoder} (in {@link #encoders}, keyed by instance), guaranteeing a Confluent serializer
 * is never touched by two threads at once.</p>
 *
 * <p><b>Keep the worker pool small.</b> Because {@code @KernelThreadRunner} puts each instance on a (scarce)
 * kernel thread rather than a virtual thread, keep {@code instances} low - {@code 5} is the default here.
 * A worker is held only while it prepares a record and hands it to the client, so a handful of workers sustain
 * high throughput while holding kernel-thread usage down. Raise it only if profiling shows the publishing path
 * is genuinely the bottleneck.</p>
 *
 * <p><b>Extension seam.</b> The publisher, schema codec, and outbound header names are resolved through
 * protected accessors, so a library that connects to an additional Kafka cluster (e.g. twin-kafka's
 * {@code secondary.kafka.notification}) can subclass this function and override only those accessors -
 * the routing, header propagation, trace stamping, and Confluent serialization logic is shared. A subclass is
 * an event interceptor too, since {@code @EventInterceptor} is inherited.</p>
 */
@EventInterceptor
@KernelThreadRunner
@PreLoad(route = SimpleKafkaNotification.ROUTE, instances = 5)
public class SimpleKafkaNotification implements TypedLambdaFunction<EventEnvelope, Void> {
    private static final Logger log = LoggerFactory.getLogger(SimpleKafkaNotification.class);

    /** The route this function registers under. */
    public static final String ROUTE = "simple.kafka.notification";
    /**
     * The application property that says when a caller is answered: {@code true} (default) when the broker has
     * acknowledged its record, {@code false} as soon as the Kafka client has accepted it.
     */
    public static final String ANSWER_ON_DELIVERY = "kafka.publishing.answer.on.delivery";
    private static final boolean ANSWER_ON_DELIVERY_SETTING = !"false".equalsIgnoreCase(
            AppConfigReader.getInstance().getProperty(ANSWER_ON_DELIVERY, "true").trim());

    // Read-only reserved headers injected by the framework; never forwarded to Kafka as raw headers.
    private static final String MY_ROUTE = "my_route";
    private static final String MY_TRACE_ID = "my_trace_id";
    private static final String MY_TRACE_PATH = "my_trace_path";
    private static final String MY_CORRELATION_ID = "my_correlation_id";
    // Configurable outbound business correlation-id header (default "cid").
    private static final String BUSINESS_CORRELATION_ID_HEADER = AppConfigReader.getInstance()
            .getProperty("kafka.correlation.id.header", KafkaHeaders.CORRELATION_ID);
    // Optional outbound trace-id header (unset by default): when configured, the current trace-id is
    // stamped under this name ALONGSIDE the W3C traceparent, for legacy downstream consumers that read a
    // proprietary trace-id header instead of parsing traceparent.
    private static final String TRACE_ID_HEADER = AppConfigReader.getInstance()
            .getProperty("kafka.trace.id.header");
    // Configurable traceparent header name (default "traceparent"): when customized, the W3C trace
    // context is stamped under BOTH names, for an intermediary or downstream convention that does not
    // handle the standard header.
    private static final String TRACEPARENT_HEADER = AppConfigReader.getInstance()
            .getProperty("kafka.traceparent.header", W3cTrace.TRACEPARENT);

    // one Encoder per worker instance (an instance is single-flight) -> owner-confined Confluent serializers.
    private final ConcurrentMap<Integer, SchemaCodec.Encoder> encoders = new ConcurrentHashMap<>();

    /** The publisher for the target cluster - twin-kafka overrides this for its secondary cluster. */
    protected KafkaRequestPublisher publisher() {
        return KafkaRuntime.publisher();
    }

    /** The schema codec for the target cluster's registry, or null when schema features are off. */
    protected SchemaCodec schemaCodec() {
        return KafkaRuntime.schemaCodec();
    }

    /** The outbound business correlation-id header name (default from kafka.correlation.id.header). */
    protected String correlationIdHeader() {
        return BUSINESS_CORRELATION_ID_HEADER;
    }

    /** The optional outbound trace-id header name (default from kafka.trace.id.header), or null. */
    protected String traceIdHeader() {
        return TRACE_ID_HEADER;
    }

    /** The traceparent header name (default "traceparent", from kafka.traceparent.header). */
    protected String traceparentHeader() {
        return TRACEPARENT_HEADER;
    }

    /** The registry-url application property named in error messages (for accurate diagnostics). */
    protected String registryUrlKey() {
        return "schema.registry.url";
    }

    /**
     * Whether a caller is answered when the broker has acknowledged its record ({@code true}, from
     * {@code kafka.publishing.answer.on.delivery}) or as soon as the Kafka client has accepted it
     * ({@code false}) - twin-kafka overrides with its secondary key.
     */
    protected boolean answerOnDelivery() {
        return ANSWER_ON_DELIVERY_SETTING;
    }

    /** The producer opt-out property named in error messages - twin-kafka overrides with its secondary key. */
    protected String producerEnabledKey() {
        return KafkaClientConfig.PRODUCER_ENABLED;
    }

    /**
     * The target cluster's publisher, or a loud failure when that cluster's producer is switched off.
     *
     * <p>The function stays REGISTERED when the producer is disabled, so a flow that publishes anyway
     * fails with the setting that caused it rather than a "route not found" that sends the developer
     * hunting through flow YAML. Called at the publish site, after every input check, so a caller's
     * own mistake is never masked by this environment condition.</p>
     */
    private KafkaRequestPublisher requirePublisher() {
        KafkaRequestPublisher publisher = publisher();
        if (publisher == null) {
            throw new IllegalStateException("Kafka producer is disabled (" + producerEnabledKey()
                    + "=false); cannot publish");
        }
        return publisher;
    }

    // resource: the publisher is the process-wide shared singleton owned by KafkaRuntime,
    // not a resource this function opens - closing it here would tear it down for everyone
    @SuppressWarnings("resource")
    @Override
    public Void handleEvent(Map<String, String> headers, EventEnvelope input, int instance) {
        Object body = input.getRawBody();
        String topic = headers.get(KafkaHeaders.TOPIC);
        if (topic == null) {
            throw new IllegalArgumentException("Missing '" + KafkaHeaders.TOPIC + "' header");
        }
        Integer partition = parsePartition(headers.get(KafkaHeaders.PARTITION));
        Map<String, byte[]> kafkaHeaders = new HashMap<>();
        headers.forEach((key, value) -> {
            if (isPropagatableHeader(key)) {
                kafkaHeaders.put(key, value.getBytes(StandardCharsets.UTF_8));
            }
        });
        // propagate the business correlation-id under the configured header; an explicitly mapped value
        // wins over the flow's correlation-id (model.cid, carried as the my_correlation_id reserved header).
        String cidHeader = correlationIdHeader();
        String businessCorrelationId = headers.getOrDefault(cidHeader, headers.get(MY_CORRELATION_ID));
        if (businessCorrelationId != null) {
            kafkaHeaders.put(cidHeader, businessCorrelationId.getBytes(StandardCharsets.UTF_8));
        }
        PostOffice po = new PostOffice(headers, instance);
        String traceparent = currentTraceparent(po);
        if (traceparent != null) {
            kafkaHeaders.put(W3cTrace.TRACEPARENT, traceparent.getBytes(StandardCharsets.UTF_8));
            // when a custom traceparent header name is configured, stamp the same value under that
            // name too, for an intermediary or downstream convention that does not handle the standard
            String customTraceparent = traceparentHeader();
            if (!W3cTrace.TRACEPARENT.equalsIgnoreCase(customTraceparent)) {
                kafkaHeaders.put(customTraceparent, traceparent.getBytes(StandardCharsets.UTF_8));
            }
        }
        // when the trace-id header is configured, also stamp the trace-id under that name for legacy
        // downstream consumers; an explicitly mapped value wins over the flow's trace-id (my_trace_id).
        String traceHeader = traceIdHeader();
        if (traceHeader != null) {
            String traceId = headers.getOrDefault(traceHeader, headers.get(MY_TRACE_ID));
            if (traceId != null) {
                kafkaHeaders.put(traceHeader, traceId.getBytes(StandardCharsets.UTF_8));
            }
        }
        // A live invocation observer (an APM agent's SDK) tags this outgoing message as it tags an event.
        // The flow adapter on the consuming side restores the tags, so the agent's trace crosses Kafka
        InvocationObservers.export(topic, po.getTraceId(), po.getTracePath()).forEach((key, value) ->
                kafkaHeaders.put(KafkaHeaders.OBSERVER_TAG_PREFIX + key, value.getBytes(StandardCharsets.UTF_8)));
        byte[] payload = encode(topic, headers, body, instance);
        // checked last: every caller-input error (missing topic, a non-byte[] schema document) is the
        // caller's own mistake and must surface ahead of an environment condition
        KafkaRequestPublisher publisher = requirePublisher();
        // this execution's trace context and its start, captured on the worker thread: the answer is sent
        // after this method has returned, and by then the context cannot be looked up
        Answer answer = Answer.of(po.getTrace(), input, headers.get(MY_ROUTE), answerOnDelivery());
        answer.publish(publisher, topic, partition, kafkaHeaders, payload);
        return null;
    }

    /**
     * The answer to one call: its caller, the trace context of its execution, and the moment it arrived.
     * <p>
     * This function answers after its worker has returned, so no worker stamps the answer. The answer carries
     * this execution's annotations, its span and the time the call took, as the answer of any other function
     * does: the trace record of a request-response call is written from them. For a call that is no
     * request-response and is answered on delivery, the function writes the trace record itself at that
     * moment, with the time until the delivery was known, in place of the record the worker would have
     * written when it returned. An answer is sent once.
     * <p>
     * A live invocation observer (an APM agent's SDK) sees the answer as it sees the answer of a function that
     * returns a Mono: the hop ends when this function returns, and an answer on delivery leaves inside the
     * hop's continuation, on the thread that learns of the delivery. An answer at hand-over leaves inside the
     * hop itself.
     */
    private static final class Answer {
        private final TraceInfo trace;
        private final EventEnvelope request;
        private final String route;
        private final boolean ownRecord;
        private final boolean onDelivery;
        // the worker's thread and the observer's scope on it, for an answer that leaves at hand-over
        private final Thread worker = Thread.currentThread();
        private final InvocationScope hop;
        // the observer's continuation, for an answer that leaves on delivery
        private final InvocationContinuation continuation;
        private final long begin = System.nanoTime();
        private final AtomicBoolean sent = new AtomicBoolean(false);

        private Answer(TraceInfo trace, EventEnvelope request, String route, boolean ownRecord,
                       boolean onDelivery) {
            this.trace = trace;
            this.request = request;
            this.route = route;
            this.ownRecord = ownRecord;
            this.onDelivery = onDelivery;
            this.hop = InvocationObservers.current();
            this.continuation = onDelivery && request.getReplyTo() != null
                                    ? InvocationObservers.detach(hop) : null;
        }

        static Answer of(TraceInfo trace, EventEnvelope request, String route, boolean onDelivery) {
            // the record of a request-response call is written by the caller, from the answer, and a call
            // that is answered at hand-over leaves its record to the worker
            boolean ownRecord = onDelivery && trace != null && trace.id != null && trace.path != null
                                    && request.getTag(EventEmitter.RPC) == null;
            if (ownRecord) {
                trace.deferRecord();
            }
            return new Answer(trace, request, route, ownRecord, onDelivery);
        }

        /**
         * Hand the record to the Kafka client. The caller is answered when the client knows the delivery or,
         * where the setting says so, as soon as the client has the record; a failure that the client reports
         * is answered in both cases.
         */
        void publish(KafkaRequestPublisher publisher, String topic, Integer partition,
                     Map<String, byte[]> kafkaHeaders, byte[] payload) {
            try {
                publisher.publish(topic, partition, kafkaHeaders, payload, this::delivered);
            } catch (RuntimeException e) {
                // the Kafka client refused the record by throwing, so the worker answers with the error
                cancel(e);
                throw e;
            }
            if (!onDelivery) {
                // the client has the record; a record it refused at once has been answered with its error
                send(null);
            }
        }

        private void delivered(Throwable failure) {
            if (onDelivery || failure != null) {
                send(failure);
            }
        }

        /**
         * Answer the caller, if it gave a reply address: with an empty body, or with the failure as an error.
         * Called from the Kafka client's delivery callback or from the worker thread; the first call wins.
         *
         * @param failure why the record was not delivered, or null
         */
        private void send(Throwable failure) {
            if (!sent.compareAndSet(false, true)) {
                return;
            }
            float elapsed = (float) (System.nanoTime() - begin) / EventEmitter.ONE_MILLISECOND;
            // the record first, so that it is written also when the answer cannot be delivered
            if (ownRecord) {
                WorkerHandler.recordDeferredTrace(trace, request.getFrom(), elapsed);
            }
            if (request.getReplyTo() == null) {
                return;
            }
            EventEnvelope response = response(failure).setExecutionTime(elapsed);
            String error = failure == null ? null : reason(failure);
            if (continuation != null) {
                InvocationObservers.resume(continuation, error, () -> deliver(response));
            } else if (Thread.currentThread() == worker) {
                InvocationObservers.reply(hop, error, () -> deliver(response));
            } else {
                deliver(response);
            }
        }

        /** The answer as a worker would build it: to the reply address, with this execution's trace. */
        private EventEnvelope response(Throwable failure) {
            EventEnvelope response = new EventEnvelope().setTo(request.getReplyTo()).setFrom(route)
                    .setTags(request.getTags()).setException(failure);
            if (request.getCorrelationId() != null) {
                response.setCorrelationId(request.getCorrelationId());
            }
            if (request.getTraceId() != null) {
                response.setTrace(request.getTraceId(), request.getTracePath());
            }
            if (trace != null) {
                response.setAnnotations(trace.annotations);
                if (trace.spanId != null) {
                    response.setSpanId(trace.spanId);
                }
            }
            return response;
        }

        /**
         * The function will not answer: it is about to throw, and the worker answers in its place.
         *
         * @param failure why the record was not handed over
         */
        private void cancel(Throwable failure) {
            if (sent.compareAndSet(false, true)) {
                InvocationObservers.abandon(continuation, reason(failure));
            }
        }

        private void deliver(EventEnvelope response) {
            try {
                EventEmitter.getInstance().send(response);
            } catch (RuntimeException e) {
                log.error("Unable to answer {} - {}", request.getReplyTo(), e.getMessage());
            }
        }

        private static String reason(Throwable failure) {
            return failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        }
    }

    /**
     * Outbound symmetry with the flow adapter's inbound {@code serializer: 'json'} - NON-SCHEMA topics
     * only (the caller of {@link #encode} applies this on the raw path exclusively): a Map or List body
     * from the calling application is automatically serialized to JSON bytes with the default
     * SimpleMapper. byte[] passes through verbatim (the minimalist default) and null stays null (a
     * Kafka tombstone). Anything else is rejected loudly rather than published in a surprising shape.
     * Visible for testing.
     */
    static byte[] toBytes(Object body) {
        return switch (body) {
            case null -> null;
            case byte[] bytes -> bytes;
            case Map<?, ?> map -> SimpleMapper.getInstance().getMapper().writeValueAsBytes(map);
            case List<?> list -> SimpleMapper.getInstance().getMapper().writeValueAsBytes(list);
            default -> throw new IllegalArgumentException(
                    "body must be byte[], Map or List, got " + body.getClass().getSimpleName());
        };
    }

    /**
     * When a {@code subject} header is present, serialize the body into the Confluent wire format via this
     * instance's own {@link SchemaCodec.Encoder}: the {@code subject} + {@code version} (default
     * {@code latest}) are resolved to a global schema id and type, and the body is framed with that id -
     * the schema-path body contract stays byte[] (a JSON document), unchanged. Otherwise (a NON-schema
     * topic) the body is published as raw byte[], with a Map/List auto-serialized to JSON bytes first
     * (see {@link #toBytes}) - the JSON convenience applies to non-schema-registry topics only.
     */
    private byte[] encode(String topic, Map<String, String> headers, Object body, int instance) {
        String subject = headers.get(KafkaHeaders.SUBJECT);
        if (subject == null || subject.isBlank()) {
            return toBytes(body);
        }
        if (!(body instanceof byte[] document)) {
            throw new IllegalArgumentException("body must be byte[] (a JSON document) when '"
                    + KafkaHeaders.SUBJECT + "' is set, got "
                    + (body == null ? "null" : body.getClass().getSimpleName()));
        }
        SchemaCodec codec = schemaCodec();
        if (codec == null) {
            throw new IllegalStateException("'" + KafkaHeaders.SUBJECT + "' header set but '"
                    + registryUrlKey() + "' is not configured");
        }
        String version = headers.getOrDefault(KafkaHeaders.VERSION, KafkaHeaders.DEFAULT_VERSION);
        // Resolve subject+version -> global id + type (cached); throws IllegalState/IllegalArgument on failure.
        ResolvedSchema resolved = codec.resolve(subject, version);
        // The body is the structured value to encode (for JSON, a JSON document); parse it for the serializer.
        Object value = SimpleMapper.getInstance().getMapper().readValue(document, Object.class);
        SchemaCodec.Encoder encoder = encoders.computeIfAbsent(instance, i -> codec.newEncoder());
        return encoder.serialize(topic, resolved.type(), resolved.id(), value);
    }

    /** Build a W3C traceparent from this function's current trace context (null if tracing is off). */
    private static String currentTraceparent(PostOffice po) {
        TraceInfo trace = po.getTrace();
        return trace == null ? null : W3cTrace.format(po.getTraceId(), trace.spanId);
    }

    /**
     * Whether an event header is forwarded verbatim as a Kafka header.
     * Excludes:
     * 1. routing/encoding directives (topic/partition/subject/version)
     * 2. the inbound traceparent under the standard or configured name (replaced with this hop's own span)
     * 3. the correlation-id and configured trace-id headers (stamped explicitly from the resolved values)
     * 4. the framework's read-only reserved headers (my_route / my_trace_id / my_trace_path / my_correlation_id)
     * 5. and an observer tag mapped in from an earlier message, which is stale (this hop exports its own)
     */
    private boolean isPropagatableHeader(String key) {
        return !KafkaHeaders.TOPIC.equals(key)
                && !KafkaHeaders.PARTITION.equals(key)
                && !KafkaHeaders.SUBJECT.equals(key)
                && !KafkaHeaders.VERSION.equals(key)
                && !W3cTrace.TRACEPARENT.equals(key)
                && !traceparentHeader().equals(key)
                && !correlationIdHeader().equals(key)
                && !key.equals(traceIdHeader())
                && !MY_ROUTE.equals(key)
                && !MY_TRACE_ID.equals(key)
                && !MY_TRACE_PATH.equals(key)
                && !MY_CORRELATION_ID.equals(key)
                && !key.startsWith(KafkaHeaders.OBSERVER_TAG_PREFIX);
    }

    private static Integer parsePartition(String value) {
        return value == null ? null : Integer.valueOf(value.trim());
    }
}
