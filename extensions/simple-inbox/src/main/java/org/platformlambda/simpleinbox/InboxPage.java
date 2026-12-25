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

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The Markdown file of a question and of a notification (RFC-0022 section 13), and what its first lines say when
 * the file is read back.
 * <p>
 * A question's file holds the summary, the facts of the question and, for each way to answer it, one {@code curl}
 * command that sends the reply to the resume link: yes and no, each option, a text to fill in. A question of
 * several items holds one command with a placeholder for each item, since one reply answers them all. The command
 * carries the resume token, so whoever can read the folder can answer: the folder belongs to the person and the
 * agent who screen it.
 * <p>
 * The fourth line of a question's file carries its state. An answer and an expiry change that line and nothing
 * below it, so what a person or an agent added to the file stays. The comments below the file's last heading are
 * {@link InboxComment}'s.
 */
final class InboxPage {
    /** The gateway's name in {@code answered_by.via}. */
    static final String VIA = "simple-inbox";
    static final String OPEN = "open";
    static final String ANSWERED = "answered";
    static final String EXPIRED = "expired";
    static final String QUESTION = "Question";
    static final String NOTIFICATION = "Notification";
    private static final String STATE = " - State: ";
    private static final String EXPIRES = " - Expires: ";
    private static final String SCREENING = "- Screening: ";
    private static final String OF_GRAPH = "` of graph ";
    private static final String FENCE = "```";
    private static final String ITEM_FACTS = "Facts of this item:";
    private static final String YOUR_TEXT = "YOUR-TEXT";
    private static final String COMMENT_HINT = "Add a comment as a line of its own: `- YYYY-MM-DD HH:MM name: text`; "
            + "an agent signs as `name (ai)`. Begin the text with `@ai` or `@human` to hand the question over. "
            + "The inbox sends a comment to the other gateways.";
    private static final int ID_LENGTH = 32;
    private static final int HEADER_LINES = 4;
    private static final int GRAPH_MOST = 80;

    private InboxPage() { }

    /**
     * What the first lines of a file say.
     *
     * @param kind {@link #QUESTION} or {@link #NOTIFICATION}
     * @param id the message's id
     * @param state a question's state, or null for a notification and for a state line that a person changed
     * @param expiry a question's expiry as the page shows it, or null
     * @param stateAt where the state begins in the fourth line, or -1
     */
    record Header(String kind, String id, String state, Instant expiry, int stateAt) { }

    /**
     * @param text a file's text
     * @return what its first lines say, or null for a file that this gateway did not write
     */
    static Header headerOf(String text) {
        var lines = text.split("\n", -1);
        if (lines.length < HEADER_LINES) {
            return null;
        }
        for (var kind : List.of(QUESTION, NOTIFICATION)) {
            var lead = "- " + kind + " `";
            var id = idAfter(lines[2], lead);
            if (id != null) {
                return NOTIFICATION.equals(kind) ? new Header(kind, id, null, null, -1) : question(id, lines[3]);
            }
        }
        return null;
    }

    private static String idAfter(String line, String lead) {
        int end = lead.length() + ID_LENGTH;
        if (!line.startsWith(lead) || line.length() < end || !line.startsWith(OF_GRAPH, end)) {
            return null;
        }
        var id = line.substring(lead.length(), end);
        return InboxMessage.isId(id) ? id : null;
    }

    private static Header question(String id, String line) {
        int at = line.lastIndexOf(STATE);
        var state = at < 0 ? "" : line.substring(at + STATE.length());
        if (!line.startsWith(SCREENING) || !List.of(OPEN, ANSWERED, EXPIRED).contains(state)) {
            return new Header(QUESTION, id, null, null, -1);
        }
        var before = line.substring(0, at);
        int begins = before.lastIndexOf(EXPIRES);
        var expiry = begins < 0 ? null : InboxText.localInstantOf(before.substring(begins + EXPIRES.length()));
        return new Header(QUESTION, id, state, expiry, at);
    }

    /**
     * @param text a question's file
     * @param header what its first lines say, with a state
     * @param state the new state
     * @param line a line to add below the state line, or null
     * @return the file with its state line changed and everything else as it was
     */
    static String withState(String text, Header header, String state, String line) {
        var lines = new ArrayList<>(List.of(text.split("\n", -1)));
        lines.set(3, lines.get(3).substring(0, header.stateAt()) + STATE + state);
        if (line != null) {
            lines.add(HEADER_LINES, line);
        }
        return String.join("\n", lines);
    }

