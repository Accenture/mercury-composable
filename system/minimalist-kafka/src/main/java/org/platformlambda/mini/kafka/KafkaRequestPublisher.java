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
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.PartitionInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Thread-safe wrapper around a Kafka producer, shared as a singleton by {@code
 * simple.kafka.notification}. The record is sent <b>eagerly</b> (send is issued before the returned
 * {@link Mono} is subscribed), and the {@code Mono<Void>} completes when the broker acknowledges the
 * record or errors when the send fails. This lets a caller that cares - e.g. a synchronous REST facade -
 * await delivery and fail-fast on a publishing failure, while a drop-n-forget caller can simply ignore the
 * Mono (the record is still sent).
 *
 * <p>A delivery failure (e.g. broker unreachable past {@code delivery.timeout.ms}) is logged in the client's
 * delivery callback, once for each record, so a failed publishing is visible whether or not anyone observes
 * the Mono or gave a callback of their own.</p>
 */
public class KafkaRequestPublisher implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(KafkaRequestPublisher.class);

    private final Producer<String, byte[]> producer;
    /** Records handed to the client whose delivery callback has not fired yet. */
    private final AtomicInteger inFlight = new AtomicInteger();
    /** Records whose delivery callback reported a failure (a forced close fails the unsent ones). */
    private final AtomicInteger failed = new AtomicInteger();

    public KafkaRequestPublisher(Producer<String, byte[]> producer) {
        this.producer = producer;
    }

    /**
     * Send a message eagerly and return a {@link Mono} that completes on broker acknowledgement (or errors
     * on a delivery failure). Send is issued immediately, so a caller that ignores the Mono still
     * publishes; a caller that subscribes (e.g. via the composable function machinery) observes success or
     * failure and can react - the basis for fail-fast on the synchronous request path.
     *
     * @param topic destination topic (required).
     * @param partition target partition, or {@code null} to let the configured partitioner choose
     *                  (by default {@link SimpleRandomPartitioner} - uniform random distribution).
     * @param headers Kafka record headers, already byte[]-encoded; may be {@code null}.
     * @param body message body.
     * @return a {@code Mono<Void>} that completes when the broker acknowledges, or errors on failure.
     */
    public Mono<Void> publish(String topic, Integer partition, Map<String, byte[]> headers, byte[] body) {
        // send eagerly; bridge the delivery callback to a future the Mono observes
        CompletableFuture<Void> ack = new CompletableFuture<>();
        publish(topic, partition, headers, body, failure -> {
            if (failure != null) {
                ack.completeExceptionally(failure);
            } else {
                ack.complete(null);
            }
        });
        return Mono.fromFuture(ack);
    }

    /**
     * Send a message and call back once, when its delivery is known. The record is handed to the Kafka client
     * before this method returns; the client keeps it in its buffer and sends it with others, and this method
     * waits only when that buffer is full (up to {@code max.block.ms}). A failed delivery is logged here.
     *
     * @param topic destination topic (required).
     * @param partition target partition, or {@code null} to let the configured partitioner choose.
     * @param headers Kafka record headers, already byte[]-encoded; may be {@code null}.
     * @param body message body.
     * @param delivered called once: with {@code null} when the broker has acknowledged the record, or with the
     *                  failure. It runs on the Kafka client's I/O thread, or on the calling thread when the
     *                  client refuses the record at once, so it must not wait.
     */
    public void publish(String topic, Integer partition, Map<String, byte[]> headers, byte[] body,
                        Consumer<Throwable> delivered) {
        ProducerRecord<String, byte[]> producerRecord = new ProducerRecord<>(topic, partition, null, body);
        if (headers != null) {
            headers.forEach((key, value) -> producerRecord.headers().add(key, value));
        }
        send(producerRecord, (metadata, exception) -> {
            if (exception != null) {
                log.error("Failed to publish to topic {}: {}", topic, exception.getMessage());
            }
            delivered.accept(exception);
        });
    }

    /**
     * Obtain partition metadata for a topic from the producer's own metadata view - no AdminClient
     * involved. The first call for a topic not yet in the client's metadata cache blocks up to
     * {@code max.block.ms} fetching it; subsequent calls are served from the cache, which the client
     * refreshes in the background (every {@code metadata.max.age.ms}).
     *
     * <p>Partition ids are contiguous {@code 0..size-1}, so the returned list's size bounds an
     * application-supplied partition number - e.g. a routing function validating an encoded partition
     * header before publishing with an explicit partition. Validating up front matters: an
     * out-of-range explicit partition does not fail fast on send - the producer blocks up to
     * {@code max.block.ms} waiting for that partition to appear in metadata, then errors. A stale
     * cache is conservative for this check, because a partition count only ever grows.</p>
     *
     * <p>Cautions: throws Kafka's unchecked {@link org.apache.kafka.common.errors.TimeoutException}
     * when metadata cannot be obtained within {@code max.block.ms} (e.g. the topic does not exist and
     * auto-creation is off); and on brokers with {@code auto.create.topics.enable=true}, requesting
     * metadata for a nonexistent topic may <b>create</b> it - mind topic-name typos in routing code.</p>
     *
     * @param topic name
     * @return partition metadata for the topic
     */
    public List<PartitionInfo> partitions(String topic) {
        return producer.partitionsFor(topic);
    }

    /**
     * Publish a message and block until the broker acknowledges it (or the timeout elapses). Unlike
     * {@link #publish}, this confirms durability and <b>throws on failure</b> - used for the dead-letter
     * path, where the caller must know the message is safely stored before committing the consumer offset.
     *
     * @throws ExecutionException if the broker rejected the record (e.g. the topic does not exist)
     * @throws TimeoutException   if no acknowledgement arrived within {@code timeoutMs}
     */
    public void publishSync(String topic, Integer partition, Map<String, byte[]> headers, byte[] body,
                            long timeoutMs) throws ExecutionException, InterruptedException, TimeoutException {
        publishSync(topic, partition, null, headers, body, timeoutMs);
    }

    /**
     * Publish a keyed message and block until the broker acknowledges it (or the timeout elapses). The
     * dead-letter path uses it to keep the original record's key, so a keyed record lands on the partition
     * its key hashes to and a reprocessor reads the key where the producer put it.
     *
     * @param key the record key, or {@code null} for a keyless record
     * @throws ExecutionException if the broker rejected the record (e.g. the topic does not exist)
     * @throws TimeoutException   if no acknowledgement arrived within {@code timeoutMs}
     */
    public void publishSync(String topic, Integer partition, String key, Map<String, byte[]> headers, byte[] body,
                            long timeoutMs) throws ExecutionException, InterruptedException, TimeoutException {
        ProducerRecord<String, byte[]> producerRecord = new ProducerRecord<>(topic, partition, key, body);
        if (headers != null) {
            headers.forEach((name, value) -> producerRecord.headers().add(name, value));
        }
        send(producerRecord, (metadata, exception) -> { }).get(timeoutMs, TimeUnit.MILLISECONDS);
    }

    /**
     * Hand a record to the client, counting it in flight until its delivery callback fires (delivered or failed).
     * A client that refuses the record outright (closed, or a serialization failure) is not counted.
     */
    private Future<RecordMetadata> send(ProducerRecord<String, byte[]> producerRecord, Callback callback) {
        inFlight.incrementAndGet();
        try {
            return producer.send(producerRecord, (metadata, exception) -> {
                inFlight.decrementAndGet();
                if (exception != null) {
                    failed.incrementAndGet();
                }
                callback.onCompletion(metadata, exception);
            });
        } catch (RuntimeException e) {
            inFlight.decrementAndGet();
            throw e;
        }
    }

    /**
     * Records handed to the client whose delivery callback has not fired yet.
     *
     * @return the in-flight count
     */
    public int inFlight() {
        return inFlight.get();
    }

    /**
     * Close the producer, waiting up to {@code grace} for its buffered records to be acknowledged - the shutdown
     * path ({@link KafkaRuntime#shutdown()}). When the grace ends first, the client fails the records still
     * unsent or unacknowledged; those are reported so a stopping process can say what it left behind instead
     * of waiting on a dead broker past its termination grace.
     *
     * @param grace how long to wait for the acknowledgements
     * @return how many records were not delivered - 0 when every buffered record was acknowledged
     */
    public int closeWithin(Duration grace) {
        int failedBefore = failed.get();
        producer.close(grace);
        return failed.get() - failedBefore + inFlight.get();
    }

    /**
     * Close the producer within {@link KafkaRuntime#SHUTDOWN_GRACE}; the undelivered count, if any, is available
     * through {@link #closeWithin(Duration)}.
     */
    @Override
    public void close() {
        closeWithin(KafkaRuntime.SHUTDOWN_GRACE);
    }
}
