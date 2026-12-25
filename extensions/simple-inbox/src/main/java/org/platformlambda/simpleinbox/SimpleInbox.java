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
import org.platformlambda.core.util.AppConfigReader;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The Simple inbox of the ask-a-person protocol (RFC-0022 section 13): a sample gateway that keeps no store. A question
 * becomes a Markdown file in a folder, an answer marks that file, a notification becomes a file of its own, and a
 * question whose expiry has passed is marked expired. The application never deletes a file.
 * <p>
 * A comment travels (section 9.7). A sweep reads the comments that a person or an agent wrote into the files of
 * the questions that wait, and hands the ones it has not published to its caller, which publishes them and says
 * so. The comment of another gateway becomes a line of its question's file.
 * <p>
 * The folder is the record. What the application remembers beside it lasts until it stops: where each message's
 * file is, read from the folder at the first message, the answers and the comments that arrived before their
 * questions, and which comments it has published. A person may add comments to a file, archive it or delete
 * it; the first four lines are the application's.
 * <p>
 * Messages have no order and may repeat (section 9.6): a message whose file exists changes nothing, an answer
 * or a comment without a file is kept until its question arrives, and the first answer to arrive stands.
 * <p>
 * The class knows no platform: it is given its folder, its time zone and, with each call, the time, so the shared
 * vector file drives it without a broker.
 */
public class SimpleInbox {
    public static final String FOLDER_KEY = "simple.inbox.folder";
    public static final String DEFAULT_FOLDER = "/tmp/questions/inbox";
    /**
     * The answers that are kept for a question that has not arrived, and as many comments; the oldest goes when
     * another comes.
     */
    public static final int KEPT_MOST = 1000;
    static final String WRITTEN = "written";
    static final String MARKED = "marked";
    static final String KEPT = "kept";
    static final String ADDED = "added";
    static final String UNCHANGED = "unchanged";
    static final String IGNORED = "ignored";
    private static final String MARKDOWN = ".md";
    private final ReentrantLock lock = new ReentrantLock();
    private final Map<String, String> known = new HashMap<>();
    private final Map<String, Map<String, Object>> kept = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> keptComments = new LinkedHashMap<>();
    private final Set<String> watched = new HashSet<>();
    private final Set<String> closed = new HashSet<>();
    private final Map<String, Set<String>> published = new HashMap<>();
    private final Path folder;
    private final ZoneId zone;
    private boolean loaded = false;

    /**
     * @param folder where the files go; it is created when it is not there
     * @param zone the local time of the file names and of the times on a page
     */
    public SimpleInbox(Path folder, ZoneId zone) {
        this.folder = folder;
        this.zone = zone;
    }

    /** The inbox of this application: the folder of {@code simple.inbox.folder} in the machine's time zone. */
    public static SimpleInbox shared() {
        return Shared.INBOX;
    }

    private static final class Shared {
        private static final SimpleInbox INBOX = new SimpleInbox(
                Path.of(AppConfigReader.getInstance().getProperty(FOLDER_KEY, DEFAULT_FOLDER)), ZoneId.systemDefault());
    }

    /**
     * @param outcome what the message did: written, marked, added, kept, unchanged or ignored
     * @param file the file it concerns, or null
     */
    public record Outcome(String outcome, String file) { }

    /**
     * @param expired the files that a sweep marked expired, in the order of their names
     * @param comments the comments of the files that the inbox has not published, as messages; the caller
     *                 publishes each and tells {@link #published(Map)}
     */
    public record Swept(List<String> expired, List<Map<String, Object>> comments) { }

    public Path folder() {
        return folder;
    }

    /**
     * @param body a message of the question topic or of the notify topic, as the flow adapter hands it over
     * @param now the time
     * @return what the message did
     * @throws AppException 400 for a message that the inbox cannot write
     * @throws IOException when the folder cannot be read or written
     */
    public Outcome intake(Object body, Instant now) throws AppException, IOException {
        var type = InboxMessage.read(body);
        if (type == null) {
            return new Outcome(IGNORED, null);
        }
        var message = InboxMessage.mapOf(body);
        lock.lock();
        try {
            load();
            return switch (type) {
                case MessageCheck.ANSWER -> answer(message);
                case MessageCheck.COMMENT -> comment(message);
                default -> write(type, message, now);
            };
        } finally {
            lock.unlock();
        }
    }

