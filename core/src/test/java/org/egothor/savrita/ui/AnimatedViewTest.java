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

import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnimatedViewTest {
    private static final Rect BOX = new Rect(0, 0, 20, 3);

    private static Frame paint(Root root) {
        root.update(BOX, Palette.RGB);
        Frame frame = new Frame(new Screen.Profile(20, 3, false, Palette.RGB));
        root.paint(frame, BOX);
        return frame;
    }

    /**
     * A custom animation also supports manual stepping before attachment.
     * The test exercises the animation without a running terminal session.
     */
    @Test
    void customAnimationRespectsManualPauseAndInactiveState() {
        AtomicBoolean busy = new AtomicBoolean(true);
        class Counter extends AnimatedView {
            int steps;

            Counter() {
                super(busy::get);
            }

            @Override protected void step(Invalidation changes) {
                steps++;
            }

            @Override public void paint(Canvas canvas) {
                canvas.text(0, Integer.toString(steps));
            }
        }
        Counter counter = new Counter();
        assertTrue(counter.active());
        counter.advance();
        counter.pause();
        counter.advance();
        assertEquals(1, counter.steps);
        counter.resume();
        busy.set(false);
        assertFalse(counter.active());
        counter.advance();
        assertEquals(1, counter.steps);
        counter.step(null);
        assertEquals(2, counter.steps);
    }

    /**
     * A removed animation may still be in the last projection until the next layout.
     * The scheduler must ignore a detached view even before the next layout.
     */
    @Test
    void replacementStopsPulsesBeforeTheNextLayout() {
        AtomicBoolean busy = new AtomicBoolean(true);
        Spinner spinner = new Spinner("Loading", busy::get, "Ready");
        Node tree = Node.rows("tree", Node.leaf("spin", spinner), Node.leaf("input", Controls.input("A")));
        try (Root root = new Root(tree, "input", 1, 1, new Theme(""))) {
            paint(root);
            root.animate(0, true);
            root.replace("spin", Node.leaf("spin", Controls.label("Finished")));
            busy.set(false);
            root.animate(1_000_000_000L, true);
            assertTrue(paint(root).row(0).contains("Finished"));
        }
    }

    /**
     * Activity can begin before the first frame or while a window covers the animation.
     * A later presentation must expose the current animation state.
     */
    @Test
    void newlyExposedAnimationSchedulesItsFirstDeadline() {
        AtomicBoolean busy = new AtomicBoolean(false);
        Spinner spinner = new Spinner("Loading", busy::get, "Ready");
        Node tree = Node.rows("tree", Node.leaf("spin", spinner), Node.leaf("input", Controls.input("A")));
        try (Root root = new Root(tree, "input", 1, 1, new Theme("split { separation: none }"))) {
            busy.set(true);
            assertTrue(paint(root).row(0).contains("Loading"));
            assertEquals(100_000_000L, root.nextWaitNanos(0));
            busy.set(false);
            root.animate(1, true);
            assertTrue(paint(root).row(0).contains("Ready"));
            Root.Window cover = root.open(Node.leaf("cover", Controls.input("Cover")), null, BOX, false);
            paint(root);
            busy.set(true);
            assertEquals(Long.MAX_VALUE, root.nextWaitNanos(10));
            cover.close();
            assertTrue(paint(root).row(0).contains("Loading"));
            assertEquals(100_000_000L, root.nextWaitNanos(10));
        }
    }

    /**
     * Identical deadlines stay aligned after late delivery, and inactive sets do not poll.
     * The test advances the shared clock without sleeping.
     */
    @Test
    void manyAnimationsShareDeadlinesWithoutEmptyTurns() {
        java.util.List<Spinner> spinners = new java.util.ArrayList<>();
        java.util.List<Node> rows = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger checks = new java.util.concurrent.atomic.AtomicInteger();
        for (int i = 0; i < 64; i++) {
            Spinner spinner = new Spinner("Loading", () -> {
                checks.incrementAndGet();
                return true;
            }, "Ready");
            spinner.intervalMillis(i < 32 ? 100 : 150);
            spinners.add(spinner);
            rows.add(Node.leaf("spin" + i, spinner).size(1, 1, 0));
        }
        rows.add(Node.leaf("input", Controls.input("A")));
        Rect box = new Rect(0, 0, 20, 65);
        try (Root root = new Root(Node.rows("tree", rows.toArray(Node[]::new)), "input", 1, 1,
                new Theme("split { separation: none }"))) {
            root.update(box, Palette.RGB);
            checks.set(0);
            assertEquals(100_000_000L, root.nextWaitNanos(0));
            root.animate(101_000_000L, false);
            assertEquals(32, checks.get());
            assertEquals(49_000_000L, root.nextWaitNanos(101_000_000L));
            root.animate(152_000_000L, false);
            assertEquals(64, checks.get());
            assertEquals(48_000_000L, root.nextWaitNanos(152_000_000L));
            root.animate(201_000_000L, false);
            assertEquals(99_000_000L, root.nextWaitNanos(201_000_000L));
            root.animate(302_000_000L, false);
            assertEquals(160, checks.get());
            assertEquals(98_000_000L, root.nextWaitNanos(302_000_000L));
            spinners.forEach(Spinner::pause);
            assertEquals(Long.MAX_VALUE, root.nextWaitNanos(302_000_000L));
            root.animate(1_000_000_000L, false);
            assertEquals(160, checks.get());
            spinners.forEach(Spinner::resume);
            Root.Window cover = root.open(Node.leaf("cover", Controls.input("Cover")), null, box, false);
            root.update(box, Palette.RGB);
            assertEquals(Long.MAX_VALUE, root.nextWaitNanos(1_000_000_000L));
            cover.close();
            root.update(box, Palette.RGB);
            assertEquals(100_000_000L, root.nextWaitNanos(1_000_000_000L));
        }
    }

    @Test
    void monochromeWaveMovesTheReverseVideoCellAndStopsWhenCovered() {
        WaveText wave = new WaveText("ABC", () -> true);
        Node tree = Node.rows("tree", Node.leaf("wave", wave).size(1, 1, 0), Node.leaf("input", Controls.input("A")));
        try (Root root = new Root(tree, "input", 1, 1, new Theme("split { separation: none }"))) {
            Screen.Profile profile = new Screen.Profile(20, 3, true, Palette.MONO);
            root.update(BOX, Palette.MONO);
            root.animate(0, true);
            Frame first = new Frame(profile);
            root.paint(first, BOX);
            assertTrue(first.ink(0, 0).reverse());
            assertFalse(first.ink(1, 0).reverse());
            root.animate(100_000_000L, false);
            root.update(BOX, Palette.MONO);
            Frame next = new Frame(profile);
            root.paint(next, BOX);
            assertEquals(first.row(0), next.row(0));
            assertFalse(next.ink(0, 0).reverse());
            assertTrue(next.ink(1, 0).reverse());
            root.open(Node.leaf("cover", Controls.input("Cover")), "cover", BOX, false);
            root.update(BOX, Palette.MONO);
            assertEquals(Long.MAX_VALUE, root.nextWaitNanos(100_000_000L));
        }
    }

    /**
     * Exercise scheduler deadlines without relying on wall-clock delays.
     * The test controls elapsed time explicitly to avoid timing-dependent assertions.
     */
    @Test
    void cadencePauseResumeAndActivityTransitionsAreLocal() {
        AtomicBoolean busy = new AtomicBoolean(true);
        Spinner spinner = new Spinner("Loading", busy::get, "Ready");
        WaveText wave = new WaveText("ABC", busy::get);
        spinner.intervalMillis(50);
        wave.intervalMillis(100);
        assertThrows(IllegalArgumentException.class, () -> spinner.intervalMillis(0));
        assertThrows(IllegalArgumentException.class, () -> spinner.intervalMillis(86_400_001));
        Node tree = Node.rows("tree", Node.leaf("spin", spinner).size(1, 1, 0),
                Node.leaf("wave", wave).size(1, 1, 0), Node.leaf("input", Controls.input("A")));
        try (Root root = new Root(tree, "input", 1, 1,
                new Theme("split { separation: none } .wavePeak { color: red }"))) {
            Frame start = paint(root);
            root.animate(0, true);
            assertEquals(50_000_000L, root.nextWaitNanos(0));
            root.animate(49_000_000L, true);
            assertEquals(1_000_000L, root.nextWaitNanos(49_000_000L));
            assertFalse(root.invalidated());
            root.animate(50_000_000L, true);
            Frame second = paint(root);
            assertTrue(second.row(0).startsWith("⠙"));
            assertEquals(start.ink(0, 1), second.ink(0, 1));
            spinner.pause();
            assertTrue(spinner.paused());
            root.animate(1_000_000_000L, true);
            Frame delayed = paint(root);
            assertEquals(second.row(0), delayed.row(0));
            assertEquals(start.ink(0, 1), delayed.ink(1, 1));
            wave.pause();
            assertEquals(Long.MAX_VALUE, root.nextWaitNanos(1_000_000_000L));
            spinner.resume();
            assertFalse(spinner.paused());
            root.animate(2_000_000_000L, true);
            assertFalse(root.invalidated());
            root.animate(2_050_000_000L, true);
            assertTrue(paint(root).row(0).startsWith("⠹"));
            busy.set(false);
            root.animate(2_051_000_000L, true);
            assertTrue(paint(root).row(0).startsWith("Ready"));
            root.animate(3_000_000_000L, true);
            assertFalse(root.invalidated());
        }
    }
}
