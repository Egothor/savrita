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
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SystemMenuTest {
    private static final Rect BOX = new Rect(0, 0, 48, 12);
    private static final Rect WINDOW = new Rect(3, 3, 30, 6);

    private static Frame paint(Root root, boolean ascii) {
        Screen.Profile profile = new Screen.Profile(48, 12, ascii, Palette.RGB);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, BOX);
        return frame;
    }

    private static Root root(Controls.Menu menu) {
        Node tree = Node.rows("tree", Node.leaf("system", menu).size(1, 1, 0), Node.leaf("input", new TextField("Name")));
        return new Root(tree, "input", 1, 1, new Theme("split { separation: none } .window { border-style: line }"));
    }

    @Test
    void rejectsCompetingSystemHeadingsDuringConstructionAndReplacement() {
        SystemMenu factory = new SystemMenu(() -> null);
        Command item = new Command("help", "Help", () -> true, () -> {});
        Controls.Menu first = factory.menu(List.of(item));
        Controls.Menu second = factory.menu(List.of(item));
        Node tree = Node.rows("tree", Node.leaf("one", first), Node.leaf("two", second));
        assertThrows(IllegalArgumentException.class, () -> new Root(tree, "one", 1, 1, new Theme("")));
        try (Root root = root(factory.menu(List.of(item)))) {
            assertThrows(IllegalArgumentException.class, () -> root.replace("input",
                    Node.leaf("other", factory.menu(List.of(item)))));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "y"));
            assertEquals("system", root.focused());
        }
    }

    @Test
    void customOrderingKeyboardAndPointerUseTheSameCommandAndListeners() {
        AtomicInteger requests = new AtomicInteger();
        SystemMenu factory = new SystemMenu(() -> null);
        Command first = new Command("custom", "Custom", () -> true, requests::incrementAndGet);
        Command second = new Command("exit", "Exit", () -> true, requests::incrementAndGet);
        Controls.Menu menu = factory.menu(List.of(second, first));
        ArrayList<Controls.Menu.Kind> events = new ArrayList<>();
        menu.addListener(e -> events.add(e.kind()));
        assertThrows(IllegalArgumentException.class, () -> factory.menu(List.of(first, first)));
        assertThrows(IllegalArgumentException.class, () -> factory.menu(List.of()));
        try (Root root = root(menu)) {
            ArrayList<Observation.Activation> commands = new ArrayList<>();
            root.observeCommands(commands::add);
            root.glyphs(GlyphSet.MODERN);
            assertTrue(paint(root, false).row(0).contains("❖"));
            assertTrue(paint(root, true).row(0).contains("*"));
            root.mnemonic('y', new Command("open", "Open", () -> true, () -> root.openSystemMenu("system")));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "y"));
            Frame dropdown = paint(root, false);
            assertTrue(dropdown.row(1).startsWith("┌"));
            assertTrue(dropdown.row(2).contains("Exit"));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals("input", root.focused());
            paint(root, false);
            root.click(1, 0);
            assertTrue(paint(root, false).row(3).contains("Custom"));
            root.click(3, 3);
            assertEquals(2, requests.get());
            assertEquals(List.of("open", "exit", "custom"), commands.stream().map(Observation.Activation::commandId).toList());
            assertEquals(Observation.Cause.POINTER, commands.getLast().cause());
            assertEquals(2, events.stream().filter(k -> k == Controls.Menu.Kind.ACTIVATED).count());
            assertEquals("input", root.focused());
        }
    }

    @Test
    void explicitFramelessMenuAndChildrenKeepTheirFirstSelectableRow() {
        SystemMenu factory = new SystemMenu(() -> null);
        Command item = new Command("item", "Item", () -> true, () -> {});
        Controls.Menu menu = factory.menu(List.of(item)).bordered(false);
        menu.submenu("item", List.of(new Controls.Group("Child", List.of(item))));
        try (Root root = root(menu)) {
            root.theme(Theme.modernDark());
            root.glyphs(GlyphSet.MODERN);
            paint(root, false);
            root.openSystemMenu("system");
            assertTrue(paint(root, false).row(1).contains("Item"));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            Frame nested = paint(root, false);
            assertTrue(nested.row(1).contains("Item"));
            assertFalse(nested.row(1).contains("┌"));
        }
    }

    @Test
    void compactMenuKeepsASelectableRowAndInertFrameWhenSpaceReturns() {
        AtomicInteger requests = new AtomicInteger();
        Command command = new Command("test", "Test", () -> true, requests::incrementAndGet);
        Controls.Menu menu = new SystemMenu(() -> null).menu(List.of(command));
        try (Root root = root(menu)) {
            root.glyphs(GlyphSet.MODERN);
            paint(root, false);
            root.openSystemMenu("system");
            Screen.Profile small = new Screen.Profile(20, 2, false, Palette.RGB);
            root.updateProfile(small);
            Frame frame = new Frame(small);
            root.paint(frame, new Rect(0, 0, 20, 2));
            assertTrue(frame.row(1).contains("Test"));
            root.click(2, 1);
            assertEquals(1, requests.get());
            paint(root, false);
            root.openSystemMenu("system");
            assertTrue(paint(root, false).row(1).startsWith("┌"));
            root.click(2, 1);
            assertEquals(1, requests.get());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(2, requests.get());
        }
    }

    @Test
    void windowCommandsRespectCapabilitiesModalBarrierAndApplicationClosure() {
        Root[] holder = new Root[1];
        SystemMenu factory = new SystemMenu(() -> holder[0]);
        Command maximize = factory.maximize();
        Command restore = factory.restore();
        Command next = factory.next();
        Command previous = factory.previous();
        AtomicInteger requests = new AtomicInteger();
        Command close = factory.close(w -> requests.incrementAndGet());
        Controls.Menu menu = factory.menu(List.of(maximize, restore, close, next, previous));
        try (Root root = root(menu)) {
            holder[0] = root;
            paint(root, false);
            assertFalse(maximize.enabled());
            assertFalse(close.enabled());
            assertFalse(next.enabled());
            Root.Window one = root.open(Node.leaf("one", new TextField("One")).style("surface", "window"),
                    "one", WINDOW, false).title("One");
            Root.Window two = root.open(Node.leaf("two", new TextField("Two")).style("surface", "window"),
                    "two", WINDOW, false).title("Two");
            paint(root, false);
            assertTrue(previous.invoke());
            assertEquals(one, root.activeWindow().orElseThrow());
            assertTrue(next.invoke());
            assertEquals(two, root.activeWindow().orElseThrow());
            root.openSystemMenu("system");
            paint(root, false);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(two.zoomed());
            assertFalse(maximize.enabled());
            assertTrue(restore.invoke());
            assertEquals(WINDOW, two.bounds());
            two.zoomable(false);
            assertFalse(maximize.enabled());
            assertTrue(close.invoke());
            assertEquals(1, requests.get());
            assertTrue(two.open());
            two.controls(Root.FrameControl.MOVE);
            assertFalse(close.enabled());
            Root.Window dialog = root.confirm(WINDOW, "Save?", () -> {});
            paint(root, false);
            assertFalse(next.enabled());
            assertFalse(previous.enabled());
            assertThrows(IllegalStateException.class, () -> root.openSystemMenu("system"));
            assertThrows(IllegalStateException.class, root::requestExit);
            dialog.close();
            assertEquals(two, root.activeWindow().orElseThrow());
            assertEquals("two", root.focused());
        }
    }

    @Test
    void appearanceAndAboutUseOrdinaryMenuAndDialogMechanisms() {
        Root[] owner = new Root[1];
        SystemMenu factory = new SystemMenu(() -> owner[0]);
        Command light = factory.appearance("light", "Light", Theme::modernLight, GlyphSet.MODERN);
        Command about = factory.about("Savrita", "Java 25", WINDOW);
        Controls.Menu menu = factory.menu(List.of(light, about)).dialog("about");
        try (Root root = root(menu)) {
            owner[0] = root;
            paint(root, false);
            root.openSystemMenu("system");
            paint(root, false);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            Frame after = paint(root, false);
            assertTrue(after.row(0).contains("❖"));
            assertEquals(0xffce63, after.ink(45, 0).background());
            assertEquals("Modern Light", root.theme().name());
            root.openSystemMenu("system");
            assertTrue(paint(root, false).row(3).contains("About…"));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(root.activeScope().modal());
            assertTrue(paint(root, false).row(4).contains("Savrita Java 25"));
            root.dismiss();
            assertEquals("input", root.focused());
        }
    }
}
