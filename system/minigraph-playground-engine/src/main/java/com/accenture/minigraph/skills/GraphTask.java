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

package com.accenture.minigraph.skills;

import com.accenture.minigraph.common.GraphLambdaFunction;
import com.accenture.minigraph.models.GraphInstance;
import com.accenture.minigraph.progress.ReturnChannel;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.SimpleNode;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.MultiLevelMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ExecutionException;
import com.accenture.minigraph.common.TaskServer;
import java.util.concurrent.Future;

/**
 * The 'graph.task' skill invokes a composable function (a TypedLambdaFunction registered with
 * the PreLoad annotation) through its route name, given by the "task" property of the node.
 * <p>
 * Input data mapping follows the Event Script syntax:
 * RHS '*' maps the LHS value as the whole request body, 'header.{name}' sets a request header,
 * 'model.{key}' stages a variable in the graph's state machine so that later entries can
 * reference it as a dynamic variable (e.g. text(Bearer {model.token})), and any other RHS
 * is a composite key path in the request body.
 * <p>
 * The function's response is stored as the node's "result", "status" and "header" properties
 * and the optional output data mapping copies them to the 'model.' or 'output.' namespace.
 */
@PreLoad(route = GraphTask.ROUTE, instances = 300)
public class GraphTask extends GraphLambdaFunction {
    private static final Logger log = LoggerFactory.getLogger(GraphTask.class);
    public static final String ROUTE = "graph.task";
    /** The graph context the engine sets on every request a task node sends (RFC-0012 section 8). */
    public static final String X_GRAPH_ID = "x-graph-id";
    public static final String X_NODE = "x-node";
    private static final String WHOLE_BODY = "*";

    @Override
    public Object handleEvent(Map<String, String> headers, EventEnvelope input, int instance)
                                throws ExecutionException, InterruptedException {
        if (!EXECUTE.equals(headers.get(TYPE))) {
            throw new IllegalArgumentException("Type must be EXECUTE");
        }
        var po = PostOffice.trackable(headers, instance);
        var nodeName = headers.getOrDefault(NODE, "none");
        po.annotateTrace(NODE, nodeName);
        var in = headers.get(IN);
        var graphInstance = getGraphInstance(in);
        var stateMachine = graphInstance.stateMachine;
        var node = getNode(nodeName, graphInstance.graph);
        if (!ROUTE.equals(node.getProperty(SKILL))) {
            throw new IllegalArgumentException(NODE_NAME + nodeName + " does not have skill - " + ROUTE);
        }
        var route = node.getProperty(TASK) instanceof String value && !value.isBlank()? value.trim() : null;
        if (route == null) {
            throw new IllegalArgumentException(NODE_NAME + nodeName + " does not have a 'task' route");
        }
        // a task route is reachable when registered locally or in the cloud (po.exists),
        // or when declared as a declarative Event-over-HTTP target - the way python/
        // Node.js polyglot functions and remote engine instances join a graph
        // a node that names its function's provider (server.url) calls it there, whatever this instance knows
        var server = TaskServer.of(node);
        if (server == null && !po.exists(route) && po.getEventHttpTarget(route) == null) {
            throw new IllegalArgumentException(NODE_NAME + nodeName + " - task '" + route + "' does not exist");
        }
        // reset result to ensure execution is idempotent
        stateMachine.removeElement(nodeName + "." + RESULT);
        stateMachine.removeElement(nodeName + "." + HEADER);
        stateMachine.removeElement(nodeName + "." + STATUS);
        stateMachine.removeElement(nodeName + "." + ERROR);
        stateMachine.removeElement(nodeName + "." + STACK);
        var timeout = getEffectiveTtl(graphInstance, node);
        var mapping = getEntries(node.getProperty(INPUT));
        var forEach = getEntries(node.getProperty(FOR_EACH));
        if (forEach.isEmpty()) {
            var request = withGraphContext(buildTaskRequest(nodeName, route, mapping, stateMachine), graphInstance, node);
            return invokeTask(po, node, graphInstance, route, request, timeout);
        }
        Map<String, List<Object>> forEachMapping = getForEachMapping(nodeName, forEach, stateMachine);
        // iterative task requests with an array of parameters
        if (forEachMapping.isEmpty()) {
            throw new IllegalArgumentException(NODE_NAME + nodeName +
                    " - No data mapping resolved from 'for_each' entries. LHS must be a list.");
        }
        callTaskWithForkJoin(po, graphInstance, node, route, forEachMapping, mapping, timeout);
        return nextPath(stateMachine, node);
    }

