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

import java.util.Locale;
import java.util.Objects;

/**
 * Static, centered text banner with a compact caption for small allocations.
 * The five-row alphabet uses only terminal cells.
 */
public class Logo implements View {
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 -";
    // Each group of three bits is one row, most significant bit on the left.
    private static final int[] LETTERS = {
        0b010_101_111_101_101, 0b110_101_110_101_110, 0b111_100_100_100_111, 0b110_101_101_101_110,
        0b111_100_110_100_111, 0b111_100_110_100_100, 0b111_100_101_101_101, 0b101_101_111_101_101,
        0b111_010_010_010_111, 0b001_001_001_101_111, 0b101_101_110_101_101, 0b100_100_100_100_111,
        0b101_111_101_101_101, 0b101_111_111_111_101, 0b111_101_101_101_111, 0b111_101_111_100_100,
        0b111_101_101_111_011, 0b110_101_110_101_101, 0b111_100_111_001_111, 0b111_010_010_010_010,
        0b101_101_101_101_111, 0b101_101_101_101_010, 0b101_101_111_111_101, 0b101_101_010_101_101,
        0b101_101_010_010_010, 0b111_001_010_100_111, 0b010_101_111_101_010, 0b010_110_010_010_111,
        0b111_001_111_100_111, 0b111_001_111_001_111, 0b101_101_111_001_001, 0b111_100_111_001_110,
        0b111_100_111_101_111, 0b111_001_010_010_010, 0b111_101_111_101_111, 0b111_101_111_001_111,
        0, 0b000_000_111_000_000
    };

    private final boolean light;
    private final String caption;
    private final String[] rows = new String[5];
    private final String[] blocks = new String[5];

    /**
     * Prepares a banner. The full presentation uses uppercase letters,
     * while the compact caption preserves case.
     *
     * @param caption 1 to 64 ASCII letters, digits, spaces or hyphens, with at least one non-space
     * @throws IllegalArgumentException for unsupported or blank text
     * @throws NullPointerException for a null caption
     */
    public Logo(String caption) {
        this(caption, false);
    }

    /**
     * Creates an optional lighter modern wordmark.
     *
     * @param caption supported letters, digits, spaces and hyphens
     * @param light use shaded blocks on detailed modern profiles
     */
    public Logo(String caption, boolean light) {
        this.light = light;
        this.caption = Objects.requireNonNull(caption);
        if (caption.length() > 64 || caption.isBlank() || !caption.matches("[A-Za-z0-9 -]+")) {
            throw new IllegalArgumentException("Expected 1–64 letters, digits, spaces or hyphens");
        }
        String text = caption.toUpperCase(Locale.ROOT);
        for (int row = 0; row < rows.length; row++) {
            StringBuilder line = new StringBuilder(text.length() * 4 - 1);
            for (int index = 0; index < text.length(); index++) {
                if (index > 0) {
                    line.append(' ');
                }
                int letter = LETTERS[ALPHABET.indexOf(text.charAt(index))];
                int bits = letter >> (3 * (4 - row));
                for (int bit = 2; bit >= 0; bit--) {
                    line.append((bits & (1 << bit)) == 0 ? ' ' : '#');
                }
            }
            rows[row] = line.toString();
            blocks[row] = rows[row].replace('#', light ? '▒' : '█');
        }
    }

    /**
     * Excludes this display from keyboard traversal.
     *
     * @return false because this display accepts no input
     */
    @Override public boolean focusable() {
        return false;
    }

    /**
     * Centers the five-row banner or falls back to the original caption when space is limited.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        int width = canvas.box().width();
        int height = canvas.box().height();
        if (width < rows[0].length() || height < rows.length) {
            int column = Math.max(0, (width - caption.length()) / 2);
            if (canvas.visible(height / 2, column, caption.length())) {
                canvas.text(height / 2, column, caption);
            }
            return;
        }
        int column = (width - rows[0].length()) / 2;
        int top = (height - rows.length) / 2;
        for (int row = 0; row < rows.length; row++) {
            if (canvas.visible(top + row, column, rows[row].length())) {
                String line = canvas.asciiGlyphs() || light && !canvas.detailed() ? rows[row] : blocks[row];
                if (canvas.legacy()) {
                    canvas.text(top + row, column, line);
                } else {
                    canvas.display(top + row, column, line.length(), "bar").text(0, line);
                }
            }
        }
    }
}
