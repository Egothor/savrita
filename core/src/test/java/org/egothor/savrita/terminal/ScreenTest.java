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
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScreenTest {
    @Test
    void inputShapesAndDiagnostics() {
        assertFalse(new Screen.Profile(80, 24, true).mouse());
        assertTrue(new Screen.Profile(80, 24, true, Palette.MONO, true).mouse());
        Screen.Input click = new Screen.Input(Screen.Key.CLICK, 4, 6);
        assertTrue(new Screen.Input(Screen.Key.TEXT, " ").space());
        assertFalse(new Screen.Input(Screen.Key.TEXT, "  ").space());
        assertFalse(click.space());
        assertEquals(4, click.x());
        assertEquals(6, click.y());
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.CLICK));
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.CLICK, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.ENTER, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.MNEMONIC, "ab"));
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.FUNCTION));
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.FUNCTION, "H"));
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.FUNCTION, "h"));
        assertEquals("F1", new Screen.Input(Screen.Key.FUNCTION, "F1").text());
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.ENTER, "a"));
        for (Screen.Key key : java.util.List.of(Screen.Key.COPY, Screen.Key.PASTE,
                Screen.Key.HOST_COPY, Screen.Key.HOST_COPY_ALT)) {
            assertEquals("", new Screen.Input(key).text());
            assertThrows(IllegalArgumentException.class, () -> new Screen.Input(key, "text"));
            assertThrows(IllegalArgumentException.class, () -> new Screen.Input(key, 0, 0));
        }
        assertEquals("TEXT", new Screen.Input(Screen.Key.TEXT, "private").toString());
        assertEquals(1024, new Screen.Input(Screen.Key.TEXT, "x".repeat(1024)).text().length());
        assertThrows(IllegalArgumentException.class, () -> new Screen.Input(Screen.Key.TEXT, "x".repeat(1025)));
    }

    @Test
    void boundsAndEndOfInput() throws IOException {
        try (Headless screen = new Headless(1, 1)) {
            assertEquals(new Screen.Profile(1, 1, false), screen.profile());
            assertEquals(Palette.MONO, screen.profile().palette());
            assertEquals(Palette.RGB, new Screen.Profile(1, 1, true, Palette.RGB).palette());
            assertThrows(NullPointerException.class, () -> new Screen.Profile(1, 1, false, null));
            assertEquals(Screen.Key.QUIT, screen.read().key());
            assertFalse(screen.endOfInput());
            assertNull(screen.poll(20));
            assertEquals(256, new Screen.Profile(256, 256, true).columns());
            assertThrows(IllegalArgumentException.class, () -> new Screen.Profile(0, 1, false));
            assertThrows(IllegalArgumentException.class, () -> new Screen.Profile(257, 256, false));
            assertThrows(IllegalArgumentException.class, () -> new Screen.Profile(Integer.MAX_VALUE, 2, false));
            new Renderer(screen).present(new Frame(screen.profile()));
            assertEquals(" ", screen.runs.getFirst().text());
            assertEquals(1, screen.flushes);
            screen.failWrite = true;
            assertThrows(IOException.class, () -> screen.write(screen.runs.getFirst()));
            screen.failFlush = true;
            assertThrows(IOException.class, screen::flush);
        }
    }
}
