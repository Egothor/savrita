/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.consumer;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ErgonomicsTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);
    private static final Screen.Input ESCAPE = new Screen.Input(Screen.Key.ESCAPE);
    private static final Screen.Input ENTER = new Screen.Input(Screen.Key.ENTER);

    @Test
    void linkedLabelsRespectIdentityAndFocusOnly() {
        Controls.Check flag = Controls.mnemonic(Controls.checkbox("~Active", false));
        Node tree = Node.rows("tree", Node.leaf("link", Controls.label("Číslo ~~ ~H", "flag")).size(1, 1, 0),
                Node.leaf("flag", flag).size(1, 1, 0), Node.leaf("field", Controls.input("~Literal")));
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            ui.send(new Screen.Input(Screen.Key.FUNCTION, "F1"));
            assertEquals("field", root.focused());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "h"));
            assertEquals("flag", root.focused());
            assertFalse(flag.checked());
            root.focus("field");
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "a"));
            assertEquals("flag", root.focused());
            assertFalse(flag.checked());
            root.focus("field");
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.CLICK, 1, 0));
            assertEquals("flag", root.focused());
            assertFalse(flag.checked());
            root.focus("field");
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.CLICK, 6, 1));
            assertEquals("flag", root.focused());
            assertFalse(flag.checked());
            root.enabled("flag", false);
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "h"));
            assertEquals("field", root.focused());
            root.replace("flag", Node.leaf("flag", Controls.checkbox("New", false)));
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "h"));
            assertEquals("field", root.focused());
            Frame frame = new Frame(PROFILE);
            root.paint(frame, new Rect(0, 0, 80, 24));
            assertTrue(frame.row(0).contains("~ H"), frame.row(0));
            assertTrue(java.util.stream.IntStream.range(0, 24).anyMatch(row -> frame.row(row).contains("~Literal")));
            assertThrows(IllegalArgumentException.class, () -> root.mnemonic('h',
                    new Command("help", "Help", () -> true, () -> fail("conflict"))));
        }
    }

    @Test
    void rejectsDuplicateAndInvalidLetters() {
        assertThrows(IllegalArgumentException.class, () -> Controls.label("~1", "field"));
        assertThrows(IllegalArgumentException.class, () -> Controls.label("~Č", "field"));
        assertThrows(IllegalArgumentException.class, () -> new Root(Node.rows("tree",
                Node.leaf("first", Controls.mnemonic(Controls.input("~Name"))),
                Node.leaf("second", Controls.label("~Next", "first"))), "first", 1, 1, Theme.modernDark()));
    }

    @Test
    void modelessLabelsShadowMainHeadingsOnlyWithinTheirScope() {
        Command command = new Command("open", "Open", () -> true, () -> fail("unexpected shortcut"));
        Controls.Menu menu = Controls.menu("~File", List.of(new Controls.Group("Files", List.of(command))));
        Node tree = Node.rows("tree", Node.leaf("menu", menu), Node.leaf("field", Controls.input("Name")));
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark())) {
            Node other = Node.leaf("other", Controls.mnemonic(Controls.input("~Folder")));
            Root.Window window = root.open(other, "other", new Rect(1, 1, 36, 8), false);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "f"));
            assertEquals("other", root.focused());
            assertFalse(menu.opened());
            window.close();
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "f"));
            assertTrue(menu.opened());
        }
    }

    @Test
    void captureAndChoiceConsumeOnlyOneEscapeBeforeModalDismissal() {
        AtomicInteger calls = new AtomicInteger();
        Button button = new Button(new Command("save", "Save", () -> true, calls::incrementAndGet));
        Controls.Choice choice = Controls.combo("Pick", List.of("One", "Two"), false);
        try (Root root = new Root(Node.leaf("field", Controls.input("Name")), "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            Root.Window dialog = root.open(Node.rows("dialog", Node.leaf("choice", choice),
                    Node.leaf("button", button)), "choice", new Rect(1, 1, 36, 8), true);
            ui.tick();
            ui.send(ENTER);
            assertTrue(choice.opened());
            ui.send(ESCAPE);
            assertFalse(choice.opened());
            assertTrue(dialog.open());
            root.focus("button");
            ui.tick();
            Rect area = new Rect(1, 5, 36, 1);
            ui.send(new Screen.Input(Screen.Key.CLICK, area.x() + 2, area.y()));
            ui.send(ESCAPE);
            assertTrue(dialog.open());
            root.handle(new Screen.Input(Screen.Key.RELEASE, area.x() + 2, area.y()));
            assertEquals(0, calls.get());
            ui.send(ESCAPE);
            assertFalse(dialog.open());
            assertEquals("field", root.focused());
        }
    }

    @Test
    void focusedActionsAndDefaultEachRunOnce() {
        AtomicInteger saves = new AtomicInteger();
        AtomicInteger cancels = new AtomicInteger();
        Command save = new Command("save", "Save", () -> true, saves::incrementAndGet);
        Command cancel = new Command("cancel", "Cancel", () -> true, cancels::incrementAndGet);
        Controls.Field memo = Controls.multiline("Notes");
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            root.open(Node.rows("dialog", Node.leaf("name", Controls.input("Name")),
                    Node.leaf("memo", memo), Node.leaf("save", new Button(save)),
                    Node.leaf("cancel", new Button(cancel))), "name", new Rect(1, 1, 50, 16), true).defaultButton(save);
            ui.tick();
            ui.send(ENTER);
            assertEquals(1, saves.get());
            root.focus("cancel");
            ui.tick();
            ui.send(ENTER);
            assertEquals(1, cancels.get());
            root.focus("save");
            ui.tick();
            ui.send(ENTER);
            assertEquals(2, saves.get());
            root.focus("memo");
            ui.tick();
            ui.send(ENTER);
            assertEquals("\n", memo.value());
            root.enabled("save", false);
            root.focus("name");
            ui.tick();
            ui.send(ENTER);
            assertEquals(2, saves.get());
            assertEquals(1, cancels.get());
        }
    }

    @Test
    void modelessWindowRequiresDesignatedCancellation() {
        try (Root root = new Root(Node.leaf("field", Controls.input("Name")), "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            Root.Window window = root.open(Node.leaf("other", Controls.input("Other")), "other",
                    new Rect(1, 1, 36, 8), false);
            ui.tick();
            ui.send(ESCAPE);
            assertTrue(window.open());
            window.onDismiss(window::close);
            ui.send(ESCAPE);
            assertFalse(window.open());
        }
    }
}
