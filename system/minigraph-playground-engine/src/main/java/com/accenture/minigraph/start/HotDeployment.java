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

import com.accenture.minigraph.common.GraphModelGate;
import com.accenture.minigraph.common.GraphSet;
import com.accenture.minigraph.models.CompiledGraphs;
import org.platformlambda.core.util.AppConfigReader;
import org.platformlambda.core.util.ConfigReader;
import org.platformlambda.core.util.common.ConfigBase;
import org.platformlambda.core.util.Utility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

/**
 * Hot deploy and undeploy of graph sets (RFC-0017): a certified set deployed to a running engine, registered
 * through the deployment gate, and removed by name - without a restart.
 * <p>
 * The hot folder ({@code location.graph.deploy}, default {@code file:/tmp/deploy}) holds, per set, the package
 * {@code <id>.pack}, one unpacked {@code <graph-id>.json} per graph, and one engine-written record
 * {@code <id>.deployed.yaml} - the set's deployment record and its revision marker in one. A hot-deployable
 * set has exactly one main graph and is named after it, so the set name is the main graph's id and one string
 * is the handle everywhere. One switch, off by default, governs it: {@code graph.hot.deploy} lets a set be
 * deployed and removed, and makes the engine read the folder at startup and on demand. Through 4.12.33 a
 * second switch, {@code graph.hot.undeploy}, governed the removal; it is retired and decides nothing.
 * <ul>
 * <li>a configured manifest owns its ids: a set that holds a bundled id is refused rather than shadowing it;
 *     one hot set owns an id; a re-upload of the same set name replaces the set all or none;</li>
 * <li>the registry is replaced in one swap per deployment, so a run never sees half a set;</li>
 * <li>the records are the allowlist: a package copied into the folder by hand is ignored with a warning;</li>
 * <li>every other instance converges on demand: a registry lookup for a hot-deployed id reads the set's record
 *     and reconciles that set when the record changed or is gone, and a lookup for an unknown id checks whether a
 *     record of that name exists - no poll, no broadcast, no global file.</li>
 * </ul>
 * The REST entries that call {@link #deploy}, {@link #undeploy} and {@link #list} are the next work package of the
 * design; this class is the engine side they share with startup.
 * <p>
 * A {@link DeploymentStore} may take the folder's place as the durable copy (RFC-0021). The folder then is this
 * instance's own working copy: the store's record decides what is deployed, a deployment is committed to the
 * store between the gate and the swap, another instance learns of a change from the store's announcement, and
 * no lookup reads a record. {@code graph.hot.store} selects the durable copy: {@code folder}, the default, or
 * {@code redis}, the store an extension installs. The engine ships no store; without one, everything above
 * holds as written.
 */
public final class HotDeployment {
    private static final Logger log = LoggerFactory.getLogger(HotDeployment.class);
    private static final Utility util = Utility.getInstance();
    public static final String DEPLOY_KEY = "graph.hot.deploy";
    // the second switch through 4.12.33 - the one switch above governs deploy, undeploy and the list
    static final String RETIRED_UNDEPLOY_KEY = "graph.hot.undeploy";
    public static final String STORE_KEY = "graph.hot.store";
    static final String FOLDER_STORE = "folder";
    public static final String REDIS_STORE = "redis";
    private static final String REDIS_EXTENSION = "minigraph-deploy-redis";
    static final String LOCATION_KEY = "location.graph.deploy";
    static final String THROTTLE_KEY = "graph.hot.throttle";
    // the throttle's name through 4.12.33 - it lay under the deploy switch, and in a configuration file it
    // replaced the switch's value: names are hierarchical, so a key holds a value or other keys, never both
    static final String RETIRED_THROTTLE_KEY = "graph.hot.deploy.throttle";
    static final String DEFAULT_LOCATION = "file:/tmp/deploy";
    static final String RECORD_EXTENSION = ".deployed.yaml";
    private static final String JSON_EXT = ".json";
    private static final String FILE = "file:";
    private static final String FILE_PREFIX = "file:/";
    private static final String STAGING_PREFIX = ".staging-";
    private static final String DEFAULT_TEMP_DIR = "/tmp/graph";
    private static final String NOT_DEPLOYED = "not deployed - ";
    private static final String OFF_FOR_THIS_RUN = "Hot deployment is OFF for this run - ";
    private static final String OFF_ON_THIS_ENGINE = "hot deployment is off on this engine (" + DEPLOY_KEY + ")";
    private static final String RETIRED_SWITCH = RETIRED_UNDEPLOY_KEY + " is retired - " + DEPLOY_KEY
            + " is the one switch for deploy and undeploy";
    private static final String PLEASE_REMOVE = "; please remove the key";
    private static final String CANNOT_WRITE = "Unable to write the hot deployment folder - ";
    private static final String STORE_UNREACHABLE = "the deployment store cannot be reached - ";
    private static final String ONLY_HERE = "deployed on this instance only - the store holds no record of it";
    private static final String NOT_REGISTERED = "not registered on this instance";
    private static final String DEPLOYED = "deployed";
    private static final String SET_FIELD = GraphSet.SET;
    private static final String VERSION_FIELD = "version";
    private static final String SHA256_FIELD = "sha256";
    private static final String DEPLOYED_AT_FIELD = "deployed_at";
    private static final String GRAPHS_FIELD = "graphs";
    private static final String FILES_FIELD = "files";
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
    private static final AtomicReference<Settings> CONFIG = new AtomicReference<>(Settings.OFF);
    // deploy, undeploy and every reconcile serialize here; lookups read the maps below without it
    // (a ReentrantLock, not synchronized: a virtual thread must not pin its carrier)
    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final ConcurrentMap<String, Installed> BY_SET = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, String> REFUSALS = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Long> LAST_CHECK = new ConcurrentHashMap<>();
    // the durable copy when it is not the folder (RFC-0021): installed by an extension, null for the folder mode
    private static final AtomicReference<DeploymentStore> STORE = new AtomicReference<>();
    // store mode: true once this instance has read the store - an unknown graph id answers 503 until then
    private static final AtomicBoolean SYNCED = new AtomicBoolean(false);
    // store mode: the sets this instance runs that the store held no record of when it was last read
    private static final Set<String> UNRECORDED = ConcurrentHashMap.newKeySet();

    private HotDeployment() {
        // utility class
    }

    /**
     * The configuration of hot deployment for this run
     *
     * @param location the folder as configured (file:/...)
     * @param folder the folder as a path, or null when hot deployment is off
     * @param throttleMs the least time between two record reads for one set, 0 for every lookup
     * @param store the deployment store, or null when the folder is the durable copy
     * @param problem why the engine turned hot deployment off for this run though the switch is on, or null
     */
    record Settings(String location, Path folder, long throttleMs, DeploymentStore store, String problem) {
        static final Settings OFF = new Settings(DEFAULT_LOCATION, null, 0, null, null);

        static Settings off(String problem) {
            return new Settings(DEFAULT_LOCATION, null, 0, null, problem);
        }

        boolean enabled() {
            return folder != null;
        }

        String offReason() {
            return problem == null? OFF_ON_THIS_ENGINE : OFF_ON_THIS_ENGINE + " - " + problem;
        }

        boolean stored() {
            return store != null;
        }
    }

    /**
     * The bytes of a file in the hot folder, compared by value: two are equal when their content is equal.
     *
     * @param bytes the file's content
     */
    private record FileContent(byte[] bytes) {
        @Override
        public boolean equals(Object other) {
            return other instanceof FileContent(byte[] otherBytes) && Arrays.equals(bytes, otherBytes);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(bytes);
        }

