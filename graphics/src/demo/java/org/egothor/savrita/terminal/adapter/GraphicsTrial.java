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

package org.egothor.savrita.terminal.adapter;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Raster;
import org.egothor.savrita.render.RasterScreen;
import org.egothor.savrita.terminal.Screen;

/**
 * Qualification-only screen decorator. It records the displayed state after
 * successful flushes using the public adapter and ordinary policy selection.
 */
public final class GraphicsTrial implements Screen.Wakeable, RasterScreen {
    private final Screen.Wakeable screen;
    private final RasterScreen raster;
    private final Supplier<String> state;
    private final java.io.PrintWriter log;
    private String previous;
    private final JLineBackend backend;

    /**
     * Acquires a synthetic test session inside the isolated qualification display.
     *
     * @param policy requested trial profile
     * @param state supplier of the current synthetic scene description
     * @param log caller-owned state log
     * @throws IOException if terminal acquisition fails
     */
    public GraphicsTrial(GraphicsPolicy policy, Supplier<String> state, java.io.PrintWriter log) throws IOException {
        this.state = state;
        this.log = log;
        backend = new JLineBackend(false, Palette.RGB, true, 150, policy);
        screen = (Screen.Wakeable) backend.open();
        raster = (RasterScreen) screen;
    }

    @Override public Profile profile() throws IOException {
        return screen.profile();
    }

    @Override public Input read() throws IOException {
        return screen.read();
    }

    @Override public Input poll(int millis) throws IOException {
        return screen.poll(millis);
    }

    @Override public Input await(long nanos) throws IOException {
        Input input = screen.await(nanos);
        if (input != null) {
            previous = null;
        }
        if (input == null && previous == null && backend.graphicsStatus().endsWith("capability timeout")) {
            recordState();
        }
        return input;
    }

    @Override public void wake() {
        screen.wake();
    }

    @Override public boolean endOfInput() {
        return screen.endOfInput();
    }

    @Override public void write(Frame.Run run) throws IOException {
        screen.write(run);
    }

    @Override public void flush() throws IOException {
        screen.flush();
        recordState();
    }

    private void recordState() {
        String next = state.get();
        if (!next.equals(previous) && !backend.graphicsStatus().endsWith("awaiting capability")) {
            log.println(next);
            previous = next;
        }
    }

    @Override public Raster.Metrics metrics() {
        return raster.metrics();
    }

    @Override public List<Rect> reconcile(List<Placement> proposed) throws IOException {
        return raster.reconcile(proposed);
    }

    @Override public boolean place() throws IOException {
        return raster.place();
    }

    @Override public boolean refresh() {
        return raster.refresh();
    }

    @Override public void close() throws IOException {
        screen.close();
    }
}
