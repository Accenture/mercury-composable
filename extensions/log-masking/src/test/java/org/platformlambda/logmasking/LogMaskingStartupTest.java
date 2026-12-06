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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The check that runs before an application's functions load: rules that could not be read stop the
 * start, and rules that were read, or a configuration that names no masking step, do not.
 */
class LogMaskingStartupTest {
    private final AtomicInteger stopped = new AtomicInteger();

    @BeforeEach
    void countInPlaceOfStopping() {
        LogMasking.reset();
        LogMaskingStartup.onRefusal(stopped::incrementAndGet);
    }

    @AfterEach
    void forget() {
        LogMasking.reset();
        LogMaskingStartup.onRefusal(() -> { });
    }

    @Test
    void rulesThatCouldNotBeReadStopTheStart() {
        LogMasking.createPolicy("classpath:/refused-rules.yaml");
        new LogMaskingStartup().start(new String[0]);
        assertEquals(1, stopped.get());
    }

    @Test
    void aRuleFileThatIsNotThereStopsTheStart() {
        LogMasking.createPolicy("classpath:/no-such-rules.yaml");
        new LogMaskingStartup().start(new String[0]);
        assertEquals(1, stopped.get());
    }

    @Test
    void rulesThatWereReadDoNotStopTheStart() {
        LogMasking.createPolicy("classpath:/log-masking.yaml");
        new LogMaskingStartup().start(new String[0]);
        assertEquals(0, stopped.get());
    }

    @Test
    void aConfigurationWithoutTheStepDoesNotStopTheStart() {
        new LogMaskingStartup().start(new String[0]);
        assertEquals(0, stopped.get());
    }

    @Test
    void theLatestConfigurationDecides() {
        LogMasking.createPolicy("classpath:/refused-rules.yaml");
        LogMasking.createPolicy("classpath:/log-masking.yaml");
        new LogMaskingStartup().start(new String[0]);
        assertEquals(0, stopped.get());
    }
}
