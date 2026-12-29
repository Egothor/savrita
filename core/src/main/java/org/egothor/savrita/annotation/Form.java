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
 * Generates a record editor that opens a {@link org.egothor.savrita.ui.Draft}.
 *
 * <p>Annotate an accessible, non-generic record with 1 to 128 components. The
 * processor creates a companion in the same package by appending {@code Form} to
 * the record name. Its {@code open} method accepts a root, a current record and a
 * consumer for the accepted candidate. Use {@link Validate} for cross-field checks.
 *
 * <p>For example, the following record requires a nonblank name and starts with
 * a checkbox for the notification preference.
 *
 * <pre>{@code
 *
 * @Form(title = "Contact")
 * record Contact(@Input(required = true, max = 40) String name, boolean notifyByEmail) {}
 * }</pre>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface Form {
    /**
     * Names the editor before any translation is applied.
     *
     * @return the nonblank window caption, up to 128 UTF-16 units
     */
    String title();

    /**
     * Sets the initial horizontal allocation of the draft window.
     *
     * @return the requested form width in terminal cells, from 12 through 256 inclusive
     */
    int width() default 54;

    /**
     * Sets the initial vertical allocation of the draft window.
     *
     * @return the requested form height in terminal rows, from 5 through 256 inclusive
     */
    int height() default 18;
}
