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
 * Selects a control for an enum, a set of enum values or a string in a {@link Form}.
 *
 * <p>Enum options use constant names in declaration order. Use {@link ChoiceKind#LIST}
 * for a {@code Set} of enum values. String choices cannot use list mode. Their options come from a named static {@link #source()}
 * or the options map supplied when opening the draft. Only strings support
 * {@link ChoiceKind#EDITABLE}. The default presentation is {@link ChoiceKind#COMBO}.
 */
@Target(ElementType.RECORD_COMPONENT)
@Retention(RetentionPolicy.RUNTIME)
public @interface Choice {
    /**
     * Sets the caption used before translation of the field label.
     *
     * @return the nonblank field caption of at most 128 UTF-16 units, or an empty string to use the
     *         component name
     */
    String label() default "";

    /**
     * Determines whether the user selects an option or may enter custom text.
     *
     * @return the choice presentation, defaulting to a combo box
     */
    ChoiceKind kind() default ChoiceKind.COMBO;

    /**
     * Bounds the size of the selected set.
     *
     * @return the maximum number of simultaneous selections, from 1 through 256 for sets and exactly 1
     *         for single values. The maximum cannot exceed the number of available options
     */
    int maximum() default 1;

    /**
     * Supplies string options from a method on the annotated record.
     *
     * @return the name of an accessible static method returning {@code List<String>} for a string choice, or
     *         an empty string to use the options map. Without {@link #inputs()} the method takes no arguments
     */
    String source() default "";

    /**
     * Declares the draft values that trigger a refresh of the options.
     *
     * @return the distinct component names in source parameter order, or an empty array for options
     *         loaded only at opening. The source must accept the corresponding types and return deterministic results
     */
    String[] inputs() default {};
}
