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

package org.egothor.savrita.layout;

import java.util.Set;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SurfaceTest {
    private static Theme.Style style(String css) {
        return new Theme(":root{" + css + "}").resolve(new Theme.Node("surface", "", "", Set.of()), null);
    }

    @Test
    void mappingPrecedesAllocationAndFillsEverySpace() {
        Theme.Style dark = style("background-color:#101010");
        Theme.Style light = style("background-color:white");
        Theme.Style split = style("separation:auto");
        for (Palette palette : Palette.values()) {
            int cost = Surface.separation(palette, split, dark, light);
            assertEquals(palette == Palette.MONO || palette == Palette.UNKNOWN ? 1 : 0, cost);
            Frame frame = new Frame(new Screen.Profile(8, 3, true, palette));
            Surface.paint(frame, new Rect(0, 0, 3, 3), dark);
            Surface.divider(frame, new Rect(3, 0, cost, 3), split, true);
            Surface.paint(frame, new Rect(3 + cost, 0, 5 - cost, 3), light);
            for (int y = 0; y < 3; y++) {
                assertEquals(cost == 0 ? "        " : "   |    ", frame.row(y));
                for (int x = 0; x < 8; x++) {
                    int color = x < 3 ? 0x101010 : x < 3 + cost ? -1 : 0xffffff;
                    assertEquals(palette.map(color), frame.ink(x, y).background());
                }
            }
        }
        assertEquals(1, Surface.separation(Palette.ANSI16, split, dark, style("background-color:#111111")));
        assertEquals(1, Surface.separation(Palette.RGB, split, dark, style("background-color:#111111")));
        assertEquals(1, Surface.separation(Palette.RGB, split, dark, style("background-color:transparent")));
        assertEquals(1, Surface.separation(Palette.RGB, split, dark, dark));
        assertEquals(1, Surface.separation(Palette.RGB, split, dark, style("background-color:white;reverse:true")));
    }

    @Test
    void unicodeEdgesUseSingleCellsAndAsciiRemainsAvailable() {
        Rect box = new Rect(0, 0, 5, 3);
        Theme.Style border = style("border-style:line;border-color:blue");
        Frame frame = new Frame(new Screen.Profile(5, 3, false, Palette.RGB));
        Surface.paint(frame, box, border);
        assertEquals("┌───┐", frame.row(0));
        assertEquals("│   │", frame.row(1));
        assertEquals("└───┘", frame.row(2));
        assertEquals(255, frame.ink(0, 0).foreground());
        Frame ascii = new Frame(new Screen.Profile(5, 3, true));
        Surface.paint(ascii, box, border);
        assertEquals("-----", ascii.row(0));
        assertEquals("|   |", ascii.row(1));
    }

    @Test
    void explicitModesAndClippedBorder() {
        Theme.Style base = style("color:red");
        assertEquals(0, Surface.overhead(base));
        assertEquals(0xff0000, Surface.ink(base).foreground());
        for (String mode : Set.of("none", "surface", "space", "line")) {
            Theme.Style split = style("separation:" + mode + (mode.equals("space") ? ";gap:2" : ""));
            int expected = switch (mode) {
                case "space" -> 2;
                case "line" -> 1;
                default -> 0;
            };
            assertEquals(expected, Surface.separation(Palette.MONO, split, base, base));
            Frame frame = new Frame(new Screen.Profile(5, 5, true));
            Surface.divider(frame, new Rect(0, 0, 5, expected), split, false);
            assertEquals(mode.equals("line") ? "-----" : "     ", frame.row(0));
        }
        Theme.Style bordered = style("padding:1;border-style:line;border-color:blue");
        Frame frame = new Frame(new Screen.Profile(5, 5, true, Palette.RGB));
        assertEquals(4, Surface.overhead(bordered));
        assertEquals(new Rect(2, 2, 1, 1), Surface.content(new Rect(0, 0, 5, 5), bordered));
        assertEquals(new Rect(1, 1, 0, 0), Surface.content(new Rect(0, 0, 1, 1), bordered));
        assertEquals(new Rect(2, 2, 1, 1), Surface.paint(frame, new Rect(0, 0, 5, 5), bordered));
        assertEquals("|   |", frame.row(2));
        assertEquals(255, frame.ink(0, 2).foreground());
        assertEquals(new Rect(1, 1, 0, 0), Surface.paint(frame, new Rect(0, 0, 1, 1), bordered));
        assertThrows(IllegalArgumentException.class, () -> style("separation:invalid"));
    }

    @Test
    void allFrameShapesKeepTheSameGeometryAndAsciiFallback() {
        Rect box = new Rect(0, 0, 5, 3);
        Theme.Style bordered = style("border-style:line");
        String[] edges = {"┌───┐", "╭───╮", "╔═══╗", "┏━━━┓"};
        for (Surface.Border border : Surface.Border.values()) {
            Frame frame = new Frame(new Screen.Profile(5, 3, false));
            assertEquals(new Rect(1, 1, 3, 1), Surface.paint(frame, box, bordered, border));
            assertEquals(edges[border.ordinal()], frame.row(0));
            Frame ascii = new Frame(new Screen.Profile(5, 3, true));
            Surface.paint(ascii, box, bordered, border);
            assertEquals("-----", ascii.row(0));
            assertEquals("|   |", ascii.row(1));
            Surface.paint(frame, box, style("padding:1"), border);
            assertEquals("     ", frame.row(0));
        }
    }
}
