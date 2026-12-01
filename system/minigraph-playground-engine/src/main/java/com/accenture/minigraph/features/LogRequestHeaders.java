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

package com.accenture.minigraph.features;

import com.accenture.minigraph.annotations.FetchFeature;
import com.accenture.minigraph.common.FeatureRunner;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.util.MultiLevelMap;

@FetchFeature("log-request-headers")
public class LogRequestHeaders implements FeatureRunner {
    private static final String AUTHORIZATION = "authorization";
    private static final String MASKED = "***";

    @Override
    public boolean runBefore() {
        return true;
    }

    @Override
    public void execute(AsyncHttpRequest request, EventEnvelope response, MultiLevelMap stateMachine, String nodeName) {
        // This feature logs request headers to the state machine under the calling API fetcher's namespace.
        // The value of the authorization header is a credential, and any later node can read the state and
        // map it to the response. The log therefore shows that the header is there, under the name the
        // auth feature gave it, and never what it holds.
        if (request != null && stateMachine != null) {
            for (var kv : request.getHeaders().entrySet()) {
                var value = AUTHORIZATION.equalsIgnoreCase(kv.getKey()) ? MASKED : kv.getValue();
                stateMachine.setElement(nodeName + ".header.request." + kv.getKey(), value);
            }
        }
    }
}
