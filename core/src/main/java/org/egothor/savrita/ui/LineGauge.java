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
 * Single-row progress indicator with a configurable label and track.
 * The supplier is read once per exposed paint on the UI owner thread.
 */
public class LineGauge implements View {
    private final IntSupplier percent;
    private final GaugeFormat format;

    /**
     * Creates a gauge reading a local snapshot.
     *
     * @param percent current percentage, clamped to 0 through 100
     * @throws NullPointerException for a null supplier
     */
    public LineGauge(IntSupplier percent) {
        this(percent, new GaugeFormat("%d%% %s", GaugeFormat.Style.LINE));
    }

    /**
     * Creates a live gauge with a custom layout and track.
     *
     * @param percent current percentage, clamped to 0 through 100
     * @param format layout and glyphs
     * @throws NullPointerException for a null argument
     */
    public LineGauge(IntSupplier percent, GaugeFormat format) {
        this.percent = Objects.requireNonNull(percent);
        this.format = Objects.requireNonNull(format);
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
        format.paint(canvas, value, Integer.MAX_VALUE, false);
    }
}
