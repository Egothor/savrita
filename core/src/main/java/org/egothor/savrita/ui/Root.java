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
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Visibility;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;

/**
 * Session-owned semantic screen. All methods run on the creating UI thread.
 * Transfer this root to {@link Session#run(Screen.Timed, org.egothor.savrita.data.Resources, Session.View)}
 * or explicitly update before presenting each changed snapshot to a fresh frame.
 * Up to sixteen trees share a 256-node, 32-level budget.
 */
public final class Root implements Session.View {
    private static final int MAX_NODES = 256;
    private static final int MAX_DEPTH = 32;
    private final Thread owner = Thread.currentThread();
    // The first scheduled action starts the sole timer worker for this root.
    private final java.util.concurrent.ScheduledThreadPoolExecutor timer =
            new java.util.concurrent.ScheduledThreadPoolExecutor(1,
                    Thread.ofVirtual().name("savrita-live").factory());
    private java.lang.ref.Cleaner.Cleanable timerCleanup;
    private final int minimumWidth;
    private final int minimumHeight;
    private final Scope base;
    private final Map<Screen.Key, Command> bindings = new EnumMap<>(Screen.Key.class);
    private final Map<Character, Command> mnemonics = new HashMap<>();
    private final Set<Character> explicitShortcuts = new HashSet<>();
    private final List<Scope> layers = new ArrayList<>();
    private Scope selected;
    private Rect viewport;
    private int zoomTop;
    private int zoomRight;
    private int zoomBottom;
    private int zoomLeft;
    private List<Rect> geometry = List.of();
    private Set<Integer> shadowIndices = Set.of();
    private List<Visibility> masks = List.of();
    private int builds;
    private char operation;
    private Region captured;
    private int thumbGrab = -1;
    private boolean deferredPress;
    private Rect dragOrigin;
    private TitlePress titlePress;

    // A title click is eligible for a second press only until motion or another action.
    private record TitlePress(Window window, int x, int y, long time) {}
    private int pressX;
    private int pressY;
    private boolean resizing;
    private Theme theme;
    private boolean dirty = true;
    private final List<Damage> changes = new ArrayList<>();
    private List<Damage> painting = List.of();
    private record Damage(Scope scope, Region leaf, Rect area) {}
    private boolean closed;
    private boolean prepared;

    /**
     * Transfers ownership of the tree and selects the declared focus fallback.
     *
     * @param content non-null root node
     * @param fallbackId focusable leaf, tab strip or scroll region ID for initial and fallback focus
     * @param minimumWidth positive minimum usable columns including decoration
     * @param minimumHeight positive minimum usable rows including decoration, with a total area of at most 65,536 cells
     * @param theme non-null skin
     * @throws IllegalArgumentException for invalid limits, aliasing, duplicate IDs,
     * missing focus fallback or an oversized tree
     * @throws NullPointerException for a null tree, fallback ID or theme
     */
    public Root(Node content, String fallbackId, int minimumWidth, int minimumHeight, Theme theme) {
        if (minimumWidth < 1 || minimumHeight < 1 || (long) minimumWidth * minimumHeight > 65536) {
            throw new IllegalArgumentException("Invalid screen minimum");
        }
        this.minimumWidth = minimumWidth;
        this.minimumHeight = minimumHeight;
        this.theme = Objects.requireNonNull(theme);
        base = new Scope(content, Objects.requireNonNull(fallbackId));
        layers.add(base);
        selected = base;
        timer.setRemoveOnCancelPolicy(true);
        base.attach();
    }

    private void live() {
        if (closed || owner != Thread.currentThread()) {
            throw new IllegalStateException("Root closed or wrong thread");
        }
    }

    private Scope scope() {
        return selected;
    }

    /**
     * Compares the available screen cells with the configured minimum dimensions.
     *
     * @param box available rectangle in screen cells
     * @return true if both minimum dimensions fit
     */
    @Override
    public boolean fits(Rect box) {
        return box.width() >= minimumWidth && box.height() >= minimumHeight;
    }

    /**
     * Requests a full update and rechecks focus eligibility in every owned tree.
     *
     * @throws IllegalStateException if the root is closed or the caller is not its owner
     */
    public void invalidate() {
        live();
        dirty = true;
        layers.forEach(layer -> layer.eligibilityChanged = true);
    }

    /**
     * Checks for pending full updates or local damage.
     *
     * @return true if another presentation is needed
     */
    @Override
    public boolean invalidated() {
        return dirty || !changes.isEmpty();
    }

    /**
     * Invalidates a local rectangle without changing layout or focus.
     *
     * @param id active scope leaf identifier
     * @param area local content rectangle, clipped to the allocation
     * @throws IllegalArgumentException for a missing ID or non-leaf
     * @throws NullPointerException for a null rectangle
     * @throws IllegalStateException if the root is closed or the caller is not its owner
     */
    public void invalidate(String id, Rect area) {
        Region leaf = region(id);
        if (leaf.node.view == null) {
            throw new IllegalArgumentException("Expected a leaf");
        }
        damage(scope(), leaf, area);
    }

    private void damage(Scope layer, Region leaf, Rect area) {
        live();
        Objects.requireNonNull(area);
        if (dirty || !layers.contains(layer) || layer.views.get(leaf.node.view) != leaf) {
            return;
        }
        if (changes.size() >= 64) {
            dirty = true;
            changes.clear();
            return;
        }
        Rect content = leaf.content;
        int x = Math.min(content.width(), area.x());
        int y = Math.min(content.height(), area.y());
        int width = Math.min(content.width() - x, area.width());
        int height = Math.min(content.height() - y, area.height());
        if (width > 0 && height > 0) {
            Rect absolute = new Rect(content.x() + x, content.y() + y, width, height);
            changes.add(new Damage(layer, leaf, absolute));
        }
    }

    /**
     * Switches skin while preserving retained controls and selection.
     *
     * @param theme validated skin
     * @throws NullPointerException for a null theme
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public void theme(Theme theme) {
        live();
        this.theme = Objects.requireNonNull(theme);
        if (deferredPress) {
            cancelCapture();
        }
        dirty = true;
    }

    /**
     * Adds one session command after focused and ancestor handlers.
     * Mnemonics, pointer events, wheel steps, text, paste limits, resize and quit
     * remain reserved. A modal blocks these bindings.
     *
     * @param key unreserved keyboard gesture
     * @param command shared action
     * @throws IllegalArgumentException for duplicate or reserved keys
     * @throws NullPointerException for a null command
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public void bind(Screen.Key key, Command command) {
        live();
        Objects.requireNonNull(command);
        if (key == Screen.Key.MNEMONIC || key == Screen.Key.CLICK || key == Screen.Key.DRAG
                || key == Screen.Key.RELEASE || key == Screen.Key.WHEEL_UP
                || key == Screen.Key.WHEEL_DOWN || key == Screen.Key.TEXT || key == Screen.Key.PASTE_LIMIT || key == Screen.Key.RESIZE
                || key == Screen.Key.QUIT || bindings.putIfAbsent(key, command) != null) {
            throw new IllegalArgumentException("Reserved or duplicate binding");
        }
    }


    /**
     * Binds a shared Alt command outside modal scopes. M, R and X are reserved. W cycles open windows before falling back to a binding.
     *
     * @param letter lowercase ASCII letter
     * @param command non-null command
     * @throws IllegalArgumentException for an invalid or duplicate mnemonic
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void mnemonic(char letter, Command command) {
        live();
        if (letter < 'a' || letter > 'z' || "mrx".indexOf(letter) >= 0 || mnemonics.putIfAbsent(letter, Objects.requireNonNull(command)) != null) {
            throw new IllegalArgumentException("Expected a unique lowercase ASCII mnemonic");
        }
    }

    void bindShortcuts(Map<FunctionKey, Command> bindings) {
        live();
        for (FunctionKey key : bindings.keySet()) {
            if (mnemonics.containsKey(key.mnemonic())) {
                throw new IllegalArgumentException("Duplicate mnemonic");
            }
        }
        bindings.forEach((key, command) -> {
            mnemonic(key.mnemonic(), command);
            explicitShortcuts.add(key.mnemonic());
        });
    }

    /**
     * Sets whether a subtree participates in layout and interaction.
     *
     * @param id active scope ID
     * @param visible true to include the subtree
     * @throws IllegalArgumentException for an unknown ID
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void visible(String id, boolean visible) {
        Region region = region(id);
        if (region.shown != visible) {
            region.shown = visible;
            scope().changed();
        }
    }

    /**
     * Enables or disables focus and input throughout a subtree.
     *
     * @param id active scope ID
     * @param enabled true to permit interaction
     * @throws IllegalArgumentException for an unknown ID
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void enabled(String id, boolean enabled) {
        Region region = region(id);
        if (region.enabled != enabled) {
            region.enabled = enabled;
            scope().changed();
        }
    }

    /**
     * Selects a visible enabled stack page. Focus inside the old page moves
     * to the new page's first eligible target on update.
     *
     * @param id stack or tab strip ID
     * @param index zero-based child index
     * @throws IllegalArgumentException for an invalid ID, page or index
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void select(String id, int index) {
        Region container = region(id);
        if (!container.pages() || index < 0 || index >= container.children.size()) {
            throw new IllegalArgumentException("Expected a stack and a valid page index");
        }
        Region page = container.children.get(index);
        if (!page.enabled()) {
            throw new IllegalArgumentException("Page unavailable");
        }
        if (container.active != page) {
            container.active = page;
            scope().changed();
            if (scope().focus != container && inside(scope().focus, container)) {
                scope().focus(scope().first(page));
            }
        }
    }

    /**
     * Moves a local scroll region to an absolute cell offset, clamped to
     * its measured range. Call after the first layout.
     *
     * @param id scroll region ID
     * @param position desired offset in cells
     * @throws IllegalArgumentException for an unknown or non-scrollable ID
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void scroll(String id, int position) {
        Region target = scrollRegion(id);
        if (target.scroll(position)) {
            scope().scrolled(target);
        }
    }

    /**
     * Reads the current local scroll offset.
     *
     * @param id scroll region ID
     * @return zero-based offset in cells
     * @throws IllegalArgumentException for an unknown or non-scrollable ID
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public int offset(String id) {
        return scrollRegion(id).offset;
    }

    private Region scrollRegion(String id) {
        Region region = region(id);
        if (region.node.kind != Node.Kind.SCROLL) {
            throw new IllegalArgumentException("Expected a scroll region");
        }
        return region;
    }

    private Region region(String id) {
        live();
        Region region = scope().regions.get(id);
        if (region == null) {
            throw new IllegalArgumentException("Unknown region: " + id);
        }
        return region;
    }

    private static boolean inside(Region target, Region branch) {
        for (Region ancestor = target; ancestor != null; ancestor = ancestor.parent) {
            if (ancestor == branch) {
                return true;
            }
        }
        return false;
    }

    /**
     * Replaces a subtree in the current scope, including the root if requested.
     * Ownership transfers after structural validation. Removed views close once.
     * A matching eligible ID preserves focus across replacement.
     *
     * @param id existing subtree ID
     * @param replacement fresh tree with unique IDs and views
     * @throws IllegalArgumentException for invalid structure or an unknown ID
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void replace(String id, Node replacement) {
        scope().replace(region(id), Objects.requireNonNull(replacement));
    }

    /**
     * Removes a subtree and closes its views. Use replacement for the root,
     * a variant-managed child or a container's last child.
     *
     * @param id existing child ID
     * @throws IllegalArgumentException for an unknown or required child
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void remove(String id) {
        Region branch = region(id);
        if (branch.parent == null || branch.parent.children.size() == 1 || branch.parent.node.kind == Node.Kind.DIVIDER
                || !branch.parent.node.variants.isEmpty()
                || branch.parent.node.kind == Node.Kind.DOCK
                && branch.parent.node.docks.get(branch.parent.children.indexOf(branch)) == Node.Dock.CENTER) {
            throw new IllegalArgumentException("Replace this required region instead");
        }
        scope().replace(branch, null);
    }

    /**
     * Opens a displayed menu, remembering the previous focus until dismissal.
     *
     * @param id eligible menu leaf ID
     * @throws IllegalArgumentException for an unknown, unavailable or non-menu ID
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void openMenu(String id) {
        Region target = region(id);
        if (!(target.node.view instanceof Controls.Menu menu) || !target.focusable()) {
            throw new IllegalArgumentException("Expected an available menu");
        }
        Scope active = scope();
        if (active.focus != target) {
            Region previous = active.focus;
            active.focus(target);
            active.previous = previous;
        }
        menu.open();
    }

    /**
     * Associates a menu with a region and its descendants. The scope owns
     * the menu until removal or close. Nearest association takes precedence.
     *
     * @param id region ID
     * @param menu fresh menu instance
     * @throws IllegalArgumentException for a duplicate association, owned menu,
     * unknown ID or exhausted node budget
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void context(String id, Controls.Menu menu) {
        Region target = region(id);
        Scope active = scope();
        Objects.requireNonNull(menu);
        if (active.contexts.containsKey(target) || owned(menu) || count() >= MAX_NODES) {
            throw new IllegalArgumentException("Context already bound, owned or over budget");
        }
        Region overlay = new Region(Node.leaf(id, menu), null);
        active.contexts.put(target, overlay);
        active.views.put(menu, overlay);
        menu.attached(this::invalidate);
    }

    /**
     * Opens the nearest context menu for the focused region. The menu
     * temporarily owns all input and restores the underlying focus on close.
     *
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void popup() {
        live();
        Scope active = scope();
        for (Region target = active.focus; target != null; target = target.parent) {
            Region overlay = active.contexts.get(target);
            if (overlay != null && target.enabled()) {
                active.popup = overlay;
                ((Controls.Menu) overlay.node.view).open();
                active.projectionChanged = true;
                return;
            }
        }
    }

    private int count() {
        return layers.stream().mapToInt(Scope::size).sum();
    }

    int traversalBuilds() {
        return scope().traversalBuilds;
    }

    /**
     * Requests a leaf by stable ID within the current focus scope. Activates
     * its ancestor branches for the next update, including compact variants.
     *
     * @param id focusable leaf ID
     * @throws IllegalArgumentException for a missing or noninteractive leaf
     */
    public void focus(String id) {
        live();
        Region target = scope().regions.get(id);
        if (target == null || !target.focusable()) {
            throw new IllegalArgumentException("No such focus target");
        }
        scope().focus(target);
        scope().reveal = true;
        dirty = true;
    }

