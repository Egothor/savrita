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

import java.util.regex.Pattern;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Bounded edit state shared by standalone fields and the compact form.
 * The caret moves over grapheme boundaries within the 128-unit text limit.
 */
final class Editor {
    private static final Pattern GRAPHEMES = Pattern.compile("\\X");
    static final int LIMIT = 128;
    private final int[] offsets = new int[LIMIT + 1];
    private final boolean multiline;
    private int count;
    private int cursor;
    private Display display;
    String value = "";
    String warning;

    private record Display(int cursor, int height, int width, boolean narrow,
                           boolean masked, boolean focused, String[] lines) {}

    Editor() {
        this(false);
    }

    Editor(boolean multiline) {
        this.multiline = multiline;
    }

    void set(String text) {
        if (text.length() > LIMIT || text.indexOf('\r') >= 0 || !multiline && text.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Expected up to 128 units with permitted line breaks");
        }
        replace(text, text.length());
    }

    private void replace(String text, int position) {
        warning = null;
        if (!text.equals(value)) {
            display = null;
            value = text;
            count = 0;
            java.util.regex.Matcher matcher = GRAPHEMES.matcher(text);
            while (matcher.find()) {
                offsets[++count] = matcher.end();
            }
        }
        cursor = 0;
        while (offsets[cursor] < position) {
            cursor++;
        }
    }

    boolean edit(Input input) {
        switch (input.key()) {
            case TEXT -> insert(input.text());
            case ENTER -> {
                if (!multiline) {
                    return false;
                }
                insert("\n");
            }
            case BACKSPACE -> erase(Math.max(0, cursor - 1), cursor);
            case DELETE -> erase(cursor, Math.min(count, cursor + 1));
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
            case PASTE_LIMIT -> warning = "Paste discarded";
            default -> {
                return false;
            }
        }
        return true;
    }

    private void insert(String text) {
        if (text.length() > LIMIT - value.length()) {
            warning = "Input limit";
        } else if (text.indexOf('\r') >= 0 || !multiline && text.indexOf('\n') >= 0) {
            warning = "Invalid line break";
        } else {
            int offset = offsets[cursor];
            replace(value.substring(0, offset) + text + value.substring(offset), offset + text.length());
        }
    }

    private void erase(int from, int to) {
        if (from != to) {
            replace(value.substring(0, offsets[from]) + value.substring(offsets[to]), offsets[from]);
        }
    }

    private boolean newline(int index) {
        return value.charAt(offsets[index]) == '\n';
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
        return narrow ? 1 : cells(value, offsets[index], offsets[index + 1]);
    }

    private static int cells(String text, int start, int end) {
        char first = text.charAt(start);
        return first >= 0x4e00 && first <= 0x9fff && end == start + 1 ? 2 : 1;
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
        int width = 0;
        java.util.regex.Matcher matcher = GRAPHEMES.matcher(text);
        while (matcher.find()) {
            width += ascii ? 1 : cells(text, matcher.start(), matcher.end());
        }
        return width;
    }

    String tail(int width) {
        int first = count;
        while (first > 0 && width >= width(first - 1, false)) {
            width -= width(--first, false);
        }
        return value.substring(offsets[first]);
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
        for (int i = 0; i < lines.length; i++) {
            int last = end(first);
            int mark = i == row ? cursor : first;
            int left = mark;
            int space = width - (focused && i == row ? 1 : 0);
            while (left > first && space >= width(left - 1, narrow)) {
                space -= width(--left, narrow);
            }
            int right = mark;
            while (right < last && space >= width(right, narrow)) {
                space -= width(right++, narrow);
            }
            String before = display(left, mark, masked);
            String after = display(mark, right, masked);
            lines[i] = focused && i == row ? before + "|" + after : before + after;
            if (last == count) {
                break;
            }
            first = last + 1;
        }
        display = new Display(cursor, height, width, narrow, masked, focused, lines);
        return lines;
    }

    void place(int row, int column) {
        if (display == null) {
            return;
        }
        int first = start(cursor);
        int currentRow = 0;
        while (first > 0 && currentRow + 1 < display.height) {
            first = start(first - 1);
            currentRow++;
        }
        for (int i = 0; i < row && end(first) < count; i++) {
            first = end(first) + 1;
        }
        int last = end(first);
        int mark = row == currentRow ? cursor : first;
        int left = mark;
        int space = display.width - (display.focused && row == currentRow ? 1 : 0);
        while (left > first && space >= width(left - 1, display.narrow)) {
            space -= width(--left, display.narrow);
        }
        int remaining = Math.max(0, column);
        while (left < last && remaining >= width(left, display.narrow)) {
            if (left == mark && display.focused && row == currentRow && --remaining < 0) {
                break;
            }
            remaining -= width(left++, display.narrow);
        }
        cursor = left;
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

    int cursorColumn() {
        return cells(value.substring(offsets[start(cursor)], offsets[cursor]));
    }

    int longestLine() {
        int longest = 0;
        int first = 0;
        while (true) {
            int last = end(first);
            longest = Math.max(longest, cells(value.substring(offsets[first], offsets[last])));
            if (last == count) {
                return longest;
            }
            first = last + 1;
        }
    }

    String memoLine(int row, boolean focused) {
        int first = lineStart(row);
        int last = end(first);
        if (focused && cursor >= first && cursor <= last) {
            return display(first, cursor, false) + "|" + display(cursor, last, false);
        }
        return display(first, last, false);
    }

    void memoPlace(int row, int column) {
        int index = lineStart(row);
        int last = end(index);
        while (index < last && column >= width(index, false)) {
            column -= width(index++, false);
        }
        cursor = index;
    }

    private String display(int first, int last, boolean masked) {
        return masked ? "*".repeat(last - first) : value.substring(offsets[first], offsets[last]);
    }
}
