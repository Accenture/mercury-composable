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
 * name, the name of the Minigraph panel and the modules on offer.
 */
class GetUiConfigTest {

    @Test
    void developmentModeOffersThePlayground() {
        var answer = GetUiConfig.describe("dev", "my-app", null);
        assertEquals(Map.of("dev", true, "name", "my-app", "panel_name", "", "modules", List.of("playground")), answer);
        assertEquals(List.of("dev", "name", "panel_name", "modules"), List.copyOf(answer.keySet()));
    }

    @Test
    void anyOtherModeOrNoneOffersNothing() {
        for (var env : new String[] {null, "", "prod", "DEV", "dev ", "development", "test"}) {
            var answer = GetUiConfig.describe(env, "my-app", "My Awesome Dev Dashboard");
            assertEquals(Map.of("dev", false, "name", "my-app", "panel_name", "", "modules", List.of()), answer,
                    "app.env=" + env);
        }
    }

    @Test
    void thePanelNameIsReportedTrimmedInDevelopmentModeAlone() {
        assertEquals("R&D <dev> \"blue\" 'team'",
                GetUiConfig.describe("dev", "my-app", "  R&D <dev> \"blue\" 'team'  ").get("panel_name"));
        assertEquals("", GetUiConfig.describe("dev", "my-app", "   ").get("panel_name"));
        assertEquals("", GetUiConfig.describe("prod", "my-app", "Ops Board").get("panel_name"));
    }

    @Test
    void anApplicationWithoutANameReportsAnEmptyOne() {
        assertEquals("", GetUiConfig.describe("dev", null, null).get("name"));
        assertEquals("my-app", GetUiConfig.describe("dev", "  my-app ", null).get("name"));
    }

    @Test
    void theFunctionAnswersFromTheApplicationsConfiguration() {
        // app.env=dev in the test configuration
        System.setProperty(GetUiConfig.PANEL_NAME, "My Awesome Dev Dashboard");
        try {
            var renamed = new GetUiConfig().handleEvent(Map.of(), new AsyncHttpRequest(), 1);
            assertEquals(true, renamed.get("dev"));
            assertEquals(Platform.getInstance().getName(), renamed.get("name"));
            assertEquals("My Awesome Dev Dashboard", renamed.get("panel_name"));
            assertEquals(List.of("playground"), renamed.get("modules"));
        } finally {
            System.clearProperty(GetUiConfig.PANEL_NAME);
        }
        assertEquals("", new GetUiConfig().handleEvent(Map.of(), new AsyncHttpRequest(), 1).get("panel_name"));
    }
}
