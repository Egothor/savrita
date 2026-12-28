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

/**
 * Describes a rectangular cell allocation with exclusive right and bottom edges.
 * Empty rectangles retain their origin. Splits clamp the requested size to the available axis.
 *
 * @param x zero-based left column
 * @param y zero-based top row
 * @param width number of columns
 * @param height number of rows
 */
public record Rect(int x, int y, int width, int height) {
    /**
     * Validates nonnegative bounds and representable exclusive edges.
     *
     * @param x zero-based left column
     * @param y zero-based top row
     * @param width number of columns
     * @param height number of rows
     * @throws IllegalArgumentException if any argument is negative or an exclusive edge
     *         exceeds {@link Integer#MAX_VALUE}
     */
    public Rect {
        if (x < 0 || y < 0 || width < 0 || height < 0
                || x > Integer.MAX_VALUE - width || y > Integer.MAX_VALUE - height) {
            throw new IllegalArgumentException("Invalid rectangle");
        }
    }

    /**
     * Takes a fixed-height row band from the top.
     *
     * @param count requested height
     * @return a band with the original origin and width, empty when count is nonpositive
     */
    public Rect top(int count) {
        return new Rect(x, y, width, Math.clamp(count, 0, height));
    }

    /**
     * Allocates the remaining height after a row band.
     *
     * @param count requested height to skip
     * @return the remaining rows, starting at the bottom edge if count reaches the height
     */
    public Rect below(int count) {
        int skip = Math.clamp(count, 0, height);
        return new Rect(x, y + skip, width, height - skip);
    }

    /**
     * Splits columns at a fixed width, giving the remainder to the second control.
     *
     * @param count requested first width
     * @return a new array containing the left allocation at index 0 and the remainder at index 1
     */
    public Rect[] split(int count) {
        int left = Math.clamp(count, 0, width);
        return new Rect[]{new Rect(x, y, left, height), new Rect(x + left, y, width - left, height)};
    }
}
