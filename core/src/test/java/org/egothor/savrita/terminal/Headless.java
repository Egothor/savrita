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

package org.egothor.savrita.terminal;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.render.Frame;

/**
 * Records the actual runs and can fail after accepting a partial batch.
 * The fixture queues input and records each write and flush for assertions.
 */
class Headless implements Screen.Timed {
    final ArrayDeque<Input> events = new ArrayDeque<>();
    final List<Frame.Run> runs = new ArrayList<>();
    Profile size;
    boolean closed;
    boolean failWrite;
    boolean failFlush;
    int flushes;

    Headless(int width, int height) {
        size = new Profile(width, height, false);
    }

    @Override
    public Profile profile() {
        return size;
    }

    @Override
    public Input read() {
        return events.isEmpty() ? new Input(Key.QUIT) : events.remove();
    }

    @Override
    public Input poll(int timeoutMillis) {
        return events.poll();
    }

    @Override
    public void write(Frame.Run run) throws IOException {
        runs.add(run);
        if (failWrite) {
            throw new IOException("partial write");
        }
    }

    @Override
    public void flush() throws IOException {
        if (failFlush) {
            throw new IOException("flush");
        }
        flushes++;
    }

    @Override
    public void close() {
        closed = true;
    }
}
