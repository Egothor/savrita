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

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.egothor.savrita.data.PageSource.Entry;
import org.egothor.savrita.data.PageSource.Request;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources.PageLease;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.ui.Observation.Cause;
import org.egothor.savrita.ui.Observation.Subscription;

/**
 * Session-owned fixed-height list, table or drill-down tree. One header precedes
 * the visible rows. Each tree level shows one sibling group, with explicit
 * expansion and return to the saved parent position. No source work starts
 * during measurement or painting. All methods run on the controller owner.
 */
public final class Virtual implements View {
    private static final int SIZE = 16;
    private static final int LIMIT = 6;
    private static final int HISTORY = 16;
    private static final int DEPTH = 8;
    private static final long LAST = Long.MAX_VALUE - SIZE;

    /**
     * Presentation of shared domain rows.
     * The presentation determines how the view maps each entry to terminal cells.
     */
    public enum Mode {
        /**
         * Displays the first cell of each entry on one row.
         * Additional entry cells are omitted.
         */
        LIST,
        /**
         * Displays each entry in columns of the configured cell widths.
         * Supply one to eight column widths when constructing the view.
         */
        TABLE,
        /**
         * Displays one sibling group at a time and permits descent into its children.
         * Returning to the parent restores the saved position in its sibling group.
         */
        TREE
    }

    /**
     * Identifies changes to a virtual viewport and its retained pages. Request admission and adoption of a
     * current result are separate milestones.
     */
    public enum Kind {
        /**
         * The highlighted entry changed. The shared selection can remain unchanged.
         */
        ACTIVE_ENTRY,
        /**
         * The shared key changed. The key represents selection independently of the visible row position.
         */
        SELECTION,
        /**
         * The visible range, allocation or cursor anchor changed. The resulting range describes what the
         * view can display.
         */
        VIEWPORT,
        /**
         * A retained page started loading or adopted a result. Only retained pages participate in the
         * current viewport.
         */
        PAGE,
        /**
         * A new indexed position was requested. The target is pending until the current request completes.
         */
        SEEK_REQUESTED,
        /**
         * A current indexed request resolved to an entry. The current request supplied the target entry.
         */
        SEEK_RESOLVED,
        /**
         * The requested entry was unavailable or its page failed. The requested position could not be
         * adopted.
         */
        SEEK_FAILED,
        /**
         * The application replaced the query. The new query defines a separate generation of results.
         */
        QUERY,
        /**
         * The previous authorization scope ended. Results from the retired scope cannot be adopted.
         */
        SCOPE,
        /**
         * A visible page reload began. The previous reading can remain visible as stale data.
         */
        REFRESH,
        /**
         * A failed page was retried. The new request targets the failed page.
         */
        RETRY,
        /**
         * A tree branch was entered. The parent level is saved for return navigation.
         */
        DESCENDED,
        /**
         * A saved parent level was restored. The restored level supplies the navigation context.
         */
        ASCENDED,
        /**
         * Column metadata changed. The current layout uses the updated column definitions.
         */
        COLUMNS,
        /**
         * The thumb was captured. Subsequent pointer movement can change the viewport.
         */
        DRAG_STARTED,
        /**
         * The captured thumb was released. The last applied position remains effective.
         */
        DRAG_FINISHED,
        /**
         * Thumb capture was lost. Cancellation preserves movement already applied.
         */
        DRAG_CANCELLED
    }

    /**
     * Opaque cursor position within one view. Only equality is meaningful.
     * Each navigation to a new cursor receives a new identity.
     */
    public static final class Anchor {
        private Anchor() {}
    }

    /**
     * Bounded metadata for one retained page.
     *
     * @param generation session-local page request identity
     * @param offset absolute page start for indexed sources only
     * @param anchor cursor position for cursor sources only
     * @param total exact count supplied by the source, if any
     * @param state current read state
     * @param stale whether a previous result is still shown
     * @param problem safe failure category or null
     * @param count rows in the retained result, zero when unavailable
     * @param previous whether a previous cursor was supplied
     * @param next whether a next cursor was supplied
     */
    public record PageState(long generation, OptionalLong offset, Anchor anchor, OptionalLong total,
                            Resources.State state, boolean stale, Resources.Problem problem,
                            int count, boolean previous, boolean next) {}

    /**
     * Snapshot of the highlighted position and committed key, independent of keyboard focus.
     *
     * @param mode collection presentation
     * @param scope authorization epoch
     * @param queryRevision local sequence of query changes
     * @param parent current tree parent key or null
     * @param depth number of descents
     * @param offset absolute first visible row for indexed sources only
     * @param anchor opaque cursor position for cursor sources only
     * @param row zero-based highlight within the viewport
     * @param rows number of allocated data rows
     * @param width allocated width in cells
     * @param activeKey highlighted entry key or null
     * @param selectedKey committed key or null
     * @param canTarget whether the committed key resolves to a fresh visible entry
     * @param page focused page, null without a retained page
     * @param columns table presentation or null
     * @param blocked whether page capacity is exhausted
     */
    public record Position(Mode mode, long scope, long queryRevision, String parent, int depth,
                           OptionalLong offset, Anchor anchor, int row, int rows, int width,
                           String activeKey, String selectedKey, boolean canTarget, PageState page,
                           Columns columns, boolean blocked) {
        /**
         * Identifies the retained request for the focused page. A replacement request has a distinct
         * generation.
         *
         * @return focused page generation, zero without a page
         */
        public long generation() {
            return page == null ? 0 : page.generation();
        }

        /**
         * Reads the exact count supplied with the focused page. An absent count cannot be inferred from the
         * number of retained rows.
         *
         * @return exact total when supplied, empty otherwise
         */
        public OptionalLong total() {
            return page == null ? OptionalLong.empty() : page.total();
        }

        /**
         * Reports the focused page’s read lifecycle. The absence of page metadata is represented by IDLE.
         *
         * @return current read state, idle without a page
         */
        public Resources.State state() {
            return page == null ? Resources.State.IDLE : page.state();
        }

        /**
         * Checks whether the focused page still displays an older snapshot. Stale rows can remain visible
         * during loading or failure but cannot be mutation targets.
         *
         * @return whether the focused page shows retained stale rows
         */
        public boolean stale() {
            return page != null && page.stale();
        }
    }

