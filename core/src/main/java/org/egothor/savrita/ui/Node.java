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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Retained semantic node. Configure once before transferring the complete
 * tree to a {@link Root}. IDs and leaf instances are unique within the root.
 * Split children have a single owner and use stable declaration order.
 */
public final class Node {
    enum Kind { SPLIT, GROUP, STACK, TABS, SCROLL, DIVIDER, FLOW, GRID, DOCK }

    /**
     * Positions in a dock. Top and bottom span the entire width.
     * A dock requires one center and permits at most one child at each edge.
     */
    public enum Dock {
        /**
         * Spans the full width above the middle row.
         * The top allocation reduces the height available to the middle row.
         */
        TOP,
        /**
         * Occupies the left edge of the middle row.
         * The sidebar takes space before the center receives its allocation.
         */
        LEFT,
        /**
         * Fills the space between the sidebars.
         * Every dock must contain exactly one center child.
         */
        CENTER,
        /**
         * Occupies the right edge of the middle row.
         * The sidebar reserves space at the trailing edge of the middle row.
         */
        RIGHT,
        /**
         * Spans the full width below the middle row.
         * The bottom allocation reduces the height available to the middle row.
         */
        BOTTOM
    }

    /**
     * How a dynamic canvas presents content taller than its allocation.
     * Choose between continuous movement and discrete page changes.
     */
    public enum Overflow {
        /**
         * Continuous vertical scrolling with a track.
         * The viewport can move by individual rows.
         */
        SCROLL,
        /**
         * Discrete vertical pages with a position indicator.
         * Each navigation step selects another page of the canvas.
         */
        PAGES
    }

    Overflow overflow = Overflow.SCROLL;
    int minimumCaptionLength;
    int columns;
    int horizontalGap;
    int verticalGap;
    List<Dock> docks = List.of();
    GridAreas areas;
    final String id;
    final View view;
    final List<Node> children;
    final boolean horizontal;
    String type;
    String cssClass;
    boolean adaptiveBoundary;
    Layout.Part part;
    List<Variant> variants = List.of();
    Predicate<Input> handler = input -> false;
    Runnable beforeUpdate;
    java.util.function.BooleanSupplier enabledWhen;
    java.util.function.BooleanSupplier visibleWhen;
    boolean owned;
    int wheelStep;
    Kind kind = Kind.SPLIT;
    String label;
    /**
     * Selects the outline of a tab label in current presentation. The available color profile determines
     * how unboxed selection is distinguished.
     */
    public enum TabStyle {
        /**
         * Unboxed selection with an underline on monochrome profiles. Color profiles use the selection
         * style for the unboxed label.
         */
        UNDERLINE,
        /**
         * Bracketed labels. Brackets delimit each tab label.
         */
        BOXED,
        /**
         * Original angled labels. Angled delimiters retain the original tab shape.
         */
        ANGLED
    }

    TabStyle tabStyle = TabStyle.BOXED;
    String tabCaption;
    int tabOrder = Integer.MAX_VALUE;

    private Node(String id, View view, boolean horizontal, List<Node> children) {
        this.id = Controls.caption(id);
        tabCaption = id;
        this.view = view;
        this.horizontal = horizontal;
        this.children = new ArrayList<>(children);
        style(view == null ? "split" : "surface", action() ? "actions" : id);
    }

    boolean action() {
        return view instanceof Button || view instanceof Controls.ActionBar;
    }

    /**
     * Identifies this node within its tree, including before ownership transfer.
     *
     * @return the stable node ID used for focus and layout
     */
    public String id() {
        return id;
    }

    /**
     * Wraps one independent control or custom view.
     *
     * @param id unique nonblank theme identifier of at most 128 UTF-16 units
     * @param view non-null retained view
     * @return configured leaf
     * @throws IllegalArgumentException for an invalid identifier
     * @throws NullPointerException for a null identifier or child
     */
    public static Node leaf(String id, View view) {
        return new Node(id, Objects.requireNonNull(view), false, List.of());
    }

