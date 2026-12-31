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

import java.util.Map;
import org.egothor.savrita.terminal.Screen.Profile;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GlyphSetTest {
    @Test
    void collectionSymbolsRemainSingleCellsAcrossPolicies() {
        Profile ascii = new Profile(12, 4, true);
        Profile unicode = new Profile(12, 4, false);
        assertTrue(GlyphSet.LEGACY.legacy());
        assertTrue(GlyphSet.BASIC.basic());
        assertTrue(GlyphSet.MODERN.ascii(ascii));
        assertFalse(GlyphSet.MODERN.ascii(unicode));
        for (GlyphSet.Role role : GlyphSet.Role.values()) {
            String glyph = GlyphSet.MODERN.glyph(role, unicode);
            assertEquals(1, Cells.width(glyph, false));
            assertEquals(glyph, Cells.safe(glyph, false, true));
            assertTrue(Cells.printableAscii(GlyphSet.MODERN.glyph(role, ascii)));
        }
        GlyphSet custom = GlyphSet.MODERN.with(Map.of(GlyphSet.Role.COMMITTED, "x"));
        assertEquals("x", custom.glyph(GlyphSet.Role.COMMITTED, unicode));
        assertThrows(IllegalArgumentException.class, () -> custom.with(Map.of(GlyphSet.Role.FILE, "ab")));
    }
}
