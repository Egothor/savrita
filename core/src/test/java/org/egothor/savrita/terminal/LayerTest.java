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

package org.egothor.savrita.terminal;

import java.io.IOException;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

class LayerTest {
    private static final Rect BOX = new Rect(0, 0, 16, 5);
    private static final Theme THEME = new Theme("split { separation: none } .cover { background-color: #123456 }");

    private static final class Probe implements View {
        Invalidation changes;
        int updates;
        int paints;
        int hits;
        int closes;
        int rows;
        String value = "ab漢éf";

        @Override public void attach(Invalidation changes) {
            this.changes = changes;
        }

        @Override public void update(Rect box) {
            updates++;
        }

        @Override public void paint(Canvas canvas) {
            paints++;
            for (int row = 0; row < canvas.box().height(); row++) {
                if (canvas.visible(row, 0, canvas.box().width())) {
                    rows++;
                    canvas.text(row, value);
                }
            }
        }

        @Override public boolean hit(int row, int column) {
            hits++;
            return true;
        }

        @Override public void close() {
            closes++;
        }
    }

    private Frame paint(Root root) {
        root.update(BOX, Palette.RGB);
        Frame frame = new Frame(new Screen.Profile(16, 5, false, Palette.RGB));
        root.paint(frame, BOX);
        return frame;
    }

    @Test
    void hiddenUpdatesProduceNoPaintOrPhysicalRunsAndRevealLatestState() throws IOException {
        Probe base = new Probe();
        Probe middle = new Probe();
        Probe cover = new Probe();
        try (Headless screen = new Headless(16, 5);
             Root root = new Root(Node.leaf("base", base), "base", 1, 1, THEME)) {
            Renderer renderer = new Renderer(screen);
            Root.Window first = root.open(Node.leaf("middle", middle), null, BOX, false);
            Root.Window second = root.open(Node.leaf("cover", cover), null, BOX, false);
            renderer.present(paint(root));
            int runs = screen.runs.size();
            int builds = root.visibilityBuilds();
            base.value = "latest";
            middle.value = "updated";
            root.invalidate();
            renderer.present(paint(root));
            assertEquals(2, middle.updates);
            assertEquals(0, middle.paints);
            assertEquals(0, base.paints);
            assertEquals(0, first.exposed());
            assertEquals(80, second.exposed());
            assertEquals(5, root.intervals());
            assertEquals(builds, root.visibilityBuilds());
            assertEquals(runs, screen.runs.size());
            assertEquals(1, screen.flushes);
            second.place(new Rect(3, 0, 10, 4));
            assertTrue(paint(root).row(4).startsWith("updated"));
            assertEquals(40, first.exposed());
            assertEquals(40, second.exposed());
            second.close();
            first.close();
            assertTrue(paint(root).row(0).startsWith("latest"));
            assertEquals(1, cover.closes);
            assertEquals(1, middle.closes);
        }
        assertEquals(1, base.closes);
    }

    @Test
    void splitWideGlyphsAndRowWorkAreClippedAtBothEdges() {
        Probe base = new Probe();
        try (Root root = new Root(Node.leaf("base", base), "base", 1, 1, THEME)) {
            Probe cover = new Probe();
            cover.value = "X";
            Root.Window top = root.open(Node.leaf("cover", cover), null, new Rect(3, 0, 1, 1), false);
            Frame frame = paint(root);
            assertTrue(frame.row(0).startsWith("ab Xéf"));
            assertEquals(0x123456, frame.ink(3, 0).background());
            top.place(new Rect(2, 0, 1, 1));
            assertTrue(paint(root).row(0).startsWith("abX éf"));
            top.place(new Rect(0, 1, 16, 3));
            base.rows = 0;
            frame = paint(root);
            assertEquals(2, base.rows);
            assertEquals(80 + 12 + 3, frame.writes());
            assertTrue(frame.row(0).startsWith("ab漢·éf"));
        }
    }

