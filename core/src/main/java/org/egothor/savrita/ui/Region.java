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
import java.util.List;
import java.util.Set;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Retained allocation, branch selection and viewport state for one semantic node.
 * Each region belongs to a single root scope and tracks its own visible content.
 */
final class Region {
    static final Rect HIDDEN = new Rect(0, 0, 0, 0);
    final Node node;
    Observation.Target identity;
    Observation.NodeState observed;
    boolean bindingChanged;
    final Region parent;
    final List<Region> children = new ArrayList<>();
    Region active;
    boolean modern;
    Delivery delivery;
    private Delivery.Signal<Observation.TabChange> tabs;
    private Delivery.Signal<Observation.StackChange> stacks;
    private Delivery.Signal<Observation.DividerChange> dividers;
    private int allocatedDivider = -1;
    private Observation.Cause dividerCause;
    private Delivery.Signal<Observation.ScrollChange> scrolls;
    private Observation.Viewport lastRange;
    private int extent;
    private int span;

    Observation.Subscription observeTabs(java.util.function.Consumer<Observation.TabChange> listener) {
        if (tabs == null) {
            tabs = new Delivery.Signal<>(delivery);
        }
        return tabs.subscribe(listener);
    }

    Observation.Subscription observeScroll(java.util.function.Consumer<Observation.ScrollChange> listener) {
        if (scrolls == null || !scrolls.active()) {
            scrolls = new Delivery.Signal<>(delivery);
            lastRange = range();
        }
        return scrolls.subscribe(listener);
    }

    Observation.Subscription observeStack(java.util.function.Consumer<Observation.StackChange> listener) {
        if (stacks == null) {
            stacks = new Delivery.Signal<>(delivery);
        }
        return stacks.subscribe(listener);
    }

    Observation.Subscription observeDivider(java.util.function.Consumer<Observation.DividerChange> listener) {
        if (dividers == null) {
            dividers = new Delivery.Signal<>(delivery);
        }
        return dividers.subscribe(listener);
    }

    void retireNavigation() {
        if (stacks != null) {
            stacks.retire();
        }
        if (dividers != null) {
            dividers.retire();
        }
        if (tabs != null) {
            tabs.retire();
        }
        if (scrolls != null) {
            scrolls.retire();
        }
    }

    Observation.Target activeId() {
        return active == null ? null : active.identity;
    }

    void selectPage(Region next) {
        if (next != active) {
            Observation.Target before = activeId();
            active = next;
            if (tabs != null && tabs.active()) {
                tabs.emit(new Observation.TabSelection(identity, before, activeId(), delivery.cause()));
            }
            if (stacks != null && stacks.active()) {
                stacks.emit(new Observation.StackChange(identity, before, activeId(), delivery.cause()));
            }
        }
    }

    void availability(boolean before, boolean shownBefore, Observation.Cause cause) {
        if (parent != null && parent.tabs != null && parent.tabs.active()) {
            parent.tabs.emit(new Observation.TabAvailability(parent.identity, identity, before, shownBefore,
                    enabled, shown, cause));
        }
    }

    Observation.Viewport range() {
        return new Observation.Viewport(extent, span, Math.min(offset, maximum), maximum);
    }

    void reportScroll() {
        if (scrolls != null && scrolls.active()) {
            Observation.Viewport next = range();
            if (!next.equals(lastRange)) {
                Observation.Viewport before = lastRange;
                lastRange = next;
                gesture(ScrollBar.Kind.RANGE, before, next);
            }
        }
    }

    void gesture(ScrollBar.Kind kind) {
        if (scrolls != null && scrolls.active()) {
            gesture(kind, lastRange, lastRange);
        }
    }

    private void gesture(ScrollBar.Kind kind, Observation.Viewport before, Observation.Viewport after) {
        ScrollBar.Axis axis = node.horizontal ? ScrollBar.Axis.HORIZONTAL : ScrollBar.Axis.VERTICAL;
        scrolls.emit(new Observation.ScrollChange(identity, axis, kind, before, after, delivery.cause()));
    }
    boolean asciiLayout;
    boolean shown = true;
    boolean enabled = true;
    int index = -1;
    int offset;
    int maximum;
    int subtreeEnd;
    boolean scrollStop;
    Rect box = HIDDEN;
    Rect content = HIDDEN;
    Rect track = HIDDEN;
    private Rect allocation = HIDDEN;
    private Rect inner = HIDDEN;
    private Rect logicalTrack = HIDDEN;
    Theme.Style style;
    Surface.Border border = Surface.Border.PLAIN;
    private boolean foregroundWindow;
    private int divider = -1;
    private Layout.Variant minimum;
    private List<Rect> separators = List.of();
    private List<Region> selected = List.of();
    private int pinnedHeadings;
    private int firstHeading;
    private int nextHeading;
    private boolean overflow;
    private MenuBarLayout.Label caption;
    private List<Region> visible = List.of();
    private int shiftX;
    private int shiftY;

    Region(Node node, Region parent) {
        this.node = node;
        this.parent = parent;
    }

    // Only opted-in foreground surfaces compare their fill with the owning surface.
    Theme.Style backdrop;
    private boolean fallbackBoundary;
    boolean compactBoundary;
    boolean titled;
    boolean frameless;
    private boolean monoBand;

