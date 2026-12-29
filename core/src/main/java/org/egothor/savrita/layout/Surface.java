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

import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme.Style;

/**
 * Computes content bounds and paints the decoration of a rectangular allocation.
 * Resolve structural styles before allocating cells so transient states do not move boundaries.
 */
public final class Surface {
    private Surface() {}

    /**
     * Selects the border glyphs for a surface with a line border.
     * The theme determines whether the border is present.
     */
    public enum Border {
        /**
         * Draws single strokes with square corners.
         * This is the default shape for {@link Surface#paint(Frame, Rect, Style)}.
         */
        PLAIN("─", "│", "┌", "┐", "└", "┘"),
        /**
         * Draws single strokes with rounded corners.
         * The rounded corners require a Unicode profile and at least two cells on each axis.
         */
        ROUNDED("─", "│", "╭", "╮", "╰", "╯"),
        /**
         * Draws double strokes in the Unicode profile.
         * The ASCII profile uses the common single-character fallback.
         */
        DOUBLE("═", "║", "╔", "╗", "╚", "╝"),
        /**
         * Draws heavy strokes in the Unicode profile.
         * The ASCII profile uses the common single-character fallback.
         */
        THICK("━", "┃", "┏", "┓", "┗", "┛");

        private final String horizontal;
        private final String vertical;
        private final String topLeft;
        private final String topRight;
        private final String bottomLeft;
        private final String bottomRight;

        Border(String horizontal, String vertical, String topLeft, String topRight,
               String bottomLeft, String bottomRight) {
            this.horizontal = horizontal;
            this.vertical = vertical;
            this.topLeft = topLeft;
            this.topRight = topRight;
            this.bottomLeft = bottomLeft;
            this.bottomRight = bottomRight;
        }
    }

    /**
     * Computes the boundary cost from non-transient styles before allocating cells.
     * Transparent or structurally reversed backgrounds require an explicit boundary in auto mode.
     *
     * @param palette terminal palette
     * @param split structural split style
     * @param first first base surface
     * @param second adjacent base surface
     * @return the gap for space, one cell for line, zero for none, surface or
     *         adaptive, or zero for auto only when the backgrounds are distinguishable
     * @throws IllegalArgumentException if the split style specifies an unsupported separation mode
     */
    public static int separation(Palette palette, Style split, Style first, Style second) {
        return switch (split.separation()) {
            case "none", "surface", "adaptive" -> 0;
            case "space" -> split.gap();
            case "line" -> 1;
            case "auto" -> distinct(palette, first, second) ? 0 : 1;
            default -> throw new IllegalArgumentException("Invalid separation");
        };
    }

    /**
     * Checks whether two opaque surfaces have a usable implicit boundary.
     *
     * @param palette effective terminal palette
     * @param first adjacent surface
     * @param second adjacent surface
     * @return true when the mapped backgrounds provide separation
     */
    public static boolean distinct(Palette palette, Style first, Style second) {
        return ((first.attributes() | second.attributes()) & 4) == 0
                && first.background() >= 0 && second.background() >= 0
                && palette.distinct(first.background(), second.background());
    }

    /**
     * Counts both edges of an allocation, including optional border cells.
     *
     * @param style structural style
     * @return twice the padding plus two cells if the border is enabled
     */
    public static int overhead(Style style) {
        return 2 * (style.padding() + (style.border() ? 1 : 0));
    }

    /**
     * Fills all allocated cells and draws an optional single-cell border.
     *
     * @param frame target frame
     * @param box allocated rectangle including border and padding
     * @param style resolved surface style
     * @return the supplied box inset by padding and any border, with each axis clipped to zero
     * @throws IllegalStateException if the frame has already been presented
     * @throws IllegalArgumentException if the style has invalid colors or attribute bits
     */
    public static Rect paint(Frame frame, Rect box, Style style) {
        return paint(frame, box, style, Border.PLAIN);
    }

    /**
     * Draws a surface with the requested border shape when the style has a border.
     *
     * @param frame target frame
     * @param box allocated rectangle including border and padding
     * @param style resolved surface style
     * @param border requested shape with a common ASCII fallback
     * @return the supplied box inset by padding and any border, with each axis clipped to zero
     * @throws NullPointerException for a null argument
     * @throws IllegalStateException if the frame has already been presented
     * @throws IllegalArgumentException if the style has invalid colors or attribute bits
     */
    public static Rect paint(Frame frame, Rect box, Style style, Border border) {
        java.util.Objects.requireNonNull(border);
        frame.fill(box, ink(style));
        paintBorder(frame, box, style, border);
        return content(box, style);
    }

