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

package org.egothor.savrita.ui;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.TextClipboard.Action;
import org.egothor.savrita.ui.TextClipboard.Result;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextClipboardTest {
    @Test
    void storageAndSubscriptionEdgesReportOnlyCommittedFlags() {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.insert("abc"));
        ArrayList<TextClipboard.Change> events = new ArrayList<>();
        try (Root root = root(Node.leaf("text", editor), "text")) {
            TextClipboard clipboard = root.clipboard();
            TextClipboard.Availability empty = new TextClipboard.Availability(false, false, false, true, false);
            assertEquals(empty, clipboard.available());
            clipboard.observe(events::add);
            assertFalse(clipboard.paste().invoke());
            paint(root);
            assertTrue(events.isEmpty());
            assertEquals(Result.UNAVAILABLE, clipboard.request(Action.PASTE));
            assertEquals(new TextClipboard.Change(Action.PASTE, Result.UNAVAILABLE, empty, empty,
                    Observation.Cause.PROGRAMMATIC), events.getLast());
            editor.select(0, 3, 0, 0);
            TextClipboard.Availability selected = new TextClipboard.Availability(true, true, false, true, false);
            assertEquals(new TextClipboard.Change(null, Result.AVAILABILITY, empty, selected,
                    Observation.Cause.PROGRAMMATIC), events.getLast());
            assertEquals(Result.UNCHANGED, clipboard.request(Action.SELECT_ALL));
            assertEquals(selected, events.getLast().after());
            assertEquals(Result.APPLIED, clipboard.request(Action.COPY));
            assertEquals(Result.UNCHANGED, clipboard.request(Action.SELECT_ALL));
            assertTrue(events.getLast().after().occupied());
            DocumentEditor.State state = editor.state();
            DocumentSurface.State selection = editor.navigation();
            assertEquals(Result.REJECTED, clipboard.request(Action.PASTE));
            assertEquals(state, editor.state());
            assertEquals(selection, editor.navigation());
            assertEquals("abc", editor.text());
            assertEquals(events.getLast().before(), events.getLast().after());
            assertEquals(Result.APPLIED, clipboard.request(Action.CUT));
            assertEquals("", editor.text());
            assertEquals(new TextClipboard.Availability(false, false, true, false, true), events.getLast().after());
            state = editor.state();
            selection = editor.navigation();
            assertEquals(Result.UNAVAILABLE, clipboard.request(Action.COPY));
            assertEquals(state, editor.state());
            assertEquals(selection, editor.navigation());
            assertEquals(Result.APPLIED, clipboard.request(Action.PASTE));
            assertEquals("abc", editor.text());
            assertEquals(Result.APPLIED, clipboard.request(Action.SELECT_ALL));
            assertEquals(List.of(Result.UNAVAILABLE, Result.AVAILABILITY, Result.UNCHANGED, Result.APPLIED,
                    Result.UNCHANGED, Result.REJECTED, Result.APPLIED, Result.UNAVAILABLE, Result.APPLIED,
                    Result.APPLIED), events.stream().map(TextClipboard.Change::result).toList());
        }
        assertEquals(10, events.size());
    }

    @Test
    void invalidFirstCutLeavesEmptyClipboardAndRegistrationCanRestart() {
        Controls.Field field = Controls.input("A");
        field.value("x\u001b");
        ArrayList<TextClipboard.Change> events = new ArrayList<>();
        try (Root root = root(Node.leaf("text", field), "text")) {
            TextClipboard clipboard = root.clipboard();
            Observation.Subscription first = clipboard.observe(events::add);
            assertEquals(Result.APPLIED, clipboard.request(Action.SELECT_ALL));
            assertEquals(Result.REJECTED, clipboard.request(Action.CUT));
            assertEquals("x\u001b", field.value());
            assertFalse(events.getLast().after().occupied());
            assertTrue(events.getLast().after().cut());
            first.close();
            field.value("ok");
            clipboard.observe(events::add);
            assertEquals(2, events.size());
            assertEquals(Result.APPLIED, clipboard.request(Action.SELECT_ALL));
            assertEquals(Result.APPLIED, clipboard.request(Action.CUT));
            assertTrue(events.getLast().after().occupied());
            assertEquals("", field.value());
        }
        assertEquals(4, events.size());
    }

    @Test
    void readOnlyViewerCopiesLogicalTextAndDocumentRejectsExcessWithoutChangingBuffer() {
        DocumentEditor editor = new DocumentEditor();
        DocumentViewer viewer = new DocumentViewer("A\t中\r\nB");
        try (Root root = root(Node.rows("both", Node.leaf("editor", editor), Node.leaf("viewer", viewer)), "viewer")) {
            TextClipboard clipboard = root.clipboard();
            viewer.wrap(true);
            viewer.select(0, 0, 1, 1);
            assertTrue(clipboard.available().copy());
            assertFalse(clipboard.cut().enabled());
            assertFalse(clipboard.paste().enabled());
            assertEquals(Result.APPLIED, clipboard.request(Action.COPY));
            root.focus("editor");
            assertEquals(Result.APPLIED, clipboard.request(Action.PASTE));
            assertEquals("A\t中\nB", editor.text());
            String page = "z".repeat(8191) + "\n";
            String exact = page.repeat(8);
            assertTrue(editor.load(exact.getBytes(StandardCharsets.UTF_8)));
            clipboard.selectAll().invoke();
            assertEquals(Result.APPLIED, clipboard.request(Action.COPY));
            editor.reset();
            clipboard.paste().invoke();
            assertEquals(exact, editor.text());
            assertTrue(editor.insert("!"));
            clipboard.selectAll().invoke();
            DocumentSurface.State selection = editor.navigation();
            assertEquals(Result.REJECTED, clipboard.request(Action.CUT));
            assertEquals(selection, editor.navigation());
            assertEquals(exact + "!", editor.text());
            editor.reset();
            clipboard.paste().invoke();
            assertEquals(exact, editor.text());
        }
    }

    private static Root root(Node tree, String id) {
        return new Root(tree, id, 1, 1, new Theme("split { separation: none }"));
    }

    private static Frame paint(Root root) {
        Screen.Profile profile = new Screen.Profile(48, 8, false, Palette.RGB);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, 48, 8));
        return frame;
    }

    @Test
    void shortcutsUseSharedCommandsInAModelessEditorAndRespectModalIsolation() {
        DocumentEditor editor = new DocumentEditor();
        try (Root root = root(Node.leaf("base", Controls.input("A")), "base")) {
            TextClipboard clipboard = root.clipboard();
            ArrayList<Observation.Activation> calls = new ArrayList<>();
            ArrayList<TextClipboard.Change> changes = new ArrayList<>();
            root.observeCommands(calls::add);
            clipboard.observe(changes::add);
            root.handle(new Input(Key.COPY));
            root.handle(new Input(Key.PASTE));
            assertFalse(clipboard.available().occupied());
            assertFalse(root.exitRequested());
            assertTrue(changes.isEmpty());
            assertThrows(IllegalArgumentException.class, () -> root.bind(Key.COPY, clipboard.copy()));
            assertThrows(IllegalArgumentException.class, () -> root.bind(Key.PASTE, clipboard.paste()));
            root.open(Node.leaf("editor", editor), "editor", new Rect(0, 0, 36, 6), false);
            paint(root);
            assertTrue(editor.insert("abc"));
            editor.select(0, 0, 0, 3);
            DocumentEditor.State before = editor.state();
            root.handle(new Input(Key.COPY));
            assertEquals(before, editor.state());
            assertTrue(editor.dirty());
            assertEquals(Action.COPY, changes.getLast().action());
            assertEquals(Result.APPLIED, changes.getLast().result());
            assertEquals(Observation.Cause.KEYBOARD, changes.getLast().cause());
            root.handle(new Input(Key.END));
            Controls.Field dialog = Controls.input("Modal");
            root.open(Node.leaf("prompt", dialog), "prompt", new Rect(1, 1, 20, 4), true);
            paint(root);
            root.handle(new Input(Key.PASTE));
            assertEquals("", dialog.value());
            assertEquals("abc", editor.text());
            assertTrue(root.activeScope().modal());
            root.dismiss();
            paint(root);
            root.handle(new Input(Key.PASTE));
            assertEquals("abcabc", editor.text());
            assertEquals(Action.PASTE, changes.getLast().action());
            assertEquals(Result.APPLIED, changes.getLast().result());
            assertTrue(editor.undo());
            assertEquals("abc", editor.text());
            assertTrue(editor.dirty());
            assertFalse(root.exitRequested());
            assertEquals(List.of(clipboard.copy().id(), clipboard.paste().id(),
                    clipboard.copy().id(), clipboard.paste().id()),
                    calls.stream().map(Observation.Activation::commandId).toList());
            assertEquals(List.of(Observation.Result.DENIED, Observation.Result.DENIED,
                    Observation.Result.COMPLETED, Observation.Result.COMPLETED),
                    calls.stream().map(Observation.Activation::result).toList());
            assertTrue(calls.stream().allMatch(call -> call.surface() == Observation.Surface.SHORTCUT
                    && call.cause() == Observation.Cause.KEYBOARD));
        }
    }

    @Test
    void rootOwnsCommandsAndErasesValueAtClose() {
        Controls.Field field = Controls.input("A");
        field.value("a".repeat(128));
        Root first = root(Node.leaf("one", field), "one");
        try (first; Root other = root(Node.leaf("two", Controls.input("B")), "two")) {
            TextClipboard clipboard = first.clipboard();
            assertSame(clipboard, first.clipboard());
            assertNotSame(clipboard, other.clipboard());
            assertSame(clipboard.copy(), clipboard.copy());
            assertSame(clipboard.cut(), clipboard.cut());
            assertSame(clipboard.paste(), clipboard.paste());
            assertSame(clipboard.selectAll(), clipboard.selectAll());
            assertFalse(clipboard.paste().invoke());
            assertFalse(clipboard.copy().invoke());
            assertFalse(clipboard.cut().invoke());
            assertTrue(clipboard.selectAll().invoke());
            assertTrue(clipboard.copy().invoke());
            assertTrue(clipboard.available().occupied());
            assertFalse(other.clipboard().available().occupied());
            assertFalse(other.clipboard().paste().invoke());
            assertTrue(clipboard.cut().invoke());
            assertEquals("", field.value());
            assertTrue(clipboard.paste().invoke());
            assertEquals("a".repeat(128), field.value());
            assertEquals(Result.REJECTED, clipboard.request(Action.PASTE));
            assertEquals("a".repeat(128), field.value());
            first.close();
            assertThrows(IllegalStateException.class, () -> first.clipboard());
            assertThrows(IllegalStateException.class, () -> clipboard.available());
            assertThrows(IllegalStateException.class, () -> clipboard.paste().invoke());
            assertThrows(IllegalStateException.class, () -> clipboard.observe(e -> fail()));
            assertThrows(IllegalStateException.class, () -> clipboard.request(Action.COPY));
        }
    }

    @Test
    void failedPasteKeepsSelectionAndClipboardAndCutRejectsMalformedText() {
        Controls.Field field = Controls.input("A");
        field.value("ab");
        field.maxLength(2);
        Controls.Field source = Controls.multiline("B");
        source.value("q\nr");
        try (Root root = root(Node.rows("both", Node.leaf("one", field), Node.leaf("two", source)), "two")) {
            TextClipboard clipboard = root.clipboard();
            clipboard.selectAll().invoke();
            assertEquals(Result.APPLIED, clipboard.request(Action.COPY));
            root.focus("one");
            clipboard.selectAll().invoke();
            TextClipboard.Availability before = clipboard.available();
            assertEquals(Result.REJECTED, clipboard.request(Action.PASTE));
            assertEquals(before, clipboard.available());
            assertEquals("ab", field.value());
            root.focus("two");
            source.value("");
            assertEquals(Result.APPLIED, clipboard.request(Action.PASTE));
            assertEquals("q\nr", source.value());
            field.value("x\u001b");
            root.focus("one");
            clipboard.selectAll().invoke();
            assertEquals(Result.REJECTED, clipboard.request(Action.CUT));
            assertEquals("x\u001b", field.value());
            assertTrue(clipboard.available().cut());
            field.value("ab");
            field.readOnly(true);
            clipboard.selectAll().invoke();
            assertTrue(clipboard.copy().enabled());
            assertFalse(clipboard.cut().enabled());
            assertFalse(clipboard.paste().enabled());
            field.enabled(false);
            assertFalse(clipboard.selectAll().enabled());
        }
    }

    @Test
    void secretFocusDeniesStaleCommandsAndNeverExposesPayloadOrLength() {
        Controls.Field field = Controls.input("Text");
        field.value("public");
        Controls.Field secret = Controls.password("Password");
        ArrayList<TextClipboard.Change> events = new ArrayList<>();
        try (Root root = root(Node.rows("inputs", Node.leaf("text", field), Node.leaf("password", secret)), "text")) {
            TextClipboard clipboard = root.clipboard();
            clipboard.observe(events::add);
            root.mnemonic('v', clipboard.paste());
            clipboard.selectAll().invoke();
            clipboard.copy().invoke();
            Command stale = clipboard.paste();
            root.focus("password");
            TextClipboard.Availability denied = clipboard.available();
            assertEquals(new TextClipboard.Availability(false, false, false, false, true), denied);
            assertFalse(stale.invoke());
            assertFalse(clipboard.copy().invoke());
            assertFalse(clipboard.cut().invoke());
            assertFalse(clipboard.selectAll().invoke());
            for (Action action : Action.values()) {
                assertEquals(Result.UNAVAILABLE, clipboard.request(action));
            }
            int count = events.size();
            char[] text = {'p', 'q', 'r'};
            try {
                root.inputSecret(text);
                root.handle(new Input(Key.MNEMONIC, "v"));
                root.handle(new Input(Key.COPY));
                root.handle(new Input(Key.PASTE));
                assertEquals(count, events.size());
                assertEquals(denied, clipboard.available());
                assertFalse(paint(root).row(4).contains("pqr"));
                assertThrows(IllegalStateException.class, secret::value);
                assertThrows(IllegalArgumentException.class, () -> root.handle(new Input(Key.TEXT, "ordinary")));
                char[] check = secret.copySecret();
                try {
                    assertArrayEquals(text, check);
                } finally {
                    Arrays.fill(check, '\0');
                }
            } finally {
                Arrays.fill(text, '\0');
            }
            root.focus("text");
            field.value("");
            assertTrue(stale.invoke());
            assertEquals("public", field.value());
            assertFalse(events.toString().contains("public"));
            assertFalse(events.toString().contains("pqr"));
        }
    }

    @Test
    void observerSnapshotsAreRedactedAndNestedRequestsFollowCurrentFanout() {
        Controls.Field field = Controls.input("A");
        field.value("word");
        try (Root root = root(Node.leaf("a", field), "a")) {
            TextClipboard clipboard = root.clipboard();
            clipboard.selectAll().invoke();
            ArrayList<String> order = new ArrayList<>();
            ArrayList<TextClipboard.Change> changes = new ArrayList<>();
            AtomicBoolean active = new AtomicBoolean(true);
            Observation.Subscription first = clipboard.observe(e -> {
                order.add("first " + e.action());
                if (active.getAndSet(false)) {
                    clipboard.request(Action.COPY);
                }
                throw new IllegalStateException("private");
            });
            Observation.Subscription second = clipboard.observe(e -> {
                order.add("second " + e.action());
                changes.add(e);
                first.close();
            });
            assertTrue(order.isEmpty());
            root.mnemonic('y', clipboard.copy());
            root.handle(new Input(Key.MNEMONIC, "y"));
            assertEquals(List.of("first COPY", "second COPY", "first COPY", "second COPY"), order);
            TextClipboard.Change event = changes.getFirst();
            assertEquals(Result.APPLIED, event.result());
            assertEquals(Observation.Cause.KEYBOARD, event.cause());
            assertFalse(event.before().occupied());
            assertTrue(event.after().occupied());
            assertEquals(Observation.Cause.PROGRAMMATIC, changes.getLast().cause());
            field.readOnly(true);
            assertEquals(Result.AVAILABILITY, changes.getLast().result());
            assertFalse(changes.getLast().after().cut());
            second.close();
            int size = changes.size();
            field.readOnly(false);
            clipboard.request(Action.COPY);
            assertEquals(size, changes.size());
        }
    }

    @Test
    void dragSelectsWholeGraphemesAndCommandEditsOrdinaryChoice() {
        Controls.Field field = Controls.input("A");
        field.value("ae\u0301中b");
        Controls.Choice choice = Controls.combo("B", List.of("e\u0301中", "other"), true);
        try (Root root = root(Node.rows("both", Node.leaf("one", field), Node.leaf("two", choice)), "one")) {
            TextClipboard clipboard = root.clipboard();
            Frame frame = paint(root);
            int start = frame.row(0).indexOf("ae");
            assertTrue(start >= 0);
            root.handle(new Input(Key.CLICK, start + 1, 0));
            root.handle(new Input(Key.DRAG, start + 4, 0));
            root.handle(new Input(Key.RELEASE, start + 4, 0));
            assertTrue(clipboard.cut().invoke());
            assertEquals("ab", field.value());
            root.focus("two");
            clipboard.selectAll().invoke();
            assertTrue(clipboard.paste().invoke());
            assertEquals("e\u0301中", choice.value());
            assertEquals(List.of(choice.value()), List.copyOf(choice.committedOptions()));
            root.handle(new Input(Key.TEXT, "x"));
            assertEquals("e\u0301中x", choice.value());
            assertTrue(choice.committedOptions().isEmpty());
            root.handle(new Input(Key.DOWN));
            assertFalse(clipboard.paste().enabled());
        }
    }

    @Test
    void actualPopupPointerAndShortcutUseSameCommandWithDistinctCauses() {
        Controls.Field field = Controls.input("A");
        field.value("sample");
        Controls.Field password = Controls.password("Secret");
        try (Root root = root(Node.rows("both", Node.leaf("text", field), Node.leaf("pwd", password)), "text")) {
            TextClipboard clipboard = root.clipboard();
            ArrayList<TextClipboard.Change> events = new ArrayList<>();
            ArrayList<Observation.Activation> invocations = new ArrayList<>();
            root.observeCommands(invocations::add);
            clipboard.observe(events::add);
            root.mnemonic('d', clipboard.cut());
            root.context("both", Controls.menu("Edit", List.of(new Controls.Group("Edit", List.of(clipboard.cut())))));
            paint(root);
            clipboard.selectAll().invoke();
            root.popup();
            clickMenu(root, "Cut in app");
            assertEquals("", field.value());
            assertEquals(Observation.Cause.POINTER, events.getLast().cause());
            assertEquals(Observation.Surface.MENU, invocations.getLast().surface());
            field.value("sample");
            clipboard.selectAll().invoke();
            root.handle(new Input(Key.MNEMONIC, "d"));
            assertEquals("", field.value());
            assertEquals(Observation.Cause.KEYBOARD, events.getLast().cause());
            assertEquals(Observation.Surface.SHORTCUT, invocations.getLast().surface());
            assertEquals(2, invocations.size());
            root.focus("pwd");
            paint(root);
            root.popup();
            clickMenu(root, "Cut in app");
            assertFalse(clipboard.cut().enabled());
            assertEquals(2, invocations.size());
        }
    }

    private static void clickMenu(Root root, String label) {
        Frame frame = paint(root);
        for (int row = 0; row < 8; row++) {
            int column = frame.row(row).indexOf(label);
            if (column >= 0) {
                root.click(column, row);
                return;
            }
        }
        fail("Missing menu command");
    }

    @Test
    void menuActsOnPreviousFieldAndRemovedTargetIsUnavailable() {
        Controls.Field field = Controls.input("A");
        field.value("word");
        Controls.Menu menu = Controls.menu("Edit", List.of(new Controls.Group("Edit", List.of(
                new Command("copy", "Copy", () -> true, () -> {})))));
        try (Root root = root(Node.rows("both", Node.leaf("one", field), Node.leaf("menu", menu)), "one")) {
            TextClipboard clipboard = root.clipboard();
            Controls.Menu actual = Controls.menu("Edit", List.of(new Controls.Group("Edit", List.of(clipboard.cut()))));
            root.replace("menu", Node.leaf("menu", actual));
            paint(root);
            clipboard.selectAll().invoke();
            root.openMenu("menu");
            root.handle(new Input(Key.ENTER));
            assertEquals("", field.value());
            assertTrue(clipboard.available().paste());
            root.openMenu("menu");
            root.remove("one");
            assertFalse(clipboard.paste().enabled());
        }
    }
}
