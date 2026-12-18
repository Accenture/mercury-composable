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

package com.accenture.minigraph.rest;

import com.accenture.minigraph.start.HotDeployment;
import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.models.TypedLambdaFunction;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * POST /api/graph-set/sync - the administrator's command for an engine whose hot-deployed sets are held in a
 * deployment store (RFC-0021). A request through a gateway reaches one instance, so this instance announces
 * {@code sync} through the store and every instance of the application, this one included, makes itself equal
 * to the store: it loads every set it lacks or runs at another digest, and it removes every hot-deployed set
 * the store holds no record of. The list entry shows what a sync enforces, so read it first.
 * <p>
 * The answer is this instance's own result: the sets it loaded, replaced and removed, and the sets it refused,
 * each with the reason. The entry is served when {@code graph.hot.store} names a store; with the folder as the
 * durable copy there is nothing to be made equal to, and the URL answers 404.
 */
@OptionalService(HotDeployment.STORE_KEY + "=" + HotDeployment.REDIS_STORE)
@PreLoad(route = "sync.graph.sets", instances = 10)
public class SyncGraphSets implements TypedLambdaFunction<AsyncHttpRequest, EventEnvelope> {

    @Override
    public EventEnvelope handleEvent(Map<String, String> headers, AsyncHttpRequest input, int instance) {
        final HotDeployment.SyncResult pass;
        try {
            pass = HotDeployment.sync();
        } catch (HotDeployment.Refused e) {
            throw new AppException(e.getStatus(), e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("store", HotDeployment.storeDescription());
        result.put("loaded", pass.loaded());
        result.put("replaced", pass.replaced());
        result.put("removed", pass.removed());
        result.put("refused", pass.refused());
        return new EventEnvelope().setHeader("Content-Type", "application/json").setBody(result);
    }
}