    private Theme.Style style(Theme theme, Set<String> states) {
        String classes = titled && node.cssClass.length() <= 121 && !node.cssClass.equals("window")
                && !node.cssClass.equals("dialog") ? node.cssClass + " window" : node.cssClass;
        Theme.Style resolved = theme.resolve(new Theme.Node(node.type, node.id, classes, states),
                parent == null ? null : parent.style);
        boolean border = !frameless && !compactBoundary && (fallbackBoundary || resolved.border());
        if (border == resolved.border() && !compactBoundary && !monoBand) {
            return resolved;
        }
        // A clipped popup can have just one available line. Keep its selectable row.
        int attributes = compactBoundary || monoBand ? resolved.attributes() | 4 : resolved.attributes();
        return new Theme.Style(resolved.foreground(), resolved.background(), resolved.fill(), attributes,
                resolved.padding(), resolved.separation(), resolved.gap(), border, resolved.borderColor(),
                resolved.shadow(), resolved.disabled(), resolved.textBackground());
    }

    boolean clipped() {
        return content.width() < inner.width() || content.height() < inner.height();
    }

    boolean visible() {
        return usable(content);
    }

    private static boolean usable(Rect rect) {
        return rect.width() > 0 && rect.height() > 0;
    }

    boolean enabled() {
        for (Region region = this; region != null; region = region.parent) {
            if (!region.shown || !region.enabled) {
                return false;
            }
        }
        return true;
    }

    boolean focusable() {
        return enabled() && (scrollStop || node.kind == Node.Kind.DIVIDER || node.kind == Node.Kind.TABS && children.stream().anyMatch(child -> child.shown && child.enabled)
                || node.view != null && node.view.focusable());
    }

    boolean hit(int x, int y) {
        return contains(content, x, y);
    }

    static boolean contains(Rect rect, int x, int y) {
        return x >= rect.x() && x < rect.x() + rect.width()
                && y >= rect.y() && y < rect.y() + rect.height();
    }

    boolean pages() {
        return node.kind == Node.Kind.STACK || node.kind == Node.Kind.TABS;
    }

    boolean select() {
        boolean changed = false;
        for (Region child = this; child.parent != null; child = child.parent) {
            Region owner = child.parent;
            if (owner.active != child && (owner.pages() || !owner.node.variants.isEmpty())) {
                changed = true;
            }
            owner.selectPage(child);
        }
        return changed;
    }

    private int heading() {
        return node.kind == Node.Kind.GROUP || node.kind == Node.Kind.TABS ? 1 : 0;
    }

    boolean bordered() {
        return style != null && style.border();
    }

    boolean foreground(boolean active) {
        if (foregroundWindow == active || !titled && !"window".equals(node.cssClass)) {
            return false;
        }
        foregroundWindow = active;
        return true;
    }

    void measure(Theme theme, Palette palette) {
        fallbackBoundary = false;
        monoBand = modern && (palette == Palette.MONO || palette == Palette.UNKNOWN)
                && ("menubar".equals(node.cssClass) || "footer".equals(node.cssClass));
        Set<String> states = parent == null && (titled || "window".equals(node.cssClass))
                ? Set.of(foregroundWindow ? "selected" : "disabled") : Set.of();
        style = style(theme, states);
        if (!frameless && !style.border() && (titled || backdrop != null && (backdrop.textBackground() || style.textBackground()
                || !Surface.distinct(palette, backdrop, style)))) {
            fallbackBoundary = true;
            style = style(theme, states);
        }
        if (node.view != null) {
            minimum = node.view.measure();
            return;
        }
        for (Region child : children) {
            if (child.shown) {
                child.modern = modern;
                child.asciiLayout = asciiLayout;
                child.measure(theme, palette);
            }
        }
        if (node.minimumCaptionLength > 0) {
            minimum = new Layout.Variant(1, 1, Set.of());
            return;
        }
        if (node.kind == Node.Kind.GRID || node.kind == Node.Kind.FLOW || node.kind == Node.Kind.DOCK) {
            minimum = Arrangement.measure(node, children.stream().filter(child -> child.shown).toList());
            return;
        }
        if (!node.variants.isEmpty()) {
            Node.Variant compact = node.variants.getLast();
            minimum = required(compact, selection(compact), palette);
            return;
        }
        int axis = 0;
        int cross = 0;
        Region previous = null;
        for (Region child : children) {
            if (!child.shown) {
                continue;
            }
            int size = child.part(node.horizontal).minimum();
            if (pages()) {
                axis = Math.max(axis, size);
            } else {
                if (previous != null) {
                    axis += gap(previous, child, palette);
                }
                axis += size;
            }
            cross = Math.max(cross, child.size(!node.horizontal) + Surface.overhead(child.style));
            previous = child;
        }
        if (node.kind == Node.Kind.SCROLL) {
            axis = 1;
            cross = Math.min(2, cross + 1);
        }
        minimum = new Layout.Variant(node.horizontal ? axis : cross,
                (node.horizontal ? cross : axis) + heading(), Set.of());
    }

    int size(boolean horizontal) {
        return Math.min(65536, horizontal ? minimum.width() : minimum.height());
    }

    Layout.Part part(boolean horizontal) {
        int edges = Surface.overhead(style);
        if (node.part != null) {
            return new Layout.Part(node.part.minimum() + edges, node.part.preferred() + edges, node.part.weight());
        }
        int cells = size(horizontal) + edges;
        if (horizontal && node.view instanceof Controls.NumberField number) {
            return new Layout.Part(cells, Math.max(cells, number.preferredWidth() + edges), 1);
        }
        return new Layout.Part(cells, cells, 1);
    }

