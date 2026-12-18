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

import com.accenture.minigraph.start.DeploymentStore;
import com.accenture.minigraph.start.HotDeployment;
import org.platformlambda.core.annotations.MainApplication;
import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.models.EntryPoint;
import org.platformlambda.core.system.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts this instance's subscription to the deployment store once the application is up (RFC-0021).
 * <p>
 * The engine has read the store once by now, before the HTTP server opened. The subscription is what keeps
 * the instance equal to the store from here on: an event for each change, and a reconcile whenever the
 * subscription is established - which is also how an instance that started while Redis was down gets its
 * sets when Redis returns.
 */
@MainApplication
@OptionalService(HotDeployment.STORE_KEY + "=" + HotDeployment.REDIS_STORE)
public class DeploymentSubscription implements EntryPoint {
    private static final Logger log = LoggerFactory.getLogger(DeploymentSubscription.class);

    @Override
    public void start(String[] args) {
        var store = RedisDeployment.store();
        if (store == null || !HotDeployment.isEnabled()) {
            // no store was installed, or the engine has hot deployment off for this run: nothing to follow
            return;
        }
        var subscriber = subscriberOf(store);
        RedisDeployment.started(subscriber);
        Platform.getInstance().onShutdown(() -> {
            subscriber.close();
            store.close();
        });
        subscriber.start();
    }

    /**
     * The subscriber lives as long as the application and is closed at its shutdown.
     */
    private static DeploymentSubscriber subscriberOf(RedisDeploymentStore store) {
        return new DeploymentSubscriber(store, new Engine(store.describe()));
    }

    /**
     * The engine as the subscriber's target.
     */
    private record Engine(String store) implements DeploymentSubscriber.Target {
        @Override
        public void reconcile() throws DeploymentStore.Unavailable {
            var pass = HotDeployment.reconcileWithStore();
            log.info("Reconciled with {} - {} loaded, {} replaced, {} refused, {} kept without a record",
                    store, pass.loaded().size(), pass.replaced().size(), pass.refused().size(),
                    pass.unknown().size());
        }

        @Override
        public void event(String op, String set, String origin) {
            log.info("Deployment event {} {} from {}", op, set == null? "" : set, origin);
            HotDeployment.onEvent(op, set);
        }
    }
}
