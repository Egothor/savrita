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

import java.util.function.Consumer;

/**
 * Exposes an explicit three-state check on the UI owner thread. Observers receive committed transitions
 * without replay.
 */
public interface TriStateChanges {
    /**
     * Distinguishes both binary values from partial selection. A mixed value can be supplied explicitly and
     * activation resolves it to checked.
     */
    enum State {
        /**
         * The check is clear. Activation sets it to checked.
         */
        UNCHECKED,
        /**
         * The check is set. Activation clears it.
         */
        CHECKED,
        /**
         * The check represents an indeterminate selection. The next activation resolves it to checked.
         */
        MIXED
    }

    /**
     * Reads current state.
     * Mixed is a distinct value. Activating a mixed checkbox changes it to checked.
     *
     * @return current state
     */
    State state();

    /**
     * Registers on the owner thread without replay.
     * The event describes a transition between checked, unchecked and mixed. A repeated assignment emits
     * nothing. Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener receives committed transitions
     * @return scoped subscription
     */
    Observation.Subscription observeState(Consumer<Observation.TriStateChange> listener);
}
