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

package org.platformlambda.simpleinbox;

import org.platformlambda.askperson.MessageCheck;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The comments of a question's file (RFC-0022 sections 9.7 and 13). A comment travels: what a person or an agent
 * writes into a file is published as a message of the type {@code comment}, and the comment of another gateway
 * becomes a line of the file.
 * <p>
 * A person or an agent writes a comment as a line of its own below the file's last comments heading:
 * {@code - YYYY-MM-DD HH:MM name: text}. The time is the folder's local time, the name is who writes, and an agent
 * signs as {@code name (ai)}. A text that begins with {@code @} and a name asks that one to follow up:
 * {@code @ai} and {@code @human} hand the question over.
 * <p>
 * The id of such a comment is computed from the question and the line's parts. The file is therefore all that
 * the gateway needs: the same line is the same comment whenever it is read, and a consumer that has seen the id
 * changes nothing.
 * <p>
 * The comment of another gateway is written as {@code - YYYY-MM-DD HH:MM [gateway] name (kind): text}. A line
 * whose name begins with a bracket is never published, so a comment does not go round.
 */
final class InboxComment {
    static final String HEADING = "## Comments";
    static final String BY = "by";
    static final String REFER_TO = "refer_to";
    static final String TEXT = "text";
    private static final Pattern LINE = Pattern.compile("- (\\d{4})-(\\d\\d)-(\\d\\d) (\\d\\d):(\\d\\d) (.*)",
            Pattern.DOTALL);
    private static final String HUMAN = "human";
    private static final List<String> KINDS = List.of("ai", HUMAN);
    private static final String AFTER_A_NAME = ":,;.!?";
    private static final String IDENTITY_LEAD = "- Question `";
    private static final String OF_GRAPH = "` of graph `";
    private static final String CASE = "`, case `";
    private static final int ID_LENGTH = 32;
    private static final int STAMP_FROM = 2;
    private static final int STAMP_TO = 18;
    private static final int LAST_YEAR = 9999;

    private InboxComment() { }

    /** The parts of a line that a person or an agent wrote. */
    private record Written(String stamp, Instant time, String name, String kind, String text, String referTo) { }

    /** The graph and the case as a question's file shows them. */
    private record Identity(String graph, String correlation) { }

    /**
     * @param text a file's text
     * @param zone the folder's local time
     * @return the comments that a question's file holds below its last comments heading, as the messages that
     *         this gateway publishes, in the order of their lines; none for a file whose third line a person
     *         changed
     */
    static List<Map<String, Object>> of(String text, ZoneId zone) {
        var header = InboxPage.headerOf(text);
        var lines = List.of(text.split("\n", -1));
        int at = lines.lastIndexOf(HEADING);
        if (header == null || !InboxPage.QUESTION.equals(header.kind()) || at < 0) {
            return List.of();
        }
        var identity = identityOf(lines.get(2));
        if (identity == null) {
            return List.of();
        }
        var found = new LinkedHashMap<String, Map<String, Object>>();
        for (var line : lines.subList(at + 1, lines.size())) {
            var written = written(line, zone);
            if (written != null) {
                var id = idOf(header.id(), written);
                found.putIfAbsent(id, message(id, header.id(), identity, written));
            }
        }
        return new ArrayList<>(found.values());
    }

    /**
     * @param message a comment that {@link InboxMessage#read} accepted
     * @param zone the folder's local time
     * @return the line of a comment that another gateway published: its time to the minute, the gateway in
     *         brackets, who wrote it, and the text on one line, which begins with whom it asks to follow up
     */
    static String line(Map<String, Object> message, ZoneId zone) {
        var by = InboxMessage.mapOf(message.get(BY));
        var text = InboxText.heading((String) message.get(TEXT));
        var refer = message.get(REFER_TO) instanceof String name ? InboxText.oneLine(name) : "";
        if (!refer.isEmpty() && !text.startsWith("@" + refer)) {
            text = "@" + refer + " " + text;
        }
        return "- " + InboxText.minute(InboxText.instantOf(message.get(InboxMessage.TIME)), zone) + " ["
                + InboxText.word(by.get(InboxMessage.VIA)) + "] " + InboxText.word(by.get(InboxMessage.ID)) + " ("
                + InboxText.word(by.get(InboxMessage.KIND)) + "): " + text;
    }

