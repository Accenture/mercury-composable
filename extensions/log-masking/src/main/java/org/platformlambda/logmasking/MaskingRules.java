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

import org.jspecify.annotations.NonNull;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * The rules of a {@code log-masking.yaml} file, and what they do to a text and to a structured message.
 * <p>
 * A rule replaces what its pattern matches or, when the pattern has a capture group, its first group
 * only, so that a rule can keep a name and mask its value. A match in which that group took no part,
 * and a span of no characters, are left as they are. The replacement is a literal text. The rules are
 * applied in the file's order, each to the result of the one before.
 * <p>
 * A text of more than {@code max.length} characters is cut at that length before the rules read it,
 * and a mark follows what is written: what the rules did not read is not written as if they had.
 * <p>
 * This is a best effort that an installation chooses and extends. It masks what its rules match and
 * nothing else.
 */
public final class MaskingRules {
    /** Where the rule file is read from when a configuration names no other place. */
    public static final String DEFAULT_LOCATION = "classpath:/log-masking.yaml";
    /** The bound on the text a pattern runs against when the rule file gives none. */
    public static final int DEFAULT_MAX_LENGTH = 8192;
    private static final String DEFAULT_REPLACEMENT = "***";
    private static final String PREFIX = "log-masking: ";
    private static final String CLASSPATH = "classpath:";
    private static final String FILEPATH = "file:";
    private static final String MASKING = "masking";
    private static final String MAX_LENGTH = "max.length";
    private static final String RULES_TAG = "rules";
    private static final String NAME = "name";
    private static final String PATTERN = "pattern";
    private static final String REPLACEMENT = "replacement";
    private static final String IGNORE_CASE = "ignore.case";
    private static final List<String> SECTION_KEYS = List.of(MAX_LENGTH, RULES_TAG);
    private static final List<String> RULE_KEYS = List.of(NAME, PATTERN, REPLACEMENT, IGNORE_CASE);
    private static final int MAX_DEPTH = 64;
    private static final String DEPTH_MARK = "[log-masking: nested deeper than " + MAX_DEPTH + " levels]";

    private final List<Rule> rules;
    private final int maxLength;
    private final String cutMark;

    private MaskingRules(List<Rule> rules, int maxLength) {
        this.rules = List.copyOf(rules);
        this.maxLength = maxLength;
        this.cutMark = " [log-masking: cut at " + maxLength + " characters]";
    }

    /**
     * Read a rule file.
     *
     * @param location of the file, with the prefix {@code classpath:} or {@code file:}
     * @return the rules of the file
     * @throws IllegalArgumentException when the file is not there, is not a YAML document, or holds
     *         a rule that cannot be used; the text names the key at fault
     */
    public static MaskingRules load(String location) {
        String place = location == null || location.isBlank() ? DEFAULT_LOCATION : location.trim();
        String origin = PREFIX + place + ": ";
        String text = read(place, origin);
        try {
            return parse(new Yaml(new SafeConstructor(new LoaderOptions())).load(text), origin);
        } catch (MarkedYAMLException e) {
            int line = e.getProblemMark() == null ? 0 : e.getProblemMark().getLine() + 1;
            throw new IllegalArgumentException(origin + "the rule file is not a YAML document - "
                    + e.getProblem() + " (line " + line + ")");
        } catch (YAMLException e) {
            throw new IllegalArgumentException(origin + "the rule file cannot be read - " + e.getMessage());
        }
    }

