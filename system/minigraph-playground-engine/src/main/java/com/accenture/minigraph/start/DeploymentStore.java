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

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The durable copy of the hot-deployed graph sets, when it is not the hot folder (RFC-0021).
 * <p>
 * In the folder mode of ADR-0038 the hot folder is the durable copy and every instance shares it. A store takes
 * that place: it holds, per set, the set's record - the text of {@code <id>.deployed.yaml} - and the package's
 * bytes, and it announces every change to the instances of the application. The hot folder then is each
 * instance's own working copy. {@link HotDeployment} keeps the procedure: a set is loaded through the gate and
 * registered as a unit; the store decides what is deployed.
 * <p>
 * An implementation is installed with {@link HotDeployment#setStore(DeploymentStore)} before the graph models
 * are compiled, and it calls {@link HotDeployment#onEvent(String, String)} for each announcement it receives
 * and {@link HotDeployment#reconcileWithStore()} whenever its subscription is established. The engine itself
 * ships none: a store is an extension's.
 */
public interface DeploymentStore {

    /**
     * @return what the store is, for a log line and the list entry - never a credential
     */
    String describe();

    /**
     * @return the record of every set the store holds, by set name
     * @throws Unavailable when the store cannot be reached
     */
    Map<String, String> records() throws Unavailable;

    /**
     * @param set the set name
     * @return the set's record, or null when the store holds none
     * @throws Unavailable when the store cannot be reached
     */
    String recordOf(String set) throws Unavailable;

    /**
     * @param set the set name
     * @return the set's package, or null when the store holds none
     * @throws Unavailable when the store cannot be reached
     */
    byte[] packOf(String set) throws Unavailable;

    /**
     * The commit of a deployment, in one step: unless the store's record of the set names this digest already,
     * write the package and the record and announce the change - {@code add} for a set the store did not hold,
     * {@code update} for one it did. A reader never finds a record without its package.
     * <p>
     * The commit is also where one hot-deployed set owns a graph id on every instance: an instance checks
     * ownership against its own registry, which may be an announcement behind, so two sets that hold the same
     * id could be uploaded to two instances at one moment. The store keeps the owner of each graph id and
     * refuses a set that holds an id another set owns.
     *
     * @param set the set name
     * @param sha256 the package's digest
     * @param recordText the set's record
     * @param pack the package's bytes
     * @param graphs the graph ids the set holds
     * @return the record the store held before, or null when it held none; a record of the same digest means
     *         that nothing was written and nothing announced
     * @throws Unavailable when the store cannot be reached - nothing was written
     * @throws Conflict when another set in the store owns one of the graph ids - nothing was written
     */
    String commit(String set, String sha256, String recordText, byte[] pack, List<String> graphs)
            throws Unavailable, Conflict;

    /**
     * Remove a set, in one step: the record and the package go and {@code delete} is announced. No marker of
     * the deletion stays in the store.
     *
     * @param set the set name
     * @return the record that was removed, or null when the store held none and nothing was announced
     * @throws Unavailable when the store cannot be reached - nothing was removed
     */
    String remove(String set) throws Unavailable;

    /**
     * Announce {@code sync}: every instance makes itself equal to the store.
     *
     * @throws Unavailable when the store cannot be reached
     */
    void announceSync() throws Unavailable;

    /**
     * The store cannot be reached, with the reason for the caller's answer and the log.
     */
    final class Unavailable extends Exception {
        public Unavailable(String reason) {
            super(reason);
        }
    }

    /**
     * Graph ids of the set are owned by other sets in the store.
     */
    final class Conflict extends Exception {
        private final transient Map<String, String> owners;

        /**
         * @param owners the owning set, by graph id
         */
        public Conflict(Map<String, String> owners) {
            super("graph ids owned by another set - " + new TreeMap<>(owners));
            this.owners = Map.copyOf(owners);
        }

        /**
         * @return the owning set, by graph id
         */
        public Map<String, String> owners() {
            return owners;
        }
    }
}
