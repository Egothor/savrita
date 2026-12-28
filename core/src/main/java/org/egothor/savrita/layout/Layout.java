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

package org.egothor.savrita.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Selects a representation and distributes cell allocations among adjacent panes.
 * All dimensions are integer counts of terminal cells, including decoration.
 */
public final class Layout {
    private Layout() {}

    /**
     * Structural minimum including padding, borders and separators.
     *
     * @param width allocated columns
     * @param height allocated rows
     * @param actions required keyboard action IDs
     */
    public record Variant(int width, int height, Set<String> actions) {
        /**
         * Creates a representation with an immutable copy of its keyboard actions.
         *
         * @param width minimum number of columns, including decoration
         * @param height minimum number of rows, including decoration
         * @param actions required action IDs, possibly empty
         * @throws IllegalArgumentException if either dimension is negative
         * @throws NullPointerException if the set or any action ID is null
         */
        public Variant {
            if (width < 0 || height < 0) {
                throw new IllegalArgumentException("Invalid variant");
            }
            actions = Set.copyOf(actions);
        }
    }

    /**
     * Result of one ordered scan.
     *
     * @param index first feasible index or -1 for fallback
     * @param checks descriptors examined
     */
    public record Choice(int index, int checks) {}

    /**
     * Selects the first representation whose minimum width and height fit the box.
     * The scan uses only the supplied dimensions and does not check action availability.
     *
     * @param box available cells
     * @param variants one to four descriptors in preference order
     * @return the zero-based index and number of checks, with index -1 if none fits
     * @throws IllegalArgumentException for an invalid list size
     * @throws NullPointerException if the box, list or an examined variant is null
     */
    public static Choice choose(Rect box, List<Variant> variants) {
        if (variants.isEmpty() || variants.size() > 4) {
            throw new IllegalArgumentException("Expected one to four variants");
        }
        for (int i = 0; i < variants.size(); i++) {
            Variant variant = variants.get(i);
            if (box.width() >= variant.width() && box.height() >= variant.height()) {
                return new Choice(i, i + 1);
            }
        }
        return new Choice(-1, variants.size());
    }

    /**
     * Axis sizes include the pane's own decoration. Equal minimum and preferred
     * sizes with zero weight give a fixed allocation.
     *
     * @param minimum minimum cells
     * @param preferred preferred cells at least as large as minimum
     * @param weight relative share of excess cells, zero for no fill
     */
    public record Part(int minimum, int preferred, int weight) {
        /**
         * Defines one child's size along the split axis.
         *
         * @param minimum least requested allocation in cells
         * @param preferred requested size in cells before distributing surplus
         * @param weight relative share of surplus, from 0 through 65,536
         * @throws IllegalArgumentException if the minimum is negative, the preferred size
         *         is below the minimum or the weight is outside the supported range
         */
        public Part {
            if (minimum < 0 || preferred < minimum || weight < 0 || weight > 65536) {
                throw new IllegalArgumentException("Invalid part");
            }
        }
    }

    /**
     * Reserves minima and separators, satisfies preferences in order and
     * distributes remaining cells by cumulative weight, rounding up at each edge.
     * Short allocations clip in order. A zero total weight leaves unused space.
     *
     * @param box parent allocation
     * @param horizontal true for columns, false for rows
     * @param parts one to 256 children
     * @param gaps one nonnegative cost per adjacent pair
     * @return an immutable list of child rectangles in input order, including empty allocations
     * @throws IllegalArgumentException for invalid counts or negative gaps
     * @throws NullPointerException if the box, either list or a list element is null
     */
    public static List<Rect> arrange(Rect box, boolean horizontal, List<Part> parts, List<Integer> gaps) {
        int count = parts.size();
        if (count < 1 || count > 256 || gaps.size() != count - 1) {
            throw new IllegalArgumentException("Invalid split");
        }
        long extra = horizontal ? box.width() : box.height();
        long total = 0;
        int[] sizes = new int[count];
        for (int i = 0; i < count; i++) {
            sizes[i] = parts.get(i).minimum();
            extra -= sizes[i];
            total += parts.get(i).weight();
        }
        for (int gap : gaps) {
            if (gap < 0) {
                throw new IllegalArgumentException("Negative gap");
            }
            extra -= gap;
        }
        extra = Math.max(0, extra);
        for (int i = 0; i < count; i++) {
            int add = (int) Math.min(extra, parts.get(i).preferred() - sizes[i]);
            sizes[i] += add;
            extra -= add;
        }
        ArrayList<Rect> result = new ArrayList<>(count);
        long cumulative = 0;
        long allocated = 0;
        for (int i = 0; i < count; i++) {
            cumulative += parts.get(i).weight();
            long share = total == 0 ? 0 : Math.ceilDiv(extra * cumulative, total);
            int size = sizes[i] + (int) (share - allocated);
            allocated = share;
            result.add(horizontal ? box.split(size)[0] : box.top(size));
            box = remaining(box, horizontal, size);
            if (i < gaps.size()) {
                box = remaining(box, horizontal, gaps.get(i));
            }
        }
        return List.copyOf(result);
    }

    private static Rect remaining(Rect box, boolean horizontal, int size) {
        return horizontal ? box.split(size)[1] : box.below(size);
    }
}
