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

package org.egothor.savrita.terminal;

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.ui.Form;
import org.egothor.savrita.ui.Observation.Subscription;
import org.junit.jupiter.api.Test;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

class FormTest {
    private final Form form = new Form("Name", "Save", name -> "Saved " + name);

    private String row(int y) {
        Frame frame = new Frame(new Screen.Profile(20, 4, false));
        form.paint(frame, new Rect(0, 0, 20, 4));
        return frame.row(y);
    }

    @Test
    void standaloneEditorReportsOnlyActualFocusTextCaretAndRejection() {
        java.util.ArrayList<String> order = new java.util.ArrayList<String>();
        try (Subscription _ = form.observeFocus(e -> order.add(e.previous() + ">" + e.current()));
             Subscription _ = form.textChanges().observeText(e -> order.add(e.current() + "@" + e.caret()));
             Subscription _ = form.observeValidation(e -> order.add(e.code().name()))) {
            form.handle(new Input(LEFT));
            form.handle(new Input(TEXT, "AB"));
            form.handle(new Input(LEFT));
            form.handle(new Input(PASTE_LIMIT));
            form.handle(new Input(ENTER));
            form.handle(new Input(TEXT, "ignored"));
            form.handle(new Input(PREVIOUS));
            form.handle(new Input(BACKSPACE));
            assertEquals(java.util.List.of("AB@2", "AB@1", "REJECTED", "FIELD>BUTTON", "BUTTON>FIELD",
                    "B@0", "CLEAR"), order);
        }
        form.handle(new Input(NEXT));
        assertEquals(7, order.size());
    }

    @Test
    void focusRoutesTextAndButtonActivation() {
        form.handle(new Input(TEXT, "Ae\u0301"));
        form.handle(new Input(BACKSPACE));
        assertEquals(">Name:  A           ", row(1));
        form.handle(new Input(NEXT));
        form.handle(new Input(TEXT, "ignored"));
        assertEquals(">[Save]             ", row(2));
        form.handle(new Input(ENTER));
        assertEquals("Saved A             ", row(3));
        form.handle(new Input(PREVIOUS));
        assertEquals(">Name:  A           ", row(1));
    }

    @Test
    void boundedInputAndHostileStatus() {
        form.handle(new Input(TEXT, "a".repeat(128)));
        form.handle(new Input(TEXT, "x"));
        assertEquals("Input limit         ", row(3));
        assertEquals(">Name: <aaaaaaaaaa  ", row(1));
        form.handle(new Input(PASTE_LIMIT));
        assertEquals("Paste discarded     ", row(3));
        form.handle(new Input(BACKSPACE));
        form.handle(new Input(TEXT, "\033"));
        assertTrue(row(1).endsWith("?  "));
        assertThrows(IllegalArgumentException.class, () -> new Form("TooLong", "Save", x -> x));
    }

    @Test
    void clipsWithinAllocatedBounds() {
        Frame frame = new Frame(new Screen.Profile(20, 4, false));
        form.paint(frame, new Rect(2, 1, 6, 2));
        assertEquals("  Ctrl-Q            ", frame.row(1));
        assertEquals("  Resize            ", frame.row(2));
        assertEquals("                    ", frame.row(3));
    }
}
