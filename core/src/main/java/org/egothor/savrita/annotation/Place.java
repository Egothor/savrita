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

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Positions a shared command within a menu group, button bar or status line.
 * Positions are unique among siblings. A command may appear at several different
 * menu levels and on both other surfaces.
 */
@Target({})
@Retention(RetentionPolicy.SOURCE)
public @interface Place {
    /**
     * Identifies the presentation that receives the command.
     */
    enum Surface {
        /**
         * A menu entry in a named group.
         */
        MENU,
        /**
         * A button in the owning window's action bar.
         */
        BUTTON,
        /**
         * A status shortcut with the command's assigned function key.
         */
        STATUS
    }

    /**
     * Selects the presentation surface.
     *
     * @return the menu, button or status surface
     */
    Surface surface() default Surface.MENU;

    /**
     * Identifies the receiving menu group independently of its caption.
     *
     * @return a declared {@link MenuGroup} ID for menu entries or an empty string otherwise
     */
    String group() default "";

    /**
     * Determines the command's position on the selected surface.
     *
     * @return a unique nonnegative position within the group, button bar or status line
     */
    int order();

    /**
     * Inserts a rule before a noninitial entry in a menu level.
     *
     * @return whether a separator precedes the entry
     */
    boolean separator() default false;

    /**
     * Assigns the window default action when focus defers Enter.
     *
     * @return whether this button is the only primary button in the window
     */
    boolean primary() default false;
}
