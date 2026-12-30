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

import java.util.Arrays;
import java.util.function.Consumer;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Observation.Cause;
import org.egothor.savrita.ui.RichText.Kind;
import org.egothor.savrita.ui.RichText.Span;

/**
 * Read-only, owner-thread document view. The immutable logical text remains
 * independent of cell widths. Use the inherited navigation, presentation,
 * search and session clipboard contracts. N and P traverse links, Enter
 * activates the link at the caret and a click activates a visible label.
 * Closing retires the view and releases the current source and callbacks.
 */
public final class RichTextViewer extends DocumentSurface {
    /**
     * Identifies committed changes and attempted operations.
     */
    public enum Action {
        /**
         * A structured document replaced the previous source.
         */
        SOURCE,
        /**
         * Markdown was parsed and adopted.
         */
        MARKDOWN,
        /**
         * Markdown failed validation and the previous source remains.
         */
        REJECTED,
        /**
         * The link under the caret changed.
         */
        FOCUS,
        /**
         * A single application or browser action was invoked.
         */
        ACTIVATED,
        /**
         * The link is absent or has no handler.
         */
        UNSUPPORTED,
        /**
         * The handler threw a runtime exception.
         */
        FAILED
    }

    /**
     * Describes a rich operation without exposing link targets or text.
     *
     * @param source owning view
     * @param target attachment or null before attachment
     * @param cause origin of the operation
     * @param action operation disposition
     * @param revision current source generation
     * @param before previous link offset or -1
     * @param after current link offset or -1
     */
    public record Change(RichTextViewer source, Observation.Target target, Cause cause,
                         Action action, long revision, int before, int after) {}

    private RichText document;
    private int[] starts;
    private long revision;
    private int focus = -1;
    private int pressed = -1;
    private Consumer<Span> action;
    private Consumer<Span> route;
    private Delivery.Signal<Change> changes;

    /**
     * Creates a wrapping viewer without a line-number gutter.
     *
     * @param source immutable document
     */
    public RichTextViewer(RichText source) {
        wrap = true;
        numbers = false;
        adopt(source, Action.SOURCE);
    }

    /**
     * Returns the current immutable source for explicit application use.
     *
     * @return current document or null after retirement
     */
    public RichText source() {
        events.delivery().check();
        return document;
    }

    /**
     * Replaces the source, resets navigation and advances the revision.
     *
     * @param source immutable document
     * @throws IllegalStateException after retirement
     */
    public void source(RichText source) {
        adopt(source, Action.SOURCE);
    }

    /**
     * Parses a bounded snapshot synchronously. Invalid input leaves the
     * previous document, selection and viewport intact.
     *
     * @param text Markdown source
     * @return whether the document was adopted
     * @throws IllegalStateException after retirement
     */
    public boolean markdown(String text) {
        checkLive();
        RichText parsed;
        try {
            parsed = Markdown.parse(text);
        } catch (IllegalArgumentException invalid) {
            report(Action.REJECTED, focus);
            return false;
        }
        adopt(parsed, Action.MARKDOWN);
        return true;
    }

    private void checkLive() {
        events.delivery().check();
        if (closed()) {
            throw new IllegalStateException("Rich viewer retired");
        }
    }