    /**
     * Transition of a single viewport. Page-specific details accompany only page changes.
     *
     * @param source owning collection
     * @param target node identity or null before attachment
     * @param kind semantic transition
     * @param before previous position, null on authorization loss
     * @param after current position at the transition
     * @param oldPage previous page metadata or null
     * @param newPage current page metadata or null
     * @param cause origin of the transition
     */
    public record Change(Virtual source, Observation.Target target, Kind kind, Position before,
                         Position after, PageState oldPage, PageState newPage, Cause cause) {}

    /**
     * One stable key shared by related views in a single authorization scope.
     * A change in authorization scope invalidates the previous key.
     */
    public static final class Selection {
        /**
         * A single commitment shared by all related views.
         *
         * @param source owning selection
         * @param before former key or null, redacted after authorization loss
         * @param after new key or null
         * @param scope current authorization epoch
         * @param retired true if authorization loss cleared the commitment
         * @param cause origin of the commitment or invalidation
         */
        public record Change(Selection source, String before, String after, long scope, boolean retired, Cause cause) {}

        private final Resources resources;
        private final Delivery local = new Delivery();
        private final Delivery.Signal<Change> signal = new Delivery.Signal<>(local);
        private final List<WeakReference<Virtual>> views = new ArrayList<>();
        private Delivery delivery = local;
        private long epoch;
        private String key;

        /**
         * Creates an empty selection.
         *
         * @param resources owning controller
         * @throws NullPointerException for a null resource controller
         */
        public Selection(Resources resources) {
            this.resources = resources;
            epoch = resources.epoch();
        }

        /**
         * Reads the selected identity.
         *
         * @return selected key, including unresolved keys, or null after clearing or scope loss
         */
        public String key() {
            return epoch == resources.epoch() ? key : null;
        }

        /**
         * Observes key changes once per shared selection, without initial replay.
         * Close the subscription when the consumer ends. Scope loss is adopted on the
         * next collection update, with the old identity redacted.
         *
         * @param listener owner-thread consumer
         * @return idempotent subscription
         * @throws IllegalStateException for another thread or a closed controller
         * @throws NullPointerException for a null consumer
         */
        public Subscription observe(Consumer<Change> listener) {
            if (resources.closed()) {
                throw new IllegalStateException("Session closed");
            }
            return signal.subscribe(listener);
        }

        /**
         * Clears selection after confirmed deletion or exclusion.
         * All views sharing this selection subsequently observe a null key.
         */
        public void clear() {
            choose(null, Cause.PROGRAMMATIC);
        }

        private void attach(Virtual view) {
            views.removeIf(reference -> reference.get() == null);
            views.add(new WeakReference<>(view));
        }

        private void detach(Virtual view) {
            views.removeIf(reference -> reference.get() == null || reference.get() == view);
            for (WeakReference<Virtual> reference : views) {
                Virtual peer = reference.get();
                if (peer != null && peer.events.target() != null) {
                    bind(peer.events.delivery());
                    return;
                }
            }
            bind(local);
        }

        private void bind(Delivery owner) {
            delivery = owner;
            signal.bind(owner);
        }

        private void adoptScope() {
            if (epoch != resources.epoch()) {
                choose(null, Cause.LIFECYCLE);
            }
        }

        private void choose(String next, Cause cause) {
            long currentEpoch = resources.epoch();
            boolean retired = epoch != currentEpoch;
            String before = retired ? null : key;
            if (!retired && Objects.equals(key, next)) {
                return;
            }
            Cause previous = delivery.begin(cause);
            try {
                boolean changed = key != null || next != null;
                epoch = currentEpoch;
                key = next;
                if (changed && signal.active()) {
                    signal.emit(new Change(this, before, next, epoch, retired, cause),
                            () -> !resources.closed() && resources.epoch() == currentEpoch);
                }
                if (changed) {
                    for (WeakReference<Virtual> reference : List.copyOf(views)) {
                        Virtual view = reference.get();
                        if (view != null && !view.closed) {
                            view.selectionChanged(cause);
                        }
                    }
                }
            } finally {
                delivery.end(previous);
            }
        }
    }

    private static final class Slot {
        final long offset;
        final PageLease lease;
        PageState observed;

        Slot(long offset, PageLease lease) {
            this.offset = offset;
            this.lease = lease;
        }
    }
    private record Level(String parent, long first, int row, String cursor, Anchor anchor, List<String> history) {}

    final ControlEvents events = new ControlEvents();
    private final Delivery.Signal<Change> observations = events.signal();
    private final Resources resources;
    private final PageSource source;
    private final PageSource.Capabilities caps;
    private final Selection selection;
    private final Mode mode;
    private final int[] widths;
    private Columns columns;
    private Position observed;
    private Anchor anchor;
    private long queryRevision;
    private long seekGeneration;
    private long seekOffset;
    private boolean seeking;
    private boolean modern;
    private final List<Slot> slots = new ArrayList<>();
    private final ArrayDeque<Level> path = new ArrayDeque<>();
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private String query;
    private String parent;
    private String cursor;
    private long epoch;
    private long first;
    private int row;
    private int height;
    private int width;
    private int grab = -1;
    private int dragStart;
    private long dragMaximum;
    private boolean blocked;
    private long capacity;
    private boolean closed;
    private Runnable invalidate = () -> {};
    private View.Invalidation changes;
    private long demands;
    private OptionalLong known = OptionalLong.empty();
    private long boundary = Long.MAX_VALUE;
    private boolean sampled;
    private long visits;

    /**
     * Creates a hidden collection. The first nonempty allocation starts demand.
     *
     * @param resources owning session
     * @param source bounded page adapter
     * @param query initial application query, at most 128 UTF-16 units
     * @param selection same-session shared selection
     * @param mode list, table or tree
     * @param widths one to eight column widths in cells (1–256) for tables, empty otherwise
     * @throws IllegalArgumentException for invalid query, selection or column configuration
     * @throws NullPointerException for a null source, capabilities, selection, mode or widths array
     */
    public Virtual(Resources resources, PageSource source, String query, Selection selection,
                   Mode mode, int... widths) {
        this.resources = resources;
        this.source = source;
        this.caps = Objects.requireNonNull(source.capabilities());
        anchor = caps.indexed() ? null : new Anchor();
        this.selection = selection;
        this.mode = Objects.requireNonNull(mode);
        if (selection.resources != resources || widths.length > 8 || (mode == Mode.TABLE) != (widths.length > 0)) {
            throw new IllegalArgumentException("Invalid collection configuration");
        }
        for (int width : widths) {
            if (width < 1 || width > 256) {
                throw new IllegalArgumentException("Invalid column width");
            }
        }
        this.widths = widths.clone();
        columns = mode == Mode.TABLE ? new Columns(widths.length) : null;
        new Request(query, null, 0, null, SIZE);
        this.query = query;
        epoch = resources.epoch();
        events.bind(selection.local, null);
        selection.attach(this);
    }

