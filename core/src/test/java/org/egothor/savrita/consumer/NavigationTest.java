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
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NavigationTest {
    private static Frame paint(Root root, int width, int height) {
        Screen.Profile profile = new Screen.Profile(width, height, false, Palette.RGB);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, width, height));
        return frame;
    }

    private static Node page(String name) {
        return Node.leaf(name, Controls.input(name));
    }

    @Test
    void stackAndDividerReportActualSelectionAndClampedAllocation() {
        Node stack = Node.stack("pages", page("One"), page("Two"));
        Node pane = Node.splitPane("divider", true, stack, page("Other"));
        ArrayList<Observation.StackChange> changes = new ArrayList<Observation.StackChange>();
        ArrayList<Observation.DividerChange> moves = new ArrayList<Observation.DividerChange>();
        try (Root root = new Root(pane, "One", 1, 1, new Theme("split { separation: none }"))) {
            paint(root, 21, 3);
            try (Observation.Subscription _ = root.observeStack("pages", changes::add);
                 Observation.Subscription _ = root.observeDivider("divider", moves::add)) {
                root.select("pages", 1);
                root.select("pages", 1);
                root.visible("Two", false);
                paint(root, 21, 3);
                assertEquals(List.of("Two", "One"), changes.stream().map(e -> e.after().id()).toList());
                assertEquals("One", changes.getFirst().before().id());
                root.click(10, 0);
                root.handle(new Input(Key.DRAG, 13, 0));
                root.handle(new Input(Key.RELEASE, 13, 0));
                paint(root, 21, 3);
                root.handle(new Input(Key.RIGHT));
                paint(root, 21, 3);
                paint(root, 8, 3);
                paint(root, 8, 3);
                assertEquals(List.of(13, 14, 6), moves.stream().map(Observation.DividerChange::after).toList());
                assertEquals(List.of(Observation.Cause.POINTER, Observation.Cause.KEYBOARD, Observation.Cause.LAYOUT),
                        moves.stream().map(Observation.DividerChange::cause).toList());
                assertEquals(10, moves.getFirst().before());
                assertThrows(IllegalArgumentException.class, () -> root.observeStack("divider", changes::add));
                assertThrows(IllegalArgumentException.class, () -> root.observeDivider("pages", moves::add));
            }
            root.replace("pages", Node.stack("pages", page("New"), page("Next")));
            paint(root, 21, 3);
            assertEquals(2, changes.size());
            assertEquals(3, moves.size());
        }
    }

    @Test
    void tabsReportRealSelectionAvailabilityAndReplacementWithoutPaintEvents() {
        Node tabs = Node.tabs("tabs", page("One"), page("Two"), page("Three"));
        ArrayList<Observation.TabChange> changes = new ArrayList<Observation.TabChange>();
        try (Root root = new Root(tabs, "tabs", 1, 1, Theme.modernLight())) {
            root.glyphs(GlyphSet.MODERN);
            paint(root, 32, 5);
            root.observeTabs("tabs", changes::add);
            assertEquals("One", root.selectedTab("tabs").id());
            root.select("tabs", 0);
            assertTrue(changes.isEmpty());
            root.enabled("Two", false);
            root.handle(new Input(Key.RIGHT));
            Frame frame = paint(root, 32, 5);
            assertTrue(frame.row(0).contains("-[Two]"));
            assertTrue(frame.row(0).contains(">[Three]"));
            assertEquals(2, changes.size());
            Observation.TabSelection selected = assertInstanceOf(Observation.TabSelection.class, changes.getLast());
            assertEquals("One", selected.before().id());
            assertEquals("Three", selected.after().id());
            assertEquals(Observation.Cause.KEYBOARD, selected.cause());
            root.replace("Three", page("Three"));
            Observation.TabSelection replacement = assertInstanceOf(Observation.TabSelection.class, changes.getLast());
            assertNotEquals(replacement.before(), replacement.after());
            assertEquals(root.selectedTab("tabs"), replacement.after());
            root.visible("Three", false);
            paint(root, 32, 5);
            assertEquals("One", root.selectedTab("tabs").id());
            assertEquals(5, changes.size());
            root.enabled("Two", true);
            paint(root, 32, 5);
            root.handle(new Input(Key.CLICK, 9, 0));
            assertEquals("Two", root.selectedTab("tabs").id());
            assertEquals(Observation.Cause.POINTER, changes.getLast().cause());
            root.replace("tabs", Node.tabs("tabs", page("A"), page("B")));
            paint(root, 32, 5);
            assertEquals(7, changes.size());
        }
    }

    @Test
    void regionalTracksUseTheSameGeometryForCaptureClampingAndPainting() {
        for (boolean horizontal : List.of(false, true)) {
            Node pane = Node.scroll("pane", horizontal, Node.leaf("wide", Controls.label("content")).size(50, 50, 0));
            try (Root root = new Root(pane, "pane", 1, 1, Theme.modernDark())) {
                root.glyphs(GlyphSet.MODERN);
                ArrayList<Observation.ScrollChange> events = new ArrayList<Observation.ScrollChange>();
                root.observeScroll("pane", events::add);
                Frame frame = paint(root, 10, 10);
                assertEquals(1, events.size());
                assertEquals(new Observation.Viewport(50, 10, 0, 40), root.viewport("pane"));
                assertEquals(" ", frame.row(horizontal ? 9 : 0).substring(horizontal ? 0 : 9,
                        horizontal ? 1 : 10));
                assertEquals(horizontal ? "▸" : "▾", frame.row(9).substring(9));
                root.handle(new Input(Key.CLICK, horizontal ? 1 : 9, horizontal ? 9 : 1));
                root.handle(new Input(Key.DRAG, 9, 9));
                root.handle(new Input(Key.RELEASE, 9, 9));
                assertEquals(40, root.offset("pane"));
                assertEquals(List.of(ScrollBar.Kind.RANGE, ScrollBar.Kind.DRAG_STARTED, ScrollBar.Kind.RANGE,
                        ScrollBar.Kind.DRAG_FINISHED), events.stream().map(Observation.ScrollChange::kind).toList());
                root.scroll("pane", 100);
                assertEquals(4, events.size());
                paint(root, 10, 10);
                root.handle(new Input(Key.CLICK, horizontal ? 8 : 9, horizontal ? 9 : 8));
                assertEquals(ScrollBar.Kind.DRAG_STARTED, events.getLast().kind(), events.toString());
                paint(root, 11, 11);
                assertEquals(39, root.offset("pane"));
                assertEquals(ScrollBar.Kind.RANGE, events.get(5).kind());
                assertEquals(ScrollBar.Kind.DRAG_CANCELLED, events.getLast().kind());
                assertEquals(7, events.size());
                root.handle(new Input(Key.DRAG, 0, 0));
                assertEquals(39, root.offset("pane"));
                paint(root, 60, 60);
                assertEquals(0, root.offset("pane"));
                assertEquals(0, events.getLast().after().maximum());
            }
        }
    }

    @Test
    void plainModelReportsConfirmedMovementAndCapturedGestureOnly() {
        ScrollBar.Model model = new ScrollBar.Model() {
            private int position;

            @Override public ScrollBar.Range range() {
                return new ScrollBar.Range(100, 10, position);
            }

            @Override public void position(int offset) {
                position = Math.min(20, offset);
            }
        };
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.HORIZONTAL, model);
        ArrayList<ScrollBar.Change> changes = new ArrayList<ScrollBar.Change>();
        bar.observe(changes::add);
        bar.update(new Rect(0, 0, 10, 1));
        bar.handle(new Input(Key.END));
        bar.handle(new Input(Key.END));
        assertEquals(1, changes.size());
        assertEquals(20, changes.getFirst().after().position());
        assertTrue(bar.press(0, 2));
        bar.drag(0, 0);
        bar.releaseOutside();
        assertEquals(List.of(ScrollBar.Kind.RANGE, ScrollBar.Kind.DRAG_STARTED, ScrollBar.Kind.RANGE,
                ScrollBar.Kind.DRAG_FINISHED), changes.stream().map(ScrollBar.Change::kind).toList());
        bar.close();
        bar.handle(new Input(Key.END));
        assertEquals(4, changes.size());
    }

    @Test
    void sharedRangeUsesOneOwnerForBothBars() {
        Tree tree = new Tree(List.of(new Tree.Item("a", "A", List.of()), new Tree.Item("b", "B", List.of()),
                new Tree.Item("c", "C", List.of())));
        ScrollBar.ObservableModel model = tree.scrollModel();
        ScrollBar left = new ScrollBar(ScrollBar.Axis.VERTICAL, model);
        ScrollBar right = new ScrollBar(ScrollBar.Axis.VERTICAL, model);
        tree.update(new Rect(0, 0, 8, 1));
        ArrayList<ScrollBar.RangeChange> events = new ArrayList<ScrollBar.RangeChange>();
        model.observeRange(events::add);
        left.handle(new Input(Key.END));
        assertEquals(2, right.range().position());
        right.handle(new Input(Key.HOME));
        assertEquals(0, left.range().position());
        assertEquals(2, events.size());
    }
}
