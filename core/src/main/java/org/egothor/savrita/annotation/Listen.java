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
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Connects an instance method accepting a single event to an existing observation
 * channel. The generated binding registers in ascending order without replay.
 * Attach views before binding. Close the returned handle to stop observing early.
 */
@Repeatable(Listen.Many.class)
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.SOURCE)
public @interface Listen {
    /**
     * Selects the source whose committed transitions reach the handler.
     *
     * @return controller field or parameterless accessor, or empty for the supplied Root
     */
    String source() default "";

    /**
     * Names the observation method on that source or its supported capability.
     *
     * @return public observation method, such as {@code observeText}
     */
    String channel();

    /**
     * Narrows the source to a draft control or a root layout.
     *
     * @return generated draft control ID or scoped root layout ID, empty for the source itself
     */
    String control() default "";

    /**
     * Orders registrations before any startup callback runs.
     *
     * @return registration position, unique among the controller's listeners
     */
    int order() default 0;

    /**
     * Groups explicit registrations on one handler.
     */
    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.SOURCE)
    @interface Many {
        /**
         * Lists the independent links for a shared callback.
         *
         * @return declared registrations
         */
        Listen[] value();
    }
}
