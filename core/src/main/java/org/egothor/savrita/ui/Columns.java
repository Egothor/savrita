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
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.egothor.savrita.render.GlyphSet.Role;

/**
 * Immutable presentation metadata for local and virtual tables. A direction
 * describes an existing application order. It never requests or performs sorting.
 */
public final class Columns {
    /**
     * Records ordering supplied by the application. The direction describes the displayed data without
     * sorting it.
     */
    public enum Direction {
        /**
         * No ordering indicated. The application supplies no direction for this column.
         */
        NONE,
        /**
         * Smallest first. The indicated order proceeds toward larger values.
         */
        ASCENDING,
        /**
         * Largest first. The indicated order proceeds toward smaller values.
         */
        DESCENDING
    }

    private record Column(String caption, boolean right, Direction direction) {}
    private final List<Column> entries;
    private final boolean rules;

    /**
     * Creates left-aligned columns with empty captions and visible separators.
     *
     * @param count number of columns from 1 to 16
     * @throws IllegalArgumentException if the count is outside that range
     */
    public Columns(int count) {
        if (count < 1 || count > 16) {
            throw new IllegalArgumentException("Expected 1–16 columns");
        }
        entries = Collections.nCopies(count, new Column("", false, Direction.NONE));
        rules = true;
    }

    private Columns(List<Column> entries, boolean rules) {
        this.entries = List.copyOf(entries);
        this.rules = rules;
    }

    /**
     * Counts the configured columns, including those outside the visible viewport. The count is independent
     * of the current allocation.
     *
     * @return column count
     */
    public int count() {
        return entries.size();
    }

    /**
     * Reports whether this column definition requests vertical rules. The setting affects presentation and
     * leaves column order unchanged.
     *
     * @return whether vertical separators are drawn
     */
    public boolean rules() {
        return rules;
    }

    /**
     * Reads the optional column heading.
     *
     * @param index zero-based column
     * @return supplied caption or empty text
     * @throws IndexOutOfBoundsException for an index outside the configured columns
     */
    public String caption(int index) {
        return entries.get(index).caption();
    }

    /**
     * Tests the column alignment.
     *
     * @param index zero-based column
     * @return true for right alignment
     * @throws IndexOutOfBoundsException for an index outside the configured columns
     */
    public boolean right(int index) {
        return entries.get(index).right();
    }

    /**
     * Reads the sort indicator.
     *
     * @param index zero-based column
     * @return supplied ordering
     * @throws IndexOutOfBoundsException for an index outside the configured columns
     */
    public Direction direction(int index) {
        return entries.get(index).direction();
    }

    /**
     * Changes separator visibility.
     *
     * @param enabled whether to show vertical separators
     * @return updated metadata
     */
    public Columns rules(boolean enabled) {
        return new Columns(entries, enabled);
    }

    /**
     * Changes a heading.
     *
     * @param index zero-based column
     * @param caption nonblank heading of at most 128 UTF-16 units
     * @return a new definition with the supplied caption
     * @throws IndexOutOfBoundsException for an index outside the configured columns
     * @throws NullPointerException for a null caption
     * @throws IllegalArgumentException for blank or oversized text
     */
    public Columns header(int index, String caption) {
        Controls.caption(caption);
        ArrayList<Column> copy = new ArrayList<>(entries);
        copy.set(index, new Column(caption, right(index), direction(index)));
        return new Columns(copy, rules);
    }

    /**
     * Changes the alignment.
     *
     * @param index zero-based column
     * @param enabled whether to align to the right
     * @return a new definition with the requested alignment
     * @throws IndexOutOfBoundsException for an index outside the configured columns
     */
    public Columns right(int index, boolean enabled) {
        ArrayList<Column> copy = new ArrayList<>(entries);
        copy.set(index, new Column(caption(index), enabled, direction(index)));
        return new Columns(copy, rules);
    }

    /**
     * Replaces the single ordering indicator.
     *
     * @param index zero-based column
     * @param direction actual order or {@link Direction#NONE} to clear
     * @return a new definition with the previous indicator cleared
     * @throws IndexOutOfBoundsException for an index outside the configured columns
     * @throws NullPointerException for a null direction
     */
    public Columns sort(int index, Direction direction) {
        Objects.checkIndex(index, count());
        Objects.requireNonNull(direction);
        ArrayList<Column> copy = new ArrayList<>(count());
        for (int i = 0; i < count(); i++) {
            copy.add(new Column(caption(i), right(i), i == index ? direction : Direction.NONE));
        }
        return new Columns(copy, rules);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Columns columns && rules == columns.rules && entries.equals(columns.entries);
    }

    @Override
    public int hashCode() {
        return Objects.hash(entries, rules);
    }

    void draw(View.Canvas line, int x, int width, int index, String text, boolean header) {
        if (width <= 0) {
            return;
        }
        Direction order = direction(index);
        if (header && order != Direction.NONE) {
            line.text(0, x + --width, line.glyph(order == Direction.ASCENDING ? Role.UP : Role.DOWN));
        }
        int padding = right(index) ? Math.max(0, width - Editor.cells(text, line.ascii())) : 0;
        line.text(0, x + padding, width - padding, text);
    }
}
