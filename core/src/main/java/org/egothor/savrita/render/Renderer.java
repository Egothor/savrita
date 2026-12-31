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
import org.egothor.savrita.terminal.Screen;

/**
 * Tracks the last successfully presented image for one screen.
 * Use the renderer on the screen owner thread. The caller retains responsibility
 * for closing the screen lease.
 */
public final class Renderer {
    private final Screen screen;
    private Frame previous;

    /**
     * Starts with unknown physical state.
     *
     * @param screen active lease, owned by the caller
     */
    public Renderer(Screen screen) {
        this.screen = screen;
    }

    /**
     * Allocates a fresh frame with access to the preceding physical snapshot.
     *
     * @param profile current terminal profile
     * @return a blank frame that can restore the preceding image if its profile matches
     * @throws NullPointerException if the profile is null
     */
    public Frame nextFrame(Screen.Profile profile) {
        return new Frame(profile, previous, screen instanceof RasterScreen raster ? raster : null);
    }

    /**
     * Forgets the last presented image after a resize or loss of screen synchronization.
     * The next presentation sends the complete frame.
     */
    public void invalidate() {
        previous = null;
    }

    /**
     * Seals the frame and sends changed runs, flushing only when output was written.
     * A profile change or an earlier output failure forces a full repaint.
     *
     * @param frame completed frame matching the current screen profile
     * @throws IOException on write or flush failure
     */
    // The session owns the screen and its optional extension.
    @SuppressWarnings("PMD.CloseResource")
    public void present(Frame frame) throws IOException {
        Frame old = previous;
        previous = null; // A failed write must force a full repaint.
        if (old != null && !old.profile.equals(frame.profile)) {
            old = null;
        }
        RasterScreen raster = screen instanceof RasterScreen extension ? extension : null;
        boolean output = raster != null && frame.reconcile(raster);
        output |= frame.emit(old, screen);
        if (raster != null) {
            output |= raster.place();
        }
        if (output) {
            screen.flush();
        }
        previous = frame;
    }
}
