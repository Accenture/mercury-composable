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
 * {@code notify.person} (RFC-0022 section 4.3): publishes one notification - a progress advisory, the outcome of a
 * run - to the notify topic. A notification asks for nothing. A graph gives the node a handler of its own, so that
 * a broker that is down never stops a run for a notification.
 */
@PreLoad(route = "notify.person", instances = 50, envInstances = "worker.instances.notify.person")
public class NotifyPerson implements TypedLambdaFunction<Map<String, Object>, Map<String, Object>> {
    private static final Logger log = LoggerFactory.getLogger(NotifyPerson.class);

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, Map<String, Object> input, int instance)
            throws AppException {
        var po = new PostOffice(headers, instance);
        var result = AskProtocol.onPlatform(po).notifyPerson(headers, input == null ? Map.of() : input);
        var id = result.get("id");
        var graph = headers.get(AskProtocol.X_GRAPH_ID);
        log.info("notify.person notification {} of graph {}", id, graph);
        return result;
    }
}
