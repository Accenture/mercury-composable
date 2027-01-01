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

package org.platformlambda.automation.models;

import io.vertx.core.http.HttpServerRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.Platform;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongConsumer;

@SuppressWarnings("java:S1104")
public class AsyncContextHolder {

    /**
     * A context is ended this long after its timeout. It is never ended before the timeout,
     * and a deadline of the same length inside the request answers first, in its own words:
     * a flow takes the endpoint's timeout as its own.
     */
    public static final long TIMEOUT_GRACE = 100L;
    private static final long NO_TIMER = -1L;

    public final HttpServerRequest request;
    // how long the context may be idle, and when it was last used. Atomic: the deadline's
    // timer reads both on an event loop, and a function's thread writes them
    public final AtomicLong timeout = new AtomicLong(30 * 1000L);
    public final AtomicLong lastAccess = new AtomicLong(System.currentTimeMillis());
    public String url;
    public String resHeaderId;
    public String accept;
    public String method;
    public String cidHeaderName;
    public String businessCorrelationId;
    // present when the response is a multi-shot event stream (x-event-stream)
    public EventStreamState eventStream;
    // the dedicated reply lane checked out for a streaming endpoint; atomic because
    // the deadline's timer reads it from another thread; returned to the pool at context close
    public final AtomicReference<String> streamLane = new AtomicReference<>();
    // set when this context serves an Event-over-HTTP streaming relay (/api/event):
    // stream events render as the envelope-mode wire dialect in the requester's format
    public final AtomicReference<EventEnvelope.Format> envelopeStreamFormat = new AtomicReference<>();
    private final AtomicBoolean laneReleased = new AtomicBoolean(false);
    // request receipt - the start of the edge's round-trip span (wall clock for the
    // record's start time, monotonic clock for its duration)
    public final long startTime = System.currentTimeMillis();
    private final long startNanos = System.nanoTime();
    // the edge's trace context when the endpoint is traced: the round-trip span minted at
    // receipt (the first function's parent) and the inbound traceparent's span as its parent
    public final AtomicReference<String> traceId = new AtomicReference<>();
    public final AtomicReference<String> tracePath = new AtomicReference<>();
    public final AtomicReference<String> spanId = new AtomicReference<>();
    public final AtomicReference<String> parentSpanId = new AtomicReference<>();
    // a failure surfaced while producing the response (an edge error, the deadline's
    // timeout, an in-band stream failure) - reported on the round-trip record
    public final AtomicInteger errorStatus = new AtomicInteger(0);
    public final AtomicReference<String> error = new AtomicReference<>();
    // data segments the reply lane rendered for a streaming response - the lane annotates
    // its terminal record with this count ("frames")
    public final AtomicLong dataFrames = new AtomicLong(0);
    // the deadline of this context: one timer of its own, started by the edge when the
    // context opens and stopped when it closes. The three fields are guarded by the lock
    private final ReentrantLock timerLock = new ReentrantLock();
    private long timerId = NO_TIMER;
    private long timerGeneration = 0;
    private LongConsumer expiry;

    public AsyncContextHolder(HttpServerRequest request) {
        this.request = request;
    }

    /**
     * Bind the edge's trace context (a traced endpoint) to this request
     *
     * @param traceId of the request
     * @param tracePath METHOD /path
     * @param spanId the round-trip span minted at receipt
     * @param parentSpanId the inbound traceparent's span, if any
     */
    public void setTrace(String traceId, String tracePath, String spanId, String parentSpanId) {
        this.traceId.set(traceId);
        this.tracePath.set(tracePath);
        this.spanId.set(spanId);
        this.parentSpanId.set(parentSpanId);
    }

    /**
     * Record a failure for the round-trip record (the first one wins)
     *
     * @param status HTTP-style status
     * @param message error text
     */
    public void markError(int status, String message) {
        if (errorStatus.compareAndSet(0, status)) {
            error.set(message);
        }
    }

