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
import org.platformlambda.core.models.AsyncHttpRequest;
import org.platformlambda.core.util.Utility;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The web application's entry page: one page in every environment, {@code template/webapp.html} of the bundle.
 * Nothing in CI builds the webapp, so these tests hold the committed bundle to what the page promises.
 */
class GetIndexHtmlTest {
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Pattern ASSET = Pattern.compile("(?:src|href)=\"(/assets/[^\"]+)\"");
    private static final String REBUILD = " - rebuild the webapp bundle (npm run release)";

    private static String entryPage() {
        var in = GetIndexHtmlTest.class.getResourceAsStream(GetIndexHtml.ENTRY_PAGE);
        assertNotNull(in, "no entry page " + GetIndexHtml.ENTRY_PAGE + REBUILD);
        return Utility.getInstance().stream2str(in);
    }

    @Test
    void theFunctionServesTheEntryPageOfTheBundleAsItIs() {
        var served = new GetIndexHtml().handleEvent(Map.of(), new AsyncHttpRequest(), 1);
        assertEquals("text/html; charset=utf-8", served.getHeader("Content-Type"));
        assertEquals(entryPage(), served.getBody());
    }

    @Test
    void theEntryPageIsTheShellAndCarriesNoPanelNameTag() {
        var page = entryPage();
        assertTrue(page.contains("<div id=\"root\"></div>"), "the entry page has no root element" + REBUILD);
        assertTrue(page.contains("<script type=\"module\" crossorigin src=\"/assets/index-"),
                "the entry page loads no entry chunk" + REBUILD);
        // the panel name comes from GET /api/ui/config: the engine writes nothing into the page
        assertFalse(page.contains("playground-panel-name"), "the entry page still has a panel-name tag" + REBUILD);
    }

    @Test
    void everyAssetOfTheEntryPageIsInTheBundle() {
        var assets = ASSET.matcher(entryPage()).results().map(found -> found.group(1)).toList();
        assertFalse(assets.isEmpty(), "the entry page names no asset" + REBUILD);
        for (var asset : assets) {
            assertTrue(Files.isRegularFile(RESOURCES.resolve("public" + asset)),
                    asset + " is not in the bundle" + REBUILD);
        }
    }

    @Test
    void theEntryPageLoadsNoneOfThePlaygroundsCode() {
        // The Playground is a chunk of its own that the shell loads in development mode. A page outside
        // development must fetch neither that chunk nor the libraries that only the Playground uses.
        var assets = ASSET.matcher(entryPage()).results().map(found -> found.group(1)).toList();
        for (var asset : assets) {
            for (var playgroundOnly : new String[] {"playground-", "vendor-xyflow-", "vendor-markdown-",
                                                    "vendor-json-view-", "vendor-panels-"}) {
                assertFalse(asset.startsWith("/assets/" + playgroundOnly),
                        "the entry page loads " + asset + ", which belongs to the Playground");
            }
        }
        assertTrue(assets.stream().anyMatch(asset -> asset.startsWith("/assets/vendor-react-")));
        assertTrue(assets.stream().anyMatch(asset -> asset.startsWith("/assets/vendor-router-")));
    }

    @Test
    void theTwoPagesOfTheOldChoiceAndTheLegacyConsolesAreGone() {
        var templates = RESOURCES.resolve("template");
        for (var page : new String[] {"index.html", "playground.html", "ws-graph.html", "ws-json.html"}) {
            assertFalse(Files.exists(templates.resolve(page)), "template/" + page + " is still in the module");
        }
    }

    @Test
    void theModuleCarriesNoStaticIndexPage() {
        // platform-core and the event script engine each carry a public/index.html, and in an application the
        // first one on the classpath is served - so the entry page has a name of its own outside the static
        // folder, and this module adds no third page of that name
        assertFalse(Files.exists(RESOURCES.resolve("public/index.html")));
        assertNotEquals("/public/index.html", GetIndexHtml.ENTRY_PAGE);
    }
}
