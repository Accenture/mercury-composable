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

import com.accenture.minigraph.start.HotDeployment.Refused;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The hot-deployment keys as a configuration file sets them. Configuration names are hierarchical - a key holds a
 * value or other keys, never both - so a key that a file sets under a switch replaces the switch's value with a map.
 * Through 4.12.33 the throttle was named {@code graph.hot.deploy.throttle}, under the deploy switch: set in a file
 * beside the switch, it turned hot deploy off and no line said why. The other tests configure hot deployment through
 * {@link HotDeployment#configure(boolean, String, long)}, which reads no key at all.
 * <p>
 * One switch governs deploy, undeploy and the list (RFC-0021): {@code graph.hot.undeploy}, the second switch
 * through 4.12.33, decides nothing and is reported, and {@code graph.hot.store} selects the durable copy.
 */
class HotDeploymentConfigTest {
    private static final String ON = "=true";
    private static final String OFF = "=false";
    private static final String RETIRED = HotDeployment.RETIRED_UNDEPLOY_KEY + " is retired - "
            + HotDeployment.DEPLOY_KEY + " is the one switch for deploy and undeploy";
    private static final String PLEASE_REMOVE = "; please remove the key";
    private static final String NOT_DEPLOYED = "unit-hot-config-none";

    @TempDir
    Path work;

    @AfterEach
    void restore() {
        HotDeployment.setStore(null);
        HotDeployment.reset();
    }

    private ConfigReader fileWith(String... lines) throws IOException {
        var file = work.resolve("application.properties");
        Files.writeString(file, String.join("\n", lines) + "\n"
                + HotDeployment.LOCATION_KEY + "=file:" + work.resolve("hot") + "\n");
        return new ConfigReader("file:" + file);
    }

    /** The answer of an undeploy for a set that is not deployed: 404 when hot deployment is on, 503 when off. */
    private static Refused undeployRefused() {
        return assertThrows(Refused.class, () -> HotDeployment.undeploy(NOT_DEPLOYED));
    }

    @Test
    void theThrottleSetBesideTheSwitchLeavesHotDeployOn() throws IOException {
        // the file names the throttle by the engine's own constant, so this test fails for any name under the switch
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.THROTTLE_KEY + "=500");
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
        HotDeployment.configure(config);
        assertTrue(HotDeployment.isEnabled());
        assertEquals(500, HotDeployment.throttle());
    }

    @Test
    void theOneSwitchTurnsOnDeployAndUndeploy() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON);
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
        assertNull(HotDeployment.retiredSwitch(config, true), "the retired switch is not set");
        HotDeployment.configure(config);
        assertTrue(HotDeployment.isEnabled());
        assertEquals(0, HotDeployment.throttle());
        // an undeploy is served: a set that is not deployed is 404, where a switch that is off is 503
        assertEquals(404, undeployRefused().getStatus());
    }

    @Test
    void theOneSwitchOffTurnsOffDeployAndUndeploy() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + OFF);
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
        var refused = undeployRefused();
        assertEquals(503, refused.getStatus());
        assertEquals("hot deployment is off on this engine (" + HotDeployment.DEPLOY_KEY + ")",
                refused.getMessage());
    }

    @Test
    void theRetiredUndeploySwitchOffNoLongerStopsAnUndeploy() throws IOException {
        // deploy on and undeploy off, through 4.12.33: a set could be deployed and not removed
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.RETIRED_UNDEPLOY_KEY + OFF);
        assertEquals(RETIRED + ", so the undeploy entry is served" + PLEASE_REMOVE,
                HotDeployment.retiredSwitch(config, true));
        HotDeployment.configure(config);
        assertTrue(HotDeployment.isEnabled());
        assertEquals(404, undeployRefused().getStatus());
    }

    @Test
    void theRetiredUndeploySwitchOnNoLongerTurnsHotDeploymentOn() throws IOException {
        // deploy off and undeploy on, through 4.12.33: the folder was read, its sets served and removable
        var config = fileWith(HotDeployment.DEPLOY_KEY + OFF, HotDeployment.RETIRED_UNDEPLOY_KEY + ON);
        assertEquals(RETIRED + ", and it is off: no hot-deployed set is served and none can be removed"
                + PLEASE_REMOVE, HotDeployment.retiredSwitch(config, false));
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
        assertEquals(503, undeployRefused().getStatus());
        // the retired switch alone, the one switch at its default
        var alone = fileWith(HotDeployment.RETIRED_UNDEPLOY_KEY + ON);
        HotDeployment.configure(alone);
        assertFalse(HotDeployment.isEnabled());
    }

    @Test
    void theRetiredUndeploySwitchThatChangesNothingIsStillReported() throws IOException {
        var both = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.RETIRED_UNDEPLOY_KEY + ON);
        assertEquals(RETIRED + PLEASE_REMOVE, HotDeployment.retiredSwitch(both, true));
        var neither = fileWith(HotDeployment.DEPLOY_KEY + OFF, HotDeployment.RETIRED_UNDEPLOY_KEY + OFF);
        assertEquals(RETIRED + PLEASE_REMOVE, HotDeployment.retiredSwitch(neither, false));
    }

    @Test
    void theRetiredThrottleNameInAFileHidesTheSwitchAndIsReported() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.RETIRED_THROTTLE_KEY + "=500");
        var hidden = HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY);
        assertNotNull(hidden);
        // the line names the switch, the key that hides it, and the name to use
        assertTrue(hidden.startsWith(HotDeployment.DEPLOY_KEY + " is OFF for this run"), hidden);
        assertTrue(hidden.contains("hidden by " + HotDeployment.RETIRED_THROTTLE_KEY + ":"), hidden);
        assertTrue(hidden.endsWith(HotDeployment.RETIRED_THROTTLE_KEY + " is renamed "
                + HotDeployment.THROTTLE_KEY), hidden);
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
    }

    @Test
    void anyKeyUnderTheSwitchIsReportedByName() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.DEPLOY_KEY + ".confirm=yes",
                HotDeployment.DEPLOY_KEY + ".audit=on");
        var hidden = HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY);
        assertNotNull(hidden);
        assertTrue(hidden.contains("hidden by " + HotDeployment.DEPLOY_KEY + ".audit, "
                + HotDeployment.DEPLOY_KEY + ".confirm:"), hidden);
        assertFalse(hidden.contains("renamed"), hidden);
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
    }

    @Test
    void theSiblingKeysLeaveTheSwitchAsItIsSet() throws IOException {
        // every key of the group in one file: each is a leaf beside the switch, none under it
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.STORE_KEY + "=folder",
                HotDeployment.THROTTLE_KEY + "=250", HotDeployment.RETIRED_UNDEPLOY_KEY + ON);
        assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
        assertNull(HotDeployment.storeProblem(config));
        HotDeployment.configure(config);
        assertTrue(HotDeployment.isEnabled());
        assertEquals(250, HotDeployment.throttle());
    }

    @Test
    void theRetiredThrottleNameIsStillReadAsASystemProperty() throws IOException {
        // a system property is read by its whole name before the files, so it never hid the switch
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON);
        System.setProperty(HotDeployment.RETIRED_THROTTLE_KEY, "250");
        try {
            assertNull(HotDeployment.hiddenSwitch(config, HotDeployment.DEPLOY_KEY));
            HotDeployment.configure(config);
            assertTrue(HotDeployment.isEnabled());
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

    @Test
    void theFolderIsTheDurableCopyByDefault() throws IOException {
        var unset = fileWith(HotDeployment.DEPLOY_KEY + ON);
        assertNull(HotDeployment.storeProblem(unset));
        HotDeployment.configure(unset);
        assertTrue(HotDeployment.isEnabled());
        assertNull(HotDeployment.storeDescription(), "no store: the folder is the durable copy");
        // the folder by name, with a store installed all the same: the key decides, and the store is not used
        HotDeployment.setStore(new HotDeploymentStoreTest.MemoryStore());
        var folder = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.STORE_KEY + "=folder");
        assertNull(HotDeployment.storeProblem(folder));
        HotDeployment.configure(folder);
        assertTrue(HotDeployment.isEnabled());
        assertNull(HotDeployment.storeDescription());
    }

    @Test
    void theStoreKeySelectsTheInstalledStore() throws IOException {
        HotDeployment.setStore(new HotDeploymentStoreTest.MemoryStore());
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON,
                HotDeployment.STORE_KEY + "=" + HotDeployment.REDIS_STORE);
        assertNull(HotDeployment.storeProblem(config));
        HotDeployment.configure(config);
        assertTrue(HotDeployment.isEnabled());
        assertEquals("memory:unit-test", HotDeployment.storeDescription());
        // the value is read as an optional service's condition is: without regard to case
        var upper = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.STORE_KEY + "=Redis");
        HotDeployment.configure(upper);
        assertEquals("memory:unit-test", HotDeployment.storeDescription());
    }

    @Test
    void theStoreWithoutItsExtensionTurnsHotDeploymentOffAndSaysWhy() throws IOException {
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON,
                HotDeployment.STORE_KEY + "=" + HotDeployment.REDIS_STORE);
        var problem = HotDeployment.storeProblem(config);
        assertEquals(HotDeployment.STORE_KEY + "=redis needs the minigraph-deploy-redis extension on the classpath,"
                + " which installs the deployment store", problem);
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
        // the entries are registered, since the switch is on, and their answer carries the reason
        var refused = undeployRefused();
        assertEquals(503, refused.getStatus());
        assertEquals("hot deployment is off on this engine (" + HotDeployment.DEPLOY_KEY + ") - " + problem,
                refused.getMessage());
    }

    @Test
    void aStoreTheEngineDoesNotKnowTurnsHotDeploymentOff() throws IOException {
        HotDeployment.setStore(new HotDeploymentStoreTest.MemoryStore());
        var config = fileWith(HotDeployment.DEPLOY_KEY + ON, HotDeployment.STORE_KEY + "=nfs");
        assertEquals(HotDeployment.STORE_KEY + " is folder or redis, not nfs", HotDeployment.storeProblem(config));
        HotDeployment.configure(config);
        assertFalse(HotDeployment.isEnabled());
        assertNull(HotDeployment.storeDescription());
    }

    @Test
    void aRefusedFolderIsNamedInTheAnswer() throws IOException {
        var file = work.resolve("refused.properties");
        Files.writeString(file, HotDeployment.DEPLOY_KEY + ON + "\n"
                + HotDeployment.LOCATION_KEY + "=classpath:/hot\n");
        HotDeployment.configure(new ConfigReader("file:" + file));
        assertFalse(HotDeployment.isEnabled());
        var refused = undeployRefused();
        assertEquals(503, refused.getStatus());
        assertTrue(refused.getMessage().startsWith("hot deployment is off on this engine ("
                + HotDeployment.DEPLOY_KEY + ") - " + HotDeployment.LOCATION_KEY + " must be a file:/ folder"),
                refused.getMessage());
        // the deploy and the list answer as the undeploy does: one status and one reason for the three
        var deploy = assertThrows(Refused.class, () -> HotDeployment.deploy(new byte[]{1}, null));
        assertEquals(503, deploy.getStatus());
        assertEquals(refused.getMessage(), deploy.getMessage());
        var list = assertThrows(Refused.class, HotDeployment::list);
        assertEquals(503, list.getStatus());
        assertEquals(refused.getMessage(), list.getMessage());
    }
}
