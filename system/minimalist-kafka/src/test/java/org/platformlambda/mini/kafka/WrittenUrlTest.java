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

package org.platformlambda.mini.kafka;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.util.common.ConfigBase;
import org.platformlambda.mini.kafka.schema.SchemaCodec;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The URLs this module writes when it starts (RFC-0019) pass through {@code Utility.maskUrl}: a user id
 * and password are written as ***, and the query string and a fragment are left out.
 * <p>
 * The Schema Registry URL is the case that matters: the registry client may take its basic credentials
 * from the URL, so a supported configuration puts a password there. The client is given the URL as
 * configured; only the line changes.
 */
class WrittenUrlTest {
    private static final String USER_INFO = "someone:placeholder";
    private String savedAllowList;

    @BeforeEach
    void saveAllowList() {
        savedAllowList = System.getProperty(OAuthUrlAllowList.ALLOWED_URLS_PROPERTY);
    }

    @AfterEach
    void restoreAllowList() {
        if (savedAllowList == null) {
            System.clearProperty(OAuthUrlAllowList.ALLOWED_URLS_PROPERTY);
        } else {
            System.setProperty(OAuthUrlAllowList.ALLOWED_URLS_PROPERTY, savedAllowList);
        }
    }

    @Test
    void theSchemaCodecLineMasksTheRegistryUrl() throws InterruptedException {
        try (LogCapture capture = new LogCapture(SchemaCodec.class)) {
            // no call is made against this URL: only the line the codec writes is under test
            SchemaCodec codec = SchemaCodec.fromConfig(new NoConfig(),
                    "http://" + USER_INFO + "@127.0.0.1:1/registry?view=full");
            assertNotNull(codec);
            String line = capture.await("Schema codec ready (", 0);
            assertTrue(line.startsWith("Schema codec ready (registry=http://***@127.0.0.1:1/registry, prefix="), line);
        }
    }

    @Test
    void theAllowListLineMasksTheTokenEndpoint() throws InterruptedException {
        try (LogCapture capture = new LogCapture(OAuthUrlAllowList.class)) {
            OAuthUrlAllowList.register("https://" + USER_INFO + "@login.example.com/oauth2/token?tenant=demo");
            String line = capture.await("OAuth token endpoint allow-listed: ", 0);
            assertTrue(line.endsWith("allow-listed: https://***@login.example.com/oauth2/token"), line);
        }
    }

    /**
     * A configuration without a key: the codec takes its defaults.
     */
    private record NoConfig() implements ConfigBase {
        @Override
        public Object get(String key) {
            return null;
        }

        @Override
        public Object get(String key, Object defaultValue, String... loop) {
            return defaultValue;
        }

        @Override
        public String getProperty(String key) {
            return null;
        }

        @Override
        public String getProperty(String key, String defaultValue) {
            return defaultValue;
        }

        @Override
        public boolean exists(String key) {
            return false;
        }

        @Override
        public boolean isEmpty() {
            return true;
        }

        @Override
        public boolean isBaseConfig() {
            return false;
        }

        @Override
        public Map<String, Object> getMap() {
            return Map.of();
        }

        @Override
        public Map<String, Object> getCompositeKeyValues() {
            return Map.of();
        }
    }
}
