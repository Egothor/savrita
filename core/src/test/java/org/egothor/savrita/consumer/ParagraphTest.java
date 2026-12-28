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
import org.egothor.savrita.ui.ScrollBar;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Paragraph;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParagraphTest {
    @Test void valueWrapsAndScrolls() {
        Paragraph text = new Paragraph("A short paragraph with spaces");
        text.update(new Rect(0, 0, 8, 2));
        assertTrue(text.focusable());
        assertTrue(text.handle(new Screen.Input(Screen.Key.END)));
        assertFalse(text.handle(new Screen.Input(Screen.Key.DOWN)));
        text.value("abc");
        text.update(new Rect(0, 0, 8, 2));
        assertFalse(text.focusable());
        assertThrows(IllegalArgumentException.class, () -> text.value("a".repeat(4097)));
    }

    @Test
    void scrollBarSharesWrappedPositionAndReconcilesResize() {
        Paragraph text = new Paragraph("a\nb\nc\nd\ne\nf\ng\nh");
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.VERTICAL, text);
        Node screen = Node.columns("screen", Node.leaf("text", text), Node.leaf("bar", bar).size(1, 1, 0));
        try (Root root = new Root(screen, "text", 1, 1, new Theme("split { separation: none }"))) {
            Rect box = new Rect(0, 0, 12, 4);
            Frame frame = new Frame(new Screen.Profile(12, 4, true));
            root.update(box, frame.profile().palette());
            root.handle(new Screen.Input(Screen.Key.WHEEL_DOWN, 0, 0));
            assertEquals(1, text.range().position());
            root.handle(new Screen.Input(Screen.Key.END));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).startsWith("e"));
            assertTrue(frame.row(3).endsWith("#"));
            root.click(11, 3);
            root.handle(new Screen.Input(Screen.Key.DRAG, 11, 0));
            assertEquals(0, text.range().position());
            root.handle(new Screen.Input(Screen.Key.PAGE_DOWN));
            assertEquals(4, text.range().position());
            root.update(new Rect(0, 0, 12, 8), frame.profile().palette());
            assertEquals(0, text.range().position());
            assertFalse(bar.focusable());
            assertNull(root.focused());
            text.value("short");
            assertEquals(0, text.range().total());
            text.update(new Rect(0, 0, 0, 0));
            assertEquals(0, text.range().maximum());
        }
    }

    @Test
    void barBeforeModelJoinsTraversalWhenTextStartsOverflowing() {
        Paragraph text = new Paragraph("a\nb\nc");
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.VERTICAL, text);
        assertTrue(bar.focusDependsOnAllocation());
        assertTrue(text.focusDependsOnAllocation());
        Node screen = Node.columns("screen", Node.leaf("bar", bar).size(1, 1, 0), Node.leaf("text", text));
        try (Root root = new Root(screen, "text", 1, 1, new Theme("split { separation: none }"))) {
            root.update(new Rect(0, 0, 12, 4), org.egothor.savrita.render.Palette.MONO);
            root.update(new Rect(0, 0, 12, 2), org.egothor.savrita.render.Palette.MONO);
            root.focus("text");
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals("bar", root.focused());
            root.update(new Rect(0, 0, 12, 4), org.egothor.savrita.render.Palette.MONO);
            assertNull(root.focused());
        }
    }

    @Test
    void horizontalBarKeepsGrabAndBoundsLargeOffsets() {
        class Model implements ScrollBar.Model {
            private int position;

            @Override
            public ScrollBar.Range range() {
                return new ScrollBar.Range(Integer.MAX_VALUE, 100, position);
            }

            @Override
            public void position(int offset) {
                position = offset;
            }
        }
        Model model = new Model();
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.HORIZONTAL, model);
        bar.update(new Rect(0, 0, 20, 1));
        assertTrue(bar.hit(0, 0));
        bar.drag(0, 25);
        assertEquals(Integer.MAX_VALUE - 100, model.position);
        assertFalse(bar.handle(new Screen.Input(Screen.Key.PAGE_DOWN)));
        assertTrue(bar.handle(new Screen.Input(Screen.Key.LEFT)));
        assertEquals(Integer.MAX_VALUE - 101, model.position);
        bar.blur();
        bar.drag(0, 0);
        assertEquals(Integer.MAX_VALUE - 101, model.position);
        assertTrue(bar.hit(0, 0));
        assertEquals(0, model.position);
        bar.update(new Rect(0, 0, 1, 1));
        assertFalse(bar.hit(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new ScrollBar.Range(3, 2, 2));
        assertThrows(IllegalArgumentException.class, () -> new ScrollBar.Range(3, 0, 1));
    }

    @Test
    void alignmentUsesDisplayCellsWithoutResettingScroll() {
        Paragraph paragraph = new Paragraph("abc\n中\nx");
        Node screen = Node.rows("screen", Node.leaf("text", paragraph),
                Node.leaf("button", org.egothor.savrita.ui.Controls.input("Name")).size(1, 1, 0));
        Rect box = new Rect(0, 0, 9, 3);
        try (Root root = new Root(screen, "button", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            paragraph.position(1);
            paragraph.align(Paragraph.Alignment.RIGHT);
            assertEquals(1, paragraph.range().position());
            Frame frame = new Frame(new Screen.Profile(9, 3, false));
            root.paint(frame, box);
            assertEquals("       中·", frame.row(0));
            Frame ascii = new Frame(new Screen.Profile(9, 3, true));
            root.paint(ascii, box);
            assertEquals("        ?", ascii.row(0));
            paragraph.align(Paragraph.Alignment.CENTER);
            root.paint(frame, box);
            assertEquals("   中·    ", frame.row(0));
            assertThrows(NullPointerException.class, () -> paragraph.align(null));
        }
    }
}