    /**
     * Elapsed time since receipt in milliseconds, to 3 decimal places
     *
     * @return elapsed ms
     */
    public double elapsedMs() {
        return Math.round((System.nanoTime() - startNanos) / 1_000.0) / 1_000.0;
    }

    /**
     * Set how long this context may be idle. A deadline that is being watched moves with it.
     *
     * @param timeout in milliseconds
     * @return this
     */
    public AsyncContextHolder setTimeout(long timeout) {
        timerLock.lock();
        try {
            this.timeout.set(timeout);
            if (expiry != null) {
                startTimer();
            }
        } finally {
            timerLock.unlock();
        }
        return this;
    }

    /**
     * Start the deadline of this context. The task runs when the context has been idle for
     * its timeout and the grace, with the idle time in milliseconds, on a timer of this
     * context alone - so a request is ended at its own deadline, and not at the next round of
     * a periodic check.
     * <p>
     * A touch moves the deadline and sets no timer: a timer that fires before the deadline
     * is set again for what is left. A task that leaves the context open runs again after
     * another idle period.
     *
     * @param whenExpired what ends the request
     */
    public void watch(LongConsumer whenExpired) {
        timerLock.lock();
        try {
            this.expiry = whenExpired;
            startTimer();
        } finally {
            timerLock.unlock();
        }
    }

    /**
     * Stop the deadline of this context: the context is closed.
     */
    public void unwatch() {
        timerLock.lock();
        try {
            this.expiry = null;
            timerGeneration++;
            cancelTimer();
        } finally {
            timerLock.unlock();
        }
    }

    /**
     * Set the timer for what is left of the idle period. The lock is held.
     */
    private void startTimer() {
        cancelTimer();
        final long generation = ++timerGeneration;
        long wait = Math.max(1L, lastAccess.get() + timeout.get() + TIMEOUT_GRACE - System.currentTimeMillis());
        timerId = Platform.getInstance().getVertx().setTimer(wait, t -> timerFired(generation));
    }

    private void cancelTimer() {
        if (timerId != NO_TIMER) {
            Platform.getInstance().getVertx().cancelTimer(timerId);
            timerId = NO_TIMER;
        }
    }

    /**
     * A timer fired. One that a later setting or the close has replaced does nothing.
     *
     * @param generation of the timer
     */
    private void timerFired(long generation) {
        final LongConsumer task;
        final long idle;
        timerLock.lock();
        try {
            if (expiry == null || generation != timerGeneration) {
                return;
            }
            timerId = NO_TIMER;
            long now = System.currentTimeMillis();
            idle = now - lastAccess.get();
            if (idle < timeout.get() + TIMEOUT_GRACE) {
                // touched since the timer was set
                startTimer();
                return;
            }
            task = expiry;
            // the task closes the context, which stops the deadline. If it leaves the
            // context open - a stream's lane that did not take the timeout - it runs again
            lastAccess.set(now);
            startTimer();
        } finally {
            timerLock.unlock();
        }
        task.accept(idle);
    }

    public AsyncContextHolder setUrl(String url) {
        this.url = url;
        return this;
    }

    public AsyncContextHolder setResHeaderId(String resHeaderId) {
        this.resHeaderId = resHeaderId;
        return this;
    }

    public AsyncContextHolder setMethod(String method) {
        this.method = method;
        return this;
    }

    public AsyncContextHolder setAccept(String accept) {
        this.accept = accept;
        return this;
    }

    public void setCorrelation(String cidHeaderName, String businessCorrelationId) {
        this.cidHeaderName = cidHeaderName;
        this.businessCorrelationId = businessCorrelationId;
    }

    public void touch() {
        lastAccess.set(System.currentTimeMillis());
    }

    /**
     * Claim the one-time right to return this context's reply lane to the pool.
     * The atomic claim lets a dynamic lane binding race safely with a concurrent
     * context close - whichever side runs second performs the release, exactly once.
     *
     * @return the lane to release, or null when there is none, or it was already claimed
     */
    public String claimLaneRelease() {
        String lane = streamLane.get();
        return lane != null && laneReleased.compareAndSet(false, true) ? lane : null;
    }
}
