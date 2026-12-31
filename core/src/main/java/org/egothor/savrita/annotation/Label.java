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
 * Supplies translation keys for captions in generated companions.
 *
 * <p>Keys resolve through {@link org.egothor.savrita.ui.UiOptions}. Missing translations
 * fall back to the declared captions. Page and group keys must agree across
 * components sharing the same page or group.
 */
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.SOURCE)
public @interface Label {
    /**
     * Overrides the caption associated with the annotated element.
     *
     * @return the translation key for the title, command, field or part label, or an empty string to
     *         use the declared caption
     */
    String value() default "";

    /**
     * Enables tilde markup on a generated record form control after translation.
     *
     * @return true to interpret one mnemonic marker and doubled literal tildes
     */
    boolean mnemonic() default false;

    /**
     * Overrides the tab caption without changing the page identity.
     *
     * @return the translation key for the page or tab caption, or an empty string to use the declared
     *         caption
     */
    String page() default "";

    /**
     * Overrides the heading without changing which components share the group.
     *
     * @return the translation key for the group heading, or an empty string to use the declared caption
     */
    String group() default "";

    /**
     * Overrides the hint displayed in the lower window frame.
     *
     * @return the translation key for the window footer, or an empty string to use the declared caption
     */
    String footer() default "";
}
