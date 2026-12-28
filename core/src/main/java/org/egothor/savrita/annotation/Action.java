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
import org.egothor.savrita.terminal.FunctionKey;

/**
 * Declares a command dispatched by the generated {@code Actions} companion.
 *
 * <p>Use an accessible instance method returning {@code void}, with no parameters or declared
 * exceptions. The owner supplies the receiver and any {@link #enabledBy()} predicate. On a
 * {@link Window}, the command can also participate in the action bar and context menu.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Action {
    /**
     * Identifies the command independently of its translated caption.
     *
     * @return the nonblank command ID, unique within the owner and at most 128 UTF-16 units long
     */
    String id();

    /**
     * Supplies the caption shared by keyboard hints and menu entries.
     *
     * @return the nonblank command caption of at most 128 UTF-16 units, used as the translation fallback
     */
    String label();

    /**
     * Assigns a keyboard gesture that presentation options may override.
     *
     * @return the function key and its mnemonic, or {@link FunctionKey#NONE} for no shortcut. Mnemonics must
     *         be unique within the owner and cannot use the reserved letters {@code m}, {@code r} or {@code x}
     */
    FunctionKey key() default FunctionKey.NONE;

    /**
     * Adds the command to the generated window action bar.
     *
     * @return whether to include the command in the window action bar
     */
    boolean button() default false;

    /**
     * Designates the primary action for the window when the focused control defers Enter.
     *
     * @return whether Enter invokes this command as the window default. At most one command may be the
     *         default
     */
    boolean defaultButton() default false;

    /**
     * Includes this action in the context menu of its owning window.
     *
     * @return whether the command appears in the window context menu. A context command requires a
     *         nonblank {@link #menu()}
     */
    boolean context() default false;

    /**
     * Assigns a window-local action to the Escape gesture.
     *
     * @return whether Escape invokes this command instead of directly closing the window. Only one
     *         command may handle cancellation
     */
    boolean cancel() default false;

    /**
     * Groups related commands under a common menu heading.
     *
     * @return the menu group caption, or an empty string to omit the command from menus
     */
    String menu() default "";

    /**
     * Determines the order of commands in a generated menu.
     *
     * @return the nonnegative position in the menu group. Commands in the same group must have
     *         distinct positions
     */
    int order() default 0;

    /**
     * Controls whether a bound shortcut appears in the status bar.
     *
     * @return whether to advertise the command in the status bar
     */
    boolean status() default true;

    /**
     * Lets the command recheck availability immediately before invocation.
     *
     * @return the name of an accessible no-argument method returning {@code boolean} without declared
     *         exceptions, or an empty string to keep the command enabled
     */
    String enabledBy() default "";
}