    private void adopt(RichText source, Action kind) {
        checkLive();
        String text = source.text();
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        int[] offsets = new int[count];
        for (int i = 1; i < count; i++) {
            offsets[i] = text.indexOf('\n', offsets[i - 1]) + 1;
        }
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            document = source;
            starts = offsets;
            revision++;
            pressed = -1;
            viewport(0, 0, 0);
            anchorRow = anchorColumn = row = column = 0;
            extend(false);
            int old = focus;
            focus = linkId(0);
            report(kind, old);
            notifyChange("source", "ready", revision, 0);
            changed();
        } finally {
            events.end(prior);
        }
    }

    /**
     * Observes rich source and link operations without replay. Inherited
     * observers report navigation, search and presentation separately.
     *
     * @param listener consumer of immutable transitions
     * @return scoped removal handle
     * @throws IllegalStateException after retirement
     */
    public Observation.Subscription observeRich(Consumer<Change> listener) {
        checkLive();
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    private void report(Action kind, int before) {
        if (changes != null && changes.active()) {
            changes.emit(new Change(this, events.target(), events.cause(), kind, revision, before, focus));
        }
    }

    /**
     * Registers the single application action for explicit link activation.
     * An owning HelpBrowser handles its own links exclusively.
     *
     * @param listener callback receiving the semantic span, null to clear
     * @throws IllegalStateException after retirement
     */
    public void onLink(Consumer<Span> listener) {
        checkLive();
        action = listener;
    }

    void route(Consumer<Span> listener) {
        checkLive();
        if (route != null) {
            throw new IllegalStateException("Viewer already reserved");
        }
        route = listener;
    }

    int focusedLink() {
        return focus;
    }

    private int linkId(int offset) {
        Span span = offset < 0 ? null : document.linkAt(offset);
        return span == null ? -1 : span.start();
    }

    @Override void changed() {
        int old = focus;
        focus = linkId(absolute(row, column));
        if (old != focus) {
            report(Action.FOCUS, old);
        }
        super.changed();
    }

    /**
     * Moves to the next or preceding link, stopping at document boundaries.
     *
     * @param direction positive for next, negative for previous
     * @return whether a link was reached
     */
    public boolean focusLink(int direction) {
        checkLive();
        int current = focus < 0 ? absolute(row, column) : focus;
        Span choice = null;
        for (Span span : document.spans()) {
            if (span.kind() == Kind.LINK) {
                if (direction > 0 && span.start() > current) {
                    choice = span;
                    break;
                }
                if (direction < 0 && span.start() < current) {
                    choice = span;
                }
            }
        }
        if (choice == null) {
            return false;
        }
        selectOffsets(choice.start(), choice.start());
        return true;
    }

    /**
     * Invokes the current handler once. No target is dereferenced by the viewer.
     *
     * @return whether the handler completed normally
     */
    public boolean activate() {
        checkLive();
        Consumer<Span> handler = route == null ? action : route;
        if (focus < 0 || handler == null) {
            report(Action.UNSUPPORTED, focus);
            return false;
        }
        Span link = document.linkAt(focus);
        long version = revision;
        Observation.Target target = events.target();
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            Action result = Action.ACTIVATED;
            try {
                handler.accept(link);
            } catch (RuntimeException failure) {
                result = Action.FAILED;
            }
            if (!closed() && changes != null && changes.active()) {
                changes.emit(new Change(this, target, events.cause(), result,
                        version, link.start(), link.start()));
            }
            return result == Action.ACTIVATED;
        } finally {
            owner.end(prior);
        }
    }

    @Override boolean edit(Input input) {
        if (input.key() == Key.ENTER && focus >= 0) {
            activate();
            return true;
        }
        if (input.key() == Key.TEXT && ("n".equals(input.text()) || "p".equals(input.text()))) {
            focusLink("n".equals(input.text()) ? 1 : -1);
            return true;
        }
        return false;
    }

    boolean click(int y, int x) {
        if (closed()) {
            return false;
        }
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.POINTER);
        try {
            int id = linkId(hitOffset(y, x));
            boolean handled = pointer(y, x, false);
            if (handled && id >= 0 && id == focus) {
                activate();
            }
            return handled;
        } finally {
            owner.end(prior);
        }
    }

    void pressed(int y, int x) {
        pressed = closed() ? -1 : linkId(hitOffset(y, x));
    }

    void released(int y, int x) {
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.POINTER);
        try {
            int id = linkId(hitOffset(y, x));
            boolean activate = pressed >= 0 && id == pressed && !hasSelection();
            pressed = -1;
            if (pointer(y, x, true) && activate && focus == id && !hasSelection()) {
                activate();
            }
        } finally {
            owner.end(prior);
        }
    }

    private static boolean styled(int mask, Kind kind) {
        return (mask & 1 << kind.ordinal()) != 0;
    }

    void drawGlyph(Canvas canvas, int y, int x, int size, int line, int offset, String glyph) {
        int index = absolute(line, offset);
        int mask = document.styleAt(index);
        boolean link = styled(mask, Kind.LINK);
        int flags = styled(mask, Kind.HEADING) || styled(mask, Kind.STRONG) || link ? 1 : 0;
        if (styled(mask, Kind.EMPHASIS) || styled(mask, Kind.CODE) || styled(mask, Kind.FENCE)
                || styled(mask, Kind.QUOTE)) {
            flags |= 8;
        }
        if (link && linkId(index) == focus) {
            flags |= 4;
        }
        canvas.richCell(y, x, size, glyph, flags, link);
    }

    @Override int lines() {
        return starts.length;
    }

    @Override String line(int index) {
        int end = index + 1 == starts.length ? document.text().length() : starts[index + 1] - 1;
        return document.text().substring(starts[index], end);
    }

    int absolute(int index, int offset) {
        return starts[index] + offset;
    }

    private int lineAt(int offset) {
        int index = Arrays.binarySearch(starts, offset);
        return index < 0 ? -index - 2 : index;
    }

    private void selectOffsets(int start, int end) {
        int first = lineAt(start);
        int last = lineAt(end);
        select(first, start - starts[first], last, end - starts[last]);
    }

    void restore(State state, int link) {
        Position a = state.anchor();
        Position b = state.caret();
        viewport((int) state.first(), state.segment(), state.left());
        select((int) a.row(), a.column(), (int) b.row(), b.column());
    }

    @Override public void jump(long line) {
        checkLive();
        int index = Math.clamp(line, 0, lines() - 1);
        select(index, 0, index, 0);
    }

    @Override public boolean search(String query, boolean backwards) {
        checkLive();
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            if (query == null || !DocumentEditor.query(query)) {
                notifyChange("search", "rejected", revision, 0);
                return false;
            }
            notifyChange("search", "started", revision, 0);
            int a = absolute(anchorRow, anchorColumn);
            int b = absolute(row, column);
            int start = backwards ? Math.min(a, b) : Math.max(a, b);
            String text = document.text();
            int found = DocumentEditor.match(text, query, start, backwards, DocumentEditor.boundaries(text));
            if (found < 0) {
                notifyChange("search", "missing", revision, 0);
                return false;
            }
            selectOffsets(found, found + query.length());
            notifyChange("search", "match", revision, found);
            return true;
        } finally {
            events.end(prior);
        }
    }

    @Override long firstLine() { return 0; }
    @Override boolean complete(int index) { return true; }
    @Override void moved(int direction) {}
    @Override void navigated() {}
    @Override String status() { return events.messages.text(focus < 0 ? "editor.rich" : "editor.link"); }
    @Override String encoding() { return events.messages.text("editor.text"); }
    @Override long generation() { return revision; }

    @Override void dispose() {
        document = null;
        starts = new int[0];
        action = null;
        route = null;
        focus = pressed = -1;
    }
}
