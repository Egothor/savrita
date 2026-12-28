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
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.InputForm;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InputFormTest {
    @Test
    void rulesValidateInOrderAndFocusTheFirstInvalidField() {
        TextField name = new TextField("Name");
        TextField code = new TextField("Code");
        InputForm.Rule template = InputForm.template("A?-##");
        InputForm form = new InputForm().field("name", name, InputForm.required(4))
                .field("code", code, InputForm.optional(template));
        assertNull(template.check("b9-42"));
        assertNotNull(template.check("b9-4x"));
        assertNotNull(template.check("b9+42"));
        assertNotNull(template.check("b9-4"));
        assertNotNull(template.check("č9-42"));
        assertThrows(IllegalArgumentException.class, () -> InputForm.template(""));
        assertThrows(IllegalArgumentException.class, () -> InputForm.required(0));
        assertThrows(IllegalArgumentException.class, () -> form.field("code", name, template));
        Node screen = Node.rows("screen", Node.leaf("name", name), Node.leaf("code", code));
        try (Root root = new Root(screen, "name", 1, 1, new Theme(""))) {
            root.update(new Rect(0, 0, 32, 5), Palette.MONO);
            code.value("123");
            assertFalse(form.validate(root));
            assertEquals("name", root.focused());
            name.value("John");
            assertFalse(form.validate(root));
            assertEquals("code", root.focused());
            code.value("");
            assertTrue(form.validate(root));
            code.value("invalid");
            code.enabled(false);
            assertTrue(form.validate(root));
        }
    }
}