    /**
     * Stores the callback used to request a redraw after a local change.
     *
     * @param invalidate owner-thread redraw signal
     */
    @Override public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
        if (events.target() != null && selection.delivery == selection.local) {
            selection.bind(events.delivery());
        }
    }

    /**
     * Installs the leaf redraw signal for layout and local content changes.
     *
     * @param changes owner-thread invalidation signal
     */
    @Override public void attach(View.Invalidation changes) {
        this.changes = changes;
        attached(changes);
    }

    /**
     * Observes navigation, selection, page adoption and thumb gestures without replay.
     * Each change is delivered on the owner thread. Closing the view retires its subscriptions.
     *
     * @param listener non-consuming semantic observer
     * @return idempotent subscription
     * @throws IllegalStateException for another thread or a closed view or controller
     * @throws NullPointerException for a null consumer
     */
    public Subscription observe(Consumer<Change> listener) {
        if (closed || resources.closed()) {
            throw new IllegalStateException("Collection closed");
        }
        boolean initial = !observations.active();
        Subscription registration = observations.subscribe(listener);
        if (initial) {
            observed = position();
            for (Slot slot : slots) {
                slot.observed = pageState(slot);
            }
        }
        return () -> {
            registration.close();
            if (!observations.active()) {
                observed = null;
                for (Slot slot : slots) {
                    slot.observed = null;
                }
            }
        };
    }

    /**
     * Reads the current position from retained pages without starting demand.
     *
     * @return bounded metadata, with keys and navigation redacted after scope loss
     * @throws IllegalStateException for a call outside the owner thread
     */
    public Position position() {
        long currentEpoch = resources.epoch();
        boolean valid = !closed && currentEpoch == epoch && !resources.denied();
        Slot slot = valid ? focused() : null;
        Entry entry = at(slot, (int) ((first + row) % SIZE));
        return new Position(mode, currentEpoch, queryRevision, valid ? parent : null, valid ? path.size() : 0,
                valid && caps.indexed() ? OptionalLong.of(first) : OptionalLong.empty(), valid ? anchor : null,
                valid ? row : 0, valid ? height : 0, width, entry == null ? null : entry.key(),
                selection.key(), valid && canTarget(), pageState(slot), columns, valid && blocked);
    }

    private PageState pageState(Slot slot) {
        if (slot == null) {
            return null;
        }
        Resources.Snapshot<PageSource.Page> snapshot = slot.lease.snapshot();
        PageSource.Page page = snapshot.value();
        return new PageState(slot.lease.generation(),
                caps.indexed() ? OptionalLong.of(slot.offset) : OptionalLong.empty(), anchor,
                page == null ? OptionalLong.empty() : page.total(), snapshot.state(), snapshot.stale(),
                snapshot.problem(), page == null ? 0 : page.entries().size(),
                page != null && page.previous() != null, page != null && page.next() != null);
    }

    /**
     * Configures captions, alignment, separators and application-supplied sort metadata.
     * The widths and source order are unchanged.
     *
     * @param columns metadata for exactly the configured number of columns
     * @throws IllegalStateException for non-table views, a closed view or another thread
     * @throws IllegalArgumentException for a different column count
     * @throws NullPointerException for null metadata
     */
    public void columns(Columns columns) {
        if (closed || mode != Mode.TABLE) {
            throw new IllegalStateException("Expected an open table");
        }
        if (columns.count() != widths.length) {
            throw new IllegalArgumentException("Invalid column count");
        }
        if (!columns.equals(this.columns)) {
            change(Cause.PROGRAMMATIC, Kind.COLUMNS, () -> {
                this.columns = columns;
                invalidate.run();
                return true;
            });
        }
    }

    private boolean change(Cause cause, Kind action, BooleanSupplier mutation) {
        Cause prior = events.begin(cause);
        try {
            boolean changed = mutation.getAsBoolean();
            publish(changed ? action : null);
            return changed;
        } finally {
            events.end(prior);
        }
    }

    private void selectionChanged(Cause cause) {
        Cause prior = events.begin(cause);
        try {
            invalidate.run();
            publish(null);
        } finally {
            events.end(prior);
        }
    }

    private void publish(Kind action) {
        if (!observations.active()) {
            return;
        }
        Position before = observed;
        Position after = position();
        observed = after;
        boolean retired = before.scope() != after.scope();
        Position prior = retired ? null : before;
        if (retired) {
            emit(Kind.SCOPE, null, after, null, null);
        }
        if (action != null) {
            emit(action, prior, after, null, null);
        }
        if (viewportChanged(before, after)) {
            emit(Kind.VIEWPORT, prior, after, null, null);
        }
        if (!Objects.equals(before.activeKey(), after.activeKey()) || before.row() != after.row()) {
            emit(Kind.ACTIVE_ENTRY, prior, after, null, null);
        }
        if (!Objects.equals(before.selectedKey(), after.selectedKey())) {
            emit(Kind.SELECTION, prior, after, null, null);
        }
        if (epoch == after.scope()) {
            publishPages(prior, after);
            resolveSeek(prior, after);
        }
    }

    private boolean viewportChanged(Position before, Position after) {
        return !before.offset().equals(after.offset()) || before.anchor() != after.anchor()
                || before.rows() != after.rows() || before.width() != after.width()
                || !Objects.equals(before.parent(), after.parent()) || before.blocked() != after.blocked();
    }

    private void publishPages(Position before, Position after) {
        for (Slot slot : slots) {
            PageState page = pageState(slot);
            if (!page.equals(slot.observed)) {
                PageState old = slot.observed;
                slot.observed = page;
                emit(Kind.PAGE, before, after, old, page);
            }
        }
    }

    private void resolveSeek(Position before, Position after) {
        if (!seeking) {
            return;
        }
        Slot slot = slot(seekOffset - seekOffset % SIZE);
        if (first != seekOffset || row != 0 || slot == null
                || seekGeneration != 0 && slot.lease.generation() != seekGeneration) {
            seeking = false;
            return;
        }
        seekGeneration = slot.lease.generation();
        Resources.State state = slot.lease.snapshot().state();
        if (state != Resources.State.LOADING) {
            seeking = false;
            Entry result = at(slot, (int) (seekOffset % SIZE));
            Kind outcome = state == Resources.State.READY && result != null ? Kind.SEEK_RESOLVED : Kind.SEEK_FAILED;
            emit(outcome, before, after, null, pageState(slot));
        }
    }

    private void emit(Kind kind, Position before, Position after, PageState oldPage, PageState newPage) {
        Change event = new Change(this, events.target(), kind, before, after, oldPage, newPage, events.cause());
        observations.emit(event, () -> !closed && !resources.closed() && resources.epoch() == after.scope()
                && (newPage == null || retains(newPage))
                && (kind != Kind.SEEK_RESOLVED && kind != Kind.SEEK_FAILED
                    || first == after.offset().orElse(-1) && row == after.row()));
    }

    private boolean retains(PageState page) {
        Slot slot = slot(page.offset().orElse(0));
        return slot != null && slot.lease.generation() == page.generation();
    }

    /**
     * Counts reconciled requests.
     *
     * @return number of demand reconciliations, excluding unchanged updates
     */
    public long demands() {
        return demands;
    }

    /**
     * Counts painted rows.
     *
     * @return cumulative visible row visits during paint
     */
    public long visits() {
        return visits;
    }

    /**
     * Reconciles only changes in row demand, scope or blocked capacity.
     *
     * @param box clipped allocation in screen cells, including the header row
     */
    @Override public void update(Rect box) {
        if (closed) {
            return;
        }
        change(Cause.LAYOUT, null, () -> {
            allocate(box);
            return true;
        });
    }

    private void allocate(Rect box) {
        int rows = box.width() == 0 ? 0 : Math.max(0, box.height() - 1);
        if (grab >= 0 && (width != box.width() || height != rows || epoch != resources.epoch())) {
            cancelPress();
        }
        width = box.width();
        boolean retired = epoch != resources.epoch();
        if (retired) {
            reset();
            epoch = resources.epoch();
            height = 0;
        }
        boolean rangeChanged = observe();
        if (height != rows || rangeChanged
                || blocked && capacity != resources.capacity()) {
            height = rows;
            row = Math.min(row, Math.max(0, rows - 1));
            reconcile();
        }
        if (grab >= 0 && (!active() || trackLength() == 0)) {
            cancelPress();
        }
        if (retired) {
            selection.adoptScope();
        }
    }

    void presentation(boolean modern) {
        if (this.modern != modern) {
            cancelPress();
            this.modern = modern;
        }
    }

    private void reset() {
        release();
        path.clear();
        history.clear();
        parent = null;
        cursor = null;
        anchor = caps.indexed() ? null : new Anchor();
        first = 0;
        row = 0;
    }

    private void release() {
        for (Slot slot : slots) {
            slot.lease.close();
        }
        slots.clear();
        seeking = false;
        blocked = false;
        known = OptionalLong.empty();
        boundary = Long.MAX_VALUE;
        sampled = false;
    }

    private long base() {
        return caps.indexed() ? first - first % SIZE : 0;
    }

    private void reconcile() {
        demands++;
        blocked = false;
        if (height == 0 || resources.denied()) {
            release();
            return;
        }
        long start = base();
        int count = caps.indexed() ? (int) Math.min(LIMIT, Math.ceilDiv(first - start + height, SIZE)) : 1;
        if (caps.indexed() && !sampled) {
            count = 1;
        }
        if (boundary != Long.MAX_VALUE) {
            long length = Math.max(0, boundary - start);
            count = Math.min(count, (int) Math.min(LIMIT, Math.max(1, Math.ceilDiv(length, SIZE))));
        }
        count = (int) Math.min(count, (LAST - start) / SIZE + 1);
        long end = start + count * SIZE;
        slots.removeIf(slot -> {
            if (slot.offset >= start && slot.offset < end) {
                return false;
            }
            slot.lease.close();
            return true;
        });
        for (int i = 0; i < count; i++) {
            long offset = start + i * SIZE;
            if (slot(offset) == null) {
                Slot acquired = acquire(offset);
                if (acquired == null) {
                    blocked = true;
                    break;
                }
                try {
                    slots.add(acquired);
                } catch (RuntimeException | Error failure) {
                    acquired.lease.close();
                    throw failure;
                }
            }
        }
        capacity = resources.capacity();
    }

    private Slot acquire(long offset) {
        PageLease lease = resources.page(source, new Request(query, parent, offset, cursor, SIZE));
        return lease == null ? null : new Slot(offset, lease);
    }

    private Slot slot(long offset) {
        for (Slot slot : slots) {
            if (slot.offset == offset) {
                return slot;
            }
        }
        return null;
    }

    private boolean observe() {
        if (!caps.indexed()) {
            return false;
        }
        long previous = boundary;
        boolean initial = !sampled;
        for (Slot slot : slots) {
            PageSource.Page page = slot.lease.snapshot().value();
            if (page != null) {
                sampled = true;
                if (page.total().isPresent()) {
                    known = page.total();
                    boundary = known.getAsLong();
                    break;
                }
                if (slot.offset <= boundary && boundary - slot.offset < SIZE) {
                    // This page previously supplied the short-page boundary.
                    boundary = Long.MAX_VALUE;
                }
                if (page.entries().size() < SIZE) {
                    boundary = Math.min(boundary, slot.offset + page.entries().size());
                }
            }
        }
        return initial && sampled || previous != boundary;
    }

    private boolean active() {
        return !closed && epoch == resources.epoch() && !resources.denied() && height > 0;
    }

    /**
     * Replaces the query, preserving the stable selection until explicitly cleared.
     *
     * @param query bounded application query
     * @throws IllegalArgumentException for an invalid query
     */
    public void query(String query) {
        new Request(query, null, 0, null, SIZE);
        if (!query.equals(this.query)) {
            change(Cause.PROGRAMMATIC, Kind.QUERY, () -> {
                cancelPress();
                reset();
                this.query = query;
                queryRevision++;
                if (active()) {
                    reconcile();
                }
                invalidate.run();
                return true;
            });
        }
    }

    /**
     * Reloads visible pages, retaining same-query content when a second buffer fits.
     * An inactive view leaves its page state unchanged.
     */
    public void refresh() {
        if (active()) {
            change(Cause.PROGRAMMATIC, Kind.REFRESH, () -> {
                boolean started = false;
                for (Slot slot : slots) {
                    started |= slot.lease.reload(true);
                }
                invalidate.run();
                return started;
            });
        }
    }

    /**
     * Retries the failed page.
     *
     * @return true if the focused failed page was retried
     */
    public boolean retry() {
        return change(Cause.PROGRAMMATIC, Kind.RETRY, () -> {
            Slot slot = focused();
            if (slot == null || slot.lease.snapshot().state() != Resources.State.FAILED || !slot.lease.reload(true)) {
                return false;
            }
            invalidate.run();
            return true;
        });
    }

    private Slot focused() {
        if (!active() || first > Long.MAX_VALUE - row) {
            return null;
        }
        long position = first + row;
        return slot(position - position % SIZE);
    }

    /**
     * Positions the first visible row directly, without traversing earlier pages.
     *
     * @param offset absolute zero-based row
     * @return false for cursor sources, trees, out-of-range or hidden views
     */
    public boolean seek(long offset) {
        if (mode == Mode.TREE || !caps.indexed()) {
            return false;
        }
        Kind action = first == offset && row == 0 ? null : Kind.SEEK_REQUESTED;
        return change(Cause.PROGRAMMATIC, action, () -> {
            if (!position(offset)) {
                return false;
            }
            if (action != null && observations.active()) {
                seeking = true;
                seekOffset = offset;
                seekGeneration = 0;
            }
            return true;
        });
    }

    private boolean position(long offset) {
        if (!active() || offset < 0 || offset > LAST || offset >= boundary) {
            return false;
        }
        if (first != offset) {
            first = offset;
            reconcile();
        }
        row = 0;
        invalidate.run();
        return true;
    }

    /**
     * Checks absolute navigation.
     *
     * @return whether absolute indexed seeking is available
     */
    public boolean canSeek() {
        return active() && caps.indexed() && mode != Mode.TREE;
    }

    /**
     * Checks end navigation.
     *
     * @return whether the indexed end is known and reachable
     */
    public boolean canEnd() {
        long count = known.orElse(0);
        return canSeek() && count > 0 && count - Math.min(height, SIZE * LIMIT) <= LAST;
    }

    /**
     * Checks whether the selection can be used.
     *
     * @return whether a fresh visible selection is available
     */
    public boolean canTarget() {
        Slot slot = resolved();
        return slot != null && slot.lease.snapshot().state() == Resources.State.READY;
    }

    /**
     * Checks forward navigation.
     *
     * @return whether forward paging is available
     */
    public boolean canNext() {
        return canNavigate(true);
    }

    /**
     * Checks backward navigation.
     *
     * @return whether backward paging is available
     */
    public boolean canPrevious() {
        return canNavigate(false);
    }

    private boolean canNavigate(boolean forward) {
        if (!active()) {
            return false;
        }
        if (caps.indexed()) {
            return forward ? first <= LAST - SIZE && first + SIZE < boundary : first > 0;
        }
        Slot slot = slot(0);
        if (slot == null || slot.lease.snapshot().value() == null) {
            return false;
        }
        PageSource.Page page = slot.lease.snapshot().value();
        return forward ? page.next() != null && !history.contains(page.next()) : page.previous() != null;
    }
    /**
     * Moves to the final indexed viewport.
     *
     * @return true if a known indexed end could be reached
     */
    public boolean end() {
        return canEnd() && seek(Math.max(0, known.getAsLong() - Math.min(height, SIZE * LIMIT)));
    }

    /**
     * Advances one page.
     *
     * @return true if a forward page movement was accepted
     */
    public boolean next() {
        return change(Cause.PROGRAMMATIC, null, () -> navigate(true));
    }

    /**
     * Returns to the preceding page.
     *
     * @return true if a backward page movement was accepted
     */
    public boolean previous() {
        return change(Cause.PROGRAMMATIC, null, () -> navigate(false));
    }

    private boolean navigate(boolean forward) {
        if (!canNavigate(forward)) {
            return false;
        }
        if (caps.indexed()) {
            if (!forward) {
                return position(Math.max(0, first - SIZE));
            }
            return position(first + SIZE);
        }
        Slot slot = slot(0);
        PageSource.Page page = slot.lease.snapshot().value();
        String token = forward ? page.next() : page.previous();
        if (forward && cursor != null) {
            if (history.size() == HISTORY) {
                history.removeFirst();
            }
            history.addLast(cursor);
        } else if (!forward) {
            history.remove(token);
        }
        release();
        cursor = token;
        anchor = new Anchor();
        first = 0;
        row = 0;
        reconcile();
        invalidate.run();
        return true;
    }

    private Entry at(Slot slot, int index) {
        if (slot == null) {
            return null;
        }
        PageSource.Page page = slot.lease.snapshot().value();
        return page != null && index < page.entries().size() ? page.entries().get(index) : null;
    }

    private Entry current() {
        return at(focused(), (int) ((first + row) % SIZE));
    }

    private boolean cycle(Entry entry) {
        if (mode != Mode.TREE || entry == null) {
            return false;
        }
        if (entry.key().equals(parent)) {
            return true;
        }
        for (Level level : path) {
            if (entry.key().equals(level.parent)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Opens the focused tree branch.
     *
     * @return true if the focused node was expanded within the eight-level limit
     */
    public boolean expand() {
        return change(Cause.PROGRAMMATIC, Kind.DESCENDED, this::descend);
    }

    private boolean descend() {
        Entry entry = current();
        if (mode != Mode.TREE || entry == null || cycle(entry) || path.size() == DEPTH) {
            return false;
        }
        path.push(new Level(parent, first, row, cursor, anchor, List.copyOf(history)));
        release();
        parent = entry.key();
        cursor = null;
        anchor = caps.indexed() ? null : new Anchor();
        history.clear();
        first = 0;
        row = 0;
        reconcile();
        invalidate.run();
        return true;
    }

    /**
     * Returns to the parent level.
     *
     * @return true if the previous tree level was restored
     */
    public boolean collapse() {
        return change(Cause.PROGRAMMATIC, Kind.ASCENDED, this::ascend);
    }

    private boolean ascend() {
        if (!active() || path.isEmpty()) {
            return false;
        }
        Level level = path.pop();
        release();
        parent = level.parent;
        cursor = level.cursor;
        anchor = level.anchor;
        history.clear();
        history.addAll(level.history);
        first = level.first;
        row = Math.min(level.row, height - 1);
        reconcile();
        invalidate.run();
        return true;
    }

    /**
     * Commits the focused row.
     *
     * @return true if the focused visible row was selected
     */
    public boolean select() {
        return change(Cause.PROGRAMMATIC, null, this::commit);
    }

    private boolean commit() {
        Entry entry = current();
        if (entry == null || cycle(entry)) {
            return false;
        }
        if (Objects.equals(selection.key(), entry.key())) {
            invalidate.run();
        } else {
            selection.choose(entry.key(), events.cause());
        }
        return true;
    }

    private Slot resolved() {
        String key = selection.key();
        if (active() && key != null) {
            for (Slot slot : slots) {
                int index = slot.lease.index(key);
                long relative = slot.offset - first + index;
                if (index >= 0 && relative >= 0 && relative < height && !cycle(at(slot, index))) {
                    return slot;
                }
            }
        }
        return null;
    }

    /**
     * Resolves the visible selection.
     *
     * @return visible selected entry or null when unresolved
     */
    public Entry selected() {
        Slot slot = resolved();
        return slot == null ? null : at(slot, slot.lease.index(selection.key()));
    }

    /**
     * Captures a guarded operation on the current resolved key.
     *
     * @param operation stable action identifier of 1–128 UTF-16 units
     * @return guarded target or null when unresolved
     * @throws IllegalArgumentException for an invalid operation identity on a resolved row
     * @throws NullPointerException for a null operation on a resolved row
     */
    public Resources.Target target(String operation) {
        Slot slot = resolved();
        return slot == null ? null : slot.lease.select(selection.key(), operation);
    }

    private boolean move(int direction) {
        if (!active()) {
            return false;
        }
        long previousFirst = first;
        int previousRow = row;
        if (direction < 0 && row == 0) {
            if (first == 0) {
                return previous();
            }
            first--;
            reconcile();
        } else if (direction > 0) {
            if (first + row >= LAST || caps.indexed() && first + row + 1 >= boundary) {
                return false;
            }
            if (!caps.indexed()) {
                Slot slot = slot(0);
                if (slot == null || slot.lease.snapshot().value() == null) {
                    return false;
                }
                if (first + row + 1 >= slot.lease.snapshot().value().entries().size()) {
                    return next();
                }
            }
            long next = first + row + 1;
            if (caps.indexed() && slot(next - next % SIZE) == null && blocked) {
                return position(next);
            }
            if (row + 1 >= height || first % SIZE + row + 1 >= LIMIT * SIZE) {
                first++;
                reconcile();
            } else {
                row++;
            }
        } else {
            row--;
        }
        if (changes != null && previousFirst == first) {
            if (caps.indexed()) {
                changes.region(new Rect(0, 0, width, 1));
            }
            changes.region(new Rect(0, previousRow + 1, width, 1));
            changes.region(new Rect(0, row + 1, width, 1));
            if (!caps.indexed() && trackLength() > 0) {
                changes.region(new Rect(width - 1, 1, 1, height));
            }
        } else if (changes != null && !blocked && first / SIZE == previousFirst / SIZE
                && (first + height - 1) / SIZE == (previousFirst + height - 1) / SIZE) {
            changes.content();
        } else {
            invalidate.run();
        }
        return true;
    }

    /**
     * Moves one row using the same bounded navigation as the arrow keys.
     *
     * @param direction -1 for up or 1 for down
     * @return whether the cursor moved
     * @throws IllegalArgumentException for another direction
     */
    @Override public boolean scroll(int direction) {
        if (direction != -1 && direction != 1) {
            throw new IllegalArgumentException("Expected one row");
        }
        return change(Cause.POINTER, null, () -> move(direction));
    }

    /**
     * Navigates the collection, selects the current row or retries a failed request.
     *
     * @param input focused event
     * @return true if the requested operation succeeded
     */
    @Override public boolean handle(Input input) {
        return input.standard() && change(Cause.KEYBOARD, null, () -> navigate(input));
    }

    private boolean navigate(Input input) {
        return switch (input.key()) {
            case UP -> move(-1);
            case DOWN -> move(1);
            case HOME -> seek(0);
            case END -> end();
            case PAGE_UP -> previous();
            case PAGE_DOWN -> next();
            case ENTER -> select();
            case RIGHT -> mode == Mode.TREE ? expand() : next();
            case LEFT -> mode == Mode.TREE ? collapse() : previous();
            case BACKSPACE -> retry();
            default -> false;
        };
    }

    private int trackLength() {
        if (width < 4 || height < 3 || modern && fitsViewport()) {
            return 0;
        }
        return height - 2;
    }

    private boolean fitsViewport() {
        if (caps.indexed()) {
            return first == 0 && boundary <= height;
        }
        Slot slot = slot(0);
        PageSource.Page page = slot == null ? null : slot.lease.snapshot().value();
        return first == 0 && page != null && page.previous() == null && page.next() == null
                && page.entries().size() <= height;
    }

    private long lastStart() {
        return Math.max(0, known.orElse(0) - Math.min(height, SIZE * LIMIT));
    }

    private int thumbSize() {
        int length = trackLength();
        if (!caps.indexed() || known.isEmpty() || known.getAsLong() == 0) {
            return 1;
        }
        return Math.max(1, (int) Math.min(length, (long) length * height / known.getAsLong()));
    }

    private int thumbStart() {
        int travel = trackLength() - thumbSize();
        if (!caps.indexed() || modern && known.isEmpty()) {
            return Math.min(travel, row * travel / Math.max(1, Math.min(height, SIZE) - 1));
        }
        long last = lastStart();
        return last == 0 ? 0 : (int) Math.round((double) first / last * travel);
    }

    private boolean trackPress(int y) {
        if (y == 1 || y == height) {
            return move(y == 1 ? -1 : 1);
        }
        int relative = y - 2;
        int start = thumbStart();
        if (relative >= start && relative < start + thumbSize()) {
            grab = relative - start;
            dragStart = y;
            dragMaximum = lastStart();
            publish(Kind.DRAG_STARTED);
            return true;
        }
        if (!canEnd()) {
            return relative < start ? previous() : next();
        }
        return seekTrack(relative - thumbSize() / 2, lastStart());
    }

    private boolean seekTrack(int position, long maximum) {
        int travel = trackLength() - thumbSize();
        if (travel <= 0) {
            return false;
        }
        int cell = Math.clamp(position, 0, travel);
        long offset = Math.round((double) cell / travel * maximum);
        return seek(Math.min(maximum, offset));
    }

    /**
     * Moves the captured scrollbar thumb or advances through cursor pages.
     *
     * @param row pointer row relative to the header
     * @param column pointer column relative to the content origin
     */
    @Override public void drag(int row, int column) {
        change(Cause.POINTER, null, () -> {
            dragTo(row);
            return true;
        });
    }

    private void dragTo(int row) {
        if (grab < 0 || !active() || trackLength() == 0) {
            return;
        }
        if (caps.indexed() && dragMaximum > 0) {
            seekTrack(row - 2 - grab, dragMaximum);
        } else if ((!caps.indexed() || modern && known.isEmpty()) && row != dragStart) {
            int steps = Math.min(SIZE, Math.abs(row - dragStart));
            int direction = Integer.signum(row - dragStart);
            for (int i = 0; i < steps; i++) {
                if (!move(direction)) {
                    break;
                }
            }
            dragStart = row;
        }
    }

    /**
     * Selects a visible row or expands a tree row through its leading marker.
     *
     * @param row content row including header
     * @param column content column
     * @return whether a valid row was selected or expanded
     */
    @Override public boolean hit(int row, int column) {
        return change(Cause.POINTER, null, () -> point(row, column));
    }

    private boolean point(int row, int column) {
        cancelPress();
        if (active() && row >= 1 && row <= height && column == width - 1 && trackLength() > 0) {
            return trackPress(row);
        }
        if (!active() || row < 1 || row > height || column < 0 || row - 1 > LAST - first
                || first + (row - 1) >= boundary || !caps.indexed() && first + row > SIZE) {
            return false;
        }
        long position = first + (row - 1);
        Slot target = slot(position - position % SIZE);
        if (target == null || target.lease.snapshot().value() != null
                && position % SIZE >= target.lease.snapshot().value().entries().size()) {
            return false;
        }
        this.row = row - 1;
        if (mode == Mode.TREE && column == 0) {
            return expand();
        }
        return select();
    }

    /**
     * Begins a hit and captures the thumb only when the press reaches it.
     *
     * @param row content row including the header
     * @param column content column
     * @return whether the thumb is captured
     */
    @Override public boolean press(int row, int column) {
        hit(row, column);
        return grab >= 0;
    }

    /**
     * Completes an outstanding thumb gesture without an extra seek.
     *
     * @param row release row
     * @param column release column
     */
    @Override public void release(int row, int column) {
        stopDrag(Kind.DRAG_FINISHED);
    }

    /**
     * Completes a captured thumb gesture outside the collection. Without capture there is no transition.
     */
    @Override public void releaseOutside() {
        stopDrag(Kind.DRAG_FINISHED);
    }

    /**
     * Cancels active thumb capture without reversing applied movement. Only a captured gesture reports
     * DRAG_CANCELLED.
     */
    @Override public void cancelPress() {
        stopDrag(Kind.DRAG_CANCELLED);
    }

    /**
     * Cancels thumb capture when focus leaves the collection. An idle viewport emits no drag event.
     */
    @Override public void blur() {
        cancelPress();
    }

    private void stopDrag(Kind action) {
        if (grab >= 0) {
            change(action == Kind.DRAG_CANCELLED ? Cause.LIFECYCLE : Cause.POINTER, action, () -> {
                grab = -1;
                return true;
            });
        }
    }

    /**
     * Describes the collection position and state.
     *
     * @return current position and availability without exposing tokens
     */
    public String status() {
        if (resources.denied()) {
            return events.messages.text("data.denied");
        }
        Slot slot = focused();
        if (slot == null) {
            return blocked ? events.messages.text("data.window") : events.messages.text("data.hidden");
        }
        Resources.Snapshot<PageSource.Page> snapshot = slot.lease.snapshot();
        PageSource.Page page = snapshot.value();
        String position = caps.indexed() ? Long.toString(first + row)
                : events.messages.text("data.cursor") + (page != null && page.previous() != null ? " " + events.messages.text("data.previous") : "")
                + (page != null && page.next() != null ? " " + events.messages.text("data.next") : "");
        if (page != null && page.total().isPresent()) {
            position += "/" + page.total().getAsLong();
        }
        if (mode == Mode.TREE) {
            position = events.messages.format("data.depth", path.size(), position);
        }
        if (snapshot.state() == Resources.State.FAILED) {
            return events.messages.format("data.problem", position, events.messages.text("viewer." + snapshot.problem().name()));
        }
        if (snapshot.state() == Resources.State.LOADING) {
            return events.messages.format("data.status", position, events.messages.text(page == null ? "data.loading" : "data.stale"));
        }
        if (page != null && page.entries().isEmpty()) {
            return events.messages.format("data.status", position, events.messages.text("data.empty"));
        }
        if (blocked || caps.indexed() && height > LIMIT * SIZE - first % SIZE) {
            return events.messages.format("data.status", position, events.messages.text("data.limit"));
        }
        return position;
    }

    private void paintTrack(Canvas canvas) {
        if (trackLength() == 0) {
            return;
        }
        int start = thumbStart() + 2;
        int end = start + thumbSize();
        ScrollBar.TrackInk inks = canvas.scrollInk();
        for (int y = 1; y <= height; y++) {
            if (!canvas.visible(y, width - 1, 1)) {
                continue;
            }
            boolean thumb = y >= start && y < end;
            String glyph = switch (y) {
                case 1 -> canvas.glyph(Role.UP);
                default -> y == height ? canvas.glyph(Role.DOWN) : canvas.track(false, y, start, end);
            };
            canvas.scrollCell(y, width - 1, glyph, inks.cell(thumb));
        }
    }

    /**
     * Draws the status header and exposed rows from cached page snapshots.
     *
     * @param canvas clipped drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        if (canvas.visible(0, 0, canvas.box().width())) {
            paintHeader(canvas);
        }
        if (!active()) {
            return;
        }
        paintTrack(canvas);
        int bodyWidth = width - (trackLength() == 0 ? 0 : 1);
        String selected = selection.key();
        int limit = Math.min(height, (caps.indexed() ? LIMIT : 1) * SIZE - (int) (first % SIZE));
        limit = (int) Math.min(limit, Long.MAX_VALUE - first);
        long pageStart = -1;
        Resources.Snapshot<PageSource.Page> snapshot = null;
        for (int i = 0; i < limit; i++) {
            long position = first + i;
            if (!canvas.visible(i + 1, 0, bodyWidth)) {
                continue;
            }
            if (pageStart != position - position % SIZE) {
                pageStart = position - position % SIZE;
                Slot slot = slot(pageStart);
                if (slot == null) {
                    if (blocked) {
                        canvas.text(i + 1, events.messages.text("data.window"));
                    }
                    break;
                }
                snapshot = slot.lease.snapshot();
            }
            visits++;
            int index = (int) (position % SIZE);
            PageSource.Page page = snapshot.value();
            Entry entry = page != null && index < page.entries().size() ? page.entries().get(index) : null;
            if (page != null && entry == null && !canvas.legacy()) {
                break;
            }
            boolean chosen = entry != null && entry.key().equals(selected);
            boolean cursorRow = row == i && canvas.focused();
            View.Canvas line = recordLine(canvas, i + 1, bodyWidth, row == i, cursorRow, chosen);
            String marker = marker(line, row == i, chosen, snapshot.stale(), entry);
            line.text(0, marker);
            int start = marker.length();
            if (page == null) {
                line.text(0, start, snapshot.problem() == null ? events.messages.text("data.loading") : events.messages.format("data.retry", events.messages.text("viewer." + snapshot.problem().name())));
            } else if (entry == null) {
                break;
            } else if (cycle(entry)) {
                line.text(0, start, events.messages.text("data.cycle"));
            } else if (mode == Mode.TABLE) {
                paintColumns(line, start, bodyWidth, entry);
            } else {
                line.text(0, start, entry.cells().getFirst());
            }
        }
    }

    private void paintHeader(Canvas canvas) {
        if (canvas.legacy()) {
            Canvas heading = canvas.strip(0, 0, width, "columnHeader", canvas.focused() ? "focus" : "");
            heading.text(0, (canvas.focused() && !canvas.color() ? ">" : " ") + status());
            return;
        }
        String state = canvas.disabled() ? "disabled" : canvas.focused() ? "focus" : "";
        String role = canvas.monochrome() ? "columnHeader tableHeader monoFocus" : "columnHeader tableHeader";
        Canvas heading = canvas.strip(0, 0, width, role, state);
        String mark = canvas.disabled() ? "-" : canvas.focused() ? heading.glyph(Role.FOCUS) : " ";
        String text = status();
        Slot slot = focused();
        if (slot != null && slot.lease.snapshot().stale() && slot.lease.snapshot().state() == Resources.State.FAILED) {
            text += " Stale";
        }
        if (mode == Mode.TREE && !path.isEmpty() && !canvas.disabled()) {
            mark = canvas.glyph(Role.COLLAPSE);
        }
        heading.text(0, mark);
        int start = width - text.length();
        if (columns != null && start > 5 && hasCaptions()) {
            paintColumns(heading, 3, start - 1, null);
            heading.text(0, start, text);
        } else {
            heading.text(0, 1, text);
        }
    }

    private boolean hasCaptions() {
        for (int i = 0; i < widths.length; i++) {
            if (!columns.caption(i).isEmpty() || columns.direction(i) != Columns.Direction.NONE) {
                return true;
            }
        }
        return false;
    }

    private Canvas recordLine(Canvas canvas, int y, int bodyWidth, boolean current, boolean cursorRow, boolean chosen) {
        String state = cursorRow ? "focus" : chosen ? "selected" : "";
        String role = "record";
        if (!canvas.legacy()) {
            if (canvas.disabled()) {
                state = "disabled";
            } else if (cursorRow && chosen) {
                state = "focus selected";
            } else if (current && !chosen) {
                role = "record optionPreview";
            }
            if (canvas.monochrome()) {
                role += " monoFocus";
            }
        }
        return canvas.strip(y, 0, bodyWidth, role, state);
    }

    private String marker(Canvas line, boolean current, boolean chosen, boolean stale, Entry entry) {
        if (line.legacy()) {
            return (current && (line.focused() || !line.color()) ? ">" : " ")
                    + (chosen ? "*" : " ") + (stale ? "~" : "");
        }
        String focus = line.disabled() ? "-" : current && line.focused() ? line.glyph(Role.FOCUS) : " ";
        String selectionMark = chosen ? line.glyph(Role.COMMITTED) : current ? line.glyph(Role.PREVIEW) : " ";
        String branch = "";
        if (mode == Mode.TREE) {
            boolean descend = entry != null && path.size() < DEPTH && !cycle(entry);
            branch = line.glyph(descend ? Role.EXPAND : Role.LEAF);
        }
        return branch + focus + selectionMark + (stale ? "~" : " ");
    }

    private void paintColumns(Canvas line, int x, int limit, Entry entry) {
        boolean header = entry == null;
        int count = header ? widths.length : Math.min(widths.length, entry.cells().size());
        for (int j = 0; j < count && x < limit; j++) {
            int cells = Math.min(widths[j], limit - x);
            if (line.visible(0, x, cells)) {
                if (line.legacy()) {
                    line.text(0, x, cells, entry.cells().get(j));
                } else {
                    String text = header ? columns.caption(j) : entry.cells().get(j);
                    columns.draw(line, x, cells, j, text, header);
                }
            }
            x += widths[j];
            if (!line.legacy() && columns.rules() && j < count - 1 && x < limit) {
                line.text(0, x, line.glyph(Role.VERTICAL));
            }
            x++;
        }
    }

    /**
     * Releases the retained page leases and clears local navigation state.
     * The shared selection remains available to other views.
     */
    @Override public void close() {
        if (!closed) {
            closed = true;
            selection.detach(this);
            events.detach();
            observed = null;
            grab = -1;
            reset();
            invalidate = () -> {};
            changes = null;
        }
    }
}
