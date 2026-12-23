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

import java.util.HashMap;
import java.util.Map;

/**
 * Returns the graph context that a task node set on its request: the graph, the node and, when the request is one
 * iteration of a {@code for_each}, the iteration's index. The key {@code iteration} is absent when the header is.
 */
@PreLoad(route = "v1.graph.context", instances = 20)
public class GraphContextEcho implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Map<String, Object> input, int instance) {
        var context = new HashMap<String, Object>();
        context.put("graph", headers.get("x-graph-id"));
        context.put("node", headers.get("x-node"));
        context.put("item", input.get("item"));
        if (headers.containsKey("x-iteration-index")) {
            context.put("iteration", headers.get("x-iteration-index"));
        }
        return context;
    }
}
