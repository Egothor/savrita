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
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Profile;
import org.egothor.savrita.terminal.Screen;

/**
 * Stores the logical cell image for one screen profile.
 * Draw on the owner thread and present the frame once. Presentation seals the frame
 * even if output fails. Inspection remains available after presentation.
 */
public final class Frame {
    private static final int TRAIL = -1;
    final Profile profile;
    private final int[] glyphs;
    private final String[] combining;
    private final int[] foreground;
    private final int[] background;
    private final byte[] attributes;
    private final java.util.Map<Ink, Ink> mapped = new java.util.HashMap<>();
    private GlyphSet glyphSet = GlyphSet.LEGACY;
    private java.util.LinkedHashMap<String, List<String>> measured;
    private boolean restored;
    private boolean sealed;
    private Frame baseline;
    private Visibility mask;
    private Visibility exposure;
    private int writes;
    private RasterScreen transport;
    private List<RasterScreen.Placement> placements;
    private List<Rect> repairs;
    private boolean sampling;
    private boolean nativeAllowed = true;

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
        this(profile, baseline, null);
    }

    Frame(Profile profile, Frame baseline, RasterScreen transport) {
        this(profile);
        this.baseline = baseline;
        this.transport = transport;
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
        if (baseline == null || !profile.equals(baseline.profile) || glyphSet != baseline.glyphSet) {
            return false;
        }
        System.arraycopy(baseline.glyphs, 0, glyphs, 0, glyphs.length);
        System.arraycopy(baseline.combining, 0, combining, 0, combining.length);
        System.arraycopy(baseline.foreground, 0, foreground, 0, foreground.length);
        System.arraycopy(baseline.background, 0, background, 0, background.length);
        System.arraycopy(baseline.attributes, 0, attributes, 0, attributes.length);
        if (baseline.measured != null && measured == null) {
            measured = new java.util.LinkedHashMap<>(baseline.measured);
        }
        if (nativeAllowed && baseline.placements != null) {
            placements = new java.util.ArrayList<>(baseline.placements);
        }
        baseline = null;
        restored = true;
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

    /**
     * Selects decorations before drawing. The screen profile still governs text.
     *
     * @param set immutable catalogue for this frame
     * @throws IllegalStateException if drawing has begun or the frame is sealed
     * @throws NullPointerException for a null catalogue
     */
    public void glyphs(GlyphSet set) {
        if (glyphSet == set && !sealed) {
            return;
        }
        if (sealed || restored || writes != 0 || mask != null) {
            throw new IllegalStateException("Expected a fresh frame");
        }
        glyphSet = Objects.requireNonNull(set);
        measured = null;
    }

    /**
     * Returns the selected catalogue.
     *
     * @return immutable decorations
     */
    public GlyphSet glyphs() {
        return glyphSet;
    }

    /**
     * Resolves a semantic decoration.
     *
     * @param role requested slot
     * @return single-cell symbol for this profile
     * @throws NullPointerException for a null role
     */
    public String glyph(GlyphSet.Role role) {
        return glyphSet.glyph(role, profile);
    }

    /**
     * Repaints a damaged area inside an exposed layer. A new wide glyph can
     * extend beyond the damage by one cell only within the same visible span.
     *
     * @param layer visibility of the owning layer
     * @param damage absolute changed cells
     * @param paint synchronous repaint action
     * @throws IllegalStateException for nested clipping or a sealed frame
     * @throws NullPointerException for a null argument
     */
    public void clippedDamage(Visibility layer, Rect damage, Runnable paint) {
        if (mask != null || sealed) {
            throw new IllegalStateException("Frame unavailable");
        }
        Objects.requireNonNull(paint);
        Visibility part = layer.restrict(damage);
        if (part.cells() > 0) {
            exposure = layer;
            try {
                clipped(part, paint);
            } finally {
                exposure = null;
            }
        }
    }

    private boolean exposedPair(int row, int x) {
        if (exposure == null) {
            return false;
        }
        for (Rect span : exposure.row(row)) {
            if (span.x() <= x && x + 2 <= span.x() + span.width()) {
                return true;
            }
        }
        return false;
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

    /**
     * Toggles reverse video on the exposed cell at a caret position. A wide
     * grapheme is inverted as a unit only if both cells are within the
     * allocation and visible. The glyph and its continuation remain intact.
     * A blank cell can indicate insertion at the end of a line.
     *
     * @param box allocated row
     * @param column zero-based position within the row
     * @throws IllegalStateException if the frame has already been presented
     */
    public void invert(Rect box, int column) {
        if (sealed) {
            throw new IllegalStateException("Frame already presented");
        }
        if (column < 0 || column >= box.width() || box.height() == 0
                || box.y() >= profile.rows() || box.x() + column >= profile.columns()) {
            return;
        }
        int x = box.x() + column;
        int index = box.y() * profile.columns() + x;
        if (glyphs[index] == TRAIL) {
            index--;
            x--;
        }
        int width = x + 1 < profile.columns() && glyphs[index + 1] == TRAIL ? 2 : 1;
        if (x < box.x() || x + width > box.x() + box.width()) {
            return;
        }
        for (int i = 0; i < width; i++) {
            if (!visible(new Rect(x + i, box.y(), 1, 1))) {
                return;
            }
        }
        for (int i = 0; i < width; i++) {
            if (placements != null) {
                discard(index + i);
            }
            attributes[index + i] ^= 4;
            writes++;
        }
    }

    private void style(int index, Ink ink) {
        if (placements != null && !sampling) {
            discard(index);
        }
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
        if (x >= end || x + 2L * text.length() <= box.x()) {
            return;
        }
        if (Cells.printableAscii(text)) {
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
        List<String> cached = text.length() <= 128 ? clusters(text) : null;
        Matcher matcher = cached == null ? Cells.clusters(text) : null;
        Iterator<String> cursor = cached == null ? null : cached.iterator();
        while (x < end && (cursor == null ? matcher.find() : cursor.hasNext())) {
            String glyph = cursor == null ? Cells.safe(matcher.group(), profile.ascii(), glyphSet.extended())
                    : cursor.next();
            int code = glyph.codePointAt(0);
            int width = Cells.width(glyph, 0, glyph.length(), profile.ascii());
            if (mask != null) {
                while (spanIndex < spans.size() && spans.get(spanIndex).x() + spans.get(spanIndex).width() <= x) {
                    spanIndex++;
                }
                if (spanIndex == spans.size()) {
                    break;
                }
                Rect span = spans.get(spanIndex);
                boolean clipped = x < span.x() || x + width > span.x() + span.width();
                if (clipped && !(width == 2 && x + 2 > span.x() && exposedPair(box.y(), (int) x))) {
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

    // Only short, already safe strings are retained. The renderer keeps at most
    // the current and previous image and never a chain of prior caches.
    private List<String> clusters(String text) {
        boolean cacheable = true;
        if (measured == null) {
            measured = new java.util.LinkedHashMap<>();
            if (baseline != null && baseline.profile.equals(profile) && baseline.glyphSet == glyphSet
                    && baseline.measured != null) {
                measured.putAll(baseline.measured);
            }
        }
        List<String> cached = measured.get(text);
        if (cached != null) {
            return cached;
        }
        List<String> result = new java.util.ArrayList<>();
        Matcher matcher = Cells.clusters(text);
        while (matcher.find()) {
            String original = matcher.group();
            String safe = Cells.safe(original, profile.ascii(), glyphSet.extended());
            cacheable &= original.equals(safe);
            result.add(safe);
        }
        if (cacheable) {
            if (measured.size() == 128) {
                measured.pollFirstEntry();
            }
            measured.put(text, result);
        }
        return result;
    }

    /**
     * Repeats one validated narrow glyph inside the first row of a rectangle.
     * The run shares one cluster without constructing an oversized string.
     *
     * @param box clipped destination
     * @param glyph supported single-cell symbol
     * @param ink source style
     * @throws IllegalArgumentException for unsupported or wide glyphs
     * @throws IllegalStateException for a sealed frame
     * @throws NullPointerException for a null argument
     */
    public void repeat(Rect box, String glyph, Ink ink) {
        repeatCell(box, glyph, effective(ink));
    }

    /**
     * Fills exposed desktop cells with a decorative shade over the existing
     * background. The texture has no text contrast requirement. A restricted
     * profile, a blank symbol or unknown colors leave the fill untouched.
     *
     * @param box absolute workspace bounds
     * @param role one of the three workspace shading roles
     * @param base theme colors of the workspace
     * @throws IllegalArgumentException for another role or an unsupported cell
     * @throws IllegalStateException for a sealed frame
     * @throws NullPointerException for a null argument
     */
    public void workspace(Rect box, GlyphSet.Role role, Ink base) {
        Objects.requireNonNull(box);
        Objects.requireNonNull(base);
        String symbol = switch (role) {
            case WORKSPACE_LIGHT, WORKSPACE_MEDIUM, WORKSPACE_DARK -> glyph(role);
            default -> throw new IllegalArgumentException("Expected a workspace role");
        };
        if (sealed) {
            throw new IllegalStateException("Frame sealed");
        }
        if (profile.palette() != Palette.RGB || glyphSet.ascii(profile) || glyphSet.basic()
                || glyphSet.legacy() || base.background() < 0 || base.foreground() < 0
                || " ".equals(symbol)) {
            return;
        }
        // Blend one eighth of the theme ink into its background.
        int tint = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int background = base.background() >> shift & 255;
            int foreground = base.foreground() >> shift & 255;
            tint |= (background + (foreground - background) / 8) << shift;
        }
        Ink texture = new Ink(tint, base.background(), 0);
        int bottom = Math.min(profile.rows(), box.y() + box.height());
        for (int y = box.y(); y < bottom; y++) {
            repeatCell(new Rect(box.x(), y, box.width(), 1), symbol, texture);
        }
    }

    private void repeatCell(Rect box, String glyph, Ink style) {
        if (glyph.isEmpty() || glyph.length() > 8 || Cells.width(glyph, false) != 1
                || !glyph.equals(Cells.safe(glyph, profile.ascii(), glyphSet.extended()))) {
            throw new IllegalArgumentException("Expected a supported single-cell glyph");
        }
        if (!visible(box.top(1))) {
            return;
        }
        int end = Math.min(profile.columns(), box.x() + box.width());
        if (mask == null) {
            repeatRun(box.y(), box.x(), end, glyph, style);
        } else {
            for (Rect span : mask.row(box.y())) {
                int left = Math.max(box.x(), span.x());
                int right = Math.min(end, span.x() + span.width());
                if (left < right) {
                    repeatRun(box.y(), left, right, glyph, style);
                }
            }
        }
    }

    private void repeatRun(int row, int left, int right, String glyph, Ink ink) {
        int start = row * profile.columns() + left;
        int end = start + right - left;
        repairEdges(start, end, right);
        String cluster = glyph.length() == 1 ? null : glyph;
        for (int index = start; index < end; index++) {
            glyphs[index] = glyph.charAt(0);
            combining[index] = cluster;
            style(index, ink);
        }
    }

    private void asciiRun(int row, int left, int right, long origin, String text, Ink ink) {
        int start = row * profile.columns() + left;
        int end = start + right - left;
        repairEdges(start, end, right);
        int source = (int) (left - origin);
        for (int index = start; index < end; index++) {
            glyphs[index] = text.charAt(source++);
            combining[index] = null;
            style(index, ink);
        }
    }

    private void repairEdges(int start, int end, int right) {
        // Only a glyph crossing a run boundary can leave a stale half outside it.
        if (glyphs[start] == TRAIL) {
            clear(start - 1);
        }
        if (right < profile.columns() && glyphs[end] == TRAIL) {
            clear(end);
        }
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

    private boolean contains(Rect box, int index) {
        int x = index % profile.columns();
        int y = index / profile.columns();
        return x >= box.x() && x < box.x() + box.width()
                && y >= box.y() && y < box.y() + box.height();
    }

    private void discard(int index) {
        for (int i = placements.size() - 1; i >= 0; i--) {
            if (contains(placements.get(i).box(), index)) {
                placements.remove(i);
            }
        }
    }

    /**
     * Suppresses native presentation when a higher scope makes exposure ambiguous.
     *
     * @throws IllegalStateException after presentation
     */
    public void suppressNative() {
        if (sealed) {
            throw new IllegalStateException("Frame already presented");
        }
        nativeAllowed = false;
        placements = null;
    }

    /**
     * Tests complete layer visibility independently of a local repaint mask.
     *
     * @param box absolute content rectangle
     * @return true for a nonempty wholly exposed rectangle
     */
    public boolean exposed(Rect box) {
        if (!visible(box) || box.x() + box.width() > profile.columns()
                || box.y() + box.height() > profile.rows()) {
            return false;
        }
        Visibility layer = exposure == null ? mask : exposure;
        if (layer != null) {
            for (int y = box.y(); y < box.y() + box.height(); y++) {
                if (!layer.covers(new Rect(box.x(), y, box.width(), 1))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean eligible() {
        return transport != null && glyphSet.extended() && !profile.ascii()
                && profile.palette() == Palette.RGB;
    }

    /**
     * Requests the effective sampling geometry on first graphics use.
     *
     * @return verified metrics or the deterministic 1 by 2 assumption
     */
    public Raster.Metrics metrics() {
        Raster.Metrics result = eligible() ? transport.metrics() : null;
        return result == null ? new Raster.Metrics(1, 2, false) : result;
    }

    /**
     * Draws the cell image and offers native placement until the footprint is overwritten.
     *
     * @param box absolute destination in cells
     * @param image immutable opaque generation
     * @param backdrop effective RGB background for monochrome contrast
     * @param complete whether the allocation itself is unclipped
     * @throws IllegalArgumentException for a visible allocation exceeding 65,536 cells
     * @throws IllegalStateException after presentation
     * @throws NullPointerException for a null box or image
     */
    public void raster(Rect box, Raster image, int backdrop, boolean complete) {
        Objects.requireNonNull(image);
        if (sealed) {
            throw new IllegalStateException("Frame already presented");
        }
        if (!visible(box)) {
            return;
        }
        boolean overlap = false;
        boolean sameGeneration = false;
        if (placements != null) {
            for (int i = placements.size() - 1; i >= 0; i--) {
                RasterScreen.Placement previous = placements.get(i);
                Rect other = previous.box();
                if (box.x() < other.x() + other.width() && other.x() < box.x() + box.width()
                        && box.y() < other.y() + other.height() && other.y() < box.y() + box.height()) {
                    overlap |= !restored || !other.equals(box);
                    sameGeneration |= restored && other.equals(box) && previous.raster() == image;
                    placements.remove(i);
                }
            }
        }
        if ((long) box.width() * box.height() > 65_536) {
            throw new IllegalArgumentException("Invalid cell allocation");
        }
        boolean graphic = glyphSet.extended() && !profile.ascii();
        long[] samples = image.samples(box.width(), box.height(), profile.palette(), graphic, backdrop);
        sampling = true;
        try {
            for (int y = box.y(); y < Math.min(profile.rows(), box.y() + box.height()); y++) {
                for (int x = box.x(); x < Math.min(profile.columns(), box.x() + box.width()); x++) {
                    if (mask == null || mask.covers(new Rect(x, y, 1, 1))) {
                        long sample = samples[(y - box.y()) * box.width() + x - box.x()];
                        int index = y * profile.columns() + x;
                        erase(index);
                        glyphs[index] = (char) sample;
                        Ink ink = glyphs[index] == '▀'
                                ? new Ink((int) (sample >>> 40), (int) (sample >>> 16) & 0xffffff, 0)
                                : new Ink(-1, -1, 0);
                        style(index, ink);
                    }
                }
            }
        } finally {
            sampling = false;
        }
        // A local repaint can preserve an unchanged placement. A different
        // generation must first supply every canonical cell in its footprint.
        if (nativeAllowed && complete && !overlap && eligible() && exposed(box)
                && (sameGeneration || fullyPainted(box))) {
            Raster.Metrics size = transport.metrics();
            if (size != null && (long) box.width() * size.width() == image.width()
                    && (long) box.height() * size.height() == image.height()) {
                if (placements == null) {
                    placements = new java.util.ArrayList<>(4);
                }
                if (placements.size() < 4) {
                    placements.add(new RasterScreen.Placement(image, box));
                }
            }
        }
    }

    private boolean fullyPainted(Rect box) {
        if (mask != null) {
            for (int y = box.y(); y < box.y() + box.height(); y++) {
                if (!mask.covers(new Rect(box.x(), y, box.width(), 1))) {
                    return false;
                }
            }
        }
        return true;
    }

    boolean reconcile(RasterScreen screen) throws IOException {
        repairs = screen.reconcile(placements == null ? List.of() : List.copyOf(placements));
        return !repairs.isEmpty();
    }

    private boolean changed(Frame previous, int i) {
        if (repairs != null) {
            for (Rect box : repairs) {
                if (contains(box, i)) {
                    return true;
                }
            }
        }
        return previous == null || glyphs[i] != previous.glyphs[i]
                || !sameStyle(previous, i, i) || !Objects.equals(combining[i], previous.combining[i]);
    }

    private boolean sameStyle(Frame other, int i, int j) {
        return foreground[i] == other.foreground[j] && background[i] == other.background[j]
                && attributes[i] == other.attributes[j];
    }

    boolean emit(Frame previous, Screen screen) throws IOException {
        transport = null;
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
        repairs = null;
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
