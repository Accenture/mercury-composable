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
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.util.MultiLevelMap;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The request-header log of the API fetcher shows that a credential header was sent and never holds
 * its value: any later node can read a graph's state and map it to the response.
 * <p>
 * Four header names are always masked - Authorization, Proxy-Authorization, Cookie and Set-Cookie -
 * and {@code fetcher.mask.extra.headers} adds names. This module's test configuration names
 * {@code X-Unit-Api-Key} and {@code x-unit-session}.
 */
class LogRequestHeadersTest {
    private static final String NODE = "fetcher";
    private static final String LOGGED = NODE + ".header.request";
    private static final String ACCEPT = "accept";
    private static final String JSON = "application/json";
    // the test's token is no credential
    private static final String TOKEN = "Bearer demo-token";
    private final LogRequestHeaders feature = new LogRequestHeaders();

    @Test
    void theFeatureRunsBeforeTheRequest() {
        assertTrue(feature.runBefore());
    }

    @Test
    void theAuthorizationHeaderIsLoggedByNameWithItsValueMasked() {
        // a header name is case-insensitive, and the request keeps the name as the auth feature wrote it
        for (var name : List.of("Authorization", "authorization", "AUTHORIZATION")) {
            var request = new AsyncHttpRequest().setHeader(ACCEPT, JSON).setHeader(name, TOKEN);
            var state = new MultiLevelMap();
            feature.execute(request, null, state, NODE);
            assertEquals(Map.of(ACCEPT, JSON, name, "***"), state.getElement(LOGGED), name);
            // the request is sent as the auth feature left it
            assertEquals(TOKEN, request.getHeader(name), name);
        }
    }

    @Test
    void everyCredentialHeaderIsLoggedByNameWithItsValueMasked() {
        for (var name : List.of("Proxy-Authorization", "proxy-authorization", "Cookie", "COOKIE", "Set-Cookie")) {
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
    void aNameIsComparedAsAWholeName() {
        for (var name : List.of("X-Authorization-Id", "cookies", "x-unit-api-key-id")) {
            var request = new AsyncHttpRequest().setHeader(ACCEPT, JSON).setHeader(name, TOKEN);
            var state = new MultiLevelMap();
            feature.execute(request, null, state, NODE);
            assertEquals(Map.of(ACCEPT, JSON, name, TOKEN), state.getElement(LOGGED), name);
        }
    }

    private void assertMasked(String name) {
        var request = new AsyncHttpRequest().setHeader(ACCEPT, JSON).setHeader(name, TOKEN);
        var state = new MultiLevelMap();
        feature.execute(request, null, state, NODE);
        assertEquals(Map.of(ACCEPT, JSON, name, "***"), state.getElement(LOGGED), name);
        // the request is sent as it was built
        assertEquals(TOKEN, request.getHeader(name), name);
    }

    @Test
    void aRequestWithoutTheHeaderLogsNoEntryForIt() {
        var request = new AsyncHttpRequest().setHeader(ACCEPT, JSON);
        var state = new MultiLevelMap();
        feature.execute(request, null, state, NODE);
        assertEquals(Map.of(ACCEPT, JSON), state.getElement(LOGGED));
    }

    @Test
    void nothingIsLoggedWithoutARequestOrAState() {
        var state = new MultiLevelMap();
        feature.execute(null, null, state, NODE);
        assertTrue(state.isEmpty());
        var request = new AsyncHttpRequest().setHeader(ACCEPT, JSON);
        assertDoesNotThrow(() -> feature.execute(request, null, null, NODE));
    }
}
