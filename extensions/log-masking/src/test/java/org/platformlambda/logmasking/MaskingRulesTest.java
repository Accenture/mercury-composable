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

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the rules do in this runtime beside the shared vectors: where a rule file is read from, the
 * values of a structured message that are not text, and a pattern that the Java engine cannot run
 * on a long text.
 */
class MaskingRulesTest {
    private static final String SAMPLE = "classpath:/log-masking.yaml";
    private static final String ADDRESS = "someone@example.com";

    @Test
    void aRuleFileIsReadFromTheClassPathAndFromAFile() throws Exception {
        MaskingRules fromClassPath = MaskingRules.load(SAMPLE);
        var copy = java.nio.file.Files.createTempFile("log-masking", ".yaml");
        try (var in = MaskingRulesTest.class.getResourceAsStream("/log-masking.yaml")) {
            assertNotNull(in);
            java.nio.file.Files.write(copy, in.readAllBytes());
            MaskingRules fromFile = MaskingRules.load("file:" + copy);
            assertEquals(fromClassPath.toString(), fromFile.toString());
            assertEquals("user <e-mail>", fromFile.mask("user " + ADDRESS));
        } finally {
            java.nio.file.Files.deleteIfExists(copy);
        }
    }

    @Test
    void aRuleFileThatIsNotThereIsRefusedByItsLocation() {
        var notThere = assertThrows(IllegalArgumentException.class,
                () -> MaskingRules.load("classpath:/no-such-rules.yaml"));
        assertTrue(notThere.getMessage().contains("classpath:/no-such-rules.yaml"), notThere.getMessage());
        var noFile = assertThrows(IllegalArgumentException.class,
                () -> MaskingRules.load("file:/no/such/folder/log-masking.yaml"));
        assertTrue(noFile.getMessage().contains("file:/no/such/folder/log-masking.yaml"), noFile.getMessage());
    }

    @Test
    void aRuleFileThatIsNotYamlIsRefused() {
        var refused = assertThrows(IllegalArgumentException.class,
                () -> MaskingRules.load("classpath:/not-yaml.yaml"));
        assertTrue(refused.getMessage().contains("classpath:/not-yaml.yaml"), refused.getMessage());
    }

    @Test
    void aValueThatIsNoTextIsLeftAsItIsAndTheMessageIsNotChanged() {
        MaskingRules rules = MaskingRules.load(SAMPLE);
        Date when = new Date(0);
        List<Object> list = new ArrayList<>(List.of(ADDRESS, 7, true));
        Map<String, Object> message = new HashMap<>();
        message.put("when", when);
        message.put("count", 3L);
        message.put("none", null);
        message.put("list", list);
        Object written = rules.maskValues(message);
        Map<?, ?> copy = (Map<?, ?>) written;
        assertSame(when, copy.get("when"));
        assertEquals(3L, copy.get("count"));
        assertNull(copy.get("none"));
        assertEquals(List.of("<e-mail>", 7, true), copy.get("list"));
        // the message that the application logged is the one it was
        assertEquals(ADDRESS, list.getFirst());
        assertSame(list, message.get("list"));
    }

    @Test
    void aMessageWithNothingToMaskIsTheSameObject() {
        MaskingRules rules = MaskingRules.load(SAMPLE);
        Map<String, Object> message = Map.of("type", "info", "items", List.of("a", "b"));
        assertSame(message, rules.maskValues(message));
        String text = "nothing to mask here";
        assertSame(text, rules.mask(text));
    }

    @Test
    void aMessageNestedDeeperThanTheBoundIsNotWrittenAsIfItWereRead() {
        MaskingRules rules = MaskingRules.load(SAMPLE);
        Object value = ADDRESS;
        for (int i = 0; i < 80; i++) {
            value = Map.of("next", value);
        }
        String written = String.valueOf(rules.maskValues(value));
        assertTrue(written.contains("[log-masking: nested deeper than 64 levels]"), written);
        assertTrue(!written.contains(ADDRESS), written);
    }

    @Test
    void ignoreCaseFoldsLettersOutsideAsciiAndADotStopsOnlyAtALineFeed() {
        // what the page says the Java and the Rust engine have in common
        Map<String, Object> file = Map.of("masking", Map.of("rules", List.of(
                Map.of("name", "a name in either case", "pattern", "zo\u00eb", "ignore.case", true),
                Map.of("name", "to the end of the line", "pattern", "rest=(.*)"))));
        MaskingRules rules = MaskingRules.of(file);
        assertEquals("*** and ***", rules.mask("ZO\u00cb and zo\u00eb"));
        assertEquals("rest=***\nnext line", rules.mask("rest=one\rtwo\u2028three\nnext line"));
    }

    @Test
    void aPatternThatOverflowsTheStackWritesAMarkInPlaceOfTheText() throws InterruptedException {
        // alternation inside a repetition takes one stack frame of the Java engine for each repeat
        Map<String, Object> file = Map.of("masking", Map.of("max.length", 400000, "rules",
                List.of(Map.of("name", "pairs", "pattern", "(?:ab|cd)+x"))));
        MaskingRules rules = MaskingRules.of(file);
        String text = "abcd".repeat(100000);
        AtomicReference<Object> outcome = new AtomicReference<>();
        Thread small = new Thread(null, () -> {
            try {
                outcome.set(rules.mask(text));
            } catch (Throwable e) {
                outcome.set(e);
            }
        }, "small-stack", 256 * 1024L);
        small.start();
        small.join();
        assertEquals("[log-masking: the rule 'pairs' could not read this text]", outcome.get());
    }
}
