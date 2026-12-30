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

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.SyntaxHighlighter.Kind;
import org.egothor.savrita.ui.SyntaxHighlighter.Span;
import org.junit.jupiter.api.Test;

class DocumentHighlightTest {
    private static final String SOURCE = "int\t界e\u0301 42 // abcdefghijklmnopqrstuvwxyz";

    private Root root(DocumentSurface surface) {
        surface.numbers(false);
        return new Root(Node.leaf("text", surface), "text", 1, 1, Theme.modernDark());
    }

    private Frame paint(Root root, int width, Palette palette) {
        Rect box = new Rect(0, 0, width, 5);
        Screen.Profile profile = new Screen.Profile(width, 5, false, palette, true);
        root.updateProfile(profile);
        root.update(box, palette);
        Frame frame = new Frame(profile);
        root.paint(frame, box);
        return frame;
    }

    private void compare(Frame expected, Frame actual, boolean ink) {
        for (int y = 0; y < 5; y++) {
            assertEquals(expected.row(y), actual.row(y));
            for (int x = 0; x < expected.profile().columns(); x++) {
                assertEquals(expected.ink(x, y).reverse(), actual.ink(x, y).reverse());
                if (ink) {
                    assertEquals(expected.ink(x, y), actual.ink(x, y));
                }
            }
        }
    }

