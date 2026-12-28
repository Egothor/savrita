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

package org.egothor.savrita.render;

/**
 * Defines the color model assumed by the renderer. Indexed profiles use standard xterm
 * colors. The terminal default is represented by -1 and has unknown luminance.
 */
public enum Palette {
    /**
     * Uses direct 24-bit RGB output.
     * Explicit colors pass through unchanged.
     */
    RGB,
    /**
     * Uses the first 16 entries of the standard xterm palette.
     * Color mapping selects the closest of indices 0 through 15.
     */
    ANSI16,
    /**
     * Uses all 256 entries of the standard xterm palette.
     * Color mapping considers the base colors, color cube and grayscale ramp.
     */
    ANSI256,
    /**
     * Uses the terminal default foreground and background.
     * Explicit color requests map to the default value {@code -1}.
     */
    MONO,
    /**
     * Represents a terminal whose color capabilities are unknown.
     * The renderer uses terminal defaults and assumes no color contrast.
     */
    UNKNOWN;

    private static final int[] COLORS = xterm();

    private static int[] xterm() {
        int[] colors = {
            0x000000, 0xcd0000, 0x00cd00, 0xcdcd00, 0x0000ee, 0xcd00cd, 0x00cdcd, 0xe5e5e5,
            0x7f7f7f, 0xff0000, 0x00ff00, 0xffff00, 0x5c5cff, 0xff00ff, 0x00ffff, 0xffffff
        };
        int[] values = java.util.Arrays.copyOf(colors, 256);
        int[] levels = {0, 95, 135, 175, 215, 255};
        int index = 16;
        for (int red : levels) {
            for (int green : levels) {
                for (int blue : levels) {
                    values[index++] = red << 16 | green << 8 | blue;
                }
            }
        }
        for (int gray = 8; gray <= 238; gray += 10) {
            values[index++] = gray * 0x010101;
        }
        return values;
    }

    /**
     * Maps a requested color to its effective display value. Indexed profiles use the
     * nearest xterm entry by squared RGB distance, breaking ties by lower index.
     *
     * @param rgb 24-bit RGB or -1 for terminal default
     * @return the input for direct RGB, the selected indexed color for an indexed profile,
     *         or -1 for a terminal default, monochrome or unknown palette
     * @throws IllegalArgumentException for a color outside the supported range
     */
    public int map(int rgb) {
        check(rgb);
        if (rgb == -1 || this == MONO || this == UNKNOWN) {
            return -1;
        }
        return this == RGB ? rgb : COLORS[index(rgb)];
    }

    /**
     * Finds the nearest indexed color, including the first matching index for duplicates.
     *
     * @param rgb explicit 24-bit RGB
     * @return ANSI palette index
     * @throws IllegalArgumentException if the color is invalid or the profile is not indexed
     */
    public int index(int rgb) {
        check(rgb);
        if (rgb == -1 || this != ANSI16 && this != ANSI256) {
            throw new IllegalArgumentException("Expected explicit color and indexed palette");
        }
        int count = this == ANSI16 ? 16 : 256;
        int best = 0;
        int distance = Integer.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            int current = COLORS[i];
            int red = (rgb >> 16) - (current >> 16);
            int green = (rgb >> 8 & 255) - (current >> 8 & 255);
            int blue = (rgb & 255) - (current & 255);
            int candidate = red * red + green * green + blue * blue;
            if (candidate < distance) {
                distance = candidate;
                best = i;
            }
        }
        return best;
    }

    private static void check(int rgb) {
        if (rgb < -1 || rgb > 0xffffff) {
            throw new IllegalArgumentException("Invalid RGB color");
        }
    }

    /**
     * Tests mapped backgrounds for a relative luminance ratio of at least 1.4.
     * This heuristic assumes the configured palette and rejects unknown defaults.
     *
     * @param rgb1 first RGB or -1 for terminal default
     * @param rgb2 second RGB or -1 for terminal default
     * @return whether the pair supports an implicit boundary
     * @throws IllegalArgumentException for invalid colors
     */
    public boolean distinct(int rgb1, int rgb2) {
        int first = map(rgb1);
        int second = map(rgb2);
        if (first < 0 || second < 0 || first == second) {
            return false;
        }
        return contrast(first, second) >= 1.4;
    }

    /**
     * Measures the relative luminance ratio of two effective RGB colors.
     *
     * @param first foreground RGB or -1 for the terminal default
     * @param second background RGB or -1 for the terminal default
     * @return ratio from 1 to 21, or zero when either color is unknown
     * @throws IllegalArgumentException for invalid colors
     */
    public static double contrast(int first, int second) {
        check(first);
        check(second);
        if (first < 0 || second < 0) {
            return 0;
        }
        double a = luminance(first) + 0.05;
        double b = luminance(second) + 0.05;
        return Math.max(a, b) / Math.min(a, b);
    }

    private static double luminance(int rgb) {
        return 0.2126 * linear(rgb >> 16) + 0.7152 * linear(rgb >> 8 & 255) + 0.0722 * linear(rgb & 255);
    }

    private static double linear(int component) {
        double c = component / 255.0;
        return c <= 0.04045 ? c / 12.92 : StrictMath.pow((c + 0.055) / 1.055, 2.4);
    }
}
