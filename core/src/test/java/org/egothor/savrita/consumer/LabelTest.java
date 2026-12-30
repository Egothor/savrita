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

import java.util.Map;
import org.egothor.savrita.annotation.Label;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Compose;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.UiOptions;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LabelTest {
    /**
     * Uses independent translation keys for the group and its tab.
     */
    @Region(id = "pages", layout = Compose.Layout.TABS)
    public static final class LocalizedPage {
        /**
         * Retains a stable focus ID across translations.
         */
        @Part(order = 0, label = "Account", tabCaption = "Details")
        @Label(value = "group", page = "tab")
        public final View name = Controls.input("Name");
    }

    @Test
    void presentationKeysAreIndependentAndOptional() {
        UiOptions options = new UiOptions(Map.of("group", "Profile", "tab", "Edit"), Map.of());
        Rect box = new Rect(0, 0, 40, 8);
        Frame frame = new Frame(new Screen.Profile(40, 8, true));
        try (Root root = new Root(LocalizedPageRegion.build(new LocalizedPage(), options),
                "name", 1, 1, new Theme(""))) {
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("Edit"));
            assertTrue(frame.row(1).contains("Profile"));
            assertEquals("name", root.focused());
        }
    }
}
