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

package com.accenture.minigraph.mock;

import org.platformlambda.core.annotations.OptionalService;
import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.TypedLambdaFunction;

import java.util.Map;

/**
 * Mock provider that answers with the Authorization header it received, so a test can tell that
 * the header a before-feature inserted reached the provider. The test's token is the fetcher's
 * node name (see {@code DemoAuth}), never a credential.
 */
@OptionalService("app.env=dev")
@PreLoad(route = "mock.echo.auth", instances = 10)
public class EchoAuth implements TypedLambdaFunction<AsyncHttpRequest, Object> {

    @Override
    public Object handleEvent(Map<String, String> headers, AsyncHttpRequest input, int instance) {
        var authorization = input.getHeader("authorization");
        return Map.of("auth", authorization == null ? "" : authorization);
    }
}