    private int gap(Region a, Region b, Palette palette) {
        return Surface.separation(palette, style, a.style, b.style);
    }

    private List<Region> selection(Node.Variant variant) {
        if (variant.children().getFirst() == -1) {
            if (active != null && active.shown) {
                return List.of(active);
            }
            return children.stream().filter(child -> child.shown).limit(1).toList();
        }
        return variant.children().stream().map(children::get).filter(child -> child.shown).toList();
    }

    private Layout.Variant required(Node.Variant variant, List<Region> chosen, Palette palette) {
        int axis = 0;
        int cross = 0;
        Region previous = null;
        for (Region child : chosen) {
            if (previous != null) {
                axis += gap(previous, child, palette);
            }
            int edges = Surface.overhead(child.style);
            axis += edges;
            cross = Math.max(cross, edges);
            previous = child;
        }
        Layout.Variant limit = variant.minimum();
        return new Layout.Variant(limit.width() + (node.horizontal ? axis : cross),
                limit.height() + (node.horizontal ? cross : axis), limit.actions());
    }

    private List<Region> choose(Palette palette) {
        if (pages()) {
            if (active == null || !active.shown || !active.enabled) {
                selectPage(children.stream().filter(child -> child.shown && child.enabled).findFirst().orElse(null));
            }
            return active == null ? List.of() : List.of(active);
        }
        if (node.variants.isEmpty()) {
            return children.stream().filter(child -> child.shown).toList();
        }
        List<Region> choice = List.of();
        for (Node.Variant variant : node.variants) {
            choice = selection(variant);
            Layout.Variant limit = required(variant, choice, palette);
            if (inner.width() >= limit.width() && inner.height() >= limit.height()) {
                break;
            }
        }
        return choice;
    }

    void arrange(Rect space, Palette palette, List<Region> order) {
        allocation = space;
        inner = shown ? Surface.content(space, style) : HIDDEN;
        separators = List.of();
        selected = List.of();
        logicalTrack = HIDDEN;
        maximum = 0;
        extent = 0;
        span = 0;
        if (!shown || !usable(inner)) {
            return;
        }
        if (node.view != null || node.kind == Node.Kind.TABS) {
            if (enabled()) {
                order.add(this);
            }
            if (node.view != null) {
                return;
            }
        }
        selected = choose(palette);
        if (selected.isEmpty()) {
            overflow = false;
            return;
        }
        Rect body = inner.below(heading());
        if (node.minimumCaptionLength > 0) {
            arrangeHeadings(body, palette, order);
            return;
        }
        if (node.kind == Node.Kind.FLOW || node.kind == Node.Kind.GRID || node.kind == Node.Kind.DOCK) {
            List<Rect> allocations;
            if (node.kind == Node.Kind.FLOW) {
                allocations = new ArrayList<>(selected.size());
                Arrangement.flow(node, selected, body, allocations);
            } else if (node.kind == Node.Kind.GRID) {
                allocations = Arrangement.grid(node, selected, body);
            } else {
                allocations = Arrangement.dock(node, selected, body);
            }
            for (int i = 0; i < selected.size(); i++) {
                selected.get(i).arrange(allocations.get(i), palette, order);
            }
            return;
        }
        if (node.kind == Node.Kind.DIVIDER && selected.size() == 2) {
            int length = node.horizontal ? body.width() : body.height();
            int available = Math.max(0, length - 1);
            int position = allocation(divider, available);
            if (allocatedDivider >= 0 && position != allocatedDivider && dividers != null && dividers.active()) {
                ScrollBar.Axis axis = node.horizontal ? ScrollBar.Axis.HORIZONTAL : ScrollBar.Axis.VERTICAL;
                dividers.emit(new Observation.DividerChange(identity, axis, allocatedDivider, position,
                        dividerCause == null ? delivery.cause() : dividerCause));
            }
            allocatedDivider = position;
            dividerCause = null;
            Rect[] pair = node.horizontal ? body.split(position) : new Rect[]{body.top(position), body.below(position)};
            logicalTrack = node.horizontal ? pair[1].split(1)[0] : pair[1].top(1);
            if (enabled()) {
                order.add(this);
            }
            selected.getFirst().arrange(pair[0], palette, order);
            selected.getLast().arrange(node.horizontal ? pair[1].split(1)[1] : pair[1].below(1), palette, order);
            subtreeEnd = order.size();
            return;
        }
        if (pages()) {
            active.arrange(body, palette, order);
            return;
        }
        ArrayList<Layout.Part> parts = new ArrayList<>(selected.size());
        ArrayList<Integer> gaps = new ArrayList<>(selected.size() - 1);
        Region previous = null;
        int extent = 0;
        for (Region child : selected) {
            Layout.Part part = childPart(child, body.width(), palette);
            parts.add(part);
            extent += part.minimum();
            if (previous != null) {
                int gap = gap(previous, child, palette);
                gaps.add(gap);
                extent += gap;
            }
            previous = child;
        }
        if (!node.horizontal && style.separation().equals("adaptive")) {
            int top = selected.getFirst().node.action() ? 1 : 0;
            Region last = selected.getLast();
            int bottom = last.node.action() && !last.style.shadow() ? 1 : 0;
            int extra = relax(body.height() - extent - top - bottom, parts, gaps);
            if (extra >= 0) {
                body = body.below(top).top(body.height() - top - bottom);
                extent += extra;
            }
        }
        if (node.kind == Node.Kind.SCROLL) {
            if (!node.horizontal && node.overflow == Node.Overflow.SCROLL
                    && extent > body.height() && body.width() > 1) {
                // A vertical track takes a column, which can add another wrapped row.
                for (int i = 0; i < selected.size(); i++) {
                    Region child = selected.get(i);
                    if (child.node.kind == Node.Kind.FLOW && child.node.part == null) {
                        Layout.Part adjusted = childPart(child, body.width() - 1, palette);
                        extent += adjusted.minimum() - parts.set(i, adjusted).minimum();
                    }
                }
            }
            body = viewport(body, extent);
            if (maximum > 0 && enabled()) {
                order.add(this);
            }
        }
        List<Rect> allocations = Layout.arrange(body, node.horizontal, parts, gaps);
        separators = new ArrayList<>(gaps.size());
        for (int i = 0; i < selected.size(); i++) {
            Rect pane = allocations.get(i);
            selected.get(i).arrange(pane, palette, order);
            if (i < gaps.size() && gaps.get(i) > 0) {
                Rect remainder = node.horizontal ? body.split(pane.x() + pane.width() - body.x())[1]
                        : body.below(pane.y() + pane.height() - body.y());
                separators.add(node.horizontal ? remainder.split(gaps.get(i))[0] : remainder.top(gaps.get(i)));
            }
        }
        subtreeEnd = order.size();
    }

