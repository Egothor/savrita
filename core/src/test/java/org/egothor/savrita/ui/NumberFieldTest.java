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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.junit.jupiter.api.Test;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

class NumberFieldTest {
    private static final Rect BOX = new Rect(0, 0, 20, 3);
    private static final long MILLISECOND = 1_000_000L;

    private static Root root(Controls.NumberField number) {
        return new Root(Node.leaf("amount", number), "amount", 1, 1, Theme.modernDark());
    }

    private static Frame paint(Root root, int width, boolean ascii) {
        Screen.Profile profile = new Screen.Profile(width, BOX.height(), ascii, Palette.MONO);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, width, BOX.height()));
        return frame;
    }

    @Test
    void customStepsUseLongArithmeticAndKeepAssignmentExact() {
        Controls.NumberField number = Controls.spinner("Count", -100, 100, -3, 5);
        List<Observation.IntChange> events = new ArrayList<>();
        number.observeInt(events::add);
        number.handle(new Input(UP));
        assertEquals(2, number.value());
        number.handle(new Input(RIGHT));
        assertEquals(7, number.value());
        number.handle(new Input(DOWN));
        assertEquals(2, number.value());
        number.handle(new Input(LEFT));
        assertEquals(-3, number.value());
        number.handle(new Input(PAGE_UP));
        assertEquals(47, number.value());
        number.handle(new Input(PAGE_DOWN));
        assertEquals(-3, number.value());
        number.scroll(-1);
        assertEquals(2, number.value());
        number.scroll(1);
        assertEquals(-3, number.value());
        number.update(BOX);
        number.hit(0, 18);
        assertEquals(-8, number.value());
        number.hit(0, 19);
        assertEquals(-3, number.value());
        number.handle(new Input(HOME));
        assertEquals(-100, number.value());
        number.handle(new Input(END));
        assertEquals(100, number.value());
        number.handle(new Input(PAGE_UP));
        number.scroll(-1);
        assertFalse(number.press(0, 19));
        assertEquals(12, events.size());
        number.value(1);
        assertEquals(1, number.value());
        assertThrows(IllegalArgumentException.class, () -> number.value(101));
        assertThrows(IllegalArgumentException.class, () -> Controls.spinner("Count", 0, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> Controls.spinner("Count", 0, 1, 0, -1));
        Controls.NumberField extremes = Controls.spinner("Count", Integer.MIN_VALUE, Integer.MAX_VALUE,
                Integer.MIN_VALUE, Integer.MAX_VALUE);
        extremes.handle(new Input(PAGE_UP));
        assertEquals(Integer.MAX_VALUE, extremes.value());
        extremes.handle(new Input(PAGE_DOWN));
        assertEquals(Integer.MIN_VALUE, extremes.value());
    }

    @Test
    void fixedRangeCannotArmEitherStepButton() {
        Controls.NumberField number = Controls.spinner("Count", 2, 2, 2);
        number.update(BOX);
        assertFalse(number.press(0, 18));
        assertFalse(number.press(0, 19));
        assertEquals(2, number.value());
    }

    @Test
    void lostCaptureNeverRestartsARepeat() {
        for (Consumer<Root> stop : List.<Consumer<Root>>of(
                root -> root.handle(new Input(RELEASE, 0, 0)),
                root -> root.handle(new Input(RELEASE, 40, 4)),
                root -> root.handle(new Input(DRAG, 18, 0)),
                root -> root.handle(new Input(DRAG, 19, 1)),
                root -> root.handle(new Input(ESCAPE)),
                root -> root.enabled("amount", false),
                root -> root.visible("amount", false),
                root -> root.replace("amount", Node.leaf("amount", Controls.input("New"))),
                root -> root.open(Node.leaf("modal", Controls.input("New")), "modal", BOX, true),
                root -> paint(root, 18, true))) {
            Controls.NumberField number = Controls.spinner("Count", 0, 100, 0);
            try (Root root = root(number)) {
                paint(root, 20, true);
                root.handle(new Input(CLICK, 19, 0));
                root.animate(0, true);
                stop.accept(root);
                root.animate(400 * MILLISECOND, true);
                assertEquals(1, number.value());
                assertFalse(number.holding());
                assertEquals(Long.MAX_VALUE, root.nextWaitNanos(400 * MILLISECOND));
            }
        }
    }

    @Test
    void holdEndsAtTheBoundOrFiveSecondLimit() {
        for (int maximum : List.of(2, 100)) {
            Controls.NumberField number = Controls.spinner("Count", 0, maximum, 0);
            try (Root root = root(number)) {
                paint(root, 20, true);
                root.handle(new Input(CLICK, 19, 0));
                root.animate(0, true);
                root.animate(400 * MILLISECOND, false);
                assertEquals(maximum == 100, number.holding());
                root.animate(5000 * MILLISECOND, false);
                assertFalse(number.holding());
                assertEquals(2, number.value());
                assertEquals(Long.MAX_VALUE, root.nextWaitNanos(5000 * MILLISECOND));
            }
        }
    }

    @Test
    void flowUsesRangeWidthUnlessChildOverridesIt() {
        Controls.NumberField compact = Controls.spinner("N", -10, 8, 1);
        Controls.NumberField wider = Controls.spinner("N", -10, 8, 1);
        Node row = Node.flow("row", 0, 0, Node.leaf("compact", compact),
                Node.leaf("wider", wider).size(12, 12, 0));
        try (Root root = new Root(row, "compact", 1, 1, new Theme(""))) {
            Frame first = paint(root, 22, true);
            assertEquals(10, compact.preferredWidth());
            assertTrue(first.row(0).substring(0, 10).endsWith("  1 -+"));
            assertTrue(first.row(0).substring(10).endsWith("  1 -+"));
            compact.value(-10);
            assertTrue(paint(root, 22, true).row(0).substring(0, 10).endsWith("-10 .+"));
        }
    }

    @Test
    void narrowAllocationNeverActivatesAClippedButton() {
        Controls.NumberField number = Controls.spinner("Count", -100, 100, -12);
        try (Root root = root(number)) {
            paint(root, 1, true);
            root.click(0, 0);
            assertEquals(-12, number.value());
            assertTrue(paint(root, 2, true).row(0).endsWith("-+"));
            assertTrue(paint(root, 3, true).row(0).endsWith(" -+"));
            assertTrue(paint(root, 4, true).row(0).endsWith("< -+"));
            assertTrue(paint(root, 7, true).row(0).endsWith(" -12 -+"));
        }
    }

    @Test
    void automationPressShowsThePressedDirectionAndCloseStopsTheHold() {
        Controls.NumberField number = Controls.spinner("Count", -100, 10, 5, 3);
        Root root = root(number);
        Screen.Profile profile = new Screen.Profile(20, 3, true, Palette.MONO, true);
        try (Automation driver = new Automation(profile, root)) {
            assertTrue(driver.inspect(driver.selectCurrent("amount")).eligible());
            driver.send(new Input(WHEEL_UP, 0, 0));
            assertEquals(8, number.value());
            driver.send(new Input(CLICK, 18, 0));
            assertEquals(5, number.value());
            assertTrue(number.holding());
            Frame pressed = paint(root, 20, true);
            assertTrue(pressed.ink(18, 0).reverse());
            assertFalse(pressed.ink(19, 0).reverse());
            driver.send(new Input(RELEASE, 0, 0));
            assertFalse(number.holding());
            assertEquals(5, number.value());
            driver.send(new Input(CLICK, 18, 0));
            assertTrue(number.holding());
            assertEquals(2, number.value());
        }
        assertFalse(number.holding());
    }

    @Test
    void rangeWidthAndBoundMarkersDoNotMoveWithTheValue() {
        Controls.NumberField number = Controls.spinner("Count", -12, 100, -12);
        try (Root root = root(number)) {
            root.glyphs(GlyphSet.MODERN);
            assertTrue(paint(root, 20, true).row(0).endsWith("-12 .+"));
            number.value(9);
            assertTrue(paint(root, 20, true).row(0).endsWith("  9 -+"));
            number.value(100);
            assertTrue(paint(root, 20, true).row(0).endsWith("100 -."));
            assertTrue(paint(root, 20, false).row(0).endsWith("100 −◦"));
            root.enabled("amount", false);
            assertTrue(paint(root, 20, true).row(0).endsWith("100 .."));
        }
    }

    @Test
    void pressRepeatsOncePerDeadlineAndReleaseAddsNothing() {
        Controls.NumberField number = Controls.spinner("Count", -10, 100, -2);
        List<Observation.IntChange> events = new ArrayList<>();
        number.observeInt(events::add);
        try (Root root = root(number)) {
            paint(root, 20, true);
            root.handle(new Input(CLICK, 19, 0));
            root.animate(0, true);
            assertEquals(-1, number.value());
            assertEquals(400 * MILLISECOND, root.nextWaitNanos(0));
            root.animate(399 * MILLISECOND, false);
            assertEquals(-1, number.value());
            root.animate(400 * MILLISECOND, false);
            assertEquals(0, number.value());
            root.animate(499 * MILLISECOND, false);
            assertEquals(0, number.value());
            root.animate(500 * MILLISECOND, false);
            assertEquals(1, number.value());
            root.animate(1800 * MILLISECOND, false);
            assertEquals(2, number.value());
            assertEquals(100 * MILLISECOND, root.nextWaitNanos(1800 * MILLISECOND));
            root.handle(new Input(RELEASE, 19, 0));
            root.animate(2000 * MILLISECOND, false);
            assertEquals(2, number.value());
            assertEquals(Long.MAX_VALUE, root.nextWaitNanos(2000 * MILLISECOND));
            assertEquals(4, events.size());
            assertTrue(events.stream().allMatch(event -> event.cause() == Observation.Cause.POINTER));
        }
    }
}
