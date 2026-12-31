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
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;

/**
 * Optional presentation extension for a fullscreen screen. Implementations retain
 * only live placements and bounded pending operations on the screen owner thread.
 */
public interface RasterScreen extends Screen {
    /**
     * Identifies an opaque unobstructed placement by snapshot identity and footprint.
     *
     * @param raster immutable image generation
     * @param box absolute screen cells
     */
    record Placement(Raster raster, Rect box) {}

    /**
     * Requests graphics presentation on first use and reads the current sampling policy.
     *
     * @return effective cell metrics or null for character-only presentation
     */
    Raster.Metrics metrics();

    /**
     * Retires obsolete placements before the cell diff, preflighting any new transfers.
     *
     * @param proposed up to four fully exposed placements, in paint order
     * @return immutable list of old footprints requiring cell repair
     * @throws IOException on unsuccessful retirement
     */
    List<Rect> reconcile(List<Placement> proposed) throws IOException;

    /**
     * Emits prepared placements after the cell diff. The next flush commits residency.
     *
     * @return true if output requires a flush
     * @throws IOException on transport failure
     */
    boolean place() throws IOException;

    /**
     * Consumes a requested presentation change, including asynchronous negotiation.
     *
     * @return true if the owner should rebuild the frame
     */
    boolean refresh();
}
