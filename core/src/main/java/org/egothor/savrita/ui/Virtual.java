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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import org.egothor.savrita.data.PageSource.Entry;
import org.egothor.savrita.data.PageSource.Request;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources.PageLease;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;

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
     * One stable key shared by related views in a single authorization scope.
     * A change in authorization scope invalidates the previous key.
     */
    public static final class Selection {
        private final Resources resources;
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
         * Clears selection after confirmed deletion or exclusion.
         * All views sharing this selection subsequently observe a null key.
         */
        public void clear() {
            key = null;
        }

        private void choose(String key) {
            epoch = resources.epoch();
            this.key = key;
        }
    }

    private record Slot(long offset, PageLease lease) {}
    private record Level(String parent, long first, int row, String cursor, List<String> history) {}

    private final Resources resources;
    private final PageSource source;
    private final PageSource.Capabilities caps;
    private final Selection selection;
    private final Mode mode;
    private final int[] widths;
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
        new Request(query, null, 0, null, SIZE);
        this.query = query;
        epoch = resources.epoch();
    }

    /**
     * Stores the callback used to request a redraw after a local change.
     *
     * @param invalidate owner-thread redraw signal
     */
    @Override public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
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
        width = box.width();
        int rows = box.width() == 0 ? 0 : Math.max(0, box.height() - 1);
        if (epoch != resources.epoch()) {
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
    }

    private void reset() {
        release();
        path.clear();
        history.clear();
        parent = null;
        cursor = null;
        first = 0;
        row = 0;
    }

    private void release() {
        for (Slot slot : slots) {
            slot.lease.close();
        }
        slots.clear();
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
            reset();
            this.query = query;
            if (active()) {
                reconcile();
            }
            invalidate.run();
        }
    }

    /**
     * Reloads visible pages, retaining same-query content when a second buffer fits.
     * An inactive view leaves its page state unchanged.
     */
    public void refresh() {
        if (active()) {
            for (Slot slot : slots) {
                slot.lease.reload(true);
            }
            invalidate.run();
        }
    }

    /**
     * Retries the failed page.
     *
     * @return true if the focused failed page was retried
     */
    public boolean retry() {
        Slot slot = focused();
        if (slot == null || slot.lease.snapshot().state() != Resources.State.FAILED || !slot.lease.reload(true)) {
            return false;
        }
        invalidate.run();
        return true;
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
        return position(offset);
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
        return navigate(true);
    }

    /**
     * Returns to the preceding page.
     *
     * @return true if a backward page movement was accepted
     */
    public boolean previous() {
        return navigate(false);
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
        Entry entry = current();
        if (mode != Mode.TREE || entry == null || cycle(entry) || path.size() == DEPTH) {
            return false;
        }
        path.push(new Level(parent, first, row, cursor, List.copyOf(history)));
        release();
        parent = entry.key();
        cursor = null;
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
        if (!active() || path.isEmpty()) {
            return false;
        }
        Level level = path.pop();
        release();
        parent = level.parent;
        cursor = level.cursor;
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
        Entry entry = current();
        if (entry == null || cycle(entry)) {
            return false;
        }
        selection.choose(entry.key());
        invalidate.run();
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
        return move(direction);
    }

    /**
     * Navigates the collection, selects the current row or retries a failed request.
     *
     * @param input focused event
     * @return true if the requested operation succeeded
     */
    @Override public boolean handle(Input input) {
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
        return width < 4 || height < 3 ? 0 : height - 2;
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
        if (!caps.indexed()) {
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
        if (grab < 0 || !active() || trackLength() == 0) {
            return;
        }
        if (caps.indexed() && dragMaximum > 0) {
            seekTrack(row - 2 - grab, dragMaximum);
        } else if (!caps.indexed() && row != dragStart) {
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
        grab = -1;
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
     * Describes the collection position and state.
     *
     * @return current position and availability without exposing tokens
     */
    public String status() {
        if (resources.denied()) {
            return "Denied";
        }
        Slot slot = focused();
        if (slot == null) {
            return blocked ? "Window limit" : "Hidden";
        }
        Resources.Snapshot<PageSource.Page> snapshot = slot.lease.snapshot();
        PageSource.Page page = snapshot.value();
        String position = caps.indexed() ? Long.toString(first + row)
                : "Cursor" + (page != null && page.previous() != null ? " prev" : "")
                + (page != null && page.next() != null ? " next" : "");
        if (page != null && page.total().isPresent()) {
            position += "/" + page.total().getAsLong();
        }
        if (mode == Mode.TREE) {
            position = "Depth " + path.size() + " " + position;
        }
        if (snapshot.state() == Resources.State.FAILED) {
            return position + " " + snapshot.problem() + " retry";
        }
        if (snapshot.state() == Resources.State.LOADING) {
            return position + (page == null ? " Loading" : " Stale");
        }
        if (page != null && page.entries().isEmpty()) {
            return position + " Empty";
        }
        if (blocked || caps.indexed() && height > LIMIT * SIZE - first % SIZE) {
            return position + " Window";
        }
        return position;
    }

    private void paintTrack(Canvas canvas) {
        if (trackLength() == 0) {
            return;
        }
        int start = thumbStart() + 2;
        int end = start + thumbSize();
        for (int y = 1; y <= height; y++) {
            if (!canvas.visible(y, width - 1, 1)) {
                continue;
            }
            boolean thumb = y >= start && y < end;
            View.Canvas cell = canvas.strip(y, width - 1, 1, thumb ? "thumb" : "track", "");
            String glyph = switch (y) {
                case 1 -> canvas.ascii() ? "^" : "▲";
                default -> y == height ? canvas.ascii() ? "v" : "▼"
                        : ScrollBar.glyph(canvas.ascii(), y, start, end);
            };
            cell.text(0, glyph);
        }
    }

    /**
     * Draws the status header and exposed rows from cached page snapshots.
     *
     * @param canvas clipped drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        if (canvas.visible(0, 0, canvas.box().width())) {
            View.Canvas heading = canvas.strip(0, 0, width, "columnHeader", canvas.focused() ? "focus" : "");
            heading.text(0, (canvas.focused() && !canvas.color() ? ">" : " ") + status());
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
                        canvas.text(i + 1, "Window limit");
                    }
                    break;
                }
                snapshot = slot.lease.snapshot();
            }
            visits++;
            int index = (int) (position % SIZE);
            PageSource.Page page = snapshot.value();
            Entry entry = page != null && index < page.entries().size() ? page.entries().get(index) : null;
            boolean chosen = entry != null && entry.key().equals(selected);
            boolean cursorRow = row == i && canvas.focused();
            String state = cursorRow ? "focus" : chosen ? "selected" : "";
            View.Canvas line = canvas.strip(i + 1, 0, bodyWidth, "record", state);
            String marker = (row == i && (canvas.focused() || !canvas.color()) ? ">" : " ") + (chosen ? "*" : " ");
            if (snapshot.stale()) {
                marker += "~";
            }
            line.text(0, marker);
            int start = marker.length();
            if (page == null) {
                line.text(0, 2, snapshot.problem() == null ? "Loading" : "Retry " + snapshot.problem());
            } else if (entry == null) {
                break;
            } else if (cycle(entry)) {
                line.text(0, start, "Invalid cycle");
            } else if (mode == Mode.TABLE) {
                int x = start;
                for (int j = 0; j < Math.min(widths.length, entry.cells().size()) && x < bodyWidth; j++) {
                    if (line.visible(0, x, widths[j])) {
                        line.text(0, x, widths[j], entry.cells().get(j));
                    }
                    x += widths[j] + 1;
                }
            } else {
                line.text(0, start, entry.cells().getFirst());
            }
        }
    }

    /**
     * Releases the retained page leases and clears local navigation state.
     * The shared selection remains available to other views.
     */
    @Override public void close() {
        closed = true;
        reset();
    }
}
