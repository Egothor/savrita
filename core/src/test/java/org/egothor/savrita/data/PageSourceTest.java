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

package org.egothor.savrita.data;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import org.egothor.savrita.data.PageSource.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PageSourceTest {
    @Test void boundedPositionsAndOpaqueTokens() {
        PageSource.Request request = new Request("", null, Long.MAX_VALUE - 16, null, 16);
        assertEquals(Long.MAX_VALUE - 16, request.offset());
        assertThrows(IllegalArgumentException.class, () -> new Request("", null, Long.MAX_VALUE, null, 1));
        assertThrows(IllegalArgumentException.class, () -> new Request("", null, -1, null, 1));
        assertThrows(IllegalArgumentException.class, () -> new Request("", null, 0, "x".repeat(129), 1));
        assertThrows(IllegalArgumentException.class, () -> new Request("", null, 0, "", 1));
        assertThrows(IllegalArgumentException.class, () -> new Request("", null, 0, null, 17));
        assertFalse(new Request("", null, 0, "secret", 1).toString().contains("secret"));
    }

    @Test void immutableRowsAndPageLimits() {
        ArrayList<String> cells = new ArrayList<>(List.of("x".repeat(256)));
        PageSource.Entry row = new Entry("k".repeat(128), cells);
        cells.clear();
        ArrayList<PageSource.Entry> rows = new ArrayList<>(List.of(row));
        PageSource.Page page = new Page(rows, OptionalLong.empty(), "secret", null);
        rows.clear();
        assertEquals(256, page.entries().getFirst().cells().getFirst().length());
        assertFalse(page.toString().contains("secret"));
        assertThrows(IllegalArgumentException.class, () -> new Entry("", List.of("x")));
        assertThrows(IllegalArgumentException.class, () -> new Entry("k", List.of("x".repeat(257))));
        assertThrows(IllegalArgumentException.class, () -> new Page(java.util.Collections.nCopies(17, row),
                OptionalLong.empty(), null, null));
    }
}
