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

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.DatePicker;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DatePickerTest {
    @Test void valueInvalidatesAnAttachedRootWithoutKeyboardInput() {
        DatePicker date = new DatePicker(LocalDate.of(2026, 12, 27));
        Rect box = new Rect(0, 0, 24, 8);
        try (Root root = new Root(Node.leaf("days", date),
                "days", 1, 1, new Theme(""))) {
            root.update(box, Palette.MONO);
            assertFalse(root.invalidated());
            date.value(date.value());
            assertFalse(root.invalidated());
            date.value(date.value().plusDays(1));
            assertTrue(root.invalidated());
            root.update(box, Palette.MONO);
            assertFalse(root.invalidated());
        }
    }

    @Test void valueHandlesLeapDaysAndGridHits() {
        DatePicker date = new DatePicker(LocalDate.of(2024, 1, 31));
        date.handle(new Input(Key.PAGE_DOWN));
        assertEquals(LocalDate.of(2024, 2, 29), date.value());
        assertTrue(date.hit(2, 9));
        assertEquals(1, date.value().getDayOfMonth());
        assertFalse(date.hit(2, 0));
        date.value(LocalDate.of(1, 1, 1));
        assertFalse(date.handle(new Input(Key.LEFT)));
        assertThrows(IllegalArgumentException.class, () -> date.value(LocalDate.of(0, 1, 1)));
    }

    @Test
    void markedDaysSurviveNavigationAndRemainReadableInMonochrome() {
        LocalDate first = LocalDate.of(2024, 2, 1);
        DatePicker date = new DatePicker(first);
        Set<LocalDate> days = new HashSet<>(Set.of(first, first.plusDays(1), first.plusMonths(1)));
        Rect box = new Rect(0, 0, 24, 8);
        try (Root root = new Root(Node.leaf("days", date), "days", 1, 1, new Theme(""))) {
            root.update(box, Palette.MONO);
            date.marked(days);
            assertTrue(root.invalidated());
            days.clear();
            assertEquals(3, date.marked().size());
            assertThrows(UnsupportedOperationException.class, () -> date.marked().clear());
            root.update(box, Palette.MONO);
            date.marked(date.marked());
            assertFalse(root.invalidated());
            Frame frame = new Frame(new Screen.Profile(24, 8, true));
            root.paint(frame, box);
            assertTrue(frame.row(2).contains("+ 1* 2"), frame.row(2));
            root.handle(new Input(Key.PAGE_DOWN));
            root.update(box, Palette.MONO);
            frame = new Frame(new Screen.Profile(24, 8, true));
            root.paint(frame, box);
            assertTrue(frame.row(2).contains("+ 1"));
            assertThrows(IllegalArgumentException.class, () -> date.marked(Set.of(LocalDate.MIN)));
            assertEquals(3, date.marked().size());
        }
    }
}
