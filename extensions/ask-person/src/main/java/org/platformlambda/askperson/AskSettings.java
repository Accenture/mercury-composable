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

package org.platformlambda.askperson;

import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.common.ConfigBase;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The extension's configuration (RFC-0022 section 8). Each key holds a value and none lies under another that holds
 * one.
 *
 * @param tokenKey {@code ask.token.key}: the signing text, or blank when it is not set
 * @param previousKey {@code ask.token.previous-key}: accepted for verification during a rotation, or blank
 * @param resumeUrl {@code ask.resume.url}: the graph endpoint as a gateway reaches it, with {@code {graph_id}}
 * @param questionTopic {@code ask.topic.question}: the topic of a node that names none
 * @param notifyTopic {@code ask.topic.notify}: the notify topic of a node that names none
 * @param publishRoute {@code ask.publish.route}: the function that publishes
 * @param correlationHeader {@code http.correlation.id.header}: the header a reply carries the correlation id in
 */
public record AskSettings(String tokenKey, String previousKey, String resumeUrl, String questionTopic,
                          String notifyTopic, String publishRoute, String correlationHeader) {
    public static final String TOKEN_KEY = "ask.token.key";
    public static final String PREVIOUS_KEY = "ask.token.previous-key";
    public static final String RESUME_URL = "ask.resume.url";
    public static final String QUESTION_TOPIC = "ask.topic.question";
    public static final String NOTIFY_TOPIC = "ask.topic.notify";
    public static final String PUBLISH_ROUTE = "ask.publish.route";
    public static final String GRAPH_ID = "{graph_id}";
    private static final String CORRELATION_HEADER = "http.correlation.id.header";

    /**
     * @return the settings as the application's configuration gives them now
     */
    public static AskSettings fromConfig() {
        return from(AppConfigReader.getInstance());
    }

    /**
     * @param config a configuration
     * @return the settings as that configuration gives them, with the default of each key it does not set
     */
    public static AskSettings from(ConfigBase config) {
        var port = config.getProperty("rest.server.port", config.getProperty("server.port", "8085"));
        return new AskSettings(
                config.getProperty(TOKEN_KEY, ""),
                config.getProperty(PREVIOUS_KEY, ""),
                config.getProperty(RESUME_URL, "http://127.0.0.1:" + port + "/api/graph/" + GRAPH_ID),
                config.getProperty(QUESTION_TOPIC, "ask-person"),
                config.getProperty(NOTIFY_TOPIC, "notify-person"),
                config.getProperty(PUBLISH_ROUTE, "simple.kafka.notification"),
                config.getProperty(CORRELATION_HEADER, "X-Correlation-Id"));
    }

    /**
     * @return the signing keys that are set, the current one first
     */
    List<byte[]> signingKeys() {
        var keys = new ArrayList<byte[]>();
        for (var text : List.of(tokenKey, previousKey)) {
            if (text != null && !text.isBlank()) {
                keys.add(text.getBytes(StandardCharsets.UTF_8));
            }
        }
        return keys;
    }
}
