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
import java.util.Arrays;
import java.util.Objects;
import java.util.List;
import java.util.function.Consumer;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Small editable grid for local data. Large remote tables use Virtual.
 * The table copies up to 256 rows and 16 columns of single-line values.
 */
public class TextTable implements View {
    /**
     * Distinguishes grid navigation, editing and structural changes. Committing a draft can succeed without
     * changing the original cell value.
     */
    public enum Kind {
        /**
         * The active cell or its row position changed. The active position can move independently of the
         * marked rectangle.
         */
        ACTIVE,
        /**
         * The rectangular selection changed. The resulting rectangle identifies the selected cells.
         */
        SELECTION,
        /**
         * An editable cell entered draft mode. The draft holds the proposed value until acceptance.
         */
        EDIT_STARTED,
        /**
         * Enter accepted the draft, even if its value was unchanged. The edit session has ended
         * successfully.
         */
        EDIT_COMMITTED,
        /**
         * An uncommitted draft was discarded. The original cell remains unchanged.
         */
        EDIT_CANCELLED,
        /**
         * A new record was inserted. The grid now includes the new record.
         */
        INSERTED,
        /**
         * Widths, access or presentation metadata changed. The resulting metadata describes the current
         * columns.
         */
        COLUMNS,
        /**
         * The visible allocation changed. The snapshot describes the visible allocation without cell
         * contents.
         */
        VIEWPORT
    }

    /**
     * Stable cell identity and current position.
     *
     * @param rowId table-local identity assigned once at insertion
     * @param row zero-based position
     * @param column zero-based column
     */
    public record Cell(int rowId, int row, int column) {}

    /**
     * Opposite corners of the inclusive marked rectangle.
     *
     * @param anchor starting cell
     * @param active moving endpoint
     */
    public record Selection(Cell anchor, Cell active) {}

    /**
     * Current grid state, without cell values.
     *
     * @param active active cell
     * @param selection marked rectangle or null
     * @param editing whether a draft is open
     * @param rows number of local records
     * @param top first visible row
     * @param left first visible column
     * @param height allocated data rows
     * @param width allocated cells
     * @param columns immutable display metadata
     * @param widths fixed widths or empty for automatic layout
     * @param locked read-only column indices
     */
    public record State(Cell active, Selection selection, boolean editing, int rows, int top, int left,
                        int height, int width, Columns columns, List<Integer> widths, List<Integer> locked) {
        /**
         * Copies the fixed widths and locked column indices. Later changes to the caller’s lists cannot
         * alter this snapshot.
         */
        public State {
            widths = List.copyOf(widths);
            locked = List.copyOf(locked);
        }
    }

    /**
     * One grid milestone. Cell contents remain accessible only through the explicit data methods.
     *
     * @param source observed grid
     * @param target attachment or null when standalone
     * @param kind actual transition
     * @param before prior state
     * @param after resulting state
     * @param inserted first cell of an inserted row or null
     * @param cause origin of the transition
     */
    public record Change(TextTable source, Observation.Target target, Kind kind, State before, State after,
                         Cell inserted, Observation.Cause cause) {}

    private record Row(int id, List<String> cells) {}
    final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Change> changes;
    private Columns columns;
    private List<Integer> fixed = List.of();
    private List<Integer> lockedColumns = List.of();
    private final List<String> headers;
    private final List<Row> values = new ArrayList<>();
    private final Editor editor = new Editor();
    private int row;
    private int anchorRow = -1;
    private int anchorColumn;
    private boolean dragging;
    private int column;
    private int top;
    private int left;
    private int height;
    private int width;
    private int cellWidth;
    private boolean editing;
    private final boolean[] readOnly;
    private int[] widths;
    private int available;
    private Runnable invalidate = () -> {};

