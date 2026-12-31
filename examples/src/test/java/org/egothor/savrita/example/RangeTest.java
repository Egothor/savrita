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

package org.egothor.savrita.example;

import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Range;
import org.egothor.savrita.annotation.RangeKind;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Draft;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RangeTest {
    @Form(title = "Counts")
    record Counts(@Range(min = -20, max = 100, step = 3) int copies,
                  @Range(label = "Retries", min = 0, max = 5) int retries,
                  @Range(min = 0, max = 10, kind = RangeKind.SLIDER) int volume) {}

    @Test
    void generatedSpinnerUsesConfiguredStepAndRetainsDefaults() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            Draft<Counts> draft = CountsForm.open(root, new Counts(-2, 0, 3), result -> fail());
            root.update(new Rect(0, 0, 80, 24), Palette.RGB);
            root.focus("copies");
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            assertEquals(1, draft.control("copies", Controls.NumberField.class).value());
            root.handle(new Screen.Input(Screen.Key.PAGE_UP));
            assertEquals(31, draft.control("copies", Controls.NumberField.class).value());
            root.focus("retries");
            root.handle(new Screen.Input(Screen.Key.UP));
            assertEquals(1, draft.control("retries", Controls.NumberField.class).value());
            root.focus("volume");
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            assertEquals(4, draft.control("volume", Controls.NumberField.class).value());
        }
    }

    @Test
    void declaredBoundsAndDefaultsAreAvailableOnTheModel() {
        Range range = Counts.class.getRecordComponents()[1].getAnnotation(Range.class);
        assertEquals("Retries", range.label());
        assertEquals(0, range.min());
        assertEquals(5, range.max());
        assertEquals(1, range.step());
        assertEquals(RangeKind.SPINNER, range.kind());
        assertEquals(3, Counts.class.getRecordComponents()[0].getAnnotation(Range.class).step());
    }
}
