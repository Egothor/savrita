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
import java.util.function.Consumer;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Observation.Cause;

/**
 * Shared navigation for a plain text editor or a read-only page. Rows are
 * absolute and zero-based in observations. Columns count UTF-16 units within
 * the logical line. A soft wrap never introduces a character into a selection.
 */
public abstract sealed class DocumentSurface implements View, Profiled permits DocumentEditor, DocumentViewer, RichTextViewer {
    /**
     * Describes a logical position independently of the current cell profile.
     *
     * @param row zero-based line
     * @param column UTF-16 offset at a cluster boundary
     */
    public record Position(long row, int column) implements Comparable<Position> {
        @Override public int compareTo(Position other) {
            int order = Long.compare(row, other.row);
            return order == 0 ? Integer.compare(column, other.column) : order;
        }
    }

    /**
     * Describes the current selection and viewport. An empty view has no
     * visible rows and its last line precedes the first.
     *
     * @param anchor stationary endpoint
     * @param caret active endpoint
     * @param first first displayed logical line
     * @param last last displayed logical line
     * @param segment first visible offset on the first line
     * @param left horizontal cell displacement
     * @param width allocated width
     * @param height allocated height
     * @param wrap whether lines wrap
     * @param numbers whether line numbers are enabled
     */
    public record State(Position anchor, Position caret, long first, long last, int segment,
                        int left, int width, int height, boolean wrap, boolean numbers) {}

    /**
     * Captures a committed navigation transition or an operation disposition.
     * Kind and result are fixed vocabulary tokens supplied by the control.
     *
     * @param source document owner
     * @param target attachment, null before attachment
     * @param cause origin of the operation
     * @param kind operation or navigation
     * @param result disposition
     * @param generation document revision or source generation
     * @param progress bounded operation count or position
     * @param before previous navigation state
     * @param after committed navigation state
     */
    public record Change(DocumentSurface source, Observation.Target target, Cause cause, String kind,
                         String result, long generation, long progress, State before, State after) {}

    /**
     * Alignment of the field following a tab.
     */
    public enum Alignment {
        /**
         * Start at the stop.
         */
        LEFT,
        /**
         * Center the field around the stop.
         */
        CENTER,
        /**
         * End at the stop.
         */
        RIGHT
    }

    /**
     * A one-based stop in display cells, independent of the viewport.
     *
     * @param column logical cell from 1 through 4096
     * @param alignment field alignment
     */
    public record TabStop(int column, Alignment alignment) {
        /**
         * Validates the position and alignment.
         *
         * @throws IllegalArgumentException for an out-of-range column
         */
        public TabStop {
            if (column < 1 || column > 4096) {
                throw new IllegalArgumentException("Invalid tab column");
            }
            java.util.Objects.requireNonNull(alignment);
        }
    }

    /**
     * Selectable parts of a status line in application-defined order.
     */
    public enum StatusField {
        /**
         * One-based line and display column.
         */
        POSITION,
        /**
         * Selection, wrapping, editing, search or follow activity.
         */
        MODE,
        /**
         * Encoding and line ending policy.
         */
        ENCODING
    }

    /**
     * Immutable display policy. Stops must be in strictly increasing order.
     * With no custom stop left, tabs use the next four-cell boundary.
     *
     * @param margin right margin in cells from 1 through 4096
     * @param ruler whether to request a ruler
     * @param stops at most 32 tab stops
     * @param status whether to request a status row
     * @param fields unique status fields in display order
     */
    public record Presentation(int margin, boolean ruler, List<TabStop> stops, boolean status,
                               List<StatusField> fields) {
        /**
         * Requests all status fields in their default order.
         *
         * @param margin right margin in cells
         * @param ruler whether to show the ruler
         * @param stops ordered tab stops
         * @param status whether to show the status row
         */
        public Presentation(int margin, boolean ruler, List<TabStop> stops, boolean status) {
            this(margin, ruler, stops, status, List.of(StatusField.values()));
        }
        /**
         * Validates and snapshots the configuration.
         *
         * @throws IllegalArgumentException for invalid limits or stop ordering
         */
        public Presentation {
            if (margin < 1 || margin > 4096 || stops.size() > 32) {
                throw new IllegalArgumentException("Invalid presentation limits");
            }
            stops = List.copyOf(stops);
            if (fields.isEmpty() || fields.size() > StatusField.values().length
                    || java.util.EnumSet.copyOf(fields).size() != fields.size()) {
                throw new IllegalArgumentException("Invalid status fields");
            }
            fields = List.copyOf(fields);
            int last = 0;
            for (TabStop stop : stops) {
                if (stop.column() <= last) {
                    throw new IllegalArgumentException("Tab stops must increase");
                }
                last = stop.column();
            }
        }
    }

