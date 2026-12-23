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

import java.util.List;
import java.util.Map;

/**
 * {@code ask.person} (RFC-0022 section 4.1): a graph node calls it with {@code graph.task} before it suspends. The
 * function builds the question, issues the resume token and publishes one question message to the question topic.
 * It fails when the question could not be published, since a wait that nobody can answer must not begin.
 * <p>
 * One question for each suspension: a request that is one iteration of a {@code for_each} is refused before
 * anything is published.
 * <p>
 * Telemetry: the span is annotated with the question's id and its topic is in the publish function's span. The log
 * line holds the ids, the number of items and the screening; never the token, a text of the question or a person.
 */
@PreLoad(route = "ask.person", instances = 50, envInstances = "worker.instances.ask.person")
public class AskPerson implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {
    private static final Logger log = LoggerFactory.getLogger(AskPerson.class);

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        var po = new PostOffice(headers, instance);
        var result = AskProtocol.onPlatform(po).ask(headers, input == null ? Map.of() : input);
        var question = (Map<?, ?>) result.get("question");
        var id = String.valueOf(result.get(AskProtocol.QUESTION_ID));
        var graph = headers.get(AskProtocol.X_GRAPH_ID);
        int items = question.get(AskProtocol.ITEMS) instanceof List<?> list ? list.size() : 0;
        var screening = question.get(AskProtocol.SCREENING);
        var expires = result.get(AskProtocol.EXPIRES_AT);
        po.annotateTrace(AskProtocol.QUESTION_ID, id);
        log.info("ask.person question {} of graph {} - {} item(s), screening {}, expires {}",
                id, graph, items, screening, expires);
        return result;
    }
}
