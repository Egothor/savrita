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

import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;

class FocusTest {
    private static Root root(Node tree, String first) {
        return new Root(tree, first, 1, 1, new Theme("split { separation: none }"));
    }

    private static Frame paint(Root root, int width, int height) {
        Frame frame = new Frame(new Screen.Profile(width, height, true));
        Rect box = new Rect(0, 0, width, height);
        root.update(box, frame.profile().palette());
        root.paint(frame, box);
        return frame;
    }

    private static Node option(String name) {
        return Node.leaf(name, Controls.checkbox(name, false)).size(1, 1, 0);
    }

    @Test
    void priorityEligibilityAndStableReplacement() {
        Node tree = Node.group("settings", "Options", option("a"), option("b").tabOrder(0), option("c"));
        try (Root root = root(tree, "b")) {
            assertTrue(paint(root, 18, 4).row(0).contains("Options"));
            root.handle(new Screen.Input(NEXT));
            assertEquals("a", root.focused());
            root.visible("a", false);
            root.enabled("c", false);
            paint(root, 18, 4);
            assertEquals("b", root.focused());
            root.handle(new Screen.Input(PREVIOUS));
            assertEquals("b", root.focused());
            root.visible("a", true);
            root.enabled("c", true);
            paint(root, 18, 4);
            root.handle(new Screen.Input(PREVIOUS));
            assertEquals("c", root.focused());
            root.replace("c", option("c"));
            assertEquals("c", root.focused());
            assertThrows(IllegalArgumentException.class, () -> root.replace("c", option("b")));
            root.remove("c");
            paint(root, 18, 4);
            assertEquals("b", root.focused());
            assertThrows(IllegalArgumentException.class, () -> root.focus("c"));
            assertThrows(IllegalArgumentException.class, () -> root.remove("settings"));
            assertThrows(IllegalArgumentException.class, () -> root.visible("missing", true));
            assertThrows(IllegalArgumentException.class, () -> root.enabled("missing", false));
            assertThrows(IllegalStateException.class, () -> tree.tabOrder(1));
        }
        assertThrows(IllegalArgumentException.class, () -> option("x").tabOrder(-1));
        assertThrows(IllegalArgumentException.class, () -> Node.group("g", "", option("x")));
        assertThrows(IllegalArgumentException.class, () -> Node.stack("s"));
        assertThrows(IllegalArgumentException.class, () -> Node.tabs("t"));
        assertThrows(IllegalArgumentException.class, () -> Node.scroll("s", false));
    }

    @Test
    void tabsAndStackKeepInactivePagesOutsideTraversal() {
        Node tabs = Node.tabs("pages", option("one"), Node.stack("two", option("a"), option("b")));
        try (Root root = root(tabs, "pages")) {
            paint(root, 28, 3);
            root.handle(new Screen.Input(RIGHT));
            assertTrue(paint(root, 28, 3).row(1).contains("a"));
            root.handle(new Screen.Input(NEXT));
            assertEquals("a", root.focused());
            root.select("two", 1);
            assertTrue(paint(root, 28, 3).row(1).contains("b"));
            assertEquals("b", root.focused());
            root.click(1, 0);
            assertTrue(paint(root, 28, 3).row(1).contains("one"));
            assertEquals("pages", root.focused());
            assertThrows(IllegalArgumentException.class, () -> root.select("pages", 2));
            assertThrows(IllegalArgumentException.class, () -> root.select("one", 0));
        }
    }

