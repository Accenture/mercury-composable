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

package org.platformlambda.core.system;

import io.vertx.core.eventbus.EventBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.common.LogCapture;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.LambdaFunction;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.util.ElasticQueue;
import org.platformlambda.core.util.Utility;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceQueueTest {

    private static final String MAILBOX_PROP = "elastic.queue.dispatch.mailbox.size";
    private static final int FLOOD = 200;
    private static final long WAIT_SECONDS = 5;

    @AfterEach
    void clearOverrides() {
        System.clearProperty(MAILBOX_PROP);
    }

    @Test
    void dispatchMailboxSizeIsTheConfiguredWarningLevel() {
        System.setProperty(MAILBOX_PROP, "64");
        String route = "service.queue.mailbox." + Utility.getInstance().getUuid();
        TypedLambdaFunction<Object, Object> fn = (headers, input, instance) -> true;
        ServiceQueue queue = new ServiceQueue(new ServiceDef(route, fn));
        try {
            Utility.getInstance().sleep(100);
            assertEquals(64, ServiceQueue.dispatchMailboxSize());
            assertEquals(0, queue.getDispatchMailboxDepth());
        } finally {
            queue.stop();
        }
    }

    @Test
    void dispatchMailboxSizeIsClampedToElasticMemoryBuffer() {
        System.setProperty(MAILBOX_PROP, "1");
        assertEquals(ElasticQueue.MEMORY_BUFFER, ServiceQueue.dispatchMailboxSize());
        System.setProperty(MAILBOX_PROP, "-1");
        assertTrue(ServiceQueue.dispatchMailboxSize() >= ElasticQueue.MEMORY_BUFFER);
    }

    /**
     * The routes registered on one thread share one event-loop thread. While a route cannot move an event on -
     * here its overflow buffer is held, and with it the route's dispatch thread - the loop still hands that
     * route's events over and returns. So another route is served, the events wait in the held route's own
     * mailbox, a warning says so, and once the route moves again it gets every event in the order sent.
     */
    @Test
    void aRouteThatCannotDispatchDoesNotHoldTheEventLoop() throws InterruptedException {
        System.setProperty(MAILBOX_PROP, String.valueOf(ElasticQueue.MEMORY_BUFFER));
        String id = Utility.getInstance().getUuid();
        String heldRoute = "service.queue.held." + id;
        String freeRoute = "service.queue.free." + id;
        Recorder recorder = new Recorder();
        Signal signal = new Signal();
        HeldBuffer buffer = new HeldBuffer(heldRoute);
        EventBus system = Platform.getInstance().getEventSystem();
        // both are registered on this thread, so both are served by the same event-loop thread
        ServiceQueue held = new ServiceQueue(new ServiceDef(heldRoute, recorder), buffer);
        ServiceQueue free = new ServiceQueue(new ServiceDef(freeRoute, signal));
        try (LogCapture logs = new LogCapture(ServiceQueue.class)) {
            // the first event occupies the route's only worker; the second finds no worker and goes to the buffer
            system.send(heldRoute, event(heldRoute, 1));
            assertTrue(recorder.busy.await(WAIT_SECONDS, TimeUnit.SECONDS), "the worker did not take the first event");
            system.send(heldRoute, event(heldRoute, 2));
            assertTrue(buffer.held.await(WAIT_SECONDS, TimeUnit.SECONDS),
                    "the dispatch thread did not reach the buffer");
            for (int i = 3; i <= FLOOD; i++) {
                system.send(heldRoute, event(heldRoute, i));
            }
            system.send(freeRoute, event(freeRoute, 0));
            assertTrue(signal.served.await(WAIT_SECONDS, TimeUnit.SECONDS),
                    "another route was not served while this route could not dispatch");
            assertTrue(awaitDepth(held, FLOOD - 2), "the later events are not in the held route's mailbox");
            assertFalse(logs.await(heldRoute + " dispatch mailbox holds", 2000).isEmpty(),
                    "no warning for a mailbox above its warning level");
            buffer.release.countDown();
            recorder.proceed.countDown();
            assertTrue(recorder.all.await(4 * WAIT_SECONDS, TimeUnit.SECONDS),
                    "events lost: the held route received " + recorder.received.size() + " of " + FLOOD);
            assertEquals(IntStream.rangeClosed(1, FLOOD).boxed().toList(), List.copyOf(recorder.received));
        } finally {
            buffer.release.countDown();
            recorder.proceed.countDown();
            held.stop();
            free.stop();
        }
    }

    private static byte[] event(String route, int sequence) {
        return new EventEnvelope().setTo(route).setBody(sequence).toBytes();
    }

    private static boolean awaitDepth(ServiceQueue queue, int depth) {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(WAIT_SECONDS);
        while (queue.getDispatchMailboxDepth() < depth) {
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            Utility.getInstance().sleep(20);
        }
        return true;
    }

    /** The held route's function: its first call occupies the only worker until the test lets it go on. */
    private static class Recorder implements LambdaFunction {
        private final List<Object> received = new CopyOnWriteArrayList<>();
        private final CountDownLatch busy = new CountDownLatch(1);
        private final CountDownLatch proceed = new CountDownLatch(1);
        private final CountDownLatch all = new CountDownLatch(FLOOD);

        @Override
        public Object handleEvent(Map<String, String> headers, Object input, int instance) throws InterruptedException {
            busy.countDown();
            proceed.await();
            received.add(input);
            all.countDown();
            return null;
        }
    }

    /** The other route's function: it says that it was served. */
    private static class Signal implements LambdaFunction {
        private final CountDownLatch served = new CountDownLatch(1);

        @Override
        public Object handleEvent(Map<String, String> headers, Object input, int instance) {
            served.countDown();
            return null;
        }
    }

    /** An overflow buffer whose first write waits for the test, which holds the route's dispatch thread there. */
    private static class HeldBuffer extends ElasticQueue {
        private final CountDownLatch held = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        HeldBuffer(String id) {
            super(id);
        }

        @Override
        public void write(byte[] event) {
            held.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            super.write(event);
        }
    }
}
