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

import java.util.regex.Matcher;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Bounded edit state shared by standalone fields and the compact form.
 * The caret moves over grapheme boundaries within the 128-unit text limit.
 */
final class Editor {
    static final int LIMIT = 128;
    private final int[] offsets = new int[LIMIT + 1];
    private final byte[] widths = new byte[LIMIT];
    private final boolean multiline;
    private int maxLength = LIMIT;
    private int count;
    private int cursor;
    private int anchor = -1;
    private Display display;
    String value = "";
    private final char[] secret;
    private int length;
    private long revision;
    String warning;
    Messages messages = UiOptions.DEFAULT.messages();

    private record Display(int cursor, int height, int width, boolean narrow,
                           boolean masked, boolean focused, String[] lines, int[] starts, int row, int column) {}

    Editor() {
        this(false);
    }

    Editor(boolean multiline) {
        this(multiline, false);
    }

    Editor(boolean multiline, boolean confidential) {
        this.multiline = multiline;
        secret = confidential ? new char[LIMIT] : null;
    }

    void maxLength(int units) {
        if (units < 1 || units > LIMIT || units < (secret == null ? value.length() : length)) {
            throw new IllegalArgumentException("Invalid editor length limit");
        }
        maxLength = units;
    }

    long revision() {
        return revision;
    }

    boolean empty() {
        return secret == null ? value.isEmpty() : length == 0;
    }

    char[] copySecret() {
        return java.util.Arrays.copyOf(secret, length);
    }

    boolean matches(char[] snapshot) {
        return java.util.Arrays.equals(secret, 0, length, snapshot, 0, snapshot.length);
    }

    void setSecret(char[] text) {
        if (text.length > maxLength || !singleLine(text)) {
            throw new IllegalArgumentException("Invalid confidential input");
        }
        warning = null;
        if (!matches(text)) {
            destroy();
            System.arraycopy(text, 0, secret, 0, text.length);
            length = text.length;
            segmentSecret(length);
        }
        cursor = count;
    }

    void destroy() {
        java.util.Arrays.fill(secret, '\0');
        java.util.Arrays.fill(offsets, 0);
        java.util.Arrays.fill(widths, (byte) 0);
        display = null;
        lineLayout = null;
        warning = null;
        length = 0;
        cursor = 0;
        count = 0;
    }

    private static boolean singleLine(char[] text) {
        for (char unit : text) {
            if (unit == '\n' || unit == '\r') {
                return false;
            }
        }
        return true;
    }

    private void segmentSecret(int position) {
        display = null;
        lineLayout = null;
        revision++;
        count = 0;
        Matcher matcher = Cells.clusters(java.nio.CharBuffer.wrap(secret, 0, length));
        while (matcher.find()) {
            widths[count] = 1;
            offsets[++count] = matcher.end();
        }
        cursor = 0;
        while (offsets[cursor] < position) {
            cursor++;
        }
    }

    void insertSecret(char[] text) {
        rejected = false;
        if (text.length > maxLength - length || !singleLine(text)) {
            rejected = true;
            warning = messages.text("validation.invalid");
        } else if (text.length != 0) {
            int offset = offsets[cursor];
            System.arraycopy(secret, offset, secret, offset + text.length, length - offset);
            System.arraycopy(text, 0, secret, offset, text.length);
            length += text.length;
            warning = null;
            segmentSecret(offset + text.length);
        }
    }

    void set(String text) {
        if (secret != null) {
            throw new IllegalStateException("Use confidential operations");
        }
        if (text.length() > maxLength || text.indexOf('\r') >= 0 || !multiline && text.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Invalid length or line break");
        }
        replace(text, text.length());
    }

    private void replace(String text, int position) {
        anchor = -1;
        warning = null;
        if (!text.equals(value)) {
            display = null;
            lineLayout = null;
            value = text;
            revision++;
            count = 0;
            Matcher matcher = Cells.clusters(text);
            while (matcher.find()) {
                widths[count] = (byte) Cells.width(text, matcher.start(), matcher.end(), false);
                offsets[++count] = matcher.end();
            }
        }
        cursor = 0;
        while (offsets[cursor] < position) {
            cursor++;
        }
    }

    int caret() {
        return cursor;
    }

    int anchor() {
        return anchor;
    }

    boolean selected() {
        return secret == null && anchor >= 0 && anchor != cursor;
    }