    /**
     * Copies a rectangular table with up to 256 rows and 16 columns.
     *
     * @param headers column captions
     * @param rows nonempty rectangular rows with single-line values up to 128 units
     * @throws IllegalArgumentException for invalid dimensions, captions, cell text or inconsistent row lengths
     * @throws NullPointerException for a null list, row, header or cell
     */
    public TextTable(List<String> headers, List<? extends List<String>> rows) {
        if (headers.isEmpty() || headers.size() > 16 || rows.isEmpty() || rows.size() > 256) {
            throw new IllegalArgumentException("Invalid grid dimensions");
        }
        this.headers = List.copyOf(headers);
        columns = new Columns(headers.size());
        readOnly = new boolean[headers.size()];
        headers.forEach(Controls::caption);
        for (List<String> cells : rows) {
            if (cells.size() != headers.size()) {
                throw new IllegalArgumentException("Ragged table");
            }
            cells.forEach(editor::set);
            values.add(new Row(values.size() + 1, new ArrayList<>(cells)));
        }
    }

    /**
     * Reads the current position, selection and layout without copying any data rows.
     *
     * @return bounded grid state
     */
    public State state() {
        Cell active = cell(row, column);
        Selection selection = anchorRow < 0 ? null : new Selection(cell(anchorRow, anchorColumn), active);
        return new State(active, selection, editing, values.size(), top, left, height, available,
                columns, fixed, lockedColumns);
    }

    private Cell cell(int index, int col) {
        return new Cell(values.get(index).id, index, col);
    }

    /**
     * Observes grid changes on the owner thread. Registration is idempotent and has no initial replay.
     * The event describes only the source’s own changes. Reading the current state does not register or
     * replay a transition. Close the registration on the owner thread. Detachment retires it.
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

    private State snapshot() {
        return changes != null && changes.active() ? state() : null;
    }

    private void emit(Kind kind, State before, State after, Cell inserted) {
        changes.emit(new Change(this, events.target(), kind, before, after, inserted, events.cause()));
    }

    private void publish(State before, Kind action, int inserted) {
        if (before == null) {
            return;
        }
        State after = state();
        if (action != null) {
            emit(action, before, after, inserted < 0 ? null : cell(inserted, 0));
        }
        if (before.editing && !editing && action != Kind.EDIT_COMMITTED) {
            emit(Kind.EDIT_CANCELLED, before, after, null);
        }
        if (!before.active.equals(after.active)) {
            emit(Kind.ACTIVE, before, after, null);
        }
        if (!Objects.equals(before.selection, after.selection)) {
            emit(Kind.SELECTION, before, after, null);
        }
        if (!before.editing && editing) {
            emit(Kind.EDIT_STARTED, before, after, null);
        }
        if (before.top != top || before.left != left || before.height != height || before.width != available) {
            emit(Kind.VIEWPORT, before, after, null);
        }
    }

    /**
     * Sets display metadata. Empty captions retain the original headings.
     * A sort indicator describes an order established by the application.
     *
     * @param metadata alignment, rules, captions and sort indicator
     * @throws IllegalArgumentException for an incompatible column count
     * @throws NullPointerException for null metadata
     */
    public void columns(Columns metadata) {
        if (metadata.count() != headers.size()) {
            throw new IllegalArgumentException("Expected one descriptor per column");
        }
        if (!columns.equals(metadata)) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                State before = snapshot();
                columns = metadata;
                publish(before, Kind.COLUMNS, -1);
                invalidate.run();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Registers the redraw callback for programmatic table changes.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override
    public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
    }

