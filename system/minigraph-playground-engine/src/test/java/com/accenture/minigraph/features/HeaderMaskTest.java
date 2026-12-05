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

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rule of the API fetcher's two header logs: four header names are always masked, and
 * {@code fetcher.mask.extra.headers} adds names. A name is compared as a whole name, in any case.
 */
class HeaderMaskTest {
    private static final List<String> BASE = List.of("Authorization", "Proxy-Authorization", "Cookie", "Set-Cookie");
    // the test's value is no credential
    private static final String VALUE = "demo-value";

    @Test
    void theBaseIsMaskedInAnyCaseWithoutAParameter() {
        for (var rule : List.of(HeaderMask.of(null), HeaderMask.of(""), HeaderMask.of(" , ,"))) {
            for (var name : BASE) {
                assertTrue(rule.masks(name), name);
                assertTrue(rule.masks(name.toLowerCase(Locale.ROOT)), name);
                assertTrue(rule.masks(name.toUpperCase(Locale.ROOT)), name);
                assertEquals("***", rule.logged(name, VALUE), name);
            }
            assertFalse(rule.masks("accept"));
            assertEquals(VALUE, rule.logged("accept", VALUE));
        }
    }

    @Test
    void aNameIsComparedAsAWholeName() {
        var rule = HeaderMask.of("x-api-key");
        for (var name : List.of("x-authorization", "authorization-id", "cookies", "set-cookie2", "x-api-key-id",
                                "api-key", "")) {
            assertFalse(rule.masks(name), name);
        }
        assertFalse(rule.masks(null));
    }

    @Test
    void theParameterAddsNamesToTheBase() {
        // each name trimmed, any case, an empty item ignored
        var rule = HeaderMask.of(" X-Api-Key , ,x-session-token,");
        for (var name : List.of("x-api-key", "X-API-KEY", "X-Session-Token")) {
            assertTrue(rule.masks(name), name);
        }
        // a list adds to the base and takes nothing out of it
        for (var name : BASE) {
            assertTrue(rule.masks(name), name);
        }
        assertFalse(rule.masks("accept"));
    }

    @Test
    void theConfiguredRuleReadsTheParameter() {
        // fetcher.mask.extra.headers in this module's test configuration: X-Unit-Api-Key, , x-unit-session
        var rule = HeaderMask.configured();
        assertTrue(rule.masks("x-unit-api-key"));
        assertTrue(rule.masks("X-Unit-Session"));
        assertTrue(rule.masks("authorization"));
        assertFalse(rule.masks("x-unit-other"));
    }
}
