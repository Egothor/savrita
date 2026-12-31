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
import org.egothor.savrita.render.Palette;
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

class DocumentSurfaceTest {
    @Test
    void bothSurfacesReportLogicalTransitionsAndRetireListeners() {
        DocumentEditor editor = new DocumentEditor();
        editor.insert("one\ntwo");
        for (DocumentSurface surface : List.of(editor, new DocumentViewer("one\ntwo"))) {
            ArrayList<DocumentSurface.Change> changes = new ArrayList<>();
            surface.observe(changes::add);
            assertTrue(changes.isEmpty());
            surface.update(new Rect(0, 0, 12, 4));
            assertEquals(Observation.Cause.LAYOUT, changes.getFirst().cause());
            assertEquals(1, surface.navigation().last());
            surface.wrap(true);
            surface.numbers(false);
            surface.jump(0);
            surface.extend(true);
            surface.handle(new Input(Key.RIGHT));
            assertEquals("o", surface.selected());
            assertEquals(Observation.Cause.KEYBOARD, changes.getLast().cause());
            surface.select(0, 0, 0, 0);
            assertTrue(surface.search("two", false));
            assertEquals("two", surface.selected());
            assertEquals(new DocumentSurface.Position(1, 0), surface.navigation().anchor());
            assertEquals(new DocumentSurface.Position(1, 3), surface.navigation().caret());
            int count = changes.size();
            surface.update(new Rect(0, 0, 12, 4));
            assertEquals(count, changes.size());
            surface.close();
            assertThrows(IllegalStateException.class, () -> surface.observe(changes::add));
            surface.wrap(false);
            assertEquals(count, changes.size());
        }
    }

    @Test
    void userQuitCanDeferNormalExitAndWindowDismissal() {
        DocumentEditor editor = new DocumentEditor();
        try (Root root = new Root(Node.leaf("text", editor), "text", 1, 1, Theme.modernDark())) {
            assertSame(root.clipboard(), root.clipboard());
            Root.Window window = root.open(Node.leaf("log", new DocumentViewer("message")), "log",
                    new Rect(1, 1, 20, 6), false);
            ArrayList<String> requests = new ArrayList<>();
            window.onDismiss(() -> requests.add("close"));
            root.onQuit(() -> requests.add("exit"));
            root.handle(new Input(Key.ESCAPE));
            assertTrue(window.open());
            assertTrue(root.requestUserQuit());
            assertFalse(root.exitRequested());
            assertEquals(List.of("close", "exit"), requests);
            window.close();
            root.requestExit();
            assertTrue(root.exitRequested());
        }
    }

