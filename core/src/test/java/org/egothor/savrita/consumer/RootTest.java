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
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Shortcuts;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RootTest {
    /**
     * A default is local to the window and can be disabled or cleared.
     * The test switches the command state without changing the enclosing application.
     */
    @Test
    void windowDefaultButtonUsesCommandIdentityAndAvailability() {
        AtomicInteger calls = new AtomicInteger();
        Command save = new Command("save", "Save", () -> calls.get() == 0, calls::incrementAndGet);
        Button button = new Button(save) {
            @Override
            public void paint(Canvas canvas) {
                assertTrue(canvas.defaultButton(save));
                assertFalse(canvas.defaultButton(null));
                super.paint(canvas);
            }
        };
        Controls.Check check = Controls.checkbox("Choice", false);
        assertFalse(check.handleDefaultEnter());
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1, new Theme(""))) {
            Root.Window window = root.open(Node.rows("dialog", Node.leaf("check", check),
                    Node.leaf("save", button)), "check", new Rect(1, 1, 20, 6), true).defaultButton(save);
            Rect box = new Rect(0, 0, 40, 10);
            Frame frame = new Frame(new Screen.Profile(40, 10, true));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            Screen.Input enter = new Screen.Input(Screen.Key.ENTER);
            root.handle(enter);
            root.handle(enter);
            assertEquals(1, calls.get());
            assertFalse(check.checked());
            window.defaultButton(null);
            root.handle(enter);
            assertTrue(check.checked());
            window.close();
            assertThrows(IllegalStateException.class, () -> window.defaultButton(save));
        }
    }

    @Test
    void focusBasePreservesTheWindowAndRespectsModalBarriers() {
        Node tree = Node.rows("tree", Node.leaf("one", Controls.input("A")), Node.leaf("two", Controls.input("B")));
        try (Root root = new Root(tree, "one", 1, 1, new Theme(""))) {
            Root.Window window = root.open(Node.leaf("field", Controls.input("C")), null, new Rect(1, 1, 5, 2), false);
            root.cycleWindows();
            assertEquals("one", root.focused());
            root.focusBase("two");
            assertEquals("two", root.focused());
            assertEquals("field", window.focused());
            assertThrows(IllegalArgumentException.class, () -> root.focusBase("unknown"));
            root.message(new Rect(0, 0, 10, 2), "Done", false);
            assertThrows(IllegalStateException.class, () -> root.focusBase("one"));
            root.dismiss();
            assertEquals("two", root.focused());
        }
    }

    @Test
    void shortcutConflictsLeaveTheRootUnchanged() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "First", () -> true, calls::incrementAndGet);
        Command other = new Command("other", "Other", () -> false, calls::incrementAndGet);
        assertThrows(IllegalArgumentException.class, () -> new Shortcuts(Map.of(FunctionKey.F5, first)));
        assertThrows(IllegalArgumentException.class, () -> new Shortcuts(Map.of(
                FunctionKey.F2, first, FunctionKey.F3, first)));
        Node tree = Node.leaf("one", Controls.button(first));
        try (Root root = new Root(tree, "one", 1, 1, new Theme(""))) {
            root.update(new Rect(0, 0, 30, 6), org.egothor.savrita.render.Palette.MONO);
            root.mnemonic('i', other);
            Shortcuts conflicting = new Shortcuts(Map.of(FunctionKey.F2, first, FunctionKey.F3, other));
            assertThrows(IllegalArgumentException.class, () -> conflicting.bind(root));
            new Shortcuts(Map.of(FunctionKey.F2, first)).bind(root);
            root.handle(FunctionKey.F3.input());
            assertEquals(0, calls.get());
            root.handle(FunctionKey.F2.input());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void explicitWindowShortcutsRespectAvailabilityAndModalScopes() {
        AtomicInteger calls = new AtomicInteger();
        Command enabled = new Command("first", "First", () -> true, calls::incrementAndGet);
        Command disabled = new Command("other", "Other", () -> false, calls::incrementAndGet);
        try (Root root = new Root(Node.leaf("one", Controls.button(enabled)), "one", 1, 1, new Theme(""))) {
            new Shortcuts(Map.of(FunctionKey.F4, disabled, FunctionKey.F9, enabled)).bind(root);
            root.open(Node.leaf("two", Controls.button(enabled)), "two", new Rect(1, 1, 20, 4), false);
            root.update(new Rect(0, 0, 30, 8), org.egothor.savrita.render.Palette.MONO);
            root.handle(FunctionKey.F4.input());
            assertEquals("two", root.focused());
            assertEquals(0, calls.get());
            root.handle(FunctionKey.F9.input());
            assertEquals(1, calls.get());
            root.open(Node.leaf("three", Controls.button(enabled)), "three", new Rect(2, 2, 16, 3), true);
            root.handle(FunctionKey.F9.input());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void windowFrameChangesOnlyDecorationAndRespectsLifetime() {
        Rect box = new Rect(0, 0, 32, 8);
        Node base = Node.leaf("one", Controls.input("Name"));
        try (Root root = new Root(base, "one", 1, 1, new Theme(".window { border-style: line }"))) {
            Root.Window window = root.open(Node.leaf("two", Controls.input("Name")).style("surface", "window"),
                    "two", new Rect(2, 1, 24, 6), false).title("Entry").footer("Tab focus");
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            int builds = root.visibilityBuilds();
            window.frame(org.egothor.savrita.layout.Surface.Border.ROUNDED);
            Frame frame = new Frame(
                    new Screen.Profile(32, 8, false));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(1).contains("╭─[■]"));
            assertTrue(frame.row(6).contains("─ Tab focus ─"), frame.row(6));
            assertThrows(IllegalArgumentException.class, () -> window.footer("bad\nline"));
            window.footer("Long help text for a narrow window");
            root.update(box, frame.profile().palette());
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertTrue(frame.row(6).contains(" Long help text for a "), frame.row(6));
            window.footer("");
            assertEquals(builds, root.visibilityBuilds());
            assertTrue(frame.row(1).contains("[↑]─╮"));
            root.click(5, 1);
            assertFalse(window.open());
            assertThrows(IllegalStateException.class, () -> window.frame(org.egothor.savrita.layout.Surface.Border.THICK));
        }
    }

    /**
     * Screen reservations follow resize and leave normal window placement intact.
     * The test compares the usable area with the original placement after resizing.
     */
    @Test
    void zoomInsetsReserveAllFourEdges() {
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1, new Theme(""))) {
            Rect original = new Rect(3, 2, 20, 6);
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")), "field", original, false);
            root.zoomInsets(2, 3, 1, 4);
            window.zoom();
            root.update(new Rect(0, 0, 40, 12), org.egothor.savrita.render.Palette.MONO);
            assertEquals(new Rect(4, 2, 33, 9), window.bounds());
            root.update(new Rect(0, 0, 20, 8), org.egothor.savrita.render.Palette.MONO);
            assertEquals(new Rect(4, 2, 13, 5), window.bounds());
            assertThrows(IllegalArgumentException.class, () -> root.zoomInsets(-1, 0, 0, 0));
            root.zoomInsets(0, 0, 0, 0);
            root.update(new Rect(0, 0, 20, 8), org.egothor.savrita.render.Palette.MONO);
            assertEquals(new Rect(0, 0, 20, 8), window.bounds());
            window.unzoom();
            assertEquals(original, window.bounds());
        }
    }

    @Test
    void zoomFollowsViewportAndRestoresRequestedBoundsAndFocus() {
        Rect original = new Rect(3, 2, 24, 6);
        Rect full = new Rect(0, 0, 40, 12);
        Rect smaller = new Rect(0, 0, 20, 7);
        org.egothor.savrita.render.Palette palette = org.egothor.savrita.render.Palette.RGB;
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line; shadow: true }"))) {
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", original, false).title("Entry");
            window.zoom().zoom();
            root.update(full, palette);
            assertTrue(window.zoomed());
            assertEquals(full, window.bounds());
            assertEquals(480, window.exposed());
            assertEquals("field", window.focused());
            root.update(smaller, palette);
            assertEquals(smaller, window.bounds());
            Root.Window modal = root.message(new Rect(1, 1, 15, 5), "Notice", false);
            assertThrows(IllegalStateException.class, window::unzoom);
            assertThrows(IllegalStateException.class, window::zoom);
            assertThrows(IllegalStateException.class, () -> window.controls());
            modal.close();
            window.unzoom().unzoom();
            assertEquals(original, window.bounds());
            assertFalse(window.zoomed());
            window.zoom().place(new Rect(1, 1, 18, 5));
            assertFalse(window.zoomed());
            assertEquals(new Rect(1, 1, 18, 5), window.bounds());
            window.close();
            assertThrows(IllegalStateException.class, window::zoom);
        }
    }

    @Test
    void windowPermissionsAndLimitsApplyToEveryGeometryPath() {
        Rect box = new Rect(0, 0, 60, 20);
        Rect original = new Rect(3, 2, 24, 8);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line }"))) {
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", original, false).title("Entry").limits(20, 6, 30, 10);
            window.movable(false).resizable(false).zoomable(false);
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(60, 20, true));
            root.paint(frame, box);
            assertFalse(frame.row(2).contains("[M]"));
            assertFalse(frame.row(2).contains("[+]"));
            assertFalse(frame.row(2).contains("[Z]"));
            for (String key : List.of("m", "r", "z")) {
                root.handle(new Screen.Input(Screen.Key.MNEMONIC, key));
                root.handle(new Screen.Input(Screen.Key.RIGHT));
                assertEquals(original, window.bounds());
            }
            root.handle(new Screen.Input(Screen.Key.CLICK, 10, 2));
            root.handle(new Screen.Input(Screen.Key.DRAG, 18, 5));
            assertEquals(original, window.bounds());
            assertThrows(IllegalStateException.class, window::zoom);
            assertThrows(IllegalStateException.class, () -> window.place(new Rect(4, 2, 24, 8)));
            assertThrows(IllegalStateException.class, () -> window.place(new Rect(3, 2, 25, 8)));
            window.resizable(true).movable(true).zoomable(true);
            assertThrows(IllegalArgumentException.class, () -> window.limits(0, 1, 30, 10));
            assertThrows(IllegalArgumentException.class, () -> window.limits(30, 5, 20, 10));
            assertThrows(IllegalArgumentException.class, () -> window.limits(300, 300, 400, 400));
            assertThrows(IllegalArgumentException.class, () -> window.place(new Rect(3, 2, 31, 8)));
            root.update(box, frame.profile().palette());
            root.handle(new Screen.Input(Screen.Key.CLICK, 26, 9));
            root.handle(new Screen.Input(Screen.Key.DRAG, 59, 19));
            assertEquals(new Rect(3, 2, 30, 10), window.bounds());
            root.handle(new Screen.Input(Screen.Key.RELEASE, 59, 19));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            assertEquals(30, window.bounds().width());
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            root.update(box, frame.profile().palette());
            root.handle(new Screen.Input(Screen.Key.CLICK, 32, 11));
            root.handle(new Screen.Input(Screen.Key.DRAG, 1, 1));
            assertEquals(new Rect(3, 2, 20, 6), window.bounds());
            root.handle(new Screen.Input(Screen.Key.RELEASE, 1, 1));
            window.place(new Rect(3, 2, 30, 10));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            window.resizable(false);
            root.handle(new Screen.Input(Screen.Key.LEFT));
            assertEquals(30, window.bounds().width());
            window.zoom();
            assertEquals(new Rect(0, 0, 30, 10), window.bounds());
            window.zoomable(false);
            assertFalse(window.zoomed());
            assertEquals(new Rect(3, 2, 30, 10), window.bounds());
            window.limits(20, 6, 22, 7);
            assertEquals(new Rect(3, 2, 22, 7), window.bounds());
            root.update(new Rect(0, 0, 15, 5), frame.profile().palette());
            assertEquals(new Rect(3, 2, 22, 7), window.bounds());
        }
    }

    @Test
    void windowListenersTrackActualGeometryAndFrameGesturesIndependently() {
        Rect box = new Rect(0, 0, 50, 16);
        Rect original = new Rect(2, 1, 26, 6);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line }"))) {
            var geometry = new java.util.ArrayList<Root.GeometryChange>();
            var actions = new java.util.ArrayList<Root.FrameAction>();
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", original, false).title("Entry")
                    .addGeometryListener(geometry::add)
                    .addFrameListener(event -> actions.add(event.action()));
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            window.place(original);
            root.click(14, 1);
            root.handle(new Screen.Input(Screen.Key.DRAG, 16, 2));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 16, 2));
            assertEquals(1, geometry.size());
            assertEquals(original, geometry.getFirst().before());
            assertEquals(new Rect(4, 2, 26, 6), geometry.getFirst().after());
            assertTrue(actions.isEmpty());
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(29, 7);
            root.handle(new Screen.Input(Screen.Key.DRAG, 30, 8));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 30, 8));
            assertEquals(new Rect(4, 2, 27, 7), geometry.getLast().after());
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(16, 2);
            root.handle(new Screen.Input(Screen.Key.RELEASE, 16, 2));
            root.click(16, 2);
            assertTrue(window.zoomed());
            assertEquals(box, geometry.getLast().after());
            assertTrue(geometry.getLast().zoomed());
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(47, 0);
            assertFalse(window.zoomed());
            assertEquals(new Rect(4, 2, 27, 7), window.bounds());
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(7, 2);
            assertFalse(window.open());
            assertEquals(List.of(Root.FrameAction.RESIZE, Root.FrameAction.TITLE_DOUBLE_CLICK,
                    Root.FrameAction.ZOOM, Root.FrameAction.CLOSE), actions);
            assertEquals(4, geometry.size());
        }
    }

    @Test
    void windowListenerRemovalAndExplicitIconsStayLocalToTheWindow() {
        Rect box = new Rect(0, 0, 40, 10);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line }"))) {
            var actions = new java.util.ArrayList<Root.FrameAction>();
            var geometry = new java.util.ArrayList<Root.GeometryChange>();
            java.util.function.Consumer<Root.FrameEvent> frame = event -> actions.add(event.action());
            java.util.function.Consumer<Root.GeometryChange> change = geometry::add;
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", new Rect(2, 1, 26, 6), false).title("Entry").controls(Root.FrameControl.values())
                    .addFrameListener(frame).addGeometryListener(change);
            assertThrows(NullPointerException.class, () -> window.addFrameListener(null));
            assertThrows(NullPointerException.class, () -> window.addGeometryListener(null));
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(8, 1);
            root.handle(new Screen.Input(Screen.Key.DRAG, 9, 1));
            assertEquals(List.of(Root.FrameAction.MOVE), actions);
            assertEquals(1, geometry.size());
            window.removeFrameListener(frame);
            window.removeGeometryListener(change);
            window.place(new Rect(3, 1, 26, 6));
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(26, 1);
            root.handle(new Screen.Input(Screen.Key.DRAG, 27, 1));
            assertEquals(27, window.bounds().width());
            assertEquals(1, actions.size());
            assertEquals(1, geometry.size());
            window.close();
            assertThrows(IllegalStateException.class, () -> window.addFrameListener(frame));
            assertThrows(IllegalStateException.class, () -> window.addGeometryListener(change));
        }
    }

    @Test
    void titleGesturesRespectZoomPermissionAndIgnoreMotionAndOtherClicks() {
        Rect box = new Rect(0, 0, 40, 10);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line }"))) {
            var actions = new java.util.ArrayList<Root.FrameAction>();
            var geometry = new java.util.ArrayList<Root.GeometryChange>();
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", new Rect(2, 1, 26, 6), false).title("Entry").zoomable(false)
                    .addFrameListener(event -> actions.add(event.action()))
                    .addGeometryListener(geometry::add);
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.click(14, 1);
            root.handle(new Screen.Input(Screen.Key.DRAG, 14, 1));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 14, 1));
            root.click(14, 1);
            root.click(14, 2);
            root.click(14, 1);
            assertTrue(actions.isEmpty());
            root.click(14, 1);
            assertEquals(List.of(Root.FrameAction.TITLE_DOUBLE_CLICK), actions);
            assertFalse(window.zoomed());
            assertTrue(geometry.isEmpty());
            window.zoomable(true);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "m"));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            assertTrue(geometry.getLast().moved());
            assertFalse(geometry.getLast().resized());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            window.zoom();
            root.update(new Rect(0, 0, 45, 10), org.egothor.savrita.render.Palette.MONO);
            assertEquals(3, geometry.size());
            assertEquals(box, geometry.getLast().before());
            assertTrue(geometry.getLast().resized());
            assertTrue(geometry.getLast().zoomed());
            assertEquals(1, actions.size());
        }
    }

    @Test
    void modalBorderAndCenteredTitleRespectExplicitShapeAndCellWidths() {
        Rect box = new Rect(0, 0, 40, 10);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line }"))) {
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", new Rect(2, 1, 26, 6), true).title("中A");
            Frame frame = new Frame(new Screen.Profile(40, 10, false));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(1).contains("╔═[■]═════ 中·A ══════════╗"), frame.row(1));
            assertTrue(frame.row(2).contains("║"));
            window.frame(org.egothor.savrita.layout.Surface.Border.THICK);
            root.update(box, frame.profile().palette());
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertTrue(frame.row(1).contains("┏━[■]"));
            assertTrue(frame.row(2).contains("┃"));
        }
    }

    @Test
    void frameControlsRespectVisibilityAndKeyboardRemainsAvailable() {
        Rect box = new Rect(0, 0, 40, 10);
        Rect original = new Rect(2, 1, 26, 6);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1,
                new Theme(".window { border-style: line }"))) {
            Root.Window window = root.open(Node.leaf("field", Controls.input("B")).style("surface", "window"),
                    "field", original, false).title("Entry");
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            Frame frame = new Frame(
                    new Screen.Profile(40, 10, true));
            root.paint(frame, box);
            window.controls(Root.FrameControl.values());
            root.update(box, frame.profile().palette());
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertTrue(frame.row(1).contains("[X][M]"));
            assertTrue(frame.row(1).contains("[Z][+]"));
            root.click(22, 1);
            assertTrue(window.zoomed());
            root.update(box, frame.profile().palette());
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("[U]"));
            root.click(37, 0);
            assertEquals(original, window.bounds());
            window.controls(Root.FrameControl.ZOOM);
            root.update(box, frame.profile().palette());
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertFalse(frame.row(1).contains("[X]"));
            assertFalse(frame.row(1).contains("[+]"));
            assertTrue(frame.row(1).contains("[Z]"));
            root.click(3, 1);
            assertTrue(window.open());
            window.controls();
            root.handle(new Screen.Input(
                    Screen.Key.MNEMONIC, "z"));
            assertTrue(window.zoomed());
            root.handle(new Screen.Input(
                    Screen.Key.MNEMONIC, "z"));
            assertEquals(original, window.bounds());
        }
    }

    @Test
    void localNavigationSubscriptionsSurviveScopeChangesAndRetireWithTheirNodes() {
        var pages = Node.tabs("tabs", Node.leaf("first", Controls.input("A")), Node.leaf("second", Controls.input("B")));
        var scroll = Node.scroll("scroll", true, Node.leaf("wide", Controls.label("Content")).size(50, 50, 0));
        var content = Node.rows("pages", pages, scroll);
        try (Root root = new Root(content, "tabs", 1, 1, Theme.modernDark())) {
            root.glyphs(org.egothor.savrita.render.GlyphSet.MODERN);
            root.theme(Theme.modernLight());
            assertEquals("Modern Light", root.theme().name());
            root.updateProfile(new Screen.Profile(24, 8, false));
            var changes = new AtomicInteger();
            root.observeTabs("tabs", event -> changes.incrementAndGet());
            root.observeScroll("scroll", event -> changes.incrementAndGet());
            root.observeFocus(event -> {});
            root.observeScope(event -> {});
            root.observeNodes(event -> {});
            root.observeWindows(event -> {});
            root.observeDialogs(event -> {});
            root.observeCommands(event -> {});
            assertEquals(root.activeScope(), root.focusTarget().scope());
            assertEquals("first", root.selectedTab("tabs").id());
            root.select("tabs", 1);
            root.focus("second");
            root.enabled("first", false);
            root.visible("first", false);
            root.scroll("scroll", 5);
            assertEquals(5, root.offset("scroll"));
            assertEquals(5, root.viewport("scroll").offset());
            assertEquals(4, changes.get());
            root.replace("second", Node.leaf("second", Controls.input("C")));
            assertEquals(5, changes.get());
            root.remove("first");
            root.invalidate("second", new Rect(0, 0, 1, 1));
            root.invalidate();
            assertTrue(root.invalidated());
            assertTrue(root.intervals() >= 0);
            assertThrows(IllegalArgumentException.class, () -> root.observeScroll("tabs", event -> {}));
            assertThrows(IllegalArgumentException.class, () -> root.observeTabs("scroll", event -> {}));
            assertTrue(root.activeWindow().isEmpty());
            root.requestExit();
        }
    }

    @Test
    void localWindowCommandsAndDialogOverridesKeepTheBaseScope() {
        var command = new Command("do", "Run", () -> true, () -> {});
        var menu = Controls.menu("Menu", List.of(new Controls.Group("Actions", List.of(command))));
        var system = new org.egothor.savrita.ui.SystemMenu(() -> null).menu(List.of(command));
        var status = new org.egothor.savrita.ui.StatusBar(new org.egothor.savrita.ui.StatusBar.Layout(List.of(), List.of()));
        var content = Node.rows("base", Node.leaf("menu", menu), Node.leaf("system", system),
                Node.leaf("input", Controls.input("A")), Node.leaf("status", status));
        try (Root root = new Root(content, "input", 1, 1, Theme.modernDark())) {
            root.context("base", Controls.menu("Context", List.of(new Controls.Group("Actions", List.of(command)))));
            root.updateProfile(new Screen.Profile(48, 12, false));
            root.openMenu("menu");
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            root.openSystemMenu("system");
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            root.popup();
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            Rect bounds = new Rect(2, 2, 32, 7);
            var window = root.open(Node.leaf("actions", Controls.bar(List.of(command))), "actions", bounds, false);
            window.statusBar(new org.egothor.savrita.ui.StatusBar.Layout(List.of(), List.of())).frameless(true);
            assertNotNull(window.actionBar("actions"));
            assertTrue(window.canClose());
            assertTrue(window.canZoom());
            window.raise();
            assertEquals(2, root.windows());
            window.close();
            root.show(Node.leaf("entry", Controls.input("Entry")));
            root.dismiss();
            root.confirm(bounds, "Continue?", () -> {}).close();
            root.error(bounds, "Error", new org.egothor.savrita.ui.ErrorDisplay("Problem", "Details")).close();
            assertEquals(1, root.windows());
        }
    }
}