    /** The line that says who answered a question, and when. */
    static String answeredLine(Map<String, Object> answer, ZoneId zone) {
        var by = InboxMessage.mapOf(answer.get(InboxMessage.ANSWERED_BY));
        return "- Answered by `" + InboxText.word(by.get(InboxMessage.ID)) + "` ("
                + InboxText.word(by.get(InboxMessage.KIND)) + ") through `" + InboxText.word(by.get(InboxMessage.VIA))
                + "` at " + InboxText.local(InboxText.instantOf(answer.get(InboxMessage.TIME)), zone);
    }

    /**
     * @param message a question that {@link InboxMessage#read} accepted
     * @param state its state as it is written
     * @param answer the answer that arrived before it, or null
     * @param zone the folder's local time
     * @return the file's text
     */
    static String question(Map<String, Object> message, String state, Map<String, Object> answer, ZoneId zone) {
        var lines = new ArrayList<String>();
        lines.add("# " + InboxText.heading(text(message, InboxMessage.SUMMARY)));
        lines.add("");
        lines.add(identity(QUESTION, message));
        lines.add(SCREENING + "`" + InboxText.code(text(message, InboxMessage.SCREENING)) + "`" + EXPIRES
                + InboxText.local(InboxText.instantOf(message.get(InboxMessage.EXPIRES_AT)), zone) + STATE + state);
        if (answer != null) {
            lines.add(answeredLine(answer, zone));
        }
        lines.add("");
        lines.add(InboxText.paragraph(text(message, InboxMessage.DESCRIPTION)));
        lines.add("");
        if (InboxText.shown(message.get(InboxMessage.DETAILS))) {
            lines.add(InboxText.paragraph(text(message, InboxMessage.DETAILS)));
            lines.add("");
        }
        facts(lines, "## Facts", message.get(InboxMessage.CONTEXT));
        var resume = InboxMessage.mapOf(message.get(InboxMessage.RESUME));
        var items = (List<?>) message.get(InboxMessage.ITEMS);
        if (items.size() == 1) {
            oneItem(lines, InboxMessage.mapOf(items.getFirst()), resume);
        } else {
            severalItems(lines, items, resume);
        }
        lines.add(InboxComment.HEADING);
        lines.add("");
        lines.add(COMMENT_HINT);
        return String.join("\n", lines) + "\n";
    }

    /**
     * @param message a notification that {@link InboxMessage#read} accepted
     * @param zone the folder's local time
     * @return the file's text
     */
    static String notification(Map<String, Object> message, ZoneId zone) {
        var lines = new ArrayList<String>();
        lines.add("# " + InboxText.heading(text(message, InboxMessage.SUMMARY)));
        lines.add("");
        lines.add(identity(NOTIFICATION, message));
        var sent = "- Sent: " + InboxText.local(InboxText.instantOf(message.get(InboxMessage.TIME)), zone);
        lines.add(message.get(InboxMessage.QUESTION_ID) == null ? sent
                : sent + " - Follows question `" + message.get(InboxMessage.QUESTION_ID) + "`");
        if (InboxText.shown(message.get(InboxMessage.DETAILS))) {
            lines.add("");
            lines.add(InboxText.paragraph(text(message, InboxMessage.DETAILS)));
        }
        return String.join("\n", lines) + "\n";
    }

    /**
     * The name of a message's file without its extension: the local time of the message to the millisecond and
     * the graph, of which only letters, digits, the hyphen and the underscore are kept, so that a graph id never
     * names another folder.
     */
    static String fileBase(Map<String, Object> message, ZoneId zone, String suffix) {
        var graph = text(message, InboxMessage.GRAPH_ID).replaceAll("[^A-Za-z0-9_-]", "-");
        return InboxText.stamp(InboxText.instantOf(message.get(InboxMessage.TIME)), zone) + "-"
                + (graph.length() > GRAPH_MOST ? graph.substring(0, GRAPH_MOST) : graph) + suffix;
    }

    private static String identity(String kind, Map<String, Object> message) {
        return "- " + kind + " `" + message.get(InboxMessage.ID) + OF_GRAPH + "`"
                + InboxText.code(text(message, InboxMessage.GRAPH_ID)) + "`, case `"
                + InboxText.code(text(message, InboxMessage.CORRELATION_ID)) + "`";
    }

