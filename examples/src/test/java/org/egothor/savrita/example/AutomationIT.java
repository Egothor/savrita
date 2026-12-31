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

import static org.junit.jupiter.api.Assertions.*;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;

class AutomationIT {
    @Test
    void drivesTheWorkbenchThroughTheExternalAdapterAndCapturesTheDialog() {
        try (Resources data = new Resources("fixture")) {
            Root root = new Workbench(data, null, false, false).root();
            Screen.Profile profile = new Screen.Profile(100, 25, false, Palette.ANSI256, true);
            try (Automation driver = new Automation(profile, data, root, Automation.Capture.EXTERNAL)) {
                Automation.External endpoint = driver.external();
                assertEquals("OK", Scenario.dispatch(endpoint, "WAIT 3000"));
                assertEquals("OK", Scenario.dispatch(endpoint, "MNEMONIC s"));
                assertEquals("workspace", root.focused());
                Scenario.dispatch(endpoint, "CLICK 8 10");
                Scenario.dispatch(endpoint, "RELEASE 8 10");
                Scenario.dispatch(endpoint, "FUNCTION F8");
                assertEquals(3, root.windows());
                String svg = Scenario.dispatch(endpoint, "SNAP");
                assertTrue(svg.startsWith("<svg "));
                assertTrue(svg.contains("width=\"900\" height=\"450\""));
                assertTrue(svg.endsWith("</svg>"));
                Scenario.dispatch(endpoint, "CLICK 1 1");
                assertEquals("actions", root.focused());
                Scenario.dispatch(endpoint, "ESCAPE");
                assertEquals("notify", root.focused());
                Scenario.dispatch(endpoint, "ESCAPE");
                assertEquals(1, root.windows());
                assertThrows(IllegalArgumentException.class, () -> Scenario.dispatch(endpoint, "CLICK 101 0"));
                assertThrows(IllegalArgumentException.class, () -> Scenario.dispatch(endpoint, "SNAP file"));
            }
        }
    }
}
