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

import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FrameTest {
    @Test
    void textBackgroundSkipsUnusedCellsAndLocalRepaintRestoresTheSurface() {
        Rect box = new Rect(0, 0, 12, 2);
        Screen.Profile profile = new Screen.Profile(12, 2, false, Palette.RGB);
        Theme theme = new Theme("""
                :root { background-color: white; separation: none }
                .field { background-color: blue; background-extent: text }
                .other { background-color: red }
                """);
        StringBuilder text = new StringBuilder("long");
        View field = canvas -> canvas.strip(0, 0, 12, "value", "").text(0, text.toString());
        Node tree = Node.rows("tree", Node.leaf("field", field).size(1, 1, 0),
                Node.leaf("other", canvas -> canvas.text(0, "x")));
        try (Root root = new Root(tree, "field", 1, 1, theme)) {
            root.update(box, Palette.RGB);
            Frame first = new Frame(profile);
            root.paint(first, box);
            assertEquals(0x0000ff, first.ink(3, 0).background());
            assertEquals(0xffffff, first.ink(4, 0).background());
            assertEquals(0xff0000, first.ink(11, 1).background());
            text.setLength(1);
            root.invalidate("field", new Rect(0, 0, 4, 1));
            root.update(box, Palette.RGB);
            Frame next = new Frame(profile, first);
            root.paint(next, box);
            assertEquals("l           ", next.row(0));
            assertEquals(0x0000ff, next.ink(0, 0).background());
            assertEquals(0xffffff, next.ink(3, 0).background());
            assertEquals(5, next.writes());
        }
    }

    @Test
    void restoreUsesOnlyMatchingSnapshotsBeforeDrawing() {
        Screen.Profile profile = new Screen.Profile(5, 1, false);
        Frame previous = new Frame(profile);
        previous.text(new Rect(0, 0, 5, 1), 0, "hello", false);
        Frame frame = new Frame(profile, previous);
        assertTrue(frame.restore());
        assertEquals("hello", frame.row(0));
        assertFalse(new Frame(new Screen.Profile(4, 1, false), previous).restore());
        assertThrows(IllegalStateException.class, previous::restore);
    }

    @Test
    void clippedDrawingRestoresTheFrameAfterFailure() {
        Rect box = new Rect(0, 0, 5, 1);
        Visibility mask = Visibility.compose(box, List.of(box, new Rect(2, 0, 1, 1))).getFirst();
        Frame frame = new Frame(new Screen.Profile(5, 1, false));
        frame.clipped(mask, () -> frame.text(box, 0, "abcde", false));
        assertEquals("ab de", frame.row(0));
        assertEquals(4, frame.writes());
        assertThrows(IllegalStateException.class, () -> frame.clipped(mask, () -> frame.clipped(mask, () -> {})));
        frame.text(box, 2, "c", false);
        assertEquals("abcde", frame.row(0));
    }

    @Test
    void scrollGlyphsOccupyOneCellAndKeepAsciiFallbackSafe() {
        Rect box = new Rect(0, 0, 8, 1);
        String glyphs = "░▒●▲▼━AB";
        Frame frame = new Frame(new Screen.Profile(8, 1, false));
        frame.text(box, 0, glyphs, false);
        assertEquals(glyphs, frame.row(0));
        Frame ascii = new Frame(new Screen.Profile(8, 1, true));
        ascii.text(box, 0, glyphs, false);
        assertEquals("??????AB", ascii.row(0));
    }

    @Test
    void checkedBoxWithTextSelectorOccupiesOneCell() {
        Rect box = new Rect(0, 0, 3, 1);
        String text = "☑\uFE0EX☑\uFE0F";
        Frame frame = new Frame(new Screen.Profile(3, 1, false));
        frame.text(box, 0, text, false);
        assertEquals("☑\uFE0EX?", frame.row(0));
        Frame ascii = new Frame(new Screen.Profile(3, 1, true));
        ascii.text(box, 0, text, false);
        assertEquals("?X?", ascii.row(0));
    }

    @Test
    void shadowRecolorsWholeGraphemesWithoutErasingThem() {
        Rect box = new Rect(0, 0, 8, 1);
        Frame frame = new Frame(new Screen.Profile(8, 1, false, Palette.RGB));
        frame.text(box, 0, "Ae\u0301中B", false);
        String before = frame.row(0);
        frame.shade(new Rect(1, 0, 2, 1), new Ink(0xacb7c9, 0x060c1a, 0));
        assertEquals(before, frame.row(0));
        assertEquals(frame.ink(2, 0), frame.ink(3, 0));
        assertEquals(0x060c1a, frame.ink(1, 0).background());
        assertEquals(-1, frame.ink(4, 0).background());
    }

    @Test
    void asciiRunsRespectMasksOffsetsAndWideBoundaries() {
        Rect box = new Rect(0, 0, 10, 1);
        Frame frame = new Frame(new Screen.Profile(10, 1, false, Palette.RGB));
        frame.text(box, 0, "中e\u0301abcdefg", false);
        frame.text(box, 1, "X", true);
        assertEquals(" Xe\u0301abcdefg", frame.row(0));
        frame.text(box, 3, "中", false);
        frame.text(box, 2, "YZ", true);
        assertEquals(" XYZ cdefg", frame.row(0));
        Visibility mask = Visibility.compose(box, List.of(box, new Rect(3, 0, 4, 1))).getFirst();
        int before = frame.writes();
        frame.clipped(mask, () -> frame.text(box, -2, "0123456789AB", true));
        assertEquals("234Z cd9AB", frame.row(0));
        assertEquals(6, frame.writes() - before);
        assertTrue(frame.ink(8, 0).reverse());
        frame.text(box, Integer.MIN_VALUE, "ignored", false);
        frame.text(box, Integer.MAX_VALUE, "ignored", false);
        assertEquals("234Z cd9AB", frame.row(0));
    }
}
