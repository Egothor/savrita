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

import java.util.Objects;
import java.util.Set;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Independent scroll control for a finite sequence of items.
 * The model owns the position. The bar reads a fresh range after layout
 * and on each input event. Use one bar per axis on the UI owner thread.
 * The track supplies the background for the entire bar. The thumb and its
 * focused state use the same fill with a distinct foreground and glyph.
 */
public class ScrollBar implements View {
    /**
     * Direction of the track.
     * The axis selects which pointer coordinate determines the thumb position.
     */
    public enum Axis {
        /**
         * Moves the first visible item along the vertical axis.
         * Pointer motion uses the row within the track.
         */
        VERTICAL,
        /**
         * Moves the first visible item along the horizontal axis.
         * Pointer motion uses the column within the track.
         */
        HORIZONTAL
    }

    /**
     * A consistent snapshot of the content and its viewport.
     *
     * @param total number of items
     * @param page number of visible items, possibly larger than the content
     * @param position zero-based first visible item
     */
    public record Range(int total, int page, int position) {
        /**
         * Validates the range. An empty viewport has position zero.
         *
         * @throws IllegalArgumentException for negative sizes or an invalid position
         */
        public Range {
            int maximum = page <= 0 ? 0 : Math.max(0, total - page);
            if (total < 0 || page < 0 || position < 0 || position > maximum) {
                throw new IllegalArgumentException("Invalid scroll range");
            }
        }

        /**
         * Returns the last valid position.
         *
         * @return maximum offset or zero if scrolling is unavailable
         */
        public int maximum() {
            return page == 0 ? 0 : Math.max(0, total - page);
        }
    }

    /**
     * Connects a scroll bar to an independently rendered view.
     * The view owns the offset and supplies a fresh range for each interaction.
     */
    public interface Model {
        /**
         * Returns a prompt, side-effect-free snapshot.
         *
         * @return current range
         */
        Range range();

        /**
         * Applies a valid offset and invalidates affected content.
         *
         * @param position first visible item
         */
        void position(int position);
    }

    /**
     * Shares authoritative range notifications across linked bars. Observers can follow external changes
     * through the model itself.
     */
    public interface ObservableModel extends Model {
        /**
         * Observes actual range changes including layout clamps, without replay.
         * An observable model reports its actual range after clamping. A linked scrollbar does not own
         * another offset. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener owner-thread observer
         * @return removable registration
         */
        Observation.Subscription observeRange(java.util.function.Consumer<RangeChange> listener);
    }

    /**
     * One model transition, independent of how many bars display it.
     *
     * @param before previous range
     * @param after resulting range
     * @param cause origin of the change
     * @param target attached model identity or null before attachment
     */
    public record RangeChange(Range before, Range after, Observation.Cause cause, Observation.Target target) {}

    /**
     * Distinguishes confirmed range changes from pointer capture. A gesture can generate several range
     * updates before it ends.
     */
    public enum Kind {
        /**
         * Confirmed change to a plain model through this bar. An observable model supplies its own
         * authoritative change notifications.
         */
        RANGE,
        /**
         * Thumb captured. The bar now owns the pointer gesture.
         */
        DRAG_STARTED,
        /**
         * Pointer released. The current range includes all applied movement.
         */
        DRAG_FINISHED,
        /**
         * Capture lost. Movement already applied is retained.
         */
        DRAG_CANCELLED
    }

    /**
     * Transition through a bar. Observable models publish their own ranges.
     *
     * @param target bar identity or null before attachment
     * @param axis direction
     * @param kind milestone
     * @param before prior range
     * @param after actual range
     * @param cause origin
     */
    public record Change(Observation.Target target, Axis axis, Kind kind, Range before, Range after,
                         Observation.Cause cause) {}

    /**
     * Chooses track and thumb glyphs. The shared semantic background is resolved by the theme.
     */
    public enum Style {
        /**
         * Single and heavy rules. The heavy stroke identifies the movable portion.
         */
        LINE,
        /**
         * Shaded track with solid thumb. The thumb contrasts with the lighter track texture.
         */
        BLOCK,
        /**
         * Original track and thumb. The original repertoire supplies the track and thumb symbols.
         */
        LEGACY
    }

