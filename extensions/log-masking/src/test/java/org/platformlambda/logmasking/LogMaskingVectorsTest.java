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

package org.platformlambda.logmasking;

import org.junit.jupiter.api.Test;
import org.platformlambda.core.serializers.SimpleMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The rules of the log-masking module, held by the vector file that the Rust engine and the language
 * packs share (RFC-0019): what a rule replaces, the order of the rules, the bound on a text, a
 * structured message, and the rule files that are refused.
 */
class LogMaskingVectorsTest {
    private static final String VECTORS = "/log-masking-vectors.json";
    private static final String SHIPPED_SAMPLE = "/log-masking/log-masking.yaml";
    private static final String TEST_COPY = "/log-masking.yaml";
    private static final String SAMPLE_SET = "sample";
    private static final String ID = "id";
    private static final String FILE = "file";

    @Test
    void everyTextIsWrittenAsItsVectorSays() throws IOException {
        List<String> problems = new ArrayList<>();
        int count = 0;
        for (Map<String, Object> set : sets()) {
            MaskingRules rules = MaskingRules.of(fileOf(set));
            for (Map<String, Object> vector : listOf(set, "texts")) {
                count++;
                String written = rules.mask(String.valueOf(vector.get("text")));
                if (!Objects.equals(vector.get("written"), written)) {
                    problems.add(set.get(ID) + "/" + vector.get(ID) + " wrote '" + written + "'");
                }
            }
        }
        assertEquals(List.of(), problems);
        assertEquals(27, count, "the number of text vectors read");
    }

    @Test
    void everyStructuredMessageIsWrittenAsItsVectorSays() throws IOException {
        List<String> problems = new ArrayList<>();
        int count = 0;
        for (Map<String, Object> set : sets()) {
            MaskingRules rules = MaskingRules.of(fileOf(set));
            for (Map<String, Object> vector : listOf(set, "messages")) {
                count++;
                Object written = rules.maskValues(vector.get("message"));
                if (!Objects.equals(vector.get("written"), written)) {
                    problems.add(set.get(ID) + "/" + vector.get(ID) + " wrote " + written);
                }
            }
        }
        assertEquals(List.of(), problems);
        assertEquals(6, count, "the number of message vectors read");
    }

    @Test
    void everyRefusedRuleFileIsRefusedWithTheKeyAtFault() throws IOException {
        List<String> problems = new ArrayList<>();
        List<Map<String, Object>> refused = listOf(vectors(), "refused");
        for (Map<String, Object> vector : refused) {
            String names = String.valueOf(vector.get("names"));
            try {
                MaskingRules.of(fileOf(vector));
                problems.add(vector.get(ID) + " was not refused");
            } catch (IllegalArgumentException e) {
                if (e.getMessage() == null || !e.getMessage().contains(names)) {
                    problems.add(vector.get(ID) + " does not name " + names + ": " + e.getMessage());
                }
            }
        }
        assertEquals(List.of(), problems);
        assertEquals(15, refused.size(), "the number of refused rule files read");
    }

    @Test
    void theSampleSetHoldsTheRulesOfTheShippedSampleFile() throws IOException {
        Map<String, Object> sample = sets().stream().filter(set -> SAMPLE_SET.equals(set.get(ID)))
                .findFirst().orElseThrow();
        MaskingRules fromVectors = MaskingRules.of(fileOf(sample));
        MaskingRules shipped = MaskingRules.load("classpath:" + SHIPPED_SAMPLE);
        assertEquals(4, shipped.size());
        assertEquals(8192, shipped.maxLength());
        assertEquals(fromVectors.toString(), shipped.toString());
    }

    @Test
    void theRuleFileOfTheTestsIsTheShippedSample() throws IOException {
        assertArrayEquals(bytesOf(SHIPPED_SAMPLE), bytesOf(TEST_COPY));
    }

    private static List<Map<String, Object>> sets() throws IOException {
        List<Map<String, Object>> sets = listOf(vectors(), "sets");
        assertFalse(sets.isEmpty());
        return sets;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> vectors() throws IOException {
        String text = new String(bytesOf(VECTORS), StandardCharsets.UTF_8);
        return SimpleMapper.getInstance().getMapper().readValue(text, Map.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fileOf(Map<String, Object> holder) {
        return (Map<String, Object>) holder.get(FILE);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listOf(Map<String, Object> holder, String key) {
        return (List<Map<String, Object>>) holder.get(key);
    }

    private static byte[] bytesOf(String resource) throws IOException {
        try (InputStream in = LogMaskingVectorsTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            return in.readAllBytes();
        }
    }
}
