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
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;

import java.util.Map;

/**
 * A task that fails in the way its input asks for, for the tests of the line that the graph's
 * exception handler writes: {@code map} answers with a structured error body, as a provider does,
 * and any other kind fails with an error text.
 * <p>
 * The values are placeholder words, not credentials.
 */
@PreLoad(route = "v1.failing.task", instances = 10)
public class FailingTask implements TypedLambdaFunction<Map<String, Object>, Object> {

    @Override
    public Object handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        if ("map".equals(input.get("kind"))) {
            return new EventEnvelope().setStatus(422)
                    .setBody(Map.of("account", "placeholder-account", "reason", "declined"));
        }
        throw new AppException(409, "the order is closed");
    }
}
