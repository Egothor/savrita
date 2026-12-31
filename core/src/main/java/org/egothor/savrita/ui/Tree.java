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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Local expandable outline. The visible rows retain their ancestors.
 * For paged data use the drill-down tree in Virtual.
 */
public class Tree implements View, ScrollBar.Model {
    /**
     * Immutable branch or leaf.
     *
     * @param id unique stable identifier
     * @param label one-line caption
     * @param children ordered descendants, empty for a leaf
     */
    public record Item(String id, String label, List<Item> children) {
        /**
         * Copies the children and validates the caption.
         *
         * @throws IllegalArgumentException for an invalid identifier or caption
         * @throws NullPointerException for a null argument or child
         */
        public Item {
            Controls.caption(id);
            Controls.caption(label);
            if (label.indexOf('\n') >= 0 || label.indexOf('\r') >= 0 || children.size() > 256) {
                throw new IllegalArgumentException("Invalid tree item");
            }
            children = List.copyOf(children);
        }
    }

    /**
     * Describes changes to a local outline. Selection and the active node share an identity, while
     * expansion and viewport changes are independent.
     */
    public enum Kind {
        /**
         * The active and selected item changed. The active identity also identifies the selection.
         */
        SELECTED,
        /**
         * A branch opened and exposed descendants. The branch now contributes its visible children to the
         * outline.
         */
        EXPANDED,
        /**
         * A branch closed and hid descendants. Hidden descendants remain part of the tree.
         */
        COLLAPSED,
        /**
         * The visible range changed. The visible interval can change independently of the selected
         * identity.
         */
        VIEWPORT
    }

    /**
     * Bounded outline state.
     *
     * @param id stable selected item ID
     * @param expanded whether the selected item is open
     * @param range visible row count, page and offset
     */
    public record State(String id, boolean expanded, ScrollBar.Range range) {}

    /**
     * An outline change, without labels or descendants.
     *
     * @param source observed tree
     * @param target attachment or null when standalone
     * @param kind actual transition
     * @param before prior state
     * @param after resulting state
     * @param cause origin of the transition
     */
    public record Change(Tree source, Observation.Target target, Kind kind, State before, State after,
                         Observation.Cause cause) {}

    private record Row(Item item, int depth, int parent, boolean last) {}
    final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Change> changes;
    private Delivery.Signal<ScrollBar.RangeChange> ranges;
    private ScrollBar.ObservableModel model;
    private final List<Item> roots;
    private final Set<String> expanded = new HashSet<>();
    private final List<Row> rows = new ArrayList<>();
    private int selected;
    private int top;
    private int height;
    private int width;
    private Runnable invalidate = () -> {};

    /**
     * Builds a bounded outline with collapsed branches and the first root selected.
     *
     * @param roots one or more items with at most 256 total nodes and 16 levels
     * @throws IllegalArgumentException for duplicate IDs, an empty tree or exceeded bounds
     * @throws NullPointerException for null roots or items
     */
    public Tree(List<Item> roots) {
        this.roots = List.copyOf(roots);
        if (roots.isEmpty()) {
            throw new IllegalArgumentException("Expected a nonempty tree");
        }
        check(this.roots, 1, new HashSet<>());
        rebuild();
    }

    private static void check(List<Item> items, int depth, Set<String> ids) {
        for (Item item : items) {
            if (depth > 16 || ids.size() >= 256 || !ids.add(item.id)) {
                throw new IllegalArgumentException("Duplicate ID or tree limit exceeded");
            }
            check(item.children, depth + 1, ids);
        }
    }

    private void rebuild() {
        rows.clear();
        append(roots, 0, -1);
        reveal();
    }

