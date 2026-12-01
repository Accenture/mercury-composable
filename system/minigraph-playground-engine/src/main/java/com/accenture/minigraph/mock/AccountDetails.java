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
import org.platformlambda.core.util.ConfigReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

@OptionalService("app.env=dev")
@PreLoad(route = "mock.account.details", instances = 50)
public class AccountDetails implements TypedLambdaFunction<AsyncHttpRequest, Object> {
    private static final Logger log = LoggerFactory.getLogger(AccountDetails.class);

    @Override
    public Object handleEvent(Map<String, String> headers, AsyncHttpRequest input, int instance) {
        var parameters = input.getBody();
        // The header's value is a credential: the log says whether it arrived, never what it holds.
        var authorization = input.getHeader("Authorization") == null ? "absent" : "present";
        log.info("Got request parameters {} - Authorization header {}", parameters, authorization);
        if (input.getMethod().equals("POST") && input.getBody() instanceof Map<?, ?> map && map.containsKey("account_id")) {
            var accountId = String.valueOf(map.get("account_id"));
            try {
                var data = new ConfigReader("classpath:/mock/account-" + accountId + ".json");
                return data.getMap();
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Account "+accountId+" not found");
            }
        } else {
            throw new IllegalArgumentException("Missing account id");
        }
    }
}
