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

import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Paragraph;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.SyntaxHighlighter;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SyntaxHighlighterTest {
    @Test
    void javaLinesSeparateQuotedTextFromCommentsAndKeywords() {
        SyntaxHighlighter syntax = SyntaxHighlighter.javaLines();
        String line = "int count = 12; String s = \"// return\"; // 42";
        List<SyntaxHighlighter.Span> spans = syntax.highlight(line);
        assertEquals(List.of(SyntaxHighlighter.Kind.KEYWORD, SyntaxHighlighter.Kind.NUMBER,
                SyntaxHighlighter.Kind.STRING, SyntaxHighlighter.Kind.COMMENT),
                spans.stream().map(SyntaxHighlighter.Span::kind).toList());
        assertEquals("12", line.substring(spans.get(1).start(), spans.get(1).end()));
        assertEquals("// 42", line.substring(spans.getLast().start()));
        assertTrue(syntax.highlight("returning").isEmpty());
        assertTrue(syntax.highlight("𐐀int").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new SyntaxHighlighter.Span(2, 1,
                SyntaxHighlighter.Kind.STRING));
    }

    @Test
    void onlyExposedLinesReachTheHighlighterAndMonochromeSkipsIt() {
        List<String> visited = new ArrayList<>();
        SyntaxHighlighter syntax = SyntaxHighlighter.javaLines();
        Paragraph text = new Paragraph("int a\nint b\nint c\nint d\nint e").highlight(line -> {
            visited.add(line);
            return syntax.highlight(line);
        });
        Rect box = new Rect(0, 0, 20, 3);
        Theme theme = new Theme(".syntaxKeyword { color: #006699 }");
        try (Root root = new Root(Node.leaf("text", text), "text", 1, 1, theme)) {
            Root.Window cover = root.open(Node.leaf("cover", Controls.input("A")), "cover",
                    new Rect(0, 1, 20, 1), false);
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(20, 3, false, Palette.RGB));
            root.paint(frame, box);
            assertEquals(List.of("int a", "int c"), visited);
            assertEquals(0x006699, frame.ink(0, 0).foreground());
            visited.clear();
            cover.place(box);
            root.update(box, Palette.RGB);
            root.paint(new Frame(frame.profile()), box);
            assertTrue(visited.isEmpty());
            cover.close();
            text.position(2);
            root.update(box, Palette.MONO);
            root.paint(new Frame(new Screen.Profile(20, 3, true)), box);
            assertTrue(visited.isEmpty());
            root.update(box, Palette.RGB);
            root.paint(new Frame(frame.profile()), box);
            assertEquals(List.of("int c", "int d", "int e"), visited);
        }
    }

    @Test
    void malformedSpansCannotSplitCombiningSequencesOrChangeText() {
        Paragraph paragraph = new Paragraph("e\u0301中 int").highlight(line ->
                List.of(new SyntaxHighlighter.Span(0, 1, SyntaxHighlighter.Kind.KEYWORD)));
        Rect box = new Rect(0, 0, 16, 1);
        try (Root root = new Root(Node.leaf("text", paragraph), "text", 1, 1,
                new Theme(".syntaxKeyword { color: #006699 }"))) {
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(16, 1, false, Palette.RGB));
            root.paint(frame, box);
            assertTrue(frame.row(0).startsWith("e\u0301中· int"));
            assertNotEquals(0x006699, frame.ink(0, 0).foreground());
            paragraph.highlight(SyntaxHighlighter.javaLines());
            root.update(box, Palette.RGB);
            root.paint(frame, box);
            assertEquals(0x006699, frame.ink(4, 0).foreground());
            paragraph.highlight(null);
        }
    }
}
