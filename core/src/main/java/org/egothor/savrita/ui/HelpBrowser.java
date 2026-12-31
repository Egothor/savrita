/*
 * SPDX-License-Identifier: BSD-3-Clause
 *
 * BSD 3-Clause License
 *
 * Copyright (c) 2026, Leo Galambos
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package org.egothor.savrita.ui;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Observation.Cause;

/**
 * Displays application-supplied topics through an exclusively owned rich viewer.
 * All access is on the UI owner thread. The initial page is the contents list.
 * Search is synchronous and literal. Alt+I, Alt+B, Alt+F and Alt+S select
 * contents, back, forward and search. Where applications reserve these shortcuts,
 * use ?, [, ] and / outside the search prompt. The header offers click targets.
 * Closing the browser retires its viewer and subscriptions.
 */
public final class HelpBrowser implements View, Profiled {
    private static final int TOPICS = 256;
    private static final int REGISTRY_LIMIT = 4 * 1024 * 1024;
    private static final int QUERY_LIMIT = 256;
    private static final int TITLE_LIMIT = 128;
    private static final int HISTORY_LIMIT = 64;
    private static final String[] ACTIONS = {"[", "]", "?", "/"};

    /**
     * Immutable application help entry. Only explicit mappings may navigate.
     *
     * @param id stable nonblank ID of at most 128 units without whitespace
     * @param title nonblank single-line display text of at most 128 units
     * @param content bounded rich document
     * @param links up to 256 link targets mapped to topic IDs, copied on construction
     */
    public record Topic(String id, String title, RichText content, Map<String, String> links) {
        /**
         * Validates safe labels, identifiers and mapping size. Missing destinations
         * are permitted and reported when activated.
         *
         * @throws IllegalArgumentException for invalid text, IDs or excess mappings
         * @throws NullPointerException for null components, keys or values
         */
        public Topic {
            identifier(id, TITLE_LIMIT);
            RichText.validate(Objects.requireNonNull(title));
            if (title.length() > TITLE_LIMIT || title.isBlank()
                    || title.indexOf('\n') >= 0 || title.indexOf('\t') >= 0 || links.size() > TOPICS) {
                throw new IllegalArgumentException("Invalid help title or link count");
            }
            Objects.requireNonNull(content);
            links = Map.copyOf(links);
            links.forEach((key, value) -> {
                identifier(key, QUERY_LIMIT);
                identifier(value, TITLE_LIMIT);
            });
        }

        private int units() {
            int length = id.length() + title.length() + content.units();
            for (Map.Entry<String, String> entry : links.entrySet()) {
                length += entry.getKey().length() + entry.getValue().length();
            }
            return length;
        }
    }

    /**
     * Small immutable navigation snapshot. String identities and query content
     * remain accessible only through application-controlled content APIs.
     *
     * @param generation registry revision, starting at one
     * @param topic zero-based registry index or -1 on generated pages
     * @param results number of displayed search results or -1 outside results
     * @param back available backward steps
     * @param forward available forward steps
     * @param editing whether the search prompt is active
     * @param units prompt size in UTF-16 units, zero outside editing
     */
    public record State(long generation, int topic, int results, int back, int forward,
                        boolean editing, int units) {}

    /**
     * Identifies the operation producing a help transition.
     */
    public enum Kind {
        /**
         * Registry replacement.
         */
        REGISTRY,
        /**
         * Contents or topic request.
         */
        PAGE,
        /**
         * Explicit link activation.
         */
        LINK,
        /**
         * Context command resolution.
         */
        CONTEXT,
        /**
         * Movement through history.
         */
        HISTORY,
        /**
         * Prompt editing or registry search.
         */
        QUERY
    }

