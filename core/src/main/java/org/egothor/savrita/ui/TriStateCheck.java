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

import java.util.Objects;
import java.util.function.Consumer;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Presents a check with an explicit mixed state. Activation resolves mixed to checked and subsequent
 * activations toggle the binary values.
 */
public final class TriStateCheck implements View, TriStateChanges {
    final ControlEvents events = new ControlEvents();
    private final String label;
    private State state;
    private Runnable invalidate = () -> {};
    private Delivery.Signal<Observation.TriStateChange> changes;

    /**
     * Creates an independent three-state control.
     *
     * @param label caption
     * @param initial initial state
     */
    public TriStateCheck(String label, State initial) {
        this.label = Controls.caption(label);
        state = Objects.requireNonNull(initial);
    }

    @Override public State state() {
        return state;
    }

    /**
     * Sets next.
     *
     * @param next explicit state including mixed
     */
    public void state(State next) {
        set(next, Observation.Cause.PROGRAMMATIC);
    }

    private void set(State next, Observation.Cause cause) {
        if (state == Objects.requireNonNull(next)) {
            return;
        }
        Observation.Cause prior = events.begin(cause);
        try {
            State before = state;
            state = next;
            invalidate.run();
            if (changes != null && changes.active()) {
                changes.emit(new Observation.TriStateChange(this, events.target(), before, next, events.cause()));
            }
            events.changed();
        } finally {
            events.end(prior);
        }
    }

    @Override public Observation.Subscription observeState(Consumer<Observation.TriStateChange> listener) {
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    @Override public void attached(Runnable invalidate) {
        this.invalidate = invalidate;
    }

    @Override public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        if (!input.space() && input.key() != Key.ENTER) {
            return false;
        }
        set(state == State.CHECKED ? State.UNCHECKED : State.CHECKED, Observation.Cause.KEYBOARD);
        return true;
    }

    @Override public boolean hit(int row, int column) {
        set(state == State.CHECKED ? State.UNCHECKED : State.CHECKED, Observation.Cause.POINTER);
        return true;
    }

    @Override public boolean handleDefaultEnter() {
        return false;
    }

    @Override public void paint(Canvas canvas) {
        Role role = switch (state) {
            case CHECKED -> Role.CHECKED;
            case UNCHECKED -> Role.CHECK_EMPTY;
            case MIXED -> Role.MIXED;
        };
        String style = canvas.disabled() ? "disabled" : canvas.focused() ? "focus" : "";
        canvas.text(0, canvas.disabled() ? "-" : canvas.focused() ? canvas.glyph(Role.FOCUS) : " ");
        canvas.strip(0, 1, 1, "checkMark", style).text(0, canvas.glyph(role));
        canvas.text(0, 2, " " + label);
    }
}
