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

import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DatePicker;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.ScrollBar;
import org.egothor.savrita.ui.TextTable;
import org.egothor.savrita.ui.Toggle;
import org.egothor.savrita.ui.Tree;
import org.egothor.savrita.ui.TriStateChanges;
import org.egothor.savrita.ui.TriStateCheck;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;

class VisualGeometryTest {
    private static Root root(Node tree, String focus, Theme theme, GlyphSet glyphs) {
        Root root = new Root(tree, focus, 1, 1, theme);
        root.glyphs(glyphs);
        return root;
    }

    private static Frame paint(Root root, int width, int height) {
        Screen.Profile profile = new Screen.Profile(width, height, false, Palette.MONO, true);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, width, height));
        return frame;
    }

    private static Node line(String id, View view, int height) {
        return Node.leaf(id, view).size(height, height, 0);
    }

    @Test
    void captionSharesNoOptionCellsAndDoesNotShiftChoices() {
        for (GlyphSet glyphs : List.of(GlyphSet.LEGACY, GlyphSet.MODERN, GlyphSet.ASCII)) {
            for (Controls.Choice group : List.of(Controls.radio("Mode", List.of("Red", "Blue")),
                    Controls.list("Mode", List.of("Red", "Blue"), 2))) {
                try (Root root = root(Node.leaf("group", group), "group", Theme.modernDark(), glyphs)) {
                    Frame frame = paint(root, 24, 2);
                    assertTrue(frame.row(0).startsWith("Mode: "));
                    assertFalse(frame.row(1).contains("Mode"));
                    assertEquals(frame.row(0).indexOf("Red"), frame.row(1).indexOf("Blue"));
                    root.click(0, 1);
                    assertEquals(1, group.index());
                    assertTrue(group.selected().contains(1));
                }
            }
        }
    }

    @Test
    void calendarDistinguishesTodaySelectionAndCursorInMonochrome() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        DatePicker calendar = new DatePicker(day);
        calendar.today(day.plusDays(2));
        try (Root root = root(Node.leaf("day", calendar), "day", Theme.modernLight(), GlyphSet.ASCII)) {
            paint(root, 22, 8);
            root.handle(new Screen.Input(RIGHT));
            Frame frame = paint(root, 22, 8);
            assertTrue(frame.row(2).contains("> 1^ 2. 3"), frame.row(2));
            assertEquals(day, calendar.value());
            assertEquals(day.plusDays(1), calendar.highlight());
            root.handle(new Screen.Input(ENTER));
            assertEquals(day.plusDays(1), calendar.value());
        }
    }

    @Test
    void stationaryScrollBarRetainsGeometryWithoutThumbOrDirections() {
        ScrollBar.Model model = new ScrollBar.Model() {
            @Override
            public ScrollBar.Range range() {
                return new ScrollBar.Range(5, 5, 0);
            }

            @Override
            public void position(int offset) {
                fail("A fully visible range cannot move");
            }
        };
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.HORIZONTAL, model);
        Node panel = Node.rows("panel", line("bar", bar, 1), line("input", Controls.input("A"), 1));
        try (Root root = root(panel, "input", Theme.modernDark(), GlyphSet.ASCII)) {
            assertEquals(" ".repeat(12), paint(root, 12, 2).row(0));
            assertFalse(bar.focusable());
            assertFalse(bar.handle(new Screen.Input(RIGHT)));
        }
    }

    @Test
    void clippedTableTreeAndTabsExposeContinuationWithoutChangingSelection() {
        TextTable table = new TextTable(List.of("First", "Second"), List.of(List.of("1", "2")));
        table.widths(9, 9);
        try (Root root = root(Node.leaf("table", table), "table", Theme.modernDark(), GlyphSet.ASCII)) {
            assertTrue(paint(root, 9, 2).row(0).endsWith(">"));
            root.handle(new Screen.Input(RIGHT));
            assertTrue(paint(root, 9, 2).row(0).startsWith("<"));
            assertEquals(1, table.state().active().column());
        }
        Tree tree = new Tree(List.of(new Tree.Item("leaf", "Long caption", List.of())));
        try (Root root = root(Node.leaf("tree", tree), "tree", Theme.modernDark(), GlyphSet.ASCII)) {
            assertTrue(paint(root, 8, 1).row(0).endsWith(">"));
            assertEquals("leaf", tree.selected().id());
        }
        Node tabs = Node.tabs("tabs", Node.leaf("one", Controls.input("A")).tabCaption("First"),
                Node.leaf("two", Controls.input("B")).tabCaption("Second"));
        try (Root root = root(tabs, "tabs", Theme.modernDark(), GlyphSet.ASCII)) {
            assertTrue(paint(root, 10, 3).row(0).endsWith(">"));
            root.handle(new Screen.Input(RIGHT));
            assertTrue(paint(root, 10, 3).row(0).startsWith("<"));
            assertEquals("two", root.selectedTab("tabs").id());
        }
    }

    @Test
    void productionFramesShowFocusDisabledAndCommittedStatesAcrossProfiles() {
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            for (GlyphSet glyphs : List.of(GlyphSet.MODERN, GlyphSet.ASCII, GlyphSet.BASIC)) {
                Controls.Field field = Controls.input("Name");
                field.value("0123456789".repeat(4));
                Controls.Check disabled = Controls.checkbox("Unavailable", false);
                disabled.enabled(false);
                Node tree = Node.rows("form", line("field", field, 1), line("disabled", disabled, 1),
                        line("mixed", new TriStateCheck("Partial", TriStateChanges.State.MIXED), 1),
                        line("toggle", new Toggle("Enabled", true), 1),
                        line("radio", Controls.radio("Choice", List.of("Red", "Blue")), 2));
                boolean narrow = glyphs == GlyphSet.ASCII;
                Screen.Profile profile = new Screen.Profile(28, 6, narrow, narrow ? Palette.MONO : Palette.RGB, true);
                try (Automation ui = new Automation(profile, root(tree, "field", theme, glyphs))) {
                    String full = ui.screenshot();
                    String labels = full.replaceAll("<[^>]+>", "");
                    assertTrue(labels.contains("Unavailable"), labels);
                    assertTrue(labels.contains("Partial"), labels);
                    assertTrue(labels.contains("Blue"), labels);
                    assertTrue(full.contains(narrow || glyphs == GlyphSet.BASIC ? "&lt;" : "‹"));
                    ui.send(new Screen.Input(HOME));
                    ui.resize(12, 6);
                    String resized = ui.screenshot();
                    assertTrue(resized.contains(narrow || glyphs == GlyphSet.BASIC ? "&gt;" : "›"));
                    assertEquals("0123456789".repeat(4), field.value());
                }
            }
        }
    }
}
