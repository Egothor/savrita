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

import org.egothor.savrita.render.GlyphSet.Role;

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

    @Override
    public boolean handle(org.egothor.savrita.terminal.Screen.Input input) {
        return super.handle(input);
    }

    @Override
    public void paint(Canvas canvas) {
        boolean disabled = !focusable() || canvas.disabled();
        String marker = disabled ? "-" : canvas.focused() && (!canvas.color() || !canvas.legacy())
                ? canvas.glyph(Role.FOCUS) : " ";
        String knob = canvas.glyph(canvas.legacy() ? Role.TOGGLE_KNOB : Role.SWITCH_KNOB);
        String value = events.messages.text(checked() ? "toggle.on" : "toggle.off");
        String switchText = checked() ? "[" + " ".repeat(3 - value.length()) + value + " " + knob + "]" : "[" + knob + " " + value + "]";
        String state = disabled ? "disabled" : canvas.focused() ? "focus" : checked() ? "selected" : "";
        int width = canvas.box().width();
        if (width < 8) {
            String compact = width < 3 ? checked() ? "1" : "0" : value;
            if (!canvas.legacy() && width >= 3) {
                String track = canvas.glyph(Role.SLIDER_TRACK).repeat(2);
                compact = checked() ? track + knob : knob + track;
            }
            canvas.strip(0, 0, width, "toggle", state).text(0, compact);
            if (width > 3) {
                canvas.text(0, 3, marker);
            }
            return;
        }
        if (!canvas.legacy()) {
            switchText = checked() ? " ".repeat(4 - value.length()) + value + " " + knob + " " : " " + knob + " " + value + " ";
        }
        canvas.text(0, marker);
        canvas.strip(0, 1, 7, canvas.legacy() ? "toggle" : "toggle toggleTrack", state).text(0, switchText);
        if (!canvas.legacy()) {
            canvas.strip(0, checked() ? 6 : 2, 1, "toggleKnob", state).text(0, knob);
        }
        canvas.text(0, 8, " " + label());
        events.mark(canvas, 9, width);
    }
}
