/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.consumer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KeyboardDispatchTest {
    private static final Rect BOX = new Rect(0, 0, 80, 24);

    @Test
    void allNumberedKeysRemainDistinctFromAltAndEachOther() {
        List<String> calls = new ArrayList<>();
        try (Root root = new Root(Node.leaf("field", Controls.input("Name")), "field", 1, 1, new Theme(""))) {
            root.update(BOX, Palette.MONO);
            for (FunctionKey key : FunctionKey.values()) {
                if (key != FunctionKey.NONE) {
                    root.bind(key.input(), new Command(key.name(), key.name(), () -> true, () -> calls.add(key.name())));
                }
            }
            for (char letter : "hsiwadc".toCharArray()) {
                String name = Character.toString(letter);
                root.mnemonic(letter, new Command(name, name, () -> true, () -> calls.add(name)));
                root.handle(new Input(Key.MNEMONIC, name));
                assertEquals(List.of(name), calls);
                calls.clear();
            }
            for (int number = 1; number <= 20; number++) {
                String key = "F" + number;
                root.handle(new Input(Key.FUNCTION, key, Input.SHIFT));
                assertTrue(calls.isEmpty());
                root.handle(new Input(Key.FUNCTION, key));
                assertEquals(List.of(key), calls);
                calls.clear();
            }
            assertThrows(IllegalStateException.class, FunctionKey.NONE::input);
            assertThrows(IllegalArgumentException.class, () -> new Input(Key.FUNCTION, "F21"));
            assertThrows(IllegalArgumentException.class, () -> new Input(Key.LEFT, "", 8));
        }
    }

    @Test
    void focusedAndAncestorHandlersSeeTheOriginalEventBeforeApplicationBindings() {
        List<Input> received = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        Input modified = new Input(Key.FUNCTION, "F1", Input.SHIFT | Input.CTRL);
        View view = new View() {
            @Override
            public void paint(Canvas canvas) {
            }

            @Override
            public boolean handle(Input input) {
                received.add(input);
                return input.equals(FunctionKey.F1.input());
            }
        };
        Node tree = Node.rows("tree", Node.leaf("view", view)).onInput(modified::equals);
        try (Root root = new Root(tree, "view", 1, 1, new Theme(""))) {
            Command action = new Command("help", "Help", () -> true, calls::incrementAndGet);
            root.bind(FunctionKey.F1.input(), action);
            root.bind(modified, action);
            root.bind(new Input(Key.CONTROL, "g"), action);
            root.handle(FunctionKey.F1.input());
            root.handle(modified);
            root.handle(new Input(Key.CONTROL, "g"));
            assertEquals(List.of(FunctionKey.F1.input(), modified, new Input(Key.CONTROL, "g")), received);
            assertEquals(1, calls.get());
            assertThrows(IllegalArgumentException.class, () -> root.bind(modified, action));
            assertThrows(IllegalArgumentException.class, () -> root.bind(new Input(Key.TEXT, "h"), action));
            assertThrows(IllegalArgumentException.class, () -> root.bind(new Input(Key.PASTE_TEXT, "h"), action));
        }
    }

    @Test
    void windowMovementOwnsModifiedGesturesUntilItEnds() {
        AtomicInteger calls = new AtomicInteger();
        Input chord = new Input(Key.LEFT, "", Input.CTRL);
        try (Root root = new Root(Node.leaf("base", Controls.input("Name")), "base", 1, 1, new Theme(""))) {
            root.bind(chord, new Command("move", "Move", () -> true, calls::incrementAndGet));
            root.open(Node.leaf("other", Controls.input("Other")), "other", new Rect(1, 1, 40, 8), false);
            root.update(BOX, Palette.MONO);
            root.handle(new Input(Key.MNEMONIC, "m"));
            root.handle(chord);
            assertEquals(0, calls.get());
            root.handle(new Input(Key.ESCAPE));
            root.handle(chord);
            assertEquals(1, calls.get());
        }
    }

    @Test
    void editorOwnsTextAndNavigationWhileModifiedBindingsRespectModalIsolation() {
        Controls.Field field = Controls.input("Name");
        AtomicInteger calls = new AtomicInteger();
        Input chord = new Input(Key.LEFT, "", Input.CTRL);
        try (Root root = new Root(Node.leaf("field", field), "field", 1, 1, new Theme(""))) {
            Command action = new Command("move", "Move", () -> true, calls::incrementAndGet);
            root.bind(Key.LEFT, action);
            root.bind(chord, action);
            root.update(BOX, Palette.MONO);
            root.handle(new Input(Key.PASTE_TEXT, "h"));
            root.handle(new Input(Key.LEFT));
            root.handle(chord);
            root.handle(new Input(Key.TEXT, "x"));
            assertEquals("xh", field.value());
            assertEquals(1, calls.get());
            Root.Window modal = root.open(Node.leaf("other", Controls.input("Other")), "other",
                    new Rect(1, 1, 40, 8), true);
            root.update(BOX, Palette.MONO);
            root.handle(chord);
            root.handle(new Input(Key.CONTROL, "q"));
            assertTrue(modal.open());
            assertEquals(1, calls.get());
            root.handle(new Input(Key.CONTROL, "g"));
            assertFalse(modal.open());
            assertEquals("field", root.focused());
        }
    }
}
