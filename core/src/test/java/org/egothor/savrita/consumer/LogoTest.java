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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Logo;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LogoTest {
    @Test
    void bannerAdaptsToBothProfilesAndCompactAllocations() {
        Logo logo = new Logo("A1");
        assertFalse(logo.focusable());
        Node tree = Node.rows("tree", Node.leaf("logo", logo),
                Node.leaf("field", Controls.input("A")).size(1, 1, 0));
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            Rect box = new Rect(0, 0, 7, 6);
            root.update(box, Palette.MONO);
            Frame ascii = new Frame(new Screen.Profile(7, 6, true));
            root.paint(ascii, box);
            assertEquals(" #   # ", ascii.row(0));
            assertEquals("###  # ", ascii.row(2));
            assertEquals("# # ###", ascii.row(4));
            Frame unicode = new Frame(new Screen.Profile(7, 6, false));
            root.paint(unicode, box);
            assertEquals("█ █ ███", unicode.row(4));
            for (Rect compact : new Rect[]{new Rect(0, 0, 6, 6), new Rect(0, 0, 7, 5)}) {
                root.update(compact, Palette.MONO);
                Frame frame = new Frame(new Screen.Profile(compact.width(), compact.height(), true));
                root.paint(frame, compact);
                assertTrue(frame.row(2).contains("A1"));
            }
        }
    }

    @Test
    void alphabetAndLengthAreBounded() {
        assertDoesNotThrow(() -> new Logo("abcdefghijklmnopqrstuvwxyz0123456789 -"));
        assertDoesNotThrow(() -> new Logo("A".repeat(64)));
        assertThrows(IllegalArgumentException.class, () -> new Logo("A".repeat(65)));
        assertThrows(IllegalArgumentException.class, () -> new Logo(" "));
        assertThrows(IllegalArgumentException.class, () -> new Logo("A!"));
        assertThrows(NullPointerException.class, () -> new Logo(null));
    }

    @Test
    void lettersAndDigitsHaveDistinctShapes() {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        Rect box = new Rect(0, 0, alphabet.length() * 4 - 1, 6);
        Node tree = Node.rows("tree", Node.leaf("logo", new Logo(alphabet)),
                Node.leaf("field", Controls.input("A")).size(1, 1, 0));
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(box.width(), box.height(), true));
            root.paint(frame, box);
            java.util.Set<String> shapes = new java.util.HashSet<>();
            for (int index = 0; index < alphabet.length(); index++) {
                int start = index * 4;
                StringBuilder shape = new StringBuilder();
                for (int row = 0; row < 5; row++) {
                    shape.append(frame.row(row), start, start + 3);
                }
                assertTrue(shapes.add(shape.toString()), "Duplicate shape for " + alphabet.charAt(index));
            }
        }
    }
}
