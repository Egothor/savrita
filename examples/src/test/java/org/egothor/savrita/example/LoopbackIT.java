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

package org.egothor.savrita.example;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(12)
class LoopbackIT {
    private static String row(Demo demo, int row) {
        Frame frame = new Frame(new Screen.Profile(80, 8, false));
        demo.paint(frame, new Rect(0, 0, 80, 8));
        return frame.row(row).stripTrailing();
    }

    @Test
    void realHttpAndKeyboardProgressDuringNonresponse() throws Exception {
        try (Resources data = new Resources("local"); Loopback loopback = new Loopback()) {
            Demo demo = new Demo(data, loopback);
            @SuppressWarnings("PMD.CloseResource") // Session.run closes the transferred screen.
            Script screen = new Script(demo, loopback);
            Session.run(screen, data, demo);
            assertTrue(screen.closed);
            assertEquals(12, screen.step);
            assertTrue(screen.writes > 0);
        }
    }

    private static final class Script implements Screen.Timed {
        private final Demo demo;
        private final Loopback loopback;
        private int step;
        private int writes;
        private boolean closed;

        Script(Demo demo, Loopback loopback) {
            this.demo = demo;
            this.loopback = loopback;
        }

        @Override
        public Profile profile() {
            return new Profile(80, 8, false);
        }

        @Override
        public Input read() {
            throw new AssertionError("Unexpected blocking read");
        }

        @Override
        public Input poll(int timeoutMillis) throws IOException {
            String remote = row(demo, 2);
            switch (step) {
                case 0, 3 -> { return next(NEXT); }
                case 5 -> {
                    if (remote.contains("READY (empty)")) {
                        System.out.println(remote);
                        return next(NEXT);
                    }
                }
                case 7 -> {
                    if (remote.contains("UNAVAILABLE")) {
                        System.out.println(remote);
                        return next(NEXT);
                    }
                }
                case 1, 4, 6, 8 -> { return next(ENTER); }
                case 2 -> {
                    if (remote.contains("READY")) {
                        assertTrue(remote.contains("Loopback OK"));
                        System.out.println(remote);
                        step++;
                    }
                }
                case 9 -> {
                    if (remote.contains("LOADING")) {
                        try {
                            assertTrue(loopback.awaitRequest(1, TimeUnit.SECONDS));
                        } catch (InterruptedException interrupted) {
                            throw new IOException(interrupted);
                        }
                        System.out.println(remote);
                        return next(PREVIOUS);
                    }
                }
                case 10 -> {
                    assertTrue(remote.contains("LOADING"));
                    assertTrue(row(demo, 3).contains(">Failure"));
                    System.out.println("Keyboard focus changed during nonresponse");
                    step++;
                }
                case 11 -> {
                    if (remote.contains("TIMEOUT")) {
                        System.out.println(remote);
                        return next(QUIT);
                    }
                }
                default -> throw new AssertionError("Unexpected input");
            }
            Thread.yield();
            return null;
        }

        private Input next(Key key) {
            step++;
            return new Input(key);
        }

        @Override
        public void write(Frame.Run run) {
            writes++;
        }

        @Override
        public void flush() {}

        @Override
        public void close() {
            closed = true;
        }
    }
}