    private int relax(int spare, List<Layout.Part> parts, List<Integer> gaps) {
        int needed = 0;
        for (int i = 0; i < selected.size(); i++) {
            Region child = selected.get(i);
            if (i > 0 && needsGap(selected.get(i - 1), child)) {
                needed++;
            }
            if (child.node.view != null && child.style.shadow() && parts.get(i).minimum() == 1) {
                needed++;
            }
        }
        if (spare < needed) {
            return -1;
        }
        for (int i = 0; i < selected.size(); i++) {
            Region child = selected.get(i);
            if (i > 0 && needsGap(selected.get(i - 1), child)) {
                gaps.set(i - 1, 1);
            }
            if (child.node.view != null && child.style.shadow() && parts.get(i).minimum() == 1) {
                parts.set(i, new Layout.Part(2, 2, 0));
            }
        }
        return needed;
    }

    private static boolean needsGap(Region before, Region after) {
        return before.singleLine() || after.singleLine() || after.node.action()
                || !before.style.shadow() && before.node.action();
    }

    private boolean singleLine() {
        return node.view instanceof Controls.Field field && !field.scrollbars
                || node.view instanceof Controls.Choice choice && choice.combo();
    }

    private Layout.Part childPart(Region child, int availableWidth, Palette palette) {
        if (node.horizontal || child.node.kind != Node.Kind.FLOW || child.node.part != null) {
            Layout.Part part = child.part(node.horizontal);
            if (!node.horizontal && child.node.action() && child.style.shadow() && part.minimum() == 1) {
                return new Layout.Part(1, Math.max(2, part.preferred()), part.weight());
            }
            return part;
        }
        int edges = Surface.overhead(child.style);
        int width = Math.max(0, availableWidth - edges);
        int height = Arrangement.flow(child.node, child.choose(palette), new Rect(0, 0, width, 0), null) + edges;
        return new Layout.Part(height, height, 0);
    }

    private Rect viewport(Rect body, int extent) {
        this.extent = extent;
        int length = node.horizontal ? body.width() : body.height();
        maximum = Math.max(0, extent - length);
        offset = Math.min(maximum, offset);
        if (maximum == 0) {
            span = length;
            return body;
        }
        if (node.overflow == Node.Overflow.PAGES) {
            int height = Math.max(1, body.height() - 1);
            if (body.height() > 1) {
                logicalTrack = body.below(height);
            }
            span = height;
            maximum = (extent - 1) / height * height;
            offset = Math.min(maximum, offset / height * height);
            return new Rect(body.x(), body.y(), body.width(), extent);
        }
        span = length;
        if (node.horizontal) {
            int height = body.height() > 1 ? body.height() - 1 : body.height();
            logicalTrack = body.below(height);
            return new Rect(body.x(), body.y(), extent, height);
        }
        int width = body.width() > 1 ? body.width() - 1 : body.width();
        logicalTrack = body.split(width)[1];
        return new Rect(body.x(), body.y(), width, extent);
    }