    /**
     * Marks every open question whose expiry has passed, and reads the comments of every question that is open,
     * or that this inbox closed and has not read to its end. Nobody announces an expiry (section 9.6), and a
     * comment is a line that a person or an agent wrote into a file, so the application calls this on a timer.
     *
     * @param now the time
     * @return the files that were marked, in the order of their names, and the comments to publish
     * @throws IOException when the folder cannot be read or written
     */
    public Swept sweep(Instant now) throws IOException {
        lock.lock();
        try {
            load();
            var ids = new HashSet<>(watched);
            ids.addAll(closed);
            var found = new ArrayList<String>();
            for (var id : ids) {
                if (find(id) != null) {
                    found.add(id);
                }
            }
            found.sort(Comparator.comparing(known::get));
            var marked = new ArrayList<String>();
            var comments = new ArrayList<Map<String, Object>>();
            for (var id : found) {
                look(id, now, marked, comments);
            }
            return new Swept(marked, comments);
        } finally {
            lock.unlock();
        }
    }

    /**
     * A comment that a sweep handed over is published: no later sweep hands it over again. One that the
     * publisher did not take is not told here, and goes to the next sweep.
     *
     * @param comment a comment of {@link Swept#comments()}
     */
    public void published(Map<String, Object> comment) {
        lock.lock();
        try {
            var id = String.valueOf(comment.get(InboxMessage.QUESTION_ID));
            if (watched.contains(id) || closed.contains(id)) {
                published.computeIfAbsent(id, key -> new HashSet<>())
                        .add(String.valueOf(comment.get(InboxMessage.ID)));
            }
        } finally {
            lock.unlock();
        }
    }

    /** A question whose file exists changes nothing; otherwise the message becomes a file. */
    private Outcome write(String type, Map<String, Object> message, Instant now) throws IOException {
        var id = (String) message.get(InboxMessage.ID);
        var existing = find(id);
        if (existing != null) {
            return new Outcome(UNCHANGED, existing);
        }
        Files.createDirectories(folder);
        String name;
        if (MessageCheck.NOTIFICATION.equals(type)) {
            name = freeName(InboxPage.fileBase(message, zone, "-notification"));
            save(name, InboxPage.notification(message, zone));
        } else {
            var answer = kept.remove(id);
            name = freeName(InboxPage.fileBase(message, zone, ""));
            var text = InboxPage.question(message, stateOf(message, answer, now), answer, zone);
            for (var comment : keptFor(id)) {
                text = InboxComment.with(text, InboxComment.line(comment, zone));
            }
            save(name, text);
            remember(id, InboxPage.headerOf(text));
        }
        known.put(id, name);
        return new Outcome(WRITTEN, name);
    }

    /** A question's state as it is written: answered wins over expired, since the engine accepted the answer. */
    private static String stateOf(Map<String, Object> message, Map<String, Object> answer, Instant now) {
        if (answer != null) {
            return InboxPage.ANSWERED;
        }
        var expiry = InboxText.instantOf(message.get(InboxMessage.EXPIRES_AT));
        return expiry.isBefore(now) ? InboxPage.EXPIRED : InboxPage.OPEN;
    }

    /** An answer marks its question's file once, and is kept when the file is not there. */
    private Outcome answer(Map<String, Object> message) throws IOException {
        var id = (String) message.get(InboxMessage.QUESTION_ID);
        var name = find(id);
        if (name == null) {
            if (!kept.containsKey(id)) {
                if (kept.size() >= KEPT_MOST) {
                    kept.remove(kept.keySet().iterator().next());
                }
                kept.put(id, message);
            }
            return new Outcome(KEPT, null);
        }
        var text = read(name);
        var header = text == null ? null : InboxPage.headerOf(text);
        watched.remove(id);
        if (header == null || !id.equals(header.id())
                || !(InboxPage.OPEN.equals(header.state()) || InboxPage.EXPIRED.equals(header.state()))) {
            return new Outcome(UNCHANGED, name);
        }
        save(name, InboxPage.withState(text, header, InboxPage.ANSWERED, InboxPage.answeredLine(message, zone)));
        closed.add(id);
        return new Outcome(MARKED, name);
    }

    /**
     * A comment of another gateway becomes a line of its question's file, once. A comment that this inbox
     * published is in the file already, and one without a file is kept until the question arrives.
     */
    private Outcome comment(Map<String, Object> message) throws IOException {
        var questionId = (String) message.get(InboxMessage.QUESTION_ID);
        var id = (String) message.get(InboxMessage.ID);
        var name = find(questionId);
        if (name == null) {
            if (!keptComments.containsKey(id)) {
                if (keptComments.size() >= KEPT_MOST) {
                    keptComments.remove(keptComments.keySet().iterator().next());
                }
                keptComments.put(id, message);
            }
            return new Outcome(KEPT, null);
        }
        var text = read(name);
        var header = text == null ? null : InboxPage.headerOf(text);
        if (header == null || !InboxPage.QUESTION.equals(header.kind()) || !questionId.equals(header.id())) {
            return new Outcome(UNCHANGED, name);
        }
        var line = InboxComment.line(message, zone);
        if (List.of(text.split("\n", -1)).contains(line)
                || InboxComment.of(text, zone).stream().anyMatch(own -> id.equals(own.get(InboxMessage.ID)))) {
            return new Outcome(UNCHANGED, name);
        }
        save(name, InboxComment.with(text, line));
        return new Outcome(ADDED, name);
    }

