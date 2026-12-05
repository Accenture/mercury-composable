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

package org.platformlambda.automation;

import org.junit.jupiter.api.Test;
import org.platformlambda.automation.config.RoutingEntry;
import org.platformlambda.automation.http.AsyncHttpClient;
import org.platformlambda.common.LogCapture;
import org.platformlambda.common.TestBase;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.ConfigReader;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A refusal names the key and not the value (RFC-0019): the text that refuses a target host, a cookie
 * or a REST entry says what is wrong and never repeats a user id, a password, a query string or a
 * cookie's value.
 * <p>
 * The values of this test are placeholder words, not credentials.
 */
class RefusalTextsTest extends TestBase {
    private static final String USER_INFO = "someone:placeholder";
    private static final String APPLICATION_REST_CONFIG = "classpath:/rest.yaml";
    private static final String NO_CREDENTIAL_IN_TARGET = "Event-over-HTTP target must not contain a user id "
            + "or a password - send an access token or an API key in a request header";
    private static final long WAIT_MS = 10000;

    @Test
    void aTargetHostWithAUserIdAndPasswordIsRefusedBeforeTheCall() throws ExecutionException, InterruptedException {
        AsyncHttpRequest request = new AsyncHttpRequest().setMethod("GET")
                .setTargetHost("http://" + USER_INFO + "@127.0.0.1:" + port).setUrl("/api/hello/world");
        EventEnvelope response = call(request.toMap());
        assertEquals(400, response.getStatus(), String.valueOf(response.getBody()));
        assertEquals("Target host must not contain a user id or a password", response.getBody());
    }

    @Test
    void anEventOverHttpTargetWithAUserIdAndPasswordIsRefused() {
        // an endpoint that a function names in its call
        String endpoint = "http://" + USER_INFO + "@127.0.0.1:" + port + "/api/event";
        PostOffice po = new PostOffice("unit.test", "30002", "TEST /refusal/event-over-http");
        EventEnvelope event = new EventEnvelope().setTo(HELLO_WORLD).setBody("hello");
        Map<String, String> none = Map.of();
        var rpc = assertThrows(IllegalArgumentException.class, () -> po.request(event, WAIT_MS, none, endpoint, true));
        assertEquals(NO_CREDENTIAL_IN_TARGET, rpc.getMessage());
        var async = assertThrows(IllegalArgumentException.class,
                () -> po.asyncRequest(event, WAIT_MS, none, endpoint, true));
        assertEquals(NO_CREDENTIAL_IN_TARGET, async.getMessage());
        // a route that event-over-http.yaml maps to such a target
        EventEmitter emitter = EventEmitter.getInstance();
        EventEnvelope mapped = new EventEnvelope().setTo("mock.refused.target").setBody("hello");
        var sent = assertThrows(IllegalArgumentException.class, () -> emitter.send(mapped));
        assertEquals(NO_CREDENTIAL_IN_TARGET, sent.getMessage());
        var requested = assertThrows(IllegalArgumentException.class, () -> po.request(mapped, WAIT_MS));
        assertEquals(NO_CREDENTIAL_IN_TARGET, requested.getMessage());
    }

    @Test
    void aTargetHostThatIsNoUrlIsNamedByItsFault() throws ExecutionException, InterruptedException {
        String target = "http://" + USER_INFO + "@127.0.0.1:" + port + " x";
        // the model refuses the host when it is set
        AsyncHttpRequest model = new AsyncHttpRequest();
        var refused = assertThrows(IllegalArgumentException.class, () -> model.setTargetHost(target));
        assertEquals("Invalid host - Illegal character in authority", refused.getMessage());
        // a request that arrives as a map reaches the client, which refuses it
        Map<String, Object> request = new HashMap<>(new AsyncHttpRequest().setMethod("GET")
                .setTargetHost("http://127.0.0.1:" + port).setUrl("/api/hello/world").toMap());
        request.put("host", target);
        EventEnvelope response = call(request);
        assertEquals(400, response.getStatus(), String.valueOf(response.getBody()));
        assertEquals("Invalid target host - Illegal character in authority", response.getBody());
    }

