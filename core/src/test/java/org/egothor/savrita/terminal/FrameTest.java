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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FrameTest {
    private final Rect line = new Rect(0, 0, 6, 1);
    private final Frame frame = new Frame(new Screen.Profile(6, 1, false));

    @Test
    void fillsClippedRowsAndPreservesBackgroundOnWideRepair() {
        Screen.Profile profile = new Screen.Profile(4, 2, false, Palette.RGB);
        Frame colored = new Frame(profile);
        Ink surface = new Ink(0xffffff, 0x202020, 2);
        assertEquals(profile, colored.profile());
        colored.fill(new Rect(1, 0, 5, 5), surface);
        colored.text(new Rect(1, 1, 3, 1), 0, "界", surface);
        assertEquals(surface, colored.ink(2, 1));
        colored.text(new Rect(2, 1, 1, 1), 0, "X", false);
        assertEquals("  X ", colored.row(1));
        assertEquals(surface, colored.ink(1, 1));
        assertEquals(surface, colored.ink(3, 0));
        assertEquals(new Ink(-1, -1, 0), colored.ink(0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> colored.ink(4, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> colored.ink(0, -1));
        assertThrows(IllegalArgumentException.class, () -> colored.text(line, 0, "a".repeat(4097), surface));
    }

    @Test
    void combinesAndRepairsEitherHalfOfWideGlyphs() {
        frame.text(line, 0, "e\u0301界甲z", false);
        assertEquals("e\u0301界·甲·z", frame.row(0));
        frame.text(line, 2, "X", false);
        assertEquals("e\u0301 X甲·z", frame.row(0));
        frame.text(line, 3, "Y", false);
        assertEquals("e\u0301 XY z", frame.row(0));
        frame.text(line, 1, "界", true);
        frame.text(line, 2, "甲", false);
        assertEquals("e\u0301 甲· z", frame.row(0));
    }

    @Test
    void clipsWholeClustersOnBothEdges() {
        frame.text(new Rect(1, 0, 4, 1), -1, "界ab界", false);
        assertEquals("  ab  ", frame.row(0));
        frame.text(line, 5, "界", false);
        frame.text(new Rect(6, 0, 1, 1), 0, "X", false);
        assertEquals("  ab  ", frame.row(0));
        assertThrows(IndexOutOfBoundsException.class, () -> frame.row(1));
    }

    @Test
    void substitutesUnsupportedOrOversizedClustersPerProfile() {
        frame.text(line, 0, "a" + "\u0301".repeat(32) + "🙂\u202e\u0301", false);
        assertEquals("????  ", frame.row(0));
        Frame ascii = new Frame(new Screen.Profile(6, 1, true));
        ascii.text(line, 0, "aé界e\u0301", false);
        assertEquals("a???  ", ascii.row(0));
        frame.text(line, 0, "a" + "\u0301".repeat(7), false);
        assertEquals("a" + "\u0301".repeat(7) + "???  ", frame.row(0));
    }

    @Test
    void escapesControlsWithoutMutatingSource() {
        String data = "\033]52;abc\u0007\u009b\u007f\n\t\r\u0000\u202e\u001bP";
        Frame wide = new Frame(new Screen.Profile(20, 1, false));
        wide.text(new Rect(0, 0, 20, 1), 0, data, false);
        assertEquals("?]52;abc?????????P  ", wide.row(0));
        assertEquals(27, data.charAt(0));
    }
}