    /**
     * Composes children from top to bottom.
     *
     * @param id unique nonblank theme identifier of at most 128 UTF-16 units
     * @param children one to 256 ordered children
     * @return vertical split
     * @throws IllegalArgumentException for an invalid identifier or child count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node rows(String id, Node... children) {
        return split(id, false, children);
    }

    /**
     * Composes children from left to right.
     *
     * @param id unique nonblank theme identifier of at most 128 UTF-16 units
     * @param children one to 256 ordered children
     * @return horizontal split
     * @throws IllegalArgumentException for an invalid identifier or child count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node columns(String id, Node... children) {
        return split(id, true, children);
    }

    /**
     * Arranges menu leaves in a single responsive row. Captions share the available
     * cells and retain their marked letters. When the minimum captions cannot fit,
     * a right-edge control advances through consecutive pages and wraps to the start.
     * Click it or press Page Down on a closed heading. Left and Right navigate
     * headings, with Right opening a selected submenu first.
     *
     * @param id unique nonblank theme identifier of at most 128 UTF-16 units
     * @param headings one to 256 ordered menu leaves, optionally starting with a fixed system menu
     * @return the bar with a minimum of three meaningful graphemes per caption
     * @throws IllegalArgumentException for an invalid identifier, count or non-menu heading
     * @throws NullPointerException for a null identifier, array or heading
     */
    public static Node menuBar(String id, Node... headings) {
        Node bar = columns(id, headings);
        for (Node heading : bar.children) {
            checkHeading(heading, heading == bar.children.getFirst());
        }
        bar.minimumCaptionLength = 3;
        return bar.style("split", "menubar").size(1, 1, 0);
    }

    static void checkHeading(Node heading, boolean first) {
        if (!(heading.view instanceof Controls.Menu menu) || menu.system() && !first) {
            throw new IllegalArgumentException("Expected menu leaves with the system menu first");
        }
    }

    /**
     * Sets the minimum number of meaningful graphemes retained when compressing
     * each heading. Spaces, ellipses and mnemonic markers do not count. Shorter
     * captions use their full length. A single heading may compress further when
     * even one minimum caption and the overflow control exceed the row width.
     *
     * @param length minimum from 1 to 128
     * @return this bar
     * @throws IllegalArgumentException for a length outside the supported range
     * @throws IllegalStateException on another node or after transfer
     */
    public Node minimumCaptionLength(int length) {
        configurable();
        if (minimumCaptionLength == 0) {
            throw new IllegalStateException("Expected a menu bar");
        }
        if (length < 1 || length > 128) {
            throw new IllegalArgumentException("Expected 1–128 graphemes");
        }
        minimumCaptionLength = length;
        return this;
    }

    /**
     * Wraps children in declaration order. A child's preferred size sets its
     * width, and its measured height sets the row height. Use size on a child
     * to reserve a width when its measured minimum is a single cell.
     *
     * @param id unique region ID
     * @param horizontalGap empty cells between items
     * @param verticalGap empty rows between lines
     * @param children one to 256 ordered items
     * @return wrapping region
     * @throws IllegalArgumentException for invalid counts, ID or gaps outside 0–256
     * @throws NullPointerException for a null identifier or child
     */
    public static Node flow(String id, int horizontalGap, int verticalGap, Node... children) {
        return packed(id, Kind.FLOW, 0, horizontalGap, verticalGap, children);
    }

    /**
     * Arranges children in equal-width columns, filling each row from the left.
     * Child sizes set row heights. Hidden items release their cells.
     *
     * @param id unique region ID
     * @param columns number of columns from 1 to 256
     * @param horizontalGap empty cells between columns
     * @param verticalGap empty rows between rows
     * @param children one to 256 ordered items
     * @return grid region
     * @throws IllegalArgumentException for invalid counts, ID or gaps outside 0–256
     * @throws NullPointerException for a null identifier or child
     */
    public static Node grid(String id, int columns, int horizontalGap, int verticalGap, Node... children) {
        if (columns < 1 || columns > 256) {
            throw new IllegalArgumentException("Expected 1–256 columns");
        }
        return packed(id, Kind.GRID, columns, horizontalGap, verticalGap, children);
    }