    /**
     * Assigns fixed widths including the marker and separator cells.
     * With no arguments the grid returns to automatic equal widths.
     *
     * @param cells one width of 3 through 128 cells per column, or no widths
     * @throws IllegalArgumentException for an invalid width or count
     */
    public void widths(int... cells) {
        if (cells.length != 0 && (cells.length != headers.size()
                || Arrays.stream(cells).anyMatch(size -> size < 3 || size > 128))) {
            throw new IllegalArgumentException("Expected 3–128 cells per column");
        }
        List<Integer> next = Arrays.stream(cells).boxed().toList();
        if (!fixed.equals(next)) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                State before = snapshot();
                widths = cells.length == 0 ? null : cells.clone();
                fixed = next;
                publish(before, Kind.COLUMNS, -1);
                invalidate.run();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Allows or prevents editing a column. Locking a cell cancels its draft.
     *
     * @param index zero-based column
     * @param locked true for read-only access
     * @throws IndexOutOfBoundsException for an invalid column
     */
    public void readOnly(int index, boolean locked) {
        if (readOnly[Objects.checkIndex(index, headers.size())] != locked) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                State before = snapshot();
                readOnly[index] = locked;
                lockedColumns = java.util.stream.IntStream.range(0, headers.size())
                        .filter(i -> readOnly[i]).boxed().toList();
                if (column == index && locked) {
                    editing = false;
                }
                publish(before, Kind.COLUMNS, -1);
                invalidate.run();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Inserts a validated copy of a row and keeps the selected record in place.
     *
     * @param index insertion position, including the end
     * @param cells one single-line value per column
     * @throws IllegalArgumentException for an invalid row or a full grid
     * @throws IndexOutOfBoundsException for an invalid insertion index
     */
    public void insert(int index, List<String> cells) {
        Objects.checkIndex(index, values.size() + 1);
        if (values.size() == 256 || cells.size() != headers.size()) {
            throw new IllegalArgumentException("Invalid grid dimensions");
        }
        Editor check = new Editor();
        cells.forEach(check::set);
        Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
        try {
            State before = snapshot();
            values.add(index, new Row(values.size() + 1, new ArrayList<>(cells)));
            if (anchorRow >= index) {
                anchorRow++;
            }
            if (row >= index) {
                row++;
            }
            publish(before, Kind.INSERTED, index);
            invalidate.run();
        } finally {
            events.end(prior);
        }
    }

    /**
     * Copies the committed grid.
     *
     * @return immutable snapshot of committed cells
     */
    public List<List<String>> values() {
        return values.stream().map(record -> List.copyOf(record.cells)).toList();
    }

    /**
     * Copies the marked rectangle in row-major order, including read-only cells.
     * Space starts or clears a range. Navigation extends it from the anchor.
     * A pointer drag marks a range. A plain click clears the previous range.
     *
     * @return immutable committed cells, or an empty list in cursor mode
     */
    public List<List<String>> selection() {
        if (anchorRow < 0) {
            return List.of();
        }
        int start = Math.min(column, anchorColumn);
        int end = Math.max(column, anchorColumn) + 1;
        return values.subList(Math.min(row, anchorRow), Math.max(row, anchorRow) + 1).stream()
                .map(record -> List.copyOf(record.cells.subList(start, end))).toList();
    }

    private boolean marked(int index, int col) {
        return anchorRow >= 0 && index >= Math.min(row, anchorRow) && index <= Math.max(row, anchorRow)
                && col >= Math.min(column, anchorColumn) && col <= Math.max(column, anchorColumn);
    }

    /**
     * Reads the upper left committed cell of the selection in constant time.
     *
     * @return selected value or null when no range is marked
     */
    public String firstSelected() {
        return anchorRow < 0 ? null : values.get(Math.min(row, anchorRow)).cells.get(Math.min(column, anchorColumn));
    }

    /**
     * Reads the first cell.
     *
     * @return leading committed cell without copying the complete table
     */
    public String firstValue() {
        return values.getFirst().cells.getFirst();
    }

    /**
     * Fits the visible rows and columns around the current cell.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(Rect box) {
        Observation.Cause prior = events.begin(Observation.Cause.LAYOUT);
        try {
            State before = snapshot();
            fit(box);
            publish(before, null, -1);
        } finally {
            events.end(prior);
        }
    }

    private void fit(Rect box) {
        height = Math.max(1, box.height() - 1);
        available = box.width();
        width = Math.max(1, box.width() / 10);
        width = Math.min(width, headers.size());
        cellWidth = Math.max(1, box.width() / width);
        top = Math.clamp(top, Math.max(0, row - height + 1), row);
        left = Math.clamp(left, Math.max(0, column - width + 1), column);
        if (widths != null) {
            int span = widths[column];
            left = column;
            while (left > 0 && span + widths[left - 1] <= available) {
                span += widths[--left];
            }
            width = headers.size() - left;
        }
    }

    private int size(int index) {
        return widths == null ? cellWidth : widths[index];
    }

    /**
     * Draws the headers and visible cells, including the active editor or selection.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override public void paint(Canvas canvas) {
        for (int y = 0; y <= height && y < canvas.box().height(); y++) {
            int index = top + y - 1;
            if (index >= values.size()) {
                break;
            }
            int offset = 0;
            for (int col = left; col < Math.min(headers.size(), left + width) && offset < available; col++) {
                int start = offset;
                int size = Math.min(size(col), available - start);
                offset += size;
                if (!canvas.visible(y, start, size)) {
                    continue;
                }
                boolean current = y > 0 && index == row && col == column;
                boolean selected = y > 0 && marked(index, col);
                String text = y == 0 ? headers.get(col) : values.get(index).cells.get(col);
                if (current && editing) {
                    text = editor.line(canvas, Math.max(0, size - 2), false);
                }
                if (canvas.legacy()) {
                    Canvas cell = canvas.strip(y, start, Math.max(1, size - 1), y == 0 ? "columnHeader" : "record",
                            current && canvas.focused() ? "focus" : selected || current ? "selected" : "");
                    cell.text(0, current ? ">" : selected ? "*" : y == 0 && readOnly[col] ? "=" : " ");
                    if (current && editing) {
                        cell.text(0, 1, text);
                        if (editor.caretRow(0)) {
                            cell.caret(0, 1 + editor.leftMarker() + editor.caretColumn());
                        }
                    } else {
                        if (y == 0 && !columns.caption(col).isEmpty()) {
                            text = columns.caption(col);
                        }
                        columns.draw(cell, 1, size - 2, col, text, y == 0);
                    }
                } else {
                    paintCell(canvas, y, start, size, col, text, current, selected);
                }
                if (y == 0 && col == left && left > 0) {
                    canvas.text(0, start, canvas.glyph(Role.PREVIOUS));
                }
                if (y == 0 && offset == available && (col + 1 < headers.size() || size < size(col))) {
                    canvas.text(0, offset - 1, canvas.glyph(Role.NEXT));
                }
            }
        }
    }

    private void paintCell(Canvas canvas, int y, int start, int size, int col, String text,
                           boolean current, boolean selected) {
        boolean header = y == 0;
        boolean draft = current && editing;
        boolean focus = current && canvas.focused();
        String state = canvas.disabled() ? "disabled" : selected && focus ? "focus selected"
                : selected ? "selected" : focus ? "focus" : "";
        String role = header ? "columnHeader tableHeader" : draft ? "fieldValue"
                : canvas.monochrome() ? "record monoFocus" : "record";
        Canvas cell = canvas.strip(y, start, size, role, state);
        String mark = canvas.disabled() ? "-" : draft ? cell.glyph(Role.FOCUS) : current ? cell.glyph(Role.FOCUS)
                : selected ? cell.glyph(Role.COMMITTED) : header && readOnly[col] ? "=" : " ";
        cell.text(0, mark);
        if (header && !columns.caption(col).isEmpty()) {
            text = columns.caption(col);
        }
        if (size > 2) {
            if (draft) {
                View.Canvas target = cell.strip(0, 1, size - 2, role, state);
                target.text(0, text);
                if (editor.caretRow(0)) {
                    target.caret(0, editor.leftMarker() + editor.caretColumn());
                }
            } else {
                columns.draw(cell, 1, size - 2, col, text, header);
            }
        }
        if (size > 1 && columns.rules()) {
            cell.text(0, size - 1, cell.glyph(Role.VERTICAL));
        }
    }

    /**
     * Navigates cells, edits the current value or extends a selection.
     *
     * @param input focused keyboard or text event
     * @return true if the table handled the input
     */
    @Override public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        Observation.Cause prior = events.begin(Observation.Cause.KEYBOARD);
        try {
            if (editing && input.key() != Key.ENTER && input.key() != Key.ESCAPE) {
                return editor.edit(input);
            }
            State before = snapshot();
            boolean handled = navigate(input);
            if (handled) {
                boolean commit = before != null && before.editing && input.key() == Key.ENTER;
                publish(before, commit ? Kind.EDIT_COMMITTED : null, -1);
            }
            return handled;
        } finally {
            events.end(prior);
        }
    }

    private boolean navigate(Input input) {
        if (editing) {
            if (input.key() == Key.ENTER) {
                values.get(row).cells.set(column, editor.value);
                editing = false;
                return true;
            }
            editing = false;
            return true;
        }
        switch (input.key()) {
            case TEXT -> {
                if (!" ".equals(input.text())) {
                    return false;
                }
                anchorRow = anchorRow < 0 ? row : -1;
                anchorColumn = column;
            }
            case ENTER -> {
                if (readOnly[column]) {
                    return true;
                }
                anchorRow = -1;
                editor.set(values.get(row).cells.get(column));
                editing = true;
            }
            case LEFT -> column = Math.max(0, column - 1);
            case RIGHT -> column = Math.min(headers.size() - 1, column + 1);
            case UP -> row = Math.max(0, row - 1);
            case DOWN -> row = Math.min(values.size() - 1, row + 1);
            case PAGE_UP -> row = Math.max(0, row - height);
            case PAGE_DOWN -> row = Math.min(values.size() - 1, row + height);
            default -> { return false; }
        }
        return true;
    }

    /**
     * Discards the uncommitted edit when focus leaves the table.
     * The previously committed value remains in the cell.
     */
    @Override public void blur() {
        if (editing) {
            Observation.Cause prior = events.begin(Observation.Cause.LIFECYCLE);
            try {
                State before = snapshot();
                editing = false;
                publish(before, null, -1);
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Selects the clicked data cell and leaves editing mode.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     * @return true if a data cell was hit
     */
    @Override public boolean hit(int y, int x) {
        if (y < 1 || y > height || top + y > values.size() || x < 0 || x >= available || width == 0) {
            return false;
        }
        int target = left;
        while (target < headers.size() && target < left + width && x >= size(target)) {
            x -= size(target++);
        }
        if (target >= headers.size() || target >= left + width) {
            return false;
        }
        Observation.Cause prior = events.begin(Observation.Cause.POINTER);
        try {
            State before = snapshot();
            int next = top + y - 1;
            if (!dragging) {
                anchorRow = -1;
            } else if (anchorRow < 0 && (row != next || column != target)) {
                anchorRow = row;
                anchorColumn = column;
            }
            row = next;
            column = target;
            editing = false;
            publish(before, null, -1);
            return true;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Starts a rectangular selection gesture at the clicked data cell.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     * @return true if the press began on a data cell
     */
    @Override public boolean press(int y, int x) {
        Observation.Cause prior = events.begin(Observation.Cause.POINTER);
        try {
            dragging = false;
            dragging = hit(y, x);
            return dragging;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Extends the selection to the current pointer cell.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     */
    @Override public void drag(int y, int x) {
        if (dragging) {
            hit(y, x);
        }
    }

    /**
     * Applies the final pointer position and ends the selection gesture.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     */
    @Override public void release(int y, int x) {
        Observation.Cause prior = events.begin(Observation.Cause.POINTER);
        try {
            drag(y, x);
            dragging = false;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Stops extending the selection when capture is lost.
     * The selected cells remain available after capture ends.
     */
    @Override public void cancelPress() {
        dragging = false;
    }
}