    String selection() {
        return selected() ? value.substring(offsets[Math.min(anchor, cursor)], offsets[Math.max(anchor, cursor)]) : null;
    }

    boolean clipboardEdit(String text) {
        if (secret != null) {
            return false;
        }
        rejected = false;
        if (text == null) {
            anchor = 0;
            cursor = count;
            return true;
        }
        return insert(text);
    }

    void startSelection() {
        if (secret == null) {
            anchor = cursor;
        }
    }

    void clearSelection() {
        anchor = -1;
    }

    private boolean rejected;

    void resetRejection() {
        rejected = false;
    }

    int leftMarker() {
        return lineLayout.width > 0 ? 1 : 0;
    }

    boolean rejected() {
        return rejected;
    }

    boolean edit(Input input) {
        rejected = false;
        switch (input.key()) {
            case TEXT, PASTE_TEXT -> {
                if (secret != null) {
                    throw new IllegalArgumentException("Use confidential input");
                }
                insert(input.text());
            }
            case ENTER -> {
                if (!multiline) {
                    return false;
                }
                insert("\n");
            }
            case BACKSPACE -> eraseSelectionOr(Math.max(0, cursor - 1), cursor);
            case DELETE -> eraseSelectionOr(cursor, Math.min(count, cursor + 1));
            case LEFT -> cursor = Math.max(0, cursor - 1);
            case RIGHT -> cursor = Math.min(count, cursor + 1);
            case HOME -> cursor = start(cursor);
            case END -> cursor = end(cursor);
            case UP, DOWN -> {
                if (!multiline) {
                    return false;
                }
                vertical(input.key() == Key.UP ? -1 : 1);
            }
            case PASTE_LIMIT -> {
                rejected = true;
                warning = messages.text("editor.paste");
            }
            default -> {
                return false;
            }
        }
        if (!rejected && input.key() != Key.PASTE_LIMIT) {
            clearSelection();
        }
        return true;
    }

    private boolean insert(String text) {
        int first = offsets[selected() ? Math.min(cursor, anchor) : cursor];
        int last = offsets[selected() ? Math.max(cursor, anchor) : cursor];
        if (text.length() > maxLength - value.length() + last - first) {
            rejected = true;
            warning = messages.text("editor.limit");
        } else if (text.indexOf('\r') >= 0 || !multiline && text.indexOf('\n') >= 0) {
            rejected = true;
            warning = messages.text("editor.break");
        } else {
            replace(value.substring(0, first) + text + value.substring(last), first + text.length());
        }
        return !rejected;
    }

    private void eraseSelectionOr(int from, int to) {
        if (selected()) {
            erase(Math.min(anchor, cursor), Math.max(anchor, cursor));
        } else {
            erase(from, to);
        }
    }

    private void erase(int from, int to) {
        if (from != to) {
            if (secret == null) {
                replace(value.substring(0, offsets[from]) + value.substring(offsets[to]), offsets[from]);
            } else {
                int start = offsets[from];
                int end = offsets[to];
                System.arraycopy(secret, end, secret, start, length - end);
                int next = length - (end - start);
                java.util.Arrays.fill(secret, next, length, '\0');
                length = next;
                warning = null;
                segmentSecret(start);
            }
        }
    }

    private boolean newline(int index) {
        return multiline && value.charAt(offsets[index]) == '\n';
    }

    private int start(int index) {
        while (index > 0 && !newline(index - 1)) {
            index--;
        }
        return index;
    }

    private int end(int index) {
        while (index < count && !newline(index)) {
            index++;
        }
        return index;
    }

    private void vertical(int direction) {
        int first = start(cursor);
        int last = end(cursor);
        int column = cursor - first;
        if (direction < 0 && first > 0) {
            cursor = Math.min(first - 1, start(first - 1) + column);
        } else if (direction > 0 && last < count) {
            cursor = Math.min(end(last + 1), last + 1 + column);
        }
    }

    private int width(int index, boolean narrow) {
        return narrow ? 1 : widths[index];
    }

    private int columns(int first, int last, boolean narrow) {
        int width = 0;
        for (int i = first; i < last; i++) {
            width += width(i, narrow);
        }
        return width;
    }

