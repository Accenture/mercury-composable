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

import com.accenture.minigraph.common.GraphLambdaFunction;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.EventEnvelope;

import java.util.List;
import java.util.Map;

/**
 * A skill of an application's own that fails in the way the request asks for, for the tests of an
 * aborted traversal's line: {@code text} fails with an error text, {@code map} and {@code list}
 * answer with a structured error body, as a provider does, and {@code none} answers with a status
 * and no body. The kind is the request's {@code input.body.kind}.
 * <p>
 * The values are placeholder words, not credentials.
 */
@PreLoad(route = "v1.failing.skill", instances = 10)
public class FailingOutcome extends GraphLambdaFunction {

    @Override
    public Object handleEvent(Map<String, String> headers, EventEnvelope input, int instance) throws AppException {
        var graphInstance = getGraphInstance(headers.get(IN));
        return switch (String.valueOf(graphInstance.stateMachine.getElement("input.body.kind"))) {
            case "map" -> new EventEnvelope().setStatus(422)
                    .setBody(Map.of("account", "placeholder-account", "reason", "declined"));
            case "list" -> new EventEnvelope().setStatus(502)
                    .setBody(List.of("placeholder-one", "placeholder-two", "placeholder-three"));
            case "none" -> new EventEnvelope().setStatus(503);
            default -> throw new AppException(409, "the order is closed");
        };
    }
}