    @Test
    void tabHitTestingUsesDisplayCellsForWideCaptions() {
        try (Root root = root(Node.tabs("tabs", option("first").tabCaption("中"), option("second")), "tabs")) {
            Frame frame = new Frame(new Screen.Profile(28, 3, false));
            Rect box = new Rect(0, 0, 28, 3);
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("中·"));
            root.click(5, 0);
            assertTrue(paint(root, 28, 3).row(1).contains("first"));
            root.click(6, 0);
            assertTrue(paint(root, 28, 3).row(1).contains("second"));
        }
    }

    @Test
    void verticalTrackWheelAndKeyboardReveal() {
        Node tree = Node.scroll("items", false, option("a"), option("b"), option("c"), option("d"),
                option("e"), option("f"));
        try (Root root = root(tree, "a")) {
            paint(root, 12, 3);
            root.handle(new Screen.Input(PREVIOUS));
            assertTrue(paint(root, 12, 3).row(2).contains("f"));
            assertEquals(3, root.offset("items"));
            root.handle(new Screen.Input(WHEEL_UP, 11, 1));
            assertTrue(paint(root, 12, 3).row(0).contains("c"));
            assertEquals(2, root.offset("items"));
            root.click(11, 0);
            paint(root, 12, 3);
            assertEquals(0, root.offset("items"));
            root.scroll("items", Integer.MAX_VALUE);
            paint(root, 12, 3);
            assertEquals(3, root.offset("items"));
            assertThrows(IllegalArgumentException.class, () -> root.scroll("a", 0));
            assertThrows(IllegalArgumentException.class, () -> root.offset("a"));
        }
    }

    @Test
    void horizontalTrackClipsHitsAndRevealsFinalColumn() {
        Controls.Check last = Controls.checkbox("last", false);
        Node tree = Node.scroll("line", true, option("first").size(10, 10, 0),
                Node.leaf("last", last).size(10, 10, 0));
        try (Root root = root(tree, "first")) {
            paint(root, 10, 2);
            root.click(10, 0);
            assertFalse(last.checked());
            root.click(9, 1);
            assertTrue(paint(root, 10, 2).row(0).contains("last"));
            root.handle(new Screen.Input(CLICK, 1, 0));
            assertTrue(last.checked());
            assertEquals("last", root.focused());
            root.handle(new Screen.Input(PREVIOUS));
            paint(root, 10, 2);
            assertEquals(0, root.offset("line"));
        }
    }

    @Test
    void menuAndContextRestoreFocusAndBlockOutsideInput() {
        AtomicInteger calls = new AtomicInteger();
        Command action = new Command("save", "Save", () -> true, calls::incrementAndGet);
        List<Controls.Group> groups = List.of(new Controls.Group("File", List.of(action)));
        Controls.Check check = Controls.checkbox("Ready", false);
        try (Root root = root(Node.rows("app", Node.leaf("ready", check),
                Node.leaf("menu", Controls.menu("Main", groups))), "ready")) {
            root.mnemonic('s', action);
            assertThrows(IllegalArgumentException.class, () -> root.mnemonic('s', action));
            assertThrows(IllegalArgumentException.class, () -> root.mnemonic('1', action));
            root.handle(new Screen.Input(MNEMONIC, "s"));
            assertEquals(1, calls.get());
            root.openMenu("menu");
            root.handle(new Screen.Input(ESCAPE));
            assertEquals("ready", root.focused());
            assertThrows(IllegalArgumentException.class, () -> root.openMenu("ready"));
            root.context("ready", Controls.menu("Context", groups));
            root.popup();
            assertTrue(paint(root, 20, 2).row(0).contains("Save"));
            root.handle(new Screen.Input(MNEMONIC, "s"));
            assertEquals(1, calls.get());
            root.handle(new Screen.Input(ENTER));
            assertEquals(2, calls.get());
            assertEquals("ready", root.focused());
            root.popup();
            root.handle(new Screen.Input(ESCAPE));
            assertFalse(check.checked());
            assertThrows(IllegalArgumentException.class, () -> root.context("ready", Controls.menu("More", groups)));
        }
    }

    @Test
    void extensionReceivesBlurWheelAndDisplayPolicy() {
        class Probe implements View {
            int blurs;
            Canvas canvas;

            @Override
            public void paint(Canvas target) {
                canvas = target;
                assertTrue(target.ascii());
            }

            @Override
            public void blur() {
                blurs++;
            }
        }
        Probe probe = new Probe();
        try (Root root = root(Node.rows("app", Node.leaf("probe", probe), option("other")), "probe")) {
            paint(root, 12, 2);
            assertThrows(IllegalStateException.class, () -> probe.canvas.ascii());
            assertFalse(probe.scroll(1));
            root.handle(new Screen.Input(NEXT));
            assertEquals(1, probe.blurs);
            probe.blur();
            assertEquals(2, probe.blurs);
        }
    }

    @Test
    void hiddenRootAndDisabledLeafNeverAcceptClicks() {
        Controls.Check check = Controls.checkbox("Ready", false);
        try (Root root = root(Node.leaf("ready", check), "ready")) {
            paint(root, 12, 1);
            root.enabled("ready", false);
            paint(root, 12, 1);
            root.click(0, 0);
            assertFalse(check.checked());
            assertNull(root.focused());
            root.enabled("ready", true);
            root.visible("ready", false);
            assertTrue(paint(root, 12, 1).row(0).isBlank());
            root.click(0, 0);
            assertFalse(check.checked());
            root.visible("ready", true);
            paint(root, 12, 1);
            root.click(0, 0);
            assertTrue(check.checked());
        }
    }

    @Test
    void menuPressOpensThenSelectsAndRestoresPriorFocus() {
        AtomicInteger calls = new AtomicInteger();
        Command action = new Command("save", "Save", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Main", List.of(new Controls.Group("File", List.of(action))));
        try (Root root = root(Node.rows("app", option("first"), Node.leaf("menu", menu)), "first")) {
            paint(root, 20, 2);
            root.click(1, 1);
            assertTrue(menu.opened());
            assertEquals(0, calls.get());
            paint(root, 20, 2);
            root.click(1, 1);
            assertEquals(1, calls.get());
            assertFalse(menu.opened());
            assertEquals("first", root.focused());
            root.focus("menu");
            paint(root, 20, 2);
            root.click(1, 1);
            assertTrue(menu.opened());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void overflowingStaticPanelTakesOneKeyboardStopUntilItFits() {
        Node panel = Node.scroll("notes", false,
                Node.leaf("one", Controls.label("One")), Node.leaf("two", Controls.label("Two")),
                Node.leaf("three", Controls.label("Three")), Node.leaf("four", Controls.label("Four")));
        try (Root root = root(panel, "notes")) {
            paint(root, 12, 2);
            assertEquals("notes", root.focused());
            root.handle(new Screen.Input(PAGE_DOWN));
            assertTrue(paint(root, 12, 2).row(1).contains("Four"));
            assertEquals(2, root.offset("notes"));
            root.handle(new Screen.Input(HOME));
            assertTrue(paint(root, 12, 2).row(0).contains("One"));
            assertEquals(0, root.offset("notes"));
            paint(root, 12, 4);
            assertNull(root.focused());
            paint(root, 12, 2);
            assertEquals("notes", root.focused());
            root.enabled("notes", false);
            paint(root, 12, 2);
            assertNull(root.focused());
            root.handle(new Screen.Input(END));
            assertEquals(0, root.offset("notes"));
        }
    }

    @Test
    void disabledLastControlExposesScrollablePanelAndRecoversOnEnable() {
        Controls.Check check = Controls.checkbox("Ready", false);
        Node panel = Node.scroll("notes", false, Node.leaf("ready", check),
                Node.leaf("one", Controls.label("One")), Node.leaf("two", Controls.label("Two")));
        try (Root root = root(Node.rows("app", option("first"), panel), "first")) {
            paint(root, 12, 3);
            root.handle(new Screen.Input(NEXT));
            assertEquals("ready", root.focused());
            root.handle(new Screen.Input(NEXT));
            assertEquals("first", root.focused());
            check.enabled(false);
            paint(root, 12, 3);
            root.handle(new Screen.Input(NEXT));
            assertEquals("notes", root.focused());
            root.handle(new Screen.Input(PAGE_DOWN));
            assertTrue(paint(root, 12, 3).row(2).contains("Two"));
            root.handle(new Screen.Input(HOME));
            paint(root, 12, 3);
            root.click(0, 1);
            assertFalse(check.checked());
            check.enabled(true);
            paint(root, 12, 3);
            root.handle(new Screen.Input(NEXT));
            assertEquals("ready", root.focused());
            root.handle(new Screen.Input(ENTER));
            assertTrue(check.checked());
        }
    }
}
