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

package org.egothor.savrita.style;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ThemeCatalogueTest {
    @Test
    void compositionRetainsOrderAndCreatesIndependentThemes() {
        ThemeCatalogue standard = ThemeCatalogue.builtIns();
        assertEquals(List.of("modernDark", "modernLight"), standard.entries().stream()
                .map(ThemeCatalogue.Entry::id).toList());
        ThemeCatalogue.Entry custom = new ThemeCatalogue.Entry("studio", "Studio", () -> new Theme(":root { color: white }"));
        ThemeCatalogue extended = standard.with(custom);
        assertEquals(2, standard.entries().size());
        assertEquals(3, extended.entries().size());
        assertEquals("Studio", extended.entry("studio").displayName());
        assertNotSame(custom.create(), custom.create());
        assertEquals("Modern Dark", extended.entry("modernDark").create().name());
        assertThrows(UnsupportedOperationException.class, () -> extended.entries().clear());
        assertThrows(IllegalArgumentException.class, () -> extended.with(custom));
        assertThrows(IllegalArgumentException.class, () -> extended.entry("missing"));
        assertThrows(IllegalArgumentException.class, () -> new ThemeCatalogue.Entry("bad id", "Bad", Theme::modernDark));
        assertThrows(IllegalArgumentException.class, () -> new ThemeCatalogue.Entry("empty", " ", Theme::modernDark));
        assertThrows(NullPointerException.class, () -> new ThemeCatalogue.Entry("bad", "Bad", () -> null).create());
    }
}
