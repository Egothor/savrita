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

package org.egothor.savrita.layout;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LayoutTest {
    @Test
    void firstFitAndBoundedChecks() {
        Layout.Variant large = new Layout.Variant(80, 8, Set.of("save"));
        Layout.Variant small = new Layout.Variant(40, 6, Set.of("save"));
        List<Layout.Variant> choices = List.of(large, small);
        assertEquals(new Layout.Choice(0, 1), Layout.choose(new Rect(0, 0, 80, 8), choices));
        assertEquals(new Layout.Choice(1, 2), Layout.choose(new Rect(0, 0, 80, 7), choices));
        assertEquals(new Layout.Choice(-1, 2), Layout.choose(new Rect(0, 0, 39, 8), choices));
        assertThrows(IllegalArgumentException.class, () -> Layout.choose(new Rect(0, 0, 1, 1),
                List.of(large, large, large, large, small)));
    }

    @Test
    void weightedRoundingFixedSizeAndClip() {
        List<Layout.Part> parts = List.of(new Layout.Part(2, 2, 0), new Layout.Part(1, 3, 1), new Layout.Part(1, 1, 1));
        Rect box = new Rect(3, 2, 13, 4);
        assertEquals(List.of(new Rect(3, 2, 2, 4), new Rect(6, 2, 6, 4), new Rect(13, 2, 3, 4)),
                Layout.arrange(box, true, parts, List.of(1, 1)));
        assertEquals(List.of(new Rect(3, 2, 13, 2), new Rect(3, 5, 13, 1), new Rect(3, 6, 13, 0)),
                Layout.arrange(box, false, parts, List.of(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> Layout.arrange(box, true, parts, List.of(-1, 1)));
        assertThrows(IllegalArgumentException.class, () -> new Layout.Part(3, 2, 1));
    }
}