    /**
     * Maximum width across the supported ASCII and limited Unicode profiles.
     *
     * @param text text to measure
     * @return maximum display width in terminal cells
     */
    static int cells(String text) {
        return cells(text, false);
    }

    // The ASCII profile substitutes a single question mark for each non-ASCII grapheme.
    static int cells(String text, boolean ascii) {
        return Cells.width(text, ascii);
    }

    void paintForm(org.egothor.savrita.render.Frame frame, org.egothor.savrita.layout.Rect box, boolean focused) {
        boolean narrow = frame.profile().ascii();
        int content = contentWidth(box.width(), narrow, focused);
        String text = padded(lines(1, content, narrow, false, focused)[0],
                frame.glyph(Role.PREVIOUS), frame.glyph(Role.NEXT));
        frame.text(box, 0, text, focused);
        if (caretRow(0)) {
            frame.invert(box, leftMarker() + display.column);
        }
    }

    boolean caretRow(int row) {
        return display != null && display.focused && row == display.row && display.column < display.width;
    }

    int caretColumn() {
        return display.column;
    }

    int caretWidth(boolean narrow) {
        return cursor == end(cursor) ? 1 : width(cursor, narrow);
    }

    /**
     * Keeps the insertion mark visible and clips only at grapheme boundaries.
     *
     * @param height available rows
     * @param width available columns
     * @param narrow whether every grapheme occupies one cell
     * @param masked whether to conceal the text
     * @param focused whether to draw the insertion mark
     * @return clipped display lines for the requested allocation
     */
    String[] lines(int height, int width, boolean narrow, boolean masked, boolean focused) {
        if (display != null && display.cursor == cursor && display.height == height
                && display.width == width && display.narrow == narrow
                && display.masked == masked && display.focused == focused) {
            return display.lines;
        }
        int first = start(cursor);
        int row = 0;
        while (first > 0 && row + 1 < height) {
            first = start(first - 1);
            row++;
        }
        String[] lines = new String[Math.min(height, count + 1)];
        int[] starts = new int[lines.length];
        int column = 0;
        for (int i = 0; i < lines.length; i++) {
            int last = end(first);
            int mark = i == row ? cursor : first;
            Slice visible = slice(first, last, mark, width, narrow, focused && i == row);
            starts[i] = visible.start;
            lines[i] = display(visible.start, visible.end, masked);
            if (i == row) {
                column = columns(visible.start, cursor, narrow);
            }
            if (last == count) {
                break;
            }
            first = last + 1;
        }
        display = new Display(cursor, height, width, narrow, masked, focused, lines, starts, row, column);
        return lines;
    }

    private record Slice(int start, int end) {}
    private record LineLayout(int caret, int width, boolean narrow, boolean focused,
                              int content, int offset, Slice visible) {}
    private LineLayout lineLayout;

    private Slice slice(int columns, boolean narrow, boolean focused) {
        return slice(0, count, cursor, columns, narrow, focused);
    }

    private Slice slice(int first, int last, int mark, int columns, boolean narrow, boolean focused) {
        int needed = focused ? caretWidth(narrow) : 0;
        int available = columns - needed;
        int left = mark;
        int right = mark;
        while (left > first && available >= width(left - 1, narrow)) {
            available -= width(--left, narrow);
        }
        if (focused && mark < last && needed <= columns) {
            right++;
        }
        while (right < last && available >= width(right, narrow)) {
            available -= width(right++, narrow);
        }
        return new Slice(left, right);
    }

    // Both margins remain reserved even when the entire value fits.
    private int contentWidth(int width, boolean narrow, boolean focused) {
        if (lineLayout != null && lineLayout.caret == cursor && lineLayout.width == width
                && lineLayout.narrow == narrow && lineLayout.focused == focused) {
            return lineLayout.content;
        }
        int content = Math.max(0, width - 2);
        Slice visible = slice(content, narrow, focused);
        int offset = columns(0, visible.start, narrow);
        lineLayout = new LineLayout(cursor, width, narrow, focused, content, offset, visible);
        return content;
    }

    int viewport(int width, boolean narrow, boolean focused) {
        if (width <= 0) {
            return 0;
        }
        contentWidth(width, narrow, focused);
        return lineLayout.offset;
    }

