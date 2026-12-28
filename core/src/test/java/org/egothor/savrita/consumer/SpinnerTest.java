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

package org.egothor.savrita.consumer;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Spinner;
import org.egothor.savrita.ui.WaveText;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpinnerTest {
    @Test
    void ownerTicksMoveBothIndicatorsWithoutChangingTheCaption() {
        AtomicBoolean busy = new AtomicBoolean(true);
        Spinner spinner = new Spinner("Loading", busy::get, "Ready");
        WaveText wave = new WaveText("A中B", busy::get);
        Node screen = Node.rows("screen", Node.leaf("spinner", spinner).size(1, 1, 0),
                Node.leaf("wave", wave).size(1, 1, 0), Node.leaf("input", Controls.input("Name")));
        Rect box = new Rect(0, 0, 24, 3);
        try (Root root = new Root(screen, "input", 1, 1, new Theme("split { separation: none } .wavePeak { color: #ff0000 }"))) {
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(24, 3, false, Palette.RGB));
            root.paint(frame, box);
            assertTrue(frame.row(0).startsWith("⠋ Loading"));
            assertTrue(frame.row(1).startsWith("A中·B"), frame.row(1));
            spinner.advance();
            wave.advance();
            assertTrue(root.invalidated());
            root.update(box, Palette.RGB);
            Frame next = new Frame(frame.profile());
            root.paint(next, box);
            assertTrue(next.row(0).startsWith("⠙ Loading"));
            assertEquals(frame.row(1), next.row(1));
            assertNotEquals(frame.ink(0, 1), next.ink(0, 1));
            Frame ascii = new Frame(new Screen.Profile(24, 3, true));
            root.paint(ascii, box);
            assertTrue(ascii.row(0).startsWith("\\ Loading"));
            busy.set(false);
            root.invalidate();
            root.update(box, Palette.RGB);
            spinner.advance();
            wave.advance();
            assertFalse(root.invalidated());
            root.paint(ascii, box);
            assertTrue(ascii.row(0).startsWith("Ready"));
        }
        assertThrows(IllegalArgumentException.class, () -> new Spinner("X", busy::get, "Y", List.of("中")));
        assertThrows(IllegalArgumentException.class, () -> new WaveText("A\nB", busy::get));
    }
}