    @Test
    void hitOrderKeyboardGeometryAndNestedModalBarriers() {
        Probe base = new Probe();
        Probe left = new Probe();
        Probe right = new Probe();
        try (Root root = new Root(Node.leaf("base", base), "base", 1, 1, THEME)) {
            Root.Window a = root.open(Node.leaf("a", left), null, new Rect(1, 1, 8, 3), false);
            Root.Window b = root.open(Node.leaf("b", right), null, new Rect(5, 1, 8, 3), false);
            paint(root);
            root.click(6, 2);
            assertEquals(1, right.hits);
            root.click(2, 2);
            paint(root);
            root.click(6, 2);
            assertEquals(2, left.hits);
            b.raise();
            paint(root);
            root.handle(new Screen.Input(MNEMONIC, "m"));
            root.handle(new Screen.Input(RIGHT));
            root.handle(new Screen.Input(ENTER));
            root.handle(new Screen.Input(MNEMONIC, "r"));
            root.handle(new Screen.Input(DOWN));
            root.handle(new Screen.Input(ENTER));
            assertEquals(new Rect(6, 1, 8, 4), b.bounds());
            root.message(new Rect(2, 0, 12, 3), "Notice", false);
            root.message(new Rect(4, 1, 10, 3), "Failure", true);
            paint(root);
            root.click(0, 0);
            assertEquals(0, base.hits);
            assertThrows(IllegalStateException.class, a::raise);
            assertThrows(IllegalStateException.class, b::close);
            root.handle(new Screen.Input(ESCAPE));
            assertEquals("ok", root.focused());
            root.handle(new Screen.Input(ENTER));
            assertEquals("b", root.focused());
            root.handle(new Screen.Input(MNEMONIC, "x"));
            assertFalse(b.open());
            assertEquals("a", root.focused());
        }
    }

    @Test
    void confirmDismissesBeforeActionAndCancelRestoresBase() {
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        try (Root root = new Root(Node.leaf("base", new Probe()), "base", 1, 1, THEME)) {
            Root.Window dialog = root.confirm(BOX, "Apply?", calls::incrementAndGet);
            paint(root);
            root.handle(new Screen.Input(RIGHT));
            root.handle(new Screen.Input(Screen.Key.TEXT, " "));
            assertFalse(dialog.open());
            assertEquals(0, calls.get());
            root.confirm(BOX, "Apply?", calls::incrementAndGet);
            paint(root);
            root.handle(new Screen.Input(RIGHT));
            root.handle(new Screen.Input(ENTER));
            assertEquals(1, calls.get());
            assertEquals("base", root.focused());
        }
    }

    @Test
    void coveredSiblingIsSkippedAndClippedWindowCanReturn() {
        Probe first = new Probe();
        Probe second = new Probe();
        Node tree = Node.rows("tree", Node.leaf("first", first).size(2, 2, 0), Node.leaf("second", second));
        try (Root root = new Root(tree, "first", 1, 1, THEME)) {
            Root.Window top = root.open(Node.leaf("cover", new Probe()), null, new Rect(0, 0, 16, 2), false);
            paint(root);
            assertEquals(0, first.paints);
            assertEquals(1, second.paints);
            top.place(new Rect(15, 4, 10, 4));
            paint(root);
            assertEquals(1, top.exposed());
            assertEquals(1, first.paints);
            top.place(new Rect(20, 6, 8, 2));
            paint(root);
            assertEquals(0, top.exposed());
            top.place(BOX);
            paint(root);
            assertEquals(80, top.exposed());
            top.close();
            top.close();
            assertThrows(IllegalStateException.class, top::raise);
        }
    }

    @Test
    void titleAndCornerCaptureMotionAndCloseOnlyTheHitWindow() {
        Theme theme = new Theme(".window { border-style: line }");
        try (Root root = new Root(Node.leaf("base", new Probe()), "base", 1, 1, theme)) {
            Root.Window top = root.open(Node.leaf("field", new Probe()).style("surface", "window"),
                    null, new Rect(0, 0, 13, 4), false).title("Notes")
                    .controls(Root.FrameControl.CLOSE, Root.FrameControl.MOVE, Root.FrameControl.RESIZE);
            assertTrue(paint(root).row(0).contains("Notes"));
            root.click(5, 0);
            root.handle(new Screen.Input(DRAG, 7, 1));
            root.handle(new Screen.Input(RELEASE, 7, 1));
            assertEquals(new Rect(2, 1, 13, 4), top.bounds());
            paint(root);
            root.click(14, 4);
            root.handle(new Screen.Input(DRAG, 15, 4));
            root.handle(new Screen.Input(RELEASE, 15, 4));
            assertEquals(14, top.bounds().width());
            paint(root);
            root.click(12, 1);
            root.handle(new Screen.Input(DRAG, 11, 1));
            root.handle(new Screen.Input(RELEASE, 11, 1));
            assertEquals(new Rect(2, 1, 13, 4), top.bounds());
            paint(root);
            root.click(3, 1);
            assertFalse(top.open());
            assertEquals("base", root.focused());
        }
    }

