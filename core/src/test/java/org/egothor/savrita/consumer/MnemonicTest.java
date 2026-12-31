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
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MnemonicTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    @Test
    void nestedLettersRespectTheActiveLevelAndRestoreFocus() {
        AtomicInteger calls = new AtomicInteger();
        Command branch = new Command("export", "~Export", () -> true, () -> fail("submenu action"));
        Command csv = new Command("csv", "~CSV", () -> true, calls::incrementAndGet);
        Command disabled = new Command("disabled", "~Archive", () -> false, () -> fail("disabled action"));
        Controls.Menu menu = Controls.menu("~Help", List.of(new Controls.Group("Main", List.of(branch))));
        Controls.Menu child = menu.submenu("export", List.of(new Controls.Group("Formats", List.of(csv, disabled))));
        Node tree = Node.rows("tree", Node.leaf("menu", menu).size(1, 1, 0), Node.leaf("field", Controls.input("Name")));
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            ui.send(new Screen.Input(Screen.Key.TEXT, "h"));
            ui.send(FunctionKey.F1.input());
            assertFalse(menu.opened());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "h"));
            assertTrue(menu.opened());
            ui.send(new Screen.Input(Screen.Key.PASTE_TEXT, "E"));
            ui.send(new Screen.Input(Screen.Key.ENTER, "", Screen.Input.CTRL));
            assertFalse(child.opened());
            ui.send(new Screen.Input(Screen.Key.TEXT, "e"));
            assertTrue(child.opened());
            ui.send(new Screen.Input(Screen.Key.TEXT, "a"));
            assertSame(disabled, child.highlighted().orElseThrow());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertFalse(child.opened());
            assertTrue(menu.opened());
            ui.send(new Screen.Input(Screen.Key.TEXT, "E"));
            ui.send(new Screen.Input(Screen.Key.PASTE_TEXT, "C"));
            assertEquals(0, calls.get());
            ui.send(new Screen.Input(Screen.Key.TEXT, "C"));
            assertEquals(1, calls.get());
            assertFalse(menu.opened());
            assertEquals("field", root.focused());
        }
    }

    @Test
    void rejectsDuplicateSiblingLetters() {
        Command save = new Command("save", "~~ ~Save", () -> true, () -> {});
        Command send = new Command("send", "~send", () -> true, () -> {});
        assertThrows(IllegalArgumentException.class, () -> Controls.menu("Main",
                List.of(new Controls.Group("Group", List.of(save, send)))));
        assertThrows(IllegalArgumentException.class, () -> Controls.actionBar(List.of(save, send)));
    }

    @Test
    void focusedActionBarSelectsOnlyTheMatchingAltCommand() {
        AtomicInteger calls = new AtomicInteger();
        Command open = new Command("open", "~Open", () -> true, calls::incrementAndGet);
        Command save = new Command("save", "~Save", () -> false, () -> fail("disabled action"));
        Controls.ActionBar bar = Controls.actionBar(List.of(open, save));
        assertFalse(bar.handle(new Screen.Input(Screen.Key.TEXT, "o")));
        assertFalse(bar.handle(new Screen.Input(Screen.Key.PASTE_TEXT, " ")));
        assertFalse(bar.handle(new Screen.Input(Screen.Key.ENTER, "", Screen.Input.CTRL)));
        assertFalse(bar.handle(FunctionKey.F2.input()));
        assertTrue(bar.handle(new Screen.Input(Screen.Key.MNEMONIC, "s")));
        assertEquals(0, calls.get());
        assertTrue(bar.handle(new Screen.Input(Screen.Key.MNEMONIC, "o")));
        assertEquals(1, calls.get());
        assertSame(open, bar.selected().orElseThrow());
    }

    @Test
    void modalButtonAndFunctionShortcutRemainIndependent() {
        AtomicInteger saves = new AtomicInteger();
        AtomicInteger shortcuts = new AtomicInteger();
        Button save = new Button(new Command("save", "~Save", () -> true, saves::incrementAndGet), "Alt+S");
        Node dialog = Node.rows("dialog", Node.leaf("field", Controls.input("Text")),
                Node.leaf("save", save).size(1, 1, 0));
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark());
             Automation ui = new Automation(PROFILE, root)) {
            root.mnemonic('s', new Command("base", "Base", () -> true, shortcuts::incrementAndGet));
            root.open(dialog, "field", new Rect(1, 1, 40, 8), true);
            ui.tick();
            ui.send(FunctionKey.F2.input());
            assertEquals(0, saves.get());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "s"));
            assertEquals(1, saves.get());
            assertEquals(0, shortcuts.get());
            ui.send(new Screen.Input(Screen.Key.PASTE_TEXT, " "));
            ui.send(new Screen.Input(Screen.Key.ENTER, "", Screen.Input.CTRL));
            assertEquals(1, saves.get());
        }
    }

    @Test
    void shortcutKeyAndMarkedLetterRemainDistinctOnEveryProfile() {
        for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16, Palette.MONO)) {
            for (boolean ascii : List.of(false, true)) {
                Screen.Profile profile = new Screen.Profile(80, 24, ascii, palette, true);
                Command help = new Command("help", "~Help", () -> true, () -> {});
                View bar = Controls.actionBar(List.of(help), Controls.Orientation.HORIZONTAL, 3, Map.of(help, "F1"));
                Node tree = Node.rows("tree", Node.leaf("bar", bar).size(1, 1, 0),
                        Node.leaf("button", new Button(help, "F1")).size(1, 1, 0),
                        Node.leaf("hint", hint()));
                try (Root root = new Root(tree, "button", 1, 1, Theme.modernDark());
                     Automation ui = new Automation(profile, root)) {
                    ui.tick();
                    Frame frame = new Frame(profile);
                    root.paint(frame, new Rect(0, 0, 80, 24));
                    for (int row = 0; row <= 2; row++) {
                        String line = frame.row(row);
                        assertTrue(line.contains("F1 Help"), line);
                        assertFalse(line.contains("~"));
                        int key = line.indexOf("F1");
                        assertNotEquals(frame.ink(key, row), frame.ink(key + 4, row));
                        if (row < 2) {
                            assertNotEquals(frame.ink(key + 3, row), frame.ink(key + 4, row));
                        }
                    }
                }
            }
        }
        Command help = new Command("help", "Help", () -> true, () -> {});
        assertThrows(IllegalArgumentException.class, () -> new Button(help, ""));
        assertThrows(NullPointerException.class, () -> new Button(help, null));
        assertThrows(IllegalArgumentException.class, () -> Controls.actionBar(List.of(help),
                Controls.Orientation.HORIZONTAL, 3, Map.of(new Command("other", "Other", () -> true, () -> {}), "F2")));
        assertThrows(IllegalArgumentException.class, () -> Controls.actionBar(List.of(help),
                Controls.Orientation.HORIZONTAL, 3, Map.of(help, "")));
    }

    private static View hint() {
        return new View() {
            @Override public void paint(Canvas canvas) {
                canvas.shortcut("F1", "Help", true);
            }
        };
    }
}
