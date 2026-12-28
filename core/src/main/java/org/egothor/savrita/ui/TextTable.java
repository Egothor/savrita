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
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Small editable grid for local data. Large remote tables use Virtual.
 * The table copies up to 256 rows and 16 columns of single-line values.
 */
public class TextTable implements View {
    private final List<String> headers;
    private final List<List<String>> values = new ArrayList<>();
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
        readOnly = new boolean[headers.size()];
        headers.forEach(Controls::caption);
        for (List<String> cells : rows) {
            if (cells.size() != headers.size()) {
                throw new IllegalArgumentException("Ragged table");
            }
            cells.forEach(editor::set);
            values.add(new ArrayList<>(cells));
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
        widths = cells.length == 0 ? null : cells.clone();
        invalidate.run();
    }

    /**
     * Allows or prevents editing a column. Locking a cell cancels its draft.
     *
     * @param index zero-based column
     * @param locked true for read-only access
     * @throws IndexOutOfBoundsException for an invalid column
     */
    public void readOnly(int index, boolean locked) {
        readOnly[Objects.checkIndex(index, headers.size())] = locked;
        if (column == index && locked) {
            editing = false;
        }
        invalidate.run();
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
        values.add(index, new ArrayList<>(cells));
        if (anchorRow >= index) {
            anchorRow++;
        }
        if (row >= index) {
            row++;
        }
        invalidate.run();
    }

    /**
     * Copies the committed grid.
     *
     * @return immutable snapshot of committed cells
     */
    public List<List<String>> values() {
        return values.stream().map(List::copyOf).toList();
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
                .map(cells -> List.copyOf(cells.subList(start, end))).toList();
    }

    private boolean marked(int index, int col) {
        return anchorRow >= 0 && index >= Math.min(row, anchorRow) && index <= Math.max(row, anchorRow)
                && col >= Math.min(column, anchorColumn) && col <= Math.max(column, anchorColumn);
    }

    /**
     * Reads the first cell.
     *
     * @return leading committed cell without copying the complete table
     */
    public String firstValue() {
        return values.getFirst().getFirst();
    }

    /**
     * Fits the visible rows and columns around the current cell.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(Rect box) {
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
                View.Canvas cell = canvas.strip(y, start, Math.max(1, size - 1), y == 0 ? "columnHeader" : "record",
                        current && canvas.focused() ? "focus" : selected || current ? "selected" : "");
                String text = y == 0 ? headers.get(col) : values.get(index).get(col);
                if (current && editing) {
                    text = editor.lines(1, Math.max(1, size - 2), canvas.ascii(), false, true)[0];
                }
                cell.text(0, (current ? ">" : selected ? "*" : y == 0 && readOnly[col] ? "=" : " ") + text);
            }
        }
    }

    /**
     * Navigates cells, edits the current value or extends a selection.
     *
     * @param input focused keyboard or text event
     * @return true if the table handled the input
     */
    @Override public boolean handle(Input input) {
        if (editing) {
            if (input.key() == Key.ENTER) {
                values.get(row).set(column, editor.value);
                editing = false;
                return true;
            }
            if (input.key() == Key.ESCAPE) {
                editing = false;
                return true;
            }
            return editor.edit(input);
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
                editor.set(values.get(row).get(column));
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
        editing = false;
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
        if (!dragging) {
            anchorRow = -1;
        }
        row = top + y - 1;
        column = target;
        editing = false;
        return true;
    }

    /**
     * Starts a rectangular selection gesture at the clicked data cell.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     * @return true if the press began on a data cell
     */
    @Override public boolean press(int y, int x) {
        dragging = false;
        dragging = hit(y, x);
        return dragging;
    }

    /**
     * Extends the selection to the current pointer cell.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     */
    @Override public void drag(int y, int x) {
        if (dragging) {
            int startRow = row;
            int startColumn = column;
            if (hit(y, x) && anchorRow < 0 && (startRow != row || startColumn != column)) {
                anchorRow = startRow;
                anchorColumn = startColumn;
            }
        }
    }

    /**
     * Applies the final pointer position and ends the selection gesture.
     *
     * @param y row relative to the content origin
     * @param x column relative to the content origin
     */
    @Override public void release(int y, int x) {
        drag(y, x);
        dragging = false;
    }

    /**
     * Stops extending the selection when capture is lost.
     * The selected cells remain available after capture ends.
     */
    @Override public void cancelPress() {
        dragging = false;
    }
}
