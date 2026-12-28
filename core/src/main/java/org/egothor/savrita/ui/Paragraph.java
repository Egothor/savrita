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
import java.util.List;
import java.util.regex.Pattern;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Wrapped read-only text with keyboard and wheel scrolling.
 * Text wraps to the current allocation and accepts LF line breaks.
 */
public class Paragraph implements View, ScrollBar.Model {
    /**
     * Horizontal alignment of each wrapped line.
     * The alignment controls the distribution of unused cells in a row.
     */
    public enum Alignment {
        /**
         * Start at the left edge.
         * Leave any spare cells at the end of the line.
         */
        LEFT,
        /**
         * Split spare cells between the two edges.
         * An odd spare cell remains on the right.
         */
        CENTER,
        /**
         * End at the right edge.
         * Leave any spare cells before the text.
         */
        RIGHT
    }

    private Alignment alignment = Alignment.LEFT;
    private SyntaxHighlighter highlighter;
    private static final Pattern GRAPHEMES = Pattern.compile("\\X");
    private String text;
    private List<String> lines = List.of();
    private int width;
    private int height;
    private int top;
    private Runnable invalidate = () -> {};

    /**
     * Creates a read-only paragraph.
     *
     * @param text up to 4096 UTF-16 units with LF line breaks
     * @throws IllegalArgumentException for text longer than 4096 UTF-16 units or containing CR
     * @throws NullPointerException for null text
     */
    public Paragraph(String text) {
        value(text);
    }

    /**
     * Changes the alignment without resetting scrolling or wrapping.
     *
     * @param alignment horizontal alignment
     * @return this paragraph
     * @throws NullPointerException for a null alignment
     */
    public Paragraph align(Alignment alignment) {
        if (this.alignment != alignment) {
            this.alignment = java.util.Objects.requireNonNull(alignment);
            invalidate.run();
        }
        return this;
    }

    /**
     * Sets an optional highlighter for visible wrapped lines on color profiles.
     * Invalid or overlapping spans fall back to plain text for that line.
     *
     * @param highlighter line highlighter or null for plain text
     * @return this paragraph
     */
    public Paragraph highlight(SyntaxHighlighter highlighter) {
        this.highlighter = highlighter;
        invalidate.run();
        return this;
    }

    /**
     * Replaces the text and resets scrolling.
     *
     * @param text up to 4096 UTF-16 units
     * @throws IllegalArgumentException for text longer than 4096 UTF-16 units or containing CR
     * @throws NullPointerException for null text
     */
    public void value(String text) {
        if (text.length() > 4096 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Expected up to 4096 units with LF breaks");
        }
        this.text = text;
        lines = List.of();
        top = 0;
        width = 0;
        invalidate.run();
    }

    /**
     * Checks whether the allocation determines the need for keyboard scrolling.
     *
     * @return true to recheck keyboard eligibility after layout
     */
    @Override
    public boolean focusDependsOnAllocation() {
        return true;
    }

    /**
     * Registers the signal for text, style and scroll changes.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
    }

    /**
     * Rewraps the text when the width changes and clamps the first visible line.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(Rect box) {
        height = box.height();
        if (box.width() != width) {
            width = box.width();
            lines = wrap();
        }
        top = height == 0 ? 0 : Math.min(top, Math.max(0, lines.size() - height));
    }

    /**
     * Reports the number of wrapped lines, viewport height and first visible line.
     *
     * @return the current range in visible rows
     */
    @Override
    public ScrollBar.Range range() {
        return new ScrollBar.Range(lines.size(), height, top);
    }

    /**
     * Scrolls to the requested wrapped line, clamped to the viewport.
     *
     * @param position first visible line
     */
    @Override
    public void position(int position) {
        int next = Math.clamp(position, 0, range().maximum());
        if (top != next) {
            top = next;
            invalidate.run();
        }
    }