    private void arrangeHeadings(Rect body, Palette palette, List<Region> order) {
        pinnedHeadings = 0;
        Region leading = selected.getFirst();
        if (((Controls.Menu) leading.node.view).system()) {
            int width = Math.min(3, body.width() - (selected.size() > 1 ? 1 : 0));
            // At one cell the arrow shares the system menu's keyboard anchor.
            leading.arrange(body.split(Math.max(1, width))[0], palette, order);
            body = body.split(width)[1];
            pinnedHeadings = 1;
        }
        List<Controls.Menu.Caption> captions = selected.stream().skip(pinnedHeadings)
                .map(child -> ((Controls.Menu) child.node.view).barCaption()).toList();
        overflow = captions.size() > 1 && !MenuBarLayout.fits(captions, node.minimumCaptionLength,
                body.width(), asciiLayout);
        if (captions.isEmpty()) {
            return;
        }
        if (!overflow || firstHeading >= captions.size()) {
            firstHeading = 0;
        }
        List<MenuBarLayout.Label> page = MenuBarLayout.arrange(captions, node.minimumCaptionLength,
                body.width(), firstHeading, asciiLayout);
        // With only the arrow visible, retain a one-cell anchor for the current
        // heading so keyboard activation and popup placement still work.
        if (page.isEmpty()) {
            page = List.of(new MenuBarLayout.Label("", -1, 1));
        }
        nextHeading = firstHeading + page.size();
        int x = body.x();
        for (int i = pinnedHeadings; i < selected.size(); i++) {
            Region child = selected.get(i);
            int position = i - pinnedHeadings - firstHeading;
            if (position < 0 || position >= page.size()) {
                child.arrange(HIDDEN, palette, order);
                if (child.enabled()) {
                    order.add(child);
                }
                continue;
            }
            child.caption = page.get(position);
            int cells = child.caption.cells();
            int left = child.caption.text().isEmpty() && overflow ? body.x() + body.width() - 1 : x;
            child.arrange(new Rect(left, body.y(), cells, 1), palette, order);
            x += cells + 1;
        }
    }

    boolean pagedHeading() {
        return parent != null && parent.overflow && parent.visible() && parent.selected.contains(this);
    }

    boolean revealHeading() {
        if (parent == null || !parent.overflow || !shown) {
            return false;
        }
        int position = parent.selected.indexOf(this) - parent.pinnedHeadings;
        if (position < 0 || position >= parent.firstHeading && position < parent.nextHeading) {
            return false;
        }
        parent.firstHeading = position;
        return true;
    }

    boolean overflowAt(int x, int y) {
        return overflow && hit(x, y) && x == content.x() + content.width() - 1 && y == content.y();
    }

    Region advanceHeadings(Palette palette) {
        firstHeading = nextHeading + pinnedHeadings >= selected.size() ? 0 : nextHeading;
        arrangeHeadings(inner, palette, new ArrayList<>());
        for (int i = firstHeading; i < nextHeading; i++) {
            Region heading = selected.get(i + pinnedHeadings);
            if (heading.focusable()) {
                return heading;
            }
        }
        return null;
    }

    boolean hasOverflow() {
        return overflow;
    }

    private static Rect clip(Rect logical, Rect window, int dx, int dy) {
        int left = Math.max(window.x(), logical.x() + dx);
        int top = Math.max(window.y(), logical.y() + dy);
        int right = Math.min(window.x() + window.width(), logical.x() + dx + logical.width());
        int bottom = Math.min(window.y() + window.height(), logical.y() + dy + logical.height());
        return right <= left || bottom <= top ? HIDDEN : new Rect(left, top, right - left, bottom - top);
    }

    void project(Rect window, int dx, int dy, List<Region> leaves, List<Region> tracks) {
        shiftX = dx;
        shiftY = dy;
        box = clip(allocation, window, dx, dy);
        content = clip(inner, window, dx, dy);
        if (!visible()) {
            return;
        }
        if (node.view != null || node.kind == Node.Kind.TABS) {
            leaves.add(this);
        }
        track = clip(logicalTrack, window, dx, dy);
        if (usable(track) || node.kind == Node.Kind.SCROLL && maximum > 0) {
            tracks.add(this);
        }
        Rect body = clip(inner.below(heading()), window, dx, dy);
        if (usable(track) && node.kind == Node.Kind.SCROLL) {
            body = node.horizontal || node.overflow == Node.Overflow.PAGES
                    ? body.top(track.y() - body.y()) : body.split(track.x() - body.x())[0];
        }
        if (node.horizontal) {
            dx -= offset;
        } else {
            dy -= offset;
        }
        visible = new ArrayList<>();
        for (Region child : selected) {
            if (usable(clip(child.allocation, body, dx, dy))) {
                child.project(body, dx, dy, leaves, tracks);
                visible.add(child);
            }
        }
    }

    boolean reveal() {
        int x = inner.x();
        int y = inner.y();
        boolean changed = false;
        for (Region owner = parent; owner != null; owner = owner.parent) {
            if (owner.node.kind != Node.Kind.SCROLL) {
                continue;
            }
            int start = owner.node.horizontal ? x - owner.inner.x() : y - owner.inner.y();
            int size = owner.node.horizontal ? inner.width() : inner.height();
            int length = owner.length();
            if (length == 0) {
                continue;
            }
            int next = owner.node.overflow == Node.Overflow.PAGES
                    ? start / length * length : Math.clamp(owner.offset, start + Math.min(size, length) - length, start);
            changed |= owner.scroll(next);
            if (owner.node.horizontal) {
                x -= owner.offset;
            } else {
                y -= owner.offset;
            }
        }
        return changed;
    }

    private int length() {
        if (modern) {
            return span;
        }
        return node.horizontal ? inner.width() : node.overflow == Node.Overflow.PAGES && maximum > 0
                ? Math.max(1, inner.height() - 1) : inner.height();
    }

