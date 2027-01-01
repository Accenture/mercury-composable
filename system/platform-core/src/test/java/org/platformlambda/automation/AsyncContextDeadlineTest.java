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
import org.platformlambda.automation.models.AsyncContextHolder;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The deadline of a request context: one timer of its own, which a touch moves, a changed
 * timeout moves and the close stops. Each test reads the clock at the moment the deadline's
 * task ran.
 */
class AsyncContextDeadlineTest {
    private static final long TIMEOUT = 300L;
    private static final long GRACE = AsyncContextHolder.TIMEOUT_GRACE;
    // how late a timer may be on a busy machine
    private static final long SLACK = 1500L;

    private record Expiry(long at, long idle) { }

    private static AsyncContextHolder watched(long timeout, BlockingQueue<Expiry> expiries) {
        // the deadline never reads the request
        AsyncContextHolder holder = new AsyncContextHolder(null);
        holder.setTimeout(timeout);
        holder.watch(idle -> expiries.add(new Expiry(System.currentTimeMillis(), idle)));
        return holder;
    }

    @Test
    void theTaskRunsWhenTheContextHasBeenIdleForItsTimeout() throws InterruptedException {
        BlockingQueue<Expiry> expiries = new LinkedBlockingQueue<>();
        long started = System.currentTimeMillis();
        AsyncContextHolder holder = watched(TIMEOUT, expiries);
        Expiry expiry = expiries.poll(TIMEOUT + GRACE + SLACK, TimeUnit.MILLISECONDS);
        holder.unwatch();
        assertNotNull(expiry, "the deadline must pass");
        long waited = expiry.at() - started;
        assertTrue(waited >= TIMEOUT + GRACE, "never before the timeout and its grace: " + waited);
        assertTrue(waited < TIMEOUT + GRACE + SLACK, "at the deadline: " + waited);
        assertTrue(expiry.idle() >= TIMEOUT + GRACE, "the idle time is told: " + expiry.idle());
    }

    @Test
    void aTouchMovesTheDeadline() throws InterruptedException {
        BlockingQueue<Expiry> expiries = new LinkedBlockingQueue<>();
        AsyncContextHolder holder = watched(TIMEOUT, expiries);
        // touched for longer than the timeout, at intervals within it
        long touched = 0;
        for (int i = 0; i < 6; i++) {
            assertNull(expiries.poll(TIMEOUT / 2, TimeUnit.MILLISECONDS), "a touched context stays open");
            holder.touch();
            touched = System.currentTimeMillis();
        }
        Expiry expiry = expiries.poll(TIMEOUT + GRACE + SLACK, TimeUnit.MILLISECONDS);
        holder.unwatch();
        assertNotNull(expiry, "the deadline must pass once the context is idle");
        long afterLastTouch = expiry.at() - touched;
        assertTrue(afterLastTouch >= TIMEOUT + GRACE - 50, "counted from the last touch: " + afterLastTouch);
        assertTrue(afterLastTouch < TIMEOUT + GRACE + SLACK, "at the deadline: " + afterLastTouch);
    }

    @Test
    void aShorterTimeoutBringsTheDeadlineForward() throws InterruptedException {
        BlockingQueue<Expiry> expiries = new LinkedBlockingQueue<>();
        long started = System.currentTimeMillis();
        AsyncContextHolder holder = watched(60_000L, expiries);
        holder.setTimeout(TIMEOUT);
        Expiry expiry = expiries.poll(TIMEOUT + GRACE + SLACK, TimeUnit.MILLISECONDS);
        holder.unwatch();
        assertNotNull(expiry, "the deadline follows the new timeout, not the one it was set for");
        assertTrue(expiry.at() - started >= TIMEOUT + GRACE, String.valueOf(expiry.at() - started));
    }

    @Test
    void aLongerTimeoutMovesTheDeadlineBack() throws InterruptedException {
        BlockingQueue<Expiry> expiries = new LinkedBlockingQueue<>();
        long started = System.currentTimeMillis();
        AsyncContextHolder holder = watched(TIMEOUT, expiries);
        holder.setTimeout(3 * TIMEOUT);
        Expiry expiry = expiries.poll(3 * TIMEOUT + GRACE + SLACK, TimeUnit.MILLISECONDS);
        holder.unwatch();
        assertNotNull(expiry, "the deadline must pass");
        assertTrue(expiry.at() - started >= 3 * TIMEOUT + GRACE, String.valueOf(expiry.at() - started));
    }

    @Test
    void aClosedContextHasNoDeadline() throws InterruptedException {
        BlockingQueue<Expiry> expiries = new LinkedBlockingQueue<>();
        AsyncContextHolder holder = watched(TIMEOUT, expiries);
        holder.unwatch();
        assertNull(expiries.poll(TIMEOUT + GRACE + 400, TimeUnit.MILLISECONDS),
                "the task of a closed context does not run");
        // and a timeout that is set later does not start one
        holder.setTimeout(50L);
        assertNull(expiries.poll(600, TimeUnit.MILLISECONDS), "a closed context is not watched again");
    }

    @Test
    void aTaskThatLeavesTheContextOpenRunsAgain() throws InterruptedException {
        // a stream's timeout is sent to the stream's lane, which closes the context. If the
        // lane does not take it, the context is tried again after another idle period
        BlockingQueue<Expiry> expiries = new LinkedBlockingQueue<>();
        AsyncContextHolder holder = watched(TIMEOUT, expiries);
        Expiry first = expiries.poll(TIMEOUT + GRACE + SLACK, TimeUnit.MILLISECONDS);
        Expiry second = expiries.poll(TIMEOUT + GRACE + SLACK, TimeUnit.MILLISECONDS);
        holder.unwatch();
        assertNotNull(first, "the deadline must pass");
        assertNotNull(second, "and again, while the context stays open");
        assertTrue(second.at() - first.at() >= TIMEOUT + GRACE - 50,
                "after another idle period: " + (second.at() - first.at()));
        assertNull(expiries.poll(TIMEOUT + GRACE + 400, TimeUnit.MILLISECONDS), "not after the close");
    }
}
