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

/**
 * Identifies a numbered function key independently of Alt shortcuts.
 */
public enum FunctionKey {
    /**
     * Identifies F1 when reported by the terminal.
     */
    F1('h'),
    /**
     * Identifies F2 when reported by the terminal.
     */
    F2('s'),
    /**
     * Identifies F3 when reported by the terminal.
     */
    F3('i'),
    /**
     * Identifies F4 when reported by the terminal.
     */
    F4('w'),
    /**
     * Identifies F5 when reported by the terminal.
     */
    F5('m'),
    /**
     * Identifies F6 when reported by the terminal.
     */
    F6('r'),
    /**
     * Identifies F7 when reported by the terminal.
     */
    F7('x'),
    /**
     * Identifies F8 when reported by the terminal.
     */
    F8('a'),
    /**
     * Identifies F9 when reported by the terminal.
     */
    F9('c'),
    /**
     * Identifies F10 when reported by the terminal.
     */
    F10('d'),
    /**
     * Identifies F11 when reported by the terminal.
     */
    F11('\0'),
    /**
     * Identifies F12 when reported by the terminal.
     */
    F12('\0'),
    /**
     * Identifies F13 when reported by the terminal.
     */
    F13('\0'),
    /**
     * Identifies F14 when reported by the terminal.
     */
    F14('\0'),
    /**
     * Identifies F15 when reported by the terminal.
     */
    F15('\0'),
    /**
     * Identifies F16 when reported by the terminal.
     */
    F16('\0'),
    /**
     * Identifies F17 when reported by the terminal.
     */
    F17('\0'),
    /**
     * Identifies F18 when reported by the terminal.
     */
    F18('\0'),
    /**
     * Identifies F19 when reported by the terminal.
     */
    F19('\0'),
    /**
     * Identifies F20 when reported by the terminal.
     */
    F20('\0'),
    /**
     * Marks a command without a function-key assignment.
     * Calling {@link #mnemonic()} or {@link #input()} on this value throws {@link IllegalStateException}.
     */
    NONE('\0');

    private final char letter;

    FunctionKey(char letter) {
        this.letter = letter;
    }

    /**
     * Returns the historical alias for migrating legacy bindings.
     *
     * @return former ASCII shortcut letter
     * @throws IllegalStateException for NONE or an extended key
     */
    public char mnemonic() {
        if (letter == '\0') {
            throw new IllegalStateException("No historical alias");
        }
        return letter;
    }

    /**
     * Creates an unmodified function event.
     *
     * @return a FUNCTION event with this key name
     * @throws IllegalStateException for NONE
     */
    public Screen.Input input() {
        if (this == NONE) {
            throw new IllegalStateException("No assigned key");
        }
        return new Screen.Input(Screen.Key.FUNCTION, name());
    }
}