    /**
     * Disposition of a help request.
     */
    public enum Result {
        /**
         * A new registry or page was adopted.
         */
        COMMITTED,
        /**
         * The requested page is already current.
         */
        UNCHANGED,
        /**
         * No such topic exists.
         */
        MISSING,
        /**
         * A mapped destination is absent.
         */
        BROKEN,
        /**
         * The target has no internal mapping.
         */
        UNMAPPED,
        /**
         * Context resolution selected the application fallback.
         */
        FALLBACK,
        /**
         * The context resolver failed.
         */
        FAILED,
        /**
         * A newer operation superseded this request.
         */
        STALE,
        /**
         * The requested history direction is exhausted.
         */
        EMPTY,
        /**
         * A prompt or a search began.
         */
        STARTED,
        /**
         * The user changed the pending query.
         */
        EDITED,
        /**
         * The pending query was abandoned.
         */
        CANCELLED,
        /**
         * The query matched one or more topics.
         */
        MATCH,
        /**
         * No topic matched.
         */
        MISS,
        /**
         * A query or replacement exceeded a constraint.
         */
        REJECTED
    }

    /**
     * Redacted help transition. Snapshots reflect the actual state before and
     * after the operation, including changes to history and query availability.
     *
     * @param source browser owner
     * @param target attachment or null before attachment
     * @param cause origin of the operation
     * @param kind operation category
     * @param result disposition
     * @param link activated logical offset or -1
     * @param before prior snapshot
     * @param after committed snapshot
     */
    public record Change(HelpBrowser source, Observation.Target target, Cause cause, Kind kind,
                         Result result, int link, State before, State after) {}

    private record Page(String id, String query, int results) {
        static Page index() {
            return new Page(null, null, -1);
        }

        static Page topic(String id) {
            return new Page(id, null, -1);
        }
    }

    private record Visit(Page page, DocumentSurface.State navigation, int link) {}

    final RichTextViewer viewer;
    private final ControlEvents events;
    private final int limit;
    private final ArrayDeque<Visit> back = new ArrayDeque<>();
    private final ArrayDeque<Visit> forward = new ArrayDeque<>();
    private Delivery.Signal<Change> changes;
    private Map<String, Topic> registry;
    private Page page = Page.index();
    private Messages renderedMessages;
    private long generation = 1;
    private long revision;
    private String prompt;
    private String notice = "";
    private int header;
    private Runnable redraw = () -> {};

    /**
     * Creates a browser with 32 retained history entries.
     *
     * @param viewer fresh, unattached viewer reserved for this browser
     * @param topics ordered registry of at most 256 topics and 4 Mi UTF-16 units
     * @throws IllegalArgumentException for an invalid registry
     * @throws NullPointerException for null arguments or topics
     */
    public HelpBrowser(RichTextViewer viewer, List<Topic> topics) {
        this(viewer, topics, 32);
    }

    /**
     * Creates a browser with a bounded total of past and future entries.
     * The browser controls source replacement and link routing. Retain the
     * viewer only for navigation, observations and presentation settings.
     *
     * @param viewer fresh, unattached viewer reserved for this browser
     * @param topics ordered registry of at most 256 topics and 4 Mi UTF-16 units
     * @param history permitted retained entries from 1 through 64
     * @throws IllegalArgumentException for an invalid registry or history limit
     * @throws NullPointerException for null arguments or topics
     * @throws IllegalStateException if the viewer is retired or already attached
     */
    public HelpBrowser(RichTextViewer viewer, List<Topic> topics, int history) {
        if (history < 1 || history > HISTORY_LIMIT) {
            throw new IllegalArgumentException("Invalid help history limit");
        }
        registry = checked(topics);
        limit = history;
        this.viewer = Objects.requireNonNull(viewer);
        events = viewer.events;
        live();
        if (events.target() != null) {
            throw new IllegalStateException("Viewer already attached");
        }
        viewer.route(this::link);
        viewer.statusLine(false);
        render();
    }