    @Test
    void selectionAndLayoutSnapshotsIdentifyTheAttachedDocument() {
        DocumentViewer viewer = new DocumentViewer("abc\ndef");
        ArrayList<DocumentSurface.Change> changes = new ArrayList<>();
        viewer.observe(changes::add);
        ArrayList<Observation.NodeChange> nodes = new ArrayList<>();
        ArrayList<Observation.FocusChange> focus = new ArrayList<>();
        try (Root root = new Root(Node.rows("body", Node.leaf("log", viewer),
                Node.leaf("other", Controls.input("Other"))), "log", 1, 1, Theme.modernDark())) {
            root.observeNodes(nodes::add);
            root.observeFocus(focus::add);
            Rect box = new Rect(0, 0, 20, 8);
            root.update(box, Palette.RGB);
            Observation.Target target = root.focusTarget();
            assertEquals(target, changes.getLast().target());
            assertEquals(Observation.Cause.LAYOUT, changes.getLast().cause());
            viewer.numbers(false);
            assertTrue(changes.getLast().before().numbers());
            assertFalse(changes.getLast().after().numbers());
            viewer.extend(true);
            assertEquals("extend", changes.getLast().result());
            assertEquals(changes.getLast().before(), changes.getLast().after());
            viewer.extend(false);
            assertEquals("fixed", changes.getLast().result());
            viewer.press(0, 0);
            viewer.drag(0, 1);
            assertEquals(Observation.Cause.POINTER, changes.getLast().cause());
            assertEquals(1, changes.getLast().after().caret().column());
            viewer.release(0, 2);
            assertEquals(1, changes.getLast().before().caret().column());
            assertEquals(2, changes.getLast().after().caret().column());
            viewer.extend(true);
            assertEquals("extend", changes.getLast().result());
            viewer.wrap(true);
            assertTrue(changes.getLast().after().wrap());
            assertEquals(2, changes.getLast().after().caret().column());
            viewer.update(new Rect(0, 0, 9, 3));
            assertEquals(9, changes.getLast().after().width());
            assertEquals(Observation.Cause.LAYOUT, changes.getLast().cause());
            viewer.select(0, 0, 0, 0);
            assertEquals(changes.getLast().after().anchor(), changes.getLast().after().caret());
            int count = changes.size();
            viewer.select(0, 0, 0, 0);
            assertEquals(count, changes.size());
            root.enabled("log", false);
            root.update(box, Palette.RGB);
            assertTrue(nodes.stream().anyMatch(e -> e.target().equals(target) && !e.current().enabled()));
            assertTrue(focus.stream().anyMatch(e -> target.equals(e.previous()) && !target.equals(e.current())));
            root.visible("log", false);
            root.update(box, Palette.RGB);
            assertTrue(nodes.stream().anyMatch(e -> e.target().equals(target) && !e.current().visible()));
            root.remove("log");
            count = changes.size();
            viewer.refresh();
            assertEquals(count, changes.size());
            assertEquals(DocumentViewer.Read.CLOSED, viewer.state().read());
        }
    }

    @Test
    void replacingPageClearsSelectionBeforeReadCompletion() {
        try (DocumentViewer viewer = new DocumentViewer(100, i -> "line " + i)) {
            viewer.select(0, 0, 0, 2);
            ArrayList<DocumentSurface.Change> changes = new ArrayList<>();
            viewer.observe(changes::add);
            viewer.jump(80);
            assertEquals(List.of("PENDING", "changed", "READY"),
                    changes.stream().map(DocumentSurface.Change::result).toList());
            DocumentSurface.Change move = changes.get(1);
            assertEquals(2, move.before().caret().column());
            assertEquals(new DocumentSurface.Position(80, 0), move.after().anchor());
            assertEquals(move.after().anchor(), move.after().caret());
            assertEquals(move.after(), changes.getLast().before());
        }
    }

