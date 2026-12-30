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
import org.egothor.savrita.ui.Compose.Layout;
import org.egothor.savrita.ui.Node;

/**
 * Defines a public class whose {@link Part} members compose a view tree.
 *
 * <p>The generated {@code OwnerRegion.build(owner)} method reads 1 to 255 declared
 * parts in ascending order. Inherited parts are unsupported. Nested regions must
 * be acyclic and each node ID
 * must be unique in the tree. The default layout stacks parts vertically.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.SOURCE)
public @interface Region {
    /**
     * Names the container for composition and navigation.
     *
     * @return the nonblank node identifier of at most 128 UTF-16 units, unique across the tree
     */
    String id();

    /**
     * Controls the orientation of a split layout.
     *
     * @return whether to place parts side by side. Only split and scroll layouts support this option
     */
    boolean horizontal() default false;

    /**
     * Defines the track count for an automatically populated grid.
     *
     * @return the number of automatic grid columns, from 1 through 256. Use zero for a named grid or a
     *         non-grid layout
     */
    int columns() default 0;

    /**
     * Assigns child IDs to grid cells instead of automatic placement.
     *
     * @return the rectangular grid template as whitespace-separated rows of child IDs, with dots for
     *         empty cells. Leave empty unless using a named grid with {@link #columns()} set to zero
     */
    String[] areas() default {};

    /**
     * Sets spacing along the horizontal axis.
     *
     * @return the space between columns in terminal cells, from 0 through 256 for flow and grid
     *         layouts. Other layouts require zero
     */
    int horizontalGap() default 0;

    /**
     * Sets spacing along the vertical axis.
     *
     * @return the space between rows, from 0 through 256 for flow and grid layouts. Other layouts
     *         require zero
     */
    int verticalGap() default 0;

    /**
     * Controls access to content that exceeds a canvas allocation.
     *
     * @return the overflow policy. Scrolling is the default. Only a canvas supports discrete pages
     */
    Node.Overflow overflow() default Node.Overflow.SCROLL;

    /**
     * Selects the layout used to allocate the child views.
     *
     * @return the arrangement of the ordered parts, defaulting to a split
     */
    Layout layout() default Layout.SPLIT;

    /**
     * Applies semantic classes to the container during style resolution.
     *
     * @return the semantic classes applied to the region, or an empty string for no additional classes
     */
    String style() default "";
}
