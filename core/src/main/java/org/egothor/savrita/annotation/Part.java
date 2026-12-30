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
import org.egothor.savrita.ui.Node;

/**
 * Includes an accessible instance field or no-argument accessor in a {@link Region}.
 *
 * <p>Supply a {@link org.egothor.savrita.ui.View}, a {@link Node} or a nested
 * {@link Region} type. Return a fresh, non-null instance for each tree. The generated companion
 * orders siblings by {@link #order()} and rejects duplicate positions or node IDs.
 */
@Target({ElementType.FIELD, ElementType.METHOD})
@Retention(RetentionPolicy.SOURCE)
public @interface Part {
    /**
     * Determines the position of this part among its siblings.
     *
     * @return the unique nonnegative position among the parts of the declaring region
     */
    int order();

    /**
     * Names the generated leaf for focus and invalidation.
     *
     * @return the leaf ID, or an empty string to use the field or method name. Leave this empty for a supplied
     *         node or nested region
     */
    String id() default "";

    /**
     * Wraps the part in a labelled group when a caption is supplied.
     *
     * @return the optional heading of a group wrapping the part. Its node ID is the part ID followed
     *         by {@code -group}
     */
    String label() default "";

    /**
     * Overrides the visible caption of a tab independently of its ID.
     *
     * @return the single-line caption for a direct child of a tab region, or an empty string for the
     *         default caption
     */
    String tabCaption() default "";

    /**
     * Places the part relative to the center of the dock.
     *
     * @return the position within a dock layout. Positions must be unique and include a center. Other
     *         layouts require {@link Node.Dock#CENTER}
     */
    Node.Dock dock() default Node.Dock.CENTER;

    /**
     * Reserves space along the parent layout axis.
     *
     * @return the fixed allocation along the parent axis, from 1 through 65,536 cells, or zero for
     *         normal layout
     */
    int cells() default 0;

    /**
     * Overrides the default order of keyboard focus traversal.
     *
     * @return the nonnegative focus traversal rank of a leaf, or −1 for default traversal. Supplied
     *         nodes and nested regions require −1
     */
    int tab() default -1;

    /**
     * Applies semantic classes during style resolution.
     *
     * @return the semantic classes for a generated leaf or nested region. Style a supplied node
     *         directly and leave this value empty
     */
    String style() default "";
}
