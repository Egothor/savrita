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
import static org.junit.jupiter.api.Assertions.*;

class HeadingNavigationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    private static Screen.Input alt(String letter) {
        return new Screen.Input(Screen.Key.MNEMONIC, letter);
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
        for (char key : new char[] {'Y', 'é', ' ', 'y', 'z', 'm', 'r', 'w', 'x', 'c'}) {
            assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "Name", 0, "", false, key));
        }
        assertEquals(0, new ActionSet.Group("id", "Name", 0, "", false).mnemonic());
        assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "Name", 0, "parent", false, 'b'));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet.Group("id", "Name", 0, "", true, 'b'));
        Command command = new Command("run", "Run", () -> true, () -> {});
        List<Controls.Group> groups = List.of(new Controls.Group("Run", List.of(command)));
        Controls.Menu menu = Controls.menu("~Browse", groups);
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("~Window", groups));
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
