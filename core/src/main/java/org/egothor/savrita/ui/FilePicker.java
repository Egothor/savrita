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

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Observation.Cause;

/**
 * Browses application-supplied directory listings using an owner-thread {@link Resources} controller.
 * Activating a directory requests its listing. Activating a file passes its
 * opaque key and display name to the application callback. The picker retains
 * the last successfully accepted identity within the original authorization scope.
 */
public class FilePicker implements View {
    /**
     * One entry in a directory listing.
     *
     * @param name nonblank display name of at most 128 UTF-16 units
     * @param key nonblank application-owned identity of at most 128 UTF-16 units
     * @param directory true to navigate on activation
     */
    public record Entry(String name, String key, boolean directory) {
        /**
         * Creates an entry with a display caption and an opaque application key.
         *
         * @param name nonblank display name of at most 128 UTF-16 units
         * @param key nonblank application key of at most 128 UTF-16 units
         * @param directory true to browse the entry instead of selecting a file
         * @throws IllegalArgumentException for a blank or overlong name or key
         * @throws NullPointerException for a null name or key
         */
        public Entry {
            Controls.caption(name);
            Controls.caption(key);
        }
    }

    /**
     * Describes the listing last adopted on the owner thread. A visible stale result cannot be activated
     * while a new generation is pending.
     */
    public enum Status {
        /**
         * No accessible listing. There is no current directory result to activate.
         */
        IDLE,
        /**
         * Waiting for the current request. The current generation has yet to supply its result.
         */
        LOADING,
        /**
         * A nonempty listing is available. Navigation and file activation use the adopted entries.
         */
        READY,
        /**
         * A successful listing contains no entries. An authorized parent can still be available for
         * navigation.
         */
        EMPTY,
        /**
         * A prior result is visible but cannot be activated. The previous generation cannot supply a
         * selection.
         */
        STALE,
        /**
         * The directory service failed. The failure belongs to the current request.
         */
        FAILED,
        /**
         * The service exceeded the listing bound. The oversized result is not adopted as a partial listing.
         */
        TOO_MANY,
        /**
         * The read was cancelled. The cancelled read cannot supply a new selection.
         */
        CANCELLED
    }

    /**
     * Distinguishes request admission, listing changes and the outcome of file acceptance. Navigation to
     * the parent directory is a request rather than a file selection.
     */
    public enum Kind {
        /**
         * A directory request was admitted. The requested directory may differ from the last adopted
         * directory.
         */
        REQUESTED,
        /**
         * The current directory resolved successfully, including an empty listing. The current generation
         * supplied the listing.
         */
        RESOLVED,
        /**
         * The current request failed or exceeded the entry limit. The failure belongs to the current
         * request.
         */
        FAILED,
        /**
         * The listing status changed. The status describes the resulting lifecycle state.
         */
        LISTING,
        /**
         * The active entry identity changed. Navigation alone does not accept a file.
         */
        HIGHLIGHT,
        /**
         * The file callback returned successfully. The notification follows the application callback.
         */
        SELECTED,
        /**
         * The file callback threw and its exception propagated. The attempted selection did not complete
         * successfully.
         */
        ACCEPT_FAILED
    }

    /**
     * Bounded picker state. Keys are opaque application identities, never derived filesystem paths.
     *
     * @param directory directory key or null outside the original scope
     * @param generation listing request generation
     * @param status last adopted listing state
     * @param highlighted active entry key or null
     * @param committed last accepted file key or null
     * @param committedDirectory directory of the accepted file or null
     */
    public record State(String directory, long generation, Status status, String highlighted,
                        String committed, String committedDirectory) {}

    /**
     * One owner-thread transition, without display names, listing data or failure messages.
     *
     * @param source owning picker
     * @param target node attachment or null when standalone
     * @param kind semantic milestone
     * @param before prior state
     * @param after resulting state
     * @param cause origin
     */
    public record Change(FilePicker source, Observation.Target target, Kind kind,
                         State before, State after, Cause cause) {}

    private record Directory(String key, String caption) {}

    final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Change> changes;
    private final Resources.Read<String, List<Entry>> listing;
    private final Source<String, List<Entry>> source;
    private final Consumer<Entry> accept;
    private final java.util.ArrayDeque<Directory> parents = new java.util.ArrayDeque<>();
    private Directory directory;
    private Status status = Status.IDLE;
    private String committed;
    private String committedDirectory;
    private boolean closed;
    private int index;
    private int top;
    private int rows;
    private final long epoch;
    private final Resources resources;

