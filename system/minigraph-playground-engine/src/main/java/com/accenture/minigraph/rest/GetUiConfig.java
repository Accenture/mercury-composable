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

import org.platformlambda.core.annotations.PreLoad;
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.models.TypedLambdaFunction;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.util.AppConfigReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the application is, for the web application's shell: {@code GET /api/ui/config}.
 * <p>
 * The page asks once when it starts and registers its modules from the answer - the mode, the application's
 * name, the name of the Minigraph panel and the modules on offer. The function exists in every environment.
 * Its answer is a courtesy to the page and not a gate: every Playground service is absent outside development
 * ({@code app.env=dev}), and the relay of the Inbox page is absent without its switch
 * ({@code inbox.ui.enabled}, {@link InboxRelay}), whatever a page shows.
 */
@PreLoad(route = "get.ui.config", instances = 10)
public class GetUiConfig implements TypedLambdaFunction<AsyncHttpRequest, Map<String, Object>> {
    private static final Logger log = LoggerFactory.getLogger(GetUiConfig.class);
    /** the application property that renames the Minigraph panel */
    public static final String PANEL_NAME = "playground.panel.name";
    /** the module that holds the MiniGraph playground and the JSON-Path playground */
    static final String PLAYGROUND_MODULE = "playground";
    /** the module that holds the Inbox page, which the engine offers when it relays the page's calls */
    static final String INBOX_MODULE = "inbox";
    private static final String TRUE = "true";
    private static final String APP_ENV = "app.env";
    private static final String DEV_MODE = "dev";
    private final Map<String, Object> answer;

    public GetUiConfig() {
        var config = AppConfigReader.getInstance();
        answer = describe(config.getProperty(APP_ENV), Platform.getInstance().getName(),
                            config.getProperty(PANEL_NAME), config.getProperty(InboxRelay.ENABLED));
        log.info("UI config - development mode {}, modules {}", answer.get("dev"), answer.get("modules"));
    }

    /**
     * The answer for an application: development mode is {@code app.env=dev} and nothing else, the Playground is
     * on offer in development mode alone, and the panel name belongs to the Playground. The inbox is on offer
     * in every mode when its switch is {@code true}, as the condition that registers its relay reads it.
     *
     * @param env the value of app.env, or null
     * @param name the application's name, or null
     * @param panelName the value of playground.panel.name, or null
     * @param inbox the value of inbox.ui.enabled, or null
     * @return the answer, with every key present
     */
    static Map<String, Object> describe(String env, String name, String panelName, String inbox) {
        var dev = DEV_MODE.equals(env);
        var modules = new ArrayList<String>();
        if (dev) {
            modules.add(PLAYGROUND_MODULE);
        }
        if (TRUE.equalsIgnoreCase(inbox)) {
            modules.add(INBOX_MODULE);
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("dev", dev);
        result.put("name", name == null? "" : name.trim());
        result.put("panel_name", dev && panelName != null? panelName.trim() : "");
        result.put("modules", List.copyOf(modules));
        return result;
    }

    @Override
    public Map<String, Object> handleEvent(Map<String, String> headers, AsyncHttpRequest input, int instance) {
        return answer;
    }
}