        @Override
        public String toString() {
            return "FileContent[" + bytes.length + " bytes]";
        }
    }

    /**
     * A set registered from the hot folder on this instance
     *
     * @param sha256 the package's digest, as the record vouches for it
     * @param version the set's version field
     * @param graphs the graph ids the set holds
     * @param deployedAt the record's time
     * @param recordContent the record as read when the set was registered, for the cheap "unchanged" check
     */
    private record Installed(String sha256, String version, List<String> graphs, String deployedAt,
                             FileContent recordContent) {
    }

    /**
     * A set's record as read from {@code <id>.deployed.yaml}
     */
    private record DeployRecord(String set, String version, String sha256, String deployedAt, List<String> graphs,
                                List<String> files) {
    }

    /**
     * The answer to a request that deploys or undeploys a set
     *
     * @param set the set name, which is its main graph's id
     * @param version the set's version field, empty when the set has none
     * @param sha256 the package's digest
     * @param graphs the graph ids the set holds (deploy) or held (undeploy)
     * @param deployedAt the record's time
     * @param replaced the previous version when the set was already deployed, or null
     * @param changed false when the same bytes were already deployed and nothing moved
     */
    public record Deployment(String set, String version, String sha256, List<String> graphs, String deployedAt,
                             Replaced replaced, boolean changed) {
    }

    /**
     * The version a deployment replaced
     *
     * @param version the previous version field
     * @param sha256 the previous package's digest
     */
    public record Replaced(String version, String sha256) {
    }

    /**
     * One row of the list of deployed sets
     *
     * @param set the set name
     * @param version the version field
     * @param sha256 the package's digest the record vouches for
     * @param deployedAt the record's time
     * @param graphs the graph ids
     * @param status "deployed", or "not deployed - " and the reason on this instance
     */
    public record SetStatus(String set, String version, String sha256, String deployedAt, List<String> graphs,
                            String status) {
    }

    /**
     * What one pass over the deployment store did on this instance
     *
     * @param loaded the sets registered that this instance did not run
     * @param replaced the sets whose registered version was replaced by the store's
     * @param removed the sets removed because the store holds no record of them - only a {@code sync} removes
     * @param refused the sets the store holds that this instance did not register, each with its reason
     * @param unknown the sets this instance runs and keeps although the store holds no record of them
     */
    public record SyncResult(List<String> loaded, List<String> replaced, List<String> removed,
                             Map<String, String> refused, List<String> unknown) {
    }

    /**
     * A refused request to deploy or undeploy a set, with the HTTP status the REST entry answers and every reason.
     */
    public static final class Refused extends Exception {
        private final int status;
        private final transient List<String> reasons;

        Refused(int status, List<String> reasons) {
            super(String.join("; ", reasons));
            this.status = status;
            this.reasons = List.copyOf(reasons);
        }

        Refused(int status, String reason) {
            this(status, List.of(reason));
        }

        public int getStatus() {
            return status;
        }

        public List<String> getReasons() {
            return reasons;
        }
    }

    /**
     * Configure from the application's properties: the switch, the durable copy, the folder and the throttle.
     * The switch on makes the folder live: it must be a writable file:/ folder outside the Playground's temporary
     * folder. A folder that cannot be used, or a durable copy that is not there, turns hot deployment off for
     * this run, with an error.
     */
    static void configure() {
        configure(AppConfigReader.getInstance());
    }

    /**
     * Configure from a configuration - the application's own, or a test's that sets the keys in a file.
     *
     * @param config the configuration to read the switch, the durable copy, the folder and the throttle from
     */
    static void configure(ConfigBase config) {
        var on = switchOn(config, DEPLOY_KEY);
        var retired = retiredSwitch(config, on);
        if (retired != null) {
            log.warn("{}", retired);
        }
        var location = config.getProperty(LOCATION_KEY, DEFAULT_LOCATION).trim();
        var installed = STORE.get();
        var mode = storeMode(config);
        if (on && installed != null && FOLDER_STORE.equalsIgnoreCase(mode)) {
            log.warn("A deployment store is installed ({}) and {} is {} - the folder is the durable copy",
                    installed.describe(), STORE_KEY, FOLDER_STORE);
        }
        var store = REDIS_STORE.equalsIgnoreCase(mode)? installed : null;
        apply(on, location, throttleOf(config), store, on? storeProblem(config) : null);
    }

    /**
     * {@code graph.hot.undeploy} was the second switch through 4.12.33. The one switch governs deploy, undeploy
     * and the list, so the retired key decides nothing; a configuration that still sets it is told so, with
     * what that changes for this run.
     *
     * @param config the configuration
     * @param on the one switch as read
     * @return the line for the log, or null when the retired key is not set
     */
    static String retiredSwitch(ConfigBase config, boolean on) {
        var value = config.getProperty(RETIRED_UNDEPLOY_KEY);
        if (value == null) {
            return null;
        }
        var undeploy = "true".equalsIgnoreCase(value.trim());
        if (on && !undeploy) {
            return RETIRED_SWITCH + ", so the undeploy entry is served" + PLEASE_REMOVE;
        }
        if (!on && undeploy) {
            return RETIRED_SWITCH + ", and it is off: no hot-deployed set is served and none can be removed"
                    + PLEASE_REMOVE;
        }
        return RETIRED_SWITCH + PLEASE_REMOVE;
    }

    private static String storeMode(ConfigBase config) {
        var mode = config.getProperty(STORE_KEY, FOLDER_STORE).trim();
        return mode.isEmpty()? FOLDER_STORE : mode;
    }

    /**
     * The durable copy is the folder, or the store an extension installs. The engine ships no store, so the
     * store's name without its extension is a configuration that cannot run.
     *
     * @param config the configuration
     * @return why the durable copy that {@code graph.hot.store} names cannot be used, or null when it can
     */
    static String storeProblem(ConfigBase config) {
        var mode = storeMode(config);
        if (FOLDER_STORE.equalsIgnoreCase(mode)) {
            return null;
        }
        if (!REDIS_STORE.equalsIgnoreCase(mode)) {
            return STORE_KEY + " is " + FOLDER_STORE + " or " + REDIS_STORE + ", not " + mode;
        }
        return STORE.get() == null? STORE_KEY + "=" + REDIS_STORE + " needs the " + REDIS_EXTENSION
                + " extension on the classpath, which installs the deployment store" : null;
    }

    private static boolean switchOn(ConfigBase config, String key) {
        var hidden = hiddenSwitch(config, key);
        if (hidden != null) {
            log.error("{}", hidden);
            return false;
        }
        return "true".equalsIgnoreCase(config.getProperty(key, "false").trim());
    }

    /**
     * Configuration names are hierarchical: a key holds a value or other keys, never both. A key that a
     * configuration file sets under a switch replaces the switch's value with a map, and the switch reads as off.
     *
     * @param config the configuration
     * @param key the switch
     * @return what hides the switch's value, for the log, or null when nothing does
     */
    static String hiddenSwitch(ConfigBase config, String key) {
        if (!(config.get(key) instanceof Map<?, ?> under)) {
            return null;
        }
        var names = under.keySet().stream().map(name -> key + "." + name).sorted().toList();
        var renamed = names.contains(RETIRED_THROTTLE_KEY)
                ? " - " + RETIRED_THROTTLE_KEY + " is renamed " + THROTTLE_KEY : "";
        return key + " is OFF for this run - its value is hidden by " + String.join(", ", names)
                + ": a configuration key holds a value or other keys, never both" + renamed;
    }