    /**
     * Opens a bounded listing. The source supplies immutable lists of up to 256 entries.
     *
     * @param resources session controller
     * @param root nonblank directory key of at most 128 UTF-16 units
     * @param source worker-side listing adapter
     * @param accept invoked on the UI thread for a selected file
     * @throws IllegalArgumentException for a blank or overlong directory key
     * @throws NullPointerException for a null controller, directory key, source or callback
     */
    public FilePicker(Resources resources, String root, Source<String, List<Entry>> source, Consumer<Entry> accept) {
        this(resources, root, "Home", source, accept);
    }

    /**
     * Opens a listing with a public caption distinct from the opaque directory key.
     *
     * @param resources session controller
     * @param root application-owned directory identity
     * @param caption nonblank display name of at most 128 UTF-16 units
     * @param source worker-side listing adapter
     * @param accept UI-thread callback for files only
     * @throws IllegalArgumentException for an invalid identity or caption
     * @throws NullPointerException for a null argument
     */
    public FilePicker(Resources resources, String root, String caption, Source<String, List<Entry>> source,
                      Consumer<Entry> accept) {
        this.resources = resources;
        this.source = Objects.requireNonNull(source);
        this.accept = Objects.requireNonNull(accept);
        directory = new Directory(Controls.caption(root), Controls.caption(caption));
        epoch = resources.epoch();
        listing = resources.resource();
        load(directory);
    }