    /**
     * The graph context on every request - the graph's id as {@code x-graph-id} and the node's alias as
     * {@code x-node}, set after the input mapping so they always carry the engine's values: a function that records
     * what it did for a transaction (the language packs' LLM helper writes them into its transcript audit store,
     * RFC-0012 section 8) gets both without the author mapping anything - and the node's relay as
     * {@code x-return-path} for a node that carries {@code progress} in a watched run.
     * <p>
     * A request that is one iteration of a {@code for_each} also carries {@code x-iteration-index}, so that a
     * function can tell (RFC-0022 section 4.1): here the index of the graph itself, when it runs as one iteration
     * of a parent's fan-out, and in {@link #callTaskWithForkJoin} the position of the node's own element. The
     * header is absent for any other request: the engine alone states an iteration, so a value that the node's
     * input mapping gave the header is removed.
     */
    private EventEnvelope withGraphContext(EventEnvelope request, GraphInstance graphInstance, SimpleNode node) {
        request.setHeader(X_GRAPH_ID, graphInstance.graphId).setHeader(X_NODE, node.getAlias());
        if (graphInstance.stateMachine.getElement(MODEL_NAMESPACE + ITERATION_INDEX) instanceof String index
                && !index.isBlank()) {
            request.setHeader(ITERATION_INDEX_HEADER, index.trim());
        } else {
            request.getHeaders().remove(ITERATION_INDEX_HEADER);
        }
        var returnPath = returnPathFor(graphInstance, node);
        return returnPath == null? request : request.setHeader(ReturnChannel.X_RETURN_PATH, returnPath);
    }

    private EventEnvelope buildTaskRequest(String nodeName, String route,
                                           List<String> mapping, MultiLevelMap stateMachine) {
        var request = new EventEnvelope().setTo(route).setCorrelationId(util.getUuid());
        Object body = new HashMap<String, Object>();
        for (var entry : mapping) {
            int sep = entry.lastIndexOf(MAP_TO);
            if (sep <= 0) {
                throw new IllegalArgumentException(NODE_NAME + nodeName + " does not have '->' in '" + entry + "'");
            }
            var lhs = substituteMappingSource(entry.substring(0, sep).trim(), stateMachine);
            var rhs = entry.substring(sep + MAP_TO.length()).trim();
            var value = helper.getLhsOrConstant(lhs, stateMachine);
            if (rhs.startsWith(MODEL_NAMESPACE)) {
                // Event Script parity: an input entry may stage a model variable that later
                // entries reference as a dynamic variable, e.g. text(Bearer {model.token})
                stageModelVariable(nodeName, rhs, value, stateMachine);
            } else {
                body = stageTaskParameter(nodeName, request, rhs, value, body);
            }
        }
        return request.setBody(body);
    }