    private static long throttleOf(ConfigBase config) {
        var value = config.getProperty(THROTTLE_KEY);
        if (value == null) {
            // the retired name is read where it can still be given: as a system property
            value = config.getProperty(RETIRED_THROTTLE_KEY);
            if (value != null) {
                log.warn("{} is renamed {} - please use the new name", RETIRED_THROTTLE_KEY, THROTTLE_KEY);
            }
        }
        return value == null? 0 : Math.max(0, util.str2long(value.trim()));
    }

    /**
     * @return the least time in ms between two reads of one set's record, 0 for every lookup
     */
    static long throttle() {
        return CONFIG.get().throttleMs();
    }

    /**
     * Configure explicitly (the test seam of {@link #configure()}), with the installed store, if any, as the
     * durable copy; a new configuration forgets every set this instance had registered from the previous folder.
     *
     * @param on the graph.hot.deploy switch
     * @param location the folder as configured (file:/...)
     * @param throttleMs the least time between two record reads for one set
     */
    static void configure(boolean on, String location, long throttleMs) {
        apply(on, location, throttleMs, STORE.get(), null);
    }

    private static void apply(boolean on, String location, long throttleMs, DeploymentStore store,
                              String noStore) {
        LOCK.lock();
        try {
            BY_SET.clear();
            REFUSALS.clear();
            LAST_CHECK.clear();
            UNRECORDED.clear();
            SYNCED.set(false);
            CompiledGraphs.setPending(null);
            if (!on) {
                CONFIG.set(Settings.OFF);
                CompiledGraphs.setRefresh(null);
                return;
            }
            var problem = noStore == null? checkFolder(location) : noStore;
            if (problem != null) {
                log.error("{}{}", OFF_FOR_THIS_RUN, problem);
                CONFIG.set(Settings.off(problem));
                CompiledGraphs.setRefresh(null);
                return;
            }
            var folder = GraphSetLoader.folderOf(location);
            CONFIG.set(new Settings(location, folder, throttleMs, store, null));
            if (store == null) {
                CompiledGraphs.setRefresh(HotDeployment::check);
                log.info("Hot deployment folder ({}) - {}", LOCATION_KEY, location);
            } else {
                // the store announces every change, so a lookup reads no record; until this instance has read
                // the store, its registry is not complete and an unknown id is not yet a 404
                CompiledGraphs.setRefresh(null);
                CompiledGraphs.setPending(HotDeployment::pendingReason);
                log.info("Hot deployment store {} - working copy ({}) {}", store.describe(), LOCATION_KEY, location);
            }
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * Return to the application's own configuration, forgetting every set a test registered from another folder.
     */
    static void reset() {
        configure();
    }

    private static String checkFolder(String location) {
        if (!location.startsWith(FILE_PREFIX)) {
            return LOCATION_KEY + " must be a file:/ folder the application can write, not " + location;
        }
        var folder = GraphSetLoader.folderOf(location);
        var temp = GraphSetLoader.folderOf(
                AppConfigReader.getInstance().getProperty("location.graph.temp", DEFAULT_TEMP_DIR));
        if (folder.startsWith(temp) || temp.startsWith(folder)) {
            return LOCATION_KEY + " must not be the Playground's temporary folder (location.graph.temp), inside it"
                    + " or above it";
        }
        try {
            Files.createDirectories(folder);
            var probe = Files.createTempFile(folder, ".probe-", ".tmp");
            Files.delete(probe);
            return null;
        } catch (IOException | SecurityException e) {
            return "cannot write in " + location + " - " + (e.getMessage() == null? e.getClass().getSimpleName() :
                    e.getMessage());
        }
    }

    /**
     * @return true when the switch is on and the folder and the durable copy are usable: a set may be deployed
     *         and undeployed through this instance
     */
    public static boolean isEnabled() {
        return CONFIG.get().enabled();
    }

    /**
     * @return the hot folder as a path, or null when hot deployment is off
     */
    static Path folder() {
        return CONFIG.get().folder();
    }

    /**
     * @return the hot folder as configured (file:/...)
     */
    public static String location() {
        return CONFIG.get().location();
    }

    /**
     * Install the deployment store that takes the folder's place as the durable copy, or remove it with null
     * (RFC-0021). An extension calls this before the graph models are compiled; the next configuration reads it.
     *
     * @param store the store, or null for the folder mode
     */
    public static void setStore(DeploymentStore store) {
        STORE.set(store);
    }

    /**
     * @return what the deployment store is, or null when the folder is the durable copy
     */
    public static String storeDescription() {
        var store = CONFIG.get().store();
        return store == null? null : store.describe();
    }

    /**
     * @return the sets a record names that this instance refused to register, each with the reason - a set the
     *         gate refuses here, or a record without its package
     */
    public static Map<String, String> refusals() {
        return new TreeMap<>(REFUSALS);
    }

    /**
     * @return with a deployment store, the sets this instance runs that the store held no record of when this
     *         instance last read it: kept by the instance's own reconcile, removed by a sync
     */
    public static List<String> onlyHere() {
        return List.copyOf(new TreeSet<>(UNRECORDED));
    }

    private static String pendingReason() {
        var settings = CONFIG.get();
        if (!settings.stored() || SYNCED.get()) {
            return null;
        }
        return "this instance has not yet read its deployment store (" + settings.store().describe()
                + ") - its hot-deployed graphs are not registered yet, retry";
    }

    /**
     * Whether a graph is a private subgraph of a hot-deployed set - any graph of such a set but its main graph.
     * A private subgraph is reached from its own set through {@code graph.extension} and from nowhere else.
     *
     * @param graphId the graph id
     * @return true for a private subgraph
     */
    public static boolean isPrivateSubgraph(String graphId) {
        var settings = CONFIG.get();
        if (!settings.enabled() || !settings.location().equals(CompiledGraphs.getGraphLocation(graphId))) {
            return false;
        }
        var set = CompiledGraphs.getGraphSet(graphId);
        return set != null && !set.name().equals(graphId);
    }

    /**
     * Read the folder at startup, after the configured manifests: every set a record names is registered through
     * the gate, a package no record names is noted, and a folder that another manifest unpacks into is refused.
     */
    static void reconcileAll() {
        var settings = CONFIG.get();
        if (!settings.enabled()) {
            return;
        }
        if (GraphSetLoader.meetsUnpackFolder(settings.folder())) {
            var problem = LOCATION_KEY + " " + settings.location()
                    + " is a manifest's 'unpack' folder, inside one or above one";
            log.error("{}{}", OFF_FOR_THIS_RUN, problem);
            CONFIG.set(Settings.off(problem));
            CompiledGraphs.setRefresh(null);
            return;
        }
        CompiledGraphs.addDeployedLocation(settings.location());
        if (settings.stored()) {
            startFromStore(settings);
            return;
        }
        LOCK.lock();
        try {
            removeStaging(settings.folder());
            var sets = recordedSets(settings.folder());
            for (var id : sets) {
                reconcile(id);
            }
            for (var stray : strayPackages(settings.folder(), sets)) {
                log.warn("Package {} in {} has no record and is ignored - a deployment goes through the deploy"
                        + " endpoint", stray, settings.location());
            }
            var deployed = count(BY_SET.size());
            log.info("Hot deployment folder {} - {} deployed", settings.location(), deployed);
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * The refresh hook: a lookup for a hot-deployed id reads its set's record and reconciles the set when the
     * record changed or is gone; a lookup for an unknown id checks whether a record of that name exists and loads
     * the set if it does. A manifest's id costs nothing.
     *
     * @param graphId the id looked up
     * @param location the deployed location of the compiled copy, or null for an unknown id
     */
    static void check(String graphId, String location) {
        var settings = CONFIG.get();
        if (!settings.enabled()) {
            return;
        }
        if (location == null) {
            if (GraphModelGate.isValidGraphId(graphId) && !throttled(settings, graphId)
                    && Files.isRegularFile(recordPath(settings.folder(), graphId))) {
                reconcileUnderLock(graphId);
            }
            return;
        }
        if (!settings.location().equals(location)) {
            return;
        }
        var set = CompiledGraphs.getGraphSet(graphId);
        if (set == null || throttled(settings, set.name())) {
            return;
        }
        var installed = BY_SET.get(set.name());
        if (installed == null || !recordUnchanged(installed, recordPath(settings.folder(), set.name()))) {
            reconcileUnderLock(set.name());
        }
    }

    private static boolean recordUnchanged(Installed installed, Path recordFile) {
        return readContent(recordFile).filter(installed.recordContent()::equals).isPresent();
    }

    private static boolean throttled(Settings settings, String setName) {
        if (settings.throttleMs() <= 0) {
            return false;
        }
        var now = System.currentTimeMillis();
        var last = LAST_CHECK.get(setName);
        if (last != null && now - last < settings.throttleMs()) {
            return true;
        }
        LAST_CHECK.put(setName, now);
        return false;
    }

    private static void reconcileUnderLock(String setName) {
        LOCK.lock();
        try {
            reconcile(setName);
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * Bring one set to the state its record describes - the caller holds the lock.
     * <ol>
     * <li>no record: a set registered from this folder leaves the registry (another instance undeployed it);</li>
     * <li>the record and the package agree, and the registered copy came from the same bytes: nothing;</li>
     * <li>the record and the package disagree: the record is read once more, and a mismatch that persists
     *     unregisters the set with an error - the bytes are not the bytes the record vouches for;</li>
     * <li>otherwise the package is loaded, unpacked, gated and registered as a unit, in one swap.</li>
     * </ol>
     */
    private static void reconcile(String setName) {
        var settings = CONFIG.get();
        var recordFile = recordPath(settings.folder(), setName);
        var onFile = readContent(recordFile);
        if (onFile.isEmpty()) {
            if (BY_SET.containsKey(setName)) {
                unregister(setName, settings);
                log.info("Set {} undeployed elsewhere - its record is gone", setName);
            }
            REFUSALS.remove(setName);
            return;
        }
        var recordContent = onFile.get();
        var installed = BY_SET.get(setName);
        if (installed != null && installed.recordContent().equals(recordContent)) {
            return;
        }
        var agreed = agreedRecord(settings, setName, recordFile, recordContent);
        if (agreed == null) {
            return;
        }
        if (installed != null && installed.sha256().equals(agreed.sha256())) {
            // the record was rewritten with the same digest - nothing to load
            BY_SET.put(setName, new Installed(installed.sha256(), installed.version(), installed.graphs(),
                    agreed.deployRecord().deployedAt(), agreed.recordContent()));
            return;
        }
        try {
            var contents = readSet(setName, agreed.pack().bytes());
            checkOwnership(setName, contents, settings);
            install(setName, contents, agreed, settings);
        } catch (Refused e) {
            refuse(setName, e.getMessage());
        }
    }

    /**
     * A record and a package that agree on the digest
     */
    private record Agreed(DeployRecord deployRecord, FileContent recordContent, FileContent pack, String sha256) {
    }

    private static Agreed agreedRecord(Settings settings, String setName, Path recordFile, FileContent first) {
        var attempt = agreement(settings, setName, first);
        if (attempt == null) {
            // a deployment may have moved the package before its record: once more, from the file
            attempt = readContent(recordFile).map(again -> agreement(settings, setName, again)).orElse(null);
        }
        if (attempt == null) {
            if (BY_SET.containsKey(setName)) {
                unregister(setName, settings);
            }
            refuse(setName, "the package does not match its record");
        }
        return attempt;
    }

    private static Agreed agreement(Settings settings, String setName, FileContent recordContent) {
        var deployRecord = parseRecord(recordPath(settings.folder(), setName));
        if (deployRecord == null || !setName.equals(deployRecord.set()) || deployRecord.sha256() == null) {
            return null;
        }
        var pack = readContent(settings.folder().resolve(setName + GraphSet.EXTENSION));
        if (pack.isEmpty()) {
            return null;
        }
        var sha256 = GraphSetLoader.sha256(pack.get().bytes());
        return sha256.equals(deployRecord.sha256())
                ? new Agreed(deployRecord, recordContent, pack.get(), sha256) : null;
    }

    private static void refuse(String setName, String reason) {
        REFUSALS.put(setName, reason);
        log.error("Set {} {}{}", setName, NOT_DEPLOYED, reason);
    }

    private static void unregister(String setName, Settings settings) {
        CompiledGraphs.replaceGraphs(CompiledGraphs.getGraphsOfSet(setName, settings.location()), Map.of(),
                settings.location(), null);
        BY_SET.remove(setName);
    }

    /**
     * Deploy a set from the bytes of its package: the strict read, the main-graph rule, the ownership rule, the
     * files staged and gated, then one swap of the registry and the record written last.
     *
     * @param bytes the package
     * @param expectedSha256 the digest the caller expects (the field's ledger), or null
     * @return the deployment
     * @throws Refused with the HTTP status and every reason when the set is not deployed
     */
    public static Deployment deploy(byte[] bytes, String expectedSha256) throws Refused {
        var settings = CONFIG.get();
        if (!settings.enabled()) {
            throw new Refused(503, settings.offReason());
        }
        if (bytes == null || bytes.length == 0) {
            throw new Refused(400, "The request body is the graph set (.pack) to deploy, sent as"
                    + " application/octet-stream");
        }
        var sha256 = GraphSetLoader.sha256(bytes);
        if (expectedSha256 != null && !expectedSha256.trim().equalsIgnoreCase(sha256)) {
            throw new Refused(400, "SHA-256 does not match - the body's digest is " + sha256);
        }
        var contents = readSet(null, bytes);
        var setName = contents.manifest().get(SET_FIELD);
        LOCK.lock();
        try {
            checkOwnership(setName, contents, settings);
            if (settings.stored()) {
                return deployThroughStore(settings, setName, contents, bytes, sha256);
            }
            var installed = BY_SET.get(setName);
            if (installed != null && installed.sha256().equals(sha256)) {
                return new Deployment(setName, installed.version(), sha256, installed.graphs(),
                        installed.deployedAt(), null, false);
            }
            var version = contents.manifest().getOrDefault(VERSION_FIELD, "");
            var ids = new ArrayList<>(contents.graphs().keySet());
            var deployedAt = TIMESTAMP.format(Instant.now());
            var deployRecord = new DeployRecord(setName, version, sha256, deployedAt, ids, filesOf(setName, ids));
            var recordBytes = recordText(deployRecord).getBytes(StandardCharsets.UTF_8);
            var agreed = new Agreed(deployRecord, new FileContent(recordBytes), new FileContent(bytes), sha256);
            var replaced = installed == null? null : new Replaced(installed.version(), installed.sha256());
            install(setName, contents, agreed, settings);
            writeAtomically(recordPath(settings.folder(), setName), recordBytes, settings.folder());
            var versionNote = version.isEmpty()? "" : " (version " + version + ")";
            var held = graphCount(ids.size());
            log.info("Deployed set {}{} - {} into {} (SHA-256 {})", setName, versionNote, held,
                    settings.location(), sha256);
            return new Deployment(setName, version, sha256, List.copyOf(ids), deployedAt, replaced, true);
        } catch (IOException e) {
            throw new Refused(500, CANNOT_WRITE + e.getMessage());
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * Undeploy a set by its main graph's id: its graphs leave the registry in one swap, the record is deleted
     * first and then the files it named.
     *
     * @param graphId the set name, which is its main graph's id
     * @return the set as removed
     * @throws Refused 404 when the folder holds no such set
     */
    public static Deployment undeploy(String graphId) throws Refused {
        var settings = CONFIG.get();
        if (!settings.enabled()) {
            throw new Refused(503, settings.offReason());
        }
        if (!GraphModelGate.isValidGraphId(graphId)) {
            throw new Refused(400, "a set name uses letters, digits, '_' and '-' only");
        }
        LOCK.lock();
        try {
            if (settings.stored()) {
                return undeployThroughStore(settings, graphId);
            }
            var recordFile = recordPath(settings.folder(), graphId);
            var deployRecord = parseRecord(recordFile);
            if (deployRecord == null) {
                throw new Refused(404, "set " + graphId + " is not deployed in " + settings.location());
            }
            var graphs = CompiledGraphs.getGraphsOfSet(graphId, settings.location());
            unregister(graphId, settings);
            REFUSALS.remove(graphId);
            Files.deleteIfExists(recordFile);
            for (var name : deployRecord.files()) {
                deleteOwnFile(settings.folder(), name);
            }
            var removed = graphCount(graphs.size());
            log.info("Undeployed set {} - {} from {}", graphId, removed, settings.location());
            var ids = graphs.isEmpty()? deployRecord.graphs() : graphs;
            return new Deployment(graphId, deployRecord.version(), deployRecord.sha256(), List.copyOf(ids),
                    deployRecord.deployedAt(), null, true);
        } catch (IOException e) {
            throw new Refused(500, "Unable to remove the set's files - " + e.getMessage());
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * The deployed sets as the folder records them, each reconciled first, with its status on this instance.
     * With a deployment store the rows are the store's records - the same on every instance, and what a
     * {@code sync} enforces - each with its status here, and after them the sets this instance alone runs.
     *
     * @return the rows, by set name
     * @throws Refused 503 when hot deployment is off, with the reason a deployment gets, or when the deployment
     *         store cannot be reached - an empty list would read as an engine that has nothing deployed
     */
    public static List<SetStatus> list() throws Refused {
        var settings = CONFIG.get();
        List<SetStatus> result = new ArrayList<>();
        if (!settings.enabled()) {
            throw new Refused(503, settings.offReason());
        }
        if (settings.stored()) {
            return listFromStore(settings);
        }
        LOCK.lock();
        try {
            for (var setName : recordedSets(settings.folder())) {
                reconcile(setName);
                var deployRecord = parseRecord(recordPath(settings.folder(), setName));
                if (deployRecord != null) {
                    var status = BY_SET.containsKey(setName)? DEPLOYED :
                            NOT_DEPLOYED + REFUSALS.getOrDefault(setName, NOT_REGISTERED);
                    result.add(new SetStatus(setName, deployRecord.version(), deployRecord.sha256(),
                            deployRecord.deployedAt(), deployRecord.graphs(), status));
                }
            }
        } finally {
            LOCK.unlock();
        }
        return result;
    }

    // ------------------------------------------------------------------------------------------------------
    // With a deployment store (RFC-0021): the store is the durable copy and the folder this instance's working
    // copy. A set is loaded by writing the store's package and record into the folder and running the folder's
    // own reconcile, so the gate, the ownership rule and the one swap are those of the folder mode.
    // ------------------------------------------------------------------------------------------------------

    private enum Loaded { CURRENT, LOADED, REPLACED, REFUSED }

    /**
     * Start-up with a store: the working copy of a previous run is cleared, and the store is read once. When
     * it cannot be reached the instance starts without its hot-deployed sets - the graphs of its manifests are
     * served, and an unknown graph id answers 503 until {@link #reconcileWithStore()} has read the store.
     */
    private static void startFromStore(Settings settings) {
        LOCK.lock();
        try {
            clearWorkingCopy(settings.folder());
            syncUnderLock(settings, false);
            var deployed = count(BY_SET.size());
            log.info("Hot deployment store {} - {} deployed", settings.store().describe(), deployed);
        } catch (DeploymentStore.Unavailable e) {
            log.error("Hot deployment store {} cannot be reached - {}. This instance starts without its"
                    + " hot-deployed sets; an unknown graph id answers 503 until the store is read",
                    settings.store().describe(), e.getMessage());
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * This instance's own reconcile: every set the store holds that this instance lacks, or runs at another
     * digest, is loaded as a unit. It never removes - a set this instance runs that the store does not hold is
     * kept and reported, since a deletion this instance missed and a store that lost the set look the same.
     * A store's implementation calls this whenever its subscription is established.
     *
     * @return what the pass did
     * @throws DeploymentStore.Unavailable when the store cannot be reached - nothing changed
     */
    public static SyncResult reconcileWithStore() throws DeploymentStore.Unavailable {
        var settings = CONFIG.get();
        if (!settings.enabled() || !settings.stored()) {
            return new SyncResult(List.of(), List.of(), List.of(), Map.of(), List.of());
        }
        LOCK.lock();
        try {
            return syncUnderLock(settings, false);
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * The administrator's command: {@code sync} is announced to every instance, and this instance makes itself
     * equal to the store - it loads as its own reconcile does, and it removes every hot-deployed set the store
     * does not hold.
     *
     * @return what the pass did on this instance
     * @throws Refused 503 when hot deployment is off, has no store, or the store cannot be reached
     */
    public static SyncResult sync() throws Refused {
        var settings = CONFIG.get();
        if (!settings.enabled()) {
            throw new Refused(503, settings.offReason());
        }
        if (!settings.stored()) {
            throw new Refused(503, "this engine has no deployment store - sync makes an instance equal to one");
        }
        LOCK.lock();
        try {
            settings.store().announceSync();
            return syncUnderLock(settings, true);
        } catch (DeploymentStore.Unavailable e) {
            throw new Refused(503, STORE_UNREACHABLE + e.getMessage());
        } finally {
            LOCK.unlock();
        }
    }

    /**
     * An announcement from the store, confirmed against the store before anything moves - so an event that
     * arrives twice, late, or from anything else that can publish ends in the state the store describes.
     * {@code add} and {@code update} load the digest the store holds now; {@code delete} removes the set only
     * when the store holds no record of it; {@code sync} makes this instance equal to the store.
     *
     * @param op add, update, delete or sync
     * @param setName the set, for every operation but sync
     */
    public static void onEvent(String op, String setName) {
        var settings = CONFIG.get();
        if (!settings.enabled() || !settings.stored()) {
            return;
        }
        LOCK.lock();
        try {
            switch (op == null? "" : op) {
                case "add", "update" -> confirmLoad(settings, setName);
                case "delete" -> confirmRemoval(settings, setName);
                case "sync" -> syncUnderLock(settings, true);
                default -> log.warn("Deployment event '{}' is not known and is ignored", op);
            }
        } catch (DeploymentStore.Unavailable e) {
            log.warn("Deployment event {} not applied - {}{}; this instance reconciles when it reaches the store",
                    op, STORE_UNREACHABLE, e.getMessage());
        } finally {
            LOCK.unlock();
        }
    }

    private static void confirmLoad(Settings settings, String setName) throws DeploymentStore.Unavailable {
        if (!GraphModelGate.isValidGraphId(setName)) {
            return;
        }
        var recordText = settings.store().recordOf(setName);
        if (recordText != null) {
            loadFromStore(settings, setName, recordText);
        }
    }

    private static void confirmRemoval(Settings settings, String setName) throws DeploymentStore.Unavailable {
        // a new deployment of that name may have overtaken the event: the store decides
        var gone = GraphModelGate.isValidGraphId(setName) && settings.store().recordOf(setName) == null;
        if (gone && (BY_SET.containsKey(setName) || REFUSALS.containsKey(setName))) {
            removeLocal(settings, setName);
            log.info("Set {} undeployed - announced by {}", setName, settings.store().describe());
        }
    }

    /**
     * One pass over the store - the caller holds the lock.
     *
     * @param remove true for a sync, which removes what the store does not hold; false for a reconcile
     */
    private static SyncResult syncUnderLock(Settings settings, boolean remove) throws DeploymentStore.Unavailable {
        var records = new TreeMap<>(settings.store().records());
        List<String> loaded = new ArrayList<>();
        List<String> replaced = new ArrayList<>();
        Map<String, String> refused = new TreeMap<>();
        for (var entry : records.entrySet()) {
            var setName = entry.getKey();
            if (!GraphModelGate.isValidGraphId(setName)) {
                log.warn("Deployment store entry '{}' is no set name and is ignored", setName);
                continue;
            }
            switch (loadFromStore(settings, setName, entry.getValue())) {
                case LOADED -> loaded.add(setName);
                case REPLACED -> replaced.add(setName);
                case REFUSED -> refused.put(setName, REFUSALS.getOrDefault(setName, NOT_REGISTERED));
                case CURRENT -> { /* this instance runs what the store holds */ }
            }
        }
        List<String> removed = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (var setName : new TreeSet<>(BY_SET.keySet())) {
            if (!records.containsKey(setName)) {
                dropOrKeep(settings, setName, remove, removed, unknown);
            }
        }
        REFUSALS.keySet().removeIf(setName -> !records.containsKey(setName));
        UNRECORDED.clear();
        UNRECORDED.addAll(unknown);
        SYNCED.set(true);
        return new SyncResult(List.copyOf(loaded), List.copyOf(replaced), List.copyOf(removed),
                Map.copyOf(refused), List.copyOf(unknown));
    }

    private static void dropOrKeep(Settings settings, String setName, boolean remove, List<String> removed,
                                   List<String> unknown) {
        if (remove) {
            removeLocal(settings, setName);
            removed.add(setName);
            log.info("Set {} removed by sync - {} holds no record of it", setName, settings.store().describe());
        } else {
            unknown.add(setName);
            log.warn("Set {} runs on this instance and {} holds no record of it - it is kept; a sync removes it",
                    setName, settings.store().describe());
        }
    }

    /**
     * Bring one set to the record the store holds - the caller holds the lock. The store's package and record
     * become the working copy's, and the folder's reconcile registers them through the gate.
     */
    private static Loaded loadFromStore(Settings settings, String setName, String recordText)
            throws DeploymentStore.Unavailable {
        var recordContent = new FileContent(recordText.getBytes(StandardCharsets.UTF_8));
        // the store holds a record of the set, whatever this instance makes of it
        UNRECORDED.remove(setName);
        var before = BY_SET.get(setName);
        if (before != null && before.recordContent().equals(recordContent)) {
            return Loaded.CURRENT;
        }
        var pack = settings.store().packOf(setName);
        if (pack == null) {
            refuse(setName, "the store holds the set's record and not its package");
            return Loaded.REFUSED;
        }
        var folder = settings.folder();
        try {
            writeAtomically(folder.resolve(setName + GraphSet.EXTENSION), pack, folder);
            writeAtomically(recordPath(folder, setName), recordContent.bytes(), folder);
        } catch (IOException e) {
            refuse(setName, CANNOT_WRITE + e.getMessage());
            return Loaded.REFUSED;
        }
        reconcile(setName);
        var now = BY_SET.get(setName);
        if (now == null || !now.recordContent().equals(recordContent)) {
            REFUSALS.putIfAbsent(setName, NOT_REGISTERED);
            return Loaded.REFUSED;
        }
        return before == null? Loaded.LOADED : Loaded.REPLACED;
    }

    /**
     * A deployment with a store: the files are staged and gated here, the store takes the package and the
     * record and announces the change, and only then do the files move into place and the registry swap. A
     * store that cannot be reached is 503 and nothing changed, here or on any other instance; an instance that
     * swapped first and then could not write would serve a set no other instance has.
     */
    private static Deployment deployThroughStore(Settings settings, String setName, GraphSet.Contents contents,
                                                 byte[] bytes, String sha256) throws Refused, IOException {
        var version = contents.manifest().getOrDefault(VERSION_FIELD, "");
        var ids = new ArrayList<>(contents.graphs().keySet());
        var deployedAt = TIMESTAMP.format(Instant.now());
        var mine = new DeployRecord(setName, version, sha256, deployedAt, ids, filesOf(setName, ids));
        var mineText = recordText(mine);
        var staged = stage(setName, contents, bytes, settings);
        final String heldText;
        try {
            heldText = settings.store().commit(setName, sha256, mineText, bytes, ids);
        } catch (DeploymentStore.Unavailable e) {
            discard(staged.staging());
            throw new Refused(503, STORE_UNREACHABLE + e.getMessage());
        } catch (DeploymentStore.Conflict e) {
            // this instance's registry did not hold the owner yet: the store is where every upload passes
            discard(staged.staging());
            throw new Refused(409, ownedElsewhere(e.owners(), settings.store().describe()));
        }
        UNRECORDED.remove(setName);
        // the store's record decides 'changed' and 'replaced' - this instance's view may be an event behind
        var held = heldText == null? null : recordOfText(settings.folder(), heldText);
        var same = held != null && sha256.equals(held.sha256());
        var vouched = same? held : mine;
        var text = same? heldText : mineText;
        var installed = BY_SET.get(setName);
        if (same && installed != null && sha256.equals(installed.sha256())) {
            discard(staged.staging());
        } else {
            var recordBytes = text.getBytes(StandardCharsets.UTF_8);
            swap(setName, contents, staged,
                    new Agreed(vouched, new FileContent(recordBytes), new FileContent(bytes), sha256), settings);
            writeAtomically(recordPath(settings.folder(), setName), recordBytes, settings.folder());
        }
        if (same) {
            return new Deployment(setName, held.version(), sha256, List.copyOf(held.graphs()), held.deployedAt(),
                    null, false);
        }
        var versionNote = version.isEmpty()? "" : " (version " + version + ")";
        var heldGraphs = graphCount(ids.size());
        log.info("Deployed set {}{} - {} through {} (SHA-256 {})", setName, versionNote, heldGraphs,
                settings.store().describe(), sha256);
        var replaced = held == null? null : new Replaced(held.version(), held.sha256());
        return new Deployment(setName, version, sha256, List.copyOf(ids), deployedAt, replaced, true);
    }

    private static List<String> ownedElsewhere(Map<String, String> owners, String store) {
        List<String> reasons = new ArrayList<>();
        new TreeMap<>(owners).forEach((id, owner) ->
                reasons.add("graph id " + id + " is owned by set " + owner + " in " + store));
        return reasons;
    }

    /**
     * An undeployment with a store: the store removes the record and the package and announces it, then this
     * instance unregisters the set and removes its working copy. No marker of the deletion stays in the store.
     */
    private static Deployment undeployThroughStore(Settings settings, String setName) throws Refused {
        final String removedText;
        try {
            removedText = settings.store().remove(setName);
        } catch (DeploymentStore.Unavailable e) {
            throw new Refused(503, STORE_UNREACHABLE + e.getMessage());
        }
        if (removedText == null) {
            throw new Refused(404, "set " + setName + " is not deployed in " + settings.store().describe());
        }
        var removed = recordOfText(settings.folder(), removedText);
        var graphs = CompiledGraphs.getGraphsOfSet(setName, settings.location());
        removeLocal(settings, setName);
        var count = graphCount(graphs.size());
        log.info("Undeployed set {} - {} through {}", setName, count, settings.store().describe());
        if (removed == null) {
            return new Deployment(setName, "", "", List.copyOf(graphs), "", null, true);
        }
        var ids = graphs.isEmpty()? removed.graphs() : graphs;
        return new Deployment(setName, removed.version(), removed.sha256(), List.copyOf(ids),
                removed.deployedAt(), null, true);
    }

    private static List<SetStatus> listFromStore(Settings settings) throws Refused {
        final Map<String, String> records;
        try {
            records = new TreeMap<>(settings.store().records());
        } catch (DeploymentStore.Unavailable e) {
            throw new Refused(503, STORE_UNREACHABLE + e.getMessage());
        }
        List<SetStatus> result = new ArrayList<>();
        LOCK.lock();
        try {
            for (var entry : records.entrySet()) {
                var stored = recordOfText(settings.folder(), entry.getValue());
                if (stored != null) {
                    result.add(new SetStatus(entry.getKey(), stored.version(), stored.sha256(), stored.deployedAt(),
                            stored.graphs(), statusHere(entry.getKey(), stored.sha256())));
                }
            }
            for (var setName : new TreeSet<>(BY_SET.keySet())) {
                var installed = BY_SET.get(setName);
                if (installed != null && !records.containsKey(setName)) {
                    result.add(new SetStatus(setName, installed.version(), installed.sha256(),
                            installed.deployedAt(), installed.graphs(), ONLY_HERE));
                }
            }
        } finally {
            LOCK.unlock();
        }
        return result;
    }

    private static String statusHere(String setName, String sha256) {
        var installed = BY_SET.get(setName);
        if (installed != null && installed.sha256().equals(sha256)) {
            return DEPLOYED;
        }
        var reason = installed == null? NOT_REGISTERED
                : "this instance runs another version (SHA-256 " + installed.sha256() + ")";
        return NOT_DEPLOYED + REFUSALS.getOrDefault(setName, reason);
    }

    /**
     * Remove a set from this instance - the registry in one swap, then its working copy. The caller holds the
     * lock.
     */
    private static void removeLocal(Settings settings, String setName) {
        unregister(setName, settings);
        REFUSALS.remove(setName);
        UNRECORDED.remove(setName);
        removeFiles(settings.folder(), setName);
    }

    private static void removeFiles(Path folder, String setName) {
        var recordFile = recordPath(folder, setName);
        var deployRecord = parseRecord(recordFile);
        try {
            Files.deleteIfExists(recordFile);
            if (deployRecord != null) {
                for (var name : deployRecord.files()) {
                    deleteOwnFile(folder, name);
                }
            }
        } catch (IOException e) {
            log.warn("Unable to remove the files of set {} - {}", setName, e.getMessage());
        }
    }

    /**
     * With a store the folder is a working copy: what a previous run of this instance left is removed before
     * the store is read, so nothing is served that the store did not vouch for in this run.
     */
    private static void clearWorkingCopy(Path folder) {
        removeStaging(folder);
        for (var setName : recordedSets(folder)) {
            removeFiles(folder, setName);
        }
    }

    /**
     * A record given as text - the store's - read as the folder's records are, or null when it cannot be read
     */
    private static DeployRecord recordOfText(Path folder, String recordText) {
        Path temp = null;
        try {
            temp = Files.createTempFile(folder, ".record-", ".yaml");
            Files.writeString(temp, recordText);
            return parseRecord(temp);
        } catch (IOException e) {
            log.error("Unable to read a deployment record of the store - {}", e.getMessage());
            return null;
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException e) {
                    log.warn("Unable to remove {} - {}", temp, e.getMessage());
                }
            }
        }
    }

    private static GraphSet.Contents readSet(String expectedName, byte[] bytes) throws Refused {
        final GraphSet.Contents contents;
        try {
            contents = GraphSet.read(bytes);
        } catch (GraphSet.RefusedException e) {
            throw new Refused(400, e.getReasons());
        } catch (IOException e) {
            throw new Refused(400, "Not a graph set - " + e.getMessage());
        }
        var setName = contents.manifest().get(SET_FIELD);
        if (!GraphModelGate.isValidGraphId(setName)) {
            throw new Refused(400, "manifest field '" + SET_FIELD + "' - a set name uses letters, digits, '_' and"
                    + " '-' only");
        }
        if (expectedName != null && !expectedName.equals(setName)) {
            throw new Refused(400, "the package is set '" + setName + "', not '" + expectedName + "'");
        }
        // a hot-deployable set has exactly one main graph and is named after it (D14)
        if (!contents.graphs().containsKey(setName)) {
            throw new Refused(400, "a hot-deployable set is named after its main graph - the set holds no graph '"
                    + setName + "'");
        }
        var entryPoint = contents.manifest().get(GraphSet.GRAPH_ID);
        if (entryPoint != null && !entryPoint.equals(setName)) {
            throw new Refused(400, "manifest field '" + GraphSet.GRAPH_ID + "' is '" + entryPoint
                    + "' - it must name the main graph, which is the set name '" + setName + "'");
        }
        return contents;
    }

    /**
     * A configured manifest owns its ids, and one hot set owns an id (D4): a graph the set holds may be new, or
     * owned by this set's previous version in the hot folder, and nothing else.
     */
    private static void checkOwnership(String setName, GraphSet.Contents contents, Settings settings)
            throws Refused {
        List<String> reasons = new ArrayList<>();
        for (var id : contents.graphs().keySet()) {
            var owner = CompiledGraphs.getGraphLocation(id);
            if (owner == null) {
                continue;
            }
            var set = CompiledGraphs.getGraphSet(id);
            var ownVersion = settings.location().equals(owner) && set != null && setName.equals(set.name());
            if (!ownVersion) {
                reasons.add("graph id " + id + " is owned by " + ownerInWords(owner, set, settings));
            }
        }
        if (!reasons.isEmpty()) {
            throw new Refused(409, reasons);
        }
    }

    /**
     * The owner of a graph id, for a refusal. With a deployment store a hot-deployed set is named as the store's
     * own refusal names it ({@link #ownedElsewhere}), so that one refusal reads the same on an instance that has
     * heard of the owner and on one that has not: the instance's folder is a working copy that an operator does
     * not know by name. A set that this instance's last reconcile found without a record in the store is not
     * said to be in the store.
     * A manifest's graph, and every owner while the folder is the durable copy, are named as before.
     */
    private static String ownerInWords(String owner, CompiledGraphs.DeployedSet set, Settings settings) {
        if (set == null || !settings.stored() || !settings.location().equals(owner)) {
            return GraphSetLoader.describe(owner, set);
        }
        return UNRECORDED.contains(set.name())? "set " + set.name() + ", " + ONLY_HERE
                : "set " + set.name() + " in " + settings.store().describe();
    }

    /**
     * Stage the set's files in a folder of their own, gate them there, then move them into place and swap the
     * registry - all or none. The record is the caller's to write (a deployment) or to leave alone (a
     * reconciliation).
     */
    private static void install(String setName, GraphSet.Contents contents, Agreed agreed, Settings settings)
            throws Refused {
        swap(setName, contents, stage(setName, contents, agreed.pack().bytes(), settings), agreed, settings);
    }

    /**
     * A set's files, staged in a folder of their own and passed by the gate - nothing is in place yet
     */
    private record Staged(Path staging, Map<String, Map<String, Object>> models, List<String> ids) {
    }

    /**
     * The first half of an installation: the files are staged and gated. A set the gate refuses leaves nothing.
     */
    private static Staged stage(String setName, GraphSet.Contents contents, byte[] pack, Settings settings)
            throws Refused {
        var ids = new ArrayList<>(contents.graphs().keySet());
        Path staging = null;
        try {
            staging = Files.createTempDirectory(settings.folder(), STAGING_PREFIX);
            Files.write(staging.resolve(setName + GraphSet.EXTENSION), pack);
            for (var graph : contents.graphs().entrySet()) {
                Files.writeString(staging.resolve(graph.getKey() + JSON_EXT), GraphSet.toJson(graph.getValue()));
            }
            List<String> failures = new ArrayList<>();
            var models = GraphSetLoader.gate(FILE + staging, ids, failures);
            if (!failures.isEmpty()) {
                throw new Refused(400, failures);
            }
            return new Staged(staging, models, ids);
        } catch (IOException e) {
            discard(staging);
            throw new Refused(500, CANNOT_WRITE + e.getMessage());
        } catch (Refused e) {
            discard(staging);
            throw e;
        }
    }

    /**
     * The second half: the staged files move into place and the registry swaps once. With a deployment store
     * the commit lies between the two halves.
     */
    private static void swap(String setName, GraphSet.Contents contents, Staged staged, Agreed agreed,
                             Settings settings) throws Refused {
        var folder = settings.folder();
        try {
            try (Stream<Path> files = Files.list(staged.staging())) {
                for (var file : files.toList()) {
                    Files.move(file, folder.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                }
            }
            var previous = CompiledGraphs.getGraphsOfSet(setName, settings.location());
            var version = agreed.deployRecord().version();
            CompiledGraphs.replaceGraphs(previous, staged.models(), settings.location(),
                    new CompiledGraphs.DeployedSet(setName, version));
            for (var id : previous) {
                if (!contents.graphs().containsKey(id)) {
                    deleteOwnFile(folder, id + JSON_EXT);
                }
            }
            BY_SET.put(setName, new Installed(agreed.sha256(), version, List.copyOf(staged.ids()),
                    agreed.deployRecord().deployedAt(), agreed.recordContent()));
            REFUSALS.remove(setName);
            LAST_CHECK.put(setName, System.currentTimeMillis());
        } catch (IOException e) {
            throw new Refused(500, CANNOT_WRITE + e.getMessage());
        } finally {
            discard(staged.staging());
        }
    }

    private static void discard(Path staging) {
        if (staging != null) {
            deleteTree(staging);
        }
    }

    private static List<String> filesOf(String setName, List<String> ids) {
        var files = new ArrayList<String>();
        files.add(setName + GraphSet.EXTENSION);
        ids.forEach(id -> files.add(id + JSON_EXT));
        return files;
    }

    private static void deleteOwnFile(Path folder, String name) throws IOException {
        // a name becomes a path only when it is a set's package or a graph's file, inside the folder
        var dot = name.lastIndexOf('.');
        var stem = dot == -1? name : name.substring(0, dot);
        var valid = GraphModelGate.isValidGraphId(stem)
                && (name.endsWith(JSON_EXT) || name.endsWith(GraphSet.EXTENSION));
        if (valid) {
            var file = folder.resolve(name).normalize();
            if (file.getParent().equals(folder)) {
                Files.deleteIfExists(file);
            }
        }
    }

    private static List<Path> filesOf(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.toList();
        } catch (IOException e) {
            log.error("Unable to read the hot deployment folder {} - {}", folder, e.getMessage());
            return List.of();
        }
    }

    private static Set<String> recordedSets(Path folder) {
        Set<String> result = new TreeSet<>();
        for (var file : filesOf(folder)) {
            var name = file.getFileName().toString();
            if (name.endsWith(RECORD_EXTENSION) && Files.isRegularFile(file)) {
                var setName = name.substring(0, name.length() - RECORD_EXTENSION.length());
                if (GraphModelGate.isValidGraphId(setName)) {
                    result.add(setName);
                }
            }
        }
        return result;
    }

    private static List<String> strayPackages(Path folder, Set<String> recorded) {
        List<String> result = new ArrayList<>();
        for (var file : filesOf(folder)) {
            var name = file.getFileName().toString();
            if (name.endsWith(GraphSet.EXTENSION)
                    && !recorded.contains(name.substring(0, name.length() - GraphSet.EXTENSION.length()))) {
                result.add(name);
            }
        }
        return result;
    }

    private static void removeStaging(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            for (var file : files.toList()) {
                if (Files.isDirectory(file) && file.getFileName().toString().startsWith(STAGING_PREFIX)) {
                    deleteTree(file);
                }
            }
        } catch (IOException e) {
            log.warn("Unable to clean up the hot deployment folder {} - {}", folder, e.getMessage());
        }
    }

    private static void deleteTree(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException e) {
            log.warn("Unable to remove {} - {}", dir, e.getMessage());
        }
    }

    static Path recordPath(Path folder, String setName) {
        return folder.resolve(setName + RECORD_EXTENSION);
    }

    private static Optional<FileContent> readContent(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new FileContent(Files.readAllBytes(file)));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * The record's text: one set, written by the engine and read by every instance
     */
    private static String recordText(DeployRecord deployRecord) {
        var sb = new StringBuilder();
        sb.append("# Written by the hot-deploy functions - rewritten at every change of this set; do not edit\n");
        sb.append(SET_FIELD).append(": ").append(quoted(deployRecord.set())).append('\n');
        sb.append(VERSION_FIELD).append(": ").append(quoted(deployRecord.version())).append('\n');
        sb.append(SHA256_FIELD).append(": ").append(quoted(deployRecord.sha256())).append('\n');
        sb.append(DEPLOYED_AT_FIELD).append(": ").append(quoted(deployRecord.deployedAt())).append('\n');
        appendList(sb, GRAPHS_FIELD, deployRecord.graphs());
        appendList(sb, FILES_FIELD, deployRecord.files());
        return sb.toString();
    }

    private static void appendList(StringBuilder sb, String field, Collection<String> values) {
        sb.append(field).append(':').append(values.isEmpty()? " []\n" : "\n");
        values.forEach(value -> sb.append("  - ").append(quoted(value)).append('\n'));
    }

    private static String quoted(String text) {
        return "'" + (text == null? "" : text.replace("'", "''")) + "'";
    }

    /**
     * A set's record as the file holds it, or null when the file is missing or cannot be read
     */
    private static DeployRecord parseRecord(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            var reader = new ConfigReader(FILE + file);
            return new DeployRecord(reader.getProperty(SET_FIELD), reader.getProperty(VERSION_FIELD, ""),
                    reader.getProperty(SHA256_FIELD), reader.getProperty(DEPLOYED_AT_FIELD, ""),
                    strings(reader.get(GRAPHS_FIELD)), strings(reader.get(FILES_FIELD)));
        } catch (IllegalArgumentException e) {
            log.error("Unable to read the deployment record {} - {}", file, e.getMessage());
            return null;
        }
    }

    private static List<String> strings(Object value) {
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (var item : list) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }

    private static void writeAtomically(Path target, byte[] bytes, Path folder) throws IOException {
        var temp = Files.createTempFile(folder, ".record-", ".tmp");
        try {
            Files.write(temp, bytes);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String count(int n) {
        return n + (n == 1? " set" : " sets");
    }

    private static String graphCount(int n) {
        return n + (n == 1? " graph" : " graphs");
    }
}
