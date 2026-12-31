/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.consumer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.ActionSet.Placement;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.StatusBar;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class HeadingNavigationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    private static Screen.Input alt(String letter) {
        return new Screen.Input(Screen.Key.MNEMONIC, letter);
    }

    @ParameterizedTest
    @ValueSource(chars = {'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm',
            'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y', 'z'})
    void everyLetterOpensAndRendersAnIndependentNativeHeading(char letter) {
        AtomicInteger calls = new AtomicInteger();
        Command run = new Command("run", "Run", () -> true, calls::incrementAndGet);
        String heading = "Go~" + Character.toUpperCase(letter) + "here";
        Controls.Menu menu = Controls.menu(heading, List.of(new Controls.Group("Main", List.of(run))));
        Controls.Field field = Controls.input("Name");
        Node tree = Node.rows("tree", Node.leaf("menu", menu).size(1, 1, 0), Node.leaf("field", field));
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            ui.send(new Screen.Input(Screen.Key.TEXT, Character.toString(letter)));
            assertEquals(Character.toString(letter), field.value());
            assertFalse(menu.opened());
            Frame frame = new Frame(PROFILE);
            root.paint(frame, new Rect(0, 0, 80, 24));
            String row = frame.row(0);
            int start = row.indexOf(heading.replace("~", ""));
            assertTrue(start >= 0, row);
            assertFalse(row.contains("~"));
            assertNotEquals(frame.ink(start + 1, 0), frame.ink(start + 2, 0));
            assertEquals(frame.ink(start + 1, 0), frame.ink(start + 3, 0));
            ui.send(alt(Character.toString(letter)));
            assertTrue(menu.opened());
            assertSame(run, menu.highlighted().orElseThrow());
            assertEquals(0, calls.get());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            assertFalse(menu.opened());
            assertEquals("field", root.focused());
        }
    }

    @Test
    void desktopHeadingsOverrideDefaultsAndRestoreThemWhenRebound() {
        Command run = new Command("run", "Run", () -> true, () -> fail("heading must only highlight"));
        Command report = new Command("report", "Report", () -> true, () -> fail("unexpected shortcut"));
        Command system = new Command("systemItem", "System", () -> true, () -> fail("unexpected shortcut"));
        ActionSet.Layout layout = new ActionSet.Layout(List.of(
                new ActionSet.Group("window", "~Window", 0, "", false),
                new ActionSet.Group("report", "~Report", 1, "", false),
                new ActionSet.Group("history", "S~ystem", 2, "", false)), List.of(
                new Placement("run", Placement.Surface.MENU, "window", 0, false, false),
                new Placement("report", Placement.Surface.MENU, "report", 0, false, false),
                new Placement("systemItem", Placement.Surface.MENU, "history", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(run, FunctionKey.NONE, false),
                new ActionSet.Entry(report, FunctionKey.NONE, false),
                new ActionSet.Entry(system, FunctionKey.NONE, false)), layout);
        try (Application app = Application.desktop("Test", "1", actions, ThemeCatalogue.builtIns(), List.of());
             Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            Root.Window window = root.open(Node.leaf("other", Controls.input("Name")), "other",
                    new Rect(2, 4, 30, 8), false);
            ui.tick();
            for (String letter : List.of("w", "r", "y")) {
                ui.send(alt(letter));
                assertTrue(app.menu().opened());
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                assertSame(window, root.activeWindow().orElseThrow());
            }
            window.close();
            root.builtinMnemonics(Map.of(Root.Builtin.SYSTEM_MENU, 'g'));
            ui.send(alt("g"));
            assertEquals("system", root.focused());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            root.builtinMnemonics(Map.of(Root.Builtin.SYSTEM_MENU, 'y'));
            app.rebind(new ActionSet.Bindings(app.bindings().commands(),
                    Map.of("window", 'n', "report", 'p', "history", 's')));
            ui.send(alt("y"));
            assertEquals("system", root.focused());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            ui.send(alt("n"));
            assertTrue(app.menu().opened());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            app.rebind(app.defaults());
            ui.send(alt("y"));
            assertTrue(app.menu().opened());
        }
    }

    @Test
    void disabledHeadingDoesNotBlockEligibleWindowFallbacks() {
        Command command = new Command("run", "Run", () -> true, () -> fail("unexpected shortcut"));
        List<Controls.Group> groups = List.of(new Controls.Group("Run", List.of(command)));
        Controls.Menu menu = Controls.menu("~Resize", groups);
        Node tree = Node.rows("tree", Node.leaf("menu", menu).size(1, 1, 0), Node.leaf("field", Controls.input("Name")));
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            root.enabled("menu", false);
            Root.Window window = root.open(Node.leaf("other", Controls.input("Other")), "other",
                    new Rect(2, 4, 30, 8), false);
            ui.tick();
            ui.send(alt("r"));
            ui.send(new Screen.Input(Screen.Key.RIGHT));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(31, window.bounds().width());
            assertFalse(menu.opened());
            window.resizable(false);
            ui.send(alt("r"));
            ui.send(new Screen.Input(Screen.Key.RIGHT));
            assertEquals(31, window.bounds().width());
            root.cycleWindows();
            root.enabled("menu", true);
            window.raise();
            ui.tick();
            ui.send(alt("r"));
            assertTrue(menu.opened());
        }
    }

    @Test
    void localHeadingsShadowOnlyWhileTheirWindowOwnsInput() {
        Command command = new Command("run", "Run", () -> true, () -> fail("unexpected shortcut"));
        List<Controls.Group> groups = List.of(new Controls.Group("Run", List.of(command)));
        Controls.Menu base = Controls.menu("~Window", groups);
        Controls.Menu local = Controls.menu("~Work", groups);
        Node tree = Node.rows("tree", Node.leaf("base", base).size(1, 1, 0), Node.leaf("field", Controls.input("Name")));
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            Root.Window window = root.open(Node.rows("dialog", Node.leaf("local", local).size(1, 1, 0),
                    Node.leaf("editor", Controls.input("Text"))), "editor", new Rect(2, 4, 30, 8), false);
            ui.tick();
            ui.send(alt("w"));
            assertTrue(local.opened());
            assertFalse(base.opened());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("editor", root.focused());
            window.close();
            ui.send(alt("w"));
            assertTrue(base.opened());
        }
    }

    @Test
    void directGroupsUseStableIdsAndSharedCommandsAcrossAllSurfaces() {
        AtomicInteger calls = new AtomicInteger();
        Command add = new Command("add", "Add", () -> true, calls::incrementAndGet);
        Command reset = new Command("reset", "Reset", () -> calls.get() > 0, () -> calls.set(0));
        ActionSet.Layout layout = new ActionSet.Layout(List.of(
                new ActionSet.Group("count", "Počítá~ní", 0, "", false),
                new ActionSet.Group("reset", "Vynul~ování počítadla", 1, "", false)), List.of(
                new Placement("add", Placement.Surface.MENU, "count", 0, false, false),
                new Placement("reset", Placement.Surface.MENU, "reset", 0, false, false),
                new Placement("add", Placement.Surface.STATUS, "", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false),
                new ActionSet.Entry(reset, FunctionKey.NONE, false)), layout).withShortcuts(Map.of("add", "F3"));
        try (Application app = Application.desktop("Counter~2026", "1", actions, ThemeCatalogue.builtIns(), List.of());
             Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            assertSame(add, actions.group("count").getFirst());
            Frame frame = new Frame(PROFILE);
            root.paint(frame, new Rect(0, 0, 80, 24));
            assertFalse(frame.row(0).contains("Alt+"));
            assertTrue(frame.row(0).contains("Counter~2026"));
            ui.send(alt("o"));
            assertSame(reset, app.menu().highlighted().orElseThrow());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(0, calls.get());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            ui.send(alt("n"));
            assertSame(add, app.menu().highlighted().orElseThrow());
            root.paint(frame, new Rect(0, 0, 80, 24));
            String row = frame.row(1);
            assertTrue(row.contains("Počítání: Add"), row);
            assertFalse(row.contains("Alt+"));
            assertFalse(row.contains("~"));
            int column = row.indexOf("Počítání") + 6;
            assertNotEquals(frame.ink(column - 1, 1), frame.ink(column, 1));
            assertEquals(frame.ink(column - 1, 1), frame.ink(column + 1, 1));
            assertTrue(row.indexOf("F3") > row.indexOf("Add"));
            assertEquals(0, calls.get());
            ui.send(new Screen.Input(Screen.Key.TEXT, "O"));
            assertSame(reset, app.menu().highlighted().orElseThrow());
            ui.send(new Screen.Input(Screen.Key.TEXT, "n"));
            assertSame(add, app.menu().highlighted().orElseThrow());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            ui.send(FunctionKey.F8.input());
            assertEquals(1, calls.get());
            ui.send(FunctionKey.F3.input());
            assertEquals(2, calls.get());
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "add"));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(3, calls.get());
            ui.resize(14, 8);
            ui.send(alt("o"));
            assertSame(reset, app.menu().highlighted().orElseThrow());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(0, calls.get());
            assertEquals("workspace", root.focused());
            ui.resize(80, 24);
            root.click(6, 0);
            assertTrue(app.menu().opened());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            ui.send(alt("y"));
            assertFalse(app.menu().opened());
            assertEquals("system", root.focused());
        }
    }

    @Test
    void invalidAndConflictingDeclarationsLeaveTheExistingRoutesUsable() {
        for (char key : new char[] {'Y', 'é', ' ', '1', 'q'}) {
            assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "Name", 0, "", false, key));
        }
        assertEquals(0, new ActionSet.Group("id", "Name", 0, "", false).mnemonic());
        assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "Name", 0, "parent", false, 'b'));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "Name", 0, "", true, 'b'));
        Command command = new Command("run", "Run", () -> true, () -> {});
        List<Controls.Group> groups = List.of(new Controls.Group("Run", List.of(command)));
        Controls.Menu menu = Controls.menu("~Browse", groups);
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("~1Window", groups));
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("~Browse~r", groups));
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("Browse~", groups));
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("~Čtení", groups));
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("~B\u0301rowse", groups));
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("Browse", groups).heading('q'));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "~Browse", 0, "", false, 'q'));
        assertEquals('b', new ActionSet.Group("id", "~~ ~Browse", 0, "", false).mnemonic());
        Node tree = Node.rows("tree", Node.leaf("browse", menu), Node.leaf("name", Controls.input("Name")));
        try (Root root = new Root(tree, "name", 1, 1, new Theme(""))) {
            assertThrows(IllegalArgumentException.class, () -> root.mnemonic('b', command));
            assertThrows(IllegalStateException.class, () -> menu.heading('q'));
            Controls.Menu other = Controls.menu("~Browse", groups);
            assertThrows(IllegalArgumentException.class, () -> root.replace("name", Node.leaf("other", other)));
            assertThrows(IllegalArgumentException.class, () -> root.context("name", other));
            assertThrows(IllegalArgumentException.class,
                    () -> new StatusBar.Popup("popup", FunctionKey.F8, other, () -> true));
            Controls.Menu popup = Controls.menu("Popup", groups);
            new StatusBar.Popup("popup", FunctionKey.F8, popup, () -> true);
            assertThrows(IllegalStateException.class, () -> popup.heading('q'));
            root.handle(alt("b"));
            assertTrue(menu.opened());
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("name", root.focused());
        }
    }

    @Test
    void modelessNavigationPreservesIdentityAndModalBarriers() {
        Controls.Field field = Controls.input("Name");
        Command command = new Command("run", "Run", () -> true, () -> {});
        Controls.Menu menu = Controls.menu("Browse", List.of(new Controls.Group("Run", List.of(command)))).heading('b');
        Node tree = Node.rows("tree", Node.leaf("browse", menu).size(1, 1, 0), Node.leaf("name", field));
        try (Root root = new Root(tree, "name", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            ui.send(new Screen.Input(Screen.Key.TEXT, "b"));
            assertEquals("b", field.value());
            root.enabled("browse", false);
            ui.send(alt("b"));
            assertFalse(menu.opened());
            root.enabled("browse", true);
            Root.Window first = root.open(Node.leaf("field", Controls.input("One")), "field",
                    new Rect(2, 4, 20, 6), false).title("Same");
            Root.Window second = root.open(Node.leaf("field", Controls.input("Two")), "field",
                    new Rect(12, 6, 20, 6), false).title("Same");
            ui.tick();
            ui.send(alt("b"));
            assertTrue(menu.opened());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertSame(second, root.activeWindow().orElseThrow());
            ui.send(alt("w"));
            assertTrue(root.activeWindow().isEmpty());
            ui.send(alt("w"));
            assertSame(first, root.activeWindow().orElseThrow());
            ui.resize(60, 16);
            root.click(27, 8);
            assertSame(second, root.activeWindow().orElseThrow());
            Root.Window modal = root.message(new Rect(1, 1, 30, 6), "Blocked", false);
            ui.send(alt("b"));
            ui.send(alt("w"));
            assertSame(modal, root.activeWindow().orElseThrow());
            assertThrows(IllegalStateException.class, first::raise);
            modal.close();
            ui.send(alt("b"));
            second.close();
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertTrue(root.activeWindow().isEmpty());
            assertEquals("name", root.focused());
            ui.send(alt("w"));
            assertThrows(IllegalStateException.class, second::raise);
            assertSame(first, root.activeWindow().orElseThrow());
            assertEquals("field", first.focused());
        }
    }
}