    /**
     * Activates the base tree below floating windows and requests its local focus.
     *
     * @param id eligible base control ID
     * @throws IllegalStateException when blocked by a modal
     * @throws IllegalArgumentException for an unavailable control
     */
    public void focusBase(String id) {
        live();
        if (scope().modal) {
            throw new IllegalStateException("Modal barrier");
        }
        Region target = base.regions.get(id);
        if (target == null || !target.focusable()) {
            throw new IllegalArgumentException("No such base focus target");
        }
        activate(base);
        focus(id);
    }

    /**
     * Identifies local focus.
     *
     * @return current or requested focus ID, null if no leaf is usable
     */
    public String focused() {
        Region current = scope().focus;
        return current == null ? null : current.node.id;
    }

    private boolean owned(View view) {
        return layers.stream().anyMatch(layer -> layer.views.containsKey(view));
    }

    /**
     * Cycles through floating windows and the base unless blocked by a modal.
     *
     * @throws IllegalStateException for a closed root or a call from another thread
     */
    public void cycleWindows() {
        live();
        if (scope().modal || layers.size() == 1) {
            return;
        }
        if (scope() == base) {
            activate(layers.getLast());
        } else {
            layers.remove(selected);
            layers.add(1, selected);
            activate(base);
        }
    }

    /**
     * Counts the open trees.
     *
     * @return number of live trees including the base
     */
    public int windows() {
        return layers.size();
    }

    /**
     * Counts mask calculations.
     *
     * @return cumulative visibility calculations
     */
    public int visibilityBuilds() {
        return builds;
    }

    /**
     * Counts retained visibility intervals.
     *
     * @return retained exposed row intervals at the last update
     */
    public int intervals() {
        return masks.stream().mapToInt(Visibility::intervals).sum();
    }

    /**
     * Optional mouse targets in a titled window border.
     * Keyboard and programmatic operations remain available independently.
     */
    public enum FrameControl {
        /**
         * Close the window.
         * Activating the target releases the window and its tree.
         */
        CLOSE,
        /**
         * Drag the window using a horizontal arrow or the caption.
         * The pointer gesture changes the requested origin without resizing.
         */
        MOVE,
        /**
         * Drag to change window dimensions.
         * The configured minimum and maximum dimensions constrain the gesture.
         */
        RESIZE,
        /**
         * Toggle between the requested rectangle and the configured zoom area.
         * A second activation restores the previous window bounds.
         */
        ZOOM
    }

    /**
     * A change to requested window geometry, before viewport clipping.
     * Compare the origins and dimensions to distinguish movement from resizing.
     *
     * @param window affected window
     * @param before previous rectangle
     * @param after new rectangle
     * @param zoomed whether the window follows the zoom area after the change
     */
    public record GeometryChange(Window window, Rect before, Rect after, boolean zoomed) {
        /**
         * Compares the origins of the two rectangles.
         *
         * @return whether the origin changed
         */
        public boolean moved() {
            return before.x() != after.x() || before.y() != after.y();
        }

        /**
         * Compares the dimensions of the two rectangles.
         *
         * @return whether the width or height changed
         */
        public boolean resized() {
            return before.width() != after.width() || before.height() != after.height();
        }
    }

    /** Pointer actions on a window frame. */
    public enum FrameAction {
        /** The close icon closed the window. */
        CLOSE,
        /** The move icon started a drag. */
        MOVE,
        /** A resize icon or the corner started a drag. */
        RESIZE,
        /** The zoom icon enlarged or restored the window. */
        ZOOM,
        /** Two presses on the same title bar cell, outside the icons. */
        TITLE_DOUBLE_CLICK
    }

    /**
     * A frame action reported after the built-in response.
     *
     * @param window affected window, already closed for {@link FrameAction#CLOSE}
     * @param action activated target or title gesture
     * @param x absolute column
     * @param y absolute row
     */
    public record FrameEvent(Window window, FrameAction action, int x, int y) {}

    /**
     * Owner-thread handle. Closing removes the tree and releases its views once.
     * The handle retains the last requested geometry after closure.
     */
    public final class Window implements AutoCloseable {
        private Scope layer;
        private Rect finalBounds;
        private final List<Consumer<GeometryChange>> geometryListeners = new ArrayList<>();
        private final List<Consumer<FrameEvent>> frameListeners = new ArrayList<>();

        private Window(Scope layer) {
            this.layer = layer;
        }

        /**
         * Observes actual rectangle changes from pointer, keyboard, placement,
         * limits and zoom. Each changed drag step produces one event.
         *
         * @param listener owner-thread callback
         * @return this window
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window addGeometryListener(Consumer<GeometryChange> listener) {
            check();
            geometryListeners.add(Objects.requireNonNull(listener));
            return this;
        }

        /**
         * Observes frame controls and title double clicks independently of
         * geometry changes. An ordinary title drag reports geometry only.
         *
         * @param listener owner-thread callback
         * @return this window
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window addFrameListener(Consumer<FrameEvent> listener) {
            check();
            frameListeners.add(Objects.requireNonNull(listener));
            return this;
        }

        /**
         * Removes one registration for geometry changes.
         *
         * @param listener previously registered callback
         * @throws IllegalStateException for a closed or blocked window
         */
        public void removeGeometryListener(Consumer<GeometryChange> listener) {
            check();
            geometryListeners.remove(listener);
        }

        /**
         * Removes one registration for frame actions.
         *
         * @param listener previously registered callback
         * @throws IllegalStateException for a closed or blocked window
         */
        public void removeFrameListener(Consumer<FrameEvent> listener) {
            check();
            frameListeners.remove(listener);
        }

        private void notifyGeometry(GeometryChange change) {
            for (var listener : List.copyOf(geometryListeners)) {
                listener.accept(change);
            }
        }

        private void notifyFrame(FrameAction action, int x, int y) {
            if (!frameListeners.isEmpty()) {
                FrameEvent event = new FrameEvent(this, action, x, y);
                for (var listener : List.copyOf(frameListeners)) {
                    listener.accept(event);
                }
            }
        }

        /**
         * Gives this window's shortcuts priority over the application's bindings.
         *
         * @param commands registry for the active window
         */
        void commands(ActionSet commands) {
            check();
            layer.commands = commands;
        }

        /**
         * Checks the window lifetime.
         *
         * @return whether the window is still owned by this root
         */
        public boolean open() {
            return layer != null;
        }

        /**
         * Replaces the base status bar while this window is active.
         * Closing or leaving the window restores the active scope's layout.
         *
         * @param layout override, or null to clear it
         * @return this window
         * @throws IllegalStateException if the window is unavailable or the base has no status bar
         */
        public Window statusBar(StatusBar.Layout layout) {
            check();
            if (base.statusLeaf() == null) {
                throw new IllegalStateException("Expected a status bar in the base tree");
            }
            layer.statusLayout = layout;
            dirty = true;
            return this;
        }

        /**
         * Retrieves a command bar in this window, including one generated by an action set.
         *
         * @param id local bar ID
         * @return the bar for reading or observing its selection
         * @throws IllegalArgumentException if the ID does not identify a command bar
         * @throws IllegalStateException for a closed or blocked window
         */
        public Controls.ActionBar actionBar(String id) {
            check();
            Region region = layer.regions.get(id);
            if (region != null && region.node.view instanceof Controls.ActionBar bar) {
                return bar;
            }
            throw new IllegalArgumentException("Expected an action bar: " + id);
        }

