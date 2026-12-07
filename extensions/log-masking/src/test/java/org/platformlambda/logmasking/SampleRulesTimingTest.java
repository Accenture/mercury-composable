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

import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The rules of the shipped sample against texts made to provoke them, at the longest length that a
 * pattern runs against: a pattern that backtracks without end on such a text would show here, and
 * not in an installation's log.
 */
class SampleRulesTimingTest {
    private static final String SAMPLE = "classpath:/log-masking/log-masking.yaml";
    private static final long LIMIT_MS = 2000;
    private static final int ROUNDS = 3;

    @Test
    void theSampleRulesReadAProvokingTextOfTheLongestLengthInTime() {
        MaskingRules rules = MaskingRules.load(SAMPLE);
        int length = rules.maxLength();
        assertEquals(8192, length);
        Map<String, String> provoking = createProvoking(length);
        List<String> slow = new ArrayList<>();
        for (var entry : provoking.entrySet()) {
            long best = Long.MAX_VALUE;
            for (int i = 0; i < ROUNDS; i++) {
                long start = System.nanoTime();
                rules.mask(entry.getValue());
                best = Math.min(best, (System.nanoTime() - start) / 1_000_000);
            }
            if (best > LIMIT_MS) {
                slow.add(entry.getKey() + " took " + best + " ms");
            }
        }
        assertEquals(List.of(), slow);
    }

    private static @NonNull Map<String, String> createProvoking(int length) {
        Map<String, String> provoking = new LinkedHashMap<>();
        provoking.put("letters and no @", "a".repeat(length));
        provoking.put("an @ after every letter", "a@".repeat(length / 2));
        provoking.put("a domain without an end", "a@" + "a.".repeat(length / 2 - 1));
        provoking.put("Bearer and spaces", "Bearer" + " ".repeat(length - 6));
        provoking.put("a name and spaces", "password" + " ".repeat(length - 8));
        provoking.put("a name again and again", "password=".repeat(length / 9));
        provoking.put("quotes", "token\"'".repeat(length / 7));
        provoking.put("groups of four digits", "0000 ".repeat(length / 5));
        provoking.put("digits", "0".repeat(length));
        return provoking;
    }
}