    private void stageModelVariable(String nodeName, String rhs, Object value, MultiLevelMap stateMachine) {
        assertMutableModelTarget(nodeName, rhs);
        if (value != null) {
            stateMachine.setElement(rhs, value);
        } else {
            if (rhs.endsWith("]") && rhs.contains("[")) {
                stateMachine.setElement(rhs, null);
            } else {
                stateMachine.removeElement(rhs);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Object stageTaskParameter(String nodeName, EventEnvelope request, String rhs, Object value, Object body) {
        if (WHOLE_BODY.equals(rhs)) {
            // The whole-body target maps the LHS value as the entire request body.
            // A map is deep copied so that later entries can merge into it without
            // touching the graph's state machine.
            return value instanceof Map? util.deepCopy((Map<String, Object>) value) : value;
        }
        if (rhs.startsWith(HEADER_NAMESPACE)) {
            var key = rhs.substring(HEADER_NAMESPACE.length()).trim();
            if (value != null && !key.isEmpty()) {
                request.setHeader(key, String.valueOf(value));
            }
            return body;
        }
        if (body instanceof Map) {
            var map = new MultiLevelMap((Map<String, Object>) body);
            if (value != null) {
                map.setElement(rhs, value);
            } else {
                map.removeElement(rhs);
            }
            return map.getMap();
        }
        throw new IllegalArgumentException(NODE_NAME + nodeName + " - cannot map '" + rhs +
                "' because '*' was mapped with a non-map value");
    }

    private Object invokeTask(PostOffice po, SimpleNode node, GraphInstance graphInstance,
                              String route, EventEnvelope request, long ttl) {
        log.info("Call task {}, ttl={}", route, ttl);
        po.annotateTrace(TASK, route);
        var nodeName = node.getAlias();
        var stateMachine = graphInstance.stateMachine;
        stateMachine.setElement(nodeName + "." + TARGET, route);
        // issue the request on the worker thread so the outbound event carries this span
        // as the task call's parent (the trace context is thread-keyed and would be gone
        // inside the Mono callback)
        var server = TaskServer.of(node);
        if (server != null) {
            server.annotate(po);
        }
        var invoked = server == null? po.eRequest(request, ttl, false) : server.eRequest(po, request, ttl);
        // guardedCompletion: a throw inside this callback (e.g. an invalid output data mapping)
        // must surface as the node's error, never leave the Mono pending
        return guardedCompletion(invoked, response -> {
            stateMachine.setElement(nodeName + "." + STATUS, response.getStatus());
            if (!response.getHeaders().isEmpty()) {
                stateMachine.setElement(nodeName + "." + HEADER, response.getHeaders());
            }
            if (response.hasError()) {
                return setError(stateMachine, node, response);
            } else {
                stateMachine.setElement(nodeName + "." + RESULT, response.getBody());
                var outputMapping = getEntries(node.getProperty(OUTPUT));
                performOutputMapping(nodeName, stateMachine, outputMapping);
                return NEXT;
            }
        });
    }

    private void callTaskWithForkJoin(PostOffice po, GraphInstance graphInstance, SimpleNode node, String route,
                                      Map<String, List<Object>> forEachMapping, List<String> mapping, long timeout)
                                        throws ExecutionException, InterruptedException {
        var nodeName = node.getAlias();
        var stateMachine = graphInstance.stateMachine;
        var givenConcurrency = util.str2int(String.valueOf(node.getProperty(CONCURRENCY)));
        var concurrency = Math.clamp(givenConcurrency < 0 ? 3 : givenConcurrency, 1, 30);
        var size = getModelArraySize(forEachMapping);
        Deque<EventEnvelope> stack = new ArrayDeque<>();
        // release one set of parameters from the array for each request
        for (int i = 0; i < size; i++) {
            var paramSet = getNextModelParamSet(forEachMapping, i);
            for (var kv : paramSet.entrySet()) {
                stateMachine.setElement(kv.getKey(), kv.getValue());
            }
            // the node's own element: its position wins over the index of a graph that is itself an iteration
            stack.add(withGraphContext(buildTaskRequest(nodeName, route, mapping, stateMachine), graphInstance, node)
                    .setHeader(ITERATION_INDEX_HEADER, String.valueOf(i)));
        }
        log.info("Call task {}, for each {}, parallel={}, ttl={}",
                route, forEachMapping.keySet(), concurrency, timeout);
        po.annotateTrace(TASK, route);
        po.annotateTrace(FOR_EACH, String.valueOf(forEachMapping.keySet()));
        stateMachine.setElement(nodeName + "." + TARGET, route);
        List<EventEnvelope> batch = new ArrayList<>();
        while (!stack.isEmpty()) {
            batch.add(stack.pop());
            if (stack.isEmpty() || batch.size() == concurrency) {
                var failed = doForkJoin(po, node, stateMachine, batch, timeout);
                if (failed >= 0) {
                    // one failing element fails the node: no further batch starts and nothing is mapped onward
                    var notStarted = stack.size();
                    var element = size - notStarted - batch.size() + failed;
                    log.warn("Task {} failed at for_each element {} - {} of {} elements not started",
                            route, element, notStarted, size);
                    return;
                }
                batch.clear();
            }
        }
        var outputMapping = getEntries(node.getProperty(OUTPUT));
        performOutputMapping(nodeName, stateMachine, outputMapping);
    }

    /**
     * The batch request has no form that takes an endpoint, so a provider named on the node is called once per
     * element - the same semantics under the same concurrency window, different plumbing.
     */
    private static List<EventEnvelope> requestEach(TaskServer server, PostOffice po, List<EventEnvelope> batch,
                                                   long timeout) throws ExecutionException, InterruptedException {
        List<Future<EventEnvelope>> pending = new ArrayList<>();
        for (var request : batch) {
            pending.add(server.request(po, request, timeout));
        }
        List<EventEnvelope> responses = new ArrayList<>();
        for (var future : pending) {
            responses.add(future.get());
        }
        return responses;
    }

    /**
     * Run one batch and stage its responses in list order.
     *
     * @return the position in the batch of the first failing element, staged as the node's error, or -1
     */
    private int doForkJoin(PostOffice po, SimpleNode node, MultiLevelMap stateMachine,
                           List<EventEnvelope> batch, long timeout)
                            throws ExecutionException, InterruptedException {
        var server = TaskServer.of(node);
        var responses = server == null? requestInOrder(po, batch, timeout) : requestEach(server, po, batch, timeout);
        var failed = stageFanOutResponses(stateMachine, node.getAlias(), responses);
        if (failed >= 0) {
            setError(stateMachine, node, responses.get(failed));
        }
        return failed;
    }

    private String setError(MultiLevelMap stateMachine, SimpleNode node, EventEnvelope response) {
        var nodeName = node.getAlias();
        stageNodeError(stateMachine, nodeName, response);
        var errorHandler = node.getProperty(EXCEPTION);
        if (errorHandler == null) {
            stateMachine.setElement(OUTPUT_BODY, response.getBody());
            stateMachine.setElement(OUTPUT_NAMESPACE + HEADER, response.getHeaders());
            stateMachine.setElement(OUTPUT_NAMESPACE + STATUS, response.getStatus());
            return NEXT;
        } else {
            return String.valueOf(errorHandler);
        }
    }

    private String nextPath(MultiLevelMap stateMachine, SimpleNode task) {
        var nodeName = task.getAlias();
        var processStatus = stateMachine.getElement(nodeName + "." + STATUS);
        var resultError = stateMachine.getElement(nodeName + "." + ERROR);
        var errorHandler = task.getProperty(EXCEPTION);
        if (processStatus instanceof Integer && resultError != null && errorHandler != null) {
            return String.valueOf(errorHandler);
        } else {
            return NEXT;
        }
    }
}