    @Test
    void aRefusedCookieIsNamedWithoutItsValue() throws InterruptedException {
        AsyncHttpRequest request = new AsyncHttpRequest();
        try (LogCapture capture = new LogCapture(AsyncHttpRequest.class)) {
            // the encoder's own message repeats a value whose wrapping quotes are not balanced
            request.setCookie("session", "\"placeholder-value");
            assertEquals("Invalid cookie ignored (session) - invalid value",
                    capture.await("Invalid cookie ignored (session)", 0));
            request.setCookie("bad name", "placeholder-value");
            assertEquals("Invalid cookie ignored (bad name) - invalid name",
                    capture.await("Invalid cookie ignored (bad name)", 0));
            request.setCookie("theme", "dark");
            assertEquals(2, capture.lines().size(), () -> String.valueOf(capture.lines()));
        }
        assertNull(request.getCookie("session"));
        assertNull(request.getCookie("bad name"));
        assertEquals("dark", request.getCookie("theme"));
        // the kind of fault, for the edge that filters a request's cookies
        assertEquals("invalid value", AsyncHttpRequest.cookieFault("session", "\"placeholder-value"));
        assertEquals("invalid value", AsyncHttpRequest.cookieFault("session", null));
        assertEquals("invalid name", AsyncHttpRequest.cookieFault("bad name", "dark"));
        assertNull(AsyncHttpRequest.cookieFault("theme", "dark"));
    }

    @Test
    void anInvalidRestEntryIsNamedByItsMethodsAndItsUrl() {
        RoutingEntry routing = RoutingEntry.getInstance();
        String masked = "http://***@127.0.0.1:" + port;
        List<String> expected = List.of(
                "Skip invalid REST entry - GET /api/refused/methods-not-a-list",
                "Skip invalid entry - cors ID no_such_cors is not found, [GET] /api/refused/unknown-cors",
                "Skip invalid entry - headers ID no_such_headers is not found, [GET] /api/refused/unknown-headers",
                "Skip invalid entry - authentication service name [GET] /api/refused/invalid-auth",
                "Skip invalid entry - authentication service name [GET] /api/refused/auth-parts",
                "Skip invalid entry - missing default authentication: [GET] /api/refused/no-default-auth",
                "Skip invalid entry - authentication service name [GET] /api/refused/auth-service",
                "Skip invalid entry with HTTP target - service URL " + masked + "/base - Must not contain path",
                "Skip invalid entry with HTTP target - service URL " + masked + " - Must not contain query",
                "Skip invalid entry with HTTP target - service URL " + masked
                        + "/a b - Illegal character in path",
                "Skip entry with invalid URL [GET] /api/refused/bad-url/{id}*",
                "Skip entry with invalid method [FETCH] /api/refused/unknown-method/*");
        try (LogCapture capture = new LogCapture(RoutingEntry.class)) {
            routing.load(new ConfigReader("classpath:/refused-rest-entries.yaml"));
            List<String> lines = capture.lines();
            for (String line : expected) {
                assertTrue(lines.contains(line), () -> line + " is not among " + lines);
            }
            for (String line : lines) {
                assertFalse(line.contains("placeholder") || line.contains("someone"), line);
            }
        } finally {
            // load() adds to the routing table of the process: the application's entries are loaded again
            routing.load(new ConfigReader(APPLICATION_REST_CONFIG));
        }
    }

    private EventEnvelope call(Map<String, Object> request) throws ExecutionException, InterruptedException {
        PostOffice po = new PostOffice("unit.test", "30001", "TEST /refusal/texts");
        return po.request(new EventEnvelope().setTo(AsyncHttpClient.ASYNC_HTTP_REQUEST).setBody(request),
                WAIT_MS).get();
    }
}
