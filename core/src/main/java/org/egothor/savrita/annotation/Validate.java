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
 * Declares validation for a text part or a record candidate.
 *
 * <p>On a {@link BindForm} text {@link Part}, specify {@link #required()}, {@link #template()} or both.
 * Temporary fields may participate without a model binding.
 *
 * <p>On a {@link Form} record, annotate one accessible, no-argument instance method
 * without declared exceptions. Use the annotation without arguments. Return
 * a {@code List<FieldError>} keyed by component name, or an empty list for a valid
 * candidate. The draft invokes the method on the candidate record.
 */
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface Validate {
    /**
     * Checks that the field contains nonblank text within the selected limit.
     *
     * @return the maximum stripped length of nonblank text, from 1 through 128 UTF-16 units, or zero
     *         to omit the required rule
     */
    int required() default 0;

    /**
     * Matches the full input against a printable ASCII pattern.
     *
     * @return the fixed-width {@link org.egothor.savrita.ui.InputForm#template(String)} pattern of up to 112
     *         printable ASCII characters, or an empty string to omit the pattern
     */
    String template() default "";

    /**
     * Allows an empty field to pass the pattern check.
     *
     * @return whether an empty value skips the template. This requires a nonempty template and
     *         {@link #required()} set to zero
     */
    boolean optional() default false;
}