    /**
     * Effective presentation and cursor, independent of document characters.
     *
     * @param settings requested configuration
     * @param line one-based logical line
     * @param cell one-based display column
     * @param gutter effective gutter width
     * @param ruler whether the ruler fits
     * @param status whether the status line fits
     * @param left horizontal displacement
     * @param ascii whether restricted cell widths apply
     */
    public record Display(Presentation settings, long line, int cell, int gutter,
                          boolean ruler, boolean status, int left, boolean ascii) {}

    /**
     * Reports changed settings, effective layout or display coordinates.
     *
     * @param source document owner
     * @param target attachment or null before attachment
     * @param cause origin of the transition
     * @param before prior presentation
     * @param after committed presentation
     */
    public record PresentationChange(DocumentSurface source, Observation.Target target, Cause cause,
                                     Display before, Display after) {}

    private SyntaxHighlighter highlighter;
    private Presentation presentation = new Presentation(80, false, List.of(), true);
    private Delivery.Signal<PresentationChange> displays;
    private Display previousDisplay;
    final ControlEvents events = new ControlEvents();
    int row;
    int column;
    int anchorRow;
    int anchorColumn;
    int top;
    int left;
    boolean wrap;
    boolean numbers = true;
    private int segment;
    private int width;
    private int height;
    private int gutter;
    private boolean ascii;
    private boolean laidOutAscii;
    private int richCell;
    private boolean closed;
    private boolean dragging;
    private boolean extending;
    private Runnable invalidate = () -> {};
    private Delivery.Signal<Change> changes;
    private State previous;
    private List<Span> visible = List.of();

    DocumentSurface() {}

    abstract int lines();
    abstract String line(int index);
    abstract long firstLine();
    abstract boolean complete(int index);
    abstract void moved(int direction);

    void acrossLine(int direction) {
        moved(direction);
    }
    abstract void navigated();
    abstract void dispose();
    abstract String status();
    abstract String encoding();
    abstract long generation();

    /**
     * Moves to an absolute line, requesting retrieval where supported.
     *
     * @param line zero-based logical line
     */
    public abstract void jump(long line);

    /**
     * Requests a case-sensitive literal search from the active position.
     *
     * @param query nonempty literal of at most 256 units
     * @param backwards search towards the beginning
     * @return whether the request was accepted
     */
    public abstract boolean search(String query, boolean backwards);

    /**
     * Registers an owner-thread listener without replay or source demand.
     * Closing the returned subscription removes future deliveries.
     *
     * @param listener consumer of immutable transitions
     * @return scoped subscription
     * @throws IllegalStateException if the view is retired
     */
    public final Observation.Subscription observe(Consumer<Change> listener) {
        events.delivery().check();
        if (!exposed()) {
            throw new IllegalStateException("Document surface retired");
        }
        if (changes == null) {
            changes = events.signal();
        }
        if (!changes.active()) {
            previous = navigation();
        }
        return changes.subscribe(listener);
    }

    /**
     * Reads the current logical selection and visible interval.
     *
     * @return small immutable snapshot
     */
    public final State navigation() {
        events.delivery().check();
        long first = firstLine() + top;
        long last = visible.isEmpty() ? first - 1 : firstLine() + visible.getLast().row;
        return new State(new Position(firstLine() + anchorRow, anchorColumn),
                new Position(firstLine() + row, column), first, last, segment, left, width, height, wrap, numbers);
    }

    /**
     * Reads the current presentation settings.
     *
     * @return immutable policy
     */
    public final Presentation presentation() {
        events.delivery().check();
        return presentation;
    }

