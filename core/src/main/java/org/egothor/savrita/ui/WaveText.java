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

import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A single-line caption with a moving semantic highlight.
 * The caption stays readable when inactive. Monochrome uses a moving reverse-video cell.
 */
public class WaveText extends AnimatedView {
    private static final Pattern GRAPHEMES = Pattern.compile("\\X");
    private final String text;
    private final int length;
    private int phase;

    /**
     * Creates an animated caption. The session advances the highlight automatically.
     *
     * @param text nonblank single-line caption up to 128 UTF-16 units
     * @param active whether to animate
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null argument
     */
    public WaveText(String text, BooleanSupplier active) {
        super(active);
        this.text = Controls.caption(text);
        if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Expected a single-line caption");
        }
        this.length = (int) GRAPHEMES.matcher(text).results().count();
    }

    /**
     * Moves the highlight to the next grapheme and wraps at the end.
     *
     * @param changes redraw signal, or null before attachment
     */
    @Override
    protected void step(Invalidation changes) {
        phase = (phase + 1) % length;
        if (changes != null) {
            changes.content();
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
     * Highlights one grapheme while active and draws plain text while inactive.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override
    public void paint(Canvas canvas) {
        if (!active()) {
            canvas.text(0, text);
            return;
        }
        Matcher matcher = GRAPHEMES.matcher(text);
        int column = 0;
        int index = 0;
        while (column < canvas.box().width() && matcher.find()) {
            String glyph = matcher.group();
            int width = canvas.ascii() ? 1 : Editor.cells(glyph);
            if (canvas.visible(0, column, width)) {
                int distance = Math.abs(index - phase);
                if (!canvas.color()) {
                    canvas.waveGlyph(column, glyph, distance == 0);
                } else {
                    String role = distance == 0 ? "wavePeak" : distance <= 2 ? "waveSlope" : "wave";
                    canvas.strip(0, column, width, role, "").text(0, glyph);
                }
            }
            column += width;
            index++;
        }
    }
}
