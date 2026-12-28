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
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Independent scroll control for a finite sequence of items.
 * The model owns the position. The bar reads a fresh range after layout
 * and on each input event. Use one bar per axis on the UI owner thread.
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
            grab = -1;
            length = next;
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

    static int thumbSize(int length, int page, int total) {
        if (length == 0 || total <= page) {
            return length;
        }
        return Math.max(1, (int) ((long) length * page / total));
    }

    static int thumbStart(int travel, int position, int maximum) {
        return maximum == 0 ? 0 : (int) Math.round((double) position * travel / maximum);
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
        return range.maximum() == 0 ? length : thumbSize(length, range.page(), range.total());
    }

    private boolean move(Range range, long position) {
        int next = Math.clamp(position, 0, range.maximum());
        if (next == range.position()) {
            return false;
        }
        model.position(next);
        invalidate.run();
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
        grab = -1;
        int cell = axis == Axis.VERTICAL ? row : column;
        Range range = model.range();
        if (cell < 0 || cell >= length || length < 2 || range.maximum() == 0) {
            return false;
        }
        int size = size(range);
        int start = thumbStart(length - size, range.position(), range.maximum());
        if (cell >= start && cell < start + size) {
            grab = cell - start;
        } else {
            seek(range, cell - size / 2);
        }
        return true;
    }

    private void seek(Range range, int cell) {
        int travel = length - size(range);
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
            int cell = axis == Axis.VERTICAL ? row : column;
            seek(model.range(), cell - grab);
        }
    }

    /**
     * Releases the thumb when focus changes.
     * A new press is required to start another drag.
     */
    @Override
    public void blur() {
        grab = -1;
    }

    /**
     * Draws the track and thumb from a fresh model snapshot.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override
    public void paint(Canvas canvas) {
        Range range = model.range();
        int size = size(range);
        int start = thumbStart(length - size, range.position(), range.maximum());
        for (int cell = 0; cell < length; cell++) {
            int y = axis == Axis.VERTICAL ? cell : 0;
            int x = axis == Axis.HORIZONTAL ? cell : 0;
            if (canvas.visible(y, x, 1)) {
                boolean thumb = cell >= start && cell < start + size;
                String state = thumb && canvas.focused() ? "focus" : "";
                canvas.strip(y, x, 1, thumb ? "thumb" : "track", state).text(0, glyph(canvas.ascii(), cell, start, start + size));
            }
        }
    }
}
