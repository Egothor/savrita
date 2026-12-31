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
 * Creates a bounded integer control for an {@code int} component of a {@link Form}.
 *
 * <p>The lower and upper bounds are inclusive and may be equal. The current record
 * supplies the initial value. The generated editor uses a spinner unless
 * {@link #kind()} selects a slider.
 */
@Target(ElementType.RECORD_COMPONENT)
@Retention(RetentionPolicy.RUNTIME)
public @interface Range {
    /**
     * Sets the caption used before translation of the field label.
     *
     * @return the nonblank field caption of at most 128 UTF-16 units, or an empty string to use the
     *         component name
     */
    String label() default "";

    /**
     * Sets the smallest value that the editor accepts.
     *
     * @return the inclusive lower bound, which must not exceed {@link #max()}
     */
    int min();

    /**
     * Sets the largest value that the editor accepts.
     *
     * @return the inclusive upper bound, which must be at least {@link #min()}
     */
    int max();

    /**
     * Configures spinner adjustments. Page keys move by ten steps.
     * The processor rejects nonpositive steps and custom steps on sliders.
     *
     * @return positive spinner increment, defaulting to one
     */
    int step() default 1;

    /**
     * Selects the interaction used to change the value.
     *
     * @return the integer control presentation, defaulting to a spinner
     */
    RangeKind kind() default RangeKind.SPINNER;
}