        /**
         * Assigns the command shared with this window's default button.
         * Enter invokes it after focused controls and enclosing handlers have
         * declined the event. An unavailable command does nothing.
         *
         * @param command button command, or null to clear the default
         * @return this window
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window defaultButton(Command command) {
            check();
            layer.defaultButton = command;
            dirty = true;
            return this;
        }

        /**
         * Sets the shape of the existing window border without changing its size.
         * The theme controls border presence and color.
         *
         * @param border requested single-cell shape
         * @return this window
         * @throws NullPointerException for a null shape
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window frame(Surface.Border border) {
            check();
            layer.border = Objects.requireNonNull(border);
            dirty = true;
            return this;
        }

        /**
         * Shows a title and mouse controls in an existing line border.
         *
         * @param caption nonblank title of at most 128 UTF-16 units
         * @return this window
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window title(String caption) {
            check();
            layer.caption = Controls.caption(caption);
            dirty = true;
            return this;
        }

        /**
         * Selects the visible frame controls. Narrow borders omit targets that
         * would leave too little room for the title. By default the title and
         * corner handle motion and resizing without additional top-row icons.
         *
         * @param controls desired controls, or no arguments for a plain title
         * @return this window
         * @throws NullPointerException for a null array or control
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window controls(FrameControl... controls) {
            check();
            layer.controls = Set.copyOf(List.of(controls));
            layer.explicitControls = true;
            cancelGeometry();
            dirty = true;
            return this;
        }

        /**
         * Allows or blocks changing the position by mouse, keyboard and place.
         *
         * @param enabled whether movement is permitted
         * @return this window
         */
        public Window movable(boolean enabled) {
            return permit(FrameControl.MOVE, enabled);
        }

        /**
         * Allows or blocks resizing by mouse, keyboard and place. Zoom is independent.
         *
         * @param enabled whether resizing is permitted
         * @return this window
         */
        public Window resizable(boolean enabled) {
            return permit(FrameControl.RESIZE, enabled);
        }

        /**
         * Allows or blocks zoom. Disabling zoom restores the original rectangle.
         *
         * @param enabled whether zoom is permitted
         * @return this window
         */
        public Window zoomable(boolean enabled) {
            return permit(FrameControl.ZOOM, enabled);
        }

        private Window permit(FrameControl control, boolean enabled) {
            check();
            if (enabled) {
                layer.allowed.add(control);
            } else {
                layer.allowed.remove(control);
                if (control == FrameControl.ZOOM && zoomed()) {
                    setZoom(layer, false);
                }
            }
            cancelGeometry();
            dirty = true;
            return this;
        }

        private void cancelGeometry() {
            if (layer == scope()) {
                dragOrigin = null;
                titlePress = null;
                operation = 0;
            }
        }

        /**
         * Sets inclusive dimensions in cells. Existing normal bounds are adjusted
         * immediately. A smaller viewport clips the minimum size without changing it.
         * Zoom respects the maximum and the available area. The area budget is 65536.
         *
         * @param minWidth minimum columns
         * @param minHeight minimum rows
         * @param maxWidth maximum columns
         * @param maxHeight maximum rows
         * @return this window
         * @throws IllegalArgumentException for invalid limits
         * @throws IllegalStateException for a closed, blocked or full-allocation window
         */
        public Window limits(int minWidth, int minHeight, int maxWidth, int maxHeight) {
            check();
            if (layer.bounds == null) {
                throw new IllegalStateException("Expected a bounded window");
            }
            if (minWidth < 1 || minHeight < 1 || minWidth > maxWidth || minHeight > maxHeight
                    || maxWidth > 65536 || maxHeight > 65536 || (long) minWidth * minHeight > 65536) {
                throw new IllegalArgumentException("Invalid window size limits");
            }
            layer.customLimits = true;
            layer.minWidth = minWidth;
            layer.minHeight = minHeight;
            layer.maxWidth = maxWidth;
            layer.maxHeight = maxHeight;
            cancelGeometry();
            Rect before = layer.bounds;
            if (zoomed()) {
                layer.restoreBounds = layer.constrain(layer.restoreBounds);
                if (viewport != null && viewport.width() > 0) {
                    layer.bounds = zoomArea(layer);
                }
            } else {
                layer.bounds = layer.constrain(layer.bounds);
            }
            dirty = true;
            layer.notifyGeometry(before);
            return this;
        }

        /**
         * Enlarges this window to the configured zoom area. Repeated calls preserve
         * the original rectangle. Before the first update the zoom is deferred.
         *
         * @return this window
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window zoom() {
            check();
            if (!layer.allowed.contains(FrameControl.ZOOM) || layer.bounds == null) {
                throw new IllegalStateException("Zoom unavailable");
            }
            setZoom(layer, true);
            return this;
        }

        /**
         * Restores the requested rectangle from before zooming. A normal window
         * is left in place. The restored rectangle is clipped on the next update.
         *
         * @return this window
         * @throws IllegalStateException for a closed or blocked window
         */
        public Window unzoom() {
            check();
            setZoom(layer, false);
            return this;
        }

        /**
         * Checks whether the window follows the current zoom area.
         *
         * @return true for an open zoomed window
         */
        public boolean zoomed() {
            return open() && layer.restoreBounds != null;
        }

        /**
         * Displays a centered navigation hint on the bottom border of a titled window.
         * The hint is clipped to leave both corners available.
         *
         * @param text single-line hint up to 128 UTF-16 units, or empty to clear
         * @return this window
         * @throws IllegalArgumentException for blank, multiline or oversized text
         * @throws IllegalStateException for a closed or blocked window
         * @throws NullPointerException for null text
         */
        public Window footer(String text) {
            check();
            if (!text.isEmpty()) {
                Controls.caption(text);
                if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                    throw new IllegalArgumentException("Expected a single-line footer");
                }
            }
            layer.footer = text;
            dirty = true;
            return this;
        }

        /**
         * Reads the requested rectangle.
         *
         * @return requested absolute geometry before viewport clipping
         */
        public Rect bounds() {
            return open() ? layer.bounds : finalBounds;
        }

        /**
         * Identifies local focus.
         *
         * @return retained local focus ID or null
         */
        public String focused() {
            return !open() || layer.focus == null ? null : layer.focus.node.id;
        }

        /**
         * Measures visible area.
         *
         * @return exposed cells at the last update, zero before allocation or after closure
         */
        public int exposed() {
            return open() && layer.mask != null ? layer.mask.cells() : 0;
        }

        private void check() {
            live();
            if (!open() || scope().modal && scope() != layer) {
                throw new IllegalStateException("Closed or blocked window");
            }
        }

        /**
         * Brings an unblocked window to the front, preserving its local focus.
         *
         * @throws IllegalStateException for a closed or blocked window or a call from another thread
         */
        public void raise() {
            check();
            activate(layer);
        }

        /**
         * Moves or resizes an unblocked window, ending zoom if active.
         *
         * @param bounds positive rectangle within the configured limits and 65536-cell budget
         * @throws IllegalArgumentException for an invalid rectangle or size
         * @throws IllegalStateException for a forbidden change or unavailable window
         */
        public void place(Rect bounds) {
            check();
            Rect next = validate(bounds);
            Rect previous = zoomed() ? layer.restoreBounds : layer.bounds;
            if (previous == null || !layer.allowed.contains(FrameControl.MOVE)
                    && (previous.x() != next.x() || previous.y() != next.y())
                    || !layer.allowed.contains(FrameControl.RESIZE)
                    && (previous.width() != next.width() || previous.height() != next.height())) {
                throw new IllegalStateException("Window geometry change unavailable");
            }
            if (!layer.constrain(next).equals(next)) {
                throw new IllegalArgumentException("Window dimensions outside limits");
            }
            cancelGeometry();
            if (deferredPress && layer == scope() && !next.equals(layer.bounds)) {
                cancelCapture();
            }
            Rect before = layer.bounds;
            layer.restoreBounds = null;
            layer.bounds = next;
            dirty = true;
            layer.notifyGeometry(before);
        }