    /**
     * Arranges named rectangular areas on equal tracks. Repeating a child ID
     * spans tracks and their internal gaps. A dot leaves a cell empty.
     * Hiding a child retains its slot. Traversal follows child declaration order.
     *
     * @param id unique region ID
     * @param template whitespace-separated child IDs or dots, up to 256 rows and columns
     * @param horizontalGap empty cells between columns, 0 to 256
     * @param verticalGap empty rows between rows, 0 to 256
     * @param children one to 256 children, each occupying one rectangle
     * @return grid region
     * @throws IllegalArgumentException for invalid spacing, dimensions, IDs or nonrectangular areas
     * @throws NullPointerException for null arguments or entries
     */
    public static Node grid(String id, String[] template, int horizontalGap, int verticalGap, Node... children) {
        Node result = packed(id, Kind.GRID, 0, horizontalGap, verticalGap, children);
        result.areas = new GridAreas(template, result.children.stream().map(Node::id).toList());
        return result;
    }

    private static Node packed(String id, Kind kind, int columns, int horizontalGap, int verticalGap,
                               Node[] children) {
        if (horizontalGap < 0 || horizontalGap > 256 || verticalGap < 0 || verticalGap > 256) {
            throw new IllegalArgumentException("Expected gaps of 0–256 cells");
        }
        Node result = rows(id, children);
        result.kind = kind;
        result.columns = columns;
        result.horizontalGap = horizontalGap;
        result.verticalGap = verticalGap;
        return result;
    }

    /**
     * Reserves optional edge regions around a required flexible center.
     * Edge sizes use the child's preferred extent on the corresponding axis.
     *
     * @param id unique region ID
     * @param regions positions mapped to fresh nodes
     * @return dock with deterministic top, left, center, right, bottom traversal
     * @throws IllegalArgumentException for a missing center or invalid ID
     * @throws NullPointerException for null positions or children
     */
    public static Node dock(String id, Map<Dock, Node> regions) {
        EnumMap<Dock, Node> ordered = new EnumMap<>(Dock.class);
        ordered.putAll(regions);
        if (!ordered.containsKey(Dock.CENTER)) {
            throw new IllegalArgumentException("Expected a center region");
        }
        Node result = rows(id, ordered.values().toArray(Node[]::new));
        result.kind = Kind.DOCK;
        result.docks = new ArrayList<>(ordered.keySet());
        return result;
    }

    /**
     * Separates two panes by a keyboard and mouse adjustable one-cell divider.
     *
     * @param id unique region ID
     * @param horizontal true for side-by-side panes
     * @param first leading pane
     * @param second trailing pane
     * @return splittable region with an initial equal division
     */
    public static Node splitPane(String id, boolean horizontal, Node first, Node second) {
        Node node = split(id, horizontal, new Node[]{first, second});
        node.kind = Kind.DIVIDER;
        return node;
    }

    /**
     * Adds a one-row heading above a vertical group.
     *
     * @param id unique region ID
     * @param label nonblank heading up to 128 UTF-16 units
     * @param children one to 256 ordered children
     * @return labelled group
     * @throws IllegalArgumentException for an invalid ID, label or count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node group(String id, String label, Node... children) {
        Node group = rows(id, children);
        group.kind = Kind.GROUP;
        group.label = Controls.caption(label);
        return group;
    }

    /**
     * Shows one child at a time, initially the first. Focusing a descendant
     * or selecting a page through the root activates its branch.
     *
     * @param id unique region ID
     * @param children one to 256 ordered pages
     * @return stack
     * @throws IllegalArgumentException for an invalid ID or count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node stack(String id, Node... children) {
        Node stack = rows(id, children);
        stack.kind = Kind.STACK;
        return stack;
    }

    /**
     * Adds a focusable tab strip to a stack. Page IDs are the default captions.
     * Arrow keys and Home/End select a page. Tab enters the selected page.
     *
     * @param id unique region ID
     * @param pages one to 256 ordered pages
     * @return tabbed region
     * @throws IllegalArgumentException for an invalid ID or count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node tabs(String id, Node... pages) {
        Node tabs = stack(id, pages);
        tabs.kind = Kind.TABS;
        return tabs;
    }

    /**
     * Arranges bounded local children along a scroll axis. Minimum sizes
     * determine the overflowing extent. A one-cell track appears when needed.
     * An overflowing panel without eligible children becomes one keyboard
     * stop for arrows, PageUp/PageDown and Home/End.
     *
     * @param id unique region ID
     * @param horizontal true to scroll columns, false to scroll rows
     * @param children one to 256 ordered children
     * @return scrollable region
     * @throws IllegalArgumentException for an invalid ID or count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node scroll(String id, boolean horizontal, Node... children) {
        Node scroll = split(id, horizontal, children);
        scroll.kind = Kind.SCROLL;
        return scroll;
    }

    /**
     * Routes wheel input anywhere inside this overflowing scroll region to
     * the region before its children, including over whitespace. Zero restores
     * the normal child-first routing. Paged regions advance by one page.
     *
     * @param cells cells per wheel event from 0 to 256
     * @return this scroll region
     * @throws IllegalArgumentException for an invalid step or a non-scroll region
     * @throws IllegalStateException after transfer
     */
    public Node wheelStep(int cells) {
        configurable();
        if (kind != Kind.SCROLL || cells < 0 || cells > 256) {
            throw new IllegalArgumentException("Expected a scroll region and step from 0 to 256");
        }
        wheelStep = cells;
        return this;
    }