    boolean scroll(int position) {
        int next = Math.clamp(position, 0, maximum);
        if (node.overflow == Node.Overflow.PAGES && maximum > 0) {
            next = next / length() * length();
        }
        if (offset == next) {
            return false;
        }
        offset = next;
        return true;
    }

    boolean scroll(Key key) {
        return switch (key) {
            case HOME -> scroll(0);
            case END -> scroll(maximum);
            case PAGE_UP -> scroll(offset - length());
            case PAGE_DOWN -> scroll(offset + length());
            case UP, WHEEL_UP -> scroll(offset - (node.overflow == Node.Overflow.PAGES ? length() : 1));
            case DOWN, WHEEL_DOWN -> scroll(offset + (node.overflow == Node.Overflow.PAGES ? length() : 1));
            case LEFT -> node.horizontal && scroll(offset - 1);
            case RIGHT -> node.horizontal && scroll(offset + 1);
            default -> false;
        };
    }

    private int inset() {
        return modern && length() >= 4 ? 1 : 0;
    }

    private int thumbSize() {
        return ScrollBar.thumbSize(length() - 2 * inset(), length(), maximum + length());
    }

    private int thumbStart() {
        return inset() + (int) ((long) offset * (length() - 2 * inset() - thumbSize()) / maximum);
    }

    private static int allocation(int request, int available) {
        return Math.clamp(request < 0 ? available / 2 : request,
                available >= 2 ? 1 : 0, available >= 2 ? available - 1 : available);
    }

    int preferredDivider() {
        return divider;
    }

    int effectiveDivider() {
        return allocatedDivider;
    }

    void preferDivider(int position) {
        if (position < -1 || position > 65535) {
            throw new IllegalArgumentException("Invalid divider position");
        }
        if (divider != position) {
            dividerCause = delivery.cause();
            divider = position;
        }
    }

    private void adjustDivider(int position) {
        Rect body = inner.below(heading());
        int available = Math.max(0, (node.horizontal ? body.width() : body.height()) - 1);
        int next = allocation(Math.max(0, position), available);
        if (allocatedDivider >= 0 && next != allocatedDivider) {
            preferDivider(next);
        }
    }

    void divide(int x, int y) {
        adjustDivider(allocatedDivider + trackPosition(x, y));
    }

    boolean divide(Key key) {
        int delta = switch (key) {
            case LEFT, UP -> -1;
            case RIGHT, DOWN -> 1;
            default -> 0;
        };
        if (delta == 0) {
            return false;
        }
        adjustDivider(allocatedDivider + delta);
        return true;
    }

    private int trackPosition(int x, int y) {
        return node.horizontal ? x - logicalTrack.x() - shiftX : y - logicalTrack.y() - shiftY;
    }

    /**
     * Returns the grab point within the thumb, or -1 for a page click.
     *
     * @param x absolute pointer column
     * @param y absolute pointer row
     * @return offset in cells inside the thumb, or -1 outside the thumb
     */
    int grabThumb(int x, int y) {
        if (node.overflow == Node.Overflow.PAGES || maximum == 0) {
            return -1;
        }
        int grab = trackPosition(x, y) - thumbStart();
        return grab >= 0 && grab < thumbSize() ? grab : -1;
    }

    /**
     * Maps the captured thumb to the logical offset, including clipped tracks.
     *
     * @param x absolute pointer column
     * @param y absolute pointer row
     * @param grab original offset inside the thumb in cells
     * @return true if the scroll offset changed
     */
    boolean dragThumb(int x, int y, int grab) {
        int travel = length() - 2 * inset() - thumbSize();
        if (travel <= 0) {
            return false;
        }
        int position = Math.clamp(trackPosition(x, y) - grab - inset(), 0, travel);
        return scroll((int) (((long) position * maximum + travel / 2) / travel));
    }

    boolean trackClick(int x, int y) {
        if (node.overflow == Node.Overflow.PAGES) {
            return scroll(offset + (x < track.x() + track.width() / 2 ? -length() : length()));
        }
        int position = trackPosition(x, y);
        if (inset() > 0 && (position == 0 || position == length() - 1)) {
            return scroll(offset + (position == 0 ? -1 : 1));
        }
        int start = thumbStart();
        if (position < start) {
            return scroll(offset - length());
        }
        return position >= start + thumbSize() && scroll(offset + length());
    }

    boolean switchTab(Key key) {
        int index = children.indexOf(active);
        int step = key == Key.LEFT || key == Key.UP || key == Key.END ? -1 : 1;
        if (key == Key.HOME || key == Key.END) {
            index = step < 0 ? children.size() : -1;
        }
        for (int i = index + step; i >= 0 && i < children.size(); i += step) {
            Region child = children.get(i);
            if (child.shown && child.enabled) {
                selectPage(child);
                return true;
            }
        }
        return false;
    }

    private static String tabLabel(Region page) {
        return " /" + page.node.tabCaption + "\\ ";
    }

    private int firstTab() {
        int index = children.indexOf(active);
        int remaining = content.width();
        if (index < 0) {
            return 0;
        }
        remaining -= Editor.cells(tabLabel(active), asciiLayout);
        while (index > 0) {
            Region before = children.get(index - 1);
            if (before.shown) {
                int width = Editor.cells(tabLabel(before), asciiLayout);
                if (width > remaining) {
                    break;
                }
                remaining -= width;
            }
            index--;
        }
        return index;
    }