    /**
     * Changes the display policy atomically without editing document text.
     *
     * @param value validated policy
     */
    public final void presentation(Presentation value) {
        events.delivery().check();
        if (exposed() && !presentation.equals(java.util.Objects.requireNonNull(value))) {
            Cause prior = events.begin(Cause.PROGRAMMATIC);
            try {
                presentation = value;
                segment = 0;
                changed();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Sets the independent paragraph margin.
     *
     * @param cells rightmost column
     */
    public final void margin(int cells) {
        presentation(new Presentation(cells, presentation.ruler(), presentation.stops(), presentation.status(), presentation.fields()));
    }

    /**
     * Requests a horizontal ruler when space permits.
     *
     * @param enabled show the ruler
     */
    public final void ruler(boolean enabled) {
        presentation(new Presentation(presentation.margin(), enabled, presentation.stops(), presentation.status(), presentation.fields()));
    }

    /**
     * Sets the explicit tab stops for this view.
     *
     * @param stops ordered tab stops
     */
    public final void tabStops(List<TabStop> stops) {
        presentation(new Presentation(presentation.margin(), presentation.ruler(), stops, presentation.status(), presentation.fields()));
    }

    /**
     * Requests the document status row.
     *
     * @param enabled show the status row
     */
    public final void statusLine(boolean enabled) {
        presentation(new Presentation(presentation.margin(), presentation.ruler(), presentation.stops(), enabled, presentation.fields()));
    }

    /**
     * Selects the visible status fields in display order. A caller may use
     * the same configuration for the built-in row or an external status bar.
     *
     * @param fields nonempty list without duplicate fields
     */
    public final void statusFields(List<StatusField> fields) {
        presentation(new Presentation(presentation.margin(), presentation.ruler(),
                presentation.stops(), presentation.status(), fields));
    }

    /**
     * Reads the effective display coordinates without allocating text or requesting data.
     *
     * @return current display metadata
     */
    public final Display display() {
        events.delivery().check();
        boolean live = exposed();
        return new Display(presentation, live ? firstLine() + row + 1 : 0,
                live && lines() > 0 ? cell(line(row), column) + 1 : 0, live ? gutter : 0,
                live && rulerVisible(), live && statusVisible(), live ? left : 0, ascii);
    }

    /**
     * Registers an owner-thread observer without replay, source demand or repaint.
     *
     * @param listener consumer of effective presentation changes
     * @return scoped removal handle
     * @throws IllegalStateException if retired
     */
    public final Observation.Subscription observePresentation(Consumer<PresentationChange> listener) {
        events.delivery().check();
        if (!exposed()) {
            throw new IllegalStateException("Document surface retired");
        }
        if (displays == null) {
            displays = events.signal();
        }
        if (!displays.active()) {
            previousDisplay = display();
        }
        return displays.subscribe(listener);
    }

    private void updateDisplay() {
        if (displays != null && displays.active() && exposed()) {
            Display next = display();
            if (!next.equals(previousDisplay)) {
                Display before = previousDisplay;
                previousDisplay = next;
                displays.emit(new PresentationChange(this, events.target(), events.cause(), before, next));
            }
        }
    }

    void notifyChange(String kind, String result, long generation, long progress) {
        if (changes != null && changes.active()) {
            State next = navigation();
            State before = previous;
            previous = next;
            if (!kind.equals("navigation") || !next.equals(before)) {
                changes.emit(new Change(this, events.target(), events.cause(), kind, result,
                        generation, progress, before, next));
            }
        }
    }

    /**
     * Enables or disables soft wrapping and reveals the current position.
     *
     * @param enabled wrap at cell boundaries
     */
    public final void wrap(boolean enabled) {
        configure(enabled, numbers);
    }

    /**
     * Changes the line number gutter when the allocation permits one.
     *
     * @param enabled show numbers
     */
    public final void numbers(boolean enabled) {
        configure(wrap, enabled);
    }

    private void configure(boolean wrapping, boolean numbered) {
        events.delivery().check();
        if (exposed() && (wrap != wrapping || numbers != numbered)) {
            Cause prior = events.begin(Cause.PROGRAMMATIC);
            try {
                wrap = wrapping;
                numbers = numbered;
                left = 0;
                segment = 0;
                changed();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Starts or ends keyboard selection. While extending, navigation moves
     * only the active endpoint. Ending extension retains the selected range.
     *
     * @param enabled extend the selection on subsequent navigation keys
     */
    public final void extend(boolean enabled) {
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            if (exposed() && extending != enabled) {
                extending = enabled;
                invalidate.run();
                notifyChange("selection", enabled ? "extend" : "fixed", generation(), 0);
            }
        } finally {
            events.end(prior);
        }
    }

    @Override public final void attached(Runnable redraw) {
        invalidate = redraw;
    }

    @Override public final void asciiLayout(boolean restricted) {
        ascii = restricted;
    }

    @Override public void update(Rect box) {
        if (closed) {
            return;
        }
        Cause prior = events.begin(Cause.LAYOUT);
        try {
            if (this instanceof RichTextViewer && width == box.width() && height == box.height()
                    && laidOutAscii == ascii) {
                return;
            }
            width = box.width();
            height = box.height();
            layout();
            updateDisplay();
            notifyChange("navigation", "changed", generation(), 0);
        } finally {
            events.end(prior);
        }
    }

    void changed() {
        layout();
        updateDisplay();
        events.changed();
        invalidate.run();
        notifyChange("navigation", "changed", generation(), 0);
    }

    private boolean statusVisible() {
        return presentation.status() && width > 0 && height > 0;
    }

    private boolean rulerVisible() {
        return presentation.ruler() && width > 0 && height > (statusVisible() ? 2 : 1);
    }

    private int capacity() {
        int rows = Math.max(0, height - (statusVisible() ? 1 : 0) - (rulerVisible() ? 1 : 0));
        return this instanceof RichTextViewer ? Math.min(1024, rows) : rows;
    }

    private int columns() {
        return Math.max(1, width - gutter);
    }

    private record Span(int row, int start, int end, int offset) {}

    final boolean restricted() {
        return ascii;
    }

    private int cells(String text, int start, int end, int offset) {
        if (text.charAt(start) != '\t') {
            return Cells.width(text, start, end, ascii);
        }
        for (TabStop stop : presentation.stops()) {
            if (stop.column() > offset + 1) {
                int gap = stop.column() - 1 - offset;
                if (stop.alignment() == Alignment.LEFT) {
                    return gap;
                }
                int limit = text.length();
                if (this instanceof RichTextViewer) {
                    int newline = text.indexOf('\n', end);
                    if (newline >= 0) {
                        limit = newline;
                    }
                }
                int next = text.indexOf('\t', end, limit);
                int field = 0;
                java.util.regex.Matcher clusters = Cells.clusters(text).region(end, next < 0 ? limit : next);
                while (clusters.find()) {
                    field += Cells.width(text, clusters.start(), clusters.end(), ascii);
                }
                return Math.max(1, gap - (stop.alignment() == Alignment.CENTER ? field / 2 : field - 1));
            }
        }
        return 4 - offset % 4;
    }

    private int cell(String text, int end) {
        int result = 0;
        java.util.regex.Matcher matcher = Cells.clusters(text);
        while (matcher.find() && matcher.end() <= end) {
            result += cells(text, matcher.start(), matcher.end(), result);
        }
        return result;
    }

    private int offset(String text, int target) {
        int position = 0;
        java.util.regex.Matcher matcher = Cells.clusters(text);
        while (matcher.find()) {
            position += cells(text, matcher.start(), matcher.end(), position);
            if (position > target) {
                return matcher.start();
            }
        }
        return text.length();
    }

    private List<Span> spans(int index) {
        String text = line(index);
        if (!wrap) {
            int from = offset(text, left);
            int start = cell(text, from);
            int end = offset(text, left + columns());
            if (from == end && from < text.length() && start == left) {
                end = next(text, from);
            }
            return List.of(new Span(index, from, end, start));
        }
        List<Span> result = new ArrayList<>();
        java.util.regex.Matcher matcher = Cells.clusters(text);
        int start = 0;
        int offset = 0;
        int used = 0;
        while (matcher.find()) {
            int size = cells(text, matcher.start(), matcher.end(), offset + used);
            if (used > 0 && used + size > columns()) {
                result.add(new Span(index, start, matcher.start(), offset));
                start = matcher.start();
                offset += used;
                used = 0;
            }
            used += size;
        }
        result.add(new Span(index, start, text.length(), offset));
        if (used >= columns() && index == row && column == text.length()) {
            result.add(new Span(index, column, column, offset + used));
        }
        return result;
    }

    private void layout() {
        laidOutAscii = ascii;
        if (this instanceof RichTextViewer && !closed) {
            richCell = cell(line(row), column);
        }
        visible = List.of();
        gutter = 0;
        if (closed || lines() == 0 || capacity() == 0 || width == 0) {
            return;
        }
        int digits = Long.toString(firstLine() + lines()).length();
        gutter = numbers && width >= digits + 3 ? digits + 1 : 0;
        row = Math.clamp(row, 0, lines() - 1);
        column = Math.clamp(column, 0, line(row).length());
        top = Math.clamp(top, Math.max(0, row - capacity() + 1), row);
        int active = this instanceof RichTextViewer ? richCell : cell(line(row), column);
        if (!wrap) {
            int size = column == line(row).length() ? 1 : cell(line(row), next(line(row), column)) - active;
            left = Math.clamp(left, Math.max(0, active + Math.min(size, columns()) - columns()), active);
            segment = 0;
        }
        List<Span> result = new ArrayList<>();
        for (int index = top; index < lines() && result.size() < capacity(); index++) {
            for (Span span : spans(index)) {
                if (wrap && index == top && span.start < segment && span.end <= segment
                        && (index != row || span.end <= column)) {
                    continue;
                }
                if (result.size() == capacity()) {
                    break;
                }
                result.add(span);
            }
        }
        if (wrap && (result.isEmpty() || result.stream().noneMatch(this::containsCaret))) {
            result.clear();
            for (int index = row; index >= 0 && result.size() < capacity(); index--) {
                List<Span> parts = spans(index);
                for (int i = parts.size() - 1; i >= 0 && result.size() < capacity(); i--) {
                    Span part = parts.get(i);
                    if (index != row || part.start <= column) {
                        result.addFirst(part);
                    }
                }
            }
        }
        visible = result;
        top = result.getFirst().row;
        segment = result.getFirst().start;
    }

    private boolean containsCaret(Span span) {
        return span.row == row && column >= span.start && (column < span.end
                || column == span.end && span.end == line(row).length()
                && (!wrap || span.start == span.end || cell(line(row), column) - span.offset < columns()));
    }

    final void setHighlighter(SyntaxHighlighter strategy) {
        events.delivery().check();
        if (exposed() && strategy != highlighter) {
            highlighter = strategy;
            invalidate.run();
        }
    }

    // Snapshot only validated references. Advance through the source clusters
    // once, including the clipped prefix, so adjacent spans share boundaries.
    private SyntaxHighlighter.Span[] highlights(String text) {
        if (text.length() > 16_384) {
            return null;
        }
        try {
            List<SyntaxHighlighter.Span> result = highlighter.highlight(text);
            int count = result.size();
            if (count < 1 || count > text.length()) {
                return null;
            }
            SyntaxHighlighter.Span[] spans = new SyntaxHighlighter.Span[count];
            java.util.regex.Matcher clusters = Cells.clusters(text);
            int boundary = 0;
            int index = 0;
            for (SyntaxHighlighter.Span token : result) {
                if (index == count || token == null || token.start() < boundary || token.end() > text.length()) {
                    return null;
                }
                while (boundary < token.start() && clusters.find()) {
                    boundary = clusters.end();
                }
                if (boundary != token.start()) {
                    return null;
                }
                while (boundary < token.end() && clusters.find()) {
                    boundary = clusters.end();
                }
                if (boundary != token.end()) {
                    return null;
                }
                spans[index++] = token;
            }
            return index == count ? spans : null;
        } catch (RuntimeException failure) {
            // Callback messages may contain source text.
            return null;
        }
    }

    @Override public final void paint(Canvas canvas) {
        if (!exposed()) {
            return;
        }
        int origin = rulerVisible() ? 1 : 0;
        if (origin != 0) {
            drawRuler(canvas);
        }
        int logicalRow = -1;
        String source = null;
        int token = 0;
        SyntaxHighlighter.Span[] tokens = null;
        boolean syntax = highlighter != null && canvas.documentEnabled && canvas.color() && !canvas.disabled();
        for (int y = 0; y < visible.size(); y++) {
            Span span = visible.get(y);
            if ((syntax || this instanceof RichTextViewer) && !canvas.visible(y + origin, 0, width)) {
                continue;
            }
            if (syntax && logicalRow != span.row) {
                logicalRow = span.row;
                source = line(logicalRow);
                tokens = complete(logicalRow) ? highlights(source) : null;
                token = 0;
            }
            token = draw(canvas, y + origin, span, source, tokens, token);
        }
        if (statusVisible()) {
            canvas.strip(height - 1, 0, width, "bar", "").text(0, statusText());
        }
    }

    /**
     * Supplies a status string for a separate application status bar. This
     * query is independent of the visibility of the built-in status row.
     *
     * @return one-based line and cell, mode, disposition and encoding policy
     */
    public final String statusText() {
        if (!exposed() || lines() == 0) {
            return "";
        }
        java.util.StringJoiner result = new java.util.StringJoiner(" ");
        for (StatusField field : presentation.fields()) {
            result.add(switch (field) {
                case POSITION -> (firstLine() + row + 1) + ":" + ((this instanceof RichTextViewer ? richCell : cell(line(row), column)) + 1);
                case MODE -> (extending ? events.messages.text("editor.mark") + " " : "") + (wrap ? events.messages.text("editor.wrap") + " " : "") + status();
                case ENCODING -> encoding();
            });
        }
        return result.toString();
    }

    private void drawRuler(Canvas canvas) {
        View.Canvas strip = canvas.strip(0, 0, width, "bar", "");
        int start = wrap ? 0 : left;
        int count = this instanceof RichTextViewer ? Math.min(columns(), canvas.plotWidth()) : columns();
        StringBuilder marks = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            int position = start + i + 1;
            marks.append(position % 10 == 0 ? Character.forDigit(position / 10 % 10, 10)
                    : position % 5 == 0 ? '+' : '.');
        }
        for (TabStop stop : presentation.stops()) {
            int index = stop.column() - 1 - start;
            if (index >= 0 && index < marks.length()) {
                marks.setCharAt(index, stop.alignment().name().charAt(0));
            }
        }
        int margin = presentation.margin() - 1 - start;
        if (margin >= 0 && margin < marks.length()) {
            marks.setCharAt(margin, '|');
        }
        strip.text(0, gutter, marks.toString());
    }

    private int draw(Canvas canvas, int y, Span span, String source,
                     SyntaxHighlighter.Span[] tokens, int token) {
        if (gutter > 0 && (!wrap || span.start == 0)) {
            String number = Long.toString(firstLine() + span.row + 1);
            canvas.text(y, gutter - 1 - number.length(), number);
        }
        RichTextViewer rich = this instanceof RichTextViewer viewer ? viewer : null;
        String text = source;
        if (rich != null) {
            text = rich.source().text();
        } else if (text == null) {
            text = line(span.row);
        }
        int base = rich == null ? 0 : rich.absolute(span.row, 0);
        int x = gutter - left + (wrap ? 0 : span.offset);
        int logical = span.offset;
        java.util.regex.Matcher matcher = Cells.clusters(text).region(base + span.start, base + span.end);
        while (matcher.find() && x < width) {
            while (tokens != null && token < tokens.length && tokens[token].end() <= matcher.start()) {
                token++;
            }
            int size = cells(text, matcher.start(), matcher.end(), logical);
            if (x >= gutter && x + size > width && size > columns()) {
                String glyph = text.charAt(matcher.start()) == '\t' ? " " : "?";
                if (selectedAt(span.row, matcher.start() - base)) {
                    canvas.strip(y, x, 1, "record", "selected").text(0, glyph);
                } else {
                    canvas.text(y, x, 1, glyph);
                }
                if (span.row == row && column == matcher.start() - base) {
                    canvas.caret(y, x);
                }
            } else if (x >= gutter && x + size <= width) {
                String glyph = text.charAt(matcher.start()) == '\t' ? " ".repeat(size) : matcher.group();
                if (glyph.length() > 4096) {
                    glyph = "?";
                }
                if (selectedAt(span.row, matcher.start() - base)) {
                    canvas.strip(y, x, size, "record", "selected").text(0, glyph);
                } else {
                    if (rich != null) {
                        rich.drawGlyph(canvas, y, x, size, span.row, matcher.start() - base, glyph);
                    } else if (tokens != null && token < tokens.length && tokens[token].start() <= matcher.start()) {
                        canvas.display(y, x, size, tokens[token].kind().role).text(0, glyph);
                    } else {
                        canvas.text(y, x, size, glyph);
                    }
                }
                if (span.row == row && column == matcher.start() - base) {
                    canvas.caret(y, x);
                }
            }
            logical += size;
            x += size;
        }
        if (x >= gutter && x < width && (base + span.end == text.length() || text.charAt(base + span.end) == '\n')) {
            if (!complete(span.row) && !text.isEmpty()) {
                canvas.text(y, x, "...");
            } else if (selectedAt(span.row, span.end)) {
                canvas.strip(y, x, 1, "record", "selected").text(0, " ");
            }
            if (span.row == row && column == span.end && x >= gutter) {
                canvas.caret(y, x);
            }
        }
        return token;
    }

    private boolean selectedAt(int index, int offset) {
        int a = compare(index, offset, anchorRow, anchorColumn);
        int b = compare(index, offset, row, column);
        return a >= 0 && b < 0 || b >= 0 && a < 0;
    }

    static int compare(int a, int x, int b, int y) {
        return a == b ? Integer.compare(x, y) : Integer.compare(a, b);
    }

    static int next(String text, int offset) {
        java.util.regex.Matcher matcher = Cells.clusters(text);
        while (matcher.find()) {
            if (matcher.end() > offset) {
                return matcher.end();
            }
        }
        return text.length();
    }

    static int previous(String text, int offset) {
        java.util.regex.Matcher matcher = Cells.clusters(text);
        while (matcher.find()) {
            if (matcher.end() >= offset) {
                return matcher.start();
            }
        }
        return text.length();
    }

    static boolean boundary(String text, int offset) {
        return offset == 0 || offset > 0 && offset <= text.length() && next(text, offset - 1) == offset;
    }

    /**
     * Selects a range within the resident page. The second endpoint becomes
     * active. Both offsets must be grapheme boundaries.
     *
     * @param startRow page-relative first line
     * @param startColumn anchor offset
     * @param endRow page-relative last line
     * @param endColumn active offset
     */
    public final void select(int startRow, int startColumn, int endRow, int endColumn) {
        events.delivery().check();
        if (!exposed()) {
            return;
        }
        if (!boundary(line(startRow), startColumn) || !boundary(line(endRow), endColumn)) {
            throw new IllegalArgumentException("Invalid document position");
        }
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            navigated();
            extending = false;
            anchorRow = startRow;
            anchorColumn = startColumn;
            row = endRow;
            column = endColumn;
            changed();
        } finally {
            events.end(prior);
        }
    }

    boolean hasSelection() {
        return exposed() && (anchorRow != row || anchorColumn != column);
    }

    boolean canSelectAll() {
        return exposed() && lines() > 0 && (lines() > 1 || !line(0).isEmpty());
    }

    boolean allSelected() {
        return hasSelection() && (row == 0 && column == 0 && anchorRow == lines() - 1
                && anchorColumn == line(anchorRow).length()
                || anchorRow == 0 && anchorColumn == 0 && row == lines() - 1 && column == line(row).length());
    }

    void selectAllText() {
        if (canSelectAll()) {
            select(0, 0, lines() - 1, line(lines() - 1).length());
        }
    }

    String selected() {
        if (!hasSelection()) {
            return null;
        }
        boolean forward = compare(anchorRow, anchorColumn, row, column) < 0;
        int start = forward ? anchorRow : row;
        int end = forward ? row : anchorRow;
        StringBuilder result = new StringBuilder();
        for (int index = start; index <= end; index++) {
            String text = line(index);
            int from = index == start ? (forward ? anchorColumn : column) : 0;
            int to = index == end ? (forward ? column : anchorColumn) : text.length();
            if (!complete(index) || result.length() + to - from + (index < end ? 1 : 0) > 65536) {
                return null;
            }
            result.append(text, from, to);
            if (index < end) {
                result.append('\n');
            }
        }
        return result.toString();
    }

    boolean writable() {
        return false;
    }

    boolean paste(String text) {
        return false;
    }

    boolean cut() {
        return false;
    }

    boolean edit(Input input) {
        return false;
    }

    @Override public final boolean handle(Input input) {
        if (!input.standard() || !exposed() || lines() == 0) {
            return false;
        }
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.KEYBOARD);
        try {
            if (edit(input)) {
                return true;
            }
            Key key = input.key();
            switch (key) {
                case LEFT, RIGHT, HOME, END, UP, DOWN, PAGE_UP, PAGE_DOWN -> navigated();
                default -> {
                    return false;
                }
            }
            if (key == Key.UP || key == Key.DOWN || key == Key.PAGE_UP || key == Key.PAGE_DOWN) {
                int direction = key == Key.UP || key == Key.PAGE_UP ? -1 : 1;
                int distance = key == Key.PAGE_UP || key == Key.PAGE_DOWN ? Math.max(1, capacity()) : 1;
                if (wrap && vertical(direction, distance)) {
                    return true;
                }
                int target = Math.clamp(row + direction * distance, 0, lines() - 1);
                if (target == row) {
                    moved(direction);
                    return true;
                }
                int preferred = cell(line(row), column);
                row = target;
                column = offset(line(row), preferred);
            } else if (key == Key.LEFT && row == 0 && column == 0) {
                acrossLine(-1);
                return true;
            } else if (key == Key.RIGHT && row + 1 == lines() && column == line(row).length()) {
                acrossLine(1);
                return true;
            } else {
                horizontal(key);
            }
            if (!extending) {
                anchorRow = row;
                anchorColumn = column;
            }
            changed();
            return true;
        } finally {
            owner.end(prior);
        }
    }

    private boolean vertical(int direction, int distance) {
        List<Span> parts = spans(row);
        int current = 0;
        while (current + 1 < parts.size() && parts.get(current + 1).start <= column) {
            current++;
        }
        int preferred = cell(line(row), column) - parts.get(current).offset;
        int target = current + direction * distance;
        int index = row;
        while (target < 0 && index > 0) {
            parts = spans(--index);
            target += parts.size();
        }
        while (target >= parts.size() && index + 1 < lines()) {
            target -= parts.size();
            parts = spans(++index);
        }
        if (target < 0 || target >= parts.size()) {
            if (index == row && current == Math.clamp(target, 0, parts.size() - 1)) {
                return false;
            }
            target = Math.clamp(target, 0, parts.size() - 1);
        }
        Span part = parts.get(target);
        row = index;
        column = Math.min(part.end, offset(line(row), part.offset + preferred));
        if (column == part.end && target + 1 < parts.size()) {
            column = previous(line(row), column);
        }
        if (!extending) {
            anchorRow = row;
            anchorColumn = column;
        }
        changed();
        return true;
    }

    private void horizontal(Key key) {
        String text = line(row);
        if (key == Key.LEFT && column == 0 && row > 0) {
            column = line(--row).length();
        } else if (key == Key.RIGHT && column == text.length() && row + 1 < lines()) {
            row++;
            column = 0;
        } else {
            column = switch (key) {
                case LEFT -> previous(text, column);
                case RIGHT -> next(text, column);
                case HOME -> 0;
                default -> text.length();
            };
        }
    }

    @Override public final boolean hit(int y, int x) {
        if (this instanceof RichTextViewer rich) {
            return rich.click(y, x);
        }
        return pointer(y, x, false);
    }

    @Override public final boolean press(int y, int x) {
        if (this instanceof RichTextViewer rich) {
            rich.pressed(y, x);
        }
        dragging = pointer(y, x, false);
        return dragging;
    }

    @Override public final void drag(int y, int x) {
        if (dragging) {
            pointer(y, x, true);
        }
    }

    @Override public final void release(int y, int x) {
        if (dragging && this instanceof RichTextViewer rich) {
            dragging = false;
            rich.released(y, x);
            return;
        }
        drag(y, x);
        dragging = false;
    }

    @Override public final void cancelPress() {
        dragging = false;
    }

    final int hitOffset(int y, int x) {
        int index = y - (rulerVisible() ? 1 : 0);
        if (index < 0 || index >= visible.size() || x < gutter || x >= width) {
            return -1;
        }
        Span span = visible.get(index);
        if (!(this instanceof RichTextViewer rich)) {
            return -1;
        }
        String text = line(span.row);
        int target = offset(text, (wrap ? span.offset : left) + x - gutter);
        if (target < span.start || target >= span.end) {
            return -1;
        }
        int start = cell(text, target);
        int position = gutter - left + start - (wrap ? span.offset : 0);
        int size = cells(text, target, next(text, target), start);
        boolean visibleGlyph = position >= gutter && (position + size <= width
                || size > columns() && x == position);
        return visibleGlyph ? rich.absolute(span.row, target) : -1;
    }

    final void viewport(int first, int start, int horizontal) {
        top = first;
        segment = start;
        left = horizontal;
    }

    final boolean pointer(int y, int x, boolean extend) {
        if (!exposed() || visible.isEmpty() || !extend && (y < (rulerVisible() ? 1 : 0)
                || y >= height - (statusVisible() ? 1 : 0)
                || this instanceof RichTextViewer && y >= visible.size() + (rulerVisible() ? 1 : 0))) {
            return false;
        }
        Cause prior = events.begin(Cause.POINTER);
        try {
            navigated();
            Span span = visible.get(Math.clamp(y - (rulerVisible() ? 1 : 0), 0, visible.size() - 1));
            int target = Math.clamp(offset(line(span.row), (wrap ? span.offset : left) + x - gutter), span.start, span.end);
            select(extend ? anchorRow : span.row, extend ? anchorColumn : target, span.row, target);
            return true;
        } finally {
            events.end(prior);
        }
    }

    boolean exposed() {
        return !closed;
    }

    boolean closed() {
        return closed;
    }

    @Override public final void close() {
        events.delivery().check();
        if (!closed) {
            closed = true;
            highlighter = null;
            visible = List.of();
            dispose();
            events.detach();
        }
    }
}
