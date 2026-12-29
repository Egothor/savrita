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

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Profile;
import org.egothor.savrita.terminal.Screen;

/**
 * Stores the logical cell image for one screen profile.
 * Draw on the owner thread and present the frame once. Presentation seals the frame
 * even if output fails. Inspection remains available after presentation.
 */
public final class Frame {
    private static final Pattern CLUSTERS = Pattern.compile("\\X");
    private static final int TRAIL = -1;
    final Profile profile;
    private final int[] glyphs;
    private final String[] combining;
    private final int[] foreground;
    private final int[] background;
    private final byte[] attributes;
    private final java.util.Map<Ink, Ink> mapped = new java.util.HashMap<>();
    private boolean sealed;
    private Frame baseline;
    private Visibility mask;
    private int writes;

    /**
     * Restricts drawing to one layer for the duration of a synchronous callback.
     * The frame removes the mask even if the callback throws. Any cells already
     * drawn remain in the frame and the callback's exception propagates.
     *
     * @param visibility exposed cell intervals in absolute screen coordinates
     * @param paint synchronous drawing callback, invoked once with the mask active
     * @throws IllegalStateException for nested clipping or a presented frame
     * @throws NullPointerException if the visibility or callback is null
     */
    @SuppressWarnings("PMD.UnusedAssignment")
    public void clipped(Visibility visibility, Runnable paint) {
        if (sealed || mask != null) {
            throw new IllegalStateException("Frame unavailable");
        }
        mask = Objects.requireNonNull(visibility); // The paint callback reads this mask.
        try {
            paint.run();
        } finally {
            mask = null;
        }
    }

    /**
     * Tests whether the rectangle can be drawn.
     *
     * @param box absolute rectangle
     * @return true if the box intersects the frame and any active visibility mask
     */
    public boolean visible(Rect box) {
        return box.width() > 0 && box.height() > 0 && box.x() < profile.columns()
                && box.y() < profile.rows() && (mask == null || mask.intersects(box));
    }

    /**
     * Counts drawing work.
     *
     * @return cumulative cell writes including fills and wide continuations
     */
    public int writes() {
        return writes;
    }

    /**
     * Allocates one bounded frame with normal-video spaces.
     *
     * @param profile validated usable geometry and character policy
     * @throws NullPointerException if the profile is null
     */
    public Frame(Profile profile) {
        this.profile = profile;
        int cells = profile.columns() * profile.rows();
        glyphs = new int[cells];
        Arrays.fill(glyphs, ' ');
        combining = new String[cells];
        foreground = new int[cells];
        background = new int[cells];
        attributes = new byte[cells];
        Arrays.fill(foreground, -1);
        Arrays.fill(background, -1);
    }

    Frame(Profile profile, Frame baseline) {
        this(profile);
        this.baseline = baseline;
    }

    /**
     * Reuses the last successfully presented snapshot for a local repaint.
     *
     * @return true if a matching baseline was copied, false if no compatible baseline exists
     * @throws IllegalStateException if the frame is sealed, has recorded cell writes or is inside a clip
     */
    public boolean restore() {
        if (sealed || writes != 0 || mask != null) {
            throw new IllegalStateException("Expected a fresh frame");
        }
        if (baseline == null || !profile.equals(baseline.profile)) {
            return false;
        }
        System.arraycopy(baseline.glyphs, 0, glyphs, 0, glyphs.length);
        System.arraycopy(baseline.combining, 0, combining, 0, combining.length);
        System.arraycopy(baseline.foreground, 0, foreground, 0, foreground.length);
        System.arraycopy(baseline.background, 0, background, 0, background.length);
        System.arraycopy(baseline.attributes, 0, attributes, 0, attributes.length);
        baseline = null;
        return true;
    }

    /**
     * Identifies the display policy.
     *
     * @return the immutable profile used for this frame
     */
    public Profile profile() {
        return profile;
    }

