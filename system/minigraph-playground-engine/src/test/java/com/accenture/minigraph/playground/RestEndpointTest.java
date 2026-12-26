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

package com.accenture.minigraph.playground;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.EventEnvelope;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.util.AppConfigReader;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.*;

class RestEndpointTest {
    private static final String ASYNC_HTTP_CLIENT = "async.http.request";
    private static String target;

    @BeforeAll
    static void setup() {
        AutoStart.main(new String[0]);
        var config = AppConfigReader.getInstance();
        var port = config.getProperty("rest.server.port");
        target = "http://localhost:" + port;
    }

    @SuppressWarnings("unchecked")
    @Test
    void testRestEndpoint() throws ExecutionException, InterruptedException {
        var po = EventEmitter.getInstance();
        // the web application's entry page: the shell, the same page in every environment
        var uiPage = new AsyncHttpRequest().setMethod("GET").setTargetHost(target).setUrl("/index.html");
        uiPage.setHeader("Accept", "text/html");
        var uiHomePage = po.request(new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(uiPage), 5000).get();
        assertEquals(200, uiHomePage.getStatus());
        assertInstanceOf(String.class, uiHomePage.getBody());
        var uiPayload = (String) uiHomePage.getBody();
        assertTrue(uiPayload.trim().endsWith("</html>"));
        assertTrue(uiPayload.contains("<div id=\"root\"></div>"));
        // "/" reaches it too, and so does the route of a view, so that a reload on the view returns the page
        for (var path : new String[] {"/", "/json-path", "/inbox", "/inbox/history", "/inbox/messages/q-1",
                                      "/inbox/transcripts/c-1"}) {
            var page = new AsyncHttpRequest().setMethod("GET").setTargetHost(target).setUrl(path);
            page.setHeader("Accept", "text/html");
            var served = po.request(new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(page), 5000).get();
            assertEquals(200, served.getStatus(), path);
            assertEquals(uiPayload, served.getBody(), path);
        }
        // what the application is, for the shell: app.env=dev in the test configuration
        var config = new AsyncHttpRequest().setMethod("GET").setTargetHost(target).setUrl("/api/ui/config");
        config.setHeader("Accept", "application/json");
        var configResponse = po.request(new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(config), 5000).get();
        assertEquals(200, configResponse.getStatus());
        assertInstanceOf(Map.class, configResponse.getBody());
        Map<String, Object> answer = (Map<String, Object>) configResponse.getBody();
        assertEquals(true, answer.get("dev"));
        // inbox.ui.enabled=true in the test configuration, so the engine names the inbox too
        assertEquals(List.of("playground", "inbox"), answer.get("modules"));
        assertEquals("", answer.get("panel_name"));
        // the legacy WebSocket consoles are retired with their endpoint
        for (var id : new String[] {"graph", "json"}) {
            var console = new AsyncHttpRequest().setMethod("GET").setTargetHost(target).setUrl("/api/ws/" + id);
            console.setHeader("Accept", "application/json");
            var gone = po.request(new EventEnvelope().setTo(ASYNC_HTTP_CLIENT).setBody(console), 5000).get();
            assertEquals(404, gone.getStatus(), id);
        }
    }
}
