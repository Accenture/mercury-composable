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

package com.accenture.minigraph.start;

/**
 * The engine's start-up steps for hot deployment, for a test that starts an instance again in one JVM: the
 * configuration is read, and the durable copy is read once. They are the two calls {@code CompileGraph} makes
 * before the HTTP server opens, and they are visible in the engine's own package only.
 */
public final class EngineRestart {

    private EngineRestart() {
        // a test helper
    }

    public static void restart() {
        HotDeployment.configure();
        HotDeployment.reconcileAll();
    }
}
