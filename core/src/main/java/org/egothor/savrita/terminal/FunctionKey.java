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
 * Maps function keys to the lowercase mnemonics used for command routing.
 * A function key and its corresponding Alt gesture produce the same {@link Screen.Input}.
 */
public enum FunctionKey {
    /**
     * Maps F1 to the same mnemonic event as Alt+H. The event carries the lowercase letter {@code h}.
     */
    F1('h'),
    /**
     * Maps F2 to the same mnemonic event as Alt+S.
     * The event carries the lowercase letter {@code s}.
     */
    F2('s'),
    /**
     * Maps F3 to the same mnemonic event as Alt+I.
     * The event carries the lowercase letter {@code i}.
     */
    F3('i'),
    /**
     * Maps F4 to the same mnemonic event as Alt+W.
     * The event carries the lowercase letter {@code w}.
     */
    F4('w'),
    /**
     * Maps F5 to the same mnemonic event as Alt+M.
     * The event carries the lowercase letter {@code m}.
     */
    F5('m'),
    /**
     * Maps F6 to the same mnemonic event as Alt+R.
     * The event carries the lowercase letter {@code r}.
     */
    F6('r'),
    /**
     * Maps F7 to the same mnemonic event as Alt+X.
     * The event carries the lowercase letter {@code x}.
     */
    F7('x'),
    /**
     * Maps F8 to the same mnemonic event as Alt+A.
     * The event carries the lowercase letter {@code a}.
     */
    F8('a'),
    /**
     * Maps F9 to the same mnemonic event as Alt+C.
     * The event carries the lowercase letter {@code c}.
     */
    F9('c'),
    /**
     * Maps F10 to the same mnemonic event as Alt+D.
     * The event carries the lowercase letter {@code d}.
     */
    F10('d'),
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
     * Returns the lowercase mnemonic used for routing.
     *
     * @return ASCII letter shared with the Alt gesture
     * @throws IllegalStateException for NONE
     */
    public char mnemonic() {
        if (this == NONE) {
            throw new IllegalStateException("No assigned key");
        }
        return letter;
    }

    /**
     * Creates the input delivered for this function key.
     *
     * @return a MNEMONIC event with the corresponding lowercase ASCII letter
     * @throws IllegalStateException for NONE
     */
    public Screen.Input input() {
        return new Screen.Input(Screen.Key.MNEMONIC, Character.toString(mnemonic()));
    }
}