    /**
     * A scrolled-away leaf must never repaint its old screen coordinates.
     * The test compares the rendered output before and after the viewport changes.
     */
    @Test
    void scrolledAwayAnimationsCannotOverwriteTheNewViewport() throws IOException {
        org.egothor.savrita.ui.Spinner spinner = new org.egothor.savrita.ui.Spinner("Loading", () -> true, "Ready");
        org.egothor.savrita.ui.WaveText wave = new org.egothor.savrita.ui.WaveText("Moving", () -> true);
        Node tree = Node.scroll("list", false,
                Node.leaf("first", Controls.label("First")).size(5, 5, 0),
                Node.leaf("spinner", spinner).size(1, 1, 0),
                Node.leaf("wave", wave).size(1, 1, 0));
        try (Headless screen = new Headless(16, 5);
             Root root = new Root(tree, "list", 1, 1, THEME)) {
            Renderer renderer = new Renderer(screen);
            renderer.present(paint(root));
            root.scroll("list", 2);
            renderer.present(paint(root));
            root.scroll("list", 0);
            renderer.present(paint(root));
            int runs = screen.runs.size();
            spinner.advance();
            wave.advance();
            root.update(BOX, Palette.RGB);
            Frame frame = renderer.nextFrame(new Screen.Profile(16, 5, false, Palette.RGB));
            root.paint(frame, BOX);
            renderer.present(frame);
            assertEquals(runs, screen.runs.size());
            assertFalse(frame.row(3).contains("Loading"));
            assertFalse(frame.row(4).contains("Moving"));
            root.scroll("list", 2);
            assertTrue(paint(root).row(3).contains("Loading"));
        }
    }

    @Test
    void transparentLeafRestoresAncestorInkWhenTextShrinks() throws IOException {
        Probe probe = new Probe();
        Renderer renderer = new Renderer(new Headless(16, 5));
        Theme theme = new Theme("split { separation: none } .window { background-color: white; color: black }"
                + " .text { color: red; reverse: true }");
        Node tree = Node.rows("window", Node.rows("inner", Node.leaf("text", probe)));
        try (Root root = new Root(tree, "text", 1, 1, theme)) {
            renderer.present(paint(root));
            probe.value = "X";
            probe.changes.content();
            root.update(BOX, Palette.RGB);
            Frame local = renderer.nextFrame(new Screen.Profile(16, 5, false, Palette.RGB));
            root.paint(local, BOX);
            Frame full = paint(root);
            assertEquals(full.row(0), local.row(0));
            assertEquals(0xffffff, local.ink(3, 0).background());
            assertFalse(local.ink(3, 0).reverse());
            for (int x = 0; x < BOX.width(); x++) {
                assertEquals(full.ink(x, 0), local.ink(x, 0));
            }
        }
    }

    @Test
    void hiddenLocalDamageSkipsBothTheCoveredLeafAndTheCover() throws IOException {
        Probe base = new Probe();
        Probe cover = new Probe();
        try (Headless screen = new Headless(16, 5);
             Root root = new Root(Node.leaf("base", base), "base", 1, 1, THEME)) {
            Renderer renderer = new Renderer(screen);
            Root.Window top = root.open(Node.leaf("cover", cover), null, BOX, false);
            renderer.present(paint(root));
            int runs = screen.runs.size();
            base.value = "Newest";
            base.changes.content();
            root.update(BOX, Palette.RGB);
            Frame frame = renderer.nextFrame(new Screen.Profile(16, 5, false, Palette.RGB));
            root.paint(frame, BOX);
            renderer.present(frame);
            assertEquals(0, base.paints);
            assertEquals(1, cover.paints);
            assertEquals(runs, screen.runs.size());
            top.close();
            assertTrue(paint(root).row(0).startsWith("Newest"));
        }
    }