    @Test
    void rulerAndGutterUseSharedCellOriginAndConfigDoesNotEditBytes() {
        String text = "A\tB\t中\tD\n" + "next\n".repeat(10);
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.load(text.getBytes(StandardCharsets.UTF_8)));
        for (DocumentSurface surface : List.of(editor, new DocumentViewer(text))) {
            Rect box = new Rect(0, 0, 40, 6);
            Screen.Profile profile = new Screen.Profile(40, 6, false);
            ArrayList<DocumentSurface.PresentationChange> events = new ArrayList<>();
            try (Root root = new Root(Node.leaf("text", surface), "text", 1, 1, Theme.modernDark())) {
                root.updateProfile(profile);
                root.update(box, profile.palette());
                surface.observePresentation(events::add);
                assertTrue(events.isEmpty());
                ArrayList<DocumentSurface.TabStop> stops = new ArrayList<>(List.of(
                        new DocumentSurface.TabStop(5, DocumentSurface.Alignment.LEFT),
                        new DocumentSurface.TabStop(11, DocumentSurface.Alignment.CENTER),
                        new DocumentSurface.TabStop(15, DocumentSurface.Alignment.RIGHT)));
                DocumentSurface.Presentation settings = new DocumentSurface.Presentation(20, true, stops, true);
                surface.presentation(settings);
                stops.clear();
                assertEquals(3, surface.presentation().stops().size());
                assertEquals(1, events.size());
                assertEquals(Observation.Cause.PROGRAMMATIC, events.getFirst().cause());
                assertFalse(events.getFirst().before().ruler());
                assertTrue(events.getFirst().after().ruler());
                surface.presentation(settings);
                assertEquals(1, events.size());
                Frame frame = new Frame(profile);
                root.paint(frame, box);
                assertEquals(3, surface.display().gutter());
                assertEquals('L', frame.row(0).charAt(7));
                assertEquals('C', frame.row(0).charAt(13));
                assertEquals('R', frame.row(0).charAt(17));
                assertEquals('|', frame.row(0).charAt(22));
                assertTrue(frame.row(1).startsWith(" 1 A   B    中"));
                assertTrue(frame.row(2).startsWith(" 2 next"));
                assertEquals(3, frame.row(1).indexOf("A"));
                assertFalse(surface.hit(0, 5));
                assertTrue(surface.hit(1, 12));
                assertEquals(10, surface.display().cell());
                assertEquals(4, surface.navigation().caret().column());
                assertEquals(Observation.Cause.POINTER, events.getLast().cause());
                assertTrue(surface.statusText().startsWith("1:10 "));
                assertTrue(surface.statusText().contains("UTF-8"));
                surface.statusFields(List.of(DocumentSurface.StatusField.POSITION));
                assertEquals("1:10", surface.statusText());
                assertThrows(IllegalArgumentException.class, () -> surface.statusFields(List.of()));
                assertThrows(IllegalArgumentException.class, () -> surface.statusFields(List.of(
                        DocumentSurface.StatusField.MODE, DocumentSurface.StatusField.MODE)));
                if (surface instanceof DocumentEditor document) {
                    assertFalse(document.dirty());
                    assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), document.snapshot());
                }
                surface.update(new Rect(0, 0, 3, 2));
                assertFalse(surface.display().ruler());
                assertEquals(0, surface.display().gutter());
                assertEquals(Observation.Cause.LAYOUT, events.getLast().cause());
                surface.statusLine(false);
                assertTrue(surface.display().ruler());
                assertFalse(surface.display().status());
                assertThrows(IllegalArgumentException.class, () -> surface.margin(0));
                assertThrows(IllegalArgumentException.class, () -> surface.tabStops(List.of(
                        settings.stops().getFirst(), settings.stops().getFirst())));
                assertEquals(20, surface.presentation().margin());
            }
        }
    }

    @Test
    void oversizedSelectedTabRetainsItsSelectionInANarrowViewport() {
        Rect box = new Rect(0, 0, 8, 4);
        Screen.Profile profile = new Screen.Profile(8, 4, false);
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.load("\tX\nnext".getBytes(StandardCharsets.UTF_8)));
        try (Root root = new Root(Node.leaf("text", editor), "text", 1, 1, Theme.modernDark())) {
            editor.tabStops(List.of(new DocumentSurface.TabStop(20, DocumentSurface.Alignment.LEFT)));
            editor.wrap(true);
            root.updateProfile(profile);
            root.update(box, profile.palette());
            Frame plain = new Frame(profile);
            root.paint(plain, box);
            editor.select(0, 0, 1, 0);
            root.update(box, profile.palette());
            Frame selected = new Frame(profile);
            root.paint(selected, box);
            int x = editor.display().gutter();
            assertNotEquals(plain.ink(x, 0), selected.ink(x, 0));
        }
    }

    @Test
    void tabsResolveOverlapAndHorizontalScrollWithoutChangingLogicalOffsets() {
        try (DocumentViewer viewer = new DocumentViewer("abc\tlongword\tend")) {
            viewer.tabStops(List.of(new DocumentSurface.TabStop(5, DocumentSurface.Alignment.RIGHT)));
            viewer.update(new Rect(0, 0, 8, 4));
            viewer.select(0, 4, 0, 4);
            assertEquals(5, viewer.display().cell());
            viewer.handle(new Input(Key.END));
            assertTrue(viewer.display().left() > 0);
            viewer.ruler(true);
            viewer.margin(viewer.display().left() + 2);
            assertEquals(viewer.display().left() + 2, viewer.presentation().margin());
            viewer.tabStops(List.of());
            viewer.select(0, 4, 0, 4);
            assertEquals(5, viewer.display().cell());
        }
    }
}
