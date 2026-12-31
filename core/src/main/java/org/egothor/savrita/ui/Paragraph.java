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
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Wrapped read-only text with keyboard and wheel scrolling.
 * Text wraps to the current allocation and accepts LF line breaks.
 */
public class Paragraph implements View, ScrollBar.Model, Profiled {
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

    /**
     * Selects the gutter for logical source lines. Wrapped continuations do not introduce new source line
     * numbers.
     */
    public enum Prefix {
        /**
         * Plain paragraphs. The text starts without a marker gutter.
         */
        NONE,
        /**
         * Solid bullet per logical line. The solid marker identifies the start of each source line.
         */
        BULLET,
        /**
         * Hollow bullet per logical line. The open marker distinguishes this style from a solid bullet.
         */
        OPEN,
        /**
         * One-based source line numbers. The gutter counts source lines rather than wrapped rows.
         */
        NUMBERS
    }

    /**
     * Identifies a controlled change in paragraph content or presentation. The setting distinguishes text
     * replacement from changes to layout or highlighting.
     */
    public enum Setting {
        /**
         * Text replacement. The source text changed independently of the presentation settings.
         */
        CONTENT,
        /**
         * Alignment. The text positioning within the allocated width changed.
         */
        ALIGNMENT,
        /**
         * Highlight strategy. The strategy used to style text spans changed.
         */
        HIGHLIGHT,
        /**
         * Gutter. The marker or numbering policy changed.
         */
        PREFIX
    }

    /**
     * Revision metadata without exposing source text.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param setting changed property
     * @param revision monotonic revision
     * @param previousLength prior UTF-16 length
     * @param length current UTF-16 length
     */
    public record Change(Observation.Target target, Observation.Cause cause, Setting setting,
                         long revision, int previousLength, int length) {}

    final DisplayEvents<Change> events = new DisplayEvents<>();
    private Delivery.Signal<ScrollBar.RangeChange> ranges;
    private long revision;
    private Prefix prefix = Prefix.NONE;
    private int gutter;
    private int digits;
    private record Line(String text, int number, boolean first) {}
    private Alignment alignment = Alignment.LEFT;
    private SyntaxHighlighter highlighter;
    private String text;
    private List<Line> lines = List.of();
    private int width;
    private boolean ascii;

    @Override
    public void asciiLayout(boolean ascii) {
        if (this.ascii != ascii) {
            this.ascii = ascii;
            width = -1;
        }
    }
    /**
     * Observes actual content and configuration changes without replay.
     * Changes carry the setting, revision and lengths. Scrolling uses the separate range channel. Close the
     * registration on the owner thread. Detachment retires it.
     *
     * @param listener owner-thread observer
     * @return removable subscription
     */
    public Observation.Subscription observeParagraph(Consumer<Change> listener) {
        return events.subscribe(listener);
    }

    /**
     * Returns the original unwrapped source.
     *
     * @return source including original line breaks
     */
    public String source() {
        return text;
    }

    /**
     * Adds a gutter when the allocation permits it.
     *
     * @param value marker policy
     * @return this paragraph
     * @throws NullPointerException for a null policy
     */
    public Paragraph prefix(Prefix value) {
        if (prefix != Objects.requireNonNull(value)) {
            events.mutation();
            prefix = value;
            width = -1;
            changed(Setting.PREFIX, text.length());
        }
        return this;
    }

    private void changed(Setting setting, int previousLength) {
        revision++;
        invalidate.run();
        events.emit(new Change(events.target(), events.cause(), setting, revision, previousLength, text.length()));
    }

    /**
     * Adapts the shared viewport for linked scrollbars.
     *
     * @return observable model without initial replay
     */
    public ScrollBar.ObservableModel observableModel() {
        return new ScrollBar.ObservableModel() {
            @Override
            public ScrollBar.Range range() {
                return Paragraph.this.range();
            }

            @Override
            public void position(int offset) {
                Paragraph.this.position(offset);
            }

            @Override
            public Observation.Subscription observeRange(
                    Consumer<ScrollBar.RangeChange> listener) {
                if (ranges == null) {
                    ranges = events.signal();
                }
                return ranges.subscribe(listener);
            }
        };
    }

    private void publish(ScrollBar.Range before, Observation.Cause cause) {
        if (ranges != null && !before.equals(range())) {
            ranges.emit(new ScrollBar.RangeChange(before, range(), cause, events.target()));
        }
    }