        /**
         * Closes the window unless blocked by a higher modal.
         *
         * @throws IllegalStateException for an open window blocked by a modal or a call from another thread
         */
        @Override
        public void close() {
            if (open()) {
                check();
                removeLayer(layer);
            }
        }
    }

    /**
     * Reserves screen edges for persistent UI outside zoomed windows.
     * Zero insets use the full viewport. Insets follow terminal resizing and
     * shrink as necessary to leave at least one cell per axis.
     *
     * @param top reserved rows above the zoom area
     * @param right reserved columns to its right
     * @param bottom reserved rows below it
     * @param left reserved columns to its left
     * @throws IllegalArgumentException for negative insets or values above 65535
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void zoomInsets(int top, int right, int bottom, int left) {
        live();
        if (top < 0 || right < 0 || bottom < 0 || left < 0
                || top > 65535 || right > 65535 || bottom > 65535 || left > 65535) {
            throw new IllegalArgumentException("Invalid zoom insets");
        }
        zoomTop = top;
        zoomRight = right;
        zoomBottom = bottom;
        zoomLeft = left;
        dirty = true;
    }

    private Rect zoomArea(Scope layer) {
        int left = Math.min(zoomLeft, viewport.width() - 1);
        int top = Math.min(zoomTop, viewport.height() - 1);
        int width = Math.max(1, viewport.width() - left - zoomRight);
        int height = Math.max(1, viewport.height() - top - zoomBottom);
        width = Math.min(width, layer.maxWidth);
        height = Math.min(height, Math.min(layer.maxHeight, 65536 / width));
        return new Rect(viewport.x() + left, viewport.y() + top, width, height);
    }

    private void setZoom(Scope layer, boolean zoom) {
        if (zoom == (layer.restoreBounds != null)) {
            return;
        }
        Rect before = layer.bounds;
        if (layer == scope()) {
            cancelCapture();
            dragOrigin = null;
            titlePress = null;
            operation = 0;
            layer.cancelPopup();
        }
        if (zoom) {
            layer.restoreBounds = layer.bounds;
            if (viewport != null && viewport.width() > 0) {
                layer.bounds = zoomArea(layer);
            }
        } else {
            layer.bounds = layer.restoreBounds;
            layer.restoreBounds = null;
        }
        dirty = true;
        layer.notifyGeometry(before);
    }

    private static Rect validate(Rect bounds) {
        if (bounds.width() == 0 || bounds.height() == 0 || (long) bounds.width() * bounds.height() > 65536
                || bounds.x() + bounds.width() > 65536 || bounds.y() + bounds.height() > 65536) {
            throw new IllegalArgumentException("Invalid window geometry");
        }
        return bounds;
    }

    /**
     * Opens an independent tree above the current screen.
     *
     * @param content fresh tree with an eligible focus target
     * @param fallbackId local focus ID or null for first eligible target
     * @param bounds requested absolute rectangle, clipped on update
     * @param modal true to block all lower input until dismissal
     * @return owner-thread window handle
     * @throws IllegalStateException when blocked or at the sixteen-tree limit
     * @throws IllegalArgumentException for invalid content or geometry
     */
    public Window open(Node content, String fallbackId, Rect bounds, boolean modal) {
        return add(content, fallbackId, validate(bounds), modal);
    }

    private Window add(Node content, String fallback, Rect bounds, boolean modal) {
        live();
        if (layers.size() == 16 || scope().modal && !modal) {
            throw new IllegalStateException("Window limit or modal barrier");
        }
        Scope next = new Scope(content, fallback);
        cancelCapture();
        dragOrigin = null;
        next.bounds = bounds;
        titlePress = null;
        next.modal = modal;
        if (modal) {
            next.controls.remove(FrameControl.ZOOM);
        }
        scope().cancelPopup();
        next.restore = modal ? selected : null;
        layers.add(next);
        selected = next;
        next.attach();
        operation = 0;
        dirty = true;
        next.handle = new Window(next);
        return next.handle;
    }

    /**
     * Opens a full-allocation dialog.
     *
     * @param dialog fresh tree for a full-allocation modal, nestable up to the tree limit
     */
    public void show(Node dialog) {
        add(dialog, null, null, true);
    }

    /**
     * Opens a bounded message or error dialog with an acknowledgment action.
     *
     * @param bounds requested absolute rectangle
     * @param message single-line message
     * @param error true for error styling and an explicit error prefix
     * @return modal handle
     */
    public Window message(Rect bounds, String message, boolean error) {
        View title = Controls.label((error ? "Error: " : "Message: ") + message);
        Command ok = new Command("ok", "OK", () -> true, this::dismiss);
        return open(Node.rows("message", Node.leaf("text", title).style("surface", error ? "error" : "notice"),
                Node.leaf("ok", Controls.button(ok))).style("split", "dialog"), "ok", bounds, true)
                .title(error ? "Error" : "Message").defaultButton(ok);
    }

    /**
     * Opens a modal diagnostic with a scrollable summary and an extended report.
     *
     * @param bounds requested absolute rectangle
     * @param category safe, single-line error category
     * @param report fresh diagnostic view
     * @return modal handle
     * @throws IllegalArgumentException for an invalid category, geometry or view
     * @throws IllegalStateException for a closed root, a different thread or an exhausted tree budget
     * @throws NullPointerException for a null argument
     */
    public Window error(Rect bounds, String category, ErrorDisplay report) {
        Controls.caption(category);
        if (category.indexOf('\n') >= 0 || category.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Expected a single-line category");
        }
        Command details = new Command("details", "Toggle details", () -> true, () -> {
            report.expanded(!report.expanded());
            focus("report");
        });
        Command close = new Command("close", "Close", () -> true, this::dismiss);
        Node text = Node.columns("diagnostic", Node.leaf("report", report),
                Node.leaf("track", new ScrollBar(ScrollBar.Axis.VERTICAL, report)).size(1, 1, 0));
        Node dialog = Node.rows("errorDialog",
                Node.leaf("category", Controls.text(() -> "Error: " + category
                        + (report.expanded() ? "   /   Details" : "   /   Summary")))
                        .style("surface", "error").size(1, 1, 0),
                text,
                Node.leaf("actions", Controls.bar(List.of(details, close))).size(1, 1, 0))
                .style("split", "dialog");
        return open(dialog, "actions", bounds, true).title("Error details");
    }

    /**
     * Opens a confirmation. Accept dismisses first and invokes the action once.
     *
     * @param bounds requested absolute rectangle
     * @param question single-line prompt
     * @param accept action on confirmation
     * @return modal handle
     */
    public Window confirm(Rect bounds, String question, Runnable accept) {
        Objects.requireNonNull(accept);
        Command yes = new Command("yes", "Confirm", () -> true, () -> {
            dismiss();
            accept.run();
        });
        Command no = new Command("no", "Cancel", () -> true, this::dismiss);
        return open(Node.rows("confirmation", Node.leaf("prompt", Controls.label(question)),
                Node.leaf("actions", Controls.bar(List.of(yes, no)))).style("split", "dialog"),
                "actions", bounds, true).title("Confirm").defaultButton(yes);
    }

    /**
     * Closes the top modal if present.
     *
     * @throws IllegalStateException for a closed root or a call from another thread
     */
    public void dismiss() {
        live();
        if (scope().modal) {
            removeLayer(scope());
        }
    }

    private void removeLayer(Scope layer) {
        cancelCapture();
        dragOrigin = null;
        titlePress = null;
        layers.remove(layer);
        if (selected == layer) {
            selected = layer.modal && layers.contains(layer.restore) ? layer.restore : layers.getLast();
        }
        operation = 0;
        dirty = true;
        layer.close();
    }

    private void activate(Scope layer) {
        if (layer != scope()) {
            cancelCapture();
            dragOrigin = null;
            titlePress = null;
            scope().cancelPopup();
            if (layer != base) {
                layers.remove(layer);
                layers.add(layer);
            }
            selected = layer;
            operation = 0;
            dirty = true;
        }
    }

    private Rect clip(Rect bounds) {
        if (bounds == null) {
            return viewport;
        }
        int x = Math.clamp(bounds.x(), viewport.x(), viewport.x() + viewport.width());
        int y = Math.clamp(bounds.y(), viewport.y(), viewport.y() + viewport.height());
        return new Rect(x, y, Math.max(0, Math.min(bounds.x() + bounds.width(), viewport.x() + viewport.width()) - x),
                Math.max(0, Math.min(bounds.y() + bounds.height(), viewport.y() + viewport.height()) - y));
    }

    /**
     * Only projected, exposed and still-owned animations have a deadline.
     *
     * @param layer owning scope
     * @param leaf candidate animation
     * @return true if the leaf participates in frame scheduling
     */
    private boolean animates(Scope layer, Region leaf) {
        return layer.views.get(leaf.node.view) == leaf && layer.mask != null && layer.mask.intersects(leaf.content)
                && !(leaf.node.view instanceof WaveText && layer.palette == Palette.UNKNOWN);
    }

    /**
     * Recheck activity only on a state change or when the individual frame is due.
     *
     * @param now monotonic timestamp in nanoseconds
     * @param refresh whether to recheck activity before the next deadline
     */
    void animate(long now, boolean refresh) {
        if (!prepared) {
            return;
        }
        for (Scope layer : layers) {
            for (Region leaf : layer.animations) {
                if (animates(layer, leaf)) {
                    AnimatedView animation = (AnimatedView) leaf.node.view;
                    if (refresh || animation.nextWaitNanos(now) == 0) {
                        animation.pulse(now);
                    }
                }
            }
        }
    }

    long nextWaitNanos(long now) {
        long wait = Long.MAX_VALUE;
        for (Scope layer : layers) {
            for (Region leaf : layer.animations) {
                if (animates(layer, leaf)) {
                    wait = Math.min(wait, ((AnimatedView) leaf.node.view).nextWaitNanos(now));
                }
            }
        }
        return wait;
    }

    /**
     * Reconciles every tree, including obscured windows, before painting.
     * Leaves removed from layout receive a zero allocation on disappearance.
     *
     * @param box available rectangle in screen cells
     * @param palette terminal palette
     */
    @Override
    public void update(Rect box, Palette palette) {
        live();
        painting = List.of();
        if (!dirty && prepared && !changes.isEmpty() && box.equals(viewport)
                && base.palette == palette && scope().popupView() == null) {
            painting = List.copyOf(changes);
            changes.clear();
            return;
        }
        changes.clear();
        dirty = false;
        if (!box.equals(viewport)) {
            if (deferredPress) {
                cancelCapture();
            }
            dragOrigin = null;
            titlePress = null;
        }
        viewport = fits(box) ? box : Region.HIDDEN;
        ArrayList<Rect> rectangles = new ArrayList<>();
        Set<Integer> shadows = new HashSet<>();
        Region status = base.statusLeaf();
        if (status != null) {
            ((StatusBar) status.node.view).context(scope().statusLayout);
        }
        List<GeometryChange> zoomChanges = null;
        for (Scope layer : layers) {
            if (layer.restoreBounds != null && viewport.width() > 0) {
                Rect before = layer.bounds;
                layer.bounds = zoomArea(layer);
                GeometryChange change = layer.geometryChange(before);
                if (change != null) {
                    if (zoomChanges == null) {
                        zoomChanges = new ArrayList<>();
                    }
                    zoomChanges.add(change);
                }
            }
            layer.tree.border = layer.frameShape();
            Rect area = clip(layer.bounds);
            layer.update(area, palette);
            rectangles.add(area);
            layer.shadow = layer != base && layer.restoreBounds == null && layer.tree.bordered() && layer.tree.style.shadow()
                    && palette != Palette.MONO && palette != Palette.UNKNOWN
                    && area.width() >= 12 && area.height() >= 5;
            if (layer.shadow) {
                shadows.add(rectangles.size());
                shadows.add(rectangles.size() + 1);
                rectangles.add(rightShadow(area));
                rectangles.add(bottomShadow(area));
            }
        }
        Scope active = scope();
        for (Scope layer : layers) {
            layer.overlays.clear();
        }
        if (active.popupBar != null) {
            active.restoreMenu();
        }
        active.preparePopup();
        for (Region overlay : active.overlays) {
            rectangles.add(overlay.box);
        }
        if (!geometry.equals(rectangles) || !shadowIndices.equals(shadows)) {
            geometry = List.copyOf(rectangles);
            shadowIndices = Set.copyOf(shadows);
            masks = Visibility.composeDecorated(viewport, geometry, shadowIndices);
            builds++;
        }
        int index = 0;
        for (Scope layer : layers) {
            layer.mask = masks.get(index++);
            for (Region leaf : layer.animations) {
                ((AnimatedView) leaf.node.view).exposed(animates(layer, leaf));
            }
            if (layer.shadow) {
                layer.shadowIndex = index;
                index += 2;
            }
        }
        prepared = true;
        // Defer notifications until iteration and mask construction are complete.
        if (zoomChanges != null) {
            for (GeometryChange change : zoomChanges) {
                if (change.window().open() && change.after().equals(change.window().bounds())) {
                    change.window().notifyGeometry(change);
                }
            }
        }
    }

    /**
     * Paints the last prepared allocation. A too-small allocation displays
     * resize and quit guidance and suspends normal interaction.
     *
     * @param frame fresh frame
     * @param box same rectangle supplied to update
     * @throws IllegalStateException when the active scope has no prepared allocation
     */
    @Override
    public void paint(Frame frame, Rect box) {
        live();
        if (!fits(box)) {
            frame.text(box, 0, box.width() < 6 ? "Quit" : "Ctrl-Q quit", false);
            frame.text(box.below(1), 0, "Resize to " + minimumWidth + "x" + minimumHeight, false);
            return;
        }
        Scope active = scope();
        if (!prepared || !box.equals(viewport) || active.skin != theme || active.mask == null) {
            throw new IllegalStateException("Update before painting");
        }
        if (!painting.isEmpty() && frame.restore()) {
            for (Damage damage : painting) {
                Visibility part = damage.scope.mask.restrict(damage.area);
                if (part.cells() > 0) {
                    Region focus = damage.scope == active ? active.focus : null;
                    frame.clipped(part, () -> damage.leaf.repaintLeaf(frame, theme, focus, damage.scope.defaultButton));
                    for (int index : shadowIndices) {
                        if (masks.get(index).intersects(damage.area)) {
                            paintShadow(frame, index, damage.area);
                        }
                    }
                }
            }
            return;
        }
        for (Scope layer : layers) {
            if (layer.shadow) {
                paintShadow(frame, layer.shadowIndex, geometry.get(layer.shadowIndex));
                paintShadow(frame, layer.shadowIndex + 1, geometry.get(layer.shadowIndex + 1));
            }
            if (layer.mask != null && layer.mask.cells() > 0) {
                frame.clipped(layer.mask, () -> {
                    Region focus = layer == active && active.overlays.isEmpty() ? layer.focus : null;
                    layer.tree.paint(frame, theme, focus, layer.defaultButton);
                    paintFrame(frame, layer);
                });
            }
        }
        int index = masks.size() - active.overlays.size();
        for (Region overlay : active.overlays) {
            // Popups are painted last. Later menu levels cover earlier shadows normally.
            if (overlay.node.view instanceof Controls.Menu && overlay.style.shadow()
                    && frame.profile().palette() != Palette.MONO && frame.profile().palette() != Palette.UNKNOWN
                    && overlay.box.width() >= 3 && overlay.box.height() >= 2) {
                Ink shadow = shadowInk();
                frame.shade(rightShadow(overlay.box), shadow);
                frame.shade(bottomShadow(overlay.box), shadow);
            }
            frame.clipped(masks.get(index++), () -> overlay.paint(frame, theme, overlay, null));
        }
    }

    private Rect rightShadow(Rect area) {
        return clip(new Rect(area.x() + area.width(), area.y() + 1, 2, area.height() - 1));
    }

    private Rect bottomShadow(Rect area) {
        return clip(new Rect(area.x() + 2, area.y() + area.height(), area.width(), 1));
    }

    private Ink shadowInk() {
        return Surface.ink(theme.resolve(new Theme.Node("surface", "", "shadow", Set.of()), null));
    }

    private void paintShadow(Frame frame, int index, Rect area) {
        Visibility mask = masks.get(index);
        if (mask.cells() > 0) {
            frame.clipped(mask, () -> frame.shade(area, shadowInk()));
        }
    }

    private boolean framed(Scope layer) {
        Rect box = layer.tree.box;
        return layer.tree.bordered() && layer.caption != null && layer.bounds != null && box.width() >= 8 && box.height() >= 3
                && layer.tree.content.x() > box.x() && layer.tree.content.y() > box.y();
    }

    private record FrameSlots(int close, int move, int zoom, int resize, int start, int end) {
        boolean hit(int slot, int column) {
            return slot >= 0 && column >= slot && column < slot + 3;
        }
    }

    private FrameSlots slots(Scope layer) {
        int width = layer.tree.box.width();
        int inset = width >= 16 ? 2 : 1;
        int start = 1;
        int end = width - 1;
        boolean enlarged = layer.restoreBounds != null;
        int close = -1;
        int move = -1;
        int zoom = -1;
        int resize = -1;
        if (layer.shows(FrameControl.CLOSE)) {
            close = inset;
            start = close + 3;
        }
        if (!enlarged && layer.explicitControls && layer.shows(FrameControl.RESIZE) && end - start >= 6) {
            resize = width - inset - 3;
            end = resize;
        }
        if (layer.shows(FrameControl.ZOOM) && (enlarged || end - start >= 8)) {
            zoom = Math.min(end, width - inset) - 3;
            end = zoom;
        }
        if (!enlarged && layer.explicitControls && layer.shows(FrameControl.MOVE) && end - start >= 12) {
            move = Math.max(start, inset);
            start = move + 3;
        }
        return new FrameSlots(close, move, zoom, resize, start, end);
    }

    private void paintFrame(Frame frame, Scope layer) {
        if (!framed(layer)) {
            return;
        }
        Rect box = layer.tree.box;
        Set<String> state = Set.of(layer == scope() ? "selected" : "disabled");
        Theme.Style caption = theme.resolve(new Theme.Node("surface", "", "caption", state), layer.tree.style);
        Ink ink = Surface.ink(caption);
        String controls = layer.modal ? "frameControl dialogControl" : "frameControl";
        Ink icon = Surface.ink(theme.resolve(new Theme.Node("surface", "", controls, state), caption));
        FrameSlots slots = slots(layer);
        boolean ascii = frame.profile().ascii();
        if (slots.close() >= 0) {
            frame.text(box, slots.close(), ascii ? "[X]" : "[■]", icon);
        }
        if (slots.move() >= 0) {
            frame.text(box, slots.move(), ascii ? "[M]" : "[↔]", icon);
        }
        frameLabel(frame, box, slots.start(), slots.end(), layer.caption, ink);
        if (slots.zoom() >= 0) {
            String glyph = layer.restoreBounds == null ? ascii ? "[Z]" : "[↑]" : ascii ? "[U]" : "[↕]";
            frame.text(box, slots.zoom(), glyph, icon);
        }
        if (slots.resize() >= 0) {
            frame.text(box, slots.resize(), ascii ? "[+]" : "[↘]", icon);
        }
        Rect bottom = box.below(box.height() - 1);
        if (!layer.footer.isEmpty()) {
            frameLabel(frame, bottom, 1, box.width() - 1, layer.footer, ink);
        }
        if (layer.restoreBounds == null && layer.shows(FrameControl.RESIZE)) {
            frame.text(bottom, box.width() - 1, ascii ? "/" : "◢", icon);
        }
    }

    // Center on the whole window, then fit between the actual targets on narrow frames.
    private static void frameLabel(Frame frame, Rect box, int start, int end, String label, Ink ink) {
        int space = end - start;
        if (space <= 0) {
            return;
        }
        int width = Editor.cells(label, frame.profile().ascii());
        int padding = space >= 3 && (width > space || space - width >= 2) ? 1 : 0;
        int length = Math.min(space - 2 * padding, width);
        int offset = Math.clamp((box.width() - length) / 2, start + padding, end - padding - length);
        Rect text = box.split(offset)[1].split(length)[0];
        frame.text(text, 0, label, ink);
        if (padding != 0) {
            frame.text(box, offset - 1, " ", ink);
            frame.text(box, offset + length, " ", ink);
        }
    }

    private boolean framePress(Scope layer, int x, int y, TitlePress previous) {
        if (!framed(layer)) {
            return false;
        }
        Rect box = layer.tree.box;
        boolean top = y == box.y();
        FrameSlots slots = slots(layer);
        int column = x - box.x();
        Window window = layer.handle;
        if (top && slots.hit(slots.close(), column)) {
            removeLayer(layer);
            window.notifyFrame(FrameAction.CLOSE, x, y);
            return true;
        }
        if (top && slots.hit(slots.zoom(), column)) {
            setZoom(layer, layer.restoreBounds == null);
            window.notifyFrame(FrameAction.ZOOM, x, y);
            return true;
        }
        boolean corner = !top && y == box.y() + box.height() - 1 && column == box.width() - 1;
        boolean resize = corner || top && slots.hit(slots.resize(), column);
        boolean move = top && slots.hit(slots.move(), column);
        if (top && !move && !resize) {
            long now = System.nanoTime();
            if (previous != null && previous.window() == window && previous.x() == x && previous.y() == y
                    && now - previous.time() <= 400_000_000L) {
                if (layer.allowed.contains(FrameControl.ZOOM)) {
                    setZoom(layer, layer.restoreBounds == null);
                }
                window.notifyFrame(FrameAction.TITLE_DOUBLE_CLICK, x, y);
                return true;
            }
            titlePress = new TitlePress(window, x, y, now);
        }
        if (layer.restoreBounds != null || !top && !corner
                || !layer.shows(resize ? FrameControl.RESIZE : FrameControl.MOVE)) {
            return false;
        }
        resizing = resize;
        dragOrigin = layer.bounds;
        pressX = x;
        pressY = y;
        if (resize || move) {
            window.notifyFrame(resize ? FrameAction.RESIZE : FrameAction.MOVE, x, y);
        }
        return true;
    }

    private void dragFrame(int x, int y) {
        int dx = x - pressX;
        int dy = y - pressY;
        Rect initial = dragOrigin;
        adjustGeometry(scope(), initial, dx, dy, resizing);
    }

    private void adjustGeometry(Scope layer, Rect initial, int dx, int dy, boolean resize) {
        Rect before = layer.bounds;
        int left = viewport.x();
        int top = viewport.y();
        int right = left + viewport.width();
        int bottom = top + viewport.height();
        if (resize) {
            int minWidth = layer.minWidth;
            int minHeight = layer.minHeight;
            if (dragOrigin != null && !layer.customLimits) {
                minWidth = Math.min(12, Math.max(1, right - initial.x()));
                minHeight = Math.min(5, Math.max(1, bottom - initial.y()));
            }
            int width = Math.clamp((long) initial.width() + dx, minWidth,
                    Math.max(minWidth, Math.min(layer.maxWidth, right - initial.x())));
            int height = Math.clamp((long) initial.height() + dy, minHeight,
                    Math.max(minHeight, Math.min(layer.maxHeight, bottom - initial.y())));
            layer.bounds = layer.constrain(new Rect(initial.x(), initial.y(), width, height));
        } else {
            int x = Math.clamp((long) initial.x() + dx, left, Math.max(left, right - initial.width()));
            int y = Math.clamp((long) initial.y() + dy, top, Math.max(top, bottom - initial.height()));
            layer.bounds = new Rect(x, y, initial.width(), initial.height());
        }
        layer.notifyGeometry(before);
    }

    /**
     * Routes keyboard and pointer events through the active scope. Alt-W cycles windows,
     * Alt-M and Alt-R start arrow-key movement and resizing until Enter or Escape,
     * Alt-Z toggles viewport zoom and Alt-X closes the active window. Pointer
     * events require a current allocation and cannot reach an obscured view.
     *
     * @param input non-null event
     * @throws IllegalStateException on a closed root or wrong thread
     */
    @Override
    public void handle(Screen.Input input) {
        live();
        Scope active = scope();
        if (input.key() != Screen.Key.CLICK && input.key() != Screen.Key.RELEASE) {
            titlePress = null;
        }
        if (prepared && !fits(viewport)) {
            return;
        }
        if (active.focus != null && active.focus.node.view instanceof Virtual collection
                && active.popupView() == null && operation == 0
                && (input.key() == Screen.Key.UP || input.key() == Screen.Key.DOWN)
                && active.focus.focusable() && active.mask != null && active.mask.intersects(active.focus.content)
                && collection.handle(input)) {
            cancelCapture();
            dragOrigin = null;
            return;
        }
        dirty = true;
        if (input.key() != Screen.Key.NEXT && input.key() != Screen.Key.PREVIOUS) {
            active.eligibilityChanged = true;
        }
        if (input.key() == Screen.Key.DRAG) {
            if (thumbGrab >= 0 && active.popupView() == null && active.tracks.contains(captured)
                    && captured.enabled()) {
                if (captured.dragThumb(input.x(), input.y(), thumbGrab)) {
                    active.scrolled(captured);
                }
            } else if (captured != null && captured.node.kind == Node.Kind.DIVIDER && active.focus == captured
                    && active.popupView() == null && captured.enabled()) {
                captured.divide(input.x(), input.y());
                active.changed();
            } else if (dragOrigin != null && active.popupView() == null) {
                dragFrame(input.x(), input.y());
            } else if (captured != null && active.popupView() == null && active.leaves.contains(captured)
                    && captured.enabled() && captured == active.focus) {
                captured.node.view.drag(input.y() - captured.content.y(), input.x() - captured.content.x());
            }
            return;
        }
        if (input.key() == Screen.Key.RELEASE) {
            release(active, input.x(), input.y());
            return;
        }
        cancelCapture();
        dragOrigin = null;
        if (input.x() >= 0) {
            operation = 0;
            routePointer(input);
        } else if (active.popup != null) {
            if (input.key() == Screen.Key.MNEMONIC && input.text().equals("c")) {
                active.cancelPopup();
            } else {
                active.popup.node.view.handle(input);
            }
        } else {
            if (!manage(input)) {
                keyboard(active, input);
            }
        }
        active.restoreMenu();
    }

    private void cancelCapture() {
        Region pending = deferredPress ? captured : null;
        captured = null;
        thumbGrab = -1;
        deferredPress = false;
        if (pending != null) {
            dirty = true;
            pending.node.view.cancelPress();
        }
    }

    private void release(Scope active, int x, int y) {
        if (titlePress != null && (titlePress.x() != x || titlePress.y() != y)) {
            titlePress = null;
        }
        Region target = captured;
        boolean deferred = deferredPress;
        captured = null;
        thumbGrab = -1;
        deferredPress = false;
        dragOrigin = null;
        if (!deferred || target == null) {
            return;
        }
        if (target.node.view instanceof Controls.Menu menu && menu.opened()) {
            for (Region overlay : active.overlays.reversed()) {
                if (overlay.hit(x, y)) {
                    if (overlay.node.view == menu) {
                        menu.release(y - overlay.content.y(), x - overlay.content.x());
                        active.restoreMenu();
                        return;
                    }
                    break;
                }
            }
            menu.cancelPress();
            return;
        }
        if (active.popupView() == null && active.focus == target && active.leaves.contains(target)
                && target.enabled()) {
            if (target.hit(x, y) && active.mask.intersects(new Rect(x, y, 1, 1))) {
                target.node.view.release(y - target.content.y(), x - target.content.x());
            } else {
                target.node.view.releaseOutside();
            }
        } else {
            target.node.view.cancelPress();
        }
    }

    private void keyboard(Scope active, Screen.Input input) {
        Region target = active.focus;
        boolean defaultEnter = input.key() == Screen.Key.ENTER && active.defaultButton != null;
        if (target != null && target.focusable()) {
            if (active == base && layers.size() > 1 && active.mask != null && !active.mask.intersects(target.content)
                    && active.popupView() == null && input.key() != Screen.Key.ESCAPE
                    && input.key() != Screen.Key.MNEMONIC && input.key() != Screen.Key.NEXT
                    && input.key() != Screen.Key.PREVIOUS) {
                return;
            }
            if (target.node.view != null && (defaultEnter
                    ? target.node.view.handleDefaultEnter() : target.node.view.handle(input))) {
                return;
            }
            if (target.node.kind == Node.Kind.DIVIDER && target.divide(input.key())) {
                active.changed();
                return;
            }
            if (target.node.kind == Node.Kind.TABS) {
                switch (input.key()) {
                    case LEFT, RIGHT, UP, DOWN, HOME, END -> {
                        if (target.switchTab(input.key())) {
                            active.changed();
                        }
                        return;
                    }
                    default -> { }
                }
            }
        }
        Region start = target == null ? active.scrollTarget
                : target.node.kind == Node.Kind.SCROLL ? target : target.parent;
        for (Region parent = start == null && target == null ? active.tree : start; parent != null; parent = parent.parent) {
            if (!parent.enabled()) {
                continue;
            }
            if (parent.node.handler.test(input)) {
                return;
            }
            if (parent.node.kind == Node.Kind.SCROLL && parent.scroll(input.key())) {
                active.scrolled(parent);
                return;
            }
        }
        if (defaultEnter) {
            if (target != null && target.node.view instanceof Button button
                    && button.command() == active.defaultButton && target.enabled() && target.visible()) {
                button.handle(input);
                return;
            }
            for (Region leaf : active.leaves) {
                if (leaf.node.view instanceof Button button && button.command() == active.defaultButton
                        && leaf.enabled() && leaf.visible()) {
                    button.handle(input);
                    return;
                }
            }
            active.defaultButton.invoke();
            return;
        }
        switch (input.key()) {
            case NEXT -> active.move(1);
            case PREVIOUS -> active.move(-1);
            default -> {
                if (active.modal || active != base) {
                    if (input.key() == Screen.Key.ESCAPE) {
                        removeLayer(active);
                    }
                } else {
                    Command binding = input.key() == Screen.Key.MNEMONIC
                            ? mnemonics.get(input.text().charAt(0)) : bindings.get(input.key());
                    if (binding != null) {
                        binding.invoke();
                    }
                }
            }
        }
    }

    /**
     * Activates a control programmatically. Deferred buttons receive a matching
     * release. Draggable controls retain capture for subsequent motion events.
     *
     * @param x absolute column
     * @param y absolute row
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void click(int x, int y) {
        live();
        if (x >= 0 && y >= 0 && x < 65536 && y < 65536) {
            handle(new Screen.Input(Screen.Key.CLICK, x, y));
            if (deferredPress) {
                handle(new Screen.Input(Screen.Key.RELEASE, x, y));
            }
        }
    }

    private boolean manage(Screen.Input input) {
        Scope active = scope();
        if (active.popupView() != null) {
            if (input.key() == Screen.Key.MNEMONIC && input.text().equals("c")) {
                active.cancelPopup();
                return true;
            }
            return false;
        }
        if (operation != 0 && viewport != null && viewport.width() > 0) {
            if (input.key() == Screen.Key.ENTER || input.key() == Screen.Key.ESCAPE) {
                operation = 0;
                return true;
            }
            int dx = switch (input.key()) {
                case LEFT -> -1;
                case RIGHT -> 1;
                default -> 0;
            };
            int dy = switch (input.key()) {
                case UP -> -1;
                case DOWN -> 1;
                default -> 0;
            };
            adjustGeometry(active, active.bounds, dx, dy, operation == 'r');
            return true;
        }
        if (input.key() != Screen.Key.MNEMONIC) {
            return false;
        }
        if (active.commands != null && active.commands.handle(input)) {
            return true;
        }
        char key = input.text().charAt(0);
        Region status = activeStatus(active);
        if (status != null && (active == base || key != 'w' && key != 'c')
                && status.node.view.handle(input)) {
            return true;
        }
        if (!active.modal && active != base && explicitShortcuts.contains(key)) {
            mnemonics.get(key).invoke();
            return true;
        }
        if (key == 'w' && !active.modal && layers.size() > 1) {
            cycleWindows();
            return true;
        }
        if (key == 'c' && !active.modal && active != base) {
            popup();
            return true;
        }
        if (active != base && key == 'x') {
            removeLayer(active);
            return true;
        }
        if (active.bounds != null && key == 'z' && !mnemonics.containsKey(key)) {
            if (active.allowed.contains(FrameControl.ZOOM)) {
                setZoom(active, active.restoreBounds == null);
            }
            return true;
        }
        if (active.bounds != null && viewport != null && viewport.width() > 0 && (key == 'm' || key == 'r')) {
            FrameControl control = key == 'm' ? FrameControl.MOVE : FrameControl.RESIZE;
            if (active.restoreBounds == null && active.allowed.contains(control)) {
                operation = key;
            }
            return true;
        }
        if (!active.modal && active != base && mnemonics.containsKey(key)) {
            mnemonics.get(key).invoke();
            return true;
        }
        return false;
    }

    private Region activeStatus(Scope active) {
        Scope owner = active.statusLayout == null ? active : base;
        Region status = owner.statusLeaf();
        return status != null && status.visible() && status.enabled() && owner.mask != null
                && owner.mask.intersects(status.content) ? status : null;
    }

    private void routePointer(Screen.Input input) {
        TitlePress previous = titlePress;
        titlePress = null;
        if (!prepared) {
            return;
        }
        int x = input.x();
        int y = input.y();
        Scope active = scope();
        if (active.popupView() != null) {
            Region overlay = active.overlays.reversed().stream().filter(region -> region.hit(x, y))
                    .findFirst().orElse(null);
            if (overlay != null) {
                if (input.key() == Screen.Key.CLICK) {
                    if (overlay.node.view instanceof Controls.Menu menu) {
                        if (menu.press(y - overlay.content.y(), x - overlay.content.x())) {
                            captured = overlay;
                            deferredPress = true;
                        }
                    } else {
                        overlay.node.view.hit(y - overlay.content.y(), x - overlay.content.x());
                    }
                } else {
                    overlay.node.view.scroll(input.key() == Screen.Key.WHEEL_UP ? -1 : 1);
                }
            } else if (input.key() == Screen.Key.CLICK) {
                active.cancelPopup();
                for (Region leaf : active.leaves) {
                    if (leaf.hit(x, y) && leaf.node.view instanceof Controls.Menu && leaf.focusable()) {
                        openMenu(leaf.node.id);
                        break;
                    }
                }
            }
            return;
        }
        Region status = activeStatus(active);
        if (input.key() == Screen.Key.CLICK && status != null && status.hit(x, y)
                && (active.statusLayout == null ? active : base).mask.intersects(new Rect(x, y, 1, 1))) {
            status.node.view.hit(y - status.content.y(), x - status.content.x());
            return;
        }
        for (Scope layer : layers.reversed()) {
            if (Region.contains(layer.tree.box, x, y)) {
                activate(layer);
                if (input.key() != Screen.Key.CLICK || !framePress(layer, x, y, previous)) {
                    pointer(layer, input);
                }
                return;
            }
            if (layer.modal) {
                return;
            }
        }
    }

    private void pointer(Scope active, Screen.Input input) {
        int x = input.x();
        int y = input.y();
        if (active.layoutChanged || active.projectionChanged) {
            return;
        }
        boolean click = input.key() == Screen.Key.CLICK;
        int direction = input.key() == Screen.Key.WHEEL_UP ? -1 : 1;
        if (!click) {
            for (Region panel : active.tracks) {
                if (panel.node.wheelStep > 0 && panel.enabled() && panel.hit(x, y)) {
                    boolean moved = panel.node.overflow == Node.Overflow.PAGES
                            ? panel.scroll(input.key()) : panel.scroll(panel.offset + direction * panel.node.wheelStep);
                    if (moved) {
                        active.scrolled(panel);
                    }
                    return;
                }
            }
        }
        for (Region bar : active.tracks) {
            if (bar.enabled() && Region.contains(bar.track, x, y)) {
                if (bar.node.kind == Node.Kind.DIVIDER) {
                    active.focus(bar);
                    if (click) {
                        captured = bar;
                    }
                    return;
                }
                if (bar.scrollStop) {
                    active.focus(bar);
                }
                if (click) {
                    thumbGrab = bar.grabThumb(x, y);
                    if (thumbGrab >= 0) {
                        captured = bar;
                        return;
                    }
                }
                if (click ? bar.trackClick(x, y) : bar.scroll(input.key())) {
                    active.scrolled(bar);
                }
                return;
            }
        }
        for (Region leaf : active.leaves) {
            if (!leaf.hit(x, y) || !leaf.enabled()) {
                continue;
            }
            if (leaf.node.kind == Node.Kind.TABS) {
                if (y != leaf.content.y() || !leaf.focusable()) {
                    continue;
                }
                active.focus(leaf);
                if (click ? leaf.tabClick(x) : leaf.switchTab(direction < 0
                        ? Screen.Key.LEFT : Screen.Key.RIGHT)) {
                    active.changed();
                }
                return;
            }
            if (click) {
                if (leaf.focusable()) {
                    if (leaf.node.view instanceof Controls.Menu menu && !menu.opened()) {
                        openMenu(leaf.node.id);
                        return;
                    } else {
                        active.focus(leaf);
                    }
                }
                if (leaf.focusable()) {
                    captured = leaf;
                }
                boolean deferred = leaf.node.view.press(y - leaf.content.y(), x - leaf.content.x());
                if (captured == leaf) {
                    deferredPress = deferred;
                }
            } else if (leaf.node.view instanceof Controls.Choice choice && choice.combo()
                    && leaf.focusable()) {
                active.focus(leaf);
                choice.scroll(direction);
            } else if (!leaf.node.view.scroll(direction)) {
                for (Region ancestor = leaf.parent; ancestor != null; ancestor = ancestor.parent) {
                    if (ancestor.node.kind == Node.Kind.SCROLL && ancestor.scroll(input.key())) {
                        active.scrolled(ancestor);
                        return;
                    }
                }
            }
            return;
        }
        if (!click) {
            for (Region panel : active.tracks.reversed()) {
                if (panel.node.kind == Node.Kind.SCROLL && panel.enabled() && panel.hit(x, y)
                        && panel.scroll(input.key())) {
                    active.scrolled(panel);
                    return;
                }
            }
        }
    }

    /**
     * Releases trees front to back, at most once.
     *
     * @throws IllegalStateException if an open root is closed from another thread
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        live();
        cancelCapture();
        closed = true;
        RuntimeException failure = null;
        for (Scope layer : layers.reversed()) {
            try {
                layer.close();
            } catch (RuntimeException error) {
                if (failure == null) {
                    failure = error;
                } else if (failure != error) {
                    failure.addSuppressed(error);
                }
            }
        }
        if (timerCleanup != null) {
            timerCleanup.clean();
        } else {
            timer.shutdownNow();
        }
        layers.clear();
        selected = base;
        masks = List.of();
        changes.clear();
        painting = List.of();
        if (failure != null) {
            throw failure;
        }
    }

    boolean active(Window window) {
        live();
        return scope() == window.layer;
    }

    boolean eligible(String id) {
        return region(id).enabled();
    }

    Live attachLive(org.egothor.savrita.data.Resources resources) {
        live();
        Scope layer = scope();
        if (layer.updates.size() >= 32) {
            throw new IllegalStateException("Too many live bindings");
        }
        if (timerCleanup == null) {
            timerCleanup = Live.releaseTimer(this, timer);
        }
        Live updates = new Live(resources, timer, (id, update) -> {
            Region leaf = layer.regions.get(id);
            if (leaf == null || leaf.node.view == null) {
                throw new IllegalArgumentException("Expected a leaf: " + id);
            }
            return () -> {
                if (!layers.contains(layer) || layer.views.get(leaf.node.view) != leaf) {
                    return;
                }
                switch (update) {
                    case CONTENT -> damage(layer, leaf, new Rect(0, 0, leaf.content.width(), leaf.content.height()));
                    case ELIGIBILITY -> {
                        layer.eligibilityChanged = true;
                        dirty = true;
                    }
                    case LAYOUT -> layer.changed();
                }
            };
        }, layer.updates::remove);
        layer.updates.add(updates);
        return updates;
    }

    private final class Scope implements AutoCloseable {
        private final List<Live> updates = new ArrayList<>();
        private final Map<String, Region> regions = new HashMap<>();
        private final Map<View, Region> views = new IdentityHashMap<>();
        private final Map<Region, Region> contexts = new IdentityHashMap<>();
        private final String fallbackId;
        private Region tree;
        private List<Region> leaves = List.of();
        private List<Region> animations = List.of();
        private List<Region> tracks = List.of();
        private List<Region> order = List.of();
        private List<Region> sequence = List.of();
        private List<Region> candidates = List.of();
        private Command defaultButton;
        private ActionSet commands;
        private Region focus;
        private Region scrollTarget;
        private Region previous;
        private Region popup;
        private StatusBar.Layout statusLayout;
        private StatusBar popupBar;
        private Rect popupAnchor;
        private final List<Region> overlays = new ArrayList<>();
        private Rect bounds;
        private Rect restoreBounds;
        private Surface.Border border;
        private boolean explicitControls;
        private Set<FrameControl> controls = java.util.EnumSet.allOf(FrameControl.class);
        private final Set<FrameControl> allowed = java.util.EnumSet.allOf(FrameControl.class);
        private boolean customLimits;
        private int minWidth = 1;
        private int minHeight = 1;
        private int maxWidth = 65536;
        private int maxHeight = 65536;

        private boolean shows(FrameControl control) {
            return allowed.contains(control) && controls.contains(control);
        }

        private Surface.Border frameShape() {
            if (border != null) {
                return border;
            }
            boolean prominent = modal || caption != null && this == scope();
            return prominent ? Surface.Border.DOUBLE : Surface.Border.PLAIN;
        }

        private GeometryChange geometryChange(Rect before) {
            if (handle.geometryListeners.isEmpty() || before.equals(bounds)) {
                return null;
            }
            return new GeometryChange(handle, before, bounds, restoreBounds != null);
        }

        private void notifyGeometry(Rect before) {
            GeometryChange change = geometryChange(before);
            if (change != null) {
                handle.notifyGeometry(change);
            }
        }

        private Rect constrain(Rect requested) {
            int width = Math.clamp(requested.width(), minWidth, Math.min(maxWidth, 65536 / minHeight));
            int height = Math.clamp(requested.height(), minHeight, Math.min(maxHeight, 65536 / width));
            return new Rect(Math.min(requested.x(), 65536 - width), Math.min(requested.y(), 65536 - height),
                    width, height);
        }
        private boolean modal;
        private String caption;
        private String footer = "";
        private boolean shadow;
        private int shadowIndex;
        private Scope restore;
        private Window handle;
        private Visibility mask;
        private Region suspended;
        private Palette palette;
        private Theme skin;
        private boolean layoutChanged = true;
        private boolean projectionChanged;
        private boolean reveal;
        private boolean eligibilityChanged;
        private int traversalBuilds;

        Scope(Node root, String fallbackId) {
            Scope.Candidate candidate = new Candidate(null);
            tree = candidate.register(root, null, 1);
            regions.putAll(candidate.nodes);
            views.putAll(candidate.views);
            Region fallback = fallbackId == null ? first(tree) : regions.get(fallbackId);
            if (fallback == null || !fallback.focusable() && fallback.node.kind != Node.Kind.SCROLL) {
                throw new IllegalArgumentException("Missing focus fallback");
            }
            this.fallbackId = fallback.node.id;
            focus(fallback);
        }

        int size() {
            return regions.size() + contexts.size();
        }

        private final class Candidate {
            private final Map<String, Region> nodes = new HashMap<>();
            private final Map<View, Region> views = new IdentityHashMap<>();
            private final Region replaced;
            private final int budget;

            Candidate(Region replaced) {
                this.replaced = replaced;
                int existing = base == null ? 0 : count();
                if (replaced != null) {
                    for (Region region : regions.values()) {
                        if (inside(region, replaced)) {
                            existing -= contexts.containsKey(region) ? 2 : 1;
                        }
                    }
                }
                budget = MAX_NODES - existing;
            }

            Region register(Node node, Region parent, int depth) {
                Region region = new Region(node, parent);
                Region existing = regions.get(node.id);
                if (depth > MAX_DEPTH || node.owned || nodes.putIfAbsent(node.id, region) != null
                        || nodes.size() > budget || existing != null && !inside(existing, replaced)) {
                    throw new IllegalArgumentException("Duplicate, owned or oversized node: " + node.id);
                }
                if (node.view != null && (views.put(node.view, region) != null
                        || owned(node.view))) {
                    throw new IllegalArgumentException("View already owned: " + node.id);
                }
                for (Node child : node.children) {
                    region.children.add(register(child, region, depth + 1));
                }
                return region;
            }
        }

        private Region first(Region root) {
            if (root.focusable()) {
                return root;
            }
            for (Region child : root.children) {
                Region choice = first(child);
                if (choice != null) {
                    return choice;
                }
            }
            return root.node.kind == Node.Kind.SCROLL && root.enabled() ? root : null;
        }

        void attach() {
            attach(regions, views);
        }

        private void attach(Map<String, Region> nodes, Map<View, Region> additions) {
            for (Region region : nodes.values()) {
                region.node.owned = true;
            }
            for (View view : additions.keySet()) {
                Region leaf = additions.get(view);
                if (view instanceof StatusBar bar) {
                    bar.attachPopup((menu, offset) -> {
                        if (viewport == null || viewport.height() < 2 || !leaf.visible()) {
                            return false;
                        }
                        Scope active = scope();
                        active.popupBar = bar;
                        active.popupAnchor = new Rect(leaf.content.x() + offset, leaf.content.y(), 1, 1);
                        active.popup = new Region(Node.leaf("status-menu", menu), null);
                        menu.attached(Root.this::invalidate);
                        menu.open();
                        return true;
                    });
                }
                view.attach(new View.Invalidation() {
                    @Override public void run() {
                        live();
                        eligibilityChanged = true;
                        dirty = true;
                    }

                    @Override public void region(Rect area) {
                        damage(Scope.this, leaf, area);
                    }

                    @Override public void content() {
                        region(new Rect(0, 0, leaf.content.width(), leaf.content.height()));
                    }
                });
            }
        }

        void replace(Region branch, Node replacement) {
            Scope.Candidate candidate = new Candidate(branch);
            int depth = 1;
            for (Region ancestor = branch.parent; ancestor != null; ancestor = ancestor.parent) {
                depth++;
            }
            Region next = replacement == null ? null : candidate.register(replacement, branch.parent, depth);
            Region owner = branch.parent;
            if (owner == null) {
                tree = next;
            } else {
                int index = owner.children.indexOf(branch);
                if (next == null) {
                    owner.children.remove(index);
                    owner.node.children.remove(index);
                    if (owner.node.areas != null) {
                        owner.node.areas.slots.remove(index);
                    }
                    if (owner.node.kind == Node.Kind.DOCK) {
                        owner.node.docks.remove(index);
                    }
                } else {
                    owner.children.set(index, next);
                    owner.node.children.set(index, replacement);
                }
                if (owner.active == branch) {
                    owner.active = next;
                }
            }
            String prior = focus == null ? null : focus.node.id;
            ArrayList<View> removed = new ArrayList<>();
            for (Region region : List.copyOf(regions.values())) {
                if (inside(region, branch)) {
                    regions.remove(region.node.id);
                    if (region.node.view != null) {
                        removed.add(region.node.view);
                    }
                    Region overlay = contexts.remove(region);
                    if (overlay != null) {
                        removed.add(overlay.node.view);
                        if (popup == overlay) {
                            popup = null;
                        }
                    }
                }
            }
            for (View view : removed) {
                views.remove(view);
            }
            regions.putAll(candidate.nodes);
            views.putAll(candidate.views);
            changed();
            if (inside(focus, branch)) {
                Region target = regions.get(prior);
                if (target == null || !target.focusable()) {
                    target = regions.get(fallbackId);
                }
                focus(target != null && target.focusable() ? target : first(tree));
            }
            if (inside(suspended, branch)) {
                suspended = null;
            }
            if (inside(previous, branch)) {
                previous = null;
            }
            attach(candidate.nodes, candidate.views);
            closeViews(removed);
        }

        void changed() {
            if (deferredPress) {
                cancelCapture();
            }
            layoutChanged = true;
            dirty = true;
        }

        void scrolled(Region target) {
            scrollTarget = target;
            projectionChanged = true;
            reveal = false;
            dirty = true;
        }

        void focus(Region target) {
            if (focus != target) {
                if (deferredPress && captured == focus) {
                    cancelCapture();
                }
                if (focus != null && focus.node.view != null) {
                    focus.node.view.blur();
                }
                previous = null;
                focus = target;
                if (target != null) {
                    scrollTarget = null;
                    layoutChanged |= target.select();
                    suspended = null;
                    reveal = true;
                }
            }
        }

        Region statusLeaf() {
            for (Region region : regions.values()) {
                if (region.node.view instanceof StatusBar) {
                    return region;
                }
            }
            return null;
        }

        void restoreMenu() {
            if (popup != null && !((Controls.Menu) popup.node.view).opened()) {
                popup = null;
                if (popupBar != null) {
                    popupBar.popupClosed();
                    popupBar = null;
                    popupAnchor = null;
                }
                projectionChanged = true;
            }
            if (previous != null && focus != null && focus.node.view instanceof Controls.Menu menu
                    && !menu.opened()) {
                Region prior = previous;
                previous = null;
                if (prior.focusable()) {
                    focus(prior);
                }
            }
        }

        void move(int direction) {
            if (eligibilityChanged) {
                traversal();
            }
            int start = focus == null ? -1 : focus.index;
            if (start < 0 && direction < 0) {
                start = 0;
            }
            for (int step = 1; step <= order.size(); step++) {
                Region target = order.get(Math.floorMod(start + direction * step, order.size()));
                if (target.focusable()) {
                    focus(target);
                    return;
                }
            }
        }

        private void traversal() {
            eligibilityChanged = false;
            ArrayList<Region> next = new ArrayList<>();
            for (Region region : order) {
                region.scrollStop = false;
            }
            int nearest = candidates.size();
            for (int i = candidates.size() - 1; i >= 0; i--) {
                Region region = candidates.get(i);
                if (region.node.kind == Node.Kind.SCROLL) {
                    region.scrollStop = nearest >= region.subtreeEnd; // No eligible descendant.
                }
                if (region.focusable()) {
                    next.add(region);
                    nearest = i;
                }
            }
            java.util.Collections.reverse(next);
            if (next.equals(sequence)) {
                return;
            }
            for (Region region : order) {
                region.index = -1;
            }
            sequence = List.copyOf(next);
            next.sort(Comparator.comparingInt(region -> region.node.tabOrder));
            order = next;
            for (int index = 0; index < order.size(); index++) {
                order.get(index).index = index;
            }
            traversalBuilds++;
        }

        private void project(Rect box) {
            List<Region> previous = leaves;
            leaves = new ArrayList<>();
            tracks = new ArrayList<>();
            tree.project(box, 0, 0, leaves, tracks);
            animations = leaves.stream().filter(leaf -> leaf.node.view instanceof AnimatedView).toList();
            if (!tracks.contains(scrollTarget)) {
                scrollTarget = null;
            }
            projectionChanged = false;
            for (Region leaf : previous) {
                if (leaf.node.view != null && views.containsKey(leaf.node.view) && !leaves.contains(leaf)) {
                    // A detached projection must not retain an address for local damage.
                    leaf.box = Region.HIDDEN;
                    leaf.content = Region.HIDDEN;
                    if (leaf.node.view instanceof AnimatedView animation) {
                        animation.exposed(false);
                    }
                    leaf.node.view.update(Region.HIDDEN);
                }
            }
        }

        private View popupView() {
            if (popup != null) {
                return popup.node.view;
            }
            if (focus != null && focus.node.view instanceof Controls.Menu menu && menu.opened()) {
                return menu;
            }
            if (focus != null && focus.node.view instanceof Controls.Choice choice && choice.opened()) {
                return choice;
            }
            return null;
        }

        private void cancelPopup() {
            View view = popupView();
            if (view != null) {
                view.blur();
                restoreMenu();
            }
            overlays.clear();
        }

        private void preparePopup() {
            overlays.clear();
            View view = popupView();
            if (view == null || viewport.height() == 0
                    || popupAnchor == null && (focus == null || !focus.visible())) {
                return;
            }
            Rect anchor = popupAnchor == null ? focus.content : popupAnchor;
            int width = Math.min(viewport.width(), view instanceof Controls.Menu ? 32 : Math.max(32, anchor.width()));
            int x = Math.min(anchor.x(), viewport.x() + viewport.width() - width);
            int y = anchor.y();
            int rows = view instanceof Controls.Menu menu ? menu.rows() : ((Controls.Choice) view).rows();
            if (popupAnchor != null) {
                if (viewport.height() < 2) {
                    cancelPopup();
                    return;
                }
                if (anchor.y() > viewport.y()) {
                    y = Math.max(viewport.y(), anchor.y() - rows);
                    rows = Math.min(rows, anchor.y() - y);
                } else {
                    y++;
                }
            } else if (view instanceof Controls.Choice || view instanceof Controls.Menu menu && menu.below()) {
                y++;
                if (view instanceof Controls.Choice && y + rows > viewport.y() + viewport.height()) {
                    y = Math.max(viewport.y(), anchor.y() - rows);
                }
            }
            int height = Math.min(rows, viewport.y() + viewport.height() - y);
            Rect area = new Rect(x, y, width, height);
            addOverlay(view, area);
            while (view instanceof Controls.Menu menu && menu.child() != null) {
                int step = Math.max(1, width - 3);
                int right = area.x() + step;
                int left = area.x() - step;
                int limit = viewport.x() + viewport.width() - width;
                int nextX = right <= limit ? right : left >= viewport.x() ? left
                        : Math.clamp(area.x() + 2, viewport.x(), limit);
                int nextHeight = Math.min(menu.child().rows(), viewport.height());
                int nextY = Math.min(area.y() + menu.selectedRow(), viewport.height() - nextHeight);
                area = new Rect(nextX, nextY, width, nextHeight);
                view = menu.child();
                addOverlay(view, area);
            }
        }

        private void addOverlay(View view, Rect area) {
            Region overlay = new Region(Node.leaf("popup", view).style("surface", "popup"), null);
            overlays.add(overlay);
            overlay.measure(theme, palette);
            overlay.arrange(area, palette, new ArrayList<>());
            overlay.project(area, 0, 0, new ArrayList<>(), new ArrayList<>());
            if (view instanceof Controls.Menu menu) {
                menu.resize(overlay.content);
            } else {
                view.update(overlay.content);
            }
        }

        void update(Rect box, Palette palette) {
            if (tree.node.beforeUpdate != null) {
                tree.node.beforeUpdate.run();
            }
            for (Region region : regions.values()) {
                Node node = region.node;
                if (node.enabledWhen != null && region.enabled != node.enabledWhen.getAsBoolean()) {
                    region.enabled = !region.enabled;
                    eligibilityChanged = true;
                }
                if (node.visibleWhen != null && region.shown != node.visibleWhen.getAsBoolean()) {
                    region.shown = !region.shown;
                    layoutChanged = true;
                }
            }
            layoutChanged |= tree.foreground(this == scope());
            if (layoutChanged || skin != theme || this.palette != palette || !box.equals(tree.box)) {
                skin = theme;
                this.palette = palette;
                tree.measure(theme, palette);
                candidates = new ArrayList<>();
                tree.arrange(box, palette, candidates);
                eligibilityChanged = true;
                layoutChanged = false;
                projectionChanged = true;
                reveal = true;
            }
            if (eligibilityChanged) {
                traversal();
            }
            if (order.isEmpty()) {
                if (focus != null) {
                    suspended = focus;
                    focus(null);
                }
            } else if (suspended != null && suspended.index >= 0 && suspended.focusable()) {
                focus(suspended);
            }
            if (reveal && focus != null && focus.index >= 0) {
                projectionChanged |= focus.reveal();
            }
            reveal = false;
            if (projectionChanged) {
                project(box);
            }
            for (Region leaf : leaves) {
                if (leaf.node.view != null) {
                    if (leaf.node.view instanceof Button button) {
                        button.defaultCommand(defaultButton);
                    } else if (leaf.node.view instanceof Controls.ManagedBar bar) {
                        bar.defaultCommand(defaultButton);
                    }
                    try {
                        leaf.node.view.update(leaf.content);
                    } catch (RuntimeException | Error failure) {
                        java.util.logging.Logger.getLogger(Root.class.getName()).warning(() ->
                                "Widget update failed in " + leaf.node.view.getClass().getName()
                                        + " at " + leaf.content);
                        throw failure;
                    }
                }
            }
            // A bar may precede the view that supplies its new scroll range.
            for (Region leaf : leaves) {
                if (leaf.node.view != null && leaf.node.view.focusDependsOnAllocation()
                        && leaf.focusable() != (leaf.index >= 0)) {
                    eligibilityChanged = true;
                    break;
                }
            }
            if (eligibilityChanged) {
                traversal();
            }
            if (focus == null || !present(focus) || !focus.focusable()) {
                Region fallback = regions.get(fallbackId);
                if (fallback != null && present(fallback) && fallback.focusable()) {
                    focus(fallback);
                } else {
                    Region target = leaves.stream().filter(Region::focusable).findFirst().orElse(null);
                    focus(target == null ? tracks.stream().filter(Region::focusable).findFirst().orElse(null) : target);
                }
            }
        }

        private boolean present(Region target) {
            return target.node.kind == Node.Kind.SCROLL || target.node.kind == Node.Kind.DIVIDER
                    ? tracks.contains(target) : leaves.contains(target);
        }

        @Override
        public void close() {
            if (handle != null) {
                handle.finalBounds = bounds;
                handle.layer = null;
            }
            List<AutoCloseable> owned = new ArrayList<>(updates.reversed());
            owned.addAll(views.keySet());
            closeViews(owned);
        }

        private void closeViews(Iterable<? extends AutoCloseable> owned) {
            RuntimeException failure = null;
            for (AutoCloseable view : owned) {
                try {
                    view.close();
                } catch (RuntimeException error) {
                    if (failure == null) {
                        failure = error;
                    } else if (failure != error) {
                        failure.addSuppressed(error);
                    }
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }
}