    final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Change> changes;
    private Style style = Style.LINE;
    private boolean modern;
    private boolean conceal = true;
    private final Axis axis;
    private final Model model;
    private int length;
    private int grab = -1;
    private Runnable invalidate = () -> {};

    /**
     * Creates a scroll bar bound to a live model.
     *
     * @param axis direction of travel
     * @param model owner of the content offset
     * @throws NullPointerException for a null argument
     */
    public ScrollBar(Axis axis, Model model) {
        this.axis = Objects.requireNonNull(axis);
        this.model = Objects.requireNonNull(model);
    }

    /**
     * Observes gestures and confirmed moves through this bar for plain models.
     * Subscribe to ObservableModel.observeRange for shared model changes.
     *
     * @param listener owner-thread callback without replay
     * @return scoped removal handle
     */
    public Observation.Subscription observe(java.util.function.Consumer<Change> listener) {
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    /**
     * Reads the authoritative model without moving the thumb. Linked bars can observe the same range
     * through their shared model.
     *
     * @return current range from the model
     */
    public Range range() {
        return model.range();
    }

    /**
     * Sets track presentation. The allocation remains stable when hidden.
     *
     * @param style requested track
     * @param conceal hide the modern track when the content fits
     */
    public void presentation(Style style, boolean conceal) {
        Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
        try {
            if (this.style != Objects.requireNonNull(style) || this.conceal != conceal) {
                cancelPress();
                this.style = style;
                this.conceal = conceal;
                invalidate.run();
            }
        } finally {
            events.end(prior);
        }
    }

    void presentation(boolean modern) {
        if (this.modern != modern) {
            cancelPress();
            this.modern = modern;
        }
    }

    private boolean decorated() {
        return modern && style != Style.LEGACY;
    }

    private int inset() {
        return decorated() && length >= 4 ? 1 : 0;
    }

    private int trackLength() {
        return length - 2 * inset();
    }

    private void emit(Kind kind, Range before, Range after) {
        if (changes != null && changes.active()) {
            changes.emit(new Change(events.target(), axis, kind, before, after, events.cause()));
        }
    }

    /**
     * Checks whether the viewport size affects scroll eligibility.
     *
     * @return true to recheck keyboard eligibility after layout
     */
    @Override
    public boolean focusDependsOnAllocation() {
        return true;
    }

    /**
     * Registers the callback for changes in the model position.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override
    public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
    }

    /**
     * Updates the track length and cancels a stale grab after resizing.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override
    public void update(Rect box) {
        int next = axis == Axis.VERTICAL ? box.height() : box.width();
        if (length != next) {
            cancelPress();
            length = next;
        } else if (grab >= 0 && model.range().maximum() == 0) {
            cancelPress();
        }
    }

    /**
     * Checks whether the model has a positive scroll range.
     *
     * @return true if the view needs a keyboard focus stop
     */
    @Override
    public boolean focusable() {
        return model.range().maximum() > 0;
    }

    // The track owns the entire surface. A thumb changes only the glyph and foreground.
    record TrackInk(Ink rail, Ink thumb) {
        Ink cell(boolean selected) {
            return selected ? thumb : rail;
        }
    }

    static TrackInk inks(Theme theme, Theme.Style parent, boolean legacy, boolean disabled, boolean focused) {
        Set<String> states = disabled ? Set.of("disabled") : Set.of();
        Theme.Style rail = theme.resolve(new Theme.Node("surface", "", legacy ? "track" : "track scrollTrack", states), parent);
        Theme.Style handle = theme.resolve(new Theme.Node("surface", "", legacy ? "thumb" : "thumb scrollThumb",
                focused && !disabled ? Set.of("focus") : states), parent);
        // Reverse video would exchange the shared background with the foreground.
        return new TrackInk(new Ink(rail.foreground(), rail.fill(), rail.attributes() & ~4, rail.disabled()),
                new Ink(handle.foreground(), rail.fill(), handle.attributes() & ~4, handle.disabled()));
    }

    static int thumbSize(int length, int page, int total) {
        if (length == 0 || total <= page) {
            return length;
        }
        return Math.max(1, (int) ((long) length * page / total));
    }

    static int thumbStart(int travel, int position, int maximum) {
        return maximum == 0 ? 0 : (int) Math.round((double) position * travel / maximum);
    }

    static String glyph(org.egothor.savrita.render.GlyphSet set, org.egothor.savrita.terminal.Screen.Profile profile,
                        boolean horizontal, int cell, int start, int end) {
        if (set.legacy()) {
            return glyph(profile.ascii(), cell, start, end);
        }
        if (cell < start || cell >= end) {
            return set.glyph(horizontal ? Role.TRACK_HORIZONTAL : Role.TRACK_VERTICAL, profile);
        }
        return set.glyph(horizontal ? Role.THUMB_HORIZONTAL : Role.THUMB_VERTICAL, profile);
    }

    static String endpoint(org.egothor.savrita.render.GlyphSet set,
                           org.egothor.savrita.terminal.Screen.Profile profile, boolean horizontal, boolean last) {
        Role first = horizontal ? Role.LEFT : Role.UP;
        Role end = horizontal ? Role.RIGHT : Role.DOWN;
        return set.glyph(last ? end : first, profile);
    }

    static String glyph(boolean ascii, int cell, int start, int end) {
        if (cell < start || cell >= end) {
            return ascii ? "." : "░";
        }
        if (ascii) {
            return "#";
        }
        return cell == start ? "●" : "▒";
    }

    private int size(Range range) {
        int span = trackLength();
        return range.maximum() == 0 ? span : thumbSize(span, range.page(), range.total());
    }

    private boolean move(Range range, long position) {
        int next = Math.clamp(position, 0, range.maximum());
        if (next == range.position()) {
            return false;
        }
        model.position(next);
        invalidate.run();
        if (changes != null && changes.active() && !(model instanceof ObservableModel)) {
            Range actual = model.range();
            if (!range.equals(actual)) {
                emit(Kind.RANGE, range, actual);
            }
        }
        return true;
    }

    /**
     * Moves by one item, one page or directly to the first or last position.
     *
     * @param input focused keyboard or text event
     * @return true if the position changed
     */
    @Override
    public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        Observation.Cause prior = events.begin(Observation.Cause.KEYBOARD);
        try {
            return keyboard(input);
        } finally {
            events.end(prior);
        }
    }

