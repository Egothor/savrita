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

package org.egothor.savrita.ui;

import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Two-position switch with a visible state in every terminal profile.
 * The switch inherits the checkbox value, availability and invalidation contract.
 * A click, Enter or a single space changes its value.
 */
public class Toggle extends Controls.Check {
    /**
     * Creates a switch with an independent local value.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param checked true for the on position
     * @throws IllegalArgumentException for a blank or overlong caption
     * @throws NullPointerException for a null caption
     */
    public Toggle(String label, boolean checked) {
        super(label, checked);
    }

    /**
     * Toggles the local value on Enter or Space while enabled.
     *
     * @param input focused keyboard or text event
     * @return true if the value changed
     */
    @Override
    public boolean handle(Input input) {
        if (!focusable() || !(input.key() == Key.ENTER || input.space())) {
            return false;
        }
        checked(!checked());
        return true;
    }

    /**
     * Draws the switch and its label, using a compact state marker in narrow allocations.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override
    public void paint(Canvas canvas) {
        String marker = !focusable() ? "-" : canvas.focused() && !canvas.color() ? ">" : " ";
        String knob = canvas.ascii() ? "*" : "█";
        String switchText = checked() ? "[ ON " + knob + "]" : "[" + knob + " OFF]";
        String state = !focusable() ? "disabled" : canvas.focused() ? "focus" : checked() ? "selected" : "";
        int width = canvas.box().width();
        if (width < 8) {
            String compact = width < 3 ? checked() ? "1" : "0" : checked() ? "ON" : "OFF";
            canvas.strip(0, 0, width, "toggle", state).text(0, compact);
            return;
        }
        canvas.text(0, marker);
        canvas.strip(0, 1, 7, "toggle", state).text(0, switchText);
        canvas.text(0, 8, " " + label());
    }
}
