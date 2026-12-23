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

package org.platformlambda.askperson;

import org.platformlambda.core.exception.AppException;
import org.platformlambda.core.system.PostOffice;
import org.platformlambda.core.util.Utility;

import java.net.URI;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The engine side of the ask-a-person protocol (RFC-0022): a question is built, given a signed resume token and
 * published; a reply is verified and its answer published before it is handed to the graph; a notification is
 * published. The three functions {@code ask.person}, {@code ask.answer} and {@code notify.person} each call one
 * method here.
 * <p>
 * The class knows no platform: it is given its settings, a {@link Publisher}, a clock and a source of ids, so the
 * shared vector file drives it without a broker and without real time.
 * <p>
 * A refusal is an {@link AppException} with the status and the reason of the specification. It names the rule and
 * never the token, a question's text or an answer (ADR-0040).
 */
public class AskProtocol {
    public static final String SPEC = MessageCheck.SPEC;
    /** The graph context that the engine's task node sets on every request. */
    public static final String X_GRAPH_ID = "x-graph-id";
    public static final String X_NODE = "x-node";
    /** Present when the request is one iteration of a {@code for_each} (RFC-0022 section 4.1). */
    public static final String X_ITERATION_INDEX = "x-iteration-index";
    /** The header of a reply that carries the token. */
    public static final String RESUME_TOKEN_HEADER = "X-Resume-Token";
    public static final String ACCEPTED = "accepted";
    public static final String QUESTION_ID = "question_id";
    public static final String EXPIRES_AT = "expires_at";
    public static final String SCREENING = "screening";
    public static final String ANSWERED_BY = "answered_by";
    public static final String KIND = "kind";
    public static final String VIA = "via";
    public static final String ITEMS = "items";
    private static final String TYPE = "type";
    private static final String ID = "id";
    private static final String TIME = "time";
    private static final String GRAPH_ID = "graph_id";
    private static final String CORRELATION_ID = "correlation_id";
    private static final String NODE = "node";
    private static final String TURN = "turn";
    private static final String DESCRIPTION = "description";
    private static final String SUMMARY = "summary";
    private static final String DETAILS = "details";
    private static final String CONTEXT = "context";
    private static final String CONVERSATION = "conversation";
    private static final String TTL = "ttl";
    private static final String TOPIC = "topic";
    private static final String NOTIFY_TOPIC = "notify_topic";
    private static final String RESUME = "resume";
    private static final String QUESTION = "question";
    private static final String CALLS = "calls";
    private static final String TOKEN = "token";
    private static final String ANSWERS = "answers";
    private static final String ANSWERED_AT = "answered_at";
    private static final String DECISIONS = "decisions";
    private static final String HUMAN = "human";
    private static final String AI = "ai";
    private static final String BOTH = "both";
    private static final Set<String> SCREENINGS = Set.of(HUMAN, AI, BOTH);
    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    private static final int CONFLICT = 409;
    private static final int GONE = 410;
    private static final int NOT_CONFIGURED = 500;
    private static final int UNAVAILABLE = 503;
    private static final DateTimeFormatter MILLIS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter SECONDS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);
    private final AskSettings settings;
    private final Publisher publisher;
    private final LongSupplier clock;
    private final Supplier<String> ids;

    /**
     * @param settings the extension's configuration
     * @param publisher where a message goes
     * @param clock the time in milliseconds
     * @param ids a new id of 32 hexadecimal characters for each message
     */
    public AskProtocol(AskSettings settings, Publisher publisher, LongSupplier clock, Supplier<String> ids) {
        this.settings = settings;
        this.publisher = publisher;
        this.clock = clock;
        this.ids = ids;
    }

    /**
     * The protocol as a function of the platform runs it: the application's configuration, the publish route, the
     * system clock and random ids.
     *
     * @param po the calling function's post office
     * @return the protocol
     */
    public static AskProtocol onPlatform(PostOffice po) {
        var settings = AskSettings.fromConfig();
        return new AskProtocol(settings, new PlatformPublisher(po, settings.publishRoute()),
                System::currentTimeMillis, () -> Utility.getInstance().getUuid());
    }

    /**
     * {@code ask.person}: build the question, issue its token and its resume link, and publish it.
     *
     * @param headers the request's headers, which carry the graph context
     * @param input the node's input (RFC-0022 section 4.1)
     * @return the question's id, its expiry, the question without its resume link, the notify topic, and the
     *         calls that wait when the items came from the agent loop
     * @throws AppException 400 for a request that cannot be asked, 500 for an installation that cannot issue a
     *                      token, 503 when the question could not be published
     */
    public Map<String, Object> ask(Map<String, String> headers, Map<String, Object> input) throws AppException {
        if (headers.get(X_ITERATION_INDEX) != null) {
            throw Fields.bad("ask.person does not run in a for_each iteration (node '" + nodeOf(headers)
                    + "') - one question for each suspension: put what must be answered into the items of one "
                    + "question");
        }
        var graph = graphOf(headers, "ask.person");
        var cid = Fields.required(input, CORRELATION_ID);
        var description = Fields.required(input, DESCRIPTION);
        var summary = Fields.required(input, SUMMARY);
        var details = Fields.optional(input, DETAILS);
        var derived = QuestionItems.of(input);
        var screening = screeningOf(input.get(SCREENING));
        long ttl = ttlSeconds(input.get(TTL));
        var turn = turnOf(input.get(TURN));
        var context = contextOf(input.get(CONTEXT), derived.others());
        var conversation = Fields.optional(input, CONVERSATION);
        var topic = topicOf(input, TOPIC, settings.questionTopic());
        var notifyTopic = topicOf(input, NOTIFY_TOPIC, settings.notifyTopic());
        if (settings.tokenKey() == null || settings.tokenKey().isBlank()) {
            throw new AppException(NOT_CONFIGURED, AskSettings.TOKEN_KEY + " is not set");
        }
        var url = resumeUrl(graph);
        long now = clock.getAsLong();
        long expiry = now / 1000 + ttl;
        var message = common(MessageCheck.QUESTION, now, graph, headers, cid, turn);
        var id = (String) message.get(ID);
        message.put(DESCRIPTION, description);
        message.put(SUMMARY, summary);
        putIfSet(message, DETAILS, details);
        message.put(ITEMS, derived.items());
        if (!context.isEmpty()) {
            message.put(CONTEXT, context);
        }
        message.put(SCREENING, screening);
        message.put(EXPIRES_AT, SECONDS.format(Instant.ofEpochSecond(expiry)));
        putIfSet(message, CONVERSATION, conversation);
        var shown = new LinkedHashMap<>(message);
        var token = ResumeToken.issue(new ResumeToken.Payload(graph, cid, id, expiry),
                settings.signingKeys().getFirst());
        message.put(RESUME, resumeLink(url, cid, token));
        publish(topic, message);
        var result = new LinkedHashMap<String, Object>();
        result.put(QUESTION_ID, id);
        result.put(EXPIRES_AT, message.get(EXPIRES_AT));
        result.put(QUESTION, shown);
        result.put(NOTIFY_TOPIC, notifyTopic);
        if (derived.fromCalls()) {
            result.put(CALLS, derived.waiting());
        }
        return result;
    }

    /**
     * {@code ask.answer}: verify a reply and publish its answer before it is returned.
     *
     * @param headers the request's headers, which carry the graph context
     * @param input the node's input (RFC-0022 section 4.2)
     * @return {@code {accepted: false}} for a request without a token, which is not a reply; otherwise the
     *         accepted answer, and the decisions in the shape {@code llm.run} takes when the input names the calls
     * @throws AppException the refusal of section 4.2, with its status
     */
    public Map<String, Object> answer(Map<String, String> headers, Map<String, Object> input) throws AppException {
        var result = new LinkedHashMap<String, Object>();
        if (!Fields.said(input.get(TOKEN))) {
            result.put(ACCEPTED, false);
            return result;
        }
        var graph = graphOf(headers, "ask.answer");
        var cid = Fields.required(input, CORRELATION_ID);
        var keys = settings.signingKeys();
        if (keys.isEmpty()) {
            throw new AppException(NOT_CONFIGURED, AskSettings.TOKEN_KEY + " is not set");
        }
        var payload = ResumeToken.verify(((String) input.get(TOKEN)).trim(), keys);
        if (!graph.equals(payload.graph()) || !cid.equals(payload.correlationId())) {
            throw new AppException(UNAUTHORIZED, "the token is for another graph or transaction");
        }
        long now = clock.getAsLong();
        if (payload.expiry() * 1000 < now) {
            throw new AppException(GONE, "the token has expired");
        }
        var question = questionOf(input.get(QUESTION), payload.questionId());
        var by = answeredBy(input.get(ANSWERED_BY));
        if (AI.equals(by.get(KIND)) && HUMAN.equals(question.get(SCREENING))) {
            throw new AppException(FORBIDDEN, "an answer of kind ai is refused for a question screened human");
        }
        var answers = AnswerCheck.of(itemsOf(question), input.get(ANSWERS));
        var message = common(MessageCheck.ANSWER, now, graph, headers, cid, null);
        putIfSet(message, TURN, question.get(TURN));
        message.put(QUESTION_ID, payload.questionId());
        message.put(ANSWERS, answers);
        message.put(ANSWERED_BY, by);
        publish(topicOf(input, NOTIFY_TOPIC, settings.notifyTopic()), message);
        result.put(ACCEPTED, true);
        result.put(QUESTION_ID, payload.questionId());
        result.put(ANSWERS, answers);
        result.put(ANSWERED_BY, by);
        result.put(ANSWERED_AT, message.get(TIME));
        if (input.get(CALLS) instanceof List<?> calls) {
            result.put(DECISIONS, decisionsFor(calls, answers, "[" + by.get(ID) + " at " + message.get(TIME) + "]"));
        }
        return result;
    }

    /**
     * {@code notify.person}: publish a notification, which asks for nothing.
     *
     * @param headers the request's headers, which carry the graph context
     * @param input the node's input (RFC-0022 section 4.3)
     * @return the notification's id and its time
     * @throws AppException 400 for a request that cannot be published, 503 when it could not be published
     */
    public Map<String, Object> notifyPerson(Map<String, String> headers, Map<String, Object> input)
            throws AppException {
        var graph = graphOf(headers, "notify.person");
        var cid = Fields.required(input, CORRELATION_ID);
        var summary = Fields.required(input, SUMMARY);
        var details = Fields.optional(input, DETAILS);
        var turn = turnOf(input.get(TURN));
        var questionId = Fields.optional(input, QUESTION_ID);
        var topic = topicOf(input, TOPIC, settings.notifyTopic());
        var message = common(MessageCheck.NOTIFICATION, clock.getAsLong(), graph, headers, cid, turn);
        message.put(SUMMARY, summary);
        putIfSet(message, DETAILS, details);
        putIfSet(message, QUESTION_ID, questionId);
        publish(topic, message);
        var result = new LinkedHashMap<String, Object>();
        result.put(ID, message.get(ID));
        result.put(TIME, message.get(TIME));
        return result;
    }

    /** The fields every message has (RFC-0022 section 9.1). */
    private Map<String, Object> common(String type, long now, String graph, Map<String, String> headers,
                                       String cid, Long turn) {
        var message = new LinkedHashMap<String, Object>();
        message.put("spec", SPEC);
        message.put(TYPE, type);
        message.put(ID, ids.get());
        message.put(TIME, MILLIS.format(Instant.ofEpochMilli(now)));
        message.put(GRAPH_ID, graph);
        message.put(CORRELATION_ID, cid);
        if (Fields.said(headers.get(X_NODE))) {
            message.put(NODE, headers.get(X_NODE).trim());
        }
        putIfSet(message, TURN, turn);
        return message;
    }

    private void publish(String topic, Map<String, Object> message) throws AppException {
        var headers = new LinkedHashMap<String, String>();
        headers.put(TYPE, String.valueOf(message.get(TYPE)));
        headers.put("spec", SPEC);
        headers.put(GRAPH_ID, String.valueOf(message.get(GRAPH_ID)));
        if (!publisher.publish(topic, headers, message)) {
            throw new AppException(UNAVAILABLE,
                    "the " + message.get(TYPE) + " could not be published to topic '" + topic + "'");
        }
    }

    private Map<String, Object> resumeLink(String url, String cid, String token) {
        var headers = new LinkedHashMap<String, Object>();
        headers.put(settings.correlationHeader(), cid);
        headers.put(RESUME_TOKEN_HEADER, token);
        var resume = new LinkedHashMap<String, Object>();
        resume.put("method", "POST");
        resume.put("url", url);
        resume.put("headers", headers);
        return resume;
    }

    /** The graph's endpoint as a gateway reaches it. A URL with a user id and a password is refused (ADR-0040). */
    private String resumeUrl(String graph) throws AppException {
        var url = settings.resumeUrl().replace(AskSettings.GRAPH_ID, graph);
        boolean credentials;
        try {
            credentials = URI.create(url).getUserInfo() != null;
        } catch (IllegalArgumentException e) {
            throw new AppException(NOT_CONFIGURED, AskSettings.RESUME_URL + " is not a URL");
        }
        if (credentials) {
            throw new AppException(NOT_CONFIGURED, AskSettings.RESUME_URL + " must not hold a user id and a password");
        }
        return url;
    }

    private static String graphOf(Map<String, String> headers, String function) throws AppException {
        var graph = headers.get(X_GRAPH_ID);
        if (graph == null || graph.isBlank()) {
            throw Fields.bad(function + " is reached with graph.task - the " + X_GRAPH_ID + " header is missing");
        }
        return graph.trim();
    }

    private static String nodeOf(Map<String, String> headers) {
        return Fields.said(headers.get(X_NODE)) ? headers.get(X_NODE).trim() : "unknown";
    }

    private static String topicOf(Map<String, Object> input, String name, String byDefault) throws AppException {
        var topic = Fields.optional(input, name);
        return topic == null || topic.isBlank() ? byDefault : topic.trim();
    }

    private static String screeningOf(Object screening) throws AppException {
        if (screening == null) {
            return HUMAN;
        }
        if (screening instanceof String text && SCREENINGS.contains(text)) {
            return text;
        }
        throw Fields.bad("screening is human, ai or both");
    }

    /** A time to live as a suspend node takes it: seconds, or a number with s, m, h or d. */
    private static long ttlSeconds(Object ttl) throws AppException {
        if (ttl == null || ttl instanceof String text && text.isBlank()) {
            throw Fields.bad(TTL + " is required");
        }
        var given = ttl instanceof Number number ? Json.canonical(number) : String.valueOf(ttl).trim();
        long multiplier = switch (given.charAt(given.length() - 1)) {
            case 's' -> 1;
            case 'm' -> 60;
            case 'h' -> 3600;
            case 'd' -> 86400;
            default -> 0;
        };
        var digits = multiplier == 0 ? given : given.substring(0, given.length() - 1).trim();
        long seconds = wholeNumber(digits) * Math.max(multiplier, 1);
        if (seconds < 1 || seconds > Integer.MAX_VALUE) {
            throw Fields.bad("ttl '" + given + "' is not a time to live - use seconds or a number with s, m, h or d");
        }
        return seconds;
    }

    /** The value of up to ten ASCII digits, or -1 for anything else. */
    private static long wholeNumber(String digits) {
        if (digits.isEmpty() || digits.length() > 10) {
            return -1;
        }
        long value = 0;
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }

    private static Long turnOf(Object turn) throws AppException {
        if (turn == null) {
            return null;
        }
        if (turn instanceof Number number && wholeNumber(Json.canonical(number)) >= 0) {
            return number.longValue();
        }
        throw Fields.bad("turn must be a whole number from 0");
    }

    /** The author's facts, with the calls of the same turn that do not wait; empty when there is neither. */
    private static Map<String, Object> contextOf(Object context, List<Map<String, Object>> others)
            throws AppException {
        if (context != null && !(context instanceof Map<?, ?>)) {
            throw Fields.bad("context must be an object");
        }
        var merged = new LinkedHashMap<String, Object>();
        if (context instanceof Map<?, ?> map) {
            map.forEach((k, v) -> merged.put(String.valueOf(k), v));
        }
        if (!others.isEmpty()) {
            merged.putIfAbsent(CALLS, others);
        }
        return merged;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> questionOf(Object question, String questionId) throws AppException {
        if (question instanceof Map<?, ?> map && questionId.equals(map.get(ID))) {
            return (Map<String, Object>) map;
        }
        throw new AppException(CONFLICT, "the token is for another question of this transaction");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> itemsOf(Map<String, Object> question) {
        var items = new ArrayList<Map<String, Object>>();
        if (question.get(ITEMS) instanceof List<?> list) {
            for (var item : list) {
                if (item instanceof Map<?, ?> map) {
                    items.add((Map<String, Object>) map);
                }
            }
        }
        return items;
    }

    /** The gateway's statement of who answered: a kind, an id and the gateway. */
    private static Map<String, Object> answeredBy(Object by) throws AppException {
        if (by instanceof Map<?, ?> map && (HUMAN.equals(map.get(KIND)) || AI.equals(map.get(KIND)))
                && Fields.said(map.get(ID)) && Fields.said(map.get(VIA))) {
            var copy = new LinkedHashMap<String, Object>();
            copy.put(KIND, map.get(KIND));
            copy.put(ID, map.get(ID));
            copy.put(VIA, map.get(VIA));
            return copy;
        }
        throw Fields.bad("answered_by needs a kind (human or ai), an id and a via");
    }

    /**
     * The answers as decisions for {@code llm.run}, in the order of the calls: an ask row's answer as it is, and a
     * marked write's yes or no with who decided and when before its note, as ADR-0039 wrote it, so that the
     * transcript carries it without a new field.
     */
    private static List<Map<String, Object>> decisionsFor(List<?> calls, List<Map<String, Object>> answers,
                                                          String whoAndWhen) {
        var byId = new HashMap<Object, Map<String, Object>>();
        answers.forEach(answer -> byId.put(answer.get(ID), answer));
        var decisions = new ArrayList<Map<String, Object>>();
        for (var entry : calls) {
            if (entry instanceof Map<?, ?> call && byId.get(call.get(ID)) != null) {
                decisions.add(decisionOf(call, byId.get(call.get(ID)), whoAndWhen));
            }
        }
        return decisions;
    }

    private static Map<String, Object> decisionOf(Map<?, ?> call, Map<String, Object> answer, String whoAndWhen) {
        var decision = new LinkedHashMap<String, Object>();
        decision.put(ID, call.get(ID));
        if (Boolean.TRUE.equals(call.get(QuestionItems.ASK))) {
            decision.put("answer", answer.get(QuestionItems.VALUE));
            return decision;
        }
        var note = answer.get(AnswerCheck.NOTE) instanceof String text && !text.isEmpty() ? " " + text : "";
        decision.put("approved", answer.get(QuestionItems.VALUE));
        decision.put(AnswerCheck.NOTE, whoAndWhen + note);
        return decision;
    }

    private static void putIfSet(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }
}