    private boolean keyboard(Input input) {
        Range range = model.range();
        long offset = range.position();
        return switch (input.key()) {
            case UP, LEFT -> move(range, offset - 1);
            case DOWN, RIGHT -> move(range, offset + 1);
            case HOME -> move(range, 0);
            case END -> move(range, range.maximum());
            case PAGE_UP -> move(range, offset - range.page());
            case PAGE_DOWN -> move(range, offset + range.page());
            default -> false;
        };
    }

    /**
     * Captures the thumb or seeks to a position on the track.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the track accepted the click
     */
    @Override
    public boolean hit(int row, int column) {
        Observation.Cause prior = events.begin(Observation.Cause.POINTER);
        try {
            return pointer(row, column);
        } finally {
            events.end(prior);
        }
    }

    private boolean pointer(int row, int column) {
        cancelPress();
        int cell = axis == Axis.VERTICAL ? row : column;
        Range range = model.range();
        if (cell < 0 || cell >= length || length < 2 || range.maximum() == 0) {
            return false;
        }
        if (inset() > 0 && (cell == 0 || cell == length - 1)) {
            move(range, (long) range.position() + (cell == 0 ? -1 : 1));
            return true;
        }
        cell -= inset();
        int size = size(range);
        int start = thumbStart(trackLength() - size, range.position(), range.maximum());
        if (cell >= start && cell < start + size) {
            grab = cell - start;
            emit(Kind.DRAG_STARTED, range, range);
        } else {
            seek(range, cell - size / 2);
        }
        return true;
    }