    /** The comments that were kept for a question, in the order of their times, and no longer kept. */
    private List<Map<String, Object>> keptFor(String questionId) {
        var waiting = new ArrayList<Map<String, Object>>();
        keptComments.values().removeIf(comment -> {
            boolean mine = questionId.equals(comment.get(InboxMessage.QUESTION_ID));
            if (mine) {
                waiting.add(comment);
            }
            return mine;
        });
        waiting.sort(Comparator
                .comparing((Map<String, Object> comment) -> InboxText.instantOf(comment.get(InboxMessage.TIME)))
                .thenComparing(comment -> (String) comment.get(InboxMessage.ID)));
        return waiting;
    }

    /**
     * One question of a sweep. What the file says now decides, not what is remembered: an open question whose
     * expiry has passed is marked, and the comments of a question that is open, or that this inbox closed, are
     * read. A closed question is read until a sweep finds no comment there that it has not handed over.
     */
    private void look(String id, Instant now, List<String> marked, List<Map<String, Object>> comments)
            throws IOException {
        var name = known.get(id);
        var text = read(name);
        var header = text == null ? null : InboxPage.headerOf(text);
        if (header == null || !InboxPage.QUESTION.equals(header.kind()) || !id.equals(header.id())) {
            forget(id);
            return;
        }
        boolean reads = InboxPage.OPEN.equals(header.state()) || closed.contains(id);
        remember(id, header);
        if (InboxPage.OPEN.equals(header.state()) && header.expiry() != null && header.expiry().isBefore(now)) {
            text = InboxPage.withState(text, header, InboxPage.EXPIRED, null);
            save(name, text);
            watched.remove(id);
            closed.add(id);
            marked.add(name);
        }
        if (!reads) {
            forget(id);
            return;
        }
        var told = published.getOrDefault(id, Set.of());
        var fresh = InboxComment.of(text, zone).stream()
                .filter(comment -> !told.contains(String.valueOf(comment.get(InboxMessage.ID)))).toList();
        comments.addAll(fresh);
        if (fresh.isEmpty() && closed.remove(id)) {
            published.remove(id);
        }
    }

    /** A question that a sweep no longer looks at. */
    private void forget(String id) {
        watched.remove(id);
        closed.remove(id);
        published.remove(id);
    }

    /** An open question is one that a sweep looks at again, for its expiry and for its comments. */
    private void remember(String id, InboxPage.Header header) {
        if (header != null && InboxPage.OPEN.equals(header.state())) {
            watched.add(id);
        } else {
            watched.remove(id);
        }
    }

    /** Where a message's file is, or null: a file that a person moved or deleted is not there. */
    private String find(String id) {
        var name = known.get(id);
        if (name != null && !Files.isRegularFile(folder.resolve(name))) {
            known.remove(id);
            forget(id);
            return null;
        }
        return name;
    }

    /** Reads the folder once: which message each file holds, and which questions are open. */
    private void load() throws IOException {
        if (loaded) {
            return;
        }
        if (!Files.isDirectory(folder)) {
            loaded = true;
            return;
        }
        List<String> names;
        try (var stream = Files.list(folder)) {
            names = stream.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(MARKDOWN)).sorted().toList();
        }
        for (var name : names) {
            var text = read(name);
            var header = text == null ? null : InboxPage.headerOf(text);
            if (header != null && known.putIfAbsent(header.id(), name) == null
                    && InboxPage.QUESTION.equals(header.kind())) {
                remember(header.id(), header);
            }
        }
        loaded = true;
    }

    /** A file's text, or null for one that is not text in UTF-8, which this gateway did not write. */
    private String read(String name) throws IOException {
        try {
            return Files.readString(folder.resolve(name), StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** A name that no file of the folder has: the base, or the base with a counter from 2. */
    private String freeName(String base) {
        var name = base + MARKDOWN;
        for (int counter = 2; Files.exists(folder.resolve(name)); counter++) {
            name = base + "-" + counter + MARKDOWN;
        }
        return name;
    }

    /** Writes a file whole: a reader sees the text before or the text after, never a part of it. */
    private void save(String name, String text) throws IOException {
        var target = folder.resolve(name);
        var draft = folder.resolve("." + name + ".tmp");
        Files.writeString(draft, text, StandardCharsets.UTF_8);
        try {
            Files.move(draft, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
