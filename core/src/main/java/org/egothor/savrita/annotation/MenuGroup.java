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
 * Declares a command group on an action owner. Root groups form the application
 * menu or, when selected for context, a window menu. A child group belongs to the
 * submenu opened by its parent command.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.SOURCE)
@Repeatable(MenuGroup.List.class)
public @interface MenuGroup {
    /**
     * Collects the groups declared by one owner.
     */
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.SOURCE)
    @interface List {
        /**
         * Supplies the sibling declarations.
         *
         * @return groups in source order
         */
        MenuGroup[] value();
    }

    /**
     * Identifies the group for {@link Place#group()}.
     *
     * @return nonblank ID unique within the owner, at most 128 UTF-16 units
     */
    String id();

    /**
     * Supplies the fallback heading.
     *
     * @return nonblank caption of at most 128 UTF-16 units. In a main group,
     *         prefix an eligible ASCII letter with {@code ~} to mark the shortcut.
     *         Use {@code ~~} for a literal tilde.
     */
    String label();

    /**
     * Selects a caption from the owner's presentation options.
     *
     * @return translation key or an empty string to use the declared caption
     */
    String resource() default "";

    /**
     * Orders groups at the same menu level.
     *
     * @return unique nonnegative sibling position
     */
    int order();

    /**
     * Opens this main group at its first entry. The letter is independent of
     * the translated caption. Function key aliases and system gestures are reserved.
     *
     * @return unique lowercase ASCII Alt letter present in the caption, or zero
     *         to use its marker if present. A marker must agree with an explicit letter.
     */
    char mnemonic() default '\0';

    /**
     * Links a submenu to a command placed exactly once in the menu tree.
     * Selecting that entry opens the submenu using the command's caption and availability.
     *
     * @return parent command ID or an empty string for a root group
     */
    String parent() default "";

    /**
     * Includes a root group and its descendants in the owning window's context menu.
     *
     * @return whether the root group participates in the window context menu
     */
    boolean context() default false;
}
