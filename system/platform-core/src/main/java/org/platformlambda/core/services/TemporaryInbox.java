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

package org.platformlambda.core.services;

import org.platformlambda.core.annotations.EventInterceptor;
import org.platformlambda.core.annotations.ZeroTracing;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.InboxBase;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.Platform;

import java.util.Map;

@ZeroTracing
@EventInterceptor
public class TemporaryInbox implements TypedLambdaFunction<EventEnvelope, Void> {
    public static final String TEMPORARY_INBOX = "temporary.inbox";

    @Override
    public Void handleEvent(Map<String, String> headers, EventEnvelope input, int instance) throws Exception {
        var compositeCid = input.getCorrelationId();
        if (compositeCid != null) {
            // for AsyncMultiInbox amd FutureMultiInbox, the compositeCid contains a cid and a sequence number
            var sep = compositeCid.lastIndexOf('-');
            var cid = sep == -1? compositeCid : compositeCid.substring(0, sep);
            var inbox = InboxBase.getHolder(cid);
            if (inbox != null) {
                Platform.getInstance().getVirtualThreadExecutor().submit(() -> inbox.handleEvent(input));
            }
        }
        return null;
    }
}
