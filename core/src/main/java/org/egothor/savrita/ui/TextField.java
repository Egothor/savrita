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

/**
 * Edits up to 128 UTF-16 units with grapheme-aware cursor movement.
 * Use {@link Kind#PASSWORD} for confidential input. The field owns mutable
 * storage and exposes only explicit copies to application code.
 */
public class TextField extends Controls.Field {
    /**
     * Supported bounded editing modes.
     * The mode determines how line breaks and visible text are handled.
     */
    public enum Kind {
        /**
         * Accepts text on one line.
         * The default capacity is 128 UTF-16 units. Use maxLength to reduce it.
         */
        LINE,
        /**
         * Stores a single-line confidential value in a bounded mutable buffer.
         * Use setSecret, copySecret and clearSecret. Ordinary String access fails.
         */
        PASSWORD,
        /**
         * Accepts line breaks and scrolls the viewport as the caret moves.
         * Line feeds count toward the configured limit.
         */
        MULTILINE
    }

    /**
     * Creates a single-line input.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @throws IllegalArgumentException for a blank or overlong caption
     * @throws NullPointerException for a null caption
     */
    public TextField(String label) {
        this(label, Kind.LINE);
    }

    /**
     * Creates a text control with at most 128 UTF-16 units.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param kind non-null editing mode
     * @throws IllegalArgumentException for a blank or overlong caption
     * @throws NullPointerException for a null caption or editing mode
     */
    public TextField(String label, Kind kind) {
        super(label, java.util.Objects.requireNonNull(kind) == Kind.PASSWORD, kind == Kind.MULTILINE);
    }
}
