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
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Columns;
import org.egothor.savrita.ui.TextTable;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextTableTest {
    @Test void valuesCommitAndCancelIndependently() {
        TextTable grid = new TextTable(List.of("A"), List.of(List.of("One")));
        grid.handle(new Input(Key.ENTER));
        grid.handle(new Input(Key.TEXT, "2"));
        grid.handle(new Input(Key.ESCAPE));
        assertEquals("One", grid.firstValue());
        grid.handle(new Input(Key.ENTER));
        grid.handle(new Input(Key.TEXT, "3"));
        grid.handle(new Input(Key.ENTER));
        assertEquals("One3", grid.values().getFirst().getFirst());
        assertThrows(UnsupportedOperationException.class, () -> grid.values().getFirst().clear());
        assertThrows(IllegalArgumentException.class, () -> new TextTable(List.of("A"), List.of(List.of())));
    }

    @Test
    void widthsReadOnlyAndInsertionUseTheSameColumnGeometry() {
        TextTable grid = new TextTable(List.of("A", "B"), List.of(List.of("One", "Two")));
        grid.widths(6, 9);
        grid.readOnly(1, true);
        grid.update(new Rect(0, 0, 15, 3));
        assertTrue(grid.hit(1, 6));
        grid.handle(new Input(Key.ENTER));
        assertFalse(grid.handle(new Input(Key.TEXT, "3")));
        assertEquals("Two", grid.values().getFirst().get(1));
        grid.insert(0, List.of("New", "Row"));
        grid.readOnly(1, false);
        grid.handle(new Input(Key.ENTER));
        grid.handle(new Input(Key.TEXT, "3"));
        grid.handle(new Input(Key.ENTER));
        assertEquals("Two3", grid.values().getLast().get(1));
        assertEquals("New", grid.firstValue());
        assertThrows(IllegalArgumentException.class, () -> grid.widths(6));
        assertThrows(IllegalArgumentException.class, () -> grid.insert(1, List.of("Short")));
        grid.widths();
    }

    @Test
    void rangeTracksBothDirectionsAndSurvivesInsertion() {
        TextTable grid = new TextTable(List.of("A", "B"), List.of(List.of("1", "2"), List.of("3", "4")));
        grid.widths(5, 5);
        grid.update(new Rect(0, 0, 10, 4));
        assertTrue(grid.press(2, 6));
        grid.drag(1, 0);
        grid.release(1, 0);
        List<List<String>> selected = grid.values();
        assertEquals(selected, grid.selection());
        assertThrows(UnsupportedOperationException.class, () -> grid.selection().getFirst().clear());
        grid.insert(0, List.of("a", "b"));
        assertEquals(selected, grid.selection());
        grid.handle(new Input(Key.TEXT, " "));
        assertTrue(grid.selection().isEmpty());
        grid.handle(new Input(Key.TEXT, " "));
        grid.handle(new Input(Key.RIGHT));
        assertEquals(List.of(List.of("1", "2")), grid.selection());
        grid.handle(new Input(Key.ENTER));
        grid.handle(new Input(Key.TEXT, " "));
        grid.handle(new Input(Key.ENTER));
        assertEquals("2 ", grid.values().get(1).get(1));
        assertTrue(grid.selection().isEmpty());
    }

    @Test
    void stableCellIdentityAndBoundedSelectionSurviveInsertion() {
        TextTable grid = new TextTable(List.of("A", "B"), List.of(List.of("1", "2"), List.of("3", "4")));
        grid.widths(5, 5);
        grid.update(new Rect(0, 0, 10, 4));
        ArrayList<TextTable.Change> changes = new ArrayList<TextTable.Change>();
        grid.observe(changes::add);
        assertTrue(grid.press(2, 6));
        grid.drag(1, 0);
        grid.release(1, 0);
        assertEquals(List.of(TextTable.Kind.ACTIVE, TextTable.Kind.ACTIVE, TextTable.Kind.SELECTION),
                changes.stream().map(TextTable.Change::kind).toList());
        assertEquals(Observation.Cause.POINTER, changes.getLast().cause());
        TextTable.Selection previous = grid.state().selection();
        grid.insert(0, List.of("a", "b"));
        assertEquals(3, changes.get(3).inserted().rowId());
        TextTable.Selection current = grid.state().selection();
        assertEquals(previous.anchor().rowId(), current.anchor().rowId());
        assertEquals(previous.active().rowId(), current.active().rowId());
        assertEquals(previous.active().row() + 1, current.active().row());
        assertEquals(List.of(List.of("1", "2"), List.of("3", "4")), grid.selection());
    }

    @Test
    void editTransitionsAreDistinctFromNavigationAndNoOpAccessChanges() {
        TextTable grid = new TextTable(List.of("A"), List.of(List.of("One")));
        ArrayList<TextTable.Change> changes = new ArrayList<TextTable.Change>();
        grid.observe(changes::add);
        grid.handle(new Input(Key.UP));
        grid.handle(new Input(Key.ENTER));
        grid.handle(new Input(Key.TEXT, "2"));
        grid.readOnly(0, true);
        grid.readOnly(0, true);
        grid.handle(new Input(Key.ENTER));
        grid.readOnly(0, false);
        grid.handle(new Input(Key.ENTER));
        grid.handle(new Input(Key.ENTER));
        assertEquals(List.of(TextTable.Kind.EDIT_STARTED, TextTable.Kind.COLUMNS, TextTable.Kind.EDIT_CANCELLED,
                TextTable.Kind.COLUMNS, TextTable.Kind.EDIT_STARTED, TextTable.Kind.EDIT_COMMITTED),
                changes.stream().map(TextTable.Change::kind).toList());
        assertEquals("One", grid.firstValue());
        assertEquals(Observation.Cause.PROGRAMMATIC, changes.get(2).cause());
        assertEquals(Observation.Cause.KEYBOARD, changes.getLast().cause());
    }

    @Test
    void modernAlignmentAndSortMetadataAreExplicit() {
        TextTable grid = new TextTable(List.of("A", "B"), List.of(List.of("One", "12")));
        grid.widths(8, 8);
        Columns metadata = new Columns(2).right(1, true).sort(1, Columns.Direction.ASCENDING);
        ArrayList<TextTable.Change> changes = new ArrayList<TextTable.Change>();
        grid.observe(changes::add);
        grid.columns(metadata);
        grid.columns(metadata);
        assertEquals(1, changes.size());
        assertThrows(IllegalArgumentException.class, () -> grid.columns(new Columns(1)));
        try (Root root = new Root(Node.leaf("grid", grid), "grid", 1, 1, Theme.modernLight())) {
            root.glyphs(GlyphSet.MODERN);
            Screen.Profile profile = new Screen.Profile(16, 3, false, Palette.RGB);
            root.updateProfile(profile);
            Rect box = new Rect(0, 0, 16, 3);
            Frame frame = paint(root, box, profile);
            assertTrue(frame.row(0).startsWith(" A     │     B▴│"), frame.row(0));
            assertTrue(frame.row(1).startsWith("›One   │     12│"), frame.row(1));
            grid.handle(new Input(Key.ENTER));
            frame = paint(root, box, profile);
            assertTrue(frame.row(1).startsWith("› One "), frame.row(1));
            assertNotEquals(frame.ink(4, 1).reverse(), frame.ink(5, 1).reverse());
            root.glyphs(GlyphSet.LEGACY);
            frame = paint(root, box, profile);
            assertTrue(frame.row(0).startsWith(" A           B▲"));
        }
    }

    private static Frame paint(Root root, Rect box, Screen.Profile profile) {
        root.update(box, Palette.RGB);
        Frame frame = new Frame(profile);
        root.paint(frame, box);
        return frame;
    }

    @Test
    void summaryReadsOnlyTheUpperLeftCellOfTheMarkedRange() {
        TextTable grid = new TextTable(List.of("A"), List.of(List.of("one"), List.of("two")));
        assertNull(grid.firstSelected());
        grid.handle(new Input(Key.DOWN));
        grid.handle(new Input(Key.TEXT, " "));
        grid.handle(new Input(Key.UP));
        assertEquals("one", grid.firstSelected());
    }
}
