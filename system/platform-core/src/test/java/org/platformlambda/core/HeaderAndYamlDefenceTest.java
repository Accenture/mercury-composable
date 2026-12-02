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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.util.ConfigReader;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The defences that answer two families of static-analysis findings on this engine, held here so that a change which
 * removes one of them fails a test.
 * <p>
 * A line break in a header value (CWE-113). A scanner follows a value from a Kafka record, a cookie or a request into
 * a method named {@code setHeader} and reports header injection. That setter is the engine's own -
 * {@link EventEnvelope#setHeader(String, Object)} or {@link AsyncHttpRequest#setHeader(String, String)} - and it
 * removes CR and LF from every value. An envelope restored from bytes or from a map, and a request restored from a
 * map, go through the same setters, so a peer's bytes cannot carry a line break in either. A cookie whose value has a
 * line break is ignored.
 * <p>
 * A class tag in a configuration file (CWE-502). {@link ConfigReader} reads YAML with the library's default settings,
 * which refuse a tag that names a Java class, so a file cannot make the reader create an object of its choice. The
 * tagged class of the test is a harmless one: the refusal is the same for any class.
 */
class HeaderAndYamlDefenceTest {
    private static final String SPLIT = "a\r\nInjected: 1";
    private static final String CLEAN = "aInjected: 1";
    private static final String MARKER = "MARKERxxMARKER";
    private static final String SET_COOKIE = "Set-Cookie";
    private static final String HEADERS = "headers";
    private static final String COOKIES = "cookies";
    private static final String SESSION = "session";

    @Test
    void envelopeHeaderLosesLineBreaks() {
        EventEnvelope event = new EventEnvelope().setHeader("x-one", SPLIT);
        event.setHeaders(Map.of("x-two", SPLIT));
        event.setHeader("x-cr", "a\rb").setHeader("x-lf", "a\nb").setHeader("x-object", new StringBuilder(SPLIT));
        assertEquals(CLEAN, event.getHeader("x-one"));
        assertEquals(CLEAN, event.getHeader("x-two"));
        assertEquals("ab", event.getHeader("x-cr"));
        assertEquals("ab", event.getHeader("x-lf"));
        assertEquals(CLEAN, event.getHeader("x-object"));
    }

    @Test
    void everyCookieOfAnEnvelopeLosesLineBreaks() {
        // "Set-Cookie" is the one header that holds several values, joined by a vertical bar.
        EventEnvelope event = new EventEnvelope();
        event.setHeader(SET_COOKIE, "one=1\r\nInjected: 1").setHeader(SET_COOKIE, "two=2\r\nInjected: 2");
        assertEquals("one=1Injected: 1|two=2Injected: 2", event.getHeader(SET_COOKIE));
    }

    @Test
    void envelopeRestoredFromBytesStaysClean() {
        EventEnvelope event = new EventEnvelope().setHeader("x-one", SPLIT);
        EventEnvelope restored = new EventEnvelope(event.toBytes());
        assertEquals(CLEAN, restored.getHeader("x-one"));
    }

    @Test
    void lineBreakForgedIntoWireBytesIsRemovedOnRestore() {
        // the bytes of a peer never went through this JVM's setter, so the line break is written into them here.
        byte[] wire = new EventEnvelope().setHeader("x-forged", MARKER).toBytes();
        int at = indexOf(wire, MARKER.getBytes(StandardCharsets.UTF_8));
        assertTrue(at >= 0, "the header value is expected as plain UTF-8 in the wire format");
        wire[at + 6] = '\r';
        wire[at + 7] = '\n';
        assertTrue(new String(wire, StandardCharsets.ISO_8859_1).contains("MARKER\r\nMARKER"));
        EventEnvelope restored = new EventEnvelope(wire);
        assertEquals("MARKERMARKER", restored.getHeader("x-forged"));
    }

    @Test
    void envelopeRestoredFromMapIsCleaned() {
        Map<String, Object> exported = new HashMap<>(new EventEnvelope().setHeader("x-map", "ok").toMap());
        assertEquals(Map.of("x-map", "ok"), exported.get(HEADERS));
        exported.put(HEADERS, Map.of("x-map", SPLIT));
        EventEnvelope restored = new EventEnvelope(exported);
        assertEquals(CLEAN, restored.getHeader("x-map"));
    }

    @Test
    void requestHeaderAndSessionLoseLineBreaks() {
        AsyncHttpRequest request = new AsyncHttpRequest().setHeader("x-one", SPLIT).setSessionInfo("user", SPLIT);
        assertEquals(CLEAN, request.getHeader("x-one"));
        assertEquals(CLEAN, request.getSessionInfo("user"));
    }

    @Test
    void cookieWithLineBreakIsIgnored() {
        AsyncHttpRequest request = new AsyncHttpRequest().setCookie("sid", "x\r\ny").setCookie("good", "ok");
        assertNull(request.getCookie("sid"));
        assertEquals("ok", request.getCookie("good"));
        // a later value with a line break does not replace a valid one.
        request.setCookie("good", "ok\r\nInjected: 1");
        assertEquals("ok", request.getCookie("good"));
        assertEquals(1, request.getCookies().size());
    }

    @Test
    void requestRestoredFromMapIsCleaned() {
        AsyncHttpRequest source = new AsyncHttpRequest().setHeader("x-one", "ok").setSessionInfo("user", "ok")
                .setCookie("good", "ok");
        assertTrue(source.toMap().keySet().containsAll(List.of(HEADERS, COOKIES, SESSION)));
        Map<String, Object> exported = new HashMap<>();
        exported.put(HEADERS, Map.of("x-one", SPLIT));
        exported.put(SESSION, Map.of("user", SPLIT));
        exported.put(COOKIES, Map.of("sid", "x\r\ny", "good", "ok"));
        AsyncHttpRequest restored = new AsyncHttpRequest(exported);
        assertEquals(CLEAN, restored.getHeader("x-one"));
        assertEquals(CLEAN, restored.getSessionInfo("user"));
        assertNull(restored.getCookie("sid"));
        assertEquals("ok", restored.getCookie("good"));
    }

    @Test
    void classTagInConfigurationFileIsRefused(@TempDir Path folder) throws IOException {
        Path plain = Files.writeString(folder.resolve("plain.yml"), "hello: world\ncount: 7\n");
        Path tagged = Files.writeString(folder.resolve("tagged.yml"),
                "hello: world\ncount: !!java.util.concurrent.atomic.AtomicInteger [7]\n");
        // control: the same file without the tag is read.
        ConfigReader control = new ConfigReader("file:" + plain);
        assertEquals("world", control.getProperty("hello"));
        assertEquals(7, control.get("count"));
        String path = "file:" + tagged;
        YAMLException refused = assertThrows(YAMLException.class, () -> new ConfigReader(path));
        assertTrue(refused.getMessage().contains("Global tag is not allowed"), refused.getMessage());
    }

    private static int indexOf(byte[] data, byte[] needle) {
        for (int i = 0; i <= data.length - needle.length; i++) {
            if (matchesAt(data, needle, i)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matchesAt(byte[] data, byte[] needle, int offset) {
        for (int j = 0; j < needle.length; j++) {
            if (data[offset + j] != needle[j]) {
                return false;
            }
        }
        return true;
    }
}
