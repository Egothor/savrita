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
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.egothor.savrita.render.Palette;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Layout;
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

class CompositionTest {
    private static final Theme PLAIN = new Theme("split { separation: none }");

    private static Frame paint(Root root, int width, int height) {
        Frame frame = new Frame(new Screen.Profile(width, height, true));
        Rect box = new Rect(0, 0, width, height);
        root.update(box, frame.profile().palette());
        root.paint(frame, box);
        return frame;
    }

    private static void press(Root root, Screen.Key key) {
        root.handle(new Screen.Input(key));
    }

    private static Node leaf(String id, View view) {
        return Node.leaf(id, view).size(1, 1, 0);
    }

    @Test
    void independentControlsAndModalShareCommands() {
        Controls.Field input = Controls.input("Name");
        Controls.Check check = Controls.checkbox("Ready", false);
        AtomicInteger count = new AtomicInteger();
        Command action = new Command("save", "Save", check::checked, count::incrementAndGet);
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("File", List.of(action)),
                new Controls.Group("Edit", List.of(new Command("reset", "Reset", () -> true, () -> count.set(0))))));
        Node content = Node.rows("app", leaf("title", Controls.label("Title")),
                leaf("field", input), leaf("check", check), leaf("run", Controls.button(action)),
                leaf("menu", menu), leaf("text", Controls.text(input::value)),
                leaf("status", Controls.status(() -> "Ready")), leaf("progress", Controls.progress(() -> 25)))
                .onInput(event -> event.key() == LEFT);
        try (Root root = new Root(content, "field", 20, 8, PLAIN)) {
            root.bind(UP, action);
            root.bind(LEFT, action);
            assertThrows(IllegalArgumentException.class, () -> root.bind(UP, action));
            assertFalse(action.invoke());
            assertEquals("save", action.id());
            assertEquals("Save", action.label());
            assertFalse(action.enabled());
            assertEquals("field", root.focused());
            root.handle(new Screen.Input(TEXT, "A\u200dB"));
            press(root, BACKSPACE);
            assertEquals("A\u200d", input.value());
            root.handle(new Screen.Input(TEXT, "x".repeat(128)));
            Frame first = paint(root, 36, 8);
            assertTrue(first.row(0).contains("Title"));
            assertTrue(first.row(3).contains("-"));
            assertEquals("?", first.row(5).strip());
            assertTrue(first.row(6).contains("Ready"));
            assertTrue(first.row(7).contains("25%"));
            press(root, UP);
            assertEquals(0, count.get());
            press(root, NEXT);
            press(root, ENTER);
            assertTrue(check.checked());
            press(root, LEFT);
            assertEquals(0, count.get());
            root.focus("menu");
            menu.open();
            assertTrue(menu.opened());
            assertTrue(paint(root, 36, 8).row(4).contains("File"));
            press(root, DOWN);
            assertTrue(paint(root, 36, 8).row(4).contains("File"));
            assertTrue(paint(root, 36, 8).row(5).contains("Edit"));
            press(root, UP);
            press(root, ENTER);
            assertEquals(1, count.get());
            assertFalse(menu.opened());
            press(root, ENTER);
            press(root, ESCAPE);
            assertFalse(menu.opened());
            root.focus("field");
            root.show(Node.rows("dialog", leaf("prompt", Controls.label("Confirm?")),
                    leaf("confirm", Controls.button(action))));
            assertEquals("confirm", root.focused());
            press(root, UP);
            assertEquals(1, count.get());
            assertTrue(paint(root, 36, 8).row(0).contains("Confirm?"));
            press(root, ENTER);
            assertEquals(2, count.get());
            root.dismiss();
            assertEquals("field", root.focused());
            assertEquals("A\u200d", input.value());
            root.click(2, 2);
            assertFalse(check.checked());
            root.theme(new Theme("split { separation: none } :focus { reverse: true }"));
            assertTrue(paint(root, 36, 8).row(2).startsWith(">"));
            assertFalse(root.fits(new Rect(0, 0, 19, 8)));
            assertTrue(paint(root, 19, 8).row(0).contains("quit"));
            assertNull(root.focused());
            press(root, ENTER);
            assertFalse(check.checked());
            paint(root, 36, 8);
            assertEquals("check", root.focused());
        }
    }

    @Test
    void pointerRespectsClippingModalIsolationAndMenuAvailability() {
        AtomicInteger calls = new AtomicInteger();
        Command blocked = new Command("blocked", "Blocked", () -> false, () -> fail("Disabled command"));
        Command save = new Command("save", "Save", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Actions", List.of(new Controls.Group("File", List.of(blocked, save))));
        Node tree = Node.rows("app", leaf("run", Controls.button(save)), Node.leaf("menu", menu));
        try (Root root = new Root(tree, "run", 1, 1, PLAIN)) {
            paint(root, 30, 3);
            root.click(30, 0);
            assertEquals(0, calls.get());
            root.click(1, 0);
            assertEquals(1, calls.get());
            root.show(Node.rows("dialog", leaf("prompt", Controls.label("Confirm?")),
                    leaf("confirm", Controls.button(save))));
            paint(root, 30, 3);
            root.click(1, 0);
            assertEquals(1, calls.get());
            assertEquals("confirm", root.focused());
            press(root, ESCAPE);
            paint(root, 30, 3);
            root.click(1, 1);
            paint(root, 30, 3);
            assertTrue(menu.opened());
            root.click(1, 1);
            assertTrue(menu.opened());
            assertEquals(1, calls.get());
            root.click(1, 2);
            assertEquals(2, calls.get());
            assertFalse(menu.opened());
            assertEquals("run", root.focused());
        }
    }

    @Test
    void retainedExtensionClipsAndChangesAllocationOnlyInUpdate() {
        class Probe implements View {
            Runnable redraw;
            Canvas canvas;
            Rect allocation;
            int closes;
            int hits;

            @Override
            public void attached(Runnable invalidate) {
                redraw = invalidate;
            }

            @Override
            public void update(Rect box) {
                allocation = box;
            }

            @Override
            public void paint(Canvas target) {
                canvas = target;
                target.text(-1, "bad");
                target.text(target.box().height(), "bad");
                target.text(0, 0, 1, "clip");
                target.text(0, -1, "X" + "z".repeat(64));
            }

            @Override
            public boolean hit(int row, int column) {
                hits++;
                return true;
            }

            @Override
            public void close() {
                closes++;
            }
        }
        Probe view = new Probe();
        assertTrue(view.focusable());
        assertEquals(1, view.measure().width());
        Node regions = Node.columns("panes", Node.leaf("probe", view).style("surface", "main"),
                Node.leaf("other", Controls.checkbox("Other", false)))
                .variants(new Node.Variant(new Layout.Variant(20, 1, Set.of("tab")), 0, 1),
                        new Node.Variant(new Layout.Variant(1, 1, Set.of("tab")), -1));
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("File",
                List.of(new Command("save", "Save", () -> false, () -> fail("disabled"))))));
        Root root = new Root(Node.rows("app", leaf("title", Controls.label("A")), regions, leaf("menu", menu)),
                "probe", 5, 2, PLAIN);
        Frame wide = paint(root, 20, 3);
        assertEquals("A", wide.row(0).strip());
        assertTrue(wide.row(1).contains("Other"));
        assertTrue(view.canvas.focused());
        assertEquals(view.canvas.box(), view.allocation);
        assertThrows(IllegalStateException.class, () -> view.canvas.text(0, "expired"));
        assertThrows(IllegalStateException.class, () -> view.canvas.text(0, 1, 2, "expired"));
        view.redraw.run();
        assertTrue(root.invalidated());
        root.invalidate();
        root.click(1, 1);
        assertEquals(1, view.hits);
        root.focus("other");
        assertTrue(paint(root, 10, 3).row(1).contains("Other"));
        root.focus("menu");
        press(root, ENTER);
        assertTrue(paint(root, 10, 3).row(1).contains("Other"));
        press(root, ENTER);
        assertTrue(menu.opened());
        press(root, ESCAPE);
        assertEquals(0, view.allocation.height());
        root.focus("probe");
        assertEquals("zzzzzzzzzz", paint(root, 10, 3).row(1));
        root.close();
        root.close();
        assertEquals(1, view.closes);
        assertThrows(IllegalStateException.class, root::invalidate);
    }

    @Test
    void enforcesTreeAndDialogBudgetsAndOwnership() {
        Controls.Check target = Controls.checkbox("Option", false);
        Node content = Node.leaf("option", target);
        for (int i = 0; i < 31; i++) {
            content = Node.rows("region" + i, content);
        }
        Node tree = content;
        assertThrows(IllegalArgumentException.class,
                () -> new Root(Node.columns("tooDeep", tree), "option", 1, 1, PLAIN));
        try (Root root = new Root(tree, "option", 1, 1, PLAIN)) {
            assertThrows(IllegalStateException.class, () -> tree.size(1, 1, 1));
            assertThrows(IllegalArgumentException.class, () -> root.show(Node.leaf("alias", target)));
            assertThrows(IllegalArgumentException.class, () -> root.show(Node.leaf("text", Controls.label("No focus"))));
            assertThrows(IllegalArgumentException.class, () -> root.focus("unknown"));
            assertThrows(IllegalArgumentException.class, () -> root.bind(TEXT,
                    new Command("text", "Text", () -> true, () -> {})));
            assertTrue(paint(root, 15, 2).row(0).contains("Option"));
            root.show(Node.leaf("close", Controls.checkbox("Modal", false)));
            root.show(Node.leaf("next", Controls.input("More")));
            assertEquals("next", root.focused());
            press(root, ESCAPE);
            assertEquals("close", root.focused());
            paint(root, 15, 2);
            press(root, ESCAPE);
            assertEquals("option", root.focused());
        }
        Node[] children = new Node[256];
        for (int i = 0; i < children.length; i++) {
            children[i] = leaf("c" + i, Controls.checkbox("Option", false));
        }
        Node excessive = Node.rows("app", children);
        assertThrows(IllegalArgumentException.class, () -> new Root(excessive, "c0", 1, 1, PLAIN));
    }

    @Test
    void rejectsAliasingAndInvalidDescriptors() {
        Controls.Field field = Controls.input("Name");
        assertThrows(IllegalArgumentException.class, () -> new Root(
                Node.rows("root", leaf("a", field), leaf("b", field)), "a", 1, 1, PLAIN));
        assertThrows(IllegalArgumentException.class, () -> new Root(
                Node.rows("root", leaf("a", field), leaf("a", Controls.label("dup"))), "a", 1, 1, PLAIN));
        assertThrows(IllegalArgumentException.class, () -> Node.columns("empty"));
        assertThrows(IllegalArgumentException.class, () -> leaf("field", field).size(2, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Node.Variant(
                new Layout.Variant(1, 1, Set.of()), 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("Menu", List.of()));
        assertThrows(IllegalArgumentException.class, () -> Controls.input(""));
        assertThrows(IllegalArgumentException.class, () -> new Command("", "Ok", () -> true, () -> {}));
    }

    @Test
    void menuHighlightsBeforeReleaseAndReportsOnlyCompletedActions() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "First", () -> true, calls::incrementAndGet);
        Command last = new Command("last", "Last", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("Files", List.of(first, last))));
        ArrayList<Controls.Menu.Event> events = new ArrayList<>();
        Consumer<Controls.Menu.Event> listener = events::add;
        menu.addListener(listener);
        menu.addListener(listener);
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            paint(root, 80, 8);
            assertEquals(Controls.Menu.Kind.OPENED, events.getFirst().kind());
            root.handle(new Screen.Input(Screen.Key.CLICK, 4, 1));
            assertEquals(0, calls.get());
            assertSame(last, menu.highlighted().orElseThrow());
            assertEquals(Controls.Menu.Kind.HIGHLIGHTED, events.getLast().kind());
            assertSame(last, events.getLast().command());
            paint(root, 80, 8);
            root.handle(new Screen.Input(Screen.Key.RELEASE, 60, 1));
            assertTrue(menu.opened());
            assertEquals(0, calls.get());
            menu.enabled("last", false);
            root.click(4, 1);
            press(root, ENTER);
            assertEquals(0, calls.get());
            press(root, UP);
            press(root, DOWN);
            assertFalse(events.getLast().enabled());
            menu.enabled("last", true);
            root.click(4, 1);
            assertEquals(1, calls.get());
            assertEquals(6, events.size());
            assertEquals(Controls.Menu.Kind.CLOSED, events.get(4).kind());
            assertEquals(Controls.Menu.Kind.ACTIVATED, events.getLast().kind());
            assertTrue(menu.highlighted().isEmpty());
            assertEquals("base", root.focused());
            menu.removeListener(listener);
            root.openMenu("menu");
            press(root, ESCAPE);
            assertEquals(6, events.size());
            assertThrows(IllegalArgumentException.class, () -> menu.enabled("missing", true));
        }
    }

    @Test
    void rotatingMenuKeepsThePressedRowUntilReleaseAndReopeningReportsChanges() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "First", () -> true, () -> fail("wrong command"));
        Command last = new Command("last", "Last", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("Files", List.of(first, last))));
        ArrayList<Controls.Menu.Event> events = new ArrayList<>();
        menu.addListener(events::add);
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            press(root, DOWN);
            root.openMenu("menu");
            assertEquals(Controls.Menu.Kind.HIGHLIGHTED, events.getLast().kind());
            assertSame(first, events.getLast().command());
            press(root, DOWN);
            press(root, ESCAPE);
            menu.separatorBefore("last").enabled("last", false);
            menu.enabled("last", true);
        }
        Controls.Menu rotating = Controls.menu("Menu", List.of(new Controls.Group("Files", List.of(first, last))))
                .rotate(true);
        try (Root root = new Root(Node.rows("app", leaf("menu", rotating), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            paint(root, 80, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 4, 1));
            assertTrue(paint(root, 80, 8).row(1).startsWith(">Files: Last"));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 4, 1));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void borderedMenuAlignsHintsAndKeepsItsFrameAndSeparatorInert() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "Open", () -> true, calls::incrementAndGet);
        Command last = new Command("last", "Quit", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("Files", List.of(first, last))))
                .showGroups(false).bordered(true).separatorBefore("last")
                .shortcuts(Map.of("first", "⌘-A", "last", "Alt-X"));
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            Frame ascii = paint(root, 80, 8);
            assertTrue(ascii.row(1).contains("@-A"));
            Frame unicode = new Frame(new Screen.Profile(80, 8, false));
            root.paint(unicode, new Rect(0, 0, 80, 8));
            assertTrue(unicode.row(0).startsWith("┌"));
            assertTrue(unicode.row(4).startsWith("└"));
            assertTrue(unicode.row(1).contains("⌘-A"));
            assertEquals(unicode.row(1).indexOf("⌘-A") + 3, unicode.row(3).indexOf("Alt-X") + 5);
            assertEquals(unicode.row(1).indexOf("Open"), unicode.row(3).indexOf("Quit"));
            root.click(0, 1);
            root.click(4, 2);
            root.click(4, 4);
            assertEquals(0, calls.get());
            root.click(4, 3);
            assertEquals(1, calls.get());
        }
    }

    /**
     * A separator is a presentation row, never a command or a rotating entry.
     * The test excludes separators from activation and keyboard traversal.
     */
    @Test
    void menuSeparatorsStayFixedAndSkipNavigationAndActivation() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "First", () -> true, calls::incrementAndGet);
        Command last = new Command("last", "Last", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("Files", List.of(first, last))));
        assertThrows(IllegalArgumentException.class, () -> menu.separatorBefore("first"));
        menu.rotate(true);
        assertThrows(IllegalStateException.class, () -> menu.separatorBefore("last"));
        menu.rotate(false).separatorBefore("last");
        assertThrows(IllegalStateException.class, () -> menu.rotate(true));
        assertThrows(IllegalArgumentException.class, () -> menu.separatorBefore("last"));
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            Frame frame = paint(root, 80, 8);
            assertEquals("-".repeat(32), frame.row(1).substring(0, 32));
            root.click(4, 1);
            assertTrue(menu.opened());
            assertEquals(0, calls.get());
            press(root, DOWN);
            assertTrue(paint(root, 80, 8).row(2).startsWith(">Files: Last"));
            press(root, UP);
            assertTrue(paint(root, 80, 8).row(0).startsWith(">Files: First"));
            root.handle(new Screen.Input(Screen.Key.WHEEL_DOWN, 3, 1));
            assertTrue(paint(root, 80, 8).row(2).startsWith(">Files: Last"));
            press(root, ENTER);
            assertEquals(1, calls.get());
            assertFalse(menu.opened());
        }
    }

    @Test
    void menuDisplaysMixedChecksAndConfigurableMarks() {
        AtomicReference<Controls.Menu.CheckState> state = new AtomicReference<>(Controls.Menu.CheckState.MIXED);
        Command toggle = new Command("all", "All", () -> true, () -> state.set(Controls.Menu.CheckState.CHECKED));
        Command mode = new Command("auto", "Auto", () -> true, () -> {});
        Controls.Menu menu = Controls.menu("View", List.of(new Controls.Group("Mode", List.of(toggle, mode))))
                .checkState("all", state::get)
                .radioGroup(List.of("auto"), () -> "auto");
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 40, 6);
            root.openMenu("menu");
            Frame unicode = new Frame(new Screen.Profile(40, 6, false));
            root.paint(unicode, new Rect(0, 0, 40, 6));
            assertTrue(unicode.row(0).contains("⊟ Mode: All"));
            assertTrue(paint(root, 40, 6).row(0).contains("[-] Mode: All"));
            menu.checkStyle(Controls.Menu.CheckStyle.SHADED).radioStyle(Controls.Menu.RadioStyle.DOTS);
            root.paint(unicode, new Rect(0, 0, 40, 6));
            assertTrue(unicode.row(0).contains("▨ Mode: All"));
            assertTrue(unicode.row(1).contains("● Mode: Auto"));
            press(root, ENTER);
            root.openMenu("menu");
            root.paint(unicode, new Rect(0, 0, 40, 6));
            assertTrue(unicode.row(0).contains("▣ Mode: All"));
            assertTrue(paint(root, 40, 6).row(0).contains("[x] Mode: All"));
        }
    }

    @Test
    void menuMarksFollowLiveStateAndRespectDisabledCommands() {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> selected = new AtomicReference<>("a");
        Command a = new Command("a", "One", () -> true, () -> selected.set("a"));
        Command b = new Command("b", "Two", () -> true, () -> selected.set("b"));
        Command toggle = new Command("toggle", "Wrap", () -> false, calls::incrementAndGet);
        AtomicBoolean checked = new AtomicBoolean(true);
        Controls.Menu menu = Controls.menu("View", List.of(new Controls.Group("Mode", List.of(a, b, toggle))));
        assertThrows(IllegalArgumentException.class, () -> menu.radioGroup(List.of("a", "missing"), selected::get));
        assertThrows(IllegalArgumentException.class, () -> menu.radioGroup(List.of("a", "a"), selected::get));
        assertThrows(IllegalArgumentException.class, () -> menu.check("missing", () -> false));
        menu.radioGroup(List.of("a", "b"), selected::get).check("toggle", checked::get);
        assertThrows(IllegalArgumentException.class, () -> menu.check("a", () -> true));
        assertThrows(IllegalArgumentException.class, () -> menu.submenu("toggle",
                List.of(new Controls.Group("Test", List.of(a)))));
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 40, 6);
            root.openMenu("menu");
            Frame frame = paint(root, 40, 6);
            assertTrue(frame.row(0).contains("(*) Mode: One"));
            assertTrue(frame.row(1).contains("( ) Mode: Two"));
            assertTrue(frame.row(2).contains("-[x] Mode: Wrap"));
            Frame unicode = new Frame(new Screen.Profile(40, 6, false));
            root.paint(unicode, new Rect(0, 0, 40, 6));
            assertTrue(unicode.row(0).contains("◉ Mode: One"));
            assertTrue(unicode.row(1).contains("◯ Mode: Two"));
            assertTrue(unicode.row(2).startsWith("-☑\uFE0E Mode: Wrap"));
            checked.set(false);
            Frame unchecked = new Frame(new Screen.Profile(40, 6, false));
            root.paint(unchecked, new Rect(0, 0, 40, 6));
            assertTrue(unchecked.row(2).startsWith("-☐ Mode: Wrap"));
            assertEquals(unicode.row(0).indexOf("Mode:"), unchecked.row(2).indexOf("Mode:"));
            assertTrue(paint(root, 40, 6).row(2).startsWith("-[ ] Mode: Wrap"));
            assertThrows(IllegalStateException.class, () -> menu.check("b", () -> false));
            press(root, END);
            press(root, ENTER);
            assertEquals(0, calls.get());
            assertTrue(menu.opened());
            press(root, UP);
            press(root, ENTER);
            assertEquals("b", selected.get());
            root.openMenu("menu");
            assertTrue(paint(root, 40, 6).row(1).contains("(*) Mode: Two"));
            selected.set(null);
            assertTrue(paint(root, 40, 6).row(1).contains("( ) Mode: Two"));
        }
    }

    @Test
    void submenuOverlapsTheParentAndCastsAClippedColorShadow() {
        Command branch = new Command("export", "Export", () -> true, () -> fail("Parent invoked"));
        Command item = new Command("csv", "CSV", () -> true, () -> {});
        Command other = new Command("text", "Text", () -> true, () -> {});
        Controls.Menu menu = Controls.menu("File", List.of(new Controls.Group("File", List.of(branch, item))));
        menu.submenu("export", List.of(new Controls.Group("Format", List.of(item, other))));
        Theme theme = new Theme("split { separation: none } .popup { background-color: white; shadow: true }"
                + " .shadow { background-color: black }");
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, theme)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            press(root, RIGHT);
            for (int width : new int[]{80, 61}) {
                Rect box = new Rect(0, 0, width, 8);
                Palette palette = Palette.RGB;
                root.update(box, palette);
                Frame frame = new Frame(new Screen.Profile(width, 8, false, palette));
                root.paint(frame, box);
                assertEquals(30, frame.row(0).indexOf("Format: CSV"));
                assertEquals(0x000000, frame.ink(35, 2).background());
                if (width > 61) {
                    assertEquals(0x000000, frame.ink(61, 1).background());
                    assertEquals(0x000000, frame.ink(62, 1).background());
                }
            }
            Frame mono = paint(root, 80, 8);
            assertEquals(-1, mono.ink(61, 1).background());
            root.click(30, 0);
            assertFalse(menu.opened());
        }
    }

    @Test
    void menuAndItemListenersFilterEventsAcrossSubmenusAndUnsubscribeIndependently() {
        Command branch = new Command("export", "Export", () -> true, () -> fail("Parent invoked"));
        Command csv = new Command("csv", "CSV", () -> true, () -> {});
        Command text = new Command("text", "Text", () -> true, () -> {});
        Controls.Menu menu = Controls.menu("File", List.of(new Controls.Group("File", List.of(branch))));
        Controls.Menu child = menu.submenu("export", List.of(new Controls.Group("Format", List.of(csv, text))));
        ArrayList<Controls.Menu.Event> levels = new ArrayList<>();
        ArrayList<Controls.Menu.Event> items = new ArrayList<>();
        Consumer<Controls.Menu.Event> levelListener = levels::add;
        Consumer<Controls.Menu.Event> itemListener = items::add;
        assertThrows(NullPointerException.class, () -> menu.addMenuListener(null));
        assertThrows(NullPointerException.class, () -> menu.addItemListener(null));
        menu.addMenuListener(levelListener);
        menu.addMenuListener(levelListener);
        menu.addItemListener(itemListener);
        menu.addItemListener(itemListener);
        menu.open();
        menu.handle(new Screen.Input(Screen.Key.RIGHT));
        menu.handle(new Screen.Input(Screen.Key.DOWN));
        menu.handle(new Screen.Input(Screen.Key.ENTER));
        assertEquals(List.of(Controls.Menu.Kind.OPENED, Controls.Menu.Kind.OPENED,
                Controls.Menu.Kind.CLOSED, Controls.Menu.Kind.CLOSED),
                levels.stream().map(Controls.Menu.Event::kind).toList());
        assertEquals(List.of(Controls.Menu.Kind.HIGHLIGHTED, Controls.Menu.Kind.ACTIVATED),
                items.stream().map(Controls.Menu.Event::kind).toList());
        assertSame(child, levels.get(1).menu());
        assertSame(child, items.getFirst().menu());
        assertSame(text, items.getLast().command());
        menu.removeMenuListener(levelListener);
        menu.removeMenuListener(levelListener);
        menu.open();
        menu.handle(new Screen.Input(Screen.Key.RIGHT));
        menu.handle(new Screen.Input(Screen.Key.ENTER));
        assertEquals(4, levels.size());
        assertEquals(3, items.size());
        menu.removeItemListener(itemListener);
        menu.removeItemListener(itemListener);
        menu.open();
        menu.handle(new Screen.Input(Screen.Key.RIGHT));
        menu.handle(new Screen.Input(Screen.Key.ENTER));
        assertEquals(3, items.size());
    }

    @Test
    void nestedMenusKeepTheirPositionsAndSupportOptInRotation() {
        AtomicInteger calls = new AtomicInteger();
        Command branch = new Command("theme", "Theme", () -> true, () -> fail("Parent invoked"));
        Command item = new Command("light", "Light", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Display", List.of(new Controls.Group("Display", List.of(branch, item))));
        Controls.Menu child = menu.submenu("theme", List.of(new Controls.Group("Theme", List.of(item))));
        menu.shortcuts(Map.of("theme", "F2"));
        ArrayList<Controls.Menu.Event> events = new ArrayList<>();
        menu.addListener(events::add);
        assertThrows(IllegalArgumentException.class,
                    () -> menu.submenu("theme", List.of(new Controls.Group("Other", List.of(item)))));
        try (Root root = new Root(Node.rows("app", leaf("menu", menu), leaf("base", Controls.input("A"))),
                "base", 1, 1, PLAIN)) {
            paint(root, 80, 8);
            root.openMenu("menu");
            Frame ascii = paint(root, 80, 8);
            assertTrue(ascii.row(0).substring(0, 32).stripTrailing().endsWith("F2 >"));
            Frame unicode = new Frame(new Screen.Profile(80, 8, false));
            root.paint(unicode, new Rect(0, 0, 80, 8));
            assertTrue(unicode.row(0).substring(0, 32).stripTrailing().endsWith("F2 ▶"));
            Controls.Menu.SubmenuIndicator[] indicators = Controls.Menu.SubmenuIndicator.values();
            String[] glyphs = {"▶", "⋯", "…", "⋮", "❯", "⟩"};
            assertEquals(glyphs.length, indicators.length);
            for (int i = 0; i < indicators.length; i++) {
                assertSame(menu, menu.submenuIndicator(indicators[i]));
                Frame changed = new Frame(new Screen.Profile(80, 8, false));
                root.paint(changed, new Rect(0, 0, 80, 8));
                assertEquals("F2 " + glyphs[i], changed.row(0).substring(27, 31));
                assertEquals("F2 >", paint(root, 80, 8).row(0).substring(27, 31));
            }
            assertThrows(NullPointerException.class, () -> menu.submenuIndicator(null));
            press(root, DOWN);
            assertTrue(paint(root, 80, 8).row(0).contains("Display: Theme"));
            press(root, UP);
            press(root, RIGHT);
            assertTrue(child.opened());
            assertTrue(paint(root, 80, 8).row(0).contains("Theme: Light"));
            press(root, LEFT);
            assertFalse(child.opened());
            assertTrue(menu.opened());
            press(root, ENTER);
            paint(root, 80, 8);
            events.clear();
            root.click(33, 0);
            assertEquals(1, calls.get());
            assertEquals(List.of(Controls.Menu.Kind.CLOSED, Controls.Menu.Kind.CLOSED, Controls.Menu.Kind.ACTIVATED),
                    events.stream().map(Controls.Menu.Event::kind).toList());
            assertSame(child, events.getFirst().menu());
            assertSame(menu, events.get(1).menu());
            assertSame(child, events.getLast().menu());
            assertSame(item, events.getLast().command());
            assertFalse(menu.opened());
            assertEquals("base", root.focused());
            menu.rotate(true);
            root.openMenu("menu");
            press(root, DOWN);
            assertTrue(paint(root, 80, 8).row(0).contains("Display: Light"));
            press(root, ESCAPE);
            root.openMenu("menu");
            assertTrue(paint(root, 80, 8).row(0).contains("Display: Light"));
        }
    }
}
