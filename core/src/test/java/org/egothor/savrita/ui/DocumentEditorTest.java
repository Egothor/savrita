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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.junit.jupiter.api.Test;

class DocumentEditorTest {
    @Test
    void strictImportPreservesMarkerNewlinesSpacesAndFinalEmptyLine() {
        DocumentEditor editor = new DocumentEditor();
        byte[] source = "\ufeffa\t中  \r\ne\u0301\r\n".getBytes(UTF_8);
        assertTrue(editor.load(source));
        assertEquals("a\t中  \ne\u0301\n", editor.text());
        assertArrayEquals(source, editor.snapshot());
        assertEquals(3, editor.state().lines());
        assertTrue(editor.insert("x"));
        DocumentEditor.State before = editor.state();
        for (String invalid : List.of("a\r", "a\nb\r\n", "a\u0000", "\u001b[0m")) {
            assertFalse(editor.load(invalid.getBytes(UTF_8)));
        }
        assertFalse(editor.load(new byte[]{(byte) 0xc3, 0x28}));
        assertEquals(before, editor.state());
        assertTrue(editor.undo());
        assertFalse(editor.dirty());
        assertArrayEquals(source, editor.snapshot());
        editor.reset();
        assertArrayEquals(new byte[0], editor.snapshot());
        assertFalse(editor.undo());
    }

