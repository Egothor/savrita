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
import java.util.function.BooleanSupplier;

/**
 * Noninteractive activity indicator driven by the session clock.
 * The application supplies the activity state.
 */
public class Spinner extends AnimatedView {
    private static final List<String> ASCII = List.of("-", "\\", "|", "/");
    private static final List<String> DOTS = List.of("⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏");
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
        this(label, active, ready, DOTS);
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
     * Moves to the next animation frame and invalidates the first cell.
     *
     * @param changes redraw signal, or null before attachment
     */
    @Override
    protected void step(Invalidation changes) {
        phase = (phase + 1) % (frames.size() * ASCII.size());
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
        List<String> sequence = canvas.ascii() ? ASCII : frames;
        canvas.text(0, sequence.get(phase % sequence.size()) + " " + label);
    }
}