    private void append(List<Item> items, int depth, int parent) {
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            int index = rows.size();
            rows.add(new Row(item, depth, parent, i == items.size() - 1));
            if (expanded.contains(item.id)) {
                append(item.children, depth + 1, index);
            }
        }
    }

    /**
     * Reads the current selection, expansion and range.
     *
     * @return bounded state of the outline
     */
    public State state() {
        String id = selected().id;
        return new State(id, expanded.contains(id), range());
    }

    /**
     * Observes selection, expansion and viewport changes on the owner thread.
     * Registration is idempotent and has no initial replay.
     *
     * @param listener non-consuming observer
     * @return subscription retired at detachment
     * @throws NullPointerException for a null listener
     */
    public Observation.Subscription observe(Consumer<Change> listener) {
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    /**
     * Shares this tree's vertical range with linked bars and observers.
     *
     * @return live model delegating to this tree
     */
    public ScrollBar.ObservableModel scrollModel() {
        if (model == null) {
            model = new ScrollBar.ObservableModel() {
                @Override public ScrollBar.Range range() {
                    return Tree.this.range();
                }

                @Override public void position(int position) {
                    Tree.this.position(position);
                }

                @Override public Observation.Subscription observeRange(Consumer<ScrollBar.RangeChange> listener) {
                    if (ranges == null) {
                        ranges = events.signal();
                    }
                    return ranges.subscribe(listener);
                }
            };
        }
        return model;
    }

    private State snapshot() {
        return changes != null && changes.active() || ranges != null && ranges.active() ? state() : null;
    }

    private void publish(State before, Kind action) {
        if (before == null) {
            return;
        }
        State after = state();
        if (action != null && changes != null && changes.active()) {
            changes.emit(new Change(this, events.target(), action, before, after, events.cause()));
        }
        if (!before.range.equals(after.range)) {
            if (changes != null && changes.active()) {
                changes.emit(new Change(this, events.target(), Kind.VIEWPORT, before, after, events.cause()));
            }
            if (ranges != null && ranges.active()) {
                ranges.emit(new ScrollBar.RangeChange(before.range, after.range, events.cause(), events.target()));
            }
        }
    }

    /**
     * Reads the current item, even if the viewport was scrolled away from it.
     *
     * @return selected item
     */
    public Item selected() {
        return rows.get(selected).item;
    }

    /**
     * Changes the selected branch's expansion state.
     *
     * @param open desired state
     * @return true if the visible tree changed
     */
    public boolean expand(boolean open) {
        Item item = selected();
        if (item.children.isEmpty() || open == expanded.contains(item.id)) {
            return false;
        }
        Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
        try {
            State before = snapshot();
            if (open) {
                expanded.add(item.id);
            } else {
                expanded.remove(item.id);
            }
            rebuild();
            publish(before, open ? Kind.EXPANDED : Kind.COLLAPSED);
            invalidate.run();
            return true;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Registers the redraw callback for selection and expansion changes.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override
    public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
    }

    /**
     * Updates the visible row count and keeps the selected item in view.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override
    public void update(Rect box) {
        if (width == box.width() && height == box.height()) {
            return;
        }
        Observation.Cause prior = events.begin(Observation.Cause.LAYOUT);
        try {
            State before = snapshot();
            width = box.width();
            if (height != box.height()) {
                height = box.height();
                reveal();
                publish(before, null);
            }
        } finally {
            events.end(prior);
        }
    }

    private int indent(Row row) {
        return Math.min(row.depth * 2, Math.max(0, width - 2));
    }

    private void reveal() {
        top = height == 0 ? 0 : Math.clamp(top, Math.max(0, selected - height + 1),
                Math.min(selected, Math.max(0, rows.size() - height)));
    }

    /**
     * Reports the scroll range of the current expanded outline.
     *
     * @return the current range in visible rows
     */
    @Override
    public ScrollBar.Range range() {
        return new ScrollBar.Range(rows.size(), height, top);
    }

    /**
     * Moves the first visible row without changing the selected item.
     *
     * @param position zero-based first visible row
     */
    @Override
    public void position(int position) {
        int next = Math.clamp(position, 0, range().maximum());
        if (next != top) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                State before = snapshot();
                top = next;
                publish(before, null);
                invalidate.run();
            } finally {
                events.end(prior);
            }
        }
    }

    private boolean select(int index) {
        int next = Math.clamp(index, 0, rows.size() - 1);
        State snapshot = snapshot();
        int before = top;
        boolean changed = next != selected;
        selected = next;
        reveal();
        if (changed || before != top) {
            publish(snapshot, changed ? Kind.SELECTED : null);
            invalidate.run();
            return true;
        }
        return false;
    }

    /**
     * Navigates the outline and expands or collapses the selected branch.
     *
     * @param input focused keyboard or text event
     * @return true if navigation or expansion changed the outline
     */
    @Override
    public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        Observation.Cause prior = events.begin(Observation.Cause.KEYBOARD);
        try {
            Row row = rows.get(selected);
            return switch (input.key()) {
                case UP -> select(selected - 1);
                case DOWN -> select(selected + 1);
                case HOME -> select(0);
                case END -> select(rows.size() - 1);
                case PAGE_UP -> select(selected - height);
                case PAGE_DOWN -> select(selected + height);
                case ENTER -> expand(!expanded.contains(row.item.id));
                case RIGHT -> expand(true) || expanded.contains(row.item.id) && select(selected + 1);
                case LEFT -> expand(false) || row.parent >= 0 && select(row.parent);
                default -> false;
            };
        } finally {
            events.end(prior);
        }
    }

    /**
     * Selects a visible item and toggles expansion when its marker is clicked.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if a visible item was hit
     */
    @Override
    public boolean hit(int row, int column) {
        if (row < 0 || row >= height || top + row >= rows.size() || column < 0 || column >= width) {
            return false;
        }
        Observation.Cause prior = events.begin(Observation.Cause.POINTER);
        try {
            select(top + row);
            if (column == indent(rows.get(selected))) {
                expand(!expanded.contains(selected().id));
            }
            return true;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Draws the visible outline with indentation, branch markers and selection state.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override
    public void paint(Canvas canvas) {
        for (int y = 0; y < height && y + top < rows.size(); y++) {
            if (!canvas.visible(y, 0, canvas.box().width())) {
                continue;
            }
            Row row = rows.get(y + top);
            boolean current = y + top == selected;
            if (canvas.legacy()) {
                String state = current ? canvas.focused() ? "focus" : "selected" : "";
                Canvas line = canvas.strip(y, 0, canvas.box().width(), "record", state);
                String marker = row.item.children.isEmpty() ? "." : expanded.contains(row.item.id) ? "-" : "+";
                line.text(0, indent(row), marker + " ");
                drawCaption(line, indent(row) + 2, row.item.label);
            } else {
                paintRow(canvas, y, row, current);
            }
        }
    }

    private void paintRow(Canvas canvas, int y, Row row, boolean current) {
        boolean focus = current && canvas.focused();
        String state = canvas.disabled() ? "disabled" : focus ? "focus selected" : current ? "selected" : "";
        String roleName = canvas.monochrome() ? "record monoFocus" : "record";
        Canvas line = canvas.strip(y, 0, canvas.box().width(), roleName, state);
        int indent = indent(row);
        Role role = row.item.children.isEmpty() ? Role.LEAF : expanded.contains(row.item.id) ? Role.COLLAPSE : Role.EXPAND;
        String marker = line.glyph(role);
        if (indent > 0) {
            connectors(line, row, indent, state);
        }
        line.text(0, indent, marker);
        String mark = canvas.disabled() ? "-" : focus ? line.glyph(Role.FOCUS)
                : current ? line.glyph(Role.COMMITTED) : " ";
        line.text(0, indent + 1, mark);
        drawCaption(line, indent + 2, row.item.label);
    }

    private void drawCaption(Canvas line, int start, String label) {
        int cells = line.box().width() - start;
        if (cells <= 0) {
            return;
        }
        if (Editor.cells(label, line.ascii()) > cells) {
            line.text(0, start, cells - 1, label);
            line.text(0, start + cells - 1, line.glyph(Role.NEXT));
        } else {
            line.text(0, start, cells, label);
        }
    }

    private void connectors(Canvas line, Row row, int indent, String state) {
        Canvas prefix = line.strip(0, 0, indent, "treeConnector", state);
        if (indent == row.depth * 2) {
            int parent = row.parent;
            while (parent >= 0) {
                Row ancestor = rows.get(parent);
                if (ancestor.depth > 0 && !ancestor.last) {
                    prefix.text(0, (ancestor.depth - 1) * 2, line.glyph(Role.TREE_VERTICAL));
                }
                parent = ancestor.parent;
            }
        }
        int start = Math.max(0, indent - 2);
        prefix.text(0, start, line.glyph(row.last ? Role.TREE_END : Role.TREE_BRANCH));
        if (indent >= 2) {
            prefix.text(0, indent - 1, line.glyph(Role.TREE_HORIZONTAL));
        }
    }
}
