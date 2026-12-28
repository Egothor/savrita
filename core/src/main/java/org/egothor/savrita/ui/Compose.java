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

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import org.egothor.savrita.annotation.Label;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;

/**
 * Builds ordinary nodes from explicitly supplied public instance fields on the UI owner thread.
 * Use a fresh instance for each tree and keep component IDs unique.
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

    private record Member(Field field, Part part, String id) {}
    private record Metadata(Region region, List<Member> members, String error) {}

    private static final ClassValue<Metadata> METADATA = new ClassValue<>() {
        @Override
        protected Metadata computeValue(Class<?> type) {
            try {
                return inspect(type);
            } catch (IllegalArgumentException invalid) {
                return new Metadata(null, List.of(), invalid.getMessage());
            }
        }
    };

    private static Metadata inspect(Class<?> type) {
        Region region = type.getDeclaredAnnotation(Region.class);
        if (region == null || !Modifier.isPublic(type.getModifiers()) || View.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException(type.getName() + " needs a public @Region class separate from View");
        }
        Controls.caption(region.id());
        if (region.horizontal() && region.layout() != Layout.SPLIT && region.layout() != Layout.SCROLL) {
            throw new IllegalArgumentException(type.getName() + " cannot use horizontal pages");
        }
        if (region.layout() != Layout.CANVAS && region.overflow() != Node.Overflow.SCROLL) {
            throw new IllegalArgumentException(type.getName() + " needs a canvas for pagination");
        }
        boolean packed = region.layout() == Layout.GRID || region.layout() == Layout.FLOW;
        boolean named = region.areas().length > 0;
        if (named && region.layout() != Layout.GRID) {
            throw new IllegalArgumentException(type.getName() + " needs a grid for areas");
        }
        if (region.layout() == Layout.GRID && !named ? region.columns() < 1 || region.columns() > 256
                : region.columns() != 0) {
            throw new IllegalArgumentException(type.getName() + " has an invalid column count");
        }
        if (region.horizontalGap() < 0 || region.horizontalGap() > 256
                || region.verticalGap() < 0 || region.verticalGap() > 256
                || !packed && (region.horizontalGap() != 0 || region.verticalGap() != 0)) {
            throw new IllegalArgumentException(type.getName() + " has invalid spacing");
        }
        EnumSet<Node.Dock> positionsInDock = EnumSet.noneOf(Node.Dock.class);
        checkStyle(type.getName(), region.style());
        ArrayList<Member> members = new ArrayList<>();
        HashSet<Integer> positions = new HashSet<>();
        HashSet<String> ids = new HashSet<>();
        ids.add(region.id());
        for (Field field : type.getDeclaredFields()) {
            Part part = field.getDeclaredAnnotation(Part.class);
            if (part == null) {
                continue;
            }
            String name = type.getName() + "." + field.getName();
            if (members.size() == 255) {
                throw new IllegalArgumentException(type.getName() + " exceeds 255 @Part fields");
            }
            if (!Modifier.isPublic(field.getModifiers()) || Modifier.isStatic(field.getModifiers())) {
                throw new IllegalArgumentException(name + " must be a public instance field");
            }
            if (region.layout() == Layout.DOCK ? !positionsInDock.add(part.dock()) : part.dock() != Node.Dock.CENTER) {
                throw new IllegalArgumentException(name + " has an invalid dock position");
            }
            if (part.order() < 0 || !positions.add(part.order())) {
                throw new IllegalArgumentException(name + " needs a unique nonnegative order");
            }
            Class<?> declared = field.getType();
            boolean leaf = View.class.isAssignableFrom(declared);
            boolean nested = declared.isAnnotationPresent(Region.class);
            if (leaf && nested || !leaf && declared != Node.class && !nested) {
                throw new IllegalArgumentException(name + " needs View, Node or @Region type");
            }
            if (!leaf && (!part.id().isEmpty() || part.tab() != -1)
                    || part.tab() < -1 || part.cells() < 0 || part.cells() > 65536) {
                throw new IllegalArgumentException(name + " has invalid ID, tab rank or allocation");
            }
            String id = part.id().isEmpty() ? field.getName() : part.id();
            if (leaf && !ids.add(Controls.caption(id))) {
                throw new IllegalArgumentException(name + " duplicates ID " + id);
            }
            if (declared == Node.class && !part.style().isEmpty()) {
                throw new IllegalArgumentException(name + " must style the supplied node directly");
            }
            checkStyle(name, part.style());
            if (!part.tabCaption().isEmpty()) {
                Controls.caption(part.tabCaption());
                if (region.layout() != Layout.TABS || part.tabCaption().indexOf('\n') >= 0
                        || part.tabCaption().indexOf('\r') >= 0) {
                    throw new IllegalArgumentException(name + " has an invalid tab caption");
                }
            }
            if (!part.label().isEmpty()) {
                Controls.caption(part.label());
            }
            members.add(new Member(field, part, id));
        }
        if (region.layout() == Layout.DOCK && !positionsInDock.contains(Node.Dock.CENTER)) {
            throw new IllegalArgumentException(type.getName() + " needs a center");
        }
        if (members.isEmpty()) {
            throw new IllegalArgumentException(type.getName() + " needs 1–255 @Part fields");
        }
        members.sort(Comparator.comparingInt(member -> member.part.order()));
        return new Metadata(region, List.copyOf(members), null);
    }

    private static void checkStyle(String name, String style) {
        try {
            new org.egothor.savrita.style.Theme.Node("surface", "", style, java.util.Set.of());
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(name + " has invalid style " + style, invalid);
        }
    }

    /**
     * Reads each declared part once and builds a detached tree. A supplied Node
     * is used directly. A labelled part gets a group with ID derived by adding
     * {@code -group} to its node ID. Use fresh component instances per tree.
     *
     * @param screen non-null public annotated screen object
     * @return ordinary tree suitable for a Root or structural replacement
     * @throws IllegalArgumentException for inaccessible, invalid, cyclic, aliased,
     * null, oversized or conflicting declarations
     */
    public static Node build(Object screen) {
        return build(screen, UiOptions.DEFAULT);
    }

    /**
     * Builds a tree with translated group and tab captions.
     *
     * @param screen annotated region
     * @param options caption and shortcut overrides
     * @return composed tree
     */
    public static Node build(Object screen, UiOptions options) {
        IdentityHashMap<Node, Integer> pending = new IdentityHashMap<>();
        IdentityHashMap<Node, String> captions = new IdentityHashMap<>();
        Node tree = build(screen, new IdentityHashMap<>(), pending, captions, 1, options);
        validate(tree, new HashSet<>(), new IdentityHashMap<>(), 1);
        pending.forEach((node, cells) -> node.size(cells, cells, 0));
        captions.forEach(Node::tabCaption);
        return tree;
    }

    private static Node build(Object screen, IdentityHashMap<Object, Boolean> seen,
                              IdentityHashMap<Node, Integer> pending, IdentityHashMap<Node, String> captions, int depth, UiOptions options) {
        if (screen == null || depth > 32 || seen.size() >= 256 || seen.put(screen, true) != null) {
            throw new IllegalArgumentException("Null, cyclic, reused or oversized region");
        }
        Metadata metadata = METADATA.get(screen.getClass());
        if (metadata.error != null) {
            throw new IllegalArgumentException(metadata.error);
        }
        Node[] children = new Node[metadata.members.size()];
        int index = 0;
        for (Member member : metadata.members) {
            Object value;
            try {
                value = member.field.get(screen);
            } catch (IllegalAccessException inaccessible) {
                throw new IllegalArgumentException("Cannot access " + member.field, inaccessible);
            }
            if (value == null) {
                throw new IllegalArgumentException("Null component " + member.field);
            }
            Part part = member.part;
            Node child;
            if (value instanceof View view) {
                child = Node.leaf(member.id, view);
                if (part.tab() >= 0) {
                    child.tabOrder(part.tab());
                }
            } else if (value instanceof Node node) {
                child = node;
            } else {
                child = build(value, seen, pending, captions, depth + 1, options);
            }
            if (!part.style().isEmpty()) {
                child.style(child.type, part.style());
            }
            Label label = member.field.getAnnotation(Label.class);
            if (!part.label().isEmpty() || label != null && !label.value().isEmpty()) {
                String caption = label == null ? part.label() : options.text(label.value(), part.label().isEmpty() ? child.id : part.label());
                child = Node.group(child.id + "-group", caption, child);
            }
            if (!part.tabCaption().isEmpty() || label != null && !label.page().isEmpty()) {
                captions.put(child, label == null ? part.tabCaption() : options.text(label.page(), part.tabCaption().isEmpty() ? child.id : part.tabCaption()));
            }
            if (part.cells() > 0) {
                pending.put(child, part.cells());
            }
            children[index++] = child;
        }
        Region region = metadata.region;
        Node result = switch (region.layout()) {
            case SPLIT -> region.horizontal() ? Node.columns(region.id(), children) : Node.rows(region.id(), children);
            case TABS -> Node.tabs(region.id(), children);
            case STACK -> Node.stack(region.id(), children);
            case SCROLL -> Node.scroll(region.id(), region.horizontal(), children);
            case CANVAS -> Node.canvas(region.id(), region.overflow(), children);
            case FLOW -> Node.flow(region.id(), region.horizontalGap(), region.verticalGap(), children);
            case GRID -> region.areas().length == 0
                    ? Node.grid(region.id(), region.columns(), region.horizontalGap(), region.verticalGap(), children)
                    : Node.grid(region.id(), region.areas(), region.horizontalGap(), region.verticalGap(), children);
            case DOCK -> {
                java.util.EnumMap<Node.Dock, Node> positions = new java.util.EnumMap<>(Node.Dock.class);
                for (int i = 0; i < children.length; i++) {
                    positions.put(metadata.members.get(i).part.dock(), children[i]);
                }
                yield Node.dock(region.id(), positions);
            }
        };
        return region.style().isEmpty() ? result : result.style("split", region.style());
    }

    private static void validate(Node node, HashSet<String> ids, IdentityHashMap<View, Boolean> views, int depth) {
        if (depth > 32 || ids.size() >= 256 || node.owned || !ids.add(node.id)
                || node.view != null && views.put(node.view, true) != null) {
            throw new IllegalArgumentException("Duplicate, owned or oversized component " + node.id);
        }
        for (Node child : node.children) {
            validate(child, ids, views, depth + 1);
        }
    }
}