    @Test
    void localDamageLeavesNeighboringSuppliersAndPhysicalCellsUntouched() throws IOException {
        Probe left = new Probe();
        Probe right = new Probe();
        Node tree = Node.columns("tree", Node.leaf("left", left), Node.leaf("right", right));
        try (Headless screen = new Headless(16, 5);
             Root root = new Root(tree, "left", 1, 1, THEME)) {
            Renderer renderer = new Renderer(screen);
            renderer.present(paint(root));
            int runs = screen.runs.size();
            int builds = root.visibilityBuilds();
            left.value = "changed";
            root.invalidate("left", new Rect(0, 2, 8, 1));
            assertTrue(root.invalidated());
            root.update(BOX, Palette.RGB);
            Frame frame = renderer.nextFrame(new Screen.Profile(16, 5, false, Palette.RGB));
            root.paint(frame, BOX);
            assertEquals(1, right.paints);
            assertEquals(6, left.rows);
            assertTrue(frame.row(2).startsWith("changed"));
            assertTrue(frame.row(1).startsWith("ab漢"));
            renderer.present(frame);
            assertEquals(runs + 1, screen.runs.size());
            assertEquals(2, screen.runs.getLast().y());
            assertEquals(builds, root.visibilityBuilds());
            root.invalidate("left", new Rect(0, 9, 3, 1));
            assertFalse(root.invalidated());
            root.invalidate();
            renderer.present(paint(root));
            assertEquals(2, right.paints);
        }
    }

    @Test
    void boundedTreesAndIntervals() {
        try (Root root = new Root(Node.leaf("base", new Probe()), "base", 1, 1, THEME)) {
            for (int i = 0; i < 15; i++) {
                root.open(Node.leaf("same", new Probe()), null, new Rect(i, 0, 1, 5), false);
            }
            assertThrows(IllegalStateException.class, () -> root.show(Node.leaf("extra", new Probe())));
            paint(root);
            assertEquals(80, root.intervals());
            assertEquals(16, root.windows());
        }
    }

    @Test
    void shadowClipsAndPassesClicksThroughToTheUnderlyingWindow() {
        Probe base = new Probe();
        Rect box = new Rect(0, 0, 24, 10);
        Theme theme = new Theme(".window { border-style: line; shadow: true } .shadow { background-color: black }");
        try (Root root = new Root(Node.leaf("base", base), "base", 1, 1, theme)) {
            base.value = "0123456789abcdefghijk";
            Root.Window window = root.open(Node.leaf("cover", new Probe()).style("surface", "window"),
                    "cover", new Rect(2, 1, 12, 5), false);
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(24, 10, false, Palette.RGB));
            root.paint(frame, box);
            assertEquals(0, frame.ink(14, 3).background());
            assertEquals(0, frame.ink(5, 6).background());
            assertTrue(frame.row(3).contains("│efghijk"), frame.row(3));
            assertEquals('5', frame.row(6).charAt(5));
            assertEquals(60, window.exposed());
            root.click(14, 3);
            assertEquals(1, base.hits);
            window.place(new Rect(12, 5, 12, 5));
            root.update(box, Palette.RGB);
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertEquals(-1, frame.ink(14, 3).background());
            window.place(new Rect(2, 1, 11, 5));
            root.update(box, Palette.RGB);
            frame = new Frame(frame.profile());
            root.paint(frame, box);
            assertEquals(-1, frame.ink(13, 3).background());
        }
    }

    @Test
    void styledClearWritesOnlyExposedCells() {
        View background = canvas -> {
            canvas.clear(new Rect(2, 1, 10, 3), "cover", "");
        };
        try (Root root = new Root(Node.leaf("base", background), "base", 1, 1, THEME)) {
            Root.Window cover = root.open(Node.leaf("cover", canvas -> canvas.text(0, "MASK")),
                    null, new Rect(4, 1, 4, 3), false);
            Frame frame = paint(root);
            assertEquals(80 + 18 + 4, frame.writes());
            assertTrue(frame.row(1).contains("MASK"));
            cover.close();
            frame = paint(root);
            assertEquals(80 + 30, frame.writes());
            assertEquals(0x123456, frame.ink(4, 1).background());
        }
    }
}
