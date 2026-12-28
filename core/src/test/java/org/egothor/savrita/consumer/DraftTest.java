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

import java.util.List;
import java.util.Set;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DraftTest {
    @Test
    void cancellationAndValidationAreLocalToTheDraft() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            Controls.Field name = Controls.input("Name");
            Draft<String> draft = new Draft<>(root, "Name", 32, 8,
                    List.of(new Draft.Part(Node.leaf("name", name), "", "", null, null)),
                    new InputForm().field("name", name, InputForm.required(32)), name::value,
                    value -> List.of(), value -> fail("Unexpected commit"));
            assertTrue(draft.window().open());
            draft.save();
            assertEquals("name", root.focused());
            draft.cancel();
            draft.cancel();
            assertFalse(draft.window().open());
            assertThrows(IllegalStateException.class, draft::save);
        }
    }

    @Test
    void enumSelectionUsesCommittedIndices() {
        assertEquals(Set.of(FunctionKey.F2), Draft.selected(FunctionKey.values(), Set.of(0)));
        assertTrue(Draft.selected(FunctionKey.values(), Set.of()).isEmpty());
        assertThrows(IndexOutOfBoundsException.class, () -> Draft.selected(FunctionKey.values(), Set.of(-1)));
        assertThrows(IllegalArgumentException.class, () -> new FieldError("name", ""));
    }
}
