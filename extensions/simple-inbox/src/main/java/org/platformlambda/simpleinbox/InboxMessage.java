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
import org.platformlambda.core.exception.AppException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A message of the two topics as this gateway reads it (RFC-0022 sections 9 and 10). The engine's
 * {@link MessageCheck} says whether a consumer accepts, ignores or refuses a message; this class then checks what
 * a page needs - an id that can be found again, times that can be read, items that have a command, a resume
 * link whose parts fit on the lines of a command, and a comment that names its question and says something. A
 * refusal is status 400 with a reason that names the field and never its value, except an item's id and kind,
 * which the engine's own refusals name too.
 */
final class InboxMessage {
    static final String ID = "id";
    static final String TIME = "time";
    static final String GRAPH_ID = "graph_id";
    static final String CORRELATION_ID = "correlation_id";
    static final String SUMMARY = "summary";
    static final String DESCRIPTION = "description";
    static final String DETAILS = "details";
    static final String CONTEXT = "context";
    static final String ITEMS = "items";
    static final String SCREENING = "screening";
    static final String EXPIRES_AT = "expires_at";
    static final String RESUME = "resume";
    static final String METHOD = "method";
    static final String URL = "url";
    static final String HEADERS = "headers";
    static final String QUESTION_ID = "question_id";
    static final String ANSWERED_BY = "answered_by";
    static final String KIND = "kind";
    static final String VIA = "via";
    static final String PROMPT = "prompt";
    static final String OPTIONS = "options";
    static final String VALUE = "value";
    static final String LABEL = "label";
    static final String YES_NO = "yes_no";
    static final String CHOICE = "choice";
    private static final String TEXT = "text";
    private static final String ANSWERS = "answers";
    private static final Set<String> KINDS = Set.of(YES_NO, CHOICE, TEXT);
    private static final Set<String> METHODS = Set.of("POST", "PUT", "PATCH");
    private static final Pattern HEX32 = Pattern.compile("[0-9a-f]{32}");
    private static final String NOT_BLANK = " must be a text that is not blank";
    private static final String HEX32_RULE = " must be 32 hexadecimal characters";
    private static final String ISO_RULE = " must be an ISO-8601 time";
    private static final String URL_RULE = "resume.url must be an http or https URL";
    private static final String ITEM = "item '";
    private static final int BAD_REQUEST = 400;

    private InboxMessage() { }

    /**
     * @param body what the flow adapter hands over: a map for a JSON object, anything else otherwise
     * @return the message's type - a question, an answer, a notification or a comment - or null for a message
     *         to ignore
     * @throws AppException 400 for a message that this gateway cannot write
     */
    static String read(Object body) throws AppException {
        if (!(body instanceof Map<?, ?>)) {
            throw bad("the message is not a JSON object");
        }
        var message = mapOf(body);
        var check = MessageCheck.of(message);
        if (check.verdict() == MessageCheck.Verdict.REFUSE) {
            throw bad(check.reason());
        }
        if (check.verdict() == MessageCheck.Verdict.IGNORE) {
            return null;
        }
        hex32(message, ID);
        if (InboxText.instantOf(message.get(TIME)) == null) {
            throw bad(TIME + ISO_RULE);
        }
        said(message, GRAPH_ID);
        said(message, CORRELATION_ID);
        var type = (String) message.get("type");
        switch (type) {
            case MessageCheck.QUESTION -> question(message);
            case MessageCheck.ANSWER -> answer(message);
            case MessageCheck.COMMENT -> comment(message);
            default -> notification(message);
        }
        return type;
    }

    private static void question(Map<String, Object> message) throws AppException {
        said(message, DESCRIPTION);
        said(message, SUMMARY);
        said(message, SCREENING);
        if (!(message.get(ITEMS) instanceof List<?> items) || items.isEmpty()) {
            throw bad("items must be a list with at least one item");
        }
        for (var item : items) {
            item(item);
        }
        if (InboxText.instantOf(message.get(EXPIRES_AT)) == null) {
            throw bad(EXPIRES_AT + ISO_RULE);
        }
        resume(message.get(RESUME));
    }

