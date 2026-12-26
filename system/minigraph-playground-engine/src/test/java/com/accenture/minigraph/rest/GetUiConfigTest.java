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

package com.accenture.minigraph.rest;

import org.junit.jupiter.api.Test;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.system.Platform;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the application tells the web application's shell: the mode from {@code app.env}, the application's
 * name, the name of the Minigraph panel and the modules on offer - the Playground in development mode, and
 * the inbox where the engine relays the Inbox page's calls ({@code inbox.ui.enabled}).
 */
class GetUiConfigTest {

    @Test
    void developmentModeOffersThePlayground() {
        var answer = GetUiConfig.describe("dev", "my-app", null, null);
        assertEquals(Map.of("dev", true, "name", "my-app", "panel_name", "", "modules", List.of("playground")), answer);
        assertEquals(List.of("dev", "name", "panel_name", "modules"), List.copyOf(answer.keySet()));
    }

    @Test
    void anyOtherModeOrNoneOffersNothing() {
        for (var env : new String[] {null, "", "prod", "DEV", "dev ", "development", "test"}) {
            var answer = GetUiConfig.describe(env, "my-app", "My Awesome Dev Dashboard", null);
            assertEquals(Map.of("dev", false, "name", "my-app", "panel_name", "", "modules", List.of()), answer,
                    "app.env=" + env);
        }
    }

    @Test
    void thePanelNameIsReportedTrimmedInDevelopmentModeAlone() {
        assertEquals("R&D <dev> \"blue\" 'team'",
                GetUiConfig.describe("dev", "my-app", "  R&D <dev> \"blue\" 'team'  ", null).get("panel_name"));
        assertEquals("", GetUiConfig.describe("dev", "my-app", "   ", null).get("panel_name"));
        assertEquals("", GetUiConfig.describe("prod", "my-app", "Ops Board", null).get("panel_name"));
    }

    @Test
    void anApplicationWithoutANameReportsAnEmptyOne() {
        assertEquals("", GetUiConfig.describe("dev", null, null, null).get("name"));
        assertEquals("my-app", GetUiConfig.describe("dev", "  my-app ", null, null).get("name"));
    }

    @Test
    void theInboxIsOnOfferInEveryModeWhenItsSwitchIsOn() {
        assertEquals(List.of("playground", "inbox"),
                GetUiConfig.describe("dev", "my-app", null, "true").get("modules"));
        assertEquals(List.of("inbox"), GetUiConfig.describe("prod", "my-app", null, "true").get("modules"));
        assertEquals(List.of("inbox"), GetUiConfig.describe(null, "my-app", null, "TRUE").get("modules"));
        // the switch is read as the condition that registers the relay reads it: true and nothing else
        for (var value : new String[] {null, "", "false", "yes", "1", "on", " true"}) {
            assertEquals(List.of(), GetUiConfig.describe("prod", "my-app", null, value).get("modules"),
                    "inbox.ui.enabled=" + value);
            assertEquals(List.of("playground"), GetUiConfig.describe("dev", "my-app", null, value).get("modules"),
                    "inbox.ui.enabled=" + value);
        }
        // the inbox changes nothing else of the answer
        var answer = GetUiConfig.describe("prod", "my-app", "Ops Board", "true");
        assertEquals(Map.of("dev", false, "name", "my-app", "panel_name", "", "modules", List.of("inbox")), answer);
    }

    @Test
    void theFunctionAnswersFromTheApplicationsConfiguration() {
        // app.env=dev and inbox.ui.enabled=true in the test configuration
        System.setProperty(GetUiConfig.PANEL_NAME, "My Awesome Dev Dashboard");
        try {
            var renamed = new GetUiConfig().handleEvent(Map.of(), new AsyncHttpRequest(), 1);
            assertEquals(true, renamed.get("dev"));
            assertEquals(Platform.getInstance().getName(), renamed.get("name"));
            assertEquals("My Awesome Dev Dashboard", renamed.get("panel_name"));
            assertEquals(List.of("playground", "inbox"), renamed.get("modules"));
        } finally {
            System.clearProperty(GetUiConfig.PANEL_NAME);
        }
        assertEquals("", new GetUiConfig().handleEvent(Map.of(), new AsyncHttpRequest(), 1).get("panel_name"));
    }
}
