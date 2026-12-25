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

import org.platformlambda.core.annotations.MainApplication;
import org.platformlambda.core.models.EntryPoint;
import org.platformlambda.core.system.AutoStart;
import org.platformlambda.core.system.EventEmitter;
import org.platformlambda.core.system.Platform;
import org.platformlambda.core.util.AppConfigReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * The Simple inbox: a sample gateway of the ask-a-person protocol (RFC-0022 section 13) that writes each question
 * as a Markdown file of {@code curl} commands. It is the inbox that an auto-pilot AI agent and a person screen
 * together, and it shows how a reply resumes a graph.
 * <p>
 * There is little to start here. {@code KafkaFlowAutoStart} of minimalist-kafka reads
 * {@code kafka-flow-adapter.yaml} and binds the question topic and the notify topic to {@code simple.inbox.intake}
 * under this application's own consumer group, so it gets every message whichever other gateway reads it too.
 * This class starts the timer of the sweep, which marks expired questions and publishes the comments that a
 * person or an agent wrote into a file.
 */
@MainApplication
public class MainApp implements EntryPoint {
    private static final Logger log = LoggerFactory.getLogger(MainApp.class);
    private static final long SWEEP_INTERVAL = 30_000L;

    public static void main(String[] args) {
        AutoStart.main(args);
    }

    @Override
    public void start(String[] args) {
        Platform.getInstance().getVertx().setPeriodic(SWEEP_INTERVAL,
                t -> EventEmitter.getInstance().send(InboxSweep.ROUTE, Map.of()));
        var topic = InboxSweep.topicOf(AppConfigReader.getInstance().getProperty(InboxSweep.TOPIC_KEY));
        log.info("The Simple inbox writes into {} and publishes comments to topic {}", SimpleInbox.shared().folder(),
                topic);
    }
}
