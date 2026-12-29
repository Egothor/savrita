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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ButtonTest {
    @Test
    void modernShadowStaysOutsideTheFaceAndRespectsRestrictedProfiles() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var run = new Command("run", "Run", () -> true, calls::incrementAndGet);
        var theme = new Theme(":root { background-color: white } .button { shadow: true; background-color: blue }"
                + " .buttonShadow { background-color: black }");
        var button = new Button(run);
        try (Root root = new Root(Node.leaf("run", button), "run", 1, 1, theme)) {
            for (Palette palette : java.util.List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16, Palette.MONO)) {
                for (boolean ascii : java.util.List.of(false, true)) {
                    root.glyphs(org.egothor.savrita.render.GlyphSet.MODERN);
                    var profile = new Screen.Profile(16, 2, ascii, palette);
                    root.updateProfile(profile);
                    var frame = new Frame(profile);
                    root.paint(frame, new Rect(0, 0, 16, 2));
                    boolean mono = palette == Palette.MONO;
                    assertEquals(ascii || mono ? '|' : '▖', frame.row(0).charAt(10));
                    if (mono) {
                        assertEquals('_', frame.row(1).charAt(2));
                    } else if (ascii) {
                        assertEquals(0, frame.ink(2, 1).background());
                    } else {
                        assertEquals('▀', frame.row(1).charAt(2));
                        assertEquals(0, frame.ink(2, 1).foreground());
                    }
                    root.click(10, 0);
                    root.click(3, 1);
                    assertEquals(0, calls.get());
                    assertEquals(' ', frame.row(1).charAt(11));
                    button.appearance(Button.Variant.PRIMARY, Button.Chrome.FLAT);
                    root.updateProfile(profile);
                    frame = new Frame(profile);
                    root.paint(frame, new Rect(0, 0, 16, 2));
                    assertEquals(' ', frame.row(0).charAt(10));
                    assertTrue(frame.row(1).isBlank());
                    button.appearance(Button.Variant.SECONDARY, Button.Chrome.BRACKET);
                }
            }
        }
    }

    @Test
    void focusPaintsOnlyTheActionFaceWithAnOrdinaryTheme() {
        Command run = new Command("run", "Run", () -> true, () -> {});
        Node tree = Node.rows("window", Node.leaf("button", new Button(run)),
                Node.leaf("bar", Controls.bar(java.util.List.of(run))));
        Theme theme = new Theme(".window { background-color: white; color: black } split { separation: none }"
                + " :focus { background-color: cyan; reverse: true }"
                + " .button { background-color: green }"
                + " .button:focus { background-color: blue; color: white; reverse: false }");
        Rect box = new Rect(0, 0, 24, 4);
        try (Root root = new Root(tree, "button", 1, 1, theme)) {
            for (String id : java.util.List.of("button", "bar")) {
                root.focus(id);
                root.update(box, Palette.RGB);
                Frame frame = new Frame(new Screen.Profile(24, 4, false, Palette.RGB));
                root.paint(frame, box);
                int y = id.equals("button") ? 0 : 2;
                assertTrue(frame.row(y).contains("[  Run  ]"));
                assertEquals(0x0000ff, frame.ink(2, y).background());
                assertEquals(0xffffff, frame.ink(0, y).background());
                assertEquals(0xffffff, frame.ink(23, y).background());
                assertFalse(frame.ink(23, y).reverse());
                assertEquals(0xffffff, frame.ink(2, y + 1).background());
            }
        }
    }

    @Test void commandIsSharedWithTheButton() {
        java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();
        Command action = new Command("save", "Save", () -> count.get() == 0, count::incrementAndGet);
        Button button = new Button(action);
        assertSame(action, button.command());
        assertTrue(button.handle(new Screen.Input(Screen.Key.ENTER)));
        assertFalse(button.hit(0, 0));
        assertEquals(1, count.get());
        assertThrows(NullPointerException.class, () -> new Button(null));
    }

    @Test
    void gestureActivatesOnlyOnReleaseOverTheOriginalButton() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        Button button = new Button(new Command("run", "Run", () -> true, calls::incrementAndGet));
        Rect box = new Rect(0, 0, 16, 2);
        Theme theme = new Theme(
                ".button { shadow:true; color:white; background-color:blue }"
                + ".button:pressed { color:white; background-color:green } .shadow { background-color:black }");
        try (Root root = new Root(
                Node.leaf("run", button), "run", 1, 1, theme)) {
            Palette palette = Palette.RGB;
            Screen.Profile profile = new Screen.Profile(16, 2, false, palette);
            root.update(box, palette);
            Frame frame = new Frame(profile);
            root.paint(frame, box);
            assertEquals(0, frame.ink(2, 1).foreground());
            assertEquals(-1, frame.ink(2, 1).background());
            assertEquals('▖', frame.row(0).charAt(10));
            assertEquals("  ▀▀▀▀▀▀▀▀▘", frame.row(1).substring(0, 11));
            assertEquals(0, frame.ink(10, 0).foreground());
            assertEquals(-1, frame.ink(10, 0).background());
            assertEquals(' ', frame.row(0).charAt(11));
            root.click(10, 0);
            root.click(11, 0);
            assertEquals(0, calls.get());
            root.handle(new Screen.Input(Screen.Key.CLICK, 2, 0));
            root.update(box, palette);
            frame = new Frame(profile);
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("<  Run  >"));
            assertEquals(' ', frame.row(0).charAt(10));
            assertTrue(frame.row(1).isBlank());
            assertEquals(-1, frame.ink(2, 1).background());
            assertEquals(0, calls.get());
            root.handle(new Screen.Input(Screen.Key.DRAG, 11, 0));
            root.update(box, palette);
            frame = new Frame(profile);
            root.paint(frame, box);
            assertFalse(frame.row(0).contains("<  Run  >"));
            assertEquals(0, frame.ink(2, 1).foreground());
            assertEquals(-1, frame.ink(2, 1).background());
            root.handle(new Screen.Input(Screen.Key.DRAG, 2, 0));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 2, 0));
            assertEquals(1, calls.get());

            root.handle(new Screen.Input(Screen.Key.CLICK, 2, 0));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 2, 1));
            assertEquals(1, calls.get());
            root.handle(new Screen.Input(Screen.Key.CLICK, 2, 0));
            root.message(new Rect(0, 0, 12, 2), "Blocked", false);
            root.dismiss();
            root.handle(new Screen.Input(Screen.Key.RELEASE, 2, 0));
            assertEquals(1, calls.get());
            root.click(2, 0);
            assertEquals(2, calls.get());
        }
    }

    @Test
    void sideCellsSetTheEdgesEvenWhenThereIsNoRoomForAShadow() {
        Command save = new Command("save", "Save", () -> true, () -> {});
        assertThrows(IllegalArgumentException.class, () -> new Button(save, 1));
        assertThrows(IllegalArgumentException.class, () -> Controls.bar(java.util.List.of(save), 129));
        for (int cells : new int[]{2, 3, 5}) {
            Button button = Controls.button(save, cells);
            int width = 4 + 2 * cells;
            Rect box = new Rect(0, 0, width, 2);
            try (Root root = new Root(Node.leaf("save", button), "save", 1, 1,
                    new Theme(".button { shadow: true }"))) {
                root.update(box, Palette.RGB);
                Frame frame = new Frame(new Screen.Profile(width, 2, false, Palette.RGB));
                root.paint(frame, box);
                String padding = " ".repeat(cells - 1);
                assertEquals("[" + padding + "Save" + padding + "]", frame.row(0));
                assertTrue(frame.row(1).isBlank());
            }
        }
    }

    @Test
    void listenersReceiveOneOutcomeForEachAcceptedPress() {
        var enabled = new java.util.concurrent.atomic.AtomicBoolean(true);
        var events = new java.util.ArrayList<Button.Event>();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        Button button = new Button(new Command("save", "Save", enabled::get, calls::incrementAndGet));
        java.util.function.Consumer<Button.Event> listener = events::add;
        button.addListener(listener);
        button.addListener(listener);
        Rect box = new Rect(0, 0, 20, 2);
        try (Root root = new Root(Node.leaf("save", button), "save", 1, 1, new Theme(""))) {
            root.update(box, Palette.RGB);
            root.handle(new Screen.Input(Screen.Key.CLICK, 3, 0));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 24, 0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 3, 0));
            root.handle(new Screen.Input(Screen.Key.DRAG, 15, 0));
            root.handle(new Screen.Input(Screen.Key.DRAG, 3, 0));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 3, 0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 3, 0));
            root.handle(new Screen.Input(Screen.Key.NEXT));
            root.handle(new Screen.Input(Screen.Key.RELEASE, 3, 0));
            assertTrue(button.press(0, 3));
            enabled.set(false);
            button.release(0, 3);
            assertFalse(button.press(0, 3));
            enabled.set(true);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(2, calls.get());
            assertEquals(10, events.size());
            assertEquals(Button.Reason.OUTSIDE, events.get(1).reason());
            assertEquals(Button.Kind.RELEASED_WITH_ACTION, events.get(3).kind());
            assertEquals(Button.Reason.CANCELLED, events.get(5).reason());
            assertEquals(Button.Reason.DISABLED, events.get(7).reason());
            assertEquals(Button.Source.KEYBOARD, events.get(8).source());
            assertEquals(Button.Kind.RELEASED_WITH_ACTION, events.get(9).kind());
            for (int i = 0; i < events.size(); i += 2) {
                assertSame(button, events.get(i).button());
                assertEquals(Button.Kind.PRESSED, events.get(i).kind());
            }
            button.removeListener(listener);
            root.click(3, 0);
            assertEquals(10, events.size());
        }
    }

    @Test
    void defaultEnterNotifiesOnlyTheDefaultButtonEvenWhenItsActionClosesTheWindow() {
        var events = new java.util.ArrayList<Button.Event>();
        Rect box = new Rect(0, 0, 32, 6);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1, new Theme(""))) {
            Button save = new Button(new Command("save", "Save", () -> true, root::dismiss));
            Button other = new Button(new Command("other", "Other", () -> true, () -> fail("other")));
            save.addListener(events::add);
            other.addListener(events::add);
            root.open(Node.rows("dialog", Node.leaf("save", save), Node.leaf("other", other)),
                    "other", new Rect(0, 0, 24, 4), true).defaultButton(save.command());
            root.update(box, Palette.RGB);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, root.windows());
            assertEquals(2, events.size());
            assertSame(save, events.getFirst().button());
            assertEquals(Button.Kind.RELEASED_WITH_ACTION, events.getLast().kind());
        }
    }

    @Test
    void asciiReplacementKeepsTheRightEdgeAndTheHitAreaAligned() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        Button button = new Button(new Command("wide", "界", () -> true, calls::incrementAndGet));
        Rect box = new Rect(0, 0, 8, 1);
        try (Root root = new Root(Node.leaf("wide", button), "wide", 1, 1, new Theme(""))) {
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(8, 1, true, Palette.RGB));
            root.paint(frame, box);
            assertEquals("[  ?   ]", frame.row(0));
            root.click(7, 0);
            assertEquals(1, calls.get());
        }
    }

    @Test
    void sharedDefaultCommandNotifiesTheFocusedPresentation() {
        var events = new java.util.ArrayList<Button.Event>();
        Command action = new Command("save", "Save", () -> true, () -> {});
        Button first = new Button(action);
        Button second = new Button(action);
        first.addListener(events::add);
        second.addListener(events::add);
        try (Root root = new Root(Node.leaf("base", Controls.input("A")), "base", 1, 1, new Theme(""))) {
            root.open(Node.rows("dialog", Node.leaf("first", first), Node.leaf("second", second)),
                    "second", new Rect(0, 0, 24, 4), true).defaultButton(action);
            root.update(new Rect(0, 0, 32, 6), Palette.RGB);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(2, events.size());
            assertSame(second, events.getFirst().button());
            assertSame(second, events.getLast().button());
        }
    }

    @Test
    void movingTheWindowCancelsItsPendingAction() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        Button button = new Button(new Command("run", "Run", () -> true, calls::incrementAndGet));
        Rect box = new Rect(0, 0, 32, 6);
        Node base = Node.leaf("base",
                Controls.input("Name"));
        try (Root root = new Root(base, "base", 1, 1,
                new Theme(""))) {
            Root.Window window = root.open(
                    Node.leaf("run", button), "run",
                    new Rect(1, 1, 12, 2), false);
            root.update(box, Palette.MONO);
            root.handle(new Screen.Input(Screen.Key.CLICK, 3, 1));
            window.place(new Rect(10, 1, 12, 2));
            root.update(box, Palette.MONO);
            root.handle(new Screen.Input(Screen.Key.RELEASE, 12, 1));
            assertEquals(0, calls.get());
            root.click(12, 1);
            assertEquals(1, calls.get());
        }
    }
}