    private static void item(Object entry) throws AppException {
        if (!(entry instanceof Map<?, ?> item) || !InboxText.said(item.get(ID)) || !InboxText.said(item.get(PROMPT))
                || !(item.get(KIND) instanceof String kind)) {
            throw bad("each item needs an id, a kind and a prompt");
        }
        var id = item.get(ID);
        if (!KINDS.contains(kind)) {
            throw bad(ITEM + id + "' has kind '" + kind + "' - a kind is yes_no, choice or text");
        }
        if (CHOICE.equals(kind) && !options(item.get(OPTIONS))) {
            throw bad(ITEM + id + "' is a choice and needs options, each with a value and a label");
        }
    }

    private static boolean options(Object options) {
        if (!(options instanceof List<?> list) || list.isEmpty()) {
            return false;
        }
        for (var entry : list) {
            if (!(entry instanceof Map<?, ?> option) || !InboxText.said(option.get(VALUE))
                    || !InboxText.said(option.get(LABEL))) {
                return false;
            }
        }
        return true;
    }

    /** The resume link as a command can hold it: nothing in it may end a line or leave its quotes. */
    private static void resume(Object value) throws AppException {
        if (!(value instanceof Map<?, ?> resume)) {
            throw bad("resume must be a map with a method, a url and headers");
        }
        if (!(resume.get(METHOD) instanceof String method) || !METHODS.contains(method.toUpperCase())) {
            throw bad("resume.method must be POST, PUT or PATCH");
        }
        if (!(resume.get(URL) instanceof String url) || !(url.startsWith("http://") || url.startsWith("https://"))
                || url.indexOf(' ') >= 0 || !InboxText.fitsOneLine(url)) {
            throw bad(URL_RULE);
        }
        headers(resume.get(HEADERS));
    }

    private static void headers(Object value) throws AppException {
        if (!(value instanceof Map<?, ?> headers) || !headers.values().stream().allMatch(String.class::isInstance)) {
            throw bad("resume.headers must be a map of text");
        }
        for (var header : headers.entrySet()) {
            var name = String.valueOf(header.getKey());
            if (!InboxText.said(name) || !InboxText.fitsOneLine(name)
                    || !InboxText.fitsOneLine((String) header.getValue())) {
                throw bad("resume.headers must be a map of one-line text");
            }
        }
    }

    private static void answer(Map<String, Object> message) throws AppException {
        hex32(message, QUESTION_ID);
        if (!(message.get(ANSWERS) instanceof List<?>)) {
            throw bad("answers must be a list");
        }
        if (!(message.get(ANSWERED_BY) instanceof Map<?, ?>)) {
            throw bad("answered_by must be a map");
        }
    }

    /** A comment names its question and says something; who wrote it is read as an answer's statement is. */
    private static void comment(Map<String, Object> message) throws AppException {
        hex32(message, QUESTION_ID);
        said(message, InboxComment.TEXT);
        if (!(message.get(InboxComment.BY) instanceof Map<?, ?>)) {
            throw bad("by must be a map");
        }
        if (message.get(InboxComment.REFER_TO) != null) {
            said(message, InboxComment.REFER_TO);
        }
    }

    private static void notification(Map<String, Object> message) throws AppException {
        said(message, SUMMARY);
        if (message.get(QUESTION_ID) != null) {
            hex32(message, QUESTION_ID);
        }
    }

    private static void said(Map<String, Object> message, String name) throws AppException {
        if (!InboxText.said(message.get(name))) {
            throw bad(name + NOT_BLANK);
        }
    }

    private static void hex32(Map<String, Object> message, String name) throws AppException {
        if (!(message.get(name) instanceof String text) || !HEX32.matcher(text).matches()) {
            throw bad(name + HEX32_RULE);
        }
    }

    /** True for an id as a message carries one. */
    static boolean isId(String text) {
        return HEX32.matcher(text).matches();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> mapOf(Object value) {
        return (Map<String, Object>) value;
    }

    private static AppException bad(String reason) {
        return new AppException(BAD_REQUEST, reason);
    }
}
