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

class PaletteTest {
    @Test
    void mapsKnownEntriesAndResolvesTiesByIndex() {
        assertEquals(0x123456, Palette.RGB.map(0x123456));
        assertEquals(0xcd0000, Palette.ANSI16.map(0xbb0000));
        assertEquals(0x5f87af, Palette.ANSI256.map(0x6088ae));
        assertEquals(67, Palette.ANSI256.index(0x5f87af));
        assertEquals(0, Palette.ANSI256.index(0));
        assertEquals(15, Palette.ANSI256.index(0xffffff));
        assertEquals(255, Palette.ANSI256.index(0xeeeeee));
        assertEquals(-1, Palette.MONO.map(0xffffff));
        assertEquals(-1, Palette.UNKNOWN.map(0));
        assertThrows(IllegalArgumentException.class, () -> Palette.RGB.index(0));
        assertThrows(IllegalArgumentException.class, () -> Palette.ANSI16.index(-1));
        assertThrows(IllegalArgumentException.class, () -> Palette.RGB.map(0x1000000));
        assertThrows(IllegalArgumentException.class, () -> Palette.MONO.map(-2));
    }

    @Test
    void checksContrastAfterMappingAndRejectsUnknownDefaults() {
        assertTrue(Palette.RGB.distinct(0, 0x303030));
        assertFalse(Palette.RGB.distinct(0, 0x101010));
        assertFalse(Palette.ANSI16.distinct(0, 0x303030));
        assertTrue(Palette.ANSI256.distinct(0, 0xffffff));
        assertFalse(Palette.MONO.distinct(0, 0xffffff));
        assertFalse(Palette.UNKNOWN.distinct(0, 0xffffff));
        assertFalse(Palette.RGB.distinct(-1, 0xffffff));
        assertThrows(IllegalArgumentException.class, () -> Palette.RGB.distinct(0, -2));
    }
}