    boolean tabClick(int x) {
        int column = content.x();
        for (int i = firstTab(); i < children.size() && column < content.x() + content.width(); i++) {
            Region page = children.get(i);
            if (page.shown) {
                column += Editor.cells(tabLabel(page), asciiLayout);
                if (x < column) {
                    if (!page.enabled) {
                        return false;
                    }
                    selectPage(page);
                    return true;
                }
            }
        }
        return false;
    }

    private void paintHeading(Frame frame, Theme theme, Region focus) {
        if (node.kind == Node.Kind.GROUP) {
            frame.text(content, 0, node.label, Surface.ink(style));
        } else if (node.kind == Node.Kind.TABS) {
            Rect strip = content.top(1);
            String baseline = frame.glyphs().legacy() && frame.profile().ascii() ? "_" : frame.glyph(org.egothor.savrita.render.GlyphSet.Role.HORIZONTAL);
            frame.repeat(strip, baseline, Surface.ink(style));
            int column = 0;
            int first = firstTab();
            int next = first;
            while (next < children.size() && column < content.width()) {
                Region page = children.get(next++);
                if (page.shown) {
                    int width = Editor.cells(tabLabel(page), asciiLayout);
                    Rect area = strip.split(column)[1].split(width)[0];
                    if (frame.visible(area)) {
                        paintTab(frame, theme, focus, page, area, next - 1);
                    }
                    column += width;
                }
            }
            if (first > 0 && children.subList(0, first).stream().anyMatch(page -> page.shown)) {
                frame.text(strip, 0, frame.glyph(org.egothor.savrita.render.GlyphSet.Role.LEFT), Surface.ink(style));
            }
            if (column > content.width() || children.subList(next, children.size()).stream().anyMatch(page -> page.shown)) {
                frame.text(strip, content.width() - 1,
                        frame.glyph(org.egothor.savrita.render.GlyphSet.Role.RIGHT), Surface.ink(style));
            }
        }
    }

    private void paintTab(Frame frame, Theme theme, Region focus, Region page, Rect area, int index) {
        if (modern && node.tabStyle != Node.TabStyle.ANGLED) {
            paintModernTab(frame, theme, focus, page, area);
            return;
        }
        String state = !page.enabled ? "disabled" : page == active ? focus == this ? "focus" : "selected" : "";
        String role = "tab tab" + (index % 4);
        Theme.Style tab = theme.resolve(new Theme.Node("surface", "", role,
                state.isEmpty() ? Set.of() : Set.of(state)), style);
        String caption = page.node.tabCaption;
        int cells = Editor.cells(caption, asciiLayout);
        boolean color = frame.profile().palette() != Palette.MONO && frame.profile().palette() != Palette.UNKNOWN;
        boolean angled = color && !frame.glyphs().ascii(frame.profile()) && !frame.glyphs().basic() && tab.fill() >= 0 && style.fill() >= 0
                && Palette.contrast(frame.profile().palette().map(tab.fill()), frame.profile().palette().map(style.fill())) >= 2;
        if (page == active && !color) {
            frame.text(area, 0, ">", Surface.ink(tab));
        }
        Rect label = area.split(2)[1].split(cells)[0];
        frame.fill(label, Surface.ink(tab));
        frame.text(label, 0, caption, Surface.ink(tab));
        Ink edge = angled
                ? new Ink(tab.fill(), style.fill(), 0, true) : Surface.ink(tab);
        frame.text(area, 1, angled ? "◢" : "/", edge);
        frame.text(area, cells + 2, angled ? "◣" : "\\", edge);
    }

    private void paintModernTab(Frame frame, Theme theme, Region focus, Region page, Rect area) {
        boolean disabled = !page.enabled();
        boolean selected = page == active;
        boolean focused = selected && focus == this;
        Set<String> states = disabled ? Set.of("disabled") : focused ? Set.of("focus", "selected")
                : selected ? Set.of("selected") : Set.of();
        Theme.Style tab = theme.resolve(new Theme.Node("surface", "", "tab", states), style);
        boolean mono = frame.profile().palette() == Palette.MONO || frame.profile().palette() == Palette.UNKNOWN;
        int attributes = tab.attributes();
        if (selected && mono) {
            attributes |= node.tabStyle == Node.TabStyle.UNDERLINE && !disabled ? 2 : 4;
        }
        Ink ink = new Ink(tab.foreground(), tab.fill(), attributes);
        frame.fill(area, ink);
        boolean boxed = node.tabStyle == Node.TabStyle.BOXED;
        String marker = disabled ? "-" : focused ? ">" : selected ? "*" : " ";
        frame.text(area, 0, marker, ink);
        frame.text(area, 1, boxed ? "[" : " ", ink);
        int cells = Editor.cells(page.node.tabCaption, asciiLayout);
        frame.text(area.split(2)[1].split(cells)[0], 0, page.node.tabCaption, ink);
        frame.text(area, cells + 2, boxed ? "]" : " ", ink);
        if (area.width() < cells + 3 && area.width() > 1) {
            frame.text(area, area.width() - 1, frame.glyph(org.egothor.savrita.render.GlyphSet.Role.RIGHT), ink);
        }
    }

