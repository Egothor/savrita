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

package org.egothor.savrita.ui;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Layout vocabulary and detached-tree validation for generated regions.
 * The compiler emits the layout calls and reads each declared part once.
 */
public final class Compose {
    private Compose() {}

    /**
     * Built-in layouts available for annotated regions.
     * The selected layout determines which spacing and alignment options are valid.
     */
    public enum Layout {
        /**
         * Rows, or columns with horizontal enabled.
         * The parent divides its allocation along the selected axis.
         */
        SPLIT,
        /**
         * Pages named by their region IDs unless a tab caption is supplied.
         * Each tab switches to a single child page.
         */
        TABS,
        /**
         * Scrollable content along the configured axis.
         * A track exposes content beyond the allocated viewport.
         */
        SCROLL,
        /**
         * One active page at a time.
         * Switch the active child programmatically without a tab strip.
         */
        STACK,
        /**
         * Wrap children from left to right.
         * The available width determines where each row wraps.
         */
        FLOW,
        /**
         * Equal-width columns in row-major order.
         * A named template can allocate one child across several tracks.
         */
        GRID,
        /**
         * Fixed edges surrounding a flexible center.
         * The center receives the space left by the edge regions.
         */
        DOCK,
        /**
         * Vertical canvas with scroll or page overflow.
         * The overflow policy determines how to reach content below the viewport.
         */
        CANVAS
    }

    /**
     * Checks a named grid without creating controls or allocating a view tree.
     * The processor uses the same rectangular-area rules as the layout engine.
     *
     * @param rows whitespace-separated grid rows, with dots for empty cells
     * @param ids child IDs after applying any group wrappers
     * @throws IllegalArgumentException for invalid dimensions, names or areas
     */
    public static void validateGrid(String[] rows, List<String> ids) {
        new GridAreas(rows, ids);
    }

    /**
     * Defers changes to supplied nodes until a complete tree has been checked.
     * Each generated build creates a fresh instance on the UI owner thread.
     */
    public static final class Pending {
        private final IdentityHashMap<Node, Integer> sizes = new IdentityHashMap<>();
        private final IdentityHashMap<Node, String> captions = new IdentityHashMap<>();

        /**
         * Starts an empty set of pending layout changes for one detached tree.
         */
        public Pending() {}

        /**
         * Reserves a fixed extent after successful validation of the tree.
         *
         * @param node detached part to resize
         * @param cells fixed extent from 1 through 65,536 cells
         * @throws IllegalArgumentException for an invalid extent
         */
        public void allocate(Node node, int cells) {
            if (cells < 1 || cells > 65536) {
                throw new IllegalArgumentException("Invalid fixed extent");
            }
            sizes.put(node, cells);
        }

        /**
         * Defers a page caption without changing the node ID.
         *
         * @param node detached page
         * @param caption nonblank single-line text of at most 128 UTF-16 units
         * @throws IllegalArgumentException for an invalid caption
         */
        public void caption(Node node, String caption) {
            Controls.caption(caption);
            if (caption.indexOf('\n') >= 0 || caption.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Expected a single-line tab caption");
            }
            captions.put(node, caption);
        }

        /**
         * Checks the entire detached tree before applying pending layout changes.
         * All pending targets must belong to this tree. Use once per build.
         *
         * @param tree completed root node
         * @return the same validated tree, ready for transfer to a root
         * @throws IllegalArgumentException for duplicate IDs or views, owned nodes,
         *         missing targets or trees exceeding 256 nodes or 32 levels
         */
        public Node finish(Node tree) {
            HashSet<String> ids = new HashSet<>();
            IdentityHashMap<Node, Boolean> nodes = new IdentityHashMap<>();
            validate(tree, ids, nodes, new IdentityHashMap<>(), 1);
            if (!nodes.keySet().containsAll(sizes.keySet()) || !nodes.keySet().containsAll(captions.keySet())) {
                throw new IllegalArgumentException("Pending changes require nodes in the tree");
            }
            sizes.forEach((node, cells) -> node.size(cells, cells, 0));
            captions.forEach(Node::tabCaption);
            return tree;
        }
    }

    private static void validate(Node node, HashSet<String> ids, IdentityHashMap<Node, Boolean> nodes,
                                 IdentityHashMap<View, Boolean> views, int depth) {
        if (depth > 32 || ids.size() >= 256 || node.owned || !ids.add(node.id)
                || node.view != null && views.put(node.view, true) != null) {
            throw new IllegalArgumentException("Duplicate, owned or oversized component " + node.id);
        }
        nodes.put(node, true);
        for (Node child : node.children) {
            validate(child, ids, nodes, views, depth + 1);
        }
    }
}
