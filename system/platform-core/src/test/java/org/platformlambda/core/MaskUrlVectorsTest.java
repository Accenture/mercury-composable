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

package org.platformlambda.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.util.Utility;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The shared vectors of the rule for a URL that a runtime writes to a log line or a trace annotation
 * ({@code mask-url-vectors.json}, byte-identical with the Rust engine's {@code crates/platform-core/tests/resources/}
 * copy; Rust twin {@code mask_url_vectors}): a user id and password are written as {@code ***}, and the query string
 * and a fragment are left out. The vectors whose id begins with {@code limit-} hold the declared limits, so that
 * what the rule does not recognise is written the same way in every runtime.
 */
class MaskUrlVectorsTest {
    private static final Utility util = Utility.getInstance();
    private static final String LIMIT = "limit-";

    private static JsonArray vectors() throws IOException {
        try (var in = MaskUrlVectorsTest.class.getResourceAsStream("/mask-url-vectors.json")) {
            assertNotNull(in, "mask-url-vectors.json is missing");
            var doc = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("mercury-mask-url-vectors", doc.get("format").getAsString());
            assertEquals("1", doc.get("version").getAsString());
            return doc.getAsJsonArray("vectors");
        }
    }

    @Test
    void everyVectorIsWrittenAsTheFileSays() throws IOException {
        List<String> differences = new ArrayList<>();
        int checked = 0;
        for (var item : vectors()) {
            var v = item.getAsJsonObject();
            var text = v.get("text").getAsString();
            var written = util.maskUrl(text);
            if (!v.get("written").getAsString().equals(written)) {
                differences.add(v.get("id").getAsString() + ": " + written);
            }
            checked++;
        }
        assertEquals(List.of(), differences);
        assertEquals(35, checked);
    }

    @Test
    void theFileHoldsBothKindsOfVectorAndTheDeclaredLimits() throws IOException {
        // the controls: a function that returns its input, and one that masks everything, both fail the file
        int changed = 0;
        int unchanged = 0;
        int limits = 0;
        for (var item : vectors()) {
            var v = item.getAsJsonObject();
            if (v.get("text").getAsString().equals(v.get("written").getAsString())) {
                unchanged++;
            } else {
                changed++;
            }
            if (v.get("id").getAsString().startsWith(LIMIT)) {
                limits++;
            }
        }
        assertEquals(24, changed);
        assertEquals(11, unchanged);
        assertEquals(7, limits);
    }

    @Test
    void aMaskedTextIsNotChangedByASecondPass() throws IOException {
        for (var item : vectors()) {
            var written = item.getAsJsonObject().get("written").getAsString();
            assertEquals(written, util.maskUrl(written));
        }
    }

    @Test
    void nullAndEmptyTextAreReturnedAsTheyAre() {
        assertNull(util.maskUrl(null));
        assertTrue(util.maskUrl("").isEmpty());
    }
}
