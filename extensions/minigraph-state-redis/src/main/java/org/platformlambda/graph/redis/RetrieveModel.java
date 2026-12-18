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

package org.platformlambda.graph.redis;

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.serializers.MsgPack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Redis implementation of the suspend/resume state-store RETRIEVE contract, invoked by
 * the 'graph.resume' skill through the node's "task" property.
 * <p>
 * Contract: headers type=get; body {cid, graph} plus an OPTIONAL 'index'. Returns the record
 * persisted under 'graph:{graph_id}:{cid}' - or 'graph:{graph_id}:{cid}:{index}' when an index
 * is present - or an empty map when absent-or-expired (a fresh transaction is the normal case,
 * not an error). The graph ID scopes the lookup, so a resume only ever sees records written by
 * its own graph. The index scopes it to one iteration of a for_each fan-out. The record is CONSUMED atomically on
 * retrieval. Therefore, a duplicate resume request cannot execute the continuation twice:
 * 1. via native GETDEL on Redis 6.2+, or
 * 2. one script that pairs GET with DEL on older servers
 * (the strategy is detected per connection, since enterprise deployments rarely control
 * their managed Redis version). Either is one command on one key, so the store runs on a
 * regular Redis and on a Redis Cluster.
 */
@PreLoad(route = "v1.redis.retrieve.model", instances = 50,
         envInstances = "worker.instances.v1.redis.retrieve.model")
public class RetrieveModel implements TypedLambdaFunction<Map<String, Object>, Object> {
    private static final Logger log = LoggerFactory.getLogger(RetrieveModel.class);
    private static final MsgPack msgPack = new MsgPack();
    private static final String TYPE = "type";
    private static final String GET = "get";
    private static final String CID = "cid";
    private static final String GRAPH = "graph";
    // optional: scopes the record to one for_each iteration (absent for an ordinary invocation)
    private static final String INDEX = "index";

    @Override
    public Object handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
                                throws IOException {
        if (!GET.equals(headers.get(TYPE))) {
            throw new IllegalArgumentException("Type must be get");
        }
        var cid = input.get(CID) instanceof String value && !value.isBlank()? value : null;
        if (cid == null) {
            throw new IllegalArgumentException("Missing cid");
        }
        var graphId = input.get(GRAPH) instanceof String value && !value.isBlank()? value : null;
        if (graphId == null) {
            throw new IllegalArgumentException("Missing graph");
        }
        // optional - present only when the caller is one iteration of a for_each fan-out
        var index = input.get(INDEX) instanceof String value && !value.isBlank()? value : null;
        var data = RedisStateConnection.consume(RedisStateConnection.storeKey(graphId, cid, index));
        if (data == null) {
            return new HashMap<String, Object>();
        }
        log.info("Restored workflow state for graph {}, cid {}", graphId, cid);
        return msgPack.unpack(data);
    }
}