    /**
     * Arranges a vertical canvas with a scrollbar when needed.
     *
     * @param id unique region ID
     * @param children one to 256 ordered children
     * @return responsive container
     * @throws IllegalArgumentException for an invalid identifier or child count
     * @throws NullPointerException for a null identifier or child
     */
    public static Node canvas(String id, Node... children) {
        return canvas(id, Overflow.SCROLL, children);
    }

    /**
     * Arranges a vertical canvas with selectable overflow behavior.
     *
     * @param id unique region ID
     * @param overflow scrollbar or discrete pages
     * @param children one to 256 ordered children
     * @return responsive container
     * @throws IllegalArgumentException for an invalid identifier or child count
     * @throws NullPointerException for a null overflow mode
     */
    public static Node canvas(String id, Overflow overflow, Node... children) {
        Node canvas = scroll(id, false, children);
        canvas.overflow = Objects.requireNonNull(overflow);
        return canvas;
    }

    /**
     * Overrides the default traversal priority of a leaf or tab strip.
     * Equal priorities retain depth-first declaration order.
     *
     * @param order nonnegative priority, lower values first
     * @return this node
     * @throws IllegalArgumentException for a negative priority or noninteractive container
     * @throws IllegalStateException after transfer
     */
    public Node tabOrder(int order) {
        configurable();
        if (order < 0 || view == null && kind != Kind.TABS) {
            throw new IllegalArgumentException("Expected a leaf or tab strip and nonnegative order");
        }
        tabOrder = order;
        return this;
    }

    private static Node split(String id, boolean horizontal, Node[] children) {
        if (children.length < 1 || children.length > 256) {
            throw new IllegalArgumentException("Expected 1–256 children");
        }
        return new Node(id, null, horizontal, List.of(children));
    }

    private void configurable() {
        if (owned) {
            throw new IllegalStateException("Tree already transferred");
        }
    }

    /**
     * Overrides the default measured minimum and unit fill weight along the
     * parent's axis. Own padding and border are added by the parent.
     *
     * @param minimum content cells from 0 to 65536
     * @param preferred content cells from minimum to 65536
     * @param weight relative fill weight, 0 to 65536
     * @return this node
     * @throws IllegalArgumentException for invalid sizes or weight
     * @throws IllegalStateException after transfer
     */
    public Node size(int minimum, int preferred, int weight) {
        configurable();
        if (preferred > 65536) {
            throw new IllegalArgumentException("Oversized preference");
        }
        part = new Layout.Part(minimum, preferred, weight);
        return this;
    }

    /**
     * Sets the theme selector. Defaults to split or surface and the ID as class.
     * Command buttons and action bars use the actions class so the button
     * face and its allocation can be styled separately. IDs remain available
     * to ID selectors.
     *
     * @param type theme type
     * @param name theme class list
     * @return this node
     * @throws IllegalArgumentException for invalid names
     * @throws IllegalStateException after transfer
     */
    public Node style(String type, String name) {
        configurable();
        new Theme.Node(type, id, name, Set.of());
        this.type = type;
        cssClass = name;
        return this;
    }