    private List<String> wrap() {
        if (width == 0) {
            return List.of();
        }
        ArrayList<String> result = new ArrayList<>();
        java.util.regex.Matcher matcher = GRAPHEMES.matcher(text);
        int start = 0;
        int space = -1;
        int used = 0;
        while (matcher.find()) {
            String glyph = matcher.group();
            if (glyph.equals("\n")) {
                result.add(text.substring(start, matcher.start()));
                start = matcher.end();
                space = -1;
                used = 0;
                continue;
            }
            int size = Editor.cells(glyph);
            if (used > 0 && used + size > width) {
                int end = space >= start ? space : matcher.start();
                result.add(text.substring(start, end));
                start = space >= start ? space + 1 : end;
                used = Editor.cells(text.substring(start, matcher.start()));
                space = -1;
            }
            if (glyph.equals(" ")) {
                space = matcher.start();
            }
            used += size;
        }
        result.add(text.substring(start));
        return List.copyOf(result);
    }

    /**
     * Allows keyboard focus when scrolling may be necessary.
     *
     * @return true if the view needs a keyboard focus stop
     */
    @Override public boolean focusable() {
        return width == 0 || lines.size() > height;
    }

    /**
     * Draws visible wrapped lines using the configured alignment and optional highlights.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override public void paint(Canvas canvas) {
        for (int row = 0; row < height && row + top < lines.size(); row++) {
            if (canvas.visible(row, 0, width)) {
                String line = lines.get(row + top);
                int column = 0;
                if (alignment != Alignment.LEFT) {
                    int cells = displayWidth(canvas, line);
                    int spare = Math.max(0, width - cells);
                    column = alignment == Alignment.CENTER ? spare / 2 : spare;
                }
                if (width == 1 && Editor.cells(line) > 1) {
                    canvas.text(row, column, "?");
                } else if (highlighter != null && canvas.color()) {
                    paintHighlighted(canvas, row, column, line);
                } else {
                    canvas.text(row, column, line);
                }
            }
        }
    }

    private void paintHighlighted(Canvas canvas, int row, int column, String line) {
        List<SyntaxHighlighter.Span> spans = highlighter.highlight(line);
        if (spans.isEmpty() || !validSpans(line, spans)) {
            canvas.text(row, column, line);
            return;
        }
        int start = 0;
        for (SyntaxHighlighter.Span span : spans) {
            String plain = line.substring(start, span.start());
            canvas.text(row, column, plain);
            column += displayWidth(canvas, plain);
            String token = line.substring(span.start(), span.end());
            int cells = displayWidth(canvas, token);
            if (canvas.visible(row, column, cells)) {
                canvas.strip(row, column, cells, span.kind().role, "").text(0, token);
            }
            column += cells;
            start = span.end();
        }
        canvas.text(row, column, line.substring(start));
    }

    private static int displayWidth(Canvas canvas, String line) {
        return canvas.ascii() ? (int) GRAPHEMES.matcher(line).results().count() : Editor.cells(line);
    }

    private static boolean validSpans(String line, List<SyntaxHighlighter.Span> spans) {
        boolean[] boundaries = new boolean[line.length() + 1];
        boundaries[0] = true;
        java.util.regex.Matcher matcher = GRAPHEMES.matcher(line);
        while (matcher.find()) {
            boundaries[matcher.end()] = true;
        }
        int previous = 0;
        for (SyntaxHighlighter.Span span : spans) {
            if (span == null || span.start() < previous || span.end() > line.length()
                    || !boundaries[span.start()] || !boundaries[span.end()]) {
                return false;
            }
            previous = span.end();
        }
        return true;
    }

    /**
     * Scrolls the wrapped text using navigation keys.
     *
     * @param input focused keyboard or text event
     * @return true if the scrolling key was handled
     */
    @Override public boolean handle(Input input) {
        int maximum = range().maximum();
        int next = switch (input.key()) {
            case UP -> top - 1;
            case DOWN -> top + 1;
            case PAGE_UP -> top - height;
            case PAGE_DOWN -> top + height;
            case HOME -> 0;
            case END -> maximum;
            default -> top;
        };
        next = Math.clamp(next, 0, maximum);
        if (next == top) {
            return false;
        }
        position(next);
        return true;
    }
}