    @Override
    public void close() {
        events.retire();
        invalidate = () -> {};
    }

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
            events.mutation();
            this.alignment = Objects.requireNonNull(alignment);
            changed(Setting.ALIGNMENT, text.length());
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
        if (this.highlighter != highlighter) {
            events.mutation();
            this.highlighter = highlighter;
            changed(Setting.HIGHLIGHT, text.length());
        }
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
        if (text.equals(this.text)) {
            return;
        }
        Observation.Cause prior = events.begin(events.cause());
        try {
            ScrollBar.Range before = range();
            int previous = this.text == null ? 0 : this.text.length();
            this.text = text;
            lines = List.of();
            top = 0;
            width = 0;
            digits = Integer.toString(1 + (int) text.chars().filter(ch -> ch == '\n').count()).length();
            changed(Setting.CONTENT, previous);
            publish(before, events.cause());
        } finally {
            events.end(prior);
        }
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
    @Override
    public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
    }

    /**
     * Rewraps the text when the width changes and clamps the first visible line.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override
    public void update(Rect box) {
        ScrollBar.Range before = range();
        height = box.height();
        if (box.width() != width) {
            width = box.width();
            int reserved = switch (prefix) {
                case NONE -> 0;
                case NUMBERS -> digits + 1;
                default -> 2;
            };
            gutter = width > reserved ? reserved : 0;
            lines = wrap(width - gutter);
        }
        top = height == 0 ? 0 : Math.min(top, Math.max(0, lines.size() - height));
        publish(before, Observation.Cause.LAYOUT);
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
            events.mutation();
            ScrollBar.Range before = range();
            top = next;
            invalidate.run();
            publish(before, events.cause());
        }
    }

    private List<Line> wrap(int width) {
        if (width == 0) {
            return List.of();
        }
        ArrayList<Line> result = new ArrayList<>();
        int number = 1;
        boolean first = true;
        Matcher matcher = Cells.clusters(text);
        int start = 0;
        int space = -1;
        int afterSpace = 0;
        int used = 0;
        while (matcher.find()) {
            String glyph = matcher.group();
            if (glyph.equals("\n")) {
                result.add(new Line(text.substring(start, matcher.start()), number++, first));
                first = true;
                start = matcher.end();
                space = -1;
                used = 0;
                continue;
            }
            int size = Cells.width(text, matcher.start(), matcher.end(), ascii);
            if (used > 0 && used + size > width) {
                if (prefix != Prefix.NONE && glyph.equals(" ")) {
                    result.add(new Line(text.substring(start, matcher.start()), number, first));
                    first = false;
                    start = matcher.end();
                    used = 0;
                    space = -1;
                    continue;
                }
                int end = space >= start ? space : matcher.start();
                result.add(new Line(text.substring(start, end), number, first));
                first = false;
                start = space >= start ? space + 1 : end;
                used = space >= 0 ? used - afterSpace : 0;
                space = -1;
            }
            if (glyph.equals(" ")) {
                space = matcher.start();
                afterSpace = used + size;
            }
            used += size;
        }
        result.add(new Line(text.substring(start), number, first));
        return List.copyOf(result);
    }

    /**
     * Allows keyboard focus when scrolling may be necessary.
     *
     * @return true if the view needs a keyboard focus stop
     */
    @Override
    public boolean focusable() {
        return width <= 0 || lines.size() > height;
    }

    /**
     * Draws visible wrapped lines using the configured alignment and optional highlights.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override
    public void paint(Canvas canvas) {
        for (int row = 0; row < height && row + top < lines.size(); row++) {
            if (canvas.visible(row, 0, width)) {
                Line current = lines.get(row + top);
                String line = current.text();
                int column = gutter;
                if (gutter > 0 && current.first()) {
                    String marker = switch (prefix) {
                        case NUMBERS -> String.format(Locale.ROOT, "%" + digits + "d", current.number());
                        case BULLET -> canvas.glyph(GlyphSet.Role.LEAF);
                        case OPEN -> canvas.glyph(GlyphSet.Role.BULLET_OPEN);
                        default -> "";
                    };
                    canvas.display(row, 0, gutter, "displayLabel").text(0, marker);
                }
                if (alignment != Alignment.LEFT) {
                    int cells = displayWidth(canvas, line);
                    int spare = Math.max(0, width - gutter - cells);
                    column += alignment == Alignment.CENTER ? spare / 2 : spare;
                }
                if (width - gutter == 1 && Editor.cells(line, ascii) > 1) {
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
                canvas.display(row, column, cells, span.kind().role).text(0, token);
            }
            column += cells;
            start = span.end();
        }
        canvas.text(row, column, line.substring(start));
    }

    private static int displayWidth(Canvas canvas, String line) {
        return Cells.width(line, canvas.ascii());
    }

    private static boolean validSpans(String line, List<SyntaxHighlighter.Span> spans) {
        boolean[] boundaries = new boolean[line.length() + 1];
        boundaries[0] = true;
        Matcher matcher = Cells.clusters(line);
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
    @Override
    public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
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
        Observation.Cause prior = events.begin(Observation.Cause.KEYBOARD);
        try {
            position(next);
        } finally {
            events.end(prior);
        }
        return true;
    }
}
