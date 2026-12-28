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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.ErrorDisplay;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ErrorDisplayTest {
    @Test
    void reportScrollsAndReturnsToSummaryInsideANestedModal() {
        ErrorDisplay report = new ErrorDisplay("Unavailable", "Line\n".repeat(20) + "End");
        Rect viewport = new Rect(0, 0, 40, 14);
        try (Root root = new Root(Node.leaf("base", Controls.input("Name")), "base", 1, 1,
                new Theme(".dialog { border-style: line } split { separation: none }"))) {
            root.message(new Rect(1, 1, 35, 10), "Parent", false);
            Root.Window dialog = root.error(new Rect(2, 2, 30, 8), "Test", report);
            root.update(viewport, Palette.MONO);
            assertFalse(report.expanded());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            root.update(viewport, Palette.MONO);
            assertTrue(report.expanded());
            assertEquals("report", root.focused());
            root.handle(new Screen.Input(Screen.Key.END));
            assertEquals(report.range().maximum(), report.range().position());
            Frame frame = new Frame(new Screen.Profile(40, 14, true));
            root.paint(frame, viewport);
            assertTrue(frame.row(7).contains("End"), frame.row(7));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            root.update(viewport, Palette.MONO);
            assertFalse(report.expanded());
            assertEquals(0, report.range().position());
            dialog.close();
            assertEquals("ok", root.focused());
            root.dismiss();
            assertEquals("base", root.focused());
        }
        assertThrows(IllegalArgumentException.class, () -> new ErrorDisplay("Summary", " "));
        assertThrows(IllegalArgumentException.class, () -> new ErrorDisplay("Summary", "a".repeat(4097)));
    }
}
