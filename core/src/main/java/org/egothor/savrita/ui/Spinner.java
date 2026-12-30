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

import java.util.List;
import org.egothor.savrita.render.GlyphSet.Role;
import java.util.function.BooleanSupplier;

/**
 * Noninteractive activity indicator driven by the session clock.
 * The application supplies the activity state.
 */
public class Spinner extends AnimatedView {
    private static final List<String> ASCII = List.of("-", "\\", "|", "/");
    private static final List<Role> DOTS = List.of(Role.SPINNER_0, Role.SPINNER_1, Role.SPINNER_2,
            Role.SPINNER_3, Role.SPINNER_4, Role.SPINNER_5, Role.SPINNER_6, Role.SPINNER_7,
            Role.SPINNER_8, Role.SPINNER_9);
    private static final List<Role> CIRCLES = List.of(Role.CIRCLE_0, Role.CIRCLE_1, Role.CIRCLE_2, Role.CIRCLE_3);
    private static final List<Role> QUARTERS = List.of(Role.QUARTER_0, Role.QUARTER_1, Role.QUARTER_2, Role.QUARTER_3);

    /**
     * Selects the frames used by the shared animation scheduler. Restricted character profiles can
     * substitute the printable line sequence.
     */
    public enum Style {
        /**
         * Cycles through ten Braille patterns. The patterns occupy a single activity cell.
         */
        BRAILLE,
        /**
         * Rotates four half-filled circles. Each step changes the orientation of the filled half.
         */
        CIRCLE,
        /**
         * Rotates a filled quarter around the circle. The four positions form a complete cycle.
         */
        QUARTERS,
        /**
         * Cycles through rising block heights. Each frame fills the same cell from the bottom.
         */
        BLOCKS,
        /**
         * Rotates printable line characters. This sequence is also available on restricted screens.
         */
        LINE
    }

    private Style style = Style.BRAILLE;
    private final String label;
    private final String ready;
    private final List<String> frames;
    private int phase;

    /**
     * Creates a dotted spinner with a line animation in ASCII mode.
     *
     * @param label activity caption
     * @param active current activity predicate
     * @param ready nonblank completion caption of at most 128 UTF-16 units
     * @throws IllegalArgumentException for invalid captions
     * @throws NullPointerException for a null argument
     */
    public Spinner(String label, BooleanSupplier active, String ready) {
        super(active);
        this.label = Controls.caption(label);
        this.ready = Controls.caption(ready);
        frames = List.of();
    }

    /**
     * Creates a spinner with custom single-cell Unicode frames.
     * The frame renderer replaces unsupported characters with a question mark.
     *
     * @param label activity caption
     * @param active current activity predicate
     * @param ready nonblank completion caption of at most 128 UTF-16 units
     * @param frames one to 64 single-cell glyphs supported by the terminal profile
     * @throws IllegalArgumentException for invalid captions or frames
     * @throws NullPointerException for a null argument
     */
    public Spinner(String label, BooleanSupplier active, String ready, List<String> frames) {
        super(active);
        this.label = Controls.caption(label);
        this.ready = Controls.caption(ready);
        this.frames = List.copyOf(frames);
        if (this.frames.isEmpty() || this.frames.size() > 64
                || this.frames.stream().anyMatch(frame -> frame.length() != 1
                        || Character.isISOControl(frame.charAt(0)) || Character.isSurrogate(frame.charAt(0))
                        || Editor.cells(frame) != 1)) {
            throw new IllegalArgumentException("Expected 1–64 single-cell frames");
        }
    }

    /**
     * Creates a spinner with a fixed frame family. The shared scheduler advances
     * the animation while active. Restricted profiles use the printable line cycle.
     *
     * @param label active caption
     * @param active current activity supplier
     * @param ready inactive caption
     * @param style chosen family
     * @return a display that shows the ready caption when inactive
     * @throws NullPointerException if any argument is null
     * @throws IllegalArgumentException for invalid captions
     */
    public static Spinner styled(String label, BooleanSupplier active, String ready, Style style) {
        Spinner spinner = new Spinner(label, active, ready);
        spinner.style = java.util.Objects.requireNonNull(style);
        return spinner;
    }

    /**
     * Moves to the next animation frame and invalidates the first cell.
     *
     * @param changes redraw signal, or null before attachment
     */
    @Override
    protected void step(Invalidation changes) {
        int count = frames.isEmpty() ? switch (style) {
            case BRAILLE -> DOTS.size();
            case BLOCKS -> 8;
            default -> 4;
        } : frames.size();
        phase = (phase + 1) % (count * ASCII.size());
        if (changes != null) {
            changes.region(new org.egothor.savrita.layout.Rect(0, 0, 1, 1));
        }
    }

    /**
     * Excludes this display from keyboard traversal.
     *
     * @return false because this display accepts no input
     */
    @Override
    public boolean focusable() {
        return false;
    }

    /**
     * Draws the current activity frame or the completion caption.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override
    public void paint(Canvas canvas) {
        if (!active()) {
            canvas.text(0, ready);
            return;
        }
        String glyph = glyph(canvas);
        if (canvas.legacy()) {
            canvas.text(0, glyph + " " + label);
        } else {
            canvas.display(0, 0, 1, "bar").text(0, glyph);
            canvas.text(0, 2, label);
        }
    }

    String glyph(Canvas canvas) {
        String glyph;
        if (canvas.asciiGlyphs() || canvas.basicGlyphs() || style == Style.LINE
                || canvas.legacy() && style == Style.BLOCKS) {
            glyph = ASCII.get(phase % ASCII.size());
        } else if (frames.isEmpty()) {
            glyph = switch (style) {
                case CIRCLE -> canvas.glyph(CIRCLES.get(phase % CIRCLES.size()));
                case QUARTERS -> canvas.glyph(QUARTERS.get(phase % QUARTERS.size()));
                case BLOCKS -> canvas.glyph(Quantize.VERTICAL.get(phase % 8));
                default -> canvas.glyph(DOTS.get(phase % DOTS.size()));
            };
        } else {
            glyph = frames.get(phase % frames.size());
        }
        return glyph;
    }
}