    /**
     * Draws only the border of an allocation, preserving the cells inside it.
     *
     * @param frame target frame
     * @param box allocated rectangle including the border
     * @param style resolved surface style
     * @param border requested border shape
     */
    public static void paintBorder(Frame frame, Rect box, Style style, Border border) {
        if (style.border() && box.width() > 0 && box.height() > 0) {
            Ink edge = new Ink(style.borderColor(), style.fill(), 0);
            Rect bottom = box.below(box.height() - 1);
            horizontalLine(frame, box, edge, border);
            horizontalLine(frame, bottom, edge, border);
            if (!frame.glyphs().ascii(frame.profile()) && box.width() > 1 && box.height() > 1) {
                frame.text(box, 0, corner(frame, border, GlyphSet.Role.TOP_LEFT, border.topLeft), edge);
                frame.text(box, box.width() - 1, corner(frame, border, GlyphSet.Role.TOP_RIGHT, border.topRight), edge);
                frame.text(bottom, 0, corner(frame, border, GlyphSet.Role.BOTTOM_LEFT, border.bottomLeft), edge);
                frame.text(bottom, box.width() - 1, corner(frame, border, GlyphSet.Role.BOTTOM_RIGHT, border.bottomRight), edge);
            }
            for (int y = 1; y < box.height() - 1 && y < frame.profile().rows(); y++) {
                Rect row = box.below(y);
                frame.text(row, 0, vertical(frame, border), edge);
                frame.text(row, box.width() - 1, vertical(frame, border), edge);
            }
        }
    }

    /**
     * Computes the content rectangle independently of painting.
     *
     * @param box allocated cells including decoration
     * @param style resolved structural style
     * @return the supplied box inset by padding and any border, with each axis clipped to zero
     */
    public static Rect content(Rect box, Style style) {
        int inset = overhead(style) / 2;
        return new Rect(box.x() + Math.min(inset, box.width()), box.y() + Math.min(inset, box.height()),
                Math.max(0, box.width() - 2 * inset), Math.max(0, box.height() - 2 * inset));
    }

    /**
     * Returns the text attributes and inherited fill for a resolved style.
     *
     * @param style resolved style
     * @return requested foreground, effective fill and attributes before palette mapping
     * @throws IllegalArgumentException if the foreground, fill or attributes are outside the ink range
     */
    public static Ink ink(Style style) {
        return new Ink(style.foreground(), style.fill(), style.attributes(), style.disabled());
    }

    /**
     * Fills a separator and draws a line unless the split uses space separation.
     *
     * @param frame target frame
     * @param box separator allocation
     * @param split split style
     * @param horizontal true for side-by-side panes
     * @throws IllegalStateException if the frame has already been presented
     * @throws IllegalArgumentException if the style has invalid colors or attribute bits
     */
    public static void divider(Frame frame, Rect box, Style split, boolean horizontal) {
        frame.fill(box, ink(split));
        if (box.width() == 0 || box.height() == 0 || split.separation().equals("space")) {
            return;
        }
        if (horizontal) {
            for (int y = 0; y < box.height() && y < frame.profile().rows(); y++) {
                frame.text(box.below(y), 0, vertical(frame, Border.PLAIN), ink(split));
            }
        } else {
            horizontalLine(frame, box, ink(split), Border.PLAIN);
        }
    }

    private static String corner(Frame frame, Border border, GlyphSet.Role role, String explicit) {
        return border == Border.PLAIN || frame.glyphs().basic() ? frame.glyph(role) : explicit;
    }

    private static String vertical(Frame frame, Border border) {
        return border == Border.PLAIN || frame.glyphs().ascii(frame.profile()) || frame.glyphs().basic()
                ? frame.glyph(GlyphSet.Role.VERTICAL) : border.vertical;
    }

    /**
     * Draws a horizontal rule with the same shape and profile fallback as a border.
     *
     * @param frame target frame
     * @param box clipped rule allocation
     * @param ink foreground, background and attributes
     * @param border requested frame shape
     */
    public static void horizontalLine(Frame frame, Rect box, Ink ink, Border border) {
        String line = border == Border.PLAIN || frame.glyphs().ascii(frame.profile()) || frame.glyphs().basic()
                ? frame.glyph(GlyphSet.Role.HORIZONTAL) : border.horizontal;
        frame.repeat(box, line, ink);
    }
}
