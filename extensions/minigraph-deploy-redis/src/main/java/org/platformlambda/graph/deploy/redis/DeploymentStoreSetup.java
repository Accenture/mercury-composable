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
import org.platformlambda.core.annotations.BeforeApplication;
import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.models.EntryPoint;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.redis.RedisConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Installs the Redis deployment store before the engine compiles its graph models (RFC-0021).
 * <p>
 * The engine configures hot deployment and reads its durable copy at {@code @BeforeApplication} sequence 6,
 * when no function is loaded yet, so the store is handed to it here, one step earlier, and not reached
 * through a route. Nothing connects in this class: the engine's first read of the store opens the connection,
 * and an application starts whether or not Redis is there.
 * <p>
 * The jar on the classpath changes nothing by itself: {@code graph.hot.store=redis} selects the store.
 */
@BeforeApplication(sequence = 4)
@OptionalService(HotDeployment.STORE_KEY + "=" + HotDeployment.REDIS_STORE)
public class DeploymentStoreSetup implements EntryPoint {
    private static final Logger log = LoggerFactory.getLogger(DeploymentStoreSetup.class);
    /** The scope of the store's keys and channel; the application's name unless it is set. */
    public static final String NAMESPACE_KEY = "graph.hot.namespace";
    /** The connection settings of the store, each falling back to its {@code redis.*} form. */
    public static final String REDIS_PREFIX = "graph.hot.redis.";

    @Override
    public void start(String[] args) {
        var config = AppConfigReader.getInstance();
        var platform = Platform.getInstance();
        var namespace = config.getProperty(NAMESPACE_KEY, platform.getName()).trim();
        if (!RedisDeploymentStore.isValidNamespace(namespace)) {
            log.error("{} '{}' cannot scope the deployment store - a name without a brace or a blank; no store"
                    + " is installed", NAMESPACE_KEY, namespace);
            return;
        }
        var store = storeOf(namespace, platform.getOrigin());
        RedisDeployment.install(store);
        HotDeployment.setStore(store);
        log.info("Deployment store installed - {}", store.describe());
    }

    /**
     * The store lives as long as the application and is closed at its shutdown. Its settings are read when a
     * connection is opened: a credential may be published after this class ran.
     */
    private static RedisDeploymentStore storeOf(String namespace, String origin) {
        return new RedisDeploymentStore(() -> RedisConfig.from(AppConfigReader.getInstance(), REDIS_PREFIX),
                namespace, origin);
    }
}
