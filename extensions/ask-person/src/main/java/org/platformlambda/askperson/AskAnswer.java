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

package org.platformlambda.askperson;

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.PostOffice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * {@code ask.answer} (RFC-0022 section 4.2): the node at which a resumed run continues calls it. A request without
 * a token is not a reply and is answered {@code {accepted: false}}, so that the graph holds again. A request with a
 * token is verified - the signature, the graph and the transaction, the expiry, the question, the screening, who
 * answered, the answers - and its answer is published to the notify topic before it is returned, so "answered" on
 * the topic and "resumed" in the engine never disagree.
 * <p>
 * A refusal is an error with the status of the specification; the graph's handler stages it and holds again. The
 * log line holds the question's id, the kind of who answered and the gateway; never the token, an answer or a
 * person's id.
 */
@PreLoad(route = "ask.answer", instances = 50, envInstances = "worker.instances.ask.answer")
public class AskAnswer implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {
    private static final Logger log = LoggerFactory.getLogger(AskAnswer.class);

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        var po = new PostOffice(headers, instance);
        var result = AskProtocol.onPlatform(po).answer(headers, input == null ? Map.of() : input);
        if (Boolean.TRUE.equals(result.get(AskProtocol.ACCEPTED))) {
            var by = (Map<?, ?>) result.get(AskProtocol.ANSWERED_BY);
            var id = String.valueOf(result.get(AskProtocol.QUESTION_ID));
            var graph = headers.get(AskProtocol.X_GRAPH_ID);
            var kind = by.get(AskProtocol.KIND);
            var via = by.get(AskProtocol.VIA);
            po.annotateTrace(AskProtocol.QUESTION_ID, id);
            log.info("ask.answer question {} of graph {} is answered - kind {}, via {}", id, graph, kind, via);
        }
        return result;
    }
}