    String line(View.Canvas canvas, int width, boolean masked) {
        boolean narrow = canvas.ascii() || masked;
        boolean focused = canvas.focused();
        int content = contentWidth(width, narrow, focused);
        String text = lines(1, content, narrow, masked, focused)[0];
        return padded(text, canvas.glyph(Role.PREVIOUS), canvas.glyph(Role.NEXT));
    }

    private String padded(String text, String previous, String next) {
        Slice visible = lineLayout.visible;
        String left = visible.start > 0 ? previous : " ";
        String right = visible.end < count ? next : " ";
        if (lineLayout.width < 2) {
            return lineLayout.width == 0 ? "" : visible.start > 0 ? left : right;
        }
        // The frame already supplies blank cells. Avoid filling a wide allocation
        // with a string that exceeds the frame's per-call text limit.
        if (visible.end == count) {
            return left + text;
        }
        int used = columns(visible.start, visible.end, lineLayout.narrow);
        return left + text + " ".repeat(lineLayout.content - used) + right;
    }

    // Navigate only on an exposed marker. Dragging uses the normal selection mapping.
    boolean navigateMarker(int column) {
        if (lineLayout == null || lineLayout.width == 0) {
            return false;
        }
        if (column == 0 && lineLayout.visible.start > 0) {
            return edit(new Input(Key.LEFT));
        }
        if (column == lineLayout.width - 1 && lineLayout.visible.end < count) {
            return edit(new Input(Key.RIGHT));
        }
        return false;
    }

    void place(int row, int column) {
        if (display == null || row < 0 || row >= display.lines.length || display.lines[row] == null) {
            return;
        }
        int index = display.starts[row];
        int last = end(index);
        int remaining = Math.max(0, column);
        if (display.height == 1 && lineLayout != null && display.width == lineLayout.content) {
            last = lineLayout.visible.end;
        }
        while (index < last && remaining >= width(index, display.narrow)) {
            remaining -= width(index++, display.narrow);
        }
        cursor = index;
    }

    void paintSelection(View.Canvas canvas, int y, int x, int displayRow) {
        if (selected() && display != null && displayRow < display.starts.length) {
            int first = display.starts[displayRow];
            int end = offsets[first] + display.lines[displayRow].length();
            int last = first;
            while (offsets[last] < end) {
                last++;
            }
            paintSelection(canvas, y, x, first, last, display.narrow);
        }
    }

    void paintMemoSelection(View.Canvas canvas, int row, int left, boolean narrow) {
        if (selected()) {
            int first = lineStart(row);
            paintSelection(canvas, 0, -left, first, end(first), narrow);
        }
    }

    private void paintSelection(View.Canvas canvas, int y, int x, int first, int last, boolean narrow) {
        int start = Math.max(first, Math.min(anchor, cursor));
        int stop = Math.min(last, Math.max(anchor, cursor));
        int column = x + columns(first, start, narrow);
        for (int i = start; i < stop; i++) {
            if (i != cursor && column >= 0 && column + width(i, narrow) <= canvas.box().width()) {
                canvas.caret(y, column);
            }
            column += width(i, narrow);
        }
    }

    int lineCount() {
        int lines = 1;
        for (int i = 0; i < count; i++) {
            if (newline(i)) {
                lines++;
            }
        }
        return lines;
    }

    private int lineStart(int row) {
        int index = 0;
        while (row-- > 0 && end(index) < count) {
            index = end(index) + 1;
        }
        return index;
    }

    int cursorRow() {
        int row = 0;
        for (int i = 0; i < cursor; i++) {
            if (newline(i)) {
                row++;
            }
        }
        return row;
    }

    int cursorColumn(boolean narrow) {
        return columns(start(cursor), cursor, narrow);
    }

    int longestLine(boolean narrow) {
        int longest = 0;
        int first = 0;
        while (true) {
            int last = end(first);
            longest = Math.max(longest, columns(first, last, narrow));
            if (last == count) {
                return longest;
            }
            first = last + 1;
        }
    }

    String memoLine(int row) {
        int first = lineStart(row);
        return display(first, end(first), false);
    }

    void memoPlace(int row, int column, boolean narrow) {
        int index = lineStart(row);
        int last = end(index);
        while (index < last && column >= width(index, narrow)) {
            column -= width(index++, narrow);
        }
        cursor = index;
    }

    private String display(int first, int last, boolean masked) {
        return masked || secret != null ? "*".repeat(last - first) : value.substring(offsets[first], offsets[last]);
    }
}
