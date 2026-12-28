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

import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.LineGauge;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LineGaugeTest {
    @Test
    void progressClampsAndDistinguishesTheTrackInBothProfiles() {
        AtomicInteger value = new AtomicInteger(50);
        LineGauge gauge = new LineGauge(value::get);
        Node screen = Node.rows("screen", Node.leaf("gauge", gauge).size(1, 1, 0),
                Node.leaf("field", Controls.input("A")));
        Rect box = new Rect(0, 0, 12, 2);
        try (Root root = new Root(screen, "field", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(12, 2, false));
            root.paint(frame, box);
            assertEquals("50% ━━━━────", frame.row(0));
            Frame ascii = new Frame(new Screen.Profile(12, 2, true));
            root.paint(ascii, box);
            assertEquals("50% ====----", ascii.row(0));
            value.set(-1);
            root.paint(ascii, box);
            assertEquals("0% ---------", ascii.row(0));
            value.set(101);
            root.paint(ascii, box);
            assertEquals("100% =======", ascii.row(0));
            assertFalse(gauge.focusable());
            assertThrows(NullPointerException.class, () -> new LineGauge(null));
        }
    }
}
