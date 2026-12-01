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

package org.platformlambda.discovery;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every library and helper module states its own license and identity. Each module's parent is Spring Boot's, so a
 * pom that declares none of them shows Spring Boot's license entry, project page, repository, developer and
 * description as its own; a jar without the license text and a source without the header say nothing at all. This
 * test holds every module that the root pom lists under {@code system}, {@code extensions}, {@code connectors} and
 * {@code helpers}, and the root pom itself, to the same statements, so that a new module cannot arrive without them.
 */
class LicenseStatementsTest {
    private static final Path ROOT = SkillSnapshotTest.reactorRoot();
    private static final Set<String> FOLDERS = Set.of("system", "extensions", "connectors", "helpers");
    private static final String POM = "pom.xml";
    private static final String LICENSE = "LICENSE";
    private static final String LICENSE_COPY = "src/main/resources/META-INF/LICENSE";
    private static final String LICENSE_NAME = "Apache License, Version 2.0";
    private static final String LICENSE_URL = "https://www.apache.org/licenses/LICENSE-2.0";
    private static final String PROJECT_URL = "https://accenture.github.io/mercury-composable/";
    private static final String REPOSITORY = "https://github.com/Accenture/mercury-composable";
    private static final String HEADER_SENTENCE = "Licensed under the Apache License, Version 2.0";
    private static final String SIBLING = "copy the element from a sibling module's pom.xml";

    @Test
    void theRootPomListsTheModulesToCheck() {
        // without this the other tests would pass on a root pom that could not be read
        var modules = modules();
        assertTrue(modules.contains("system/platform-core"), modules.toString());
        assertTrue(modules.contains("helpers/graph-packager"), modules.toString());
        assertTrue(modules.stream().allMatch(module -> FOLDERS.contains(module.substring(0, module.indexOf('/')))));
    }

    @Test
    void everyPomStatesItsLicenseAndItsIdentity() {
        var problems = new ArrayList<>(pomProblems(POM));
        modules().forEach(module -> problems.addAll(pomProblems(module + "/" + POM)));
        assertEquals(List.of(), problems, SIBLING);
    }

    @Test
    void everyModuleCarriesTheLicenseText() throws IOException {
        var license = Files.readAllBytes(ROOT.resolve(LICENSE));
        var problems = new ArrayList<String>();
        for (var module : modules()) {
            var copy = ROOT.resolve(module).resolve(LICENSE_COPY);
            if (!Files.isRegularFile(copy)) {
                problems.add(module + " has no " + LICENSE_COPY);
            } else if (!Arrays.equals(license, Files.readAllBytes(copy))) {
                problems.add(module + "/" + LICENSE_COPY + " differs from the root " + LICENSE);
            }
        }
        assertEquals(List.of(), problems, "copy the root " + LICENSE + " to " + LICENSE_COPY + " of the module");
    }

    @Test
    void everyMainSourceBeginsWithTheLicenseHeader() throws IOException {
        var problems = new ArrayList<String>();
        for (var module : modules()) {
            var sources = ROOT.resolve(module).resolve("src/main/java");
            if (Files.isDirectory(sources)) {
                try (var files = Files.walk(sources)) {
                    files.filter(file -> file.toString().endsWith(".java") && !hasHeader(file))
                            .forEach(file -> problems.add(ROOT.relativize(file).toString()));
                }
            }
        }
        assertEquals(List.of(), problems, "main sources without the license header of the other sources");
    }

    /** The modules of the reactor that ship as a library or as a helper, as the root pom lists them. */
    private static List<String> modules() {
        var names = new ArrayList<String>();
        var listed = child(top(ROOT.resolve(POM)), "modules").getChildNodes();
        for (int i = 0; i < listed.getLength(); i++) {
            if (listed.item(i) instanceof Element module && FOLDERS.contains(firstSegment(module.getTextContent()))) {
                names.add(module.getTextContent().strip());
            }
        }
        return names;
    }

    private static String firstSegment(String path) {
        var name = path.strip();
        return name.contains("/") ? name.substring(0, name.indexOf('/')) : name;
    }

    /** What a pom lacks of the statements each module makes, one line per finding; empty when it is complete. */
    private static List<String> pomProblems(String pom) {
        var top = children(top(ROOT.resolve(pom)));
        var problems = new ArrayList<String>();
        expect(problems, pom, "description", !text(top, "description").isBlank());
        expect(problems, pom, "url", PROJECT_URL.equals(text(top, "url")));
        var licenses = children(top.get("licenses"));
        var license = children(licenses.get("license"));
        expect(problems, pom, "licenses", licenses.size() == 1 && LICENSE_NAME.equals(text(license, "name"))
                && LICENSE_URL.equals(text(license, "url")) && "repo".equals(text(license, "distribution")));
        var developer = children(children(top.get("developers")).get("developer"));
        expect(problems, pom, "developers", !text(developer, "name").isBlank());
        var scm = children(top.get("scm"));
        expect(problems, pom, "scm", ("scm:git:" + REPOSITORY + ".git").equals(text(scm, "connection"))
                && text(scm, "developerConnection").startsWith("scm:git:") && REPOSITORY.equals(text(scm, "url")));
        return problems;
    }

    private static void expect(List<String> problems, String pom, String element, boolean present) {
        if (!present) {
            problems.add(pom + ": <" + element + "> is missing or not Mercury's own");
        }
    }

    private static boolean hasHeader(Path source) {
        try {
            var text = Files.readString(source);
            var header = text.indexOf(HEADER_SENTENCE);
            return text.startsWith("/*") && header > 0 && header < text.indexOf("package ");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Element top(Path pom) {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return factory.newDocumentBuilder().parse(pom.toFile()).getDocumentElement();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ParserConfigurationException | SAXException e) {
            throw new IllegalStateException(pom + " cannot be read: " + e.getMessage(), e);
        }
    }

    private static Element child(Element parent, String name) {
        var found = children(parent).get(name);
        if (found == null) {
            throw new IllegalStateException("<" + name + "> not found");
        }
        return found;
    }

    /** The direct child elements by name, the first of each name; none for a missing parent. */
    private static Map<String, Element> children(Element parent) {
        var found = new LinkedHashMap<String, Element>();
        if (parent != null) {
            var nodes = parent.getChildNodes();
            for (int i = 0; i < nodes.getLength(); i++) {
                if (nodes.item(i) instanceof Element element) {
                    found.putIfAbsent(element.getTagName(), element);
                }
            }
        }
        return found;
    }

    private static String text(Map<String, Element> elements, String name) {
        var element = elements.get(name);
        return element == null ? "" : element.getTextContent().strip();
    }
}