    /**
     * @param text a file's text
     * @param line a line
     * @return the file with the line at its end: below the last comment, or after one blank line
     */
    static String with(String text, String line) {
        var page = text.endsWith("\n") ? text : text + "\n";
        var last = "";
        var lines = page.split("\n", -1);
        for (int i = lines.length - 1; i >= 0 && last.isEmpty(); i--) {
            last = lines[i];
        }
        var gap = last.startsWith("- ") || page.endsWith("\n\n") ? "" : "\n";
        return page + gap + line + "\n";
    }

    /** The graph and the case of a question's third line, or null when a person changed that line. */
    private static Identity identityOf(String line) {
        int lead = IDENTITY_LEAD.length() + ID_LENGTH;
        if (!line.startsWith(OF_GRAPH, lead)) {
            return null;
        }
        var rest = line.substring(lead + OF_GRAPH.length());
        int at = rest.indexOf(CASE);
        if (at < 0 || !rest.endsWith("`") || rest.length() < at + CASE.length() + 1) {
            return null;
        }
        var graph = rest.substring(0, at);
        var correlation = rest.substring(at + CASE.length(), rest.length() - 1);
        return InboxText.said(graph) && InboxText.said(correlation) ? new Identity(graph, correlation) : null;
    }

    /** A line as a comment, or null for a line that is not in the form of one. */
    private static Written written(String line, ZoneId zone) {
        var m = LINE.matcher(line);
        if (!m.matches()) {
            return null;
        }
        var rest = m.group(6);
        int at = rest.indexOf(": ");
        if (at < 0 || rest.startsWith("[")) {
            return null;
        }
        var name = rest.substring(0, at);
        var kind = HUMAN;
        for (var each : KINDS) {
            var signed = " (" + each + ")";
            if (name.endsWith(signed)) {
                name = name.substring(0, name.length() - signed.length());
                kind = each;
                break;
            }
        }
        name = InboxText.trimmed(name);
        var text = InboxText.trimmed(rest.substring(at + 2));
        var time = name.isEmpty() || text.isEmpty() ? null : minuteOf(m, zone);
        return time == null ? null
                : new Written(line.substring(STAMP_FROM, STAMP_TO), time, name, kind, text, referOf(text));
    }

    /** The time of a comment line in the folder's local time, or null for a time that is none. */
    private static Instant minuteOf(Matcher m, ZoneId zone) {
        int year = Integer.parseInt(m.group(1));
        if (year < 1) {
            return null;
        }
        try {
            var instant = LocalDateTime.of(year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                    Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5))).atZone(zone).toInstant();
            int utc = instant.atOffset(ZoneOffset.UTC).getYear();
            return utc < 1 || utc > LAST_YEAR ? null : instant;
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** Who a text asks to follow up: the name after an at sign that begins the text, or null. */
    private static String referOf(String text) {
        if (!text.startsWith("@")) {
            return null;
        }
        int end = 1;
        while (end < text.length() && !InboxText.space(text.charAt(end))) {
            end++;
        }
        while (end > 1 && AFTER_A_NAME.indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        return end > 1 ? text.substring(1, end) : null;
    }

    /** The id of a comment: the same line of the same question is the same comment. */
    private static String idOf(String questionId, Written written) {
        var parts = String.join("\n", questionId, written.stamp(), written.name(), written.kind(), written.text());
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(parts.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, ID_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is a digest of every Java runtime", e);
        }
    }

    private static Map<String, Object> message(String id, String questionId, Identity identity, Written written) {
        var by = new LinkedHashMap<String, Object>();
        by.put(InboxMessage.KIND, written.kind());
        by.put(InboxMessage.ID, written.name());
        by.put(InboxMessage.VIA, InboxPage.VIA);
        var message = new LinkedHashMap<String, Object>();
        message.put("spec", MessageCheck.SPEC);
        message.put("type", MessageCheck.COMMENT);
        message.put(InboxMessage.ID, id);
        message.put(InboxMessage.TIME, InboxText.iso(written.time()));
        message.put(InboxMessage.GRAPH_ID, identity.graph());
        message.put(InboxMessage.CORRELATION_ID, identity.correlation());
        message.put(InboxMessage.QUESTION_ID, questionId);
        message.put(TEXT, written.text());
        message.put(BY, by);
        if (written.referTo() != null) {
            message.put(REFER_TO, written.referTo());
        }
        return message;
    }
}
