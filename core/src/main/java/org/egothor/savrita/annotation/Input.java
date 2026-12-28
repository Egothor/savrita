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

package org.egothor.savrita.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Controls single-line text entry for a {@code String} component of a {@link Form}.
 *
 * <p>The draft validates the entered text before constructing the candidate.
 * Use {@link #trim()} to strip surrounding whitespace when reading the candidate.
 * For multiline input use {@link Memo}.
 */
@Target(ElementType.RECORD_COMPONENT)
@Retention(RetentionPolicy.RUNTIME)
public @interface Input {
    /**
     * Sets the caption used before translation of the field label.
     *
     * @return the nonblank field caption of at most 128 UTF-16 units, or an empty string to use the
     *         component name
     */
    String label() default "";

    /**
     * Enables the required-field rule for the draft.
     *
     * @return whether to reject blank text and enforce {@link #max()} on the stripped value
     */
    boolean required() default false;

    /**
     * Bounds the length checked during validation.
     *
     * @return the length limit in UTF-16 units, from 1 through 128. For required text the limit
     *         applies after stripping. For optional text a limit below 128 applies to the entered value
     */
    int max() default 128;

    /**
     * Controls normalization when the draft constructs a record.
     *
     * @return whether to strip leading and trailing whitespace when reading the candidate,
     *         independently of validation
     */
    boolean trim() default false;

    /**
     * Matches the entire field against a fixed-width sequence.
     *
     * @return the fixed-width pattern of up to 112 printable ASCII characters, or an empty string to
     *         omit pattern validation. In {@link org.egothor.savrita.ui.InputForm#template(String)}, {@code A} matches a letter, {@code #} a digit and {@code ?} either. An empty optional value bypasses the pattern
     */
    String template() default "";
}
