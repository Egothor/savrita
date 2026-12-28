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

import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VisibilityTest {
    @Test
    void partitionsFragmentedRowsAndRejectsOutOfBoundsLayers() {
        Rect box = new Rect(0, 0, 12, 3);
        List<Visibility> masks = Visibility.compose(box, List.of(box, new Rect(2, 0, 2, 3), new Rect(6, 0, 2, 3)));
        assertEquals(9, masks.getFirst().intervals());
        assertEquals(24, masks.getFirst().cells());
        assertEquals(3, masks.getFirst().restrict(new Rect(1, 1, 6, 1)).cells());
        assertEquals(0, masks.getFirst().restrict(new Rect(2, 0, 2, 1)).cells());
        assertFalse(masks.getFirst().intersects(new Rect(2, 0, 2, 1)));
        assertTrue(masks.getFirst().intersects(new Rect(3, 0, 2, 1)));
        assertThrows(IllegalArgumentException.class, () -> Visibility.compose(box, List.of(new Rect(1, 0, 12, 3))));
        assertThrows(IllegalArgumentException.class, () -> Visibility.compose(box, java.util.Collections.nCopies(18, box)));
    }

    @Test
    void decoratedMasksBoundWindowsAndTheirShadowStrips() {
        Rect box = new Rect(0, 0, 10, 4);
        List<Visibility> masks = Visibility.composeDecorated(box, java.util.Collections.nCopies(50, box));
        assertEquals(40, masks.getLast().cells());
        assertEquals(0, masks.getFirst().cells());
        assertThrows(IllegalArgumentException.class, () -> Visibility.composeDecorated(box,
                java.util.Collections.nCopies(51, box)));
    }
}
