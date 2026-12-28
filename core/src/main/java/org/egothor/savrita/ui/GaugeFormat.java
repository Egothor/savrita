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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A single-row gauge layout with one decimal value and one bar.
 * The bar occupies the cells left after reserving the surrounding text.
 */
public final class GaugeFormat {
    /** Right-aligned percentage before a bare bar. */
    public static final String BEFORE = "%3d%% %s";
    /** Right-aligned percentage before a bracketed bar. */
    public static final String BEFORE_BRACKETS = "%3d%% [%s]";
    /** Bare bar followed by a right-aligned percentage. */
    public static final String AFTER = "%2$s %1$3d%%";
    /** Bracketed bar followed by a right-aligned percentage. */
    public static final String AFTER_BRACKETS = "[%2$s] %1$3d%%";

    /** Glyphs for the filled and empty parts of a gauge. */
    public enum Style {
        /** Solid blocks with a fractional final block, or hashes and dots in ASCII. */
        BLOCKS("█", "░", "#", "."),
        /** Dense shading over light shading, or hashes and dots in ASCII. */
        SHADED("▓", "░", "#", "."),
        /** Heavy and light rules, or equals signs and hyphens in ASCII. */
        LINE("━", "─", "=", "-"),
        /** Only the last filled cell is marked, with a diamond or an ASCII hash. */
        MARKER("◆", "─", "#", "-"),
        /** Hashes and dots in either profile. */
        HASH("#", ".", "#", ".");

        private final String fill;
        private final String track;
        private final String asciiFill;
        private final String asciiTrack;

        Style(String fill, String track, String asciiFill, String asciiTrack) {
            this.fill = fill;
            this.track = track;
            this.asciiFill = asciiFill;
            this.asciiTrack = asciiTrack;
        }
    }

    private static final Pattern TOKEN = Pattern.compile("%(?:%|(?:1\\$)?([1-9][0-9]{0,3})?d|(?:2\\$)?s)");
    private final String prefix;
    private final String suffix;
    private final Style style;

    /**
     * Parses a layout once, before the first paint.
     *
     * @param format literal text with one %d (optional width up to 4096), one %s and %% for a percent sign.
     *               Explicit positions 1$ for the number and 2$ for the bar are optional.
     * @param style bar glyphs
     * @throws IllegalArgumentException for malformed layouts or control characters
     * @throws NullPointerException for a null argument
     */
    public GaugeFormat(String format, Style style) {
        if (format.length() > 4096) {
            throw new IllegalArgumentException("Gauge format too long");
        }
        this.style = Objects.requireNonNull(style);
        Matcher token = TOKEN.matcher(format);
        boolean number = false;
        int bar = -1;
        for (int index = 0; index < format.length(); index++) {
            if (Character.isISOControl(format.charAt(index))) {
                throw new IllegalArgumentException("Expected a single-line gauge format");
            }
            if (format.charAt(index) != '%') {
                continue;
            }
            if (!token.region(index, format.length()).lookingAt()) {
                throw new IllegalArgumentException("Invalid gauge token at " + index);
            }
            index = token.end() - 1;
            if (format.charAt(index) == 'd') {
                if (number || token.group(1) != null && Integer.parseInt(token.group(1)) > 4096) {
                    throw new IllegalArgumentException("Invalid gauge number");
                }
                number = true;
            } else if (format.charAt(index) == 's') {
                if (bar >= 0) {
                    throw new IllegalArgumentException("Duplicate gauge bar");
                }
                bar = token.start();
            }
        }
        if (!number || bar < 0) {
            throw new IllegalArgumentException("Expected one number and one bar");
        }
        prefix = format.substring(0, bar);
        suffix = format.substring(bar + (format.startsWith("%s", bar) ? 2 : 4));
        if (prefix.formatted(100).length() > 4096 || suffix.formatted(100).length() > 4096) {
            throw new IllegalArgumentException("Gauge label too long");
        }
    }

    // Fixed progress keeps its ten cells even when the row clips the closing bracket.
    void paint(View.Canvas canvas, int value, int limit, boolean fixed) {
        String left = String.format(Locale.ROOT, prefix, value);
        String right = String.format(Locale.ROOT, suffix, value);
        int offset = fixed ? canvas.clippedLeft() : 0;
        int start = Editor.cells(left, canvas.ascii()) - offset;
        int available = canvas.box().width() - start - Editor.cells(right, canvas.ascii());
        int length = fixed ? limit : Math.clamp(available, 0, limit);
        canvas.text(0, -offset, left);
        canvas.text(0, start + length, right);
        int filled = (int) ((long) length * value / 100);
        int fraction = style == Style.BLOCKS && !canvas.ascii()
                ? (int) ((long) length * value % 100 * 8 / 100) : 0;
        String fill = canvas.ascii() ? style.asciiFill : style.fill;
        String track = canvas.ascii() ? style.asciiTrack : style.track;
        if (style != Style.MARKER) {
            draw(canvas, start, filled, "bar", fill);
        } else if (filled > 0) {
            draw(canvas, start, filled - 1, "track", track);
            draw(canvas, start + filled - 1, 1, "bar", fill);
        }
        if (fraction > 0) {
            draw(canvas, start + filled, 1, "bar", "▏▎▍▌▋▊▉".substring(fraction - 1, fraction));
            filled++;
        }
        draw(canvas, start + filled, length - filled, "track", track);
    }

    private static void draw(View.Canvas canvas, int start, int count, String role, String glyph) {
        if (start < 0) {
            count += start;
            start = 0;
        }
        if (!canvas.visible(0, start, count)) {
            return;
        }
        View.Canvas segment = canvas.strip(0, start, count, role, "");
        for (int column = 0; column < count; column += Math.min(4096, count - column)) {
            int width = Math.min(4096, count - column);
            if (segment.visible(0, column, width)) {
                segment.text(0, column, glyph.repeat(width));
            }
        }
    }
}
