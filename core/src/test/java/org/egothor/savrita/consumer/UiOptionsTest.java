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

import java.util.HashMap;
import java.util.Map;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.UiOptions;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiOptionsTest {
    @Test
    void overridesAreSnapshotsWithExplicitFallbacks() {
        Map<String, String> labels = new HashMap<>(Map.of("name", "Jméno"));
        Map<String, FunctionKey> keys = new HashMap<>(Map.of("save", FunctionKey.NONE));
        UiOptions options = new UiOptions(labels, keys);
        labels.clear();
        keys.clear();
        assertEquals("Jméno", options.text("name", "Name"));
        assertEquals("Name", options.text("", "Name"));
        assertEquals("Other", options.text("missing", "Other"));
        assertEquals(FunctionKey.NONE, options.shortcut("save", FunctionKey.F8));
        assertEquals(FunctionKey.F2, options.shortcut("open", FunctionKey.F2));
        assertThrows(IllegalArgumentException.class, () -> new UiOptions(Map.of("name", " "), Map.of()));
        assertThrows(NullPointerException.class, () -> options.shortcut(null, FunctionKey.F2));
        assertThrows(NullPointerException.class, () -> options.text(null, "Name"));
    }
}
