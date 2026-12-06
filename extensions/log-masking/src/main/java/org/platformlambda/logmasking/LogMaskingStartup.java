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

import org.platformlambda.core.annotations.BeforeApplication;
import org.platformlambda.core.models.EntryPoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicReference;

/**
 * The check that runs before an application's functions load: a rule file that could not be read, or
 * a pattern that does not compile, stops the start. A filter that quietly filters nothing is worse
 * than none.
 * <p>
 * It also says, once, what is in force: the number of rules and where they were read from, or that the
 * module is on the class path while the log4j2 configuration names no {@code LogMasking} step, in which
 * case nothing is masked.
 */
@BeforeApplication(sequence = 1)
public class LogMaskingStartup implements EntryPoint {
    private static final Logger log = LoggerFactory.getLogger(LogMaskingStartup.class);
    private static final AtomicReference<Runnable> STOP = new AtomicReference<>(LogMaskingStartup::exit);

    /** Replace what a refusal does to the process (for the tests, which must not end their JVM). */
    static void onRefusal(Runnable action) {
        STOP.set(action);
    }

    @Override
    public void start(String[] args) {
        LogMasking.Status status = LogMasking.status();
        if (status == null) {
            log.warn("The log-masking module is on the class path and the log4j2 configuration names no "
                    + "LogMasking step - nothing is masked");
        } else if (status.refusal() != null) {
            log.error("Application cannot start because the rules of the log filter cannot be used - {}",
                    status.refusal());
            STOP.get().run();
        } else {
            log.info("Log masking is in force: {} rule(s) of {}, max.length {}",
                    status.rules(), status.location(), status.maxLength());
        }
    }

    private static void exit() {
        System.exit(-1);
    }
}
