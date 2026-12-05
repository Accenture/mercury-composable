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

import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.util.MultiLevelMap;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The response-header log of the API fetcher shows that a provider answered with a credential header
 * and never holds its value: a cookie that a provider sets is a session's credential, and any later
 * node can read a graph's state and map it to the response.
 * <p>
 * The names are those of the request-header log: Authorization, Proxy-Authorization, Cookie and
 * Set-Cookie always, and the names of {@code fetcher.mask.extra.headers}. This module's test
 * configuration names {@code X-Unit-Api-Key} and {@code x-unit-session}.
 */
class LogResponseHeadersTest {
    private static final String NODE = "fetcher";
    private static final String LOGGED = NODE + ".header.response";
    private static final String CONTENT_TYPE = "content-type";
    private static final String JSON = "application/json";
    // the test's cookie is no credential
    private static final String COOKIE = "session=demo-session; Path=/";
    private final LogResponseHeaders feature = new LogResponseHeaders();

    @Test
    void theFeatureRunsAfterTheRequest() {
        assertFalse(feature.runBefore());
    }

    @Test
    void aCredentialHeaderOfTheResponseIsLoggedByNameWithItsValueMasked() {
        // a header name is case-insensitive, and the log keeps the name as the provider wrote it
        for (var name : List.of("Set-Cookie", "set-cookie", "SET-COOKIE", "Cookie", "Authorization",
                                "Proxy-Authorization")) {
            assertMasked(name);
        }
    }

    @Test
    void aHeaderThatTheInstallationNamesIsMaskedToo() {
        for (var name : List.of("X-Unit-Api-Key", "x-unit-api-key", "X-UNIT-SESSION")) {
            assertMasked(name);
        }
    }

    @Test
    void anyOtherResponseHeaderIsLoggedAsItIs() {
        for (var name : List.of("etag", "X-Set-Cookie-Count", "cookies", "x-unit-api-key-id")) {
            var response = new EventEnvelope().setHeader(CONTENT_TYPE, JSON).setHeader(name, COOKIE);
            var state = new MultiLevelMap();
            feature.execute(null, response, state, NODE);
            assertEquals(Map.of(CONTENT_TYPE, JSON, name, COOKIE), state.getElement(LOGGED), name);
        }
    }

    @Test
    void nothingIsLoggedWithoutAResponseOrAState() {
        var state = new MultiLevelMap();
        feature.execute(null, null, state, NODE);
        assertTrue(state.isEmpty());
        var response = new EventEnvelope().setHeader(CONTENT_TYPE, JSON);
        assertDoesNotThrow(() -> feature.execute(null, response, null, NODE));
    }

    private void assertMasked(String name) {
        var response = new EventEnvelope().setHeader(CONTENT_TYPE, JSON).setHeader(name, COOKIE);
        var state = new MultiLevelMap();
        feature.execute(null, response, state, NODE);
        assertEquals(Map.of(CONTENT_TYPE, JSON, name, "***"), state.getElement(LOGGED), name);
        // the response that the fetcher reads is not changed
        assertEquals(COOKIE, response.getHeaders().get(name), name);
    }
}