    private void seek(Range range, int cell) {
        int travel = trackLength() - size(range);
        if (travel > 0) {
            move(range, Math.round((double) Math.clamp(cell, 0, travel) * range.maximum() / travel));
        }
    }

    /**
     * Moves the captured thumb while preserving its original grab offset.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     */
    @Override
    public void drag(int row, int column) {
        if (grab >= 0) {
            Observation.Cause prior = events.begin(Observation.Cause.POINTER);
            try {
                int cell = axis == Axis.VERTICAL ? row : column;
                seek(model.range(), cell - grab - inset());
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Releases the thumb when focus changes.
     * A new press is required to start another drag.
     */
    @Override
    public void blur() {
        cancelPress();
    }

    /**
     * Routes a pointer press through the scrollbar hit test. A track or arrow action can move the model
     * without capturing the pointer.
     *
     * @param row row relative to the bar
     * @param column column relative to the bar
     * @return whether the thumb captured the press
     */
    @Override public boolean press(int row, int column) {
        hit(row, column);
        return grab >= 0;
    }

    /**
     * Ends an active thumb gesture and reports DRAG_FINISHED. Release coordinates do not change the last
     * applied position.
     *
     * @param row release row relative to the bar
     * @param column release column relative to the bar
     */
    @Override public void release(int row, int column) {
        finish(Kind.DRAG_FINISHED);
    }

    /**
     * Completes a captured drag outside the track. Without capture there is no notification.
     */
    @Override public void releaseOutside() {
        finish(Kind.DRAG_FINISHED);
    }

    /**
     * Drops active capture and reports DRAG_CANCELLED. Previously applied movement is retained and repeated
     * cancellation has no effect.
     */
    @Override public void cancelPress() {
        finish(Kind.DRAG_CANCELLED);
    }

    private void finish(Kind kind) {
        if (grab >= 0) {
            Observation.Cause prior = events.begin(kind == Kind.DRAG_FINISHED ? Observation.Cause.POINTER : Observation.Cause.LIFECYCLE);
            try {
                grab = -1;
                if (changes != null && changes.active()) {
                    Range range = model.range();
                    emit(kind, range, range);
                }
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Releases standalone registrations and clears capture. Closing the bar leaves the shared model intact.
     */
    @Override public void close() {
        grab = -1;
        events.detach();
    }

    private String mark(Canvas canvas, int cell, int start, int end, boolean thumb) {
        if (style == Style.LEGACY || canvas.legacy()) {
            return glyph(canvas.ascii(), cell, start, end);
        }
        if (inset() > 0 && (cell == 0 || cell == length - 1)) {
            return canvas.glyph(cell == 0 ? axis == Axis.VERTICAL ? Role.UP : Role.LEFT
                    : axis == Axis.VERTICAL ? Role.DOWN : Role.RIGHT);
        }
        if (style == Style.BLOCK) {
            return canvas.glyph(thumb ? Role.GAUGE_FILL : Role.GAUGE_TRACK);
        }
        return canvas.track(axis == Axis.HORIZONTAL, cell, start, end);
    }

    /**
     * Draws the track and thumb from a fresh model snapshot.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override
    public void paint(Canvas canvas) {
        Range range = model.range();
        if (decorated() && conceal && range.maximum() == 0) {
            return;
        }
        int size = size(range);
        int start = inset() + thumbStart(trackLength() - size, range.position(), range.maximum());
        TrackInk inks = canvas.scrollInk();
        for (int cell = 0; cell < length; cell++) {
            int y = axis == Axis.VERTICAL ? cell : 0;
            int x = axis == Axis.HORIZONTAL ? cell : 0;
            if (canvas.visible(y, x, 1)) {
                boolean thumb = range.maximum() > 0 && cell >= start && cell < start + size;
                String glyph = range.maximum() == 0 ? " " : mark(canvas, cell, start, start + size, thumb);
                if (inset() > 0 && (cell == 0 && range.position() == 0
                        || cell == length - 1 && range.position() == range.maximum())) {
                    glyph = " ";
                }
                canvas.scrollCell(y, x, glyph, inks.cell(thumb));
            }
        }
    }
}
