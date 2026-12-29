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

import static org.junit.jupiter.api.Assertions.*;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;

class AutomationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(30, 5, false, Palette.RGB, true);

    private Root form() {
        return new Root(Node.rows("form", Node.leaf("name", Controls.input("Name")),
                Node.leaf("secret", Controls.password("Secret"))), "name", 1, 1,
                new Theme("split { separation: none } :root { background-color: #112233 }"));
    }

    @Test
    void captureDefaultsToInternalAndDoesNotExposeRawSecrets() {
        try (Automation driver = new Automation(PROFILE, form())) {
            driver.send(new Screen.Input(Screen.Key.TEXT, "<&>中é"));
            driver.send(new Screen.Input(Screen.Key.NEXT));
            driver.sendSecret("private".toCharArray());
            String svg = driver.screenshot();
            assertTrue(svg.contains("fill=\"#112233\""));
            assertTrue(svg.contains("&lt;"));
            assertTrue(svg.contains("&amp;"));
            assertTrue(svg.contains("&gt;"));
            assertTrue(svg.contains("中"));
            assertTrue(svg.contains("é"));
            assertFalse(svg.contains("private"));
            assertFalse(svg.contains("·"));
            assertThrows(SecurityException.class, () -> driver.external().screenshot());
        }
    }

    @Test
    void rowBackgroundsPrecedeAllGlyphsIncludingWideAndCombiningText() {
        try (Automation driver = new Automation(PROFILE, form())) {
            driver.send(new Screen.Input(Screen.Key.TEXT, "中é"));
            String svg = driver.screenshot();
            int firstText = svg.indexOf("<text ");
            assertTrue(firstText > 0);
            assertTrue(svg.substring(0, firstText).contains("<rect x=\"261\" y=\"0\""));
            assertTrue(svg.contains("width=\"18\" height=\"18\""));
            assertTrue(svg.contains(">中</text>"));
            assertTrue(svg.contains(">é</text>"));
        }
    }

    @Test
    void disabledRejectsBothCallersAndExternalRequiresExplicitPermission() {
        try (Automation disabled = new Automation(PROFILE, null, form(), Automation.Capture.DISABLED)) {
            assertThrows(SecurityException.class, disabled::screenshot);
            assertThrows(SecurityException.class, () -> disabled.external().screenshot());
            disabled.external().send(new Screen.Input(Screen.Key.NEXT));
        }
        try (Automation driver = new Automation(PROFILE, null, form(), Automation.Capture.EXTERNAL)) {
            Automation.External external = driver.external();
            external.send(new Screen.Input(Screen.Key.CLICK, 1, 3));
            external.send(new Screen.Input(Screen.Key.RELEASE, 1, 3));
            external.tick();
            assertTrue(driver.settle(0));
            assertTrue(external.settle(10));
            assertThrows(IllegalArgumentException.class, () -> driver.settle(10001));
            external.resize(40, 10);
            assertTrue(external.screenshot().contains("width=\"360\" height=\"180\""));
            assertEquals(driver.screenshot(), external.screenshot());
            assertThrows(IllegalArgumentException.class, () -> external.resize(500, 500));
            assertThrows(IllegalArgumentException.class, () -> external.send(new Screen.Input(Screen.Key.CLICK, 40, 0)));
            assertThrows(IllegalArgumentException.class, () -> external.send(new Screen.Input(Screen.Key.DRAG, 1, 1)));
            assertTrue(CompletableFuture.supplyAsync(() -> {
                try {
                    external.screenshot();
                    return false;
                } catch (IllegalStateException refused) {
                    return true;
                }
            }).join());
            driver.send(new Screen.Input(Screen.Key.QUIT));
            assertThrows(IllegalStateException.class, external::screenshot);
            assertThrows(IllegalStateException.class, external::tick);
        }
    }
}