    /**
     * Observes requests, outcomes, highlights and file acceptance on the UI thread.
     * There is no replay. Duplicate registrations are idempotent and detach or close retires them.
     *
     * @param listener non-consuming observer
     * @return scoped registration
     * @throws IllegalStateException if closed or called outside the owner thread
     * @throws NullPointerException if the listener is null
     */
    public Observation.Subscription observe(Consumer<Change> listener) {
        if (closed) {
            throw new IllegalStateException("File picker closed");
        }
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    /**
     * Observes the allocated listing rows after adoption or scrolling.
     * The directory header is excluded. No read is requested by this subscription.
     *
     * @param listener owner-thread observer without replay
     * @return scoped removal handle
     * @throws IllegalStateException if closed or called outside the owner thread
     */
    public Observation.Subscription observeViewport(Consumer<Observation.ListViewportChange> listener) {
        if (closed) {
            throw new IllegalStateException("File picker closed");
        }
        return events.observeViewport(listener, current() ? top : 0, rows, current() ? count() : 0);
    }

    /**
     * Returns the last adopted state without loading entries or invoking the acceptance callback.
     *
     * @return current metadata, with identities cleared after scope loss or closure
     * @throws IllegalStateException outside the owner thread
     */
    public State state() {
        if (!current()) {
            return new State(null, listing.generation(), Status.IDLE, null, null, null);
        }
        String highlight = status == Status.READY && index >= 0 ? entries().get(index).key() : null;
        return new State(directory.key(), listing.generation(), status, highlight, committed, committedDirectory);
    }

    private boolean current() {
        return resources.epoch() == epoch && !closed;
    }

    private State before() {
        return changes != null && changes.active() ? state() : null;
    }

    private void emit(Kind kind, State before, State after) {
        boolean adoption = before.status() != after.status() && after.status() != Status.LOADING;
        changes.emit(new Change(this, events.target(), kind, before, after, events.cause()),
                () -> current() && (!adoption || listing.generation() == after.generation()));
    }

    private void transition(State before, Kind milestone) {
        if (before == null || !current()) {
            return;
        }
        State after = state();
        if (milestone != null) {
            emit(milestone, before, after);
        }
        if (before.status() != after.status()) {
            emit(Kind.LISTING, before, after);
        }
        if (!Objects.equals(before.highlighted(), after.highlighted())) {
            emit(Kind.HIGHLIGHT, before, after);
        }
    }

    private void load(Directory next) {
        State before = before();
        listing.load(next.key(), source);
        directory = next;
        index = first();
        top = 0;
        status = Status.LOADING;
        transition(before, Kind.REQUESTED);
    }

    private Status status(Resources.Snapshot<List<Entry>> snapshot) {
        if (snapshot.stale()) {
            return Status.STALE;
        }
        return switch (snapshot.state()) {
            case LOADING -> Status.LOADING;
            case FAILED -> Status.FAILED;
            case CANCELLED -> Status.CANCELLED;
            case IDLE -> Status.IDLE;
            case READY -> snapshot.value().size() > 256 ? Status.TOO_MANY
                    : snapshot.value().isEmpty() ? Status.EMPTY : Status.READY;
        };
    }

    private void adopt() {
        Resources.Snapshot<List<Entry>> snapshot = listing.snapshot();
        Status next = status(snapshot);
        if (next != status) {
            State before = before();
            status = next;
            index = next == Status.READY ? 0 : first();
            Kind milestone = switch (next) {
                case READY, EMPTY -> Kind.RESOLVED;
                case FAILED, TOO_MANY -> Kind.FAILED;
                case STALE -> snapshot.state() == Resources.State.FAILED ? Kind.FAILED : null;
                default -> null;
            };
            transition(before, milestone);
        }
    }

    // The local parent occupies index -1. Source indices and opaque keys never shift.
    private int first() {
        return parents.isEmpty() ? 0 : -1;
    }

    private int count() {
        return entries().size() - first();
    }

    private List<Entry> entries() {
        List<Entry> data = listing.snapshot().value();
        return data == null || data.size() > 256 ? List.of() : data;
    }

    /**
     * Fits the current listing to the viewport and clears navigation after a scope change.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(Rect box) {
        rows = Math.max(0, box.height() - 1);
        if (!current()) {
            parents.clear();
            directory = null;
            committed = null;
            committedDirectory = null;
            status = Status.IDLE;
            index = 0;
            top = 0;
            return;
        }
        if (status != status(listing.snapshot())) {
            var prior = events.begin(Cause.BINDING);
            try {
                adopt();
            } finally {
                events.end(prior);
            }
        }
        // The clipped allocation may contain only the directory header.
        int position = index - first();
        top = rows == 0 ? position : Math.clamp(top, Math.max(0, position - rows + 1), position);
        if (events.observingViewport() && current()) {
            long generation = listing.generation();
            events.viewport(top, rows, count(), () -> current() && generation == listing.generation());
        }
    }

    /**
     * Draws the directory status and exposed entries from the current snapshot.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override public void paint(Canvas canvas) {
        if (!current()) {
            canvas.text(0, canvas.legacy() ? "  IDLE" : "- IDLE");
            return;
        }
        List<Entry> entries = entries();
        String label = switch (status) {
            case READY, EMPTY -> entries.size() + " entries";
            case TOO_MANY -> "Too many entries";
            default -> status.name();
        };
        if (canvas.legacy()) {
            canvas.text(0, (directory == null ? "" : directory.key()) + "  " + label);
        } else {
            header(canvas, label);
        }
        for (int i = 0; i < rows && top + i < entries.size() - first(); i++) {
            if (!canvas.visible(i + 1, 0, canvas.box().width())) {
                continue;
            }
            int sourceIndex = top + i + first();
            boolean active = sourceIndex == index;
            if (sourceIndex < 0) {
                parentRow(canvas, i + 1, active);
                continue;
            }
            Entry entry = entries.get(sourceIndex);
            if (canvas.legacy()) {
                View.Canvas line = canvas.strip(i + 1, 0, canvas.box().width(), "record", active ? "focus" : "");
                line.text(0, (active ? ">" : " ") + (entry.directory() ? "/ " : "  ") + entry.name());
            } else {
                entry(canvas, i + 1, entry, active);
            }
        }
    }

    private void parentRow(Canvas canvas, int row, boolean active) {
        boolean disabled = canvas.disabled() || resources.denied();
        String state = disabled ? "disabled" : active && canvas.focused() ? "focus" : "";
        String role = canvas.legacy() ? "record" : canvas.monochrome() ? "optionPreview monoFocus" : "optionPreview";
        View.Canvas line = canvas.strip(row, 0, canvas.box().width(), role, state);
        String mark = disabled ? "-" : active && canvas.focused() ? canvas.glyph(Role.FOCUS) : " ";
        line.text(0, mark + " " + canvas.glyph(Role.PARENT) + " ..  Backspace up");
    }

    private void header(Canvas canvas, String label) {
        boolean disabled = canvas.disabled() || status == Status.IDLE;
        StringBuilder text = new StringBuilder(disabled ? "- " : "");
        text.append(directory.caption()).append("  ").append(status == Status.EMPTY ? "Empty" : label);
        if (!parents.isEmpty()) {
            text.append("  ");
            for (Directory parent : parents) {
                text.append(parent.caption()).append(" ").append(canvas.glyph(Role.NEXT)).append(" ");
            }
            text.append(directory.caption());
        }
        canvas.strip(0, 0, canvas.box().width(), "header", disabled ? "disabled" : "").text(0, text.toString());
    }

    private void entry(Canvas canvas, int row, Entry item, boolean active) {
        boolean disabled = canvas.disabled() || status != Status.READY;
        boolean selected = !item.directory() && item.key().equals(committed) && directory.key().equals(committedDirectory);
        boolean focused = active && canvas.focused();
        String state = disabled ? "disabled" : selected ? focused ? "focus selected" : "selected" : focused ? "focus" : "";
        String role = active && !selected && !disabled ? "optionPreview" : "option";
        if (canvas.monochrome()) {
            role += " monoFocus";
        }
        View.Canvas line = canvas.strip(row, 0, canvas.box().width(), role, state);
        String mark = disabled ? "-" : focused ? canvas.glyph(Role.FOCUS) : " ";
        String selection = selected ? canvas.glyph(Role.COMMITTED) : active ? canvas.glyph(Role.PREVIEW) : " ";
        String type = canvas.glyph(item.directory() ? Role.DIRECTORY : Role.FILE);
        line.text(0, mark + selection + " " + type + " " + item.name());
    }

    /**
     * Navigates the listing, opens a directory or passes a selected file to the callback.
     *
     * @param input focused keyboard or text event
     * @return true if the event was handled
     */
    @Override public boolean handle(Input input) {
        if (!current() || resources.denied()) {
            return false;
        }
        // A successful acceptance can dismiss this dialog and detach the picker.
        Delivery owner = events.delivery();
        var prior = events.begin(Cause.KEYBOARD);
        try {
            adopt();
            if (!parents.isEmpty() && (input.key() == Key.BACKSPACE
                    || input.key() == Key.ENTER && index < 0 && status != Status.LOADING)) {
                return ascend();
            }
            if (status != Status.READY) {
                return false;
            }
            int size = entries().size();
            int next = switch (input.key()) {
                case UP -> Math.max(first(), index - 1);
                case DOWN -> Math.min(size - 1, index + 1);
                case PAGE_UP -> Math.max(first(), index - rows);
                case PAGE_DOWN -> Math.min(size - 1, index + rows);
                case HOME -> first();
                case END -> size - 1;
                default -> -2;
            };
            if (next >= first()) {
                highlight(next);
                return true;
            }
            return input.key() == Key.ENTER && activate();
        } finally {
            owner.end(prior);
        }
    }

    private boolean ascend() {
        load(parents.removeLast());
        return true;
    }

    private void highlight(int next) {
        if (index != next) {
            State before = before();
            index = next;
            transition(before, null);
        }
    }

    private boolean activate() {
        Entry item = entries().get(index);
        if (item.directory()) {
            if (parents.size() >= 16) {
                return false;
            }
            parents.addLast(directory);
            load(new Directory(item.key(), item.name()));
            return true;
        }
        String parent = directory.key();
        try {
            accept.accept(item);
        } catch (RuntimeException failure) {
            State failed = before();
            if (failed != null && current()) {
                emit(Kind.ACCEPT_FAILED, failed, failed);
            }
            throw failure;
        }
        if (current()) {
            State before = before();
            committed = item.key();
            committedDirectory = parent;
            if (before != null) {
                emit(Kind.SELECTED, before, state());
            }
        }
        return true;
    }

    /**
     * Activates an entry in the visible listing below the status header.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the entry was activated
     */
    @Override public boolean hit(int row, int column) {
        if (!current() || resources.denied() || row < 1 || row > rows || row > count() - top) {
            return false;
        }
        // A successful acceptance can dismiss this dialog and detach the picker.
        Delivery owner = events.delivery();
        var prior = events.begin(Cause.POINTER);
        try {
            adopt();
            int target = top + row - 1 + first();
            if (target < 0) {
                highlight(target);
                return ascend();
            }
            if (target >= 0 && status != Status.READY) {
                return false;
            }
            highlight(target);
            return handle(new Input(Key.ENTER));
        } finally {
            owner.end(prior);
        }
    }

    /**
     * Disposes the listing resource owned by this chooser.
     * The chooser gives up its current resource handle.
     */
    @Override public void close() {
        listing.dispose();
        closed = true;
        parents.clear();
        directory = null;
        committed = null;
        committedDirectory = null;
        events.detach();
    }
}
