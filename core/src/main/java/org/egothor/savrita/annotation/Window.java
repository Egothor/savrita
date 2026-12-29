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
import org.egothor.savrita.ui.Controls;

/**
 * Generates a window opener for a public {@link Region}.
 *
 * <p>The companion appends {@code Window} to the owner's name. Pass a fresh owner
 * instance to its {@code open} method. Requested coordinates are zero-based, and
 * each far edge must be at most 65,536. The initial area must not exceed
 * 65,536 cells. Each dimension must lie within its declared resize bounds.
 *
 * <p>Buttons declared by {@link Action} require a vertical split. The generated bar
 * uses {@link #bar()} and a gap with the same ID followed by {@code -gap}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface Window {
    /**
     * Supplies the caption displayed at the top of the frame.
     *
     * @return the nonblank upper frame caption of at most 128 UTF-16 units
     */
    String title();

    /**
     * Sets the initial horizontal position in screen cells.
     *
     * @return the zero-based left column of the requested window
     */
    int x() default 2;

    /**
     * Sets the initial vertical position in screen cells.
     *
     * @return the zero-based top row of the requested window
     */
    int y() default 1;

    /**
     * Sets the initial horizontal allocation of the window.
     *
     * @return the initial width in terminal cells, between {@link #minWidth()} and {@link #maxWidth()} inclusive
     */
    int width();

    /**
     * Sets the initial vertical allocation of the window.
     *
     * @return the initial height in terminal rows, between {@link #minHeight()} and {@link #maxHeight()} inclusive
     */
    int height();

    /**
     * Controls interactive repositioning of the window.
     *
     * @return whether the user can move the window
     */
    boolean movable() default true;

    /**
     * Controls manual resizing independently of the zoom gesture.
     *
     * @return whether the user can resize the window within the declared bounds independently of zoom
     */
    boolean resizable() default true;

    /**
     * Enables the window zoom gesture.
     *
     * @return whether the user can zoom the window
     */
    boolean zoomable() default true;

    /**
     * Limits horizontal contraction during interactive resizing.
     *
     * @return the minimum width in cells, from 1 through the initial {@link #width()}
     */
    int minWidth() default 1;

    /**
     * Limits vertical contraction during interactive resizing.
     *
     * @return the minimum height in rows, from 1 through the initial {@link #height()}
     */
    int minHeight() default 1;

    /**
     * Limits horizontal expansion during interactive resizing.
     *
     * @return the maximum width in cells, from the initial {@link #width()} through 65,536
     */
    int maxWidth() default 65536;

    /**
     * Limits vertical expansion during interactive resizing.
     *
     * @return the maximum height in rows, from the initial {@link #height()} through 65,536
     */
    int maxHeight() default 65536;

    /**
     * Selects the first keyboard target when the window opens.
     *
     * @return the initial focus target ID, or an empty string to select the first available target
     */
    String focus() default "";

    /**
     * Supplies a hint in the lower frame.
     *
     * @return the lower frame hint of at most 128 UTF-16 units, or an empty string to omit it
     */
    String footer() default "";

    /**
     * Restricts input to this window while it is active.
     *
     * @return whether the window blocks input to the underlying view tree
     */
    boolean modal() default false;

    /**
     * Names the generated container for window actions.
     *
     * @return the nonblank action bar ID of at most 124 UTF-16 units. The bar and its derived gap ID
     *         must be unique within the tree
     */
    String bar() default "actions";

    /**
     * Places actions below the form or in a column on its right.
     * A vertical bar also reserves the derived form ID ending in {@code -row}.
     *
     * @return orientation of the generated command bar
     */
    Controls.Orientation barOrientation() default Controls.Orientation.HORIZONTAL;
}
