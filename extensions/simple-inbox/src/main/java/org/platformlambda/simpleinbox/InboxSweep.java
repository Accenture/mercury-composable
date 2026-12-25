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

package org.platformlambda.simpleinbox;

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Marks the open questions whose expiry has passed. Nobody announces an expiry (RFC-0022 section 9.6), so the
 * application sends this function an event on a timer; the files are read and written here, on a virtual thread,
 * and never on the timer's event loop.
 */
@PreLoad(route = InboxSweep.ROUTE)
public class InboxSweep implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {
    public static final String ROUTE = "simple.inbox.sweep";
    private static final Logger log = LoggerFactory.getLogger(InboxSweep.class);
    private static final int UNAVAILABLE = 503;
    private final SimpleInbox inbox;

    public InboxSweep() {
        this(SimpleInbox.shared());
    }

    InboxSweep(SimpleInbox inbox) {
        this.inbox = inbox;
    }

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        try {
            var expired = inbox.sweep(Instant.now());
            expired.forEach(file -> log.info("A question has expired: {}", file));
            return Map.of("expired", expired);
        } catch (IOException e) {
            var kind = e.getClass().getSimpleName();
            var reason = e.getMessage();
            log.error("The inbox folder could not be read - {}: {}", kind, reason);
            throw new AppException(UNAVAILABLE, "the inbox folder could not be read");
        }
    }
}
