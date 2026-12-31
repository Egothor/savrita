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

import java.util.Map;
import java.util.Set;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NodeTest {
    @Test
    void splitPaneMovesWithPointerAndKeyboard() {
        Node tree = Node.splitPane("splitter", true, Node.leaf("one", Controls.input("A")),
                Node.leaf("two", Controls.input("B")));
        try (Root root = new Root(tree, "one", 1, 1, new Theme(""))) {
            Rect box = new Rect(0, 0, 21, 3);
            root.update(box, Palette.MONO);
            root.click(10, 0);
            root.handle(new Screen.Input(Screen.Key.DRAG, 13, 0));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 13, 0));
            root.update(box, Palette.MONO);
            assertEquals("splitter", root.focused());
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(21, 3, true));
            root.paint(frame, box);
            assertEquals('|', frame.row(1).charAt(14));
        }
    }

    private static Node field(String id, int cells) {
        return Node.leaf(id, Controls.input(id)).size(cells, cells, 0);
    }

    private static Frame paint(Root root, int width, int height) {
        Rect box = new Rect(0, 0, width, height);
        root.update(box, Palette.MONO);
        Frame frame = new Frame(new Screen.Profile(width, height, true));
        root.paint(frame, box);
        return frame;
    }

    @Test
    void flowWrapsAndPreservesFocusedControlsAcrossResize() {
        Node tree = Node.flow("flow", 1, 1, field("a", 6), field("b", 6), field("c", 6));
        try (Root root = new Root(tree, "a", 1, 1, new Theme(""))) {
            Frame frame = paint(root, 13, 5);
            assertTrue(frame.row(0).contains("b:"));
            assertTrue(frame.row(2).contains("c:"));
            root.click(1, 2);
            assertEquals("c", root.focused());
            frame = paint(root, 20, 5);
            assertTrue(frame.row(0).contains("c:"));
            assertEquals("c", root.focused());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals("a", root.focused());
            root.visible("b", false);
            assertTrue(paint(root, 13, 5).row(0).contains("c:"));
        }
        assertThrows(IllegalArgumentException.class, () -> Node.flow("flow", -1, 0, field("a", 6)));
    }

    @Test
    void gridAndDockUseStablePositionsAndClipNarrowAllocations() {
        Node grid = Node.grid("grid", 2, 1, 1, field("a", 1), field("b", 1), field("c", 1));
        Node tree = Node.dock("dock", Map.of(
                Node.Dock.TOP, field("top", 1), Node.Dock.LEFT, field("left", 12),
                Node.Dock.CENTER, grid, Node.Dock.RIGHT, field("right", 14),
                Node.Dock.BOTTOM, field("bottom", 1)));
        try (Root root = new Root(tree, "a", 1, 1, new Theme(""))) {
            Frame frame = paint(root, 42, 7);
            assertTrue(frame.row(0).contains("top"));
            assertTrue(frame.row(1).contains("left"));
            assertTrue(frame.row(1).contains("right"));
            assertTrue(frame.row(4).contains("c:"));
            assertTrue(frame.row(6).contains("bottom"));
            root.click(22, 1);
            assertEquals("b", root.focused());
            root.visible("left", false);
            assertFalse(paint(root, 42, 7).row(1).contains("left"));
            root.remove("left");
            assertThrows(IllegalArgumentException.class, () -> root.remove("grid"));
            assertTrue(paint(root, 42, 7).row(1).contains("right"));
            assertTrue(paint(root, 10, 3).row(2).contains("bot"));
        }
        assertThrows(IllegalArgumentException.class, () -> Node.grid("grid", 0, 0, 0, field("a", 1)));
        assertThrows(IllegalArgumentException.class, () -> Node.dock("dock", Map.of(Node.Dock.LEFT, field("a", 1))));
    }

    /**
     * Partially clipped labels retain their logical origin, including wide glyphs.
     * The test inspects the visible cells after clipping the leading column.
     */
    @Test
    void horizontalScrollShiftsEachLabelByDisplayCells() {
        Node tree = Node.scroll("line", true,
                Node.leaf("first", Controls.label("A中Bcd")).size(6, 6, 0),
                Node.leaf("last", Controls.label("Second")).size(6, 6, 0));
        try (Root root = new Root(tree, "line", 1, 1, new Theme("split { separation: none }"))) {
            Rect box = new Rect(0, 0, 6, 2);
            root.update(box, Palette.MONO);
            root.scroll("line", 2);
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(6, 2, false));
            root.paint(frame, box);
            assertEquals(" BcdSe", frame.row(0));
            root.scroll("line", 4);
            root.update(box, Palette.MONO);
            frame = new Frame(new Screen.Profile(6, 2, false));
            root.paint(frame, box);
            assertEquals("cdSeco", frame.row(0));
        }
    }

    /**
     * Vertical containers share thumb capture with horizontal policy panels.
     * The test checks the captured pointer while scrolling each axis.
     */
    @Test
    void wheelStepRoutesOverChildrenAndEmptyRows() {
        Node panel = Node.scroll("panel", false, Node.leaf("input", Controls.input("A")).size(1, 1, 0),
                Node.rows("gap", Node.leaf("empty", Controls.label("Text")).size(1, 1, 0)).size(12, 12, 0));
        assertThrows(IllegalArgumentException.class, () -> panel.wheelStep(-1));
        assertThrows(IllegalArgumentException.class, () -> panel.wheelStep(257));
        assertThrows(IllegalArgumentException.class, () -> Node.leaf("test", Controls.input("A")).wheelStep(3));
        panel.wheelStep(3);
        try (Root root = new Root(panel, "input", 1, 1, new Theme("split { separation: none }"))) {
            paint(root, 20, 5);
            root.handle(new Screen.Input(Screen.Key.WHEEL_DOWN, 2, 0));
            assertEquals(3, root.offset("panel"));
            paint(root, 20, 5);
            root.handle(new Screen.Input(Screen.Key.WHEEL_DOWN, 2, 3));
            assertEquals(6, root.offset("panel"));
            assertThrows(IllegalStateException.class, () -> panel.wheelStep(0));
        }
    }

    @Test
    void verticalScrollThumbKeepsGrabPointUntilRelease() {
        Node tree = Node.scroll("scroll", false, field("a", 3), field("b", 3), field("c", 3));
        try (Root root = new Root(tree, "a", 1, 1, new Theme("split { separation: none }"))) {
            paint(root, 12, 5);
            root.handle(new Screen.Input(Screen.Key.CLICK, 11, 1));
            root.handle(new Screen.Input(Screen.Key.DRAG, 11, 4));
            paint(root, 12, 5);
            assertEquals(4, root.offset("scroll"));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 11, 4));
            root.handle(new Screen.Input(Screen.Key.DRAG, 11, 0));
            assertEquals(4, root.offset("scroll"));
        }
    }

    @Test
    void scrollTrackCanForceAnAdditionalFlowRow() {
        Node tree = Node.scroll("scroll", false, Node.leaf("header", Controls.label("A")).size(1, 1, 0),
                Node.flow("flow", 0, 0, field("a", 5), field("b", 5), field("c", 5), field("d", 5)));
        try (Root root = new Root(tree, "a", 1, 1, new Theme("split { separation: none }"))) {
            paint(root, 10, 2);
            root.focus("d");
            Frame frame = paint(root, 10, 2);
            assertTrue(frame.row(1).contains("d"), frame.row(1));
            assertEquals("d", root.focused());
        }
    }

    @Test
    void adaptiveRowsReserveSpaceOnlyWhenItFits() {
        Node tree = Node.rows("form", field("first", 1), field("second", 1),
                Node.leaf("save", Controls.button(new Command("save", "Save",
                        () -> true, () -> {}))).style("surface", "actions").size(1, 1, 0));
        Theme theme = new Theme("split { separation: adaptive } .actions { shadow: true }"
                + " .button { shadow: true; color: white; background-color: blue } .shadow { background-color: black }");
        try (Root root = new Root(tree, "first", 1, 1, theme)) {
            Rect box = new Rect(0, 0, 24, 6);
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(24, 6, false, Palette.RGB));
            root.paint(frame, box);
            assertTrue(frame.row(1).isBlank());
            assertTrue(frame.row(2).contains("second"));
            assertTrue(frame.row(3).isBlank());
            assertEquals(0, frame.ink(3, 5).foreground());
            assertEquals('▀', frame.row(5).charAt(3));
            Frame compact = paint(root, 24, 3);
            assertTrue(compact.row(1).contains("second"));
            assertTrue(compact.row(2).contains("Save"));
        }
    }

    @Test
    void canvasPagesFollowResizeAndShowTheFinalPartialPage() {
        Node tree = Node.canvas("pages", Node.Overflow.PAGES, field("a", 1), field("b", 1),
                field("c", 1), field("d", 1), field("e", 1));
        try (Root root = new Root(tree, "a", 1, 1, new Theme("split { separation: none }"))) {
            assertTrue(paint(root, 18, 3).row(2).contains("1/3"));
            root.handle(new Screen.Input(Screen.Key.PAGE_DOWN));
            assertTrue(paint(root, 18, 3).row(0).contains("c:"));
            root.click(16, 2);
            Frame frame = paint(root, 18, 3);
            assertTrue(frame.row(0).contains("e:"));
            assertTrue(frame.row(1).isBlank());
            assertTrue(frame.row(2).contains("3/3"));
            root.focus("e");
            frame = paint(root, 18, 6);
            assertTrue(frame.row(4).contains("e:"));
            assertEquals("e", root.focused());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals("a", root.focused());
        }
        Node scrolling = Node.canvas("vertical", field("first", 1), field("second", 1), field("third", 1));
        try (Root root = new Root(scrolling, "first", 1, 1, new Theme("split { separation: none }"))) {
            assertTrue(paint(root, 20, 2).row(0).endsWith("#"));
        }
    }

    @Test
    void oneRowCanvasRetainsKeyboardPagingWithoutAnIndicator() {
        Node pages = Node.canvas("pages", Node.Overflow.PAGES,
                Node.leaf("one", Controls.label("First")).size(1, 1, 0),
                Node.leaf("two", Controls.label("Second")).size(1, 1, 0));
        Node tree = Node.rows("tree", pages, field("exit", 1));
        try (Root root = new Root(tree, "pages", 1, 1, new Theme("split { separation: none }"))) {
            assertTrue(paint(root, 18, 2).row(0).contains("First"));
            assertEquals("pages", root.focused());
            root.handle(new Screen.Input(Screen.Key.PAGE_DOWN));
            assertTrue(paint(root, 18, 2).row(0).contains("Second"));
            assertEquals("pages", root.focused());
        }
    }

    @Test
    void templateKeepsSpanningRegionsInPlaceAcrossChanges() {
        Node tree = Node.grid("grid", new String[]{"a a", "b c", "b ."}, 2, 1,
                field("a", 1), field("b", 1), field("c", 1));
        try (Root root = new Root(tree, "a", 1, 1, new Theme(""))) {
            Frame frame = paint(root, 22, 8);
            assertTrue(frame.row(0).contains("a:"));
            assertTrue(frame.row(3).contains("b:"));
            assertTrue(frame.row(3).contains("c:"));
            root.click(8, 7);
            assertEquals("b", root.focused());
            root.visible("b", false);
            assertTrue(paint(root, 22, 8).row(3).substring(12).contains("c:"));
            root.remove("b");
            root.replace("c", field("new", 1));
            assertTrue(paint(root, 22, 8).row(3).substring(12).contains("new:"));
            paint(root, 1, 1);
        }
    }

    @Test
    void templateRejectsUnknownMissingAndNonrectangularAreas() {
        for (String[] template : new String[][]{{"a b", "a a"}, {"a x"}, {"a ."}, {"a b", "a"}, {}}) {
            assertThrows(IllegalArgumentException.class,
                    () -> Node.grid("grid", template, 0, 0, field("a", 1), field("b", 1)));
        }
    }

    @Test
    void tabStylesAndVariantsRespectOwnershipAndTraversal() {
        Node first = field("first", 1).tabCaption("Daily").tabOrder(1);
        Node tabs = Node.tabs("tabs", first, field("second", 1)).tabStyle(Node.TabStyle.UNDERLINE);
        Node pages = Node.stack("pages", tabs, field("third", 1));
        Node columns = Node.columns("columns", pages, field("side", 1));
        columns.variants(new Node.Variant(new Layout.Variant(4, 2, Set.of()), 0, 1));
        Node content = Node.group("group", "Reports", columns).adaptiveBoundary().onInput(input -> false);
        try (Root root = new Root(content, "tabs", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.MODERN);
            assertTrue(paint(root, 30, 8).row(1).contains("Daily"));
            assertThrows(IllegalArgumentException.class, () -> tabs.tabStyle(Node.TabStyle.BOXED));
            assertThrows(IllegalArgumentException.class, () -> columns.tabStyle(Node.TabStyle.BOXED));
        }
    }
}
