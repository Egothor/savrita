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
import java.util.function.BooleanSupplier;

/**
 * Shared owner-thread action for keyboard bindings, buttons and menu items.
 * The callback captures an explicit domain target on invocation. Availability
 * is a snapshot predicate and must be pure and prompt.
 *
 * @param id stable nonblank identifier of at most 128 UTF-16 units
 * @param label nonblank caption of at most 128 UTF-16 units, including markup.
 *        Prefix one standalone ASCII letter with {@code ~} for a mnemonic.
 *        Use {@code ~~} for a literal tilde. The record accessor returns the original caption.
 * @param available current availability predicate
 * @param action prompt local action or asynchronous dispatch
 */
public record Command(String id, String label, BooleanSupplier available, Runnable action) {
    /**
     * Creates a command with immutable identity and display text.
     *
     * @throws IllegalArgumentException for blank or overlong identifiers or labels, or invalid markup
     * @throws NullPointerException for null arguments
     */
    public Command {
        Controls.caption(id);
        Controls.Menu.Caption.local(Controls.caption(label));
        Objects.requireNonNull(available);
        Objects.requireNonNull(action);
    }

    Controls.Menu.Caption caption() {
        return Controls.Menu.Caption.local(label);
    }

    /**
     * Resolves this command's caption for display without the mnemonic marker.
     *
     * @return the visible text with doubled tildes collapsed
     */
    public String displayLabel() {
        return label.indexOf('~') < 0 ? label : caption().text();
    }

    /**
     * Checks action availability.
     *
     * @return current eligibility
     */
    public boolean enabled() {
        return available.getAsBoolean();
    }

    /**
     * Rechecks eligibility before invoking the action.
     *
     * @return true if invoked
     */
    public boolean invoke() {
        if (!enabled()) {
            return false;
        }
        action.run();
        return true;
    }
}