    @Test
    void savedImageAndLaterEditsUseExactEqualityAcrossHistory() {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.insert("abc"));
        byte[] image = editor.snapshot();
        assertTrue(editor.insert("\nxyz"));
        editor.saved(image);
        assertTrue(editor.dirty());
        assertTrue(editor.undo());
        assertFalse(editor.dirty());
        assertTrue(editor.redo());
        assertTrue(editor.dirty());
        editor.select(0, 3, 1, 3);
        assertTrue(editor.cut());
        assertFalse(editor.dirty());
        assertFalse(editor.redo());
        assertTrue(editor.insert("!"));
        editor.handle(new Input(Key.BACKSPACE));
        assertFalse(editor.dirty());
        assertTrue(editor.load("a\r\n".getBytes(UTF_8)));
        editor.select(0, 1, 1, 0);
        assertTrue(editor.cut());
        editor.saved(editor.snapshot());
        assertFalse(editor.dirty());
        assertTrue(editor.undo());
        assertArrayEquals("a\r\n".getBytes(UTF_8), editor.snapshot());
    }

    @Test
    void limitsRejectAtomicallyAndEvictOldestTransactions() {
        DocumentEditor editor = new DocumentEditor(new DocumentEditor.Limits(8, 6, 2, 4, 2, 4));
        assertTrue(editor.insert("ab"));
        assertTrue(editor.insert("cd"));
        assertTrue(editor.insert("\n"));
        assertTrue(editor.insert("中"));
        assertEquals(8, editor.state().bytes());
        assertEquals(2, editor.state().undo());
        assertEquals(2, editor.state().retained());
        editor.select(0, 1, 0, 2);
        DocumentEditor.State before = editor.state();
        DocumentSurface.State selection = editor.navigation();
        assertFalse(editor.paste("zz"));
        assertFalse(editor.paste("\n"));
        assertFalse(editor.paste("中"));
        assertFalse(editor.paste("\ud800"));
        assertFalse(editor.replaceAll("a", "1234"));
        assertEquals(before, editor.state());
        assertEquals(selection, editor.navigation());
        assertEquals("abcd\n中", editor.text());
        assertTrue(editor.undo());
        assertTrue(editor.undo());
        assertFalse(editor.undo());
        assertEquals("abcd", editor.text());
        assertTrue(editor.redo());
        assertEquals("abcd\n", editor.text());
        assertThrows(IllegalArgumentException.class, () -> new DocumentEditor.Limits(4194305, 1, 1, 1, 1, 1));
    }

    @Test
    void releaseLimitsAndLargeLocalChanges() {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.load(("x\n".repeat(99999) + "x").getBytes(UTF_8)));
        assertFalse(editor.insert("\n"));
        assertTrue(editor.insert("a"));
        assertTrue(editor.undo());
        assertFalse(editor.dirty());
        assertTrue(editor.load("a".repeat(16384).getBytes(UTF_8)));
        assertFalse(editor.insert("b"));
        assertTrue(editor.load(("a".repeat(16383) + "\n").repeat(64).getBytes(UTF_8)));
        assertFalse(editor.insert("b"));
        editor.selectAllText();
        assertFalse(editor.cut());
        assertEquals(1048576, editor.state().units());
        editor.reset();
        assertTrue(editor.insert(("a".repeat(16383) + "\n").repeat(32)));
        assertEquals(524288, editor.state().retained());
        assertTrue(editor.insert("b"));
        assertEquals(1, editor.state().retained());
        editor.reset();
        for (int i = 0; i < 129; i++) {
            assertTrue(editor.insert("a"));
        }
        assertEquals(128, editor.state().undo());
    }

    @Test
    void graphemeNavigationSearchAndAtomicReplacement() {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.insert("e\u0301🙂中\ta\na"));
        assertThrows(IllegalArgumentException.class, () -> editor.select(0, 1, 0, 2));
        editor.extend(true);
        editor.handle(new Input(Key.LEFT));
        assertEquals("a", editor.selected());
        editor.extend(false);
        editor.jump(0);
        assertFalse(editor.search("e", false));
        assertTrue(editor.search("🙂", false));
        assertEquals("🙂", editor.selected());
        assertTrue(editor.search("e\u0301", true));
        assertTrue(editor.replaceNext("a", "x"));
        assertTrue(editor.replaceAll("a", "y"));
        assertEquals("e\u0301🙂中\tx\ny", editor.text());
        assertTrue(editor.undo());
        assertEquals("e\u0301🙂中\tx\na", editor.text());
        assertTrue(editor.undo());
        assertEquals("e\u0301🙂中\ta\na", editor.text());
        editor.select(0, 2, 0, 4);
        editor.handle(new Input(Key.DELETE));
        assertEquals("e\u0301中\ta\na", editor.text());
        editor.handle(new Input(Key.BACKSPACE));
        assertEquals("中\ta\na", editor.text());
    }

    @Test
    void nestedEditNotificationsRetainCommittedStatesAndRetireOnClose() {
        DocumentEditor editor = new DocumentEditor();
        ArrayList<String> log = new ArrayList<>();
        editor.observeEdits(event -> {
            log.add("a" + event.after().revision());
            if (event.after().revision() == 1) {
                editor.insert("b");
            }
        });
        editor.observeEdits(event -> {
            throw new IllegalStateException("listener");
        });
        Observation.Subscription subscription = editor.observeEdits(event -> {
            log.add("b" + event.after().revision());
            assertEquals(1, event.inserted());
            assertEquals(event.before().units() + 1, event.after().units());
        });
        editor.handle(new Input(Key.TEXT, "a"));
        subscription.close();
        editor.insert("c");
        assertEquals(List.of("a1", "b1", "a2", "b2", "a3"), log);
        assertEquals("abc", editor.text());
        editor.close();
        assertEquals("", editor.text());
        assertFalse(editor.insert("x"));
        assertEquals(5, log.size());
    }

    @Test
    void viewportAndPointerUseCellsWhileSelectionUsesLogicalOffsets() {
        DocumentEditor editor = new DocumentEditor();
        editor.insert("中\tabcde\nxy");
        editor.jump(0);
        editor.wrap(true);
        Rect box = new Rect(0, 0, 8, 4);
        Frame frame = new Frame(new Screen.Profile(8, 4, false));
        try (Root root = new Root(Node.leaf("edit", editor), "edit", 1, 1, Theme.modernDark())) {
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.ink(2, 0).reverse());
            assertTrue(frame.ink(3, 0).reverse());
            assertTrue(frame.row(0).contains("ab"));
            editor.press(0, 3);
            editor.drag(1, 3);
            editor.release(1, 3);
            assertEquals("中\tabc", editor.selected());
            editor.jump(0);
            editor.handle(new Input(Key.DOWN));
            assertEquals(new DocumentSurface.Position(0, 4), editor.navigation().caret());
            editor.wrap(false);
            editor.handle(new Input(Key.END));
            assertTrue(editor.navigation().left() > 0);
        }
    }

    @Test
    void horizontalHitUsesOneDisplacementAndLeadingMarkerIsUnambiguous() {
        DocumentEditor editor = new DocumentEditor();
        assertFalse(editor.insert("\ufeffambiguous"));
        assertTrue(editor.insert("abcdefghij"));
        editor.numbers(false);
        editor.update(new Rect(0, 0, 6, 3));
        assertEquals(5, editor.navigation().left());
        assertTrue(editor.hit(0, 0));
        assertEquals(5, editor.navigation().caret().column());
        editor.select(0, 0, 0, 1);
        assertFalse(editor.insert("\ufeff"));
        assertEquals("abcdefghij", editor.text());
        editor.reset();
        assertTrue(editor.insert("\t"));
        editor.jump(0);
        try (Root root = new Root(Node.leaf("edit", editor), "edit", 1, 1, Theme.modernDark())) {
            Rect box = new Rect(0, 0, 2, 2);
            Frame frame = new Frame(new Screen.Profile(2, 2, false));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.ink(0, 0).reverse());
            assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.SELECT_ALL));
            assertEquals(TextClipboard.Result.UNCHANGED, root.clipboard().request(TextClipboard.Action.SELECT_ALL));
        }
    }

    @Test
    void historyAtCapacityPreservesBothStacksAcrossRejectionAndSave() {
        DocumentEditor editor = new DocumentEditor(new DocumentEditor.Limits(2, 2, 1, 2, 2, 2));
        ArrayList<DocumentEditor.Edit> events = new ArrayList<>();
        editor.observeEdits(events::add);
        assertFalse(editor.undo());
        assertFalse(editor.redo());
        assertTrue(events.isEmpty());
        editor.saved(editor.snapshot());
        assertEquals("saved", events.getLast().operation());
        assertEquals(events.getLast().before(), events.getLast().after());
        assertFalse(editor.insert("abc"));
        assertFalse(events.getLast().accepted());
        assertEquals(events.getLast().before(), events.getLast().after());
        assertFalse(editor.dirty());
        assertTrue(editor.insert("a"));
        assertTrue(editor.insert("b"));
        assertEquals(2, editor.state().retained());
        int count = events.size();
        assertFalse(editor.redo());
        assertFalse(editor.insert(""));
        assertEquals(count, events.size());
        assertTrue(editor.undo());
        assertEquals("a", editor.text());
        DocumentEditor.State both = editor.state();
        assertEquals(1, both.undo());
        assertEquals(1, both.redo());
        assertFalse(editor.insert("xx"));
        assertEquals(both, events.getLast().before());
        assertEquals(both, events.getLast().after());
        assertEquals(0, events.getLast().removed());
        assertEquals(0, events.getLast().inserted());
        editor.saved(editor.snapshot());
        assertFalse(editor.dirty());
        assertEquals(1, editor.state().undo());
        assertEquals(1, editor.state().redo());
        assertTrue(editor.undo());
        assertEquals(0, editor.state().undo());
        assertEquals(2, editor.state().redo());
        assertFalse(editor.undo());
        assertFalse(editor.insert("abc"));
        assertEquals(events.getLast().before(), events.getLast().after());
        assertTrue(editor.redo());
        assertEquals(1, editor.state().redo());
        assertFalse(editor.dirty());
        assertTrue(editor.redo());
        assertEquals("ab", editor.text());
        assertEquals(2, editor.state().retained());
        assertEquals(0, editor.state().redo());
        assertEquals("redo", events.getLast().operation());
        assertEquals(1, events.getLast().inserted());
        assertFalse(editor.insert("c"));
        assertEquals(events.getLast().before(), events.getLast().after());
        editor.saved(editor.snapshot());
        assertEquals(2, editor.state().undo());
        assertFalse(editor.dirty());
        assertTrue(editor.undo());
        assertTrue(editor.insert("c"));
        assertFalse(editor.redo());
        assertEquals("ac", editor.text());
        assertTrue(editor.undo());
        assertTrue(editor.undo());
        editor.saved(editor.snapshot());
        assertEquals(2, editor.state().redo());
        assertTrue(editor.insert("z"));
        assertEquals(0, editor.state().redo());
        editor.reset();
        assertEquals(0, editor.state().undo());
        assertTrue(editor.insert("x"));
        assertTrue(editor.undo());
        assertTrue(editor.load("b".getBytes(UTF_8)));
        assertEquals(0, editor.state().redo());
        assertTrue(editor.insert("a"));
        assertTrue(editor.undo());
        assertTrue(editor.load("b".getBytes(UTF_8)));
        assertEquals(0, editor.state().retained());
        editor.reset();
        assertTrue(editor.insert("c"));
        assertTrue(editor.insert("d"));
        assertTrue(editor.undo());
        editor.reset();
        assertEquals(0, editor.state().undo());
        assertEquals(0, editor.state().redo());
    }

    @Test
    void baselineEventsDistinguishRevertedContentFromSavedImage() {
        DocumentEditor editor = new DocumentEditor();
        ArrayList<DocumentEditor.Edit> events = new ArrayList<>();
        editor.observeEdits(events::add);
        editor.handle(new Input(Key.TEXT, "ab"));
        DocumentEditor.Edit first = events.getLast();
        assertEquals(Observation.Cause.KEYBOARD, first.cause());
        assertEquals(new DocumentSurface.Position(0, 0), first.start());
        assertEquals(2, first.inserted());
        assertEquals(0, first.removed());
        assertFalse(first.before().dirty());
        assertTrue(first.after().dirty());
        byte[] image = editor.snapshot();
        assertTrue(editor.undo());
        assertFalse(editor.dirty());
        editor.saved(image);
        DocumentEditor.Edit saved = events.getLast();
        assertEquals("saved", saved.operation());
        assertEquals(Observation.Cause.BINDING, saved.cause());
        assertFalse(saved.before().dirty());
        assertTrue(saved.after().dirty());
        assertEquals(saved.before().revision(), saved.after().revision());
        assertTrue(editor.redo());
        assertFalse(editor.dirty());
        assertTrue(editor.insert("c"));
        editor.reset();
        assertTrue(events.getLast().before().dirty());
        assertFalse(events.getLast().after().dirty());
        assertTrue(editor.load("ok".getBytes(UTF_8)));
        assertEquals("load", events.getLast().operation());
        assertFalse(events.getLast().before().dirty());
        assertFalse(events.getLast().after().dirty());
        editor.close();
        assertThrows(IllegalStateException.class, () -> editor.observeEdits(events::add));
        assertEquals(0, editor.state().retained());
        assertFalse(editor.dirty());
    }

    @Test
    void searchDispositionsSurroundCommittedNavigationWithoutText() {
        DocumentEditor editor = new DocumentEditor();
        editor.insert("abc xyz");
        editor.jump(0);
        ArrayList<DocumentSurface.Change> events = new ArrayList<>();
        editor.observe(events::add);
        assertFalse(editor.search("", false));
        assertFalse(editor.search("z".repeat(257), false));
        assertFalse(editor.search("missing", false));
        assertTrue(editor.search("xyz", false));
        assertEquals(List.of("rejected", "rejected", "started", "missing", "started", "changed", "match"),
                events.stream().map(DocumentSurface.Change::result).toList());
        assertEquals(events.get(2).before(), events.get(3).after());
        assertEquals(4, events.getLast().progress());
        assertEquals(4, events.get(5).after().anchor().column());
        assertEquals(7, events.get(5).after().caret().column());
        assertEquals(events.get(5).after(), events.getLast().before());
        assertFalse(events.toString().contains("xyz"));
        editor.close();
        assertFalse(editor.search("xyz", false));
        assertEquals(7, events.size());
    }

    @Test
    void reflowUsesLogicalMarginAndPreservesIndentationBoundariesAndLongWords() {
        try (DocumentEditor editor = new DocumentEditor()) {
            String text = "before\n\n  中 e\u0301  abcd\n  verylongword x\n\nafter\n";
            assertTrue(editor.load(text.getBytes(UTF_8)));
            editor.jump(3);
            editor.margin(7);
            editor.wrap(true);
            editor.update(new Rect(0, 0, 5, 3));
            ArrayList<DocumentEditor.Edit> edits = new ArrayList<>();
            editor.observeEdits(edits::add);
            assertTrue(editor.reflowParagraph());
            assertEquals("before\n\n  中 e\u0301\n  abcd\n  verylongword\n  x\n\nafter\n", editor.text());
            assertEquals(1, editor.state().undo());
            assertEquals("reflow", edits.getFirst().operation());
            assertTrue(edits.getFirst().accepted());
            assertEquals(2, edits.getFirst().start().row());
            assertFalse(edits.getFirst().before().dirty());
            assertTrue(edits.getFirst().after().dirty());
            assertFalse(editor.reflowParagraph());
            assertEquals(1, editor.state().undo());
            assertTrue(editor.undo());
            assertEquals(text, editor.text());
            assertFalse(editor.dirty());
            assertTrue(editor.redo());
            assertTrue(editor.dirty());
            editor.saved(editor.snapshot());
            assertFalse(editor.dirty());
        }
    }

    @Test
    void reflowUsesDocumentEndsAndPreservesAdjacentParagraphsAtEveryCaretPosition() {
        assertAll(() -> reflowAtDocumentBoundaries("one two three"),
                () -> reflowAtDocumentBoundaries("one\ntwo three"));
    }

    private static void reflowAtDocumentBoundaries(String paragraph) {
        String wrapped = "one two\nthree";
        for (String before : List.of("", "before  \n\n")) {
            for (String after : List.of("", "\n", "\n  \n\nafter  ")) {
                String original = before + paragraph + after;
                String expected = before + wrapped + after;
                int row = before.isEmpty() ? 0 : 2;
                for (int column : List.of(0, 5, paragraph.length())) {
                    try (DocumentEditor editor = new DocumentEditor()) {
                        assertTrue(editor.load(original.getBytes(UTF_8)));
                        editor.margin(7);
                        int newline = paragraph.indexOf('\n');
                        int caretRow = newline >= 0 && column > newline ? row + 1 : row;
                        int offset = caretRow == row ? column : column - newline - 1;
                        editor.select(caretRow, offset, caretRow, offset);
                        ArrayList<DocumentEditor.Edit> edits = new ArrayList<>();
                        editor.observeEdits(edits::add);
                        assertTrue(editor.reflowParagraph(), original);
                        assertArrayEquals(expected.getBytes(UTF_8), editor.snapshot());
                        assertEquals(1, edits.size());
                        assertEquals("reflow", edits.getFirst().operation());
                        assertEquals(row, edits.getFirst().start().row());
                        assertEquals(1, editor.state().undo());
                        assertTrue(editor.dirty());
                        assertTrue(editor.undo());
                        assertArrayEquals(original.getBytes(UTF_8), editor.snapshot());
                        assertFalse(editor.dirty());
                        assertTrue(editor.redo());
                        assertArrayEquals(expected.getBytes(UTF_8), editor.snapshot());
                        assertTrue(editor.dirty());
                        editor.saved(editor.snapshot());
                        assertTrue(editor.undo());
                        assertTrue(editor.dirty());
                        assertTrue(editor.redo());
                        assertFalse(editor.dirty());
                    }
                }
            }
        }
    }

    @Test
    void unsupportedParagraphAndCapacityRejectionPreserveSelectionAndHistory() {
        for (String text : List.of("one\n  two", "- item\n- item", "a\tb", "# title")) {
            try (DocumentEditor editor = new DocumentEditor()) {
                assertTrue(editor.load(text.getBytes(UTF_8)));
                editor.select(0, 0, 0, 1);
                DocumentEditor.State state = editor.state();
                DocumentSurface.State selection = editor.navigation();
                ArrayList<DocumentEditor.Edit> edits = new ArrayList<>();
                editor.observeEdits(edits::add);
                assertFalse(editor.reflowParagraph());
                assertEquals(state, editor.state());
                assertEquals(selection, editor.navigation());
                assertEquals("reflow", edits.getFirst().operation());
                assertFalse(edits.getFirst().accepted());
            }
        }
        for (DocumentEditor.Limits limits : List.of(new DocumentEditor.Limits(128, 128, 1, 128, 2, 128),
                new DocumentEditor.Limits(128, 128, 10, 128, 2, 10))) {
            try (DocumentEditor editor = new DocumentEditor(limits)) {
                assertTrue(editor.load("one two".getBytes(UTF_8)));
                editor.margin(3);
                DocumentEditor.State state = editor.state();
                assertFalse(editor.reflowParagraph());
                assertEquals(state, editor.state());
                assertEquals("one two", editor.text());
            }
        }
    }
}
