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

import java.util.ArrayList;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.FilePicker;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FilePickerTest {
    @Test void staleDirectoryCannotActivateAfterScopeChange() {
        ArrayList<FilePicker.Entry> selected = new ArrayList<FilePicker.Entry>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "Reports", (query, context) ->
                     Source.Work.direct(CompletableFuture.completedFuture(
                             List.of(new FilePicker.Entry("Daily", "report", false)))), selected::add)) {
            picker.update(new Rect(0, 0, 24, 4));
            picker.update(new Rect(0, 0, 24, 1));
            picker.update(new Rect(0, 0, 24, 0));
            picker.update(new Rect(0, 0, 24, 4));
            data.scope("other");
            picker.update(new Rect(0, 0, 24, 4));
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            assertTrue(selected.isEmpty());
            assertThrows(IllegalArgumentException.class, () -> new FilePicker.Entry("", "report", false));
        }
    }
}