    private static void oneItem(List<String> lines, Map<String, Object> item, Map<String, Object> resume) {
        itemHead(lines, item);
        var id = text(item, InboxMessage.ID);
        switch (text(item, InboxMessage.KIND)) {
            case InboxMessage.YES_NO -> {
                lines.add("Yes:");
                lines.add("");
                command(lines, resume, List.of(new Answer(id, "true")));
                lines.add("No:");
                lines.add("");
                command(lines, resume, List.of(new Answer(id, "false")));
            }
            case InboxMessage.CHOICE -> {
                for (var entry : (List<?>) item.get(InboxMessage.OPTIONS)) {
                    var option = InboxMessage.mapOf(entry);
                    lines.add(InboxText.heading(text(option, InboxMessage.LABEL)) + ":");
                    lines.add("");
                    command(lines, resume, List.of(new Answer(id, InboxText.json(text(option, InboxMessage.VALUE)))));
                }
            }
            default -> {
                lines.add("Replace `" + YOUR_TEXT + "` with the answer:");
                lines.add("");
                command(lines, resume, List.of(new Answer(id, InboxText.json(YOUR_TEXT))));
            }
        }
    }

    private static void severalItems(List<String> lines, List<?> items, Map<String, Object> resume) {
        var answers = new ArrayList<Answer>();
        for (var entry : items) {
            var item = InboxMessage.mapOf(entry);
            itemHead(lines, item);
            var id = text(item, InboxMessage.ID);
            var lead = "Item `" + InboxText.code(id) + "`: answer ";
            switch (text(item, InboxMessage.KIND)) {
                case InboxMessage.YES_NO -> {
                    lines.add(lead + "`true` or `false`.");
                    answers.add(new Answer(id, "TRUE-OR-FALSE"));
                }
                case InboxMessage.CHOICE -> {
                    lines.add(lead + "with the value of one option.");
                    lines.add("");
                    for (var each : (List<?>) item.get(InboxMessage.OPTIONS)) {
                        var option = InboxMessage.mapOf(each);
                        lines.add("- `" + InboxText.code(text(option, InboxMessage.VALUE)) + "` - "
                                + InboxText.heading(text(option, InboxMessage.LABEL)));
                    }
                    answers.add(new Answer(id, InboxText.json("OPTION-VALUE")));
                }
                default -> {
                    lines.add(lead + "with a text.");
                    answers.add(new Answer(id, InboxText.json(YOUR_TEXT)));
                }
            }
            lines.add("");
        }
        lines.add("## Reply");
        lines.add("");
        lines.add("One reply answers every item. Replace each placeholder, then run the command:");
        lines.add("");
        command(lines, resume, answers);
    }

    private static void itemHead(List<String> lines, Map<String, Object> item) {
        lines.add("## " + InboxText.heading(text(item, InboxMessage.PROMPT)));
        lines.add("");
        facts(lines, ITEM_FACTS, item.get(InboxMessage.CONTEXT));
    }

    private static void facts(List<String> lines, String lead, Object context) {
        if (context instanceof Map<?, ?> map && !map.isEmpty()) {
            lines.add(lead);
            lines.add("");
            lines.add(FENCE + "json");
            lines.addAll(List.of(InboxText.pretty(map).split("\n")));
            lines.add(FENCE);
            lines.add("");
        }
    }

    /** An item's id and its value as JSON text: a literal, or a placeholder that a person replaces. */
    private record Answer(String id, String value) { }

    /**
     * The reply as one command: the resume link's method, URL and headers as the message gives them, the content
     * type, and the body with one answer for each item and who answers. Every word is quoted for the shell.
     */
    private static void command(List<String> lines, Map<String, Object> resume, List<Answer> answers) {
        var body = new StringBuilder("{\"answers\":[");
        for (int i = 0; i < answers.size(); i++) {
            body.append(i == 0 ? "" : ",").append("{\"id\":").append(InboxText.json(answers.get(i).id()))
                    .append(",\"value\":").append(answers.get(i).value()).append('}');
        }
        body.append("],\"answered_by\":{\"kind\":\"human\",\"id\":\"YOUR-ID\",\"via\":").append(InboxText.json(VIA))
                .append("}}");
        lines.add(FENCE + "bash");
        lines.add("curl -s -X " + text(resume, InboxMessage.METHOD).toUpperCase() + " "
                + InboxText.quoted(text(resume, InboxMessage.URL)) + " -H 'content-type: application/json' \\");
        var headers = new TreeMap<String, Object>();
        InboxMessage.mapOf(resume.get(InboxMessage.HEADERS)).forEach((name, value) -> headers.put(name, value));
        headers.forEach((name, value) -> lines.add("  -H " + InboxText.quoted(name + ": " + value) + " \\"));
        lines.add("  -d " + InboxText.quoted(body.toString()));
        lines.add(FENCE);
        lines.add("");
    }

    private static String text(Map<String, Object> map, String name) {
        return (String) map.get(name);
    }
}