    private static String read(String place, String origin) {
        try (InputStream in = open(place)) {
            if (in == null) {
                throw new IllegalArgumentException(origin + "the rule file was not found");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException(origin + "the rule file cannot be read - " + e.getMessage());
        }
    }

    /**
     * Take the rules from the content of a rule file.
     *
     * @param file the document: a map that holds the {@code masking} section
     * @return the rules
     * @throws IllegalArgumentException when a rule cannot be used; the text names the key at fault
     */
    public static MaskingRules of(Map<String, Object> file) {
        return parse(file, PREFIX);
    }

    private static InputStream open(String place) throws IOException {
        if (place.startsWith(FILEPATH)) {
            try {
                return Files.newInputStream(Path.of(place.substring(FILEPATH.length())));
            } catch (NoSuchFileException e) {
                return null;
            }
        }
        String resource = place.startsWith(CLASSPATH) ? place.substring(CLASSPATH.length()) : place;
        return MaskingRules.class.getResourceAsStream(resource.startsWith("/") ? resource : "/" + resource);
    }

    private static MaskingRules parse(Object document, String origin) {
        if (!(document instanceof Map<?, ?> file) || !(file.get(MASKING) instanceof Map<?, ?> section)) {
            throw new IllegalArgumentException(origin + "'" + MASKING + "' is missing: the section that holds "
                    + "the rules");
        }
        refuseOtherKeys(section, SECTION_KEYS, origin + "'" + MASKING);
        int maxLength = maxLengthOf(section.get(MAX_LENGTH), origin);
        if (!(section.get(RULES_TAG) instanceof List<?> entries) || entries.isEmpty()) {
            throw new IllegalArgumentException(origin + "'" + MASKING + "." + RULES_TAG + "' must hold at least "
                    + "one rule");
        }
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            rules.add(ruleOf(entries.get(i), "'" + MASKING + "." + RULES_TAG + "[" + i + "]", origin));
        }
        return new MaskingRules(rules, maxLength);
    }

    /** A key that is not one of the file's is refused: a rule option with a slip in its name would do nothing. */
    private static void refuseOtherKeys(Map<?, ?> holder, List<String> known, String quotedParent) {
        for (Object key : holder.keySet()) {
            if (!known.contains(String.valueOf(key))) {
                throw new IllegalArgumentException(quotedParent + "." + key + "' is not a key of this file - "
                        + "the keys here are " + String.join(", ", known));
            }
        }
    }

    private static int maxLengthOf(Object value, String origin) {
        if (value == null) {
            return DEFAULT_MAX_LENGTH;
        }
        if (value instanceof Number number && number.doubleValue() == Math.rint(number.doubleValue())
                && number.doubleValue() >= 1 && number.doubleValue() <= Integer.MAX_VALUE) {
            return number.intValue();
        }
        throw new IllegalArgumentException(origin + "'" + MASKING + "." + MAX_LENGTH + "' must be a whole "
                + "number of 1 or more");
    }

    private static Rule ruleOf(Object entry, String key, String origin) {
        // key is the quoted key without its closing quote, so that a key of the rule can follow it
        if (!(entry instanceof Map<?, ?> rule)) {
            throw new IllegalArgumentException(origin + key + "' is not a rule - a rule has a name and a pattern");
        }
        refuseOtherKeys(rule, RULE_KEYS, origin + key);
        if (!(rule.get(NAME) instanceof String name) || name.isBlank()) {
            throw new IllegalArgumentException(origin + key + "' has no name");
        }
        String named = " (" + name + ")";
        if (!(rule.get(PATTERN) instanceof String pattern) || pattern.isEmpty()) {
            throw new IllegalArgumentException(origin + key + "'" + named + " has no pattern");
        }
        Object replacement = rule.get(REPLACEMENT);
        if (replacement != null && !(replacement instanceof String)) {
            throw new IllegalArgumentException(origin + key + "." + REPLACEMENT + "'" + named + " must be a text");
        }
        Object ignoreCase = rule.get(IGNORE_CASE);
        if (ignoreCase != null && !(ignoreCase instanceof Boolean)) {
            throw new IllegalArgumentException(origin + key + "." + IGNORE_CASE + "'" + named
                    + " must be true or false");
        }
        // a line break is the only line terminator, as in the other runtimes
        int flags = Pattern.UNIX_LINES;
        if (Boolean.TRUE.equals(ignoreCase)) {
            flags |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        }
        try {
            return new Rule(name, Pattern.compile(pattern, flags),
                    replacement == null ? DEFAULT_REPLACEMENT : (String) replacement);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException(origin + key + "'" + named + " has a pattern that does not compile - "
                    + e.getDescription() + " near index " + e.getIndex());
        }
    }

