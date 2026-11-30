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

import org.junit.jupiter.api.Test;
import org.platformlambda.core.serializers.SimpleMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Playground bundle ships the license notices of the npm packages compiled into it. The webapp build writes
 * them to {@code THIRD-PARTY-LICENSES.md} beside the chunks, and nothing in CI builds the webapp, so this test
 * holds the committed bundle to it: every package that a source map names has its entry in the notices file.
 */
class BundleNoticesTest {
    private static final Path ASSETS = Path.of("src/main/resources/public/assets");
    private static final String NOTICES = "THIRD-PARTY-LICENSES.md";
    private static final String SOURCE_MAP = ".js.map";
    private static final String NODE_MODULES = "node_modules/";
    private static final String HEADING = "## ";
    private static final String VERSION_SEPARATOR = " - ";
    private static final String REBUILD = " - rebuild the webapp bundle (npm run release)";

    @Test
    void everyPackageCompiledIntoTheBundleHasItsNotice() throws IOException {
        var notices = ASSETS.resolve(NOTICES);
        assertTrue(Files.isRegularFile(notices), "the bundle has no " + NOTICES + REBUILD);
        var bundled = bundledPackages();
        // without this the test would pass on a bundle whose source maps are gone
        assertFalse(bundled.isEmpty(), "the bundle's source maps name no npm package");
        var missing = new TreeSet<>(bundled);
        missing.removeAll(noticedPackages(Files.readAllLines(notices)));
        assertEquals(Set.of(), missing, "packages in the bundle without a notice in " + NOTICES + REBUILD);
    }

    @Test
    void aSourcePathNamesItsPackage() {
        assertEquals(Optional.of("react"), packageOf("../../node_modules/react/cjs/react.production.js"));
        assertEquals(Optional.of("@xyflow/react"), packageOf("../../node_modules/@xyflow/react/dist/esm/index.js"));
        // a package nested in another one's folder is the package compiled in
        var nested = "../../node_modules/d3-zoom/node_modules/d3-color/src/color.js";
        assertEquals(Optional.of("d3-color"), packageOf(nested));
        assertEquals(Optional.empty(), packageOf("../../src/components/GraphView.tsx"));
    }

    @Test
    void aNoticeHeadingNamesItsPackage() {
        var lines = List.of("# Licenses", "", "## @xyflow/react - 12.11.2 (MIT)", "MIT License", "## idb - 8.0.3 (ISC)",
                "## not a package heading");
        assertEquals(Set.of("@xyflow/react", "idb"), noticedPackages(lines));
    }

    /** The npm packages that the bundle's source maps name as the origin of the compiled code. */
    private static Set<String> bundledPackages() throws IOException {
        var packages = new TreeSet<String>();
        try (var files = Files.list(ASSETS)) {
            for (var map : files.filter(file -> file.toString().endsWith(SOURCE_MAP)).toList()) {
                var json = SimpleMapper.getInstance().getMapper().readValue(Files.readString(map), Map.class);
                if (json.get("sources") instanceof List<?> sources) {
                    sources.forEach(source -> packageOf(String.valueOf(source)).ifPresent(packages::add));
                }
            }
        }
        return packages;
    }

    /** The package of a source path: what follows the last {@code node_modules}, two segments for a scoped name. */
    private static Optional<String> packageOf(String source) {
        var at = source.lastIndexOf(NODE_MODULES);
        if (at < 0) {
            return Optional.empty();
        }
        var segments = source.substring(at + NODE_MODULES.length()).split("/");
        var scoped = segments[0].startsWith("@") && segments.length > 1;
        return Optional.of(scoped ? segments[0] + "/" + segments[1] : segments[0]);
    }

    /** The packages of the notices file: each entry's heading is its name, its version and its license. */
    private static Set<String> noticedPackages(List<String> lines) {
        return lines.stream()
                .filter(line -> line.startsWith(HEADING) && line.lastIndexOf(VERSION_SEPARATOR) > HEADING.length())
                .map(line -> line.substring(HEADING.length(), line.lastIndexOf(VERSION_SEPARATOR)))
                .collect(Collectors.toCollection(TreeSet::new));
    }
}
