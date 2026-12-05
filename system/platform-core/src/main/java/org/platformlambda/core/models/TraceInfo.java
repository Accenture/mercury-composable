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

package org.platformlambda.core.models;

import org.platformlambda.core.util.Utility;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * This is reserved for system use.
 * DO NOT use this directly in your application code.
 */
public class TraceInfo {
    public final String route;
    public final String id;
    public final String path;
    public final String spanId;
    public final String parentSpanId;
    public final String startTime = Utility.getInstance().date2str(new Date());
    public final Map<String, Object> annotations = new HashMap<>();
    // one writer for the record of this execution: the worker, or the function when it deferred the record
    private final AtomicBoolean recorded = new AtomicBoolean(false);
    // set and read on the worker thread only
    private boolean recordDeferred = false;

    public TraceInfo(String route, String id, String path, String parentSpanId) {
        this.route = route;
        if (id == null) {
            this.id = null;
            this.path = null;
            this.spanId = null;
            this.parentSpanId = null;
        } else {
            this.id = id;
            this.path = path;
            this.spanId = newSpanId();
            this.parentSpanId = parentSpanId;
        }
    }

    /**
     * Mint a W3C-format 16-hex span id (the same generator every traced execution uses)
     *
     * @return a new span id
     */
    public static String newSpanId() {
        return String.format("%016x", UUID.randomUUID().getLeastSignificantBits());
    }

    public void annotate(String key, Object value) {
        annotations.put(key, value);
    }

    /**
     * Tell the worker that the function writes the trace record of this execution itself, when its
     * work has ended.
     * <p>
     * For a function that answers after its worker has returned: the worker measures the time until
     * the function returned, and the record is to hold the time the work took. Called by the function
     * on the worker thread. The worker still writes the record of an execution that failed, of a
     * journaled route and of an answer that was not delivered.
     */
    public void deferRecord() {
        this.recordDeferred = true;
    }

    /**
     * @return true when the function has taken over the record of this execution
     */
    public boolean isRecordDeferred() {
        return recordDeferred;
    }

    /**
     * Claim the trace record of this execution, so that it is written once.
     *
     * @return true for the one caller that writes the record
     */
    public boolean claimRecord() {
        return recorded.compareAndSet(false, true);
    }
}
