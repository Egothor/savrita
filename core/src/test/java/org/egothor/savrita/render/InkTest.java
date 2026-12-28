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

package org.egothor.savrita.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InkTest {
    @Test
    void validatesColorsAndMasksAndRecognizesReverse() {
        assertTrue(new Ink(0, 0xffffff, 15).reverse());
        assertFalse(new Ink(-1, -1, 0).reverse());
        assertThrows(IllegalArgumentException.class, () -> new Ink(-2, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Ink(0, 0x1000000, 0));
        assertThrows(IllegalArgumentException.class, () -> new Ink(0, 0, 16));
        assertThrows(IllegalArgumentException.class, () -> new Ink(0, 0, -1));
    }

    @Test
    void keepsTextVisibleWhenMappedColorsCollapse() {
        Ink ink = new Ink(0x111111, 0x222222, 2);
        assertEquals(new Ink(0xffffff, 0, 2), ink.effective(Palette.ANSI16));
        assertEquals(new Ink(-1, -1, 2), ink.effective(Palette.MONO));
    }

    @Test
    void contrastUsesMappedColorsAndAllowsDimmerDisabledText() {
        for (Palette palette : new Palette[]{Palette.ANSI16, Palette.ANSI256, Palette.RGB}) {
            for (int background : new int[]{0, 0xfafafa, 0x777777, 0x223344}) {
                Ink ink = new Ink(0x888888, background, 0).effective(palette);
                assertTrue(Palette.contrast(ink.foreground(), ink.background()) >= 4.5);
                Ink disabled = new Ink(background, background, 8, true).effective(palette);
                assertTrue(Palette.contrast(disabled.foreground(), disabled.background()) >= 2.0);
            }
        }
        assertEquals(0x444444, new Ink(0x444444, 0, 8, true).effective(Palette.RGB).foreground());
        assertEquals(0xffffff, new Ink(0x444444, 0, 8).effective(Palette.RGB).foreground());
        assertEquals(0, Palette.contrast(-1, 0));
    }
}