    /**
     * Apply the rules to a text.
     *
     * @param text a line's message, a text value of a structured message or the text of an exception
     * @return the text as the rules leave it: the same object when no rule changed it
     */
    public String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        // a text has at most as many characters as it has UTF-16 units, so a short one is not counted
        boolean cut = text.length() > maxLength && text.codePointCount(0, text.length()) > maxLength;
        String current = cut ? text.substring(0, text.offsetByCodePoints(0, maxLength)) : text;
        for (Rule rule : rules) {
            current = rule.apply(current);
        }
        return cut ? current + cutMark : current;
    }

    /**
     * Apply the rules to the text values of a structured message, at any depth. The keys, and the
     * values that are no text, map or list, are left as they are.
     *
     * @param message a map, a list or a single value
     * @return the message as the rules leave it: the same object when no rule changed a value, and a
     *         copy otherwise - the message that the application logged is never changed
     */
    public Object maskValues(Object message) {
        return maskValue(message, 0);
    }

    private Object maskValue(Object value, int depth) {
        if (value instanceof String text) {
            return mask(text);
        }
        if (value instanceof Map<?, ?> map) {
            return depth >= MAX_DEPTH ? DEPTH_MARK : maskMap(map, depth);
        }
        if (value instanceof List<?> list) {
            return depth >= MAX_DEPTH ? DEPTH_MARK : maskList(list, depth);
        }
        return value;
    }

    private Object maskMap(Map<?, ?> map, int depth) {
        Map<Object, Object> copy = null;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            Object before = entry.getValue();
            Object after = maskValue(before, depth + 1);
            if (after != before) {
                if (copy == null) {
                    copy = new LinkedHashMap<>(map);
                }
                copy.put(entry.getKey(), after);
            }
        }
        return copy == null ? map : copy;
    }

    private Object maskList(List<?> list, int depth) {
        List<Object> copy = null;
        for (int i = 0; i < list.size(); i++) {
            Object before = list.get(i);
            Object after = maskValue(before, depth + 1);
            if (after != before) {
                if (copy == null) {
                    copy = new ArrayList<>(list);
                }
                copy.set(i, after);
            }
        }
        return copy == null ? list : copy;
    }

    /** @return the number of rules */
    public int size() {
        return rules.size();
    }

    /** @return the longest text, in characters, that a pattern runs against */
    public int maxLength() {
        return maxLength;
    }

    /** @return the rules as they were read, one line: two sets of rules are the same when this is */
    @Override
    public String toString() {
        return MAX_LENGTH + "=" + maxLength + "; " + RULES_TAG + "=" + rules;
    }

    private record Rule(String name, Pattern pattern, String replacement) {

        /**
         * The Java engine takes one stack frame for each repeat of a group that holds alternatives, so
         * a pattern of that shape can overflow the stack on a long text. The overflow is caught here:
         * a line that is logged must not end the thread that logs it, and the text that the rule could
         * not read is not written.
         */
        @SuppressWarnings("java:S1181")
        String apply(String text) {
            try {
                return replace(text);
            } catch (StackOverflowError e) {
                return "[log-masking: the rule '" + name + "' could not read this text]";
            }
        }

        private String replace(String text) {
            Matcher matcher = pattern.matcher(text);
            boolean group = matcher.groupCount() > 0;
            StringBuilder written = null;
            int last = 0;
            while (matcher.find()) {
                int start = group ? matcher.start(1) : matcher.start();
                int end = group ? matcher.end(1) : matcher.end();
                // the group took no part in this match, or the span holds no characters
                if (start < last || start == end) {
                    continue;
                }
                if (written == null) {
                    written = new StringBuilder(text.length() + replacement.length());
                }
                written.append(text, last, start).append(replacement);
                last = end;
            }
            return written == null ? text : written.append(text, last, text.length()).toString();
        }

        @Override
        public @NonNull String toString() {
            boolean ignoreCase = (pattern.flags() & Pattern.CASE_INSENSITIVE) != 0;
            return name + "|" + pattern.pattern() + "|" + IGNORE_CASE + "=" + ignoreCase + "|" + replacement;
        }
    }
}
