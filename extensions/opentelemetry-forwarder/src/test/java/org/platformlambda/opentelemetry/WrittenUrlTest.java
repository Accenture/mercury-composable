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

package org.platformlambda.opentelemetry;

import org.junit.jupiter.api.Test;
import org.platformlambda.opentelemetry.support.LogCapture;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The OTLP endpoint in the line the forwarder writes when it starts (RFC-0019) passes through
 * {@code Utility.maskUrl}: a user id and password are written as ***, and the query string is left out.
 * The exporter is given the endpoint as configured.
 */
class WrittenUrlTest {
    private static final String ENDPOINT = "otel.exporter.otlp.endpoint";

    @Test
    void theStartUpLineMasksTheEndpoint() throws InterruptedException {
        // a system property takes the place of the configured value for this test
        String saved = System.getProperty(ENDPOINT);
        System.setProperty(ENDPOINT, "http://someone:placeholder@127.0.0.1:8299/api/v2/otlp/v1/traces?view=full");
        try (LogCapture capture = new LogCapture(OpenTelemetryForwarder.class)) {
            new OpenTelemetryForwarder();
            String line = capture.await("OpenTelemetry trace forwarder ready - ", 0);
            assertTrue(line.contains(", OTLP endpoint=http://***@127.0.0.1:8299/api/v2/otlp/v1/traces, compression="),
                    line);
        } finally {
            if (saved == null) {
                System.clearProperty(ENDPOINT);
            } else {
                System.setProperty(ENDPOINT, saved);
            }
        }
    }
}
