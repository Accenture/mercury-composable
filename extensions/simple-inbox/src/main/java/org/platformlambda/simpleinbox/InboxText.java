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

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The texts of a page and how a time is read and written. Everything here is a rule that the Rust twin of this
 * gateway follows too, so that both write the same file for the same message: the shared vector file holds them.
 */
final class InboxText {
    private static final Pattern ISO_TIME = Pattern.compile("(\\d{4})-(\\d\\d)-(\\d\\d)T(\\d\\d):(\\d\\d)"
            + "(?::(\\d\\d)(?:\\.(\\d{1,9}))?)?(?:Z|([+-])(\\d\\d):(\\d\\d))");
    private static final Pattern LOCAL_TIME = Pattern.compile(
            "(\\d{4})-(\\d\\d)-(\\d\\d) (\\d\\d):(\\d\\d):(\\d\\d) ([+-])(\\d\\d):(\\d\\d)");
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss xxx");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss-SSS");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'")
            .withZone(ZoneOffset.UTC);
    private static final int LAST_YEAR = 9999;
    private static final char SPACE = ' ';
    private static final char DELETE = 0x7f;

    private InboxText() { }

    /**
     * True for text that says something: a text with more in it than white space. White space is what the Inbox
     * dashboard of the language packs takes off a text, so that the two gateways refuse the same messages.
     */
    static boolean said(Object value) {
        if (value instanceof String text) {
            for (int i = 0; i < text.length(); i++) {
                if (!space(text.charAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A text without the white space at its ends: the 24 characters that {@link #said} looks past. */
    static String trimmed(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && space(text.charAt(from))) {
            from++;
        }
        while (to > from && space(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    /** The 24 characters of white space: the tab to the carriage return, the space, and the Unicode spaces. */
    static boolean space(char c) {
        return switch (c) {
            case '\t', '\n', 0x0B, '\f', '\r', SPACE, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000 -> true;
            default -> c >= 0x2000 && c <= 0x200A;
        };
    }

    /** True for a text that a page shows as a paragraph: there is something left of it as one. */
    static boolean shown(Object value) {
        return value instanceof String text && !paragraph(text).isEmpty();
    }

    /** True for a control character or the space: what a line cannot hold, or holds as one space. */
    static boolean blank(char c) {
        return c <= SPACE || c == DELETE;
    }

    /** True for a text without a control character, which a line of a command can hold as it is. */
    static boolean fitsOneLine(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < SPACE || text.charAt(i) == DELETE) {
                return false;
            }
        }
        return true;
    }

    /** A text on one line: every run of control characters and spaces is one space, and none at the ends. */
    static String oneLine(String text) {
        var sb = new StringBuilder();
        boolean gap = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (blank(c)) {
                gap = true;
            } else {
                if (gap && !sb.isEmpty()) {
                    sb.append(SPACE);
                }
                gap = false;
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** The text of a heading or a label. */
    static String heading(String text) {
        var line = oneLine(text);
        return line.isEmpty() ? "(none)" : line;
    }

    /** A text between two backticks, so it holds none of its own. */
    static String code(String text) {
        return oneLine(text).replace('`', '\'');
    }

    /** A word of an answer's statement of who answered, which may be missing or no text. */
    static String word(Object value) {
        var text = value instanceof String given ? code(given) : "";
        return text.isEmpty() ? "unknown" : text;
    }

    /** A paragraph: its line ends as line feeds, and nothing blank around it. */
    static String paragraph(String text) {
        var lines = text.replace("\r\n", "\n").replace('\r', '\n');
        int from = 0;
        int to = lines.length();
        while (from < to && blank(lines.charAt(from))) {
            from++;
        }
        while (to > from && blank(lines.charAt(to - 1))) {
            to--;
        }
        return lines.substring(from, to);
    }

    /** A word of a POSIX shell: single quotes, and a single quote inside as {@code '\''}. */
    static String quoted(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }

    /**
     * An ISO-8601 time with {@code Z} or an offset, as the Inbox dashboard of the language packs reads one, so
     * that the two gateways refuse the same messages: a date, an upper-case T, a time to the minute or to the
     * second with a fraction of up to nine digits, read to the millisecond.
     *
     * @param value what a message gives as a time
     * @return the instant, or null when the value is no such time
     */
    static Instant instantOf(Object value) {
        var m = value instanceof String text ? ISO_TIME.matcher(text) : null;
        if (m == null || !m.matches()) {
            return null;
        }
        int hours = m.group(9) == null ? 0 : Integer.parseInt(m.group(9));
        int minutes = m.group(10) == null ? 0 : Integer.parseInt(m.group(10));
        if (hours > 23 || minutes > 59) {
            return null;
        }
        int second = m.group(6) == null ? 0 : Integer.parseInt(m.group(6));
        int millis = m.group(7) == null ? 0 : Integer.parseInt((m.group(7) + "00").substring(0, 3));
        var written = utc(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), second, millis);
        return written == null ? null : shifted(written, m.group(8), hours, minutes);
    }

    /** The time that a page shows, read back: {@code 2026-12-24 08:30:20 +01:00}. */
    static Instant localInstantOf(String text) {
        var m = LOCAL_TIME.matcher(text);
        if (!m.matches()) {
            return null;
        }
        var written = utc(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5),
                Integer.parseInt(m.group(6)), 0);
        return written == null ? null
                : shifted(written, m.group(7), Integer.parseInt(m.group(8)), Integer.parseInt(m.group(9)));
    }

    private static Instant utc(String year, String month, String day, String hour, String minute, int second,
                               int millis) {
        try {
            int y = Integer.parseInt(year);
            return y < 1 ? null : LocalDateTime.of(y, Integer.parseInt(month), Integer.parseInt(day),
                    Integer.parseInt(hour), Integer.parseInt(minute), second, millis * 1_000_000)
                    .toInstant(ZoneOffset.UTC);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static Instant shifted(Instant written, String sign, int hours, int minutes) {
        long shift = (hours * 60L + minutes) * 60;
        var instant = "-".equals(sign) ? written.plusSeconds(shift) : written.minusSeconds(shift);
        int year = instant.atOffset(ZoneOffset.UTC).getYear();
        return year < 1 || year > LAST_YEAR ? null : instant;
    }

    /** A time as a page shows it: the folder's local time with its offset. */
    static String local(Instant instant, ZoneId zone) {
        return LOCAL.format(instant.atZone(zone));
    }

    /** A time as a comment line begins: the folder's local time to the minute, without its offset. */
    static String minute(Instant instant, ZoneId zone) {
        return MINUTE.format(instant.atZone(zone));
    }

    /** A time as a message carries it: UTC, to the millisecond. */
    static String iso(Instant instant) {
        return ISO.format(instant);
    }

    /** A time as a file name begins: the folder's local time to the millisecond. */
    static String stamp(Instant instant, ZoneId zone) {
        return STAMP.format(instant.atZone(zone));
    }

    /** A JSON string: the quotes, the backslash and the control characters escaped, everything else as it is. */
    static String json(String text) {
        var sb = new StringBuilder();
        quote(sb, text);
        return sb.toString();
    }

    /** A JSON value over several lines: two spaces a level, an object's keys sorted. */
    static String pretty(Object value) {
        var sb = new StringBuilder();
        write(sb, value, "");
        return sb.toString();
    }

    private static void write(StringBuilder sb, Object value, String indent) {
        switch (value) {
            case null -> sb.append("null");
            case Boolean b -> sb.append(b);
            case Number n -> sb.append(n);
            case String s -> quote(sb, s);
            case Map<?, ?> map -> writeMap(sb, map, indent);
            case List<?> list -> writeList(sb, list, indent);
            default -> quote(sb, value.toString());
        }
    }

    private static void writeMap(StringBuilder sb, Map<?, ?> map, String indent) {
        if (map.isEmpty()) {
            sb.append("{}");
            return;
        }
        var sorted = new TreeMap<String, Object>();
        map.forEach((k, v) -> sorted.put(String.valueOf(k), v));
        var inner = indent + "  ";
        sb.append('{');
        var separator = "\n";
        for (var entry : sorted.entrySet()) {
            sb.append(separator).append(inner);
            quote(sb, entry.getKey());
            sb.append(": ");
            write(sb, entry.getValue(), inner);
            separator = ",\n";
        }
        sb.append('\n').append(indent).append('}');
    }

    private static void writeList(StringBuilder sb, List<?> list, String indent) {
        if (list.isEmpty()) {
            sb.append("[]");
            return;
        }
        var inner = indent + "  ";
        sb.append('[');
        var separator = "\n";
        for (var item : list) {
            sb.append(separator).append(inner);
            write(sb, item, inner);
            separator = ",\n";
        }
        sb.append('\n').append(indent).append(']');
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> control(sb, c);
            }
        }
        sb.append('"');
    }

    private static void control(StringBuilder sb, char c) {
        if (c < SPACE) {
            sb.append(String.format("\\u%04x", (int) c));
        } else {
            sb.append(c);
        }
    }
}