    /**
     * Requests a one-cell frame for a window surface when its effective fill
     * cannot be distinguished from the workspace. Explicit borders still apply.
     *
     * @return this node
     * @throws IllegalStateException after transfer
     */
    public Node adaptiveBoundary() {
        configurable();
        adaptiveBoundary = true;
        return this;
    }

    /**
     * Sets the tab strip style before attachment. Legacy catalogues retain angled labels.
     *
     * @param style requested presentation
     * @return this strip
     * @throws IllegalArgumentException for a non-tab node
     */
    public Node tabStyle(TabStyle style) {
        if (kind != Kind.TABS || owned) {
            throw new IllegalArgumentException("Expected an unattached tab strip");
        }
        tabStyle = Objects.requireNonNull(style);
        return this;
    }

    /**
     * Sets the caption shown when this node is a tab page.
     *
     * @param caption one-line display text independent of the semantic ID
     * @return this node
     * @throws IllegalArgumentException for a blank, multiline or oversized caption
     * @throws IllegalStateException after transfer
     */
    public Node tabCaption(String caption) {
        configurable();
        Controls.caption(caption);
        if (caption.indexOf('\n') >= 0 || caption.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Expected a single-line tab caption");
        }
        tabCaption = caption;
        return this;
    }

    /**
     * Adds a local input scope. Unhandled child events bubble to this handler
     * before reaching the next ancestor or a root binding.
     *
     * @param handler non-null prompt predicate returning true when consumed
     * @return this node
     * @throws IllegalStateException after transfer
     */
    public Node onInput(Predicate<Input> handler) {
        configurable();
        this.handler = Objects.requireNonNull(handler);
        return this;
    }

    /**
     * Local representation descriptor. The minimum includes child content
     * only. Effective child edges and separators are added for each allocation.
     *
     * @param minimum content minimum and essential action IDs
     * @param children distinct zero-based child indices, or {@code -1} for the last
     * focused branch (initially the first child)
     */
    public record Variant(Layout.Variant minimum, List<Integer> children) {
        /**
         * Copies a bounded selection.
         *
         * @throws IllegalArgumentException for invalid indices or count
         */
        public Variant {
            Objects.requireNonNull(minimum);
            if (children.isEmpty() || children.size() > 256 || minimum.actions().size() > 64
                    || minimum.width() > 65536 || minimum.height() > 65536
                    || new HashSet<>(children).size() != children.size()) {
                throw new IllegalArgumentException("Invalid representation");
            }
            children = List.copyOf(children);
            for (int child : children) {
                if (child < 0 && (child != -1 || children.size() != 1)) {
                    throw new IllegalArgumentException("Invalid child index");
                }
            }
        }

        /**
         * Declares a representation using primitive indices.
         *
         * @param minimum content minimum and action IDs
         * @param children child indices or a single -1
         * @throws IllegalArgumentException for invalid indices or count
         */
        public Variant(Layout.Variant minimum, int... children) {
            this(minimum, indices(children));
        }

        private static List<Integer> indices(int[] children) {
            if (children.length > 256) {
                throw new IllegalArgumentException("Too many children");
            }
            ArrayList<Integer> result = new ArrayList<>(children.length);
            for (int child : children) {
                result.add(child);
            }
            return result;
        }
    }

    /**
     * Selects the first locally feasible alternative. All alternatives must
     * expose the same actions. If none fits the final alternative clips.
     *
     * @param choices one to four ordered descriptors on a container
     * @return this node
     * @throws IllegalArgumentException for an invalid selection
     * @throws IllegalStateException after transfer
     */
    public Node variants(Variant... choices) {
        configurable();
        if (view != null || minimumCaptionLength > 0 || kind != Kind.SPLIT || choices.length < 1 || choices.length > 4) {
            throw new IllegalArgumentException("Expected 1–4 split variants");
        }
        for (Variant choice : choices) {
            if (!choice.minimum.actions().equals(choices[0].minimum.actions())) {
                throw new IllegalArgumentException("Inconsistent actions");
            }
            for (int child : choice.children()) {
                if (child >= children.size()) {
                    throw new IllegalArgumentException("Invalid child index");
                }
            }
        }
        variants = List.copyOf(Arrays.asList(choices));
        return this;
    }
}