    private Ink effective(Ink ink) {
        if (sealed) {
            throw new IllegalStateException("Frame already presented");
        }
        Ink result = mapped.get(ink);
        if (result == null) {
            result = ink.effective(profile.palette());
            if (mapped.size() < 256) {
                mapped.put(ink, result);
            }
        }
        return result;
    }

    /**
     * Replaces a clipped surface with styled spaces. Crossing wide glyphs are
     * erased in full, retaining the previous style outside the clip.
     *
     * @param box rectangle in screen cells
     * @param ink source colors and text attributes
     * @throws IllegalStateException if already presented
     * @throws NullPointerException if a reference argument is null
     */
    public void fill(Rect box, Ink ink) {
        Ink style = effective(ink);
        int right = Math.min(profile.columns(), box.x() + box.width());
        int bottom = Math.min(profile.rows(), box.y() + box.height());
        for (int y = box.y(); y < bottom; y++) {
            if (mask == null) {
                fillRow(y, box.x(), right, style);
            } else {
                for (Rect span : mask.row(y)) {
                    fillRow(y, Math.max(box.x(), span.x()), Math.min(right, span.x() + span.width()), style);
                }
            }
        }
    }

    /**
     * Recolors visible cells without replacing their graphemes.
     * A wide glyph keeps one style across both cells, including at a shadow edge.
     *
     * @param box absolute decoration bounds
     * @param ink shadow colors
     * @throws IllegalStateException if already presented
     * @throws NullPointerException if a reference argument is null
     */
    public void shade(Rect box, Ink ink) {
        Ink shadow = effective(ink);
        int right = Math.min(profile.columns(), box.x() + box.width());
        int bottom = Math.min(profile.rows(), box.y() + box.height());
        for (int y = box.y(); y < bottom; y++) {
            if (mask == null) {
                shadeRow(y, box.x(), right, shadow);
            } else {
                for (Rect span : mask.row(y)) {
                    shadeRow(y, Math.max(box.x(), span.x()), Math.min(right, span.x() + span.width()), shadow);
                }
            }
        }
    }

    private void shadeRow(int y, int left, int right, Ink shadow) {
        if (left >= right) {
            return;
        }
        int start = y * profile.columns();
        if (glyphs[start + left] == TRAIL) {
            left--;
        }
        if (right < profile.columns() && glyphs[start + right] == TRAIL) {
            right++;
        }
        for (int x = left; x < right; x++) {
            int index = start + x;
            style(index, shadow);
        }
    }

    private void fillRow(int y, int left, int right, Ink style) {
        for (int x = left; x < right; x++) {
            int index = y * profile.columns() + x;
            erase(index);
            style(index, style);
        }
    }

    private void style(int index, Ink ink) {
        writes++;
        foreground[index] = ink.foreground();
        background[index] = ink.background();
        attributes[index] = (byte) ink.attributes();
    }

    /**
     * Inspects the mapped style, including on spaces and wide continuations.
     *
     * @param x zero-based column
     * @param y zero-based row
     * @return effective colors and text attributes
     * @throws IndexOutOfBoundsException for coordinates outside the frame
     */
    public Ink ink(int x, int y) {
        int index = Objects.checkIndex(y, profile.rows()) * profile.columns()
                + Objects.checkIndex(x, profile.columns());
        return new Ink(foreground[index], background[index], attributes[index]);
    }

    /**
     * Draws a single line, clipping complete graphemes to the first row of the box.
     * Unsupported glyphs and controls become question marks.
     *
     * @param box clipping rectangle in screen coordinates
     * @param offset signed starting column relative to the box
     * @param text source text, up to 4096 UTF-16 units
     * @param inverted true for reverse video
     * @throws IllegalStateException if already presented
     * @throws IllegalArgumentException if the text exceeds the limit
     * @throws NullPointerException if a reference argument is null
     */
    public void text(Rect box, int offset, String text, boolean inverted) {
        text(box, offset, text, new Ink(-1, -1, inverted ? 4 : 0));
    }

