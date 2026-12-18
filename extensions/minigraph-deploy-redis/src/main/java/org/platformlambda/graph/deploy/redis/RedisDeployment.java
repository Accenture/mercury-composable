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

import java.util.concurrent.atomic.AtomicReference;

/**
 * The store and the subscriber of this instance, between the classes that start them and the health function
 * that reports on them.
 */
final class RedisDeployment {
    private static final AtomicReference<RedisDeploymentStore> STORE = new AtomicReference<>();
    private static final AtomicReference<DeploymentSubscriber> SUBSCRIBER = new AtomicReference<>();

    private RedisDeployment() {
        // a holder
    }

    static void install(RedisDeploymentStore store) {
        STORE.set(store);
    }

    static RedisDeploymentStore store() {
        return STORE.get();
    }

    static void started(DeploymentSubscriber subscriber) {
        SUBSCRIBER.set(subscriber);
    }

    static DeploymentSubscriber subscriber() {
        return SUBSCRIBER.get();
    }
}
