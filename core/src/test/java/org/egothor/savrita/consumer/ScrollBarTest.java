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
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.ScrollBar;
import org.egothor.savrita.ui.Tree;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScrollBarTest {
    private static Frame paint(Root root, Screen.Profile profile) {
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, profile.columns(), profile.rows()));
        return frame;
    }

    private static void checkTrack(Frame frame, boolean vertical) {
        int length = vertical ? frame.profile().rows() : frame.profile().columns();
        Palette palette = frame.profile().palette();
        GlyphSet glyphs = frame.glyphs();
        String thumb = glyphs.glyph(vertical ? GlyphSet.Role.THUMB_VERTICAL : GlyphSet.Role.THUMB_HORIZONTAL,
                frame.profile());
        String rail = glyphs.glyph(vertical ? GlyphSet.Role.TRACK_VERTICAL : GlyphSet.Role.TRACK_HORIZONTAL,
                frame.profile());
        int thumbIndex = -1;
        boolean foundRail = false;
        for (int i = 0; i < length; i++) {
            int x = vertical ? 0 : i;
            int y = vertical ? i : 0;
            Ink ink = frame.ink(x, y);
            assertEquals(frame.ink(0, 0).background(), ink.background());
            assertFalse(ink.reverse());
            assertEquals(0, ink.attributes() & 2);
            if (frame.row(y).startsWith(thumb, x)) {
                thumbIndex = i;
            }
            foundRail |= frame.row(y).startsWith(rail, x);
        }
        assertTrue(thumbIndex >= 0 && foundRail);
        if (palette == Palette.RGB) {
            assertNotEquals(frame.ink(0, 0).foreground(),
                    frame.ink(vertical ? 0 : thumbIndex, vertical ? thumbIndex : 0).foreground());
        }
    }

    @Test
    void bothAxesKeepTheTrackFillThroughFocusMotionResizeAndOverlap() {
        for (ScrollBar.Axis axis : ScrollBar.Axis.values()) {
            boolean vertical = axis == ScrollBar.Axis.VERTICAL;
            ScrollBar.Model model = new ScrollBar.Model() {
                private int offset;

                @Override
                public ScrollBar.Range range() {
                    return new ScrollBar.Range(100, 25, offset);
                }

                @Override
                public void position(int position) {
                    offset = position;
                }
            };
            ScrollBar bar = new ScrollBar(axis, model);
            Node track = Node.leaf("bar", bar).size(1, 1, 0);
            Node other = Node.leaf("other", Controls.input("Name"));
            Node panel = vertical ? Node.columns("panel", track, other) : Node.rows("panel", track, other);
            try (Root root = new Root(panel, "other", 1, 1, Theme.modernDark())) {
                root.glyphs(GlyphSet.MODERN);
                for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
                    root.theme(theme);
                    for (Palette palette : Palette.values()) {
                        for (boolean ascii : List.of(false, true)) {
                            Screen.Profile profile = new Screen.Profile(24, 12, ascii, palette, true);
                            root.focus("other");
                            model.position(0);
                            Frame initial = paint(root, profile);
                            checkTrack(initial, vertical);
                            root.focus("bar");
                            checkTrack(paint(root, profile), vertical);
                            root.handle(new Screen.Input(Screen.Key.END));
                            assertEquals(75, model.range().position());
                            Frame moved = paint(root, profile);
                            checkTrack(moved, vertical);
                            assertEquals(initial.ink(0, 0).background(), moved.ink(0, 0).background());
                            root.handle(new Screen.Input(Screen.Key.HOME));
                            root.handle(new Screen.Input(Screen.Key.CLICK, vertical ? 0 : 1, vertical ? 1 : 0));
                            root.handle(new Screen.Input(Screen.Key.DRAG, vertical ? 0 : 9, vertical ? 9 : 0));
                            assertTrue(model.range().position() > 0);
                            Frame dragged = paint(root, profile);
                            checkTrack(dragged, vertical);
                            assertEquals(initial.ink(0, 0).background(), dragged.ink(0, 0).background());
                            root.handle(new Screen.Input(Screen.Key.RELEASE, vertical ? 0 : 9, vertical ? 9 : 0));
                            root.focus("other");
                            model.position(0);
                            checkTrack(paint(root, new Screen.Profile(32, 16, ascii, palette, true)), vertical);
                        }
                    }
                }
                Screen.Profile profile = new Screen.Profile(24, 12, false, Palette.RGB, true);
                Frame before = paint(root, profile);
                Root.Window window = root.open(Node.leaf("cover", Controls.input("Cover")), "cover",
                        new Rect(vertical ? 0 : 4, vertical ? 4 : 0, 15, 5), false).title("Cover");
                Frame covered = paint(root, profile);
                assertEquals(before.ink(0, 0), covered.ink(0, 0));
                assertNotEquals(before.ink(vertical ? 0 : 4, vertical ? 4 : 0),
                        covered.ink(vertical ? 0 : 4, vertical ? 4 : 0));
                window.close();
                checkTrack(paint(root, profile), vertical);
            }
        }
    }

    @Test
    void linkedBarsShareClampsAndModelNotifications() {
        Tree tree = new Tree(List.of(new Tree.Item("a", "A", List.of()), new Tree.Item("b", "B", List.of())));
        ScrollBar.ObservableModel model = tree.scrollModel();
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.VERTICAL, model);
        ArrayList<ScrollBar.RangeChange> ranges = new ArrayList<>();
        ArrayList<ScrollBar.Change> moves = new ArrayList<>();
        model.observeRange(ranges::add);
        bar.observe(moves::add);
        bar.presentation(ScrollBar.Style.BLOCK, true);
        tree.update(new Rect(0, 0, 8, 1));
        bar.update(new Rect(0, 0, 1, 2));
        model.position(1);
        assertEquals(1, model.range().maximum());
        assertEquals(1, bar.range().position());
        assertFalse(bar.handle(new Screen.Input(Screen.Key.END)));
        assertTrue(bar.press(1, 0));
        bar.blur();
        tree.update(new Rect(0, 0, 8, 2));
        assertEquals(0, bar.range().position());
        assertEquals(3, ranges.size());
        assertEquals(List.of(ScrollBar.Kind.DRAG_STARTED, ScrollBar.Kind.DRAG_CANCELLED),
                moves.stream().map(ScrollBar.Change::kind).toList());
        assertThrows(IllegalArgumentException.class, () -> new ScrollBar.Range(2, 0, 1));
    }
}
