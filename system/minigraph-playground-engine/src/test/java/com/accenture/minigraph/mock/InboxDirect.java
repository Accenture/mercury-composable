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

package com.accenture.minigraph.mock;

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.TypedLambdaFunction;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The control of the Inbox relay's test: a function that an entry of rest.yaml names directly, which keeps
 * the request as REST automation built it. The test compares it with the request that a function behind the
 * relay receives.
 */
@PreLoad(route = "test.inbox.direct", instances = 5)
public class InboxDirect implements TypedLambdaFunction<Map<String, Object>, Object> {
    private static final AtomicReference<Map<String, Object>> SEEN = new AtomicReference<>();

    public static Map<String, Object> seen() {
        return SEEN.get();
    }

    @Override
    public Object handleEvent(Map<String, String> headers, Map<String, Object> input, int instance) {
        SEEN.set(input);
        return Map.of("direct", true);
    }
}
