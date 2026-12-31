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
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.ScrollBar;
import org.egothor.savrita.ui.Tree;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TreeTest {
    @Test
    void expansionKeepsParentsVisibleAndPreservesNestedState() {
        Tree.Item leaf = new Tree.Item("leaf", "Leaf", List.of());
        Tree.Item branch = new Tree.Item("branch", "Branch", List.of(leaf));
        Tree.Item root = new Tree.Item("root", "Root", List.of(branch));
        Tree tree = new Tree(List.of(root));
        tree.update(new Rect(0, 0, 12, 2));
        assertTrue(tree.expand(true));
        assertTrue(tree.handle(new Input(Key.RIGHT)));
        assertEquals(branch, tree.selected());
        assertTrue(tree.hit(1, 2));
        assertEquals(3, tree.range().total());
        tree.handle(new Input(Key.END));
        assertEquals(leaf, tree.selected());
        assertEquals(1, tree.range().position());
        tree.handle(new Input(Key.LEFT));
        tree.handle(new Input(Key.HOME));
        assertTrue(tree.expand(false));
        assertTrue(tree.expand(true));
        assertEquals(3, tree.range().total());
        tree.position(1);
        assertEquals(1, tree.range().position());
        tree.update(new Rect(0, 0, 2, 2));
        assertFalse(tree.hit(0, 2));
        assertTrue(tree.hit(0, 0));
        assertEquals(2, tree.range().total());
        assertThrows(IllegalArgumentException.class, () -> new Tree(List.of(root, leaf)));
        assertThrows(IllegalArgumentException.class, () -> new Tree(List.of()));
    }

    @Test
    void expansionAndSharedRangeReportOnlyActualChanges() {
        Tree.Item leaf = new Tree.Item("leaf", "Leaf", List.of());
        Tree tree = new Tree(List.of(new Tree.Item("root", "Root", List.of(leaf))));
        tree.update(new Rect(0, 0, 12, 1));
        ArrayList<Tree.Change> changes = new ArrayList<>();
        ArrayList<ScrollBar.RangeChange> ranges = new ArrayList<>();
        tree.observe(changes::add);
        tree.scrollModel().observeRange(ranges::add);
        assertTrue(tree.expand(true));
        assertFalse(tree.expand(true));
        tree.handle(new Input(Key.DOWN));
        tree.position(1);
        assertEquals(List.of(Tree.Kind.EXPANDED, Tree.Kind.VIEWPORT, Tree.Kind.SELECTED, Tree.Kind.VIEWPORT),
                changes.stream().map(Tree.Change::kind).toList());
        assertEquals("root", changes.get(2).before().id());
        assertEquals("leaf", changes.get(2).after().id());
        assertEquals(Observation.Cause.KEYBOARD, changes.get(2).cause());
        assertEquals(2, ranges.size());
        assertEquals(tree.range(), ranges.getLast().after());
        assertEquals(1, ranges.getLast().after().position());
        tree.scrollModel().position(0);
        assertEquals("leaf", tree.selected().id());
        assertEquals(3, ranges.size());
    }

    @Test
    void connectorsUseKnownTopologyAndPaintingDoesNotEmitChanges() {
        Tree.Item leaf = new Tree.Item("leaf", "Leaf", List.of());
        Tree.Item branch = new Tree.Item("branch", "Branch", List.of(leaf));
        Tree.Item tail = new Tree.Item("tail", "Tail", List.of());
        Tree tree = new Tree(List.of(new Tree.Item("root", "Root", List.of(branch, tail))));
        tree.expand(true);
        tree.handle(new Input(Key.DOWN));
        tree.expand(true);
        ArrayList<Tree.Change> changes = new ArrayList<>();
        tree.observe(changes::add);
        try (Root root = new Root(Node.leaf("tree", tree), "tree", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.MODERN);
            Screen.Profile profile = new Screen.Profile(20, 5, false, Palette.RGB);
            root.updateProfile(profile);
            Rect box = new Rect(0, 0, 20, 5);
            Frame frame = paint(root, box, profile);
            assertTrue(frame.row(1).startsWith("├─▾›Branch"), frame.row(1));
            assertTrue(frame.row(2).startsWith("│ ╰─• Leaf"), frame.row(2));
            assertTrue(frame.row(3).startsWith("╰─• Tail"), frame.row(3));
            changes.clear();
            paint(root, box, profile);
            assertTrue(changes.isEmpty());
            root.glyphs(GlyphSet.LEGACY);
            frame = paint(root, box, profile);
            assertTrue(frame.row(1).startsWith("  - Branch"));
        }
        assertTrue(changes.isEmpty());
    }

    private static Frame paint(Root root, Rect box, Screen.Profile profile) {
        root.update(box, Palette.RGB);
        Frame frame = new Frame(profile);
        root.paint(frame, box);
        return frame;
    }

    @Test
    void initialStateReportsSelectedIdentityWithoutExpanding() {
        Tree tree = new Tree(List.of(new Tree.Item("report", "Report", List.of())));
        assertEquals("report", tree.state().id());
        assertFalse(tree.state().expanded());
    }
}
