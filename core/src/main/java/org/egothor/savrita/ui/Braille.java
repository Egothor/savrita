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

import java.util.Arrays;

/**
 * Maintains a reusable raster in viewport coordinates. Each plotted dot adds to the existing pattern by
 * union.
 */
final class Braille {
    private static final String[] GLYPHS = new String[256];
    static {
        for (int mask = 0; mask < GLYPHS.length; mask++) {
            GLYPHS[mask] = String.valueOf((char) (0x2800 + mask));
        }
    }

    private byte[] cells = new byte[0];
    private int width;
    private int height;

    int capacity() {
        return cells.length;
    }

    void reset(int columns, int rows) {
        if (columns < 0 || rows < 0 || (long) columns * rows > 65536) {
            throw new IllegalArgumentException("Invalid raster");
        }
        width = columns;
        height = rows;
        int size = width * height;
        if (size > cells.length) {
            cells = new byte[size];
        } else {
            Arrays.fill(cells, 0, size, (byte) 0);
        }
    }

    void point(int x, int y) {
        if (x >= 0 && x < width * 2 && y >= 0 && y < height * 4) {
            int bit = y % 4 == 3 ? 6 + x % 2 : y % 4 + 3 * (x % 2);
            cells[y / 4 * width + x / 2] |= (byte) (1 << bit);
        }
    }

    String glyph(int column, int row) {
        return GLYPHS[Byte.toUnsignedInt(cells[row * width + column])];
    }

    // Clip the dominant coordinate before sampling. The minor coordinate
    // stays on the original segment even when an endpoint lies off screen.
    void segment(int x0, int y0, int x1, int y1) {
        long dx = (long) x1 - x0;
        long dy = (long) y1 - y0;
        boolean horizontal = Math.abs(dx) >= Math.abs(dy);
        int start = horizontal ? x0 : y0;
        int end = horizontal ? x1 : y1;
        int minor = horizontal ? y0 : x0;
        long rise = horizontal ? dy : dx;
        int limit = horizontal ? width * 2 : height * 4;
        if (start == end) {
            point(x0, y0);
            return;
        }
        int first = Math.max(0, Math.min(start, end));
        int last = Math.min(limit - 1, Math.max(start, end));
        for (int major = first; major <= last; major++) {
            int other = (int) Math.round(minor + ((double) major - start) * rise / ((long) end - start));
            if (horizontal) {
                point(major, other);
            } else {
                point(other, major);
            }
        }
    }
}