    @Test
    void wrapsClipsAndResizesWithoutMovingSourceOrCaret() {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.insert(SOURCE));
        DocumentViewer viewer = new DocumentViewer(SOURCE);
        List<String> lines = new ArrayList<>();
        SyntaxHighlighter custom = line -> {
            lines.add(line);
            return List.of(new Span(0, line.length(), Kind.KEYWORD));
        };
        try (Root first = root(editor); Root second = root(viewer)) {
            for (DocumentSurface surface : List.of(editor, viewer)) {
                surface.wrap(true);
                surface.jump(0);
            }
            Frame plain = paint(first, 10, Palette.RGB);
            DocumentSurface.State before = editor.navigation();
            editor.highlight(custom);
            viewer.highlight(custom);
            Frame styled = paint(first, 10, Palette.RGB);
            Frame readOnly = paint(second, 10, Palette.RGB);
            assertEquals(List.of(SOURCE, SOURCE), lines);
            compare(plain, styled, false);
            assertEquals(before, editor.navigation());
            assertFalse(viewer.writable());
            for (int y = 0; y < 4; y++) {
                assertEquals(styled.row(y), readOnly.row(y));
                for (int x = 0; x < 10; x++) {
                    assertEquals(styled.ink(x, y), readOnly.ink(x, y));
                }
            }
            assertEquals("int 界·e\u0301 42", styled.row(0));
            assertEquals(styled.ink(1, 0), styled.ink(3, 0));
            assertEquals(styled.ink(1, 0), styled.ink(4, 0));
            assertEquals(styled.ink(1, 0), styled.ink(6, 0));
            assertEquals(styled.ink(1, 0), styled.ink(0, 1));
            assertNotEquals(plain.ink(1, 0), styled.ink(1, 0));
            editor.highlight(SyntaxHighlighter.javaLines());
            Frame resized = paint(first, 13, Palette.RGB);
            assertEquals(resized.ink(0, 1), resized.ink(1, 2));
            assertNotEquals(resized.ink(0, 1), resized.ink(7, 0));
            assertNotEquals(resized.ink(1, 0), resized.ink(8, 0));
            editor.wrap(false);
            editor.select(0, 23, 0, 23);
            Frame clipped = paint(first, 10, Palette.RGB);
            assertTrue(editor.navigation().left() > 0);
            assertEquals(resized.ink(0, 1), clipped.ink(0, 0));
            editor.highlight(null);
            compare(paint(first, 10, Palette.RGB), clipped, false);
        }
    }

    @Test
    void invalidResultsLeaveTheWholeLinePlain() {
        DocumentViewer viewer = new DocumentViewer("a界e\u0301😀");
        try (Root root = root(viewer)) {
            Frame plain = paint(root, 12, Palette.RGB);
            Span valid = new Span(0, 2, Kind.NUMBER);
            List<SyntaxHighlighter> failures = List.of(
                    line -> null,
                    line -> Collections.singletonList(null),
                    line -> List.of(valid, new Span(1, 2, Kind.STRING)),
                    line -> List.of(valid, new Span(2, 7, Kind.STRING)),
                    line -> List.of(valid, new Span(2, 3, Kind.STRING)),
                    line -> List.of(new Span(3, 4, Kind.COMMENT)),
                    line -> List.of(new Span(4, 5, Kind.COMMENT)),
                    line -> Collections.nCopies(Integer.MAX_VALUE, valid),
                    line -> { throw new IllegalStateException("private"); });
            assertNotEquals(plain.ink(1, 0), paintValid(viewer, root, valid).ink(1, 0));
            for (SyntaxHighlighter failure : failures) {
                viewer.highlight(failure);
                compare(plain, paint(root, 12, Palette.RGB), true);
            }
        }
    }

    private Frame paintValid(DocumentViewer viewer, Root root, Span valid) {
        viewer.highlight(line -> List.of(valid));
        return paint(root, 12, Palette.RGB);
    }

    @Test
    void selectionFocusThemeAndFallbackPreserveState() {
        DocumentEditor editor = new DocumentEditor();
        editor.insert("int count = 42; // note");
        editor.jump(0);
        List<DocumentEditor.Edit> events = new ArrayList<>();
        editor.observeEdits(events::add);
        try (Root root = root(editor)) {
            paint(root, 30, Palette.RGB);
            assertTrue(editor.search("int", false));
            Frame plain = paint(root, 30, Palette.RGB);
            DocumentEditor.State state = editor.state();
            DocumentSurface.State navigation = editor.navigation();
            byte[] bytes = editor.snapshot();
            SyntaxHighlighter java = SyntaxHighlighter.javaLines();
            editor.highlight(java);
            Frame dark = paint(root, 30, Palette.RGB);
            assertEquals(plain.ink(0, 0), dark.ink(0, 0));
            assertEquals(plain.ink(3, 0), dark.ink(3, 0));
            assertTrue(dark.ink(3, 0).reverse());
            assertNotEquals(plain.ink(12, 0), dark.ink(12, 0));
            root.theme(Theme.modernLight());
            Frame light = paint(root, 30, Palette.RGB);
            assertNotEquals(dark.ink(12, 0), light.ink(12, 0));
            assertEquals(state, editor.state());
            assertEquals(navigation, editor.navigation());
            assertArrayEquals(bytes, editor.snapshot());
            assertTrue(events.isEmpty());
            root.enabled("text", false);
            Frame disabled = paint(root, 30, Palette.RGB);
            editor.highlight(null);
            compare(disabled, paint(root, 30, Palette.RGB), true);
            root.enabled("text", true);
            for (Palette palette : Palette.values()) {
                editor.highlight(null);
                Frame normal = paint(root, 30, palette);
                editor.highlight(java);
                Frame highlighted = paint(root, 30, palette);
                compare(normal, highlighted, palette == Palette.MONO || palette == Palette.UNKNOWN);
                if (palette == Palette.ANSI16 || palette == Palette.ANSI256) {
                    assertNotEquals(normal.ink(12, 0), highlighted.ink(12, 0));
                }
            }
        }
    }

    @Test
    void editingHistoryAndClipboardMatchPlainText() {
        assertEquals(edit(false), edit(true));
    }

    private List<Object> edit(boolean highlight) {
        DocumentEditor editor = new DocumentEditor();
        List<Object> snapshots = new ArrayList<>();
        if (highlight) {
            editor.highlight(SyntaxHighlighter.javaLines());
        }
        try (Root root = root(editor)) {
            assertTrue(editor.insert("int value = 42;\n\none two three four"));
            editor.margin(8);
            assertTrue(editor.reflowParagraph());
            snapshots.add(editor.text());
            assertTrue(editor.undo());
            assertTrue(editor.redo());
            editor.jump(0);
            assertTrue(editor.search("value", false));
            assertTrue(editor.replaceNext("value", "name"));
            paint(root, 14, Palette.RGB);
            editor.select(0, 0, 0, 3);
            assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.COPY));
            assertTrue(editor.handle(new Screen.Input(Screen.Key.DELETE)));
            snapshots.add(editor.text());
            assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.PASTE));
            assertTrue(editor.undo());
            assertTrue(editor.redo());
            paint(root, 14, Palette.RGB);
            snapshots.add(editor.text());
            snapshots.add(editor.state());
            snapshots.add(editor.navigation());
        }
        return snapshots;
    }

    @Test
    void viewerReadsOnlyResidentCompleteLinesAndSettledTicksStaySilent() {
        List<Long> reads = new ArrayList<>();
        List<String> calls = new ArrayList<>();
        DocumentViewer viewer = new DocumentViewer(1_000_000, index -> {
            reads.add(index);
            return index == 0 ? SOURCE : "int " + index;
        });
        viewer.wrap(true);
        Root root = root(viewer);
        try (Automation ui = new Automation(new Screen.Profile(12, 5, false, Palette.RGB), root)) {
            ui.screenshot();
            int initial = reads.size();
            DocumentViewer.State state = viewer.state();
            viewer.highlight(line -> {
                calls.add(line);
                return List.of();
            });
            ui.tick();
            assertEquals(List.of(SOURCE), calls);
            assertEquals(initial, reads.size());
            assertEquals(state, viewer.state());
            ui.tick();
            assertEquals(1, calls.size());
            System.out.printf("Indexed 1,000,000, 12x5: %d reads, 1 call, %d units, idle 0%n",
                    initial, SOURCE.length());
            viewer.jump(10);
            ui.tick();
            assertEquals(List.of(SOURCE, "int 7", "int 8", "int 9", "int 10"), calls);
            assertEquals(initial, reads.size());
        }
        DocumentViewer preview = new DocumentViewer("x".repeat(16_384));
        try (Root partial = root(preview)) {
            preview.highlight(line -> {
                calls.add(line);
                return List.of();
            });
            paint(partial, 12, Palette.RGB);
            assertEquals(5, calls.size());
        }
    }

    @Test
    void unfocusedViewerKeepsSyntaxWithoutCaret() {
        DocumentViewer viewer = new DocumentViewer("int x");
        viewer.numbers(false);
        viewer.highlight(SyntaxHighlighter.javaLines());
        Node content = Node.rows("body", Node.leaf("text", viewer), Node.leaf("other", Controls.input("Other")));
        try (Root root = new Root(content, "text", 1, 1, Theme.modernDark())) {
            Frame active = paint(root, 20, Palette.RGB);
            root.focus("other");
            Frame inactive = paint(root, 20, Palette.RGB);
            assertTrue(active.ink(0, 0).reverse());
            assertFalse(inactive.ink(0, 0).reverse());
            assertEquals(active.ink(1, 0).foreground(), inactive.ink(1, 0).foreground());
            assertNotEquals(inactive.ink(1, 0), inactive.ink(4, 0));
        }
    }

    @Test
    void oversizedClusterUsesTheSameReplacementInBothModes() {
        DocumentEditor editor = new DocumentEditor();
        String source = "e" + "\u0301".repeat(4096);
        assertTrue(editor.insert(source));
        editor.jump(0);
        try (Root root = root(editor)) {
            Frame plain = paint(root, 12, Palette.RGB);
            editor.highlight(line -> List.of(new Span(0, line.length(), Kind.STRING)));
            Frame styled = paint(root, 12, Palette.RGB);
            assertTrue(styled.row(0).startsWith("?"));
            compare(plain, styled, false);
            assertEquals(source, editor.text());
        }
    }

    @Test
    void fullLengthLineAndDenseSpansAreBounded() {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.insert("x".repeat(16_384)));
        editor.jump(0);
        editor.highlight(line -> {
            List<Span> spans = new ArrayList<>();
            for (int i = 0; i < line.length(); i++) {
                spans.add(new Span(i, i + 1, Kind.KEYWORD));
            }
            return spans;
        });
        try (Root root = root(editor)) {
            Frame styled = paint(root, 12, Palette.RGB);
            editor.highlight(null);
            Frame plain = paint(root, 12, Palette.RGB);
            compare(plain, styled, false);
            assertNotEquals(plain.ink(1, 0), styled.ink(1, 0));
        }
    }

    @Test
    void visibleWorkIsIndependentOfDocumentSize() {
        for (int count : List.of(20, 50_000)) {
            DocumentEditor editor = new DocumentEditor();
            assertTrue(editor.insert(SOURCE + "\n" + "int x;\n".repeat(count)));
            editor.jump(0);
            editor.wrap(true);
            List<String> calls = new ArrayList<>();
            SyntaxHighlighter java = SyntaxHighlighter.javaLines();
            SyntaxHighlighter counter = line -> {
                calls.add(line);
                return java.highlight(line);
            };
            try (Root root = root(editor)) {
                paint(root, 12, Palette.RGB);
                editor.highlight(counter);
                assertTrue(root.invalidated());
                measure(root, calls, count, "wrapped", 12, 1);
                editor.highlight(counter);
                assertFalse(root.invalidated());
                measure(root, calls, count, "repaint", 12, 1);
                editor.wrap(false);
                editor.select(0, 30, 0, 30);
                measure(root, calls, count, "clipped", 12, 4);
                editor.jump(10);
                measure(root, calls, count, "scroll", 12, 4);
                assertTrue(editor.insert("long "));
                measure(root, calls, count, "edit", 12, 4);
                measure(root, calls, count, "resize", 20, 4);
                root.theme(Theme.modernLight());
                measure(root, calls, count, "theme", 20, 4);
                editor.highlight(null);
                measure(root, calls, count, "off", 20, 0);
                editor.highlight(counter);
                measure(root, calls, count, "on", 20, 4);
            }
        }
    }

    private void measure(Root root, List<String> calls, int count, String step, int width, int expected) {
        paint(root, width, Palette.RGB);
        int units = calls.stream().mapToInt(String::length).sum();
        System.out.printf("%d + 1 lines, %dx5, %s: %d calls, %d units%n", count, width, step, calls.size(), units);
        assertEquals(expected, calls.size());
        calls.clear();
    }
}