    private void paintTrack(Frame frame, Theme theme, Region focus) {
        if (node.overflow == Node.Overflow.PAGES) {
            String label = "< " + (offset / length() + 1) + "/" + (maximum / length() + 1) + " >";
            frame.text(track, Math.max(0, (track.width() - label.length()) / 2), label, Surface.ink(style));
            return;
        }
        int start = thumbStart();
        int end = start + thumbSize();
        int count = node.horizontal ? track.width() : track.height();
        int origin = node.horizontal ? track.x() - logicalTrack.x() - shiftX
                : track.y() - logicalTrack.y() - shiftY;
        // Legacy scroll panels draw both marks on the owning surface.
        ScrollBar.TrackInk inks;
        if (modern) {
            inks = ScrollBar.inks(theme, style, false, !enabled(), focus == this);
        } else {
            Ink surface = Surface.ink(style);
            inks = new ScrollBar.TrackInk(surface, surface);
        }
        for (int i = 0; i < count; i++) {
            Rect cell = node.horizontal ? track.split(i)[1].split(1)[0] : track.below(i).top(1);
            if (frame.visible(cell)) {
                int position = i + origin;
                String glyph = inset() > 0 && (position == 0 || position == length() - 1)
                        ? ScrollBar.endpoint(frame.glyphs(), frame.profile(), node.horizontal, position != 0)
                        : ScrollBar.glyph(frame.glyphs(), frame.profile(), node.horizontal, position, start, end);
                if (maximum == 0 || inset() > 0 && (position == 0 && offset == 0
                        || position == length() - 1 && offset == maximum)) {
                    glyph = " ";
                }
                frame.text(cell, 0, glyph, inks.cell(maximum > 0 && position >= start && position < end));
            }
        }
    }

    void paint(Frame frame, Theme theme, Region focus, Command defaultButton) {
        paint(frame, theme, focus, defaultButton, false);
    }

    void repaintLeaf(Frame frame, Theme theme, Region focus, Command defaultButton) {
        paint(frame, theme, focus, defaultButton, true);
    }

    private Theme.Style paintStyle(Theme theme, Region focus) {
        // An action draws its focus on the face, not on its layout allocation.
        if (!enabled() && node.view != null && (node.view instanceof Controls.NumberField
                || node.view instanceof ScrollBar || node.view instanceof Tree
                || node.view instanceof TextTable || node.view instanceof Virtual || node.view instanceof FilePicker)) {
            return style(theme, Set.of("disabled"));
        }
        if (focus != this || node.action()) {
            return style;
        }
        Theme.Style focused = style(theme, Set.of("focus"));
        // A tab strip owns the focus, but its page is a separate surface.
        // The heading paints its own focus role, so retain the structural fill here.
        return node.view == null && focused.textBackground() ? style : focused;
    }

    private boolean paintsSurface(Theme.Style current) {
        return parent == null || (node.view == null || !current.textBackground())
                && (current.background() != -2 || current.border());
    }

    private void paint(Frame frame, Theme theme, Region focus, Command defaultButton, boolean restoring) {
        if (!shown || !frame.visible(box)) {
            return;
        }
        Theme.Style current = paintStyle(theme, focus);
        if (paintsSurface(current)) {
            Surface.paint(frame, box, current, border);
        } else if (restoring) {
            // Recover the same ink as a full pass, including the ancestor's attributes.
            Region surface = parent;
            Theme.Style base = surface.paintStyle(theme, focus);
            while (!surface.paintsSurface(base)) {
                surface = surface.parent;
                base = surface.paintStyle(theme, focus);
            }
            frame.fill(box, Surface.ink(base));
        }
        if (parent != null && node.view != null && current.textBackground() && current.border()) {
            Surface.paintBorder(frame, box, current, border);
        }
        if (!visible()) {
            return;
        }
        if (node.view != null) {
            if (!frame.visible(content)) {
                return;
            }
            int clippedLeft = content.x() - (inner.x() + shiftX);
            View.Canvas canvas = new View.Canvas(frame, content, theme, current, focus == this,
                    defaultButton, clippedLeft);
            canvas.documentEnabled = enabled();
            canvas.clipped = clipped();
            try {
                if (caption != null) {
                    if (!caption.text().isEmpty()) {
                        ((Controls.Menu) node.view).paintHeading(canvas, caption);
                    }
                } else {
                    node.view.paint(canvas);
                }
            } catch (RuntimeException | Error failure) {
                java.util.logging.Logger.getLogger(Region.class.getName()).warning(() ->
                        "Widget paint failed in " + node.view.getClass().getName() + " at " + content);
                throw failure;
            } finally {
                canvas.expire();
            }
            return;
        }
        paintHeading(frame, theme, focus);
        int dx = shiftX - (node.horizontal ? offset : 0);
        int dy = shiftY - (node.horizontal ? 0 : offset);
        for (Rect separator : separators) {
            if (!style.separation().equals("adaptive")) {
                Surface.divider(frame, clip(separator, content, dx, dy), style, node.horizontal);
            }
        }
        for (Region child : visible) {
            child.paint(frame, theme, focus, defaultButton);
        }
        if (overflow) {
            frame.text(content, content.width() - 1,
                    frame.glyph(org.egothor.savrita.render.GlyphSet.Role.RIGHT), Surface.ink(current));
        }
        if (usable(track) && node.kind == Node.Kind.DIVIDER) {
            Surface.divider(frame, track, current, node.horizontal);
        } else if (usable(track)) {
            paintTrack(frame, theme, focus);
        }
    }
}