    /**
     * Draws complete graphemes on the first row, replacing unsafe glyphs with question marks.
     *
     * @param box clipping rectangle in screen coordinates
     * @param offset signed starting column relative to the box
     * @param text source text, up to 4096 UTF-16 units
     * @param ink source colors and text attributes
     * @throws IllegalStateException if already presented
     * @throws IllegalArgumentException if the text exceeds the limit
     * @throws NullPointerException if a reference argument is null
     */
    public void text(Rect box, int offset, String text, Ink ink) {
        Ink style = effective(ink);
        if (text.length() > 4096) {
            throw new IllegalArgumentException("Text too long");
        }
        if (!visible(box.top(1))) {
            return;
        }
        long x = (long) box.x() + offset;
        int end = Math.min(profile.columns(), box.x() + box.width());
        List<Rect> spans = mask == null ? List.<Rect>of() : mask.row(box.y());
        if (printableAscii(text)) {
            int left = (int) Math.max(box.x(), Math.min(end, x));
            int right = (int) Math.min(end, x + text.length());
            if (left < right) {
                if (mask == null) {
                    asciiRun(box.y(), left, right, x, text, style);
                } else {
                    for (Rect span : spans) {
                        int start = Math.max(left, span.x());
                        int stop = Math.min(right, span.x() + span.width());
                        if (start < stop) {
                            asciiRun(box.y(), start, stop, x, text, style);
                        }
                    }
                }
            }
            return;
        }
        int spanIndex = 0;
        java.util.regex.Matcher matcher = CLUSTERS.matcher(text);
        while (x < end && matcher.find()) {
            String glyph = safe(matcher.group());
            int code = glyph.codePointAt(0);
            int width = code >= 0x4e00 && code <= 0x9fff ? 2 : 1;
            if (mask != null) {
                while (spanIndex < spans.size() && spans.get(spanIndex).x() + spans.get(spanIndex).width() <= x) {
                    spanIndex++;
                }
                if (spanIndex == spans.size()) {
                    break;
                }
                Rect span = spans.get(spanIndex);
                if (x < span.x() || x + width > span.x() + span.width()) {
                    x += width;
                    continue;
                }
            }
            if (x >= box.x() && x + width <= end) {
                int index = box.y() * profile.columns() + (int) x;
                erase(index);
                if (width == 2) {
                    erase(index + 1);
                    glyphs[index + 1] = TRAIL;
                    style(index + 1, style);
                }
                glyphs[index] = code;
                combining[index] = glyph.length() == 1 ? null : glyph;
                style(index, style);
            }
            x += width;
        }
    }

