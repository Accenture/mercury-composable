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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.platformlambda.core.util.ConfigReader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The hot-deployment keys as a configuration file sets them. Configuration names are hierarchical - a key holds a
 * value or other keys, never both - so a key that a file sets under a switch replaces the switch's value with a map.
 * Through 4.12.33 the throttle was named {@code graph.hot.deploy.throttle}, under the deploy switch: set in a file
 * beside the switch, it turned hot deploy off and no line said why. The other tests configure hot deployment through
 * {@link HotDeployment#configure(boolean, boolean, String, long)}, which reads no key at all.
 */
class HotDeploymentConfigTest {
    private static final String ON = "=true";

    @TempDir
    Path work;

    @AfterEach
    void restore() {
        HotDeployment.reset();
    }

    private ConfigReader fileWith(String... lines) throws IOException {
        var file = work.resolve("application.properties");
        Files.writeString(file, String.join("\n", lines) + "\n"
                + HotDeployment.LOCATION_KEY + "=file:" + work.resolve("hot") + "\n");
        return new ConfigReader("file:" + file);
    }

    @Test
    void theThrottleSetBesideTheSwitchLeavesHotDeployOn() throws IOException {
        // the file names the throttle by the engine's own constant, so this test fails for any name under the switch
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.UNDEPLOY_KEY + ON,
                HotDeployment.THROTTLE_KEY + "=500");
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
        HotDeployment.configure(config);
        assertTrue(HotDeployment.canDeploy());
        assertTrue(HotDeployment.canUndeploy());
        assertEquals(500, HotDeployment.throttle());
    }

    @Test
    void aSwitchAloneIsReadAsItIsSet() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.UNDEPLOY_KEY + "=false");
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.UNDEPLOY_KEY));
        HotDeployment.configure(config);
        assertTrue(HotDeployment.canDeploy());
        assertFalse(HotDeployment.canUndeploy());
        assertEquals(0, HotDeployment.throttle());
    }

    @Test
    void theRetiredThrottleNameInAFileHidesTheSwitchAndIsReported() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.UNDEPLOY_KEY + ON,
                HotDeployment.RETIRED_THROTTLE_KEY + "=500");
        var hidden = HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY);
        assertNotNull(hidden);
        // the line names the switch, the key that hides it, and the name to use
        assertTrue(hidden.startsWith(HotDeployment.DEPLOY_KEY + " is OFF for this run"), hidden);
        assertTrue(hidden.contains("hidden by " + HotDeployment.RETIRED_THROTTLE_KEY + ":"), hidden);
        assertTrue(hidden.endsWith(HotDeployment.RETIRED_THROTTLE_KEY + " is renamed "
                + HotDeployment.THROTTLE_KEY), hidden);
        // the switch beside it is not hidden, and stays as it is set
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.UNDEPLOY_KEY));
        HotDeployment.configure(config);
        assertFalse(HotDeployment.canDeploy());
        assertTrue(HotDeployment.canUndeploy());
    }

    @Test
    void anyKeyUnderASwitchIsReportedByName() throws IOException {
        var config = fileWith(HotDeployment.UNDEPLOY_KEY + ON, HotDeployment.UNDEPLOY_KEY + ".confirm=yes",
                HotDeployment.UNDEPLOY_KEY + ".audit=on");
        var hidden = HotDeployment.hiddenSwitch(config, HotDeployment.UNDEPLOY_KEY);
        assertNotNull(hidden);
        assertTrue(hidden.contains("hidden by " + HotDeployment.UNDEPLOY_KEY + ".audit, "
                + HotDeployment.UNDEPLOY_KEY + ".confirm:"), hidden);
        assertFalse(hidden.contains("renamed"), hidden);
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
    }

    @Test
    void theRetiredThrottleNameIsStillReadAsASystemProperty() throws IOException {
        // a system property is read by its whole name before the files, so it never hid the switch
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON);
        System.setProperty(HotDeployment.RETIRED_THROTTLE_KEY, "250");
        try {
            assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
            HotDeployment.configure(config);
            assertTrue(HotDeployment.canDeploy());
            assertEquals(250, HotDeployment.throttle());
        } finally {
            System.clearProperty(HotDeployment.RETIRED_THROTTLE_KEY);
        }
    }

    @Test
    void theNewNameWinsOverTheRetiredOne() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.THROTTLE_KEY + "=100");
        System.setProperty(HotDeployment.RETIRED_THROTTLE_KEY, "250");
        try {
            HotDeployment.configure(config);
            assertEquals(100, HotDeployment.throttle());
        } finally {
            System.clearProperty(HotDeployment.RETIRED_THROTTLE_KEY);
        }
    }
}