    private static void identifier(String value, int limit) {
        RichText.validate(Objects.requireNonNull(value));
        if (value.length() > limit || value.isBlank() || value.codePoints()
                .anyMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp))) {
            throw new IllegalArgumentException("Invalid help identifier");
        }
    }

    private static Map<String, Topic> checked(List<Topic> topics) {
        if (topics.size() > TOPICS) {
            throw new IllegalArgumentException("Too many help topics");
        }
        Map<String, Topic> entries = new LinkedHashMap<>();
        int remaining = REGISTRY_LIMIT;
        for (Topic topic : List.copyOf(topics)) {
            remaining -= topic.units();
            if (remaining < 0 || entries.putIfAbsent(topic.id(), topic) != null) {
                throw new IllegalArgumentException("Invalid help registry");
            }
        }
        return entries;
    }

    private void live() {
        events.delivery().check();
        if (viewer.closed()) {
            throw new IllegalStateException("Help browser retired");
        }
    }

    /**
     * Reads current history, registry and search state.
     *
     * @return bounded immutable snapshot
     * @throws IllegalStateException after retirement or on another thread
     */
    public State state() {
        live();
        int slot = -1;
        if (page.id() != null) {
            slot = 0;
            for (String id : registry.keySet()) {
                if (id.equals(page.id())) {
                    break;
                }
                slot++;
            }
        }
        return new State(generation, slot, page.results(), back.size(), forward.size(),
                prompt != null, prompt == null ? 0 : prompt.length());
    }

    /**
     * Reads the current topic ID for explicit application use.
     *
     * @return topic ID or null on contents and search pages
     * @throws IllegalStateException after retirement or on another thread
     */
    public String current() {
        live();
        return page.id();
    }

    /**
     * Observes immutable redacted transitions without replay or content demand.
     * Removal applies to future snapshots. Nested operations follow the current
     * delivery in FIFO order. Closing the browser retires the subscription.
     *
     * @param listener owner-thread consumer
     * @return removable subscription
     * @throws IllegalStateException after retirement or on another thread
     * @throws NullPointerException for a null consumer
     */
    public Observation.Subscription observe(Consumer<Change> listener) {
        live();
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    private State before() {
        return changes != null && changes.active() ? state() : null;
    }

    private void emit(Kind kind, Result result, State old, int link) {
        revision++;
        if (old != null) {
            changes.emit(new Change(this, events.target(), events.cause(), kind, result, link, old, state()));
        }
    }

    private Cause begin(Cause cause) {
        live();
        return events.begin(cause);
    }

    private void render() {
        renderedMessages = events.messages;
        if (page.id() != null) {
            viewer.source(registry.get(page.id()).content());
            return;
        }
        String query = page.query();
        RichText.Builder body = RichText.builder().heading(1, query == null ? events.messages.text("help.contents") : events.messages.text("help.search"));
        int count = 0;
        for (Topic topic : registry.values()) {
            if (query == null || topic.title().contains(query) || topic.content().text().contains(query)) {
                body.paragraph("").link(topic.title(), topic.id());
                count++;
            }
        }
        if (count == 0) {
            body.paragraph(query == null ? events.messages.text("help.empty") : events.messages.text("help.none"));
        }
        if (query != null) {
            page = new Page(null, query, count);
        }
        viewer.source(body.build());
    }

    /**
     * Atomically replaces the whole registry. The current topic is refreshed
     * if still present, otherwise contents is shown. Pending queries and both
     * history directions are cleared so old pages cannot be restored.
     *
     * @param topics ordered replacement registry
     * @throws IllegalArgumentException for duplicates or exceeded limits
     * @throws NullPointerException for null input or topics
     * @throws IllegalStateException after retirement or on another thread
     */
    public void replace(List<Topic> topics) {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            State old = before();
            Map<String, Topic> replacement;
            try {
                replacement = checked(topics);
            } catch (IllegalArgumentException | NullPointerException failure) {
                emit(Kind.REGISTRY, Result.REJECTED, old, -1);
                throw failure;
            }
            cancelQuery();
            old = before();
            generation++;
            registry = replacement;
            back.clear();
            forward.clear();
            if (page.id() == null || !registry.containsKey(page.id())) {
                page = Page.index();
            }
            notice = "";
            render();
            emit(Kind.REGISTRY, Result.COMMITTED, old, -1);
            redraw.run();
        } finally {
            events.end(prior);
        }
    }

    private Visit visit() {
        return new Visit(page, viewer.navigation(), viewer.focusedLink());
    }

    private Result navigate(Page next) {
        notice = "";
        if (page.equals(next)) {
            return Result.UNCHANGED;
        }
        if (back.size() == limit) {
            back.removeFirst();
        }
        back.addLast(visit());
        forward.clear();
        page = next;
        render();
        return Result.COMMITTED;
    }

    private boolean go(String id, Kind kind, int link) {
        cancelQuery();
        State old = before();
        Result result;
        if (id == null && kind == Kind.LINK) {
            result = Result.UNMAPPED;
            notice = events.messages.text("help.external");
        } else if (id != null && !registry.containsKey(id)) {
            result = kind == Kind.LINK ? Result.BROKEN : Result.MISSING;
            notice = kind == Kind.LINK ? events.messages.text("help.broken") : events.messages.text("help.unknown");
        } else {
            result = navigate(id == null ? Page.index() : Page.topic(id));
        }
        emit(kind, result, old, link);
        redraw.run();
        return result == Result.COMMITTED || result == Result.UNCHANGED;
    }

    /**
     * Opens a registered topic and records the previous page when it changes.
     *
     * @param id requested topic identity
     * @return true for an existing topic, false for a missing ID
     * @throws NullPointerException for null ID
     * @throws IllegalStateException after retirement or on another thread
     */
    public boolean open(String id) {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            return go(Objects.requireNonNull(id), Kind.PAGE, -1);
        } finally {
            events.end(prior);
        }
    }

    /**
     * Shows the ordered contents and cancels any pending query.
     *
     * @throws IllegalStateException after retirement or on another thread
     */
    public void contents() {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            go(null, Kind.PAGE, -1);
        } finally {
            events.end(prior);
        }
    }

    private void link(RichText.Span span) {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            String id = page.id() == null ? span.target() : registry.get(page.id()).links().get(span.target());
            go(id, Kind.LINK, span.start());
        } finally {
            events.end(prior);
        }
    }

    private boolean travel(ArrayDeque<Visit> from, ArrayDeque<Visit> to) {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            cancelQuery();
            State old = before();
            if (from.isEmpty()) {
                emit(Kind.HISTORY, Result.EMPTY, old, -1);
                return false;
            }
            to.addLast(visit());
            Visit saved = from.removeLast();
            page = saved.page();
            notice = "";
            render();
            viewer.restore(saved.navigation(), saved.link());
            emit(Kind.HISTORY, Result.COMMITTED, old, -1);
            redraw.run();
            return true;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Restores the preceding page, selection, viewport and link focus.
     *
     * @return true if history moved
     * @throws IllegalStateException after retirement or on another thread
     */
    public boolean back() {
        return travel(back, forward);
    }

    /**
     * Restores the next page, selection, viewport and link focus.
     *
     * @return true if history moved
     * @throws IllegalStateException after retirement or on another thread
     */
    public boolean forward() {
        return travel(forward, back);
    }

    private void cancelQuery() {
        if (prompt != null) {
            State old = before();
            prompt = null;
            notice = "";
            emit(Kind.QUERY, Result.CANCELLED, old, -1);
            redraw.run();
        }
    }

    /**
     * Opens a search prompt. Text appends to the query, Backspace removes
     * the last cluster, Enter submits and Escape cancels the prompt.
     *
     * @throws IllegalStateException after retirement or on another thread
     */
    public void beginSearch() {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            if (prompt == null) {
                State old = before();
                prompt = "";
                notice = "";
                emit(Kind.QUERY, Result.STARTED, old, -1);
                redraw.run();
            }
        } finally {
            events.end(prior);
        }
    }

    /**
     * Cancels the pending prompt without changing pages or history.
     *
     * @throws IllegalStateException after retirement or on another thread
     */
    public void cancelSearch() {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            cancelQuery();
        } finally {
            events.end(prior);
        }
    }

    private static boolean valid(String query) {
        if (query.isEmpty() || query.length() > QUERY_LIMIT || query.indexOf('\n') >= 0) {
            return false;
        }
        try {
            RichText.validate(query);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /**
     * Searches titles and readable topic text using case-sensitive literal
     * matching. The results page lists each matching topic once in registry
     * order. A valid query with no matches opens an empty results page.
     *
     * @param query nonempty safe single-line text up to 256 UTF-16 units
     * @return true for at least one match, false for invalid input or no match
     * @throws NullPointerException for a null query
     * @throws IllegalStateException after retirement or on another thread
     */
    public boolean search(String query) {
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            State old = before();
            if (!valid(query)) {
                notice = events.messages.text("help.invalid");
                emit(Kind.QUERY, Result.REJECTED, old, -1);
                redraw.run();
                return false;
            }
            prompt = null;
            emit(Kind.QUERY, Result.STARTED, old, -1);
            old = before();
            if (!query.equals(page.query())) {
                navigate(new Page(null, query, 0));
            }
            notice = "";
            boolean matched = page.results() > 0;
            emit(Kind.QUERY, matched ? Result.MATCH : Result.MISS, old, -1);
            redraw.run();
            return matched;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Creates an opt-in command for an existing F1 status action or shortcut.
     * The resolver runs once per invocation. A known topic selects that page
     * before invoking show. A missing or null ID or failed resolver invokes
     * fallback. Reentrant browser operations supersede stale resolutions.
     *
     * @param context returns the applicable ID or null for fallback
     * @param show application action to expose the selected topic
     * @param fallback existing application help action
     * @return help command disabled after retirement
     * @throws NullPointerException for null callbacks
     * @throws IllegalStateException after retirement or on another thread
     */
    public Command help(Supplier<String> context, Runnable show, Runnable fallback) {
        live();
        Objects.requireNonNull(context);
        Objects.requireNonNull(show);
        Objects.requireNonNull(fallback);
        return new Command("help", events.messages.text("help.title"), () -> !viewer.closed(), () -> resolve(context, show, fallback));
    }

    private void resolve(Supplier<String> context, Runnable show, Runnable fallback) {
        // The application may attach or retire the viewer during the callback.
        Delivery owner = events.delivery();
        Cause prior = begin(Cause.PROGRAMMATIC);
        try {
            long request = revision;
            String id = null;
            Result result = Result.FALLBACK;
            try {
                id = context.get();
            } catch (RuntimeException failure) {
                result = Result.FAILED;
            }
            if (viewer.closed()) {
                return;
            }
            State old = before();
            if (request != revision) {
                emit(Kind.CONTEXT, Result.STALE, old, -1);
            } else if (id != null && registry.containsKey(id)) {
                go(id, Kind.PAGE, -1);
                emit(Kind.CONTEXT, Result.COMMITTED, old, -1);
                show.run();
            } else {
                emit(Kind.CONTEXT, result, old, -1);
                fallback.run();
            }
        } finally {
            owner.end(prior);
        }
    }

    @Override public void attached(Runnable invalidate) {
        live();
        redraw = Objects.requireNonNull(invalidate);
        viewer.attached(invalidate);
    }

    @Override public void asciiLayout(boolean ascii) {
        viewer.asciiLayout(ascii);
    }

    @Override public void update(Rect box) {
        if (page.id() == null && renderedMessages != events.messages) {
            render();
        }
        header = box.height() > 1 || box.height() == 1 && (prompt != null || !notice.isEmpty()) ? 1 : 0;
        viewer.update(box.below(header));
    }

    private String caption() {
        if (!notice.isEmpty()) {
            return notice;
        }
        if (page.query() != null) {
            return events.messages.format("help.matches", page.results());
        }
        return page.id() == null ? events.messages.text("help.contents") : registry.get(page.id()).title();
    }

    @Override public void paint(Canvas canvas) {
        if (header != 0) {
            String actions = (back.isEmpty() ? "[-]" : "[<]") + (forward.isEmpty() ? "[-]" : "[>]");
            String text = prompt == null ? actions + "[I][?] " + caption()
                    : (notice.isEmpty() ? events.messages.text("help.find") + " " : notice + " ") + prompt;
            canvas.strip(0, 0, canvas.plotWidth(), "displayLabel", "").text(0, text);
        }
        viewer.paint(canvas.below(header));
    }

    private boolean shortcut(String key) {
        switch (key) {
            case "[" -> back();
            case "]" -> forward();
            case "?" -> contents();
            case "/" -> beginSearch();
            default -> {
                return false;
            }
        }
        return true;
    }

    private static String shorter(String value) {
        int start = 0;
        java.util.regex.Matcher clusters = Cells.clusters(value);
        while (clusters.find()) {
            start = clusters.start();
        }
        return value.substring(0, start);
    }

    private boolean edit(Input input) {
        switch (input.key()) {
            case ENTER -> search(prompt);
            case ESCAPE -> cancelSearch();
            case TEXT, PASTE_TEXT, BACKSPACE -> {
                State old = before();
                String next = input.key() == Key.BACKSPACE ? shorter(prompt) : prompt + input.text();
                if (prompt.equals(next)) {
                    return true;
                }
                if (next.isEmpty() || valid(next)) {
                    prompt = next;
                    notice = "";
                    emit(Kind.QUERY, Result.EDITED, old, -1);
                } else {
                    notice = events.messages.text("help.invalid");
                    emit(Kind.QUERY, Result.REJECTED, old, -1);
                }
                redraw.run();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        Cause prior = begin(Cause.KEYBOARD);
        try {
            if (input.key() == Key.MNEMONIC) {
                int action = "bfis".indexOf(input.text());
                if (action >= 0) {
                    return shortcut(ACTIONS[action]);
                }
            }
            if (prompt == null && input.key() == Key.TEXT && shortcut(input.text())) {
                return true;
            }
            return prompt == null ? viewer.handle(input) : edit(input);
        } finally {
            events.end(prior);
        }
    }

    @Override public boolean hit(int row, int column) {
        Cause prior = begin(Cause.POINTER);
        try {
            if (row < header) {
                return prompt == null && column >= 0 && column < 12 && shortcut(ACTIONS[column / 3]);
            }
            cancelQuery();
            return viewer.hit(row - header, column);
        } finally {
            events.end(prior);
        }
    }

    @Override public boolean press(int row, int column) {
        Cause prior = begin(Cause.POINTER);
        try {
            if (row < header) {
                hit(row, column);
                return false;
            }
            cancelQuery();
            return viewer.press(row - header, column);
        } finally {
            events.end(prior);
        }
    }

    @Override public void drag(int row, int column) {
        viewer.drag(row - header, column);
    }

    @Override public void release(int row, int column) {
        if (row < header) {
            viewer.cancelPress();
        } else {
            viewer.release(row - header, column);
        }
    }

    @Override public void cancelPress() {
        viewer.cancelPress();
    }

    @Override public void blur() {
        viewer.blur();
        if (!viewer.closed()) {
            cancelSearch();
        }
    }

    @Override public boolean scroll(int direction) {
        return viewer.scroll(direction);
    }

    @Override public void close() {
        events.delivery().check();
        if (!viewer.closed()) {
            prompt = null;
            page = Page.index();
            back.clear();
            forward.clear();
            registry = Map.of();
            redraw = () -> {};
            viewer.close();
        }
    }
}
