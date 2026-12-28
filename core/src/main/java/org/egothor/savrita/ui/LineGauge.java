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

import java.util.Objects;
import java.util.function.IntSupplier;

/**
 * Single-row progress indicator with a numeric label and a thin track.
 * The supplier is read once per exposed paint on the UI owner thread.
 */
public class LineGauge implements View {
    private final IntSupplier percent;

    /**
     * Creates a gauge reading a local snapshot.
     *
     * @param percent current percentage, clamped to 0 through 100
     * @throws NullPointerException for a null supplier
     */
    public LineGauge(IntSupplier percent) {
        this.percent = Objects.requireNonNull(percent);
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
     * Draws the percentage and scales the filled track to the remaining cells.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override
    public void paint(Canvas canvas) {
        int width = canvas.box().width();
        if (!canvas.visible(0, 0, width)) {
            return;
        }
        int value = Math.clamp(percent.getAsInt(), 0, 100);
        String label = value + "%";
        canvas.text(0, label);
        int start = label.length() + 1;
        int length = Math.max(0, width - start);
        int filled = length * value / 100;
        draw(canvas, start, filled, "bar", canvas.ascii() ? "=" : "━");
        draw(canvas, start + filled, length - filled, "track", canvas.rule());
    }

    private static void draw(Canvas canvas, int start, int count, String role, String glyph) {
        if (!canvas.visible(0, start, count)) {
            return;
        }
        Canvas segment = canvas.strip(0, start, count, role, "");
        for (int column = 0; column < count; column += 4096) {
            int width = Math.min(4096, count - column);
            if (segment.visible(0, column, width)) {
                segment.text(0, column, glyph.repeat(width));
            }
        }
    }
}
