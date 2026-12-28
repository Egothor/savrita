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
class DemoTest {
    private static String row(Demo demo, int row) {
        Frame frame = new Frame(new Screen.Profile(80, 8, false));
        demo.paint(frame, new Rect(0, 0, 80, 8));
        return frame.row(row).stripTrailing();
    }

    @Test
    void hiddenConfirmationCannotActivateOnResizeFallback() throws Exception {
        try (Resources data = new Resources("local")) {
            Demo demo = new Demo(data, (q, ctx) -> { throw new AssertionError(); });
            for (int i = 0; i < 6; i++) {
                demo.handle(new Screen.Input(NEXT));
            }
            demo.handle(new Screen.Input(ENTER));
            Session.run(new Screen.Timed() {
                private int step;
                @Override
                public Profile profile() {
                    return step == 0 ? new Profile(80, 8, false) : new Profile(40, 5, false);
                }
                @Override
                public Input poll(int timeoutMillis) {
                    return new Input(switch (step++) {
                        case 0 -> RESIZE;
                        case 1 -> ENTER;
                        default -> QUIT;
                    });
                }
                @Override
                public Input read() { throw new AssertionError(); }
                @Override
                public void write(Frame.Run run) {}
                @Override
                public void flush() {}
                @Override
                public void close() {}
            }, data, demo);
            assertEquals(0, data.metrics().transitions());
            assertTrue(row(demo, 4).contains("AVAILABLE"));
        }
    }

    @Test
    void modalBlocksCommandsAndUnknownRequiresExplicitResolution() {
        try (Resources data = new Resources("local")) {
            Demo demo = new Demo(data, (q, ctx) -> { throw new AssertionError(); });
            for (int i = 0; i < 6; i++) {
                demo.handle(new Screen.Input(NEXT));
            }
            demo.handle(new Screen.Input(ENTER));
            assertTrue(row(demo, 5).contains("Confirm"));
            demo.handle(new Screen.Input(NEXT));
            demo.handle(new Screen.Input(ENTER));
            assertEquals(0, data.metrics().guards());
            demo.handle(new Screen.Input(ENTER));
            demo.handle(new Screen.Input(ENTER));
            while (data.metrics().active() != 0) {
                data.advance();
                Thread.yield();
            }
            assertTrue(row(demo, 4).contains("UNKNOWN"));
            demo.handle(new Screen.Input(ENTER));
            assertEquals(1, data.metrics().guards());
            demo.handle(new Screen.Input(NEXT));
            demo.handle(new Screen.Input(ENTER));
            assertTrue(row(demo, 4).contains("SUCCEEDED"));
            assertEquals(0, data.metrics().guards());
        }
    }

}
