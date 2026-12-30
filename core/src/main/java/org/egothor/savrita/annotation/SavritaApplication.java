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
 * Generates an application factory for an existing controller. The controller supplies
 * its content and handlers on the UI owner thread. A region can supply the content
 * directly in canvas and event modes.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.SOURCE)
public @interface SavritaApplication {
    /**
     * Selects the standard application shell.
     */
    enum Mode {
        /**
         * System menu, workspace and status line.
         */
        DESKTOP,
        /**
         * Application menu and supplied content.
         */
        EVENTS,
        /**
         * Host for dialog continuations.
         */
        DIALOGS,
        /**
         * Supplied content without mandatory chrome.
         */
        CANVAS
    }

    /**
     * Chooses the factory that installs the shell.
     *
     * @return application shell
     */
    Mode mode() default Mode.DESKTOP;

    /**
     * Names the application in the system menu.
     *
     * @return public application name for the system heading, or the controller name
     */
    String name() default "";

    /**
     * Supplies the application description displayed by About.
     *
     * @return public description for About
     */
    String about() default "";

    /**
     * Selects a dynamic content factory for an event or canvas shell.
     *
     * @return accessible parameterless Node factory, or empty to use a declared region
     */
    String content() default "";

    /**
     * Identifies the initial focus fallback in the content tree.
     *
     * @return fallback focus ID for supplied content
     */
    String focus() default "";

    /**
     * Includes the normal system commands in an event shell.
     *
     * @return whether an event application includes the system heading
     */
    boolean system() default false;

    /**
     * Selects a catalogue entry when the shell provides a system heading.
     *
     * @return built-in theme ID for a system shell, or empty for its default
     */
    String theme() default "";

    /**
     * Names a startup hook that runs after observer installation.
     *
     * @return accessible instance method accepting Application after registration, or empty
     */
    String start() default "";
}