    private static boolean printableAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < 32 || ch > 126) {
                return false;
            }
        }
        return true;
    }

    private void asciiRun(int row, int left, int right, long origin, String text, Ink ink) {
        int start = row * profile.columns() + left;
        int end = start + right - left;
        // Only a glyph crossing a run boundary can leave a stale half outside it.
        if (glyphs[start] == TRAIL) {
            clear(start - 1);
        }
        if (right < profile.columns() && glyphs[end] == TRAIL) {
            clear(end);
        }
        int source = (int) (left - origin);
        for (int index = start; index < end; index++) {
            glyphs[index] = text.charAt(source++);
            combining[index] = null;
            style(index, ink);
        }
    }

    private String safe(String cluster) {
        char base = cluster.charAt(0);
        boolean ascii = base >= 32 && base <= 126;
        if (profile.ascii()) {
            return ascii && cluster.length() == 1 ? cluster : "?";
        }
        // Keep the text presentation selector with the checked box in one cell.
        if (cluster.equals("☑\uFE0E")) {
            return cluster;
        }
        if (cluster.length() == 1 && "─│┌┐└┘╭╮╰╯═║╔╗╚╝┃┏┓┗┛↑↘↕↔↵⌘□▣☐☑⊟☒■▨◻◼⊡⊠◯◉◢◣░▒▓◆▏▎▍▌▋▊▉●○▲▼▶⋯…⋮❯⟩━⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏▁▂▃▄▅▆▇█▀▖▘".indexOf(base) >= 0) {
            return cluster;
        }
        boolean latin = ascii || base >= 0xc0 && base <= 0x24f;
        boolean cjk = base >= 0x4e00 && base <= 0x9fff;
        if ((!latin && !cjk) || cluster.length() > 8 || cjk && cluster.length() > 1) {
            return "?";
        }
        for (int i = 1; i < cluster.length(); i++) {
            if (cluster.charAt(i) < 0x300 || cluster.charAt(i) > 0x36f) {
                return "?";
            }
        }
        return cluster;
    }

    private void erase(int index) {
        if (glyphs[index] == TRAIL) {
            clear(index - 1);
        } else if (index + 1 < glyphs.length && glyphs[index + 1] == TRAIL) {
            clear(index + 1);
        }
        clear(index);
    }

    private void clear(int index) {
        glyphs[index] = ' ';
        combining[index] = null;
    }

    /**
     * Inspects a logical row, marking wide continuations with a middle dot.
     *
     * @param y zero-based row
     * @return the complete logical row including spaces and a middle dot for each wide continuation
     * @throws IndexOutOfBoundsException for an invalid row
     */
    public String row(int y) {
        int start = Objects.checkIndex(y, profile.rows()) * profile.columns();
        StringBuilder result = new StringBuilder();
        for (int i = start; i < start + profile.columns(); i++) {
            if (glyphs[i] == TRAIL) {
                result.append('·');
            } else {
                append(result, i);
            }
        }
        return result.toString();
    }

    private void append(StringBuilder result, int i) {
        if (combining[i] == null) {
            result.appendCodePoint(glyphs[i]);
        } else {
            result.append(combining[i]);
        }
    }

    private boolean changed(Frame previous, int i) {
        return previous == null || glyphs[i] != previous.glyphs[i]
                || !sameStyle(previous, i, i) || !Objects.equals(combining[i], previous.combining[i]);
    }

    private boolean sameStyle(Frame other, int i, int j) {
        return foreground[i] == other.foreground[j] && background[i] == other.background[j]
                && attributes[i] == other.attributes[j];
    }

    boolean emit(Frame previous, Screen screen) throws IOException {
        baseline = null;
        sealed = true;
        boolean written = false;
        for (int y = 0; y < profile.rows(); y++) {
            int start = y * profile.columns();
            int end = start + profile.columns();
            int index = start;
            while (index < end) {
                if (!changed(previous, index)) {
                    index++;
                    continue;
                }
                int first = index;
                StringBuilder text = new StringBuilder();
                while (index < end && sameStyle(this, index, first) && changed(previous, index)) {
                    append(text, index++);
                    if (index < end && glyphs[index] == TRAIL) {
                        index++;
                    }
                }
                screen.write(new Run(first - start, y, ink(first - start, y), text.toString()));
                written = true;
            }
        }
        return written;
    }

    /**
     * Describes one contiguous run of sanitized text with a single effective style.
     * The frame supplies runs to {@link Screen#write(Frame.Run)} in row order.
     */
    public static final class Run {
        private final int x;
        private final int y;
        private final Ink ink;
        private final String text;

        private Run(int x, int y, Ink ink, String text) {
            this.x = x;
            this.y = y;
            this.ink = ink;
            this.text = text;
        }

        /**
         * Locates the run horizontally.
         *
         * @return zero-based starting column
         */
        public int x() {
            return x;
        }

        /**
         * Locates the run vertically.
         *
         * @return zero-based row
         */
        public int y() {
            return y;
        }

        /**
         * Checks reverse video.
         *
         * @return whether the run uses reverse video
         */
        public boolean reverse() {
            return ink.reverse();
        }

        /**
         * Reads the run style.
         *
         * @return the effective attributes shared by every cell in the run
         */
        public Ink ink() {
            return ink;
        }

        /**
         * Reads the sanitized output.
         *
         * @return display text without terminal control characters
         */
        public String text() {
            return text;
        }
    }
}
