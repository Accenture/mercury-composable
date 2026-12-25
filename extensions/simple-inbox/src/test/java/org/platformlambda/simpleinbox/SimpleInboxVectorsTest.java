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

package org.platformlambda.simpleinbox;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.serializers.SimpleMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the shared vector file: each case is a run of messages, sweeps, restarts and a person's own changes in an
 * empty folder, and the folder must then hold the case's files byte for byte. A sweep also states the comments
 * that it hands to its publisher, which publishes them unless the step says that it fails. The file is written by
 * {@code scripts/generate-simple-inbox-vectors.py}, an implementation of its own, and the Rust twin of this
 * gateway runs the same copy.
 */
class SimpleInboxVectorsTest {
    private static final String VECTORS = "/vectors/simple-inbox-vectors.json";
    private static final String FILE = "file";
    private static final String TEXT = "text";
    private static final String MESSAGE = "message";
    @TempDir
    Path temp;

    @SuppressWarnings("unchecked")
    private static Map<String, Object> vectors() throws IOException {
        try (var in = SimpleInboxVectorsTest.class.getResourceAsStream(VECTORS)) {
            assertNotNull(in, VECTORS + " is not on the test classpath");
            var text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return SimpleMapper.getInstance().getMapper().readValue(text, Map.class);
        }
    }

    @Test
    void theFileNamesTheConstantsOfThisGateway() throws IOException {
        var vectors = vectors();
        assertEquals(InboxPage.VIA, vectors.get("via"));
        assertEquals(SimpleInbox.KEPT_MOST, ((Number) vectors.get("kept_most")).intValue());
        assertTrue(((List<?>) vectors.get("cases")).size() >= 55, "the vector file holds its cases");
    }

    @TestFactory
    @SuppressWarnings("unchecked")
    List<DynamicTest> everyCase() throws IOException {
        var tests = new ArrayList<DynamicTest>();
        var cases = (List<Map<String, Object>>) vectors().get("cases");
        for (int i = 0; i < cases.size(); i++) {
            var given = cases.get(i);
            var folder = temp.resolve("case-" + i).resolve("inbox");
            tests.add(DynamicTest.dynamicTest((String) given.get("name"), () -> run(given, folder)));
        }
        return tests;
    }

    @SuppressWarnings("unchecked")
    private void run(Map<String, Object> given, Path folder) throws IOException, AppException {
        var zone = ZoneId.of((String) given.get("zone"));
        var inbox = new SimpleInbox(folder, zone);
        int number = 0;
        for (var step : (List<Map<String, Object>>) given.get("steps")) {
            var where = "step " + (++number);
            if (step.containsKey(MESSAGE)) {
                message(inbox, step, where);
            } else if (step.containsKey("sweep")) {
                sweep(inbox, step, where);
            } else if (step.containsKey("restart")) {
                inbox = new SimpleInbox(folder, zone);
            } else {
                byHand(folder, step);
            }
        }
        var held = new TreeMap<String, String>();
        if (Files.isDirectory(folder)) {
            try (var stream = Files.list(folder)) {
                for (var path : stream.toList()) {
                    held.put(path.getFileName().toString(), Files.readString(path, StandardCharsets.UTF_8));
                }
            }
        }
        var expected = new TreeMap<>((Map<String, String>) given.get("files"));
        assertEquals(expected.keySet(), held.keySet(), "the files of the folder");
        expected.forEach((name, text) -> assertEquals(text, held.get(name), name));
    }

    /** A sweep marks what has expired and hands over the comments; its publisher takes them, or fails. */
    private static void sweep(SimpleInbox inbox, Map<String, Object> step, String where) throws IOException {
        var swept = inbox.sweep(Instant.parse((String) step.get("at")));
        assertEquals(step.get("expired"), swept.expired(), where);
        assertEquals(step.get("comments"), swept.comments(), where);
        if (!step.containsKey("publisher")) {
            swept.comments().forEach(inbox::published);
        } else {
            assertEquals("fails", step.get("publisher"), where);
        }
    }

    private static void message(SimpleInbox inbox, Map<String, Object> step, String where) throws IOException,
            AppException {
        var now = Instant.parse((String) step.get("at"));
        if (step.containsKey("status")) {
            var refusal = assertThrows(AppException.class, () -> inbox.intake(step.get(MESSAGE), now), where);
            assertEquals(((Number) step.get("status")).intValue(), refusal.getStatus(), where);
            assertEquals(step.get("reason"), refusal.getMessage(), where);
            return;
        }
        var outcome = inbox.intake(step.get(MESSAGE), now);
        assertEquals(step.get("outcome"), outcome.outcome(), where);
        assertEquals(step.get(FILE), outcome.file(), where);
    }

    /** What a person does to a file: append to it, replace a text in it, write one, delete one. */
    @SuppressWarnings("unchecked")
    private static void byHand(Path folder, Map<String, Object> step) throws IOException {
        if (step.containsKey("delete")) {
            Files.delete(folder.resolve((String) step.get("delete")));
            return;
        }
        Files.createDirectories(folder);
        var change = (Map<String, String>) step.values().iterator().next();
        var path = folder.resolve(change.get(FILE));
        if (step.containsKey("append")) {
            Files.writeString(path, Files.readString(path, StandardCharsets.UTF_8) + change.get(TEXT),
                    StandardCharsets.UTF_8);
        } else if (step.containsKey("replace")) {
            var text = Files.readString(path, StandardCharsets.UTF_8);
            assertTrue(text.contains(change.get("old")), "the file holds what the step replaces");
            Files.writeString(path, text.replace(change.get("old"), change.get("new")), StandardCharsets.UTF_8);
        } else {
            Files.writeString(path, change.get(TEXT), StandardCharsets.UTF_8);
        }
    }
}
