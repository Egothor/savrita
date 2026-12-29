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
import org.egothor.savrita.render.GlyphSet.Role;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A single-row gauge layout with one decimal value and one bar.
 * The bar occupies the cells left after reserving the surrounding text.
 */
public final class GaugeFormat {
    /**
     * Right-aligned percentage before a bare bar. The format takes the integer percentage as its first
     * argument and the rendered bar as its second.
     */
    public static final String BEFORE = "%3d%% %s";
    /**
     * Right-aligned percentage before a bracketed bar. The format takes the integer percentage as its first
     * argument and the rendered bar as its second.
     */
    public static final String BEFORE_BRACKETS = "%3d%% [%s]";
    /**
     * Bare bar followed by a right-aligned percentage. The format takes the integer percentage as its first
     * argument and the rendered bar as its second.
     */
    public static final String AFTER = "%2$s %1$3d%%";
    /**
     * Bracketed bar followed by a right-aligned percentage. The format takes the integer percentage as its
     * first argument and the rendered bar as its second.
     */
    public static final String AFTER_BRACKETS = "[%2$s] %1$3d%%";

    /**
     * Controls the glyphs for filled and empty gauge cells. The chosen character profile determines which
     * patterns can be displayed.
     */
    public enum Style {
        /**
         * Solid blocks with a fractional final block, or hashes and dots in ASCII. The format takes the
         * integer percentage as its first argument and the rendered bar as its second.
         */
        BLOCKS(Role.GAUGE_FILL, Role.GAUGE_TRACK),
        /**
         * Dense shading over light shading, or hashes and dots in ASCII. The format takes the integer
         * percentage as its first argument and the rendered bar as its second.
         */
        SHADED(Role.GAUGE_SHADE, Role.GAUGE_TRACK),
        /**
         * Heavy and light rules, or equals signs and hyphens in ASCII. The format takes the integer
         * percentage as its first argument and the rendered bar as its second.
         */
        LINE(Role.GAUGE_LINE, Role.HORIZONTAL),
        /**
         * Only the last filled cell is marked, with a diamond or an ASCII hash. The format takes the
         * integer percentage as its first argument and the rendered bar as its second.
         */
        MARKER(Role.GAUGE_MARKER, Role.HORIZONTAL),
        /**
         * Hashes and dots in either profile. The format takes the integer percentage as its first argument
         * and the rendered bar as its second.
         */
        HASH(null, null);

        private final Role fill;
        private final Role track;

        Style(Role fill, Role track) {
            this.fill = fill;
            this.track = track;
        }
    }

    private static final java.util.List<Role> FRACTIONS = java.util.List.of(Role.HORIZONTAL_1, Role.HORIZONTAL_2,
            Role.HORIZONTAL_3, Role.HORIZONTAL_4, Role.HORIZONTAL_5, Role.HORIZONTAL_6, Role.HORIZONTAL_7);
    private static final Pattern TOKEN = Pattern.compile("%(?:%|(?:1\\$)?([1-9][0-9]{0,3})?d|(?:2\\$)?s)");
    private final String prefix;
    private final String suffix;
    private final Style style;
    private final String modernPrefix;
    private final String modernSuffix;
    private static final Pattern NUMBER = Pattern.compile("%(1\\$)?([12]?)d");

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
        for (int index = 0; index < format.length(); index = format.charAt(index) == '%' ? token.end() : index + 1) {
            if (Character.isISOControl(format.charAt(index))) {
                throw new IllegalArgumentException("Expected a single-line gauge format");
            }
            if (format.charAt(index) != '%') {
                continue;
            }
            if (!token.region(index, format.length()).lookingAt()) {
                throw new IllegalArgumentException("Invalid gauge token at " + index);
            }
            char conversion = format.charAt(token.end() - 1);
            if (conversion == 'd') {
                if (number || token.group(1) != null && Integer.parseInt(token.group(1)) > 4096) {
                    throw new IllegalArgumentException("Invalid gauge number");
                }
                number = true;
            } else if (conversion == 's') {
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
        modernPrefix = padded(prefix);
        modernSuffix = padded(suffix);
        if (prefix.formatted(100).length() > 4096 || suffix.formatted(100).length() > 4096) {
            throw new IllegalArgumentException("Gauge label too long");
        }
    }

    private static String padded(String format) {
        Matcher token = TOKEN.matcher(format);
        while (token.find()) {
            if (NUMBER.matcher(token.group()).matches()) {
                return format.substring(0, token.start()) + "%3d" + format.substring(token.end());
            }
        }
        return format;
    }

    // Fixed progress keeps its ten cells even when the row clips the closing bracket.
    void paint(View.Canvas canvas, int value, int limit, boolean fixed) {
        String left = String.format(Locale.ROOT, canvas.legacy() ? prefix : modernPrefix, value);
        String right = String.format(Locale.ROOT, canvas.legacy() ? suffix : modernSuffix, value);
        int offset = fixed ? canvas.clippedLeft() : 0;
        int start = Editor.cells(left, canvas.ascii()) - offset;
        int available = canvas.box().width() - start - Editor.cells(right, canvas.ascii());
        int length = fixed ? limit : Math.clamp(available, 0, limit);
        canvas.text(0, -offset, left);
        canvas.text(0, start + length, right);
        track(canvas, 0, start, length, value, style);
    }

    boolean sameAs(GaugeFormat other) {
        return style == other.style && prefix.equals(other.prefix) && suffix.equals(other.suffix);
    }

    static void track(View.Canvas canvas, int row, int start, int length, int value, Style style) {
        boolean fractional = style == Style.BLOCKS && !canvas.asciiGlyphs() && !canvas.basicGlyphs();
        int resolution = fractional ? 8 : 1;
        int units = canvas.legacy() ? (int) ((long) length * value * resolution / 100)
                : Quantize.scale(value, length * resolution);
        int filled = units / resolution;
        int fraction = units % resolution;
        String fill = style == Style.HASH ? "#" : canvas.glyph(style.fill);
        String track = style == Style.HASH ? "." : canvas.glyph(style.track);
        if (style != Style.MARKER) {
            draw(canvas, row, start, filled, "bar", fill);
        } else if (filled > 0) {
            draw(canvas, row, start, filled - 1, "track", track);
            draw(canvas, row, start + filled - 1, 1, "bar", fill);
        }
        if (fraction > 0) {
            draw(canvas, row, start + filled, 1, "bar", canvas.glyph(FRACTIONS.get(fraction - 1)));
            filled++;
        }
        draw(canvas, row, start + filled, length - filled, "track", track);
    }

    private static void draw(View.Canvas canvas, int row, int start, int count, String role, String glyph) {
        if (start < 0) {
            count += start;
            start = 0;
        }
        if (!canvas.visible(row, start, count)) {
            return;
        }
        View.Canvas segment = canvas.display(row, start, count, role);
        segment.repeat(0, 0, count, glyph);
    }
}
