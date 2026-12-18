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

package org.platformlambda.graph.deploy.redis;

import com.accenture.minigraph.start.HotDeployment;
import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.LambdaFunction;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The health of this instance's hot deployment against its store (RFC-0021), for the application's health
 * endpoint: name the route in {@code optional.health.dependencies}, so that a Redis outage is reported and
 * the container platform does not restart an instance that still serves what it has.
 * <p>
 * It answers from what the subscription already knows and makes no call to Redis of its own. An instance is
 * healthy when it is subscribed and the reconcile that followed the subscription has finished - from the
 * subscription alone it would be healthy before it has its sets - and when it does not differ from the store:
 * a set it runs that the store held no record of, or a set the store holds that it refused, is reported, and
 * is the administrator's cue to read the list entry and to issue a sync.
 */
@PreLoad(route = DeploymentHealth.ROUTE, instances = 5)
@OptionalService(HotDeployment.STORE_KEY + "=" + HotDeployment.REDIS_STORE)
public class DeploymentHealth implements LambdaFunction {
    public static final String ROUTE = "graph.deployment.health";
    private static final String TYPE = "type";
    private static final String STATUS = "status";

    @Override
    public Object handleEvent(Map<String, String> headers, Object input, int instance) throws AppException {
        var store = RedisDeployment.store();
        var type = headers.get(TYPE);
        if ("info".equals(type)) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("service", "graph.deployment");
            result.put("href", store == null? "not installed" : store.describe());
            return result;
        }
        if (!"health".equals(type)) {
            throw new IllegalArgumentException("type must be info or health");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        var subscriber = RedisDeployment.subscriber();
        if (subscriber == null) {
            // the engine has hot deployment off for this run, or the application is still starting
            result.put(STATUS, HotDeployment.isEnabled()? "starting" : "hot deployment is off");
            return result;
        }
        // one read: the subscriber holds what it knows as one value, and the problem is there exactly while
        // the instance is not subscribed or not reconciled
        var problem = subscriber.problem();
        if (problem != null) {
            throw new AppException(503, problem);
        }
        var refused = HotDeployment.refusals();
        var onlyHere = HotDeployment.onlyHere();
        if (!refused.isEmpty() || !onlyHere.isEmpty()) {
            throw new AppException(503, "this instance differs from " + store.describe() + " - refused "
                    + refused.keySet() + ", running without a record in the store " + onlyHere
                    + "; read GET /api/graph-set/deployed, then POST /api/graph-set/sync");
        }
        result.put(STATUS, "subscribed and reconciled");
        result.put("store", store.describe());
        return result;
    }
}
