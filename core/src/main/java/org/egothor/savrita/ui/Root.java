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
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.ui.Observation.*;
import org.egothor.savrita.ui.Delivery.Signal;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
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
    private final Delivery delivery = new Delivery();
    private final List<Owned> registrations = new ArrayList<>();
    private TextClipboard clipboard;
    private HostClipboard hostClipboard;
    private final Object identity = new Object();
    private long identitySequence;
    private long modalSequence;
    private Messages messages = UiOptions.DEFAULT.messages();
    private ActionSet applicationActions;
    private Signal<FocusChange> focusChanges;
    private Signal<ScopeChange> scopeChanges;
    private Signal<NodeChange> nodeChanges;
    private Signal<WindowChange> windowChanges;
    private Signal<DialogOutcome> dialogOutcomes;
    private Signal<Activation> activations;
    private Target lastFocus;
    private ScopeId lastScope;
    private boolean exitRequested;
    private Runnable quitPolicy;
    private final int minimumWidth;
    private final int minimumHeight;
    private final Scope base;
    private final Map<Screen.Input, Command> bindings = new HashMap<>();
    private final Map<Character, Command> mnemonics = new HashMap<>();
    private Map<Builtin, Character> builtinMnemonics = Map.of(
            Builtin.CYCLE, 'w', Builtin.CONTEXT, 'c', Builtin.CLOSE, 'x', Builtin.ZOOM, 'z',
            Builtin.MOVE, 'm', Builtin.RESIZE, 'r', Builtin.SYSTEM_MENU, 'y');
    private final List<Scope> layers = new ArrayList<>();
    private Scope selected;
    private Scope layingOut;
    private Rect viewport;
    private int zoomTop;
    private int zoomRight;
    private int zoomBottom;
    private int zoomLeft;
    private List<Rect> geometry = List.of();
    private Set<Integer> shadowIndices = Set.of();
    private List<Visibility> masks = List.of();
    private int builds;
    private FrameControl operation;
    private Region captured;
    private Rect heldGeometry;
    private int thumbGrab = -1;
    private Rect grabTrack;
    private boolean deferredPress;
    private Preferences preferences;

    void preferences(Preferences settings) {
        live();
        if (preferences != null) {
            throw new IllegalStateException("Preferences already installed");
        }
        preferences = settings;
        own(settings::retire);
    }

    void advancePreferences(Resources resources) {
        if (preferences != null) {
            preferences.advance(resources);
        }
    }

    Rect preferenceBounds() {
        int width = viewport == null ? 38 : Math.min(68, viewport.width());
        int height = viewport == null ? 10 : Math.min(18, viewport.height() - 2);
        return new Rect(0, 1, Math.max(12, width), Math.max(6, height));
    }

    // Match the palette's attachment and modal lifetime checks across dismissal.
    java.util.function.BooleanSupplier preferenceOrigin() {
        Scope origin = scope();
        Target attachment = origin.tree.identity;
        long expected = modalSequence + 1;
        return () -> !closed && scope() == origin && origin.tree.identity == attachment
                && expected == modalSequence && !exitRequested;
    }
    private Rect dragOrigin;
    private TitlePress titlePress;

    // A title click is eligible for a second press only until motion or another action.
    private record TitlePress(Window window, int x, int y, long time) {}
    private int pressX;
    private int pressY;
    private boolean resizing;
    private Theme theme;
    private Palette previewPalette;
    private GlyphSet glyphs = GlyphSet.LEGACY;
    private boolean repaint;
    private boolean asciiLayout;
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
     * @throws IllegalArgumentException for invalid limits, aliasing, duplicate IDs, system menus or heading mnemonics,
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
        base = new Scope(content, Objects.requireNonNull(fallbackId), false);
        layers.add(base);
        selected = base;
        timer.setRemoveOnCancelPolicy(true);
        base.attach();
        lastScope = base.id;
    }

    private void live() {
        if (closed || owner != Thread.currentThread()) {
            throw new IllegalStateException("Root closed or wrong thread");
        }
    }

    /**
     * Returns this session's plain text commands. They resolve the eligible
     * editing target on each invocation, including from an open menu.
     *
     * @return the root-owned clipboard
     * @throws IllegalStateException on another thread or after closure
     */
    public TextClipboard clipboard() {
        live();
        if (clipboard == null) {
            clipboard = new TextClipboard(this);
        }
        return clipboard;
    }

    private void clipboardChanged() {
        if (!closed && clipboard != null) {
            clipboard.changed();
        }
    }

    /**
     * Authorizes explicit host clipboard exports on this root. Install once
     * before opening a system menu. Existing system headings gain the shared
     * command and its shortcut hint. The caller retains the provider and runs
     * the session with the same resources. No selection is exported at setup.
     *
     * @param resources owner-thread resource controller for this session
     * @param provider trusted application adapter for bounded export
     * @param shortcut host copy gesture, either HOST_COPY or HOST_COPY_ALT
     * @return owner-scoped export commands and dispositions
     * @throws IllegalStateException if already configured, closed, on another
     * thread, or a system heading is open
     * @throws IllegalArgumentException for an unsupported shortcut, duplicate
     * command ID or a system heading without capacity
     * @throws NullPointerException for a null argument
     */
    public HostClipboard hostClipboard(Resources resources, HostClipboard.Provider provider, Screen.Key shortcut) {
        live();
        delivery.mutation();
        if (hostClipboard != null) {
            throw new IllegalStateException("Host clipboard already configured");
        }
        HostClipboard host = new HostClipboard(this, resources, provider, shortcut);
        List<Controls.Menu> menus = base.views.keySet().stream().filter(Controls.Menu.class::isInstance)
                .map(Controls.Menu.class::cast).filter(Controls.Menu::system).toList();
        menus.forEach(menu -> menu.checkHostCommand(host.command()));
        menus.forEach(menu -> menu.appendHostCommand(host));
        hostClipboard = host;
        return host;
    }

    void hostMenuOpened() {
        if (hostClipboard != null) {
            hostClipboard.menuOpened();
        }
    }

    View hostTarget(boolean menu) {
        live();
        Scope active = scope();
        View popup = active.popupView();
        if (popup != null && (!(popup instanceof Controls.Menu heading) || !heading.system())) {
            return null;
        }
        // Opening the system menu may cover the original selection. Only a
        // selection captured before that overlay can survive its occlusion.
        return clipboardTarget(menu);
    }

    View clipboardTarget() {
        return clipboardTarget(false);
    }

    private View clipboardTarget(boolean menu) {
        live();
        Scope active = scope();
        Region target = active.focus;
        if (target != null && target.node.view instanceof Controls.Menu) {
            target = active.previous;
        }
        if (target == null || operation != null || !target.focusable() || !active.views.containsKey(target.node.view)
                || prepared && (!fits(viewport) || active.mask == null || !menu && !active.mask.intersects(target.content))) {
            return null;
        }
        return target.node.view instanceof HelpBrowser browser ? browser.viewer : target.node.view;
    }

    /**
     * Identifies the current input scope.
     *
     * @return root-qualified scope identity
     */
    public ScopeId activeScope() {
        live();
        return scope().id;
    }

    /**
     * Reads the current focus, including an active popup.
     *
     * @return qualified target or null when there is no focus
     */
    public Target focusTarget() {
        live();
        Scope active = scope();
        Region target = active.popup == null ? active.focus : active.popup;
        return target == null ? null : target.identity;
    }

    /**
     * Reads the active floating window.
     *
     * @return active window or empty for the base
     */
    public java.util.Optional<Window> activeWindow() {
        live();
        return java.util.Optional.ofNullable(scope().handle);
    }

    /**
     * Requests a normal session exit after this turn. Applications decide
     * whether to call this method after their own confirmation and save checks.
     *
     * @throws IllegalStateException for a closed root, wrong thread or active modal
     */
    public void requestExit() {
        live();
        delivery.mutation();
        if (scope().modal) {
            throw new IllegalStateException("Modal barrier");
        }
        exitRequested = true;
    }

    boolean exitRequested() {
        return exitRequested;
    }

    /**
     * Routes an interactive terminal quit to the application. End of input
     * still terminates the session. Use requestExit after a deferred decision.
     *
     * @param policy owner-thread quit action
     */
    public void onQuit(Runnable policy) {
        quitPolicy(Objects.requireNonNull(policy));
    }

    void quitPolicy(Runnable policy) {
        live();
        quitPolicy = policy;
    }

    boolean requestUserQuit() {
        if (quitPolicy == null) {
            return false;
        }
        quitPolicy.run();
        return true;
    }

    boolean confidentialFocus() {
        Scope active = scope();
        return active.popupView() == null && active.focus != null
                && active.focus.node.view instanceof Controls.Field field && field.masked();
    }

    /**
     * Inserts a confidential keystroke or paste into the exposed, focused
     * password editor. The owner retains the supplied array and must erase
     * it after dispatch. Ordinary text events cannot carry confidential values.
     * Disabled, read-only or covered controls do not accept edits.
     *
     * @param units mutable input for this turn
     * @throws IllegalStateException for a closed root, wrong thread or ordinary focus
     * @throws NullPointerException for null units
     */
    public void inputSecret(char[] units) {
        live();
        Objects.requireNonNull(units);
        if (!confidentialFocus()) {
            throw new IllegalStateException("Expected a confidential field");
        }
        Cause prior = delivery.begin(Cause.KEYBOARD);
        try {
            Scope active = scope();
            if (active.focus.focusable() && (!prepared || fits(viewport))
                    && (active != base || layers.size() == 1 || active.mask == null
                        || active.mask.intersects(active.focus.content))) {
                cancelCapture();
                dragOrigin = null;
                titlePress = null;
                dirty = true;
                active.eligibilityChanged = true;
                ((Controls.Field) active.focus.node.view).insertSecret(units);
            }
        } finally {
            finish(prior);
        }
    }

    /**
     * Observes qualified focus changes on the owner thread, without replay.
     * The event compares the previous and new focus targets. A repeated focus operation is silent. Close the
     * registration on the owner thread. Detachment retires it.
     *
     * @param listener callback registered once
     * @return scoped removal handle
     * @throws IllegalStateException for a closed root or wrong thread
     * @throws NullPointerException for a null listener
     */
    public Subscription observeFocus(Consumer<FocusChange> listener) {
        live();
        if (focusChanges == null || !focusChanges.active()) {
            focusChanges = new Signal<>(delivery);
            lastFocus = focusTarget();
        }
        return focusChanges.subscribe(listener);
    }

    /**
     * Observes active scope transitions on the owner thread, without replay.
     * Scope changes follow deactivation and precede the new window activation. A modal prevents switching to
     * the underlying scope. Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener callback registered once
     * @return scoped removal handle
     * @throws IllegalStateException for a closed root or wrong thread
     * @throws NullPointerException for a null listener
     */
    public Subscription observeScope(Consumer<ScopeChange> listener) {
        live();
        if (scopeChanges == null) {
            scopeChanges = new Signal<>(delivery);
        }
        return scopeChanges.subscribe(listener);
    }

    /**
     * Observes effective availability and exposure changes on the owner thread, without replay.
     * Layout compares effective enablement and visible cells. The first sample establishes the baseline.
     * Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener callback registered once
     * @return scoped removal handle
     * @throws IllegalStateException for a closed root or wrong thread
     * @throws NullPointerException for a null listener
     */
    public Subscription observeNodes(Consumer<NodeChange> listener) {
        live();
        if (nodeChanges == null || !nodeChanges.active()) {
            nodeChanges = new Signal<>(delivery);
            for (Scope layer : layers) {
                layer.observeNodes(false);
            }
        }
        return nodeChanges.subscribe(listener);
    }

    /**
     * Observes window lifetime and zoom changes on the owner thread, without replay.
     * Window lifetime and activation are independent of geometry changes. A closed window no longer accepts
     * commands. Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener callback registered once
     * @return scoped removal handle
     * @throws IllegalStateException for a closed root or wrong thread
     * @throws NullPointerException for a null listener
     */
    public Subscription observeWindows(Consumer<WindowChange> listener) {
        live();
        if (windowChanges == null) {
            windowChanges = new Signal<>(delivery);
        }
        return windowChanges.subscribe(listener);
    }

    /**
     * Observes built-in dialog dispositions on the owner thread, without replay.
     * Only built-in dialog outcomes carry a disposition. Generic modal windows have ordinary window lifetime
     * events. Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener callback registered once
     * @return scoped removal handle
     * @throws IllegalStateException for a closed root or wrong thread
     * @throws NullPointerException for a null listener
     */
    public Subscription observeDialogs(Consumer<DialogOutcome> listener) {
        live();
        if (dialogOutcomes == null) {
            dialogOutcomes = new Signal<>(delivery);
        }
        return dialogOutcomes.subscribe(listener);
    }

    /**
     * Observes routed command attempts across owned surfaces on the owner thread, without replay.
     * A routed attempt reports its outcome after invocation. Direct calls to a command bypass this channel.
     * Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener callback registered once
     * @return scoped removal handle
     * @throws IllegalStateException for a closed root or wrong thread
     * @throws NullPointerException for a null listener
     */
    public Subscription observeCommands(Consumer<Activation> listener) {
        live();
        if (activations == null) {
            activations = new Signal<>(delivery);
        }
        return activations.subscribe(listener);
    }

    private void transitions() {
        if (closed) {
            return;
        }
        ScopeId current = scope().id;
        if (!current.equals(lastScope)) {
            ScopeId previous = lastScope;
            lastScope = current;
            if (windowChanges != null && windowChanges.active()) {
                for (Scope layer : layers) {
                    if (layer != base && layer.id.equals(previous)) {
                        windowEvent(layer, WindowKind.DEACTIVATED, layer.bounds, layer.bounds);
                    }
                }
            }
            if (scopeChanges != null && scopeChanges.active()) {
                scopeChanges.emit(new ScopeChange(previous, current, delivery.cause()));
            }
            if (scope() != base) {
                windowEvent(scope(), WindowKind.ACTIVATED, scope().bounds, scope().bounds);
            }
        }
        if (focusChanges != null && focusChanges.active()) {
            Target currentFocus = focusTarget();
            if (!Objects.equals(lastFocus, currentFocus)) {
                Target previous = lastFocus;
                lastFocus = currentFocus;
                focusChanges.emit(new FocusChange(previous, currentFocus, delivery.cause()));
            }
        }
        if (hostClipboard != null) {
            if (!(scope().popupView() instanceof Controls.Menu menu && menu.system())) {
                hostClipboard.menuClosed();
            }
            hostClipboard.checkScope();
        }
        clipboardChanged();
    }

    private void windowEvent(Scope layer, WindowKind kind, Rect before, Rect after) {
        if (windowChanges != null && windowChanges.active()) {
            windowChanges.emit(new WindowChange(layer.id, kind, before, after, delivery.cause()));
        }
    }

    private void finish(Cause prior) {
        try {
            transitions();
        } finally {
            delivery.end(prior);
        }
    }

    boolean observesCommands() {
        return activations != null && activations.active();
    }

    void commandEvent(Activation result) {
        if (observesCommands()) {
            activations.emit(result);
        }
    }

    private void invoke(Command command, Observation.Surface source) {
        Invocation.run(this, scope().tree.identity, source, command, delivery.cause(), null);
    }

    Messages messages() {
        return messages;
    }

    void applicationActions(ActionSet actions) {
        applicationActions = actions;
        messages = actions.messages();
        for (View view : base.views.keySet()) {
            localize(view);
        }
    }

    private void localize(View view) {
        ControlEvents events = ControlEvents.of(view);
        if (events != null) {
            events.messages = messages;
        }
        if (view instanceof ErrorDisplay report) {
            report.messages = messages;
        }
        if (view instanceof Controls.StatusText status) {
            status.messages = messages;
        }
        if (view instanceof Controls.Field field) {
            field.editorMessages(messages);
        }
        if (view instanceof Controls.Choice choice) {
            choice.suggestionMessages(messages);
        } else if (view instanceof FilePicker picker) {
            picker.messages(messages);
        }
    }

    /**
     * Opens a searchable modal for the active window's placed commands or
     * the application commands when no local action set is installed.
     * A modal never inherits application commands. This method binds no key.
     *
     * @return the palette window, closed by cancellation or explicit choice
     * @throws IllegalStateException for an unavailable scope, popup or closed root
     * @throws IllegalArgumentException for more than 128 discoverable commands
     */
    public Window palette() {
        live();
        Scope origin = scope();
        ActionSet actions = origin.commands;
        if (actions == null && !origin.modal) {
            actions = applicationActions;
        }
        if (actions == null || origin.popupView() != null || operation != null) {
            throw new IllegalStateException("No available command scope");
        }
        Target attachment = origin.tree.identity;
        Target focusedAttachment = focusTarget();
        Region menu = actions == applicationActions ? base.regions.get("menu") : null;
        Controls.Menu presentation = menu != null && menu.node.view instanceof Controls.Menu bar ? bar : null;
        long expected = modalSequence + 1;
        return new CommandPalette(actions, presentation, (window, command) -> {
            live();
            if (window.layer != scope()) {
                return;
            }
            window.close();
            if (!closed && scope() == origin && origin.tree.identity == attachment && expected == modalSequence
                    && Objects.equals(focusedAttachment, focusTarget())
                    && !exitRequested && origin.popupView() == null
                    && (presentation == null || presentation.permits(command))) {
                invoke(command, Observation.Surface.ACTION_SET);
            }
        }).open(this);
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
        delivery.mutation();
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
        return dirty || repaint || !changes.isEmpty();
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
        delivery.mutation();
        Region leaf = region(id);
        if (leaf.node.view == null) {
            throw new IllegalArgumentException("Expected a leaf");
        }
        damage(scope(), leaf, area);
    }

    /**
     * Returns the selected immutable glyph catalogue independently of screen restrictions.
     *
     * @return the current decoration policy
     * @throws IllegalStateException if closed or called off the owner thread
     */
    public GlyphSet glyphs() {
        live();
        return glyphs;
    }

    /**
     * Switches the single-cell catalogue. A legacy/modern change can require
     * layout for window chrome and collection tracks.
     *
     * @param set immutable decorations for all owned layers
     * @throws IllegalStateException if closed or called off the owner thread
     * @throws NullPointerException for a null catalogue
     */
    public void glyphs(GlyphSet set) {
        delivery.mutation();
        live();
        if (glyphs != Objects.requireNonNull(set)) {
            if (glyphs.legacy() != set.legacy()) {
                cancelCapture();
                for (Scope layer : layers) {
                    if (layer.caption != null || layer.regions.values().stream().anyMatch(region ->
                            region.node.kind == Node.Kind.SCROLL || region.node.kind == Node.Kind.TABS
                                    || region.node.view instanceof ScrollBar || region.node.view instanceof Virtual)) {
                        layer.layoutChanged = true;
                        dirty = true;
                    }
                }
                dirty |= scope().popupView() != null;
            }
            glyphs = set;
            for (Scope layer : layers) {
                layer.tree.border = layer.frameShape();
            }
            repaint = true;
        }
    }

    /**
     * Prepares layout using the actual terminal character policy.
     * Sessions call this automatically. Direct callers may use it before painting.
     *
     * @param profile current dimensions and display policy
     * @throws IllegalStateException if closed or called off the owner thread
     * @throws NullPointerException for a null profile
     */
    public void updateProfile(Screen.Profile profile) {
        live();
        delivery.mutation();
        if (asciiLayout != profile.ascii()) {
            asciiLayout = profile.ascii();
            dirty = true;
            for (Scope layer : layers) {
                layer.layoutChanged = true;
            }
        }
        update(new Rect(0, 0, profile.columns(), profile.rows()), profile.palette());
    }

    // A window can own input while the desktop behind it remains exposed.
    void invalidateWorkspace() {
        delivery.mutation();
        Region leaf = base.regions.get("workspace");
        if (leaf != null) {
            damage(base, leaf, new Rect(0, 0, leaf.content.width(), leaf.content.height()));
        }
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

    Screen.Profile displayProfile(Screen.Profile actual) {
        if (previewPalette == null) {
            return actual;
        }
        Palette palette = switch (actual.palette()) {
            case UNKNOWN, MONO -> actual.palette();
            case ANSI16 -> previewPalette == Palette.RGB || previewPalette == Palette.ANSI256
                    ? Palette.ANSI16 : previewPalette;
            case ANSI256 -> previewPalette == Palette.RGB ? Palette.ANSI256 : previewPalette;
            case RGB -> previewPalette;
        };
        return new Screen.Profile(actual.columns(), actual.rows(), actual.ascii() || glyphs == GlyphSet.ASCII,
                palette, actual.mouse());
    }

    /**
     * Reads the current stylesheet on the owner thread.
     *
     * @return installed theme
     */
    public Theme theme() {
        live();
        return theme;
    }

    /**
     * Switches skin while preserving retained controls and selection.
     *
     * @param theme validated skin
     * @throws NullPointerException for a null theme
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public void theme(Theme theme) {
        delivery.mutation();
        live();
        this.theme = Objects.requireNonNull(theme);
        if (deferredPress) {
            cancelCapture();
        }
        dirty = true;
    }

    /**
     * Adds one session command after focused and ancestor handlers.
     * Mnemonics, pointer events, wheel steps, text, clipboard shortcuts, paste
     * limits, resize and quit remain reserved. A modal blocks these bindings.
     *
     * @param key unreserved keyboard gesture
     * @param command shared action
     * @throws IllegalArgumentException for duplicate or reserved keys
     * @throws NullPointerException for a null command
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public void bind(Screen.Key key, Command command) {
        live();
        bind(new Screen.Input(key), command);
    }

    /**
     * Registers an exact application gesture after focused and window-local handlers.
     * Use {@link #mnemonic(char, Command)} for Alt letters. A modal or popup
     * suppresses application bindings.
     *
     * @param input function, control, modified character, keypad or navigation event
     * @param command shared action
     * @throws IllegalArgumentException for reserved input or a duplicate gesture
     * @throws NullPointerException for a null argument
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public void bind(Screen.Input input, Command command) {
        live();
        Objects.requireNonNull(command);
        boolean reserved = switch (input.key()) {
            case MNEMONIC, CLICK, DRAG, RELEASE, WHEEL_UP, WHEEL_DOWN, TEXT, PASTE_TEXT,
                    PASTE_LIMIT, RESIZE, QUIT, COPY, PASTE, HOST_COPY, HOST_COPY_ALT -> true;
            default -> false;
        };
        checkStatusBinding(input, command);
        if (reserved || bindings.putIfAbsent(input, command) != null) {
            throw new IllegalArgumentException("Reserved or duplicate binding: " + input);
        }
    }

    private void checkStatusBinding(Screen.Input input, Command command) {
        if (input.key() == Screen.Key.FUNCTION && input.standard()) {
            for (View view : base.views.keySet()) {
                if (view instanceof StatusBar bar) {
                    bar.checkBinding(input, command);
                }
            }
        }
    }

    void checkStatusLayout(StatusBar.Layout layout) {
        bindings.forEach((input, command) -> StatusBar.checkBinding(layout, input, command));
    }

    /**
     * Built-in actions that can use an unclaimed Alt letter in the current scope.
     */
    public enum Builtin {
        /**
         * Cycles modeless windows and the base when multiple trees are open.
         */
        CYCLE,
        /**
         * Opens the nearest context menu or dismisses it when its active level
         * has no mnemonic for the same letter.
         */
        CONTEXT,
        /**
         * Requests dismissal of the active window through its close policy.
         */
        CLOSE,
        /**
         * Toggles zoom on an eligible window.
         */
        ZOOM,
        /**
         * Starts arrow-key movement of an eligible window.
         */
        MOVE,
        /**
         * Starts arrow-key resizing of an eligible window.
         */
        RESIZE,
        /**
         * Opens the enabled system menu outside modal scopes.
         */
        SYSTEM_MENU
    }

    /**
     * Returns the configured fallback letters, including those shadowed by
     * an explicit assignment or unavailable in the current context.
     *
     * @return immutable snapshot of the configured actions and lowercase letters
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public Map<Builtin, Character> builtinMnemonics() {
        live();
        return builtinMnemonics;
    }

    /**
     * Replaces the complete fallback map atomically. Omit an action to disable
     * its Alt shortcut. Existing explicit bindings retain priority. Movement
     * or resizing already in progress continues until Enter or Escape.
     *
     * @param assignments distinct lowercase ASCII letters keyed by built-in action
     * @throws IllegalArgumentException for an invalid or repeated letter
     * @throws NullPointerException for a null map, action or letter
     * @throws IllegalStateException for a closed root or wrong thread
     */
    public void builtinMnemonics(Map<Builtin, Character> assignments) {
        live();
        Map<Builtin, Character> candidate = Map.copyOf(assignments);
        Set<Character> letters = new HashSet<>();
        for (char letter : candidate.values()) {
            Controls.Menu.validateMnemonic(letter);
            if (!letters.add(letter)) {
                throw new IllegalArgumentException("Duplicate built-in shortcut: Alt+" + letter);
            }
        }
        builtinMnemonics = candidate;
    }

    /**
     * Binds a shared Alt command outside modal scopes. Window-local controls
     * and headings can shadow it. Explicit commands precede built-in defaults.
     *
     * @param letter lowercase ASCII letter
     * @param command non-null command
     * @throws IllegalArgumentException for an invalid or duplicate base mnemonic
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void mnemonic(char letter, Command command) {
        live();
        Controls.Menu.validateMnemonic(letter);
        if (base.hasLink(letter) || base.views.keySet().stream().anyMatch(view -> view instanceof Controls.Menu menu
                && menu.headingKeys().contains(letter))
                || mnemonics.putIfAbsent(letter, Objects.requireNonNull(command)) != null) {
            throw new IllegalArgumentException("Already bound: Alt+" + letter);
        }
    }

    void checkBindings(Controls.Menu menu, StatusBar status) {
        live();
        if (delivery.busy() || exitRequested || operation != null || captured != null || dragOrigin != null
                || scope().statusLayout != null
                || layers.stream().anyMatch(layer -> layer.modal || layer.popupView() != null)
                || menu != null && (!base.views.containsKey(menu) || menu.opened())
                || status != null && !base.views.containsKey(status)
                || base.views.keySet().stream().anyMatch(view -> view instanceof StatusBar && view != status
                        || view instanceof Controls.Menu other && !other.system() && other != menu)) {
            throw new IllegalStateException("Bindings require an idle, attached application shell");
        }
    }

    void rebind(ActionSet next, Controls.Menu menu, Map<Character, Controls.Menu.Heading> headings) {
        Shortcuts previous = applicationActions.shortcuts();
        Shortcuts replacement = next.shortcuts();
        Map<FunctionKey, Command> oldKeys = previous.assignments();
        Map<FunctionKey, Command> newKeys = replacement.assignments();
        for (FunctionKey key : newKeys.keySet()) {
            if (bindings.containsKey(key.input()) && !oldKeys.containsKey(key)) {
                throw new IllegalArgumentException("Already bound: " + key);
            }
        }
        for (char letter : headings.keySet()) {
            if (base.hasLink(letter) || mnemonics.containsKey(letter) || base.views.keySet().stream().anyMatch(
                    view -> view != menu && view instanceof Controls.Menu other
                            && other.headingKeys().contains(letter))) {
                throw new IllegalArgumentException("Already bound: Alt+" + letter);
            }
        }
        oldKeys.keySet().forEach(key -> bindings.remove(key.input()));
        newKeys.forEach((key, command) -> bindings.put(key.input(), command));
        if (menu != null) {
            menu.rebind(headings, previous, replacement);
        }
        applicationActions = next;
        dirty = true;
    }

    void bindShortcuts(Map<FunctionKey, Command> shortcuts) {
        live();
        for (FunctionKey key : shortcuts.keySet()) {
            checkStatusBinding(key.input(), shortcuts.get(key));
            if (bindings.containsKey(key.input())) {
                throw new IllegalArgumentException("Already bound: " + key);
            }
        }
        shortcuts.forEach((key, command) -> bindings.put(key.input(), command));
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
        delivery.mutation();
        Region region = region(id);
        if (region.shown != visible) {
            Cause prior = delivery.batch(delivery.cause());
            try {
                region.shown = visible;
                scope().changed();
                region.availability(region.enabled, !visible, delivery.cause());
            } finally {
                delivery.end(prior);
            }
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
        delivery.mutation();
        Region region = region(id);
        if (region.enabled != enabled) {
            Cause prior = delivery.batch(delivery.cause());
            try {
                region.enabled = enabled;
                scope().changed();
                region.availability(!enabled, region.shown, delivery.cause());
            } finally {
                delivery.end(prior);
            }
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
        delivery.mutation();
        Region container = region(id);
        if (!container.pages() || index < 0 || index >= container.children.size()) {
            throw new IllegalArgumentException("Expected a stack and a valid page index");
        }
        Region page = container.children.get(index);
        if (!page.enabled()) {
            throw new IllegalArgumentException("Page unavailable");
        }
        if (container.active != page) {
            Cause prior = delivery.batch(delivery.cause());
            try {
                container.selectPage(page);
                scope().changed();
                if (scope().focus != container && inside(scope().focus, container)) {
                    scope().focus(scope().first(page));
                }
            } finally {
                finish(prior);
            }
        }
    }

    /**
     * Observes stack page changes, including fallback after a page becomes unavailable.
     * The old and new pages identify an actual selection change. Replacement retires the subscription. Close
     * the registration on the owner thread. Detachment retires it.
     *
     * @param id stack in the active scope
     * @param listener owner-thread observer without replay
     * @return scoped removal handle retired with the stack
     * @throws IllegalArgumentException for a missing ID or a non-stack
     */
    public Subscription observeStack(String id, Consumer<Observation.StackChange> listener) {
        Region stack = region(id);
        if (stack.node.kind != Node.Kind.STACK) {
            throw new IllegalArgumentException("Expected a stack");
        }
        return stack.observeStack(listener);
    }

    /**
     * Observes effective split positions after layout, excluding unchanged or clamped moves.
     * The new position is the effective allocation after clamping. The first allocation establishes the
     * baseline. Close the registration on the owner thread. Detachment retires it.
     *
     * @param id split pane in the active scope
     * @param listener owner-thread observer without replay
     * @return scoped removal handle retired with the pane
     * @throws IllegalArgumentException for a missing ID or a non-divider
     */
    public Subscription observeDivider(String id, Consumer<Observation.DividerChange> listener) {
        return divider(id).observeDivider(listener);
    }

    private Region divider(String id) {
        Region pane = region(id);
        if (pane.node.kind != Node.Kind.DIVIDER) {
            throw new IllegalArgumentException("Expected a split pane");
        }
        return pane;
    }

    private Region divider(Target target) {
        Region pane = divider(target.id());
        if (!pane.identity.equals(target)) {
            throw new IllegalArgumentException("Inactive or retired divider");
        }
        return pane;
    }

    /**
     * Resolves a split pane in the active scope for generation-checked access.
     *
     * @param id local split ID
     * @return current attachment
     * @throws IllegalArgumentException for an absent or non-split ID
     * @throws IllegalStateException on a closed root or off owner
     */
    public Target dividerTarget(String id) {
        return divider(id).identity;
    }

    /**
     * Reads the remembered first-pane length.
     *
     * @param target active split attachment
     * @return cells before the divider, or -1 for automatic centering
     * @throws IllegalArgumentException for a stale, foreign or non-split target
     * @throws IllegalStateException on a closed root or off owner
     */
    public int preferredDivider(Target target) {
        return divider(target).preferredDivider();
    }

    /**
     * Reads the last allocated first-pane length.
     *
     * @param target active split attachment
     * @return clamped cell count, or -1 before allocation
     * @throws IllegalArgumentException for a stale, foreign or non-split target
     * @throws IllegalStateException on a closed root or off owner
     */
    public int effectiveDivider(Target target) {
        return divider(target).effectiveDivider();
    }

    /**
     * Requests a first-pane length for the next layout. Only effective changes
     * notify divider observers. A temporary clamp preserves the request.
     *
     * @param target active split attachment
     * @param cells 0 through 65535 cells, or -1 to center automatically
     * @throws IllegalArgumentException for an invalid position or attachment
     * @throws IllegalStateException on a closed root, off owner or during forbidden mutation
     */
    public void preferDivider(Target target, int cells) {
        delivery.mutation();
        Region pane = divider(target);
        if (pane.preferredDivider() != cells) {
            pane.preferDivider(cells);
            scope().changed();
        }
    }

    /**
     * Observes selection and page availability on this attachment. No replay.
     * Page availability and selection are distinct events. Changing eligibility may trigger a subsequent
     * fallback. Close the registration on the owner thread. Detachment retires it.
     *
     * @param id active scope tab strip
     * @param listener owner-thread observer
     * @return scoped removal handle
     */
    public Subscription observeTabs(String id, Consumer<Observation.TabChange> listener) {
        return tabs(id).observeTabs(listener);
    }

    /**
     * Reads the current tab selection.
     *
     * @param id active scope tab strip
     * @return selected page attachment or null
     */
    public Target selectedTab(String id) {
        return tabs(id).activeId();
    }

    private Region tabs(String id) {
        Region strip = region(id);
        if (strip.node.kind != Node.Kind.TABS) {
            throw new IllegalArgumentException("Expected a tab strip");
        }
        return strip;
    }

    /**
     * Observes local viewport and thumb changes without replay.
     * Viewport changes and capture milestones are separate. A rejected or ineffective move leaves the range
     * unchanged. Close the registration on the owner thread. Detachment retires it.
     *
     * @param id active scope scroll region
     * @param listener owner-thread observer
     * @return scoped removal handle
     */
    public Subscription observeScroll(String id, Consumer<Observation.ScrollChange> listener) {
        return scrollRegion(id).observeScroll(listener);
    }

    /**
     * Reads the current measured local range.
     *
     * @param id active scope scroll region
     * @return viewport in cells
     */
    public Observation.Viewport viewport(String id) {
        return scrollRegion(id).range();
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
        delivery.mutation();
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyReplace(id, replacement);
        } finally {
            finish(prior);
        }
    }

    private void applyReplace(String id, Node replacement) {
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyRemove(id);
        } finally {
            finish(prior);
        }
    }

    private void applyRemove(String id) {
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyMenu(id);
        } finally {
            finish(prior);
        }
    }

    /**
     * Opens a configured system heading from the base bar without moving a
     * floating window behind the base. A modal always blocks the request.
     *
     * @param id base menu ID
     * @throws IllegalArgumentException for an unavailable or non-system heading
     * @throws IllegalStateException for a modal barrier or invalid owner
     */
    public void openSystemMenu(String id) {
        live();
        if (scope().modal) {
            throw new IllegalStateException("Modal barrier");
        }
        Region heading = base.regions.get(id);
        if (heading == null || !heading.enabled() || !(heading.node.view instanceof Controls.Menu menu)
                || !menu.system()) {
            throw new IllegalArgumentException("Expected an available system menu");
        }
        if (scope() == base) {
            openMenu(id);
        } else {
            Cause prior = delivery.begin(delivery.cause());
            try {
                openSystemPopup(heading, menu);
            } finally {
                finish(prior);
            }
        }
    }

    private void openSystemPopup(Region heading, Controls.Menu menu) {
        Scope active = scope();
        active.cancelPopup();
        active.popup = heading;
        active.popupAnchor = heading.content;
        menu.open();
        active.projectionChanged = true;
        dirty = true;
    }

    private boolean openHeading(Scope owner, char letter) {
        for (Region heading : owner.regions.values()) {
            if (heading.node.view instanceof Controls.Menu menu && menu.headingKeys().contains(letter)
                    && heading.focusable() && (!prepared || heading.visible() || heading.pagedHeading())) {
                // Match a click on the ordinary base heading, including command scope.
                Scope origin = scope();
                if (owner != origin) {
                    activate(owner);
                }
                focusMenu(owner, heading);
                owner.headingOrigin = origin == owner ? null : origin;
                menu.openHeading(letter);
                return true;
            }
        }
        return false;
    }

    private void applyMenu(String id) {
        Region target = region(id);
        if (!(target.node.view instanceof Controls.Menu menu) || !target.focusable()) {
            throw new IllegalArgumentException("Expected an available menu");
        }
        focusMenu(scope(), target);
        menu.open();
    }

    private void focusMenu(Scope active, Region target) {
        if (active.focus != target) {
            Region previous = active.previous == null ? active.focus : active.previous;
            active.focus(target);
            active.previous = previous;
        }
    }

    /**
     * Associates a menu with a region and its descendants. The scope owns
     * the menu until removal or close. Nearest association takes precedence.
     *
     * @param id region ID
     * @param menu fresh menu instance
     * @throws IllegalArgumentException for a duplicate association, owned menu, main heading shortcut,
     * unknown ID or exhausted node budget
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void context(String id, Controls.Menu menu) {
        Region target = region(id);
        Scope active = scope();
        Objects.requireNonNull(menu);
        if (!menu.headingKeys().isEmpty() || active.contexts.containsKey(target)
                || owned(menu) || count() >= MAX_NODES) {
            throw new IllegalArgumentException("Context already bound, owned or over budget");
        }
        Region overlay = new Region(Node.leaf(id, menu), null);
        active.contexts.put(target, overlay);
        active.views.put(menu, overlay);
        overlay.identity = new Target(active.id, id, identitySequence++);
        menu.invocation().attach(this, delivery, overlay.identity);
        menu.bindObservers(delivery);
        menu.attached(this::invalidate);
    }

    /**
     * Opens the nearest context menu for the focused region. The menu
     * temporarily owns all input and restores the underlying focus on close.
     *
     * @throws IllegalStateException on a closed root or wrong thread
     */
    public void popup() {
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyPopup();
        } finally {
            finish(prior);
        }
    }

    private void applyPopup() {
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyFocus(id);
        } finally {
            finish(prior);
        }
    }

    private void applyFocus(String id) {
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyBaseFocus(id);
        } finally {
            finish(prior);
        }
    }

    private void applyBaseFocus(String id) {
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

    /**
     * Transfers ownership of a model registration to this session. The root
     * closes it on disposal, even if the session never starts.
     *
     * @param registration fresh handle to transfer exclusively
     * @return idempotent handle for early removal on the owner thread
     * @throws IllegalStateException on another thread or if the root is closed
     * @throws NullPointerException if the registration is null
     */
    public Subscription own(Subscription registration) {
        return manage(null, null, registration);
    }

    /**
     * Registers against the current occurrence of an attached view. The supplier
     * is called once on the owner thread after validation. If it replaces the
     * attachment, the returned registration is closed and the transfer fails.
     * Each occurrence owns its handles independently, even when reused IDs or
     * view instances refer to the same objects in later windows.
     *
     * @param view attached view in any live scope of this root
     * @param subscribe factory for a fresh, exclusively owned handle
     * @return idempotent handle for early removal on the owner thread
     * @throws IllegalArgumentException if the view is unattached or replaced during setup
     * @throws IllegalStateException on another thread or if the root is closed
     * @throws NullPointerException if an argument or the returned registration is null
     */
    public Subscription own(View view, Supplier<? extends Subscription> subscribe) {
        live();
        Objects.requireNonNull(view);
        Objects.requireNonNull(subscribe);
        for (Scope layer : layers) {
            Region leaf = layer.views.get(view);
            if (leaf != null) {
                return manage(layer, leaf, subscribe.get());
            }
        }
        throw new IllegalArgumentException("View is not attached to this root");
    }

    /**
     * Transfers a fresh registration to the active occurrence of a view.
     * If validation fails on the owner thread, the registration is closed.
     * Use the supplier overload to validate before subscribing.
     *
     * @param view attached view in any live scope of this root
     * @param registration fresh handle to transfer exclusively
     * @return idempotent handle for early removal on the owner thread
     * @throws IllegalArgumentException if the view is unattached
     * @throws IllegalStateException on another thread or if the root is closed
     * @throws NullPointerException if an argument is null
     */
    public Subscription own(View view, Subscription registration) {
        delivery.check();
        Objects.requireNonNull(registration);
        try {
            return own(view, () -> registration);
        } catch (RuntimeException failure) {
            rollback(registration, failure);
            throw failure;
        }
    }

    private Subscription manage(Scope layer, Region leaf, Subscription registration) {
        delivery.check();
        Objects.requireNonNull(registration);
        try {
            live();
            if (layer != null && (!layers.contains(layer)
                    || leaf != null && layer.views.get(leaf.node.view) != leaf)) {
                throw new IllegalArgumentException("Attachment retired during registration");
            }
        } catch (RuntimeException failure) {
            rollback(registration, failure);
            throw failure;
        }
        Owned managed = new Owned(layer, leaf, registration);
        registrations.add(managed);
        return managed;
    }

    private static void rollback(Subscription registration, RuntimeException failure) {
        try {
            registration.close();
        } catch (RuntimeException cleanup) {
            if (cleanup != failure) {
                failure.addSuppressed(cleanup);
            }
        }
    }

    // Region identity includes the scope and generation assigned at attachment.
    private final class Owned implements Subscription {
        private Scope layer;
        private Region leaf;
        private Subscription registration;

        Owned(Scope layer, Region leaf, Subscription registration) {
            this.layer = layer;
            this.leaf = leaf;
            this.registration = registration;
        }

        @Override public void close() {
            release(false);
        }

        void release(boolean retire) {
            delivery.check();
            if (registration != null) {
                Subscription cleanup = registration;
                registration = null;
                layer = null;
                leaf = null;
                registrations.remove(this);
                if (retire) {
                    Delivery.retire(cleanup);
                } else {
                    cleanup.close();
                }
            }
        }
    }

    private RuntimeException retire(Scope layer, RuntimeException failure) {
        if (registrations.isEmpty()) {
            return failure;
        }
        boolean disposed = layer != null && !layers.contains(layer);
        for (Owned managed : List.copyOf(registrations).reversed()) {
            if (layer == null || managed.layer == layer && (disposed
                    || managed.leaf != null && layer.views.get(managed.leaf.node.view) != managed.leaf)) {
                try {
                    managed.release(true);
                } catch (RuntimeException error) {
                    if (failure == null) {
                        failure = error;
                    } else if (failure != error) {
                        failure.addSuppressed(error);
                    }
                }
            }
        }
        return failure;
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyCycle();
        } finally {
            finish(prior);
        }
    }

    void traverseWindows(boolean forward) {
        Cause prior = delivery.begin(delivery.cause());
        try {
            live();
            if (scope().modal || layers.size() <= 1) {
                return;
            }
            // Raising a window changes stacking order, not creation order.
            Scope adjacent = null;
            Scope wrap = null;
            long current = scope().id.serial();
            for (Scope candidate : layers) {
                long serial = candidate.id.serial();
                if (wrap == null || (forward ? serial < wrap.id.serial() : serial > wrap.id.serial())) {
                    wrap = candidate;
                }
                if ((forward ? serial > current : serial < current)
                        && (adjacent == null || (forward ? serial < adjacent.id.serial() : serial > adjacent.id.serial()))) {
                    adjacent = candidate;
                }
            }
            activate(adjacent == null ? wrap : adjacent);
        } finally {
            finish(prior);
        }
    }

    private void applyCycle() {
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

    /**
     * Identifies an action initiated on a window frame. A drag starts at the frame control and subsequent
     * movement determines the final geometry.
     */
    public enum FrameAction {
        /**
         * The close icon closed the window. The action removes the window from the stack.
         */
        CLOSE,
        /**
         * The move icon started a drag. Subsequent pointer movement determines the new position.
         */
        MOVE,
        /**
         * A resize icon or the corner started a drag. The gesture changes the window allocation.
         */
        RESIZE,
        /**
         * The zoom icon enlarged or restored the window. The previous zoom state determines the direction
         * of the change.
         */
        ZOOM,
        /**
         * Two presses on the same title bar cell, outside the icons. The second press invokes the title bar
         * zoom action.
         */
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
        private Runnable onClose;

        /**
         * Temporarily previews a skin and output policy in this active modal.
         * The session retains its actual dimensions and never upgrades the
         * terminal's palette. Closing the window restores the previous policy.
         *
         * @param skin validated preview stylesheet
         * @param palette maximum preview color capability
         * @param symbols preview glyph catalogue
         * @return this window
         * @throws IllegalStateException for an inactive window, nested preview or nonmodal window
         * @throws NullPointerException for a null argument
         */
        public Window preview(Theme skin, Palette palette, GlyphSet symbols) {
            check();
            Objects.requireNonNull(skin);
            Objects.requireNonNull(palette);
            Objects.requireNonNull(symbols);
            if (scope() != layer || !layer.modal || onClose != null || previewPalette != null) {
                throw new IllegalStateException("Expected an active preview modal");
            }
            Theme previous = theme;
            GlyphSet original = glyphs;
            onClose = () -> {
                previewPalette = null;
                theme = previous;
                glyphs = original;
                for (Scope remaining : layers) {
                    remaining.tree.border = remaining.frameShape();
                    remaining.layoutChanged = true;
                }
                dirty = true;
            };
            previewPalette = palette;
            Root.this.theme(skin);
            Root.this.glyphs(symbols);
            return this;
        }
        private Runnable dismissal;

        /**
         * Defers dismissal by Escape, window shortcut or frame control to an
         * application continuation. A successful decision calls close directly.
         *
         * @param policy owner-thread close request handler
         * @return this window
         */
        public Window onDismiss(Runnable policy) {
            check();
            dismissal = Objects.requireNonNull(policy);
            return this;
        }

        private boolean requestDismissal() {
            if (dismissal == null) {
                closeWindow();
                return true;
            }
            dismissal.run();
            return !open();
        }

        /**
         * Transfers a model or root registration to this window. Closing the
         * window releases it on the owner thread, including during session teardown.
         *
         * @param registration fresh handle to transfer exclusively
         * @return idempotent handle for early removal on the owner thread
         * @throws IllegalStateException if the window is closed or called on another thread
         * @throws NullPointerException if the registration is null
         */
        public Subscription own(Subscription registration) {
            delivery.check();
            Objects.requireNonNull(registration);
            if (layer == null || !layers.contains(layer)) {
                IllegalStateException failure = new IllegalStateException("Window closed");
                rollback(registration, failure);
                throw failure;
            }
            return manage(layer, null, registration);
        }

        void onClose(Runnable callback) {
            onClose = callback;
        }
        private final List<Consumer<GeometryChange>> geometryListeners = new ArrayList<>();
        private final List<Consumer<FrameEvent>> frameListeners = new ArrayList<>();

        private Window(Scope layer) {
            this.layer = layer;
        }

        /**
         * Opts a bounded modeless window into arrangement and viewport fitting.
         * Movement and resizing must also be permitted for arrangement.
         *
         * @param enabled whether this window participates, initially false
         * @return this window
         * @throws IllegalStateException for a blocked, closed, modal or full-screen window or off owner
         */
        public Window managed(boolean enabled) {
            check();
            if (layer.modal || layer.bounds == null) {
                throw new IllegalStateException("Expected a bounded modeless window");
            }
            layer.managed = enabled;
            layer.layoutChanged = true;
            dirty = true;
            return this;
        }

        /**
         * Reads the normal request, including while zoomed.
         *
         * @return preferred rectangle before viewport fitting
         * @throws IllegalStateException for a closed or blocked window or off owner
         */
        public Rect preferredBounds() {
            check();
            return normal();
        }

        /**
         * Reads the last effective allocation including viewport fitting.
         *
         * @return allocated rectangle, empty before layout
         * @throws IllegalStateException for a closed or blocked window or off owner
         */
        public Rect effectiveBounds() {
            check();
            return layer.tree.box;
        }

        boolean eligible() {
            return open() && layer.managed && layer.allowed.contains(FrameControl.MOVE)
                    && layer.allowed.contains(FrameControl.RESIZE);
        }

        private Rect normal() {
            return zoomed() ? layer.restoreBounds : layer.bounds;
        }

        Region component(String id) {
            check();
            return layer.regions.get(id);
        }

        boolean accepts(Rect bounds, boolean zoom) {
            return eligible() && layer.constrain(bounds).equals(bounds)
                    && (!zoom || layer.allowed.contains(FrameControl.ZOOM));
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
            for (Consumer<GeometryChange> listener : List.copyOf(geometryListeners)) {
                listener.accept(change);
            }
        }

        private void notifyFrame(FrameAction action, int x, int y) {
            if (!frameListeners.isEmpty()) {
                FrameEvent event = new FrameEvent(this, action, x, y);
                for (Consumer<FrameEvent> listener : List.copyOf(frameListeners)) {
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
         * Supplies contextual shortcuts only when the host already owns a status line.
         * A standalone window can still dispatch its local shortcuts without a status line.
         *
         * @param items ordered commands of the attached action set
         */
        void installStatusIfPresent(List<StatusBar.Action> items) {
            if (!items.isEmpty() && base.statusLeaf() != null) {
                statusBar(new StatusBar.Layout(List.of(), new ArrayList<>(items)));
            }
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
            delivery.mutation();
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
            delivery.mutation();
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
         * Shows a title and mouse controls. Modern windows reserve a frame for the title.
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
         * Explicitly opts a panel out of automatic modern window chrome.
         *
         * @param frameless true for a panel without automatic framing
         * @return this window
         */
        public Window frameless(boolean frameless) {
            check();
            layer.frameless = frameless;
            layer.layoutChanged = true;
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
                operation = null;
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
            Cause prior = delivery.begin(delivery.cause());
            try {
                return applyZoom();
            } finally {
                finish(prior);
            }
        }

        private Window applyZoom() {
            delivery.mutation();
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
            Cause prior = delivery.begin(delivery.cause());
            try {
                return applyUnzoom();
            } finally {
                finish(prior);
            }
        }

        private Window applyUnzoom() {
            delivery.mutation();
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

        /**
         * Checks whether this active window permits zoom and restoration.
         *
         * @return true for an unblocked, bounded, zoomable window
         */
        public boolean canZoom() {
            live();
            return open() && scope() == layer && !layer.modal && layer.bounds != null
                    && layer.allowed.contains(FrameControl.ZOOM);
        }

        /**
         * Checks whether the active window exposes the close action.
         *
         * @return true for an unblocked, closable modeless window
         */
        public boolean canClose() {
            live();
            return open() && scope() == layer && !layer.modal && layer.shows(FrameControl.CLOSE);
        }

        void check() {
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
            Cause prior = delivery.begin(delivery.cause());
            try {
                applyRaise();
            } finally {
                finish(prior);
            }
        }

        private void applyRaise() {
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
            Cause prior = delivery.begin(delivery.cause());
            try {
                applyPlace(bounds);
            } finally {
                finish(prior);
            }
        }

        private void applyPlace(Rect bounds) {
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
            boolean restored = layer.restoreBounds != null;
            layer.restoreBounds = null;
            layer.bounds = next;
            if (restored) {
                windowEvent(layer, WindowKind.RESTORED, before, next);
            }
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
            Cause prior = delivery.begin(delivery.cause());
            try {
                closeWindow();
            } finally {
                finish(prior);
            }
        }

        private void closeWindow() {
            if (open()) {
                check();
                dismissal = null;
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

    void workspaceStartup() {
        workspaceReady();
        if (viewport != null || delivery.busy()) {
            throw new IllegalStateException("Expected idle startup");
        }
    }

    void workspaceReady() {
        live();
        if (exitRequested || operation != null || captured != null || dragOrigin != null || layingOut != null
                || layers.stream().anyMatch(layer -> layer.modal || layer.popupView() != null)) {
            throw new IllegalStateException("Workspace blocked");
        }
    }

    List<Window> managedWindows() {
        workspaceReady();
        List<Window> windows = new ArrayList<>();
        for (Scope layer : layers) {
            if (layer.managed && layer.handle.eligible()) {
                windows.add(layer.handle);
            }
        }
        return windows;
    }

    /**
     * Tiles opted-in movable, resizable modeless windows in stack order.
     * Earlier columns receive spare cells. A failed fit leaves all windows untouched.
     *
     * @return whether the complete arrangement fit the last viewport
     * @throws IllegalStateException for a blocked or closed root or off owner
     */
    public boolean tile() {
        return arrangeWindows(false);
    }

    /**
     * Cascades eligible windows from back to front with one-cell offsets.
     * Both arrangements end zoom and preserve the active scope and local focus.
     *
     * @return whether every window fit its limits in the last viewport
     * @throws IllegalStateException for a blocked or closed root or off owner
     */
    public boolean cascade() {
        return arrangeWindows(true);
    }

    private boolean arrangeWindows(boolean cascade) {
        delivery.mutation();
        List<Window> windows = managedWindows();
        int count = windows.size();
        if (count == 0 || viewport == null || viewport.width() == 0 || viewport.height() == 0) {
            return false;
        }
        Rect area = desktopArea();
        List<Rect> positions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int offset = cascade ? i : i * (area.width() / count) + Math.min(i, area.width() % count);
            int width = cascade ? area.width() - count + 1 : area.width() / count + (i < area.width() % count ? 1 : 0);
            int height = cascade ? area.height() - count + 1 : area.height();
            if (width <= 0 || height <= 0) {
                return false;
            }
            Rect next = new Rect(area.x() + offset, area.y() + (cascade ? i : 0), width, height);
            if ((long) width * height > 65536 || !windows.get(i).accepts(next, false)) {
                return false;
            }
            positions.add(next);
        }
        Cause prior = delivery.begin(delivery.cause());
        try {
            for (int i = 0; i < count; i++) {
                Window window = windows.get(i);
                workspaceReady();
                if (!window.accepts(positions.get(i), false)) {
                    return false;
                }
                window.applyPlace(positions.get(i));
            }
        } finally {
            finish(prior);
        }
        return true;
    }

    private Rect fitted(Scope layer) {
        Rect area = desktopArea();
        int width = Math.min(layer.bounds.width(), area.width());
        int height = Math.min(layer.bounds.height(), area.height());
        int x = Math.clamp(layer.bounds.x(), area.x(), area.x() + area.width() - width);
        int y = Math.clamp(layer.bounds.y(), area.y(), area.y() + area.height() - height);
        return new Rect(x, y, width, height);
    }

    private Rect desktopArea() {
        int left = Math.min(zoomLeft, viewport.width() - 1);
        int top = Math.min(zoomTop, viewport.height() - 1);
        int width = Math.max(1, viewport.width() - left - zoomRight);
        int height = Math.max(1, viewport.height() - top - zoomBottom);
        return new Rect(viewport.x() + left, viewport.y() + top, width, height);
    }

    private Rect zoomArea(Scope layer) {
        Rect area = desktopArea();
        int width = Math.min(area.width(), layer.maxWidth);
        int height = Math.min(area.height(), Math.min(layer.maxHeight, 65536 / width));
        return new Rect(area.x(), area.y(), width, height);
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
            operation = null;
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
        windowEvent(layer, zoom ? WindowKind.ZOOMED : WindowKind.RESTORED, before, layer.bounds);
        layer.notifyGeometry(before);
    }

    static Rect validate(Rect bounds) {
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            return openWindow(content, fallbackId, bounds, modal);
        } finally {
            finish(prior);
        }
    }

    private Window openWindow(Node content, String fallbackId, Rect bounds, boolean modal) {
        return add(content, fallbackId, validate(bounds), modal);
    }

    private Window add(Node content, String fallback, Rect bounds, boolean modal) {
        live();
        if (layers.size() == 16 || scope().modal && !modal) {
            throw new IllegalStateException("Window limit or modal barrier");
        }
        Scope next = new Scope(content, fallback, modal);
        cancelCapture();
        dragOrigin = null;
        next.bounds = bounds;
        titlePress = null;
        if (modal) {
            modalSequence++;
            next.id = new ScopeId(identity, next.id.serial(), true);
        }
        if (modal) {
            next.controls.remove(FrameControl.ZOOM);
        }
        scope().leaveSuggestions();
        scope().cancelPopup();
        next.restore = modal ? selected : null;
        layers.add(next);
        selected = next;
        next.attach();
        operation = null;
        dirty = true;
        next.handle = new Window(next);
        windowEvent(next, WindowKind.OPENED, null, next.bounds);
        return next.handle;
    }

    /**
     * Opens a full-allocation dialog.
     *
     * @param dialog fresh tree for a full-allocation modal, nestable up to the tree limit
     */
    public void show(Node dialog) {
        Cause prior = delivery.begin(delivery.cause());
        try {
            showDialog(dialog);
        } finally {
            finish(prior);
        }
    }

    private void showDialog(Node dialog) {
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            return openMessage(bounds, message, error);
        } finally {
            finish(prior);
        }
    }

    private Window openMessage(Rect bounds, String message, boolean error) {
        String caption = Controls.caption(messages.format(error ? "dialog.errorText" : "dialog.messageText", message));
        View title = new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                canvas.text(0, canvas.legacy() ? caption : canvas.glyph(error ? GlyphSet.Role.STATUS_ERROR
                        : GlyphSet.Role.STATUS_INFO) + " " + caption);
            }
        };
        DialogAction disposition = new DialogAction();
        Command ok = new Command("ok", messages.text("dialog.ok"), disposition::active, () -> disposition.finish(DialogResult.CONFIRMED));
        return disposition.bind(open(Node.rows("message", Node.leaf("text", title).style("surface", error ? "error" : "notice"),
                Node.leaf("ok", new Button(ok).appearance(Button.Variant.PRIMARY, Button.Chrome.FLAT))).style("split", "dialog"), "ok", bounds, true)
                .title(error ? messages.text("dialog.error") : messages.text("dialog.message")).defaultButton(ok));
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
        Cause prior = delivery.begin(delivery.cause());
        try {
            return openError(bounds, category, report);
        } finally {
            finish(prior);
        }
    }

    private Window openError(Rect bounds, String category, ErrorDisplay report) {
        Controls.caption(category);
        if (category.indexOf('\n') >= 0 || category.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Expected a single-line category");
        }
        Command details = new Command("details", messages.text("dialog.toggle"), () -> true, () -> {
            report.expanded(!report.expanded());
            focus("report");
        });
        DialogAction disposition = new DialogAction();
        Command close = new Command("close", messages.text("system.close"), disposition::active, () -> disposition.finish(DialogResult.DISMISSED));
        Node text = Node.columns("diagnostic", Node.leaf("report", report),
                Node.leaf("track", new ScrollBar(ScrollBar.Axis.VERTICAL, report)).size(1, 1, 0));
        Node dialog = Node.rows("errorDialog",
                Node.leaf("category", Controls.text(() -> messages.format("dialog.category", category,
                        messages.text(report.expanded() ? "dialog.expanded" : "dialog.summary"))))
                        .style("surface", "error").size(1, 1, 0),
                text,
                Node.leaf("actions", Controls.bar(List.of(details, close))).size(1, 1, 0))
                .style("split", "dialog");
        return disposition.bind(open(dialog, "actions", bounds, true).title(messages.text("dialog.details")));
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
        return confirmResult(bounds, question, result -> {
            if (result == DialogResult.CONFIRMED) {
                accept.run();
            }
        });
    }

    Window confirmResult(Rect bounds, String question, Consumer<DialogResult> callback) {
        return promptResult(bounds, Controls.label(question), "actions", messages.text("dialog.confirm"), callback);
    }

    Window promptResult(Rect bounds, View content, String focus, String title, Consumer<DialogResult> callback) {
        Cause prior = delivery.begin(delivery.cause());
        try {
            return openConfirmation(bounds, content, focus, title, callback);
        } finally {
            finish(prior);
        }
    }

    private Window openConfirmation(Rect bounds, View content, String focus, String title,
                                    Consumer<DialogResult> callback) {
        Objects.requireNonNull(callback);
        DialogAction disposition = new DialogAction();
        Command yes = new Command("yes", messages.text("dialog.confirm"), disposition::active, () -> disposition.finish(DialogResult.CONFIRMED));
        Command no = new Command("no", messages.text("dialog.cancel"), disposition::active, () -> disposition.finish(DialogResult.CANCELLED));
        Window handle = disposition.bind(open(Node.rows("confirmation", Node.leaf("prompt", content),
                Node.leaf("actions", Controls.bar(List.of(yes, no)))).style("split", "dialog"),
                focus, bounds, true).title(title).defaultButton(yes));
        handle.layer.result = callback;
        return handle;
    }

    /**
     * Closes the top modal if present.
     *
     * @throws IllegalStateException for a closed root or a call from another thread
     */
    public void dismiss() {
        Cause prior = delivery.begin(delivery.cause());
        try {
            applyDismiss();
        } finally {
            finish(prior);
        }
    }

    private void applyDismiss() {
        live();
        if (scope().modal) {
            removeLayer(scope());
        }
    }

    private final class DialogAction {
        private Window window;

        Window bind(Window handle) {
            window = handle;
            handle.layer.dialog = true;
            return handle;
        }

        boolean active() {
            return window == null || window.open() && (window.layer == scope() || window.layer == layingOut);
        }

        boolean finish(DialogResult result) {
            if (window == null || window.layer != scope()) {
                return false;
            }
            removeLayer(window.layer, result);
            return true;
        }
    }

    private void removeLayer(Scope layer) {
        removeLayer(layer, DialogResult.DISMISSED);
    }

    private void removeLayer(Scope layer, DialogResult outcome) {
        cancelCapture();
        dragOrigin = null;
        titlePress = null;
        if (selected == layer && lastScope.equals(layer.id)) {
            windowEvent(layer, WindowKind.DEACTIVATED, layer.bounds, layer.bounds);
        }
        layer.cancelPopup();
        layers.remove(layer);
        if (base.headingOrigin == layer) {
            base.headingOrigin = null;
        }
        if (selected == layer) {
            selected = layer.modal && layers.contains(layer.restore) ? layer.restore : layers.getLast();
        }
        operation = null;
        dirty = true;
        Consumer<DialogResult> callback = layer.result;
        layer.result = null;
        layer.close();
        windowEvent(layer, WindowKind.CLOSED, layer.bounds, null);
        if (layer.dialog && dialogOutcomes != null && dialogOutcomes.active()) {
            dialogOutcomes.emit(new DialogOutcome(layer.id, outcome, delivery.cause()));
        }
        if (callback != null) {
            callback.accept(outcome);
        }
    }

    private void activate(Scope layer) {
        if (layer != scope()) {
            base.headingOrigin = null;
            cancelCapture();
            dragOrigin = null;
            titlePress = null;
            scope().leaveSuggestions();
            scope().cancelPopup();
            if (layer != base) {
                layers.remove(layer);
                layers.add(layer);
            }
            selected = layer;
            operation = null;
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

    private static AnimatedView animation(View view) {
        return switch (view) {
            case AnimatedView animated -> animated;
            case FilePicker picker -> picker.spinner();
            case null, default -> null;
        };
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
        Controls.NumberField number = heldSpinner();
        if (number != null) {
            Cause prior = delivery.begin(Cause.POINTER);
            try {
                number.pulse(now);
            } finally {
                finish(prior);
            }
        }
        for (Scope layer : layers) {
            for (Region leaf : layer.animations) {
                if (animates(layer, leaf)) {
                    AnimatedView animation = animation(leaf.node.view);
                    if (refresh || animation.nextWaitNanos(now) == 0) {
                        animation.pulse(now);
                    }
                }
            }
        }
    }

    private Controls.NumberField heldSpinner() {
        if (!deferredPress || !(captured.node.view instanceof Controls.NumberField number) || !number.holding()) {
            return null;
        }
        Scope active = scope();
        if (active.layoutChanged || active.projectionChanged || active.focus != captured
                || active.popupView() != null || !active.leaves.contains(captured)
                || !captured.focusable() || !captured.content.equals(heldGeometry) || active.mask == null
                || !active.mask.intersects(new Rect(heldGeometry.x() + number.heldColumn(), heldGeometry.y(), 1, 1))) {
            cancelCapture();
            return null;
        }
        return number;
    }

    long nextWaitNanos(long now) {
        Controls.NumberField number = heldSpinner();
        long wait = number == null ? Long.MAX_VALUE : number.nextWaitNanos(now);
        for (Scope layer : layers) {
            for (Region leaf : layer.animations) {
                if (animates(layer, leaf)) {
                    wait = Math.min(wait, animation(leaf.node.view).nextWaitNanos(now));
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
        Cause prior = delivery.begin(Cause.LAYOUT);
        try {
            layout(box, palette);
            if (hostClipboard != null) {
                hostClipboard.update();
            }
        } finally {
            finish(prior);
        }
    }

    private void layoutLayer(Scope layer, Rect box, Palette palette) {
        Scope previous = layingOut;
        layingOut = layer;
        try {
            layingOut.update(box, palette);
        } finally {
            layingOut = previous;
        }
    }

    private void layout(Rect box, Palette palette) {
        live();
        painting = List.of();
        if (repaint && !dirty && changes.isEmpty() && prepared && box.equals(viewport) && base.palette == palette) {
            repaint = false;
            changes.clear();
            return;
        }
        if (repaint) {
            dirty = true;
            repaint = false;
        }
        if (!dirty && prepared && !changes.isEmpty() && box.equals(viewport)
                && base.palette == palette && (scope().popupView() == null
                || !glyphs.legacy() && scope().popupView() instanceof Controls.Choice)) {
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
            StatusBar bar = (StatusBar) status.node.view;
            bar.context(scope().statusLayout);
            bar.invocation().attach(this, delivery, scope().statusLayout == null ? status.identity
                    : new Target(scope().id, status.node.id, status.identity.generation()));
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
            Rect area = layer.managed && viewport.width() > 0 && viewport.height() > 0
                    ? fitted(layer) : clip(layer.bounds);
            // Suspended dialogs retain their own eligible focus during reconciliation.
            layoutLayer(layer, area, palette);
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
            Region statusRegion = layer.statusLeaf();
            if (statusRegion != null) {
                ((StatusBar) statusRegion.node.view).exposure(layer.mask, statusRegion.content);
            }
            if (nodeChanges != null && nodeChanges.active()) {
                layer.observeNodes(true);
            }
            for (Region leaf : layer.animations) {
                animation(leaf.node.view).exposed(animates(layer, leaf));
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
        Cause prior = delivery.begin(Cause.BINDING);
        try {
            draw(frame, box);
        } finally {
            finish(prior);
        }
    }

    private void draw(Frame frame, Rect box) {
        live();
        frame.glyphs(glyphs);
        if (!fits(box)) {
            frame.text(box, 0, messages.text(box.width() < 6 ? "screen.quit" : "screen.quitHint"), false);
            frame.text(box.below(1), 0, messages.format("screen.resize", minimumWidth, minimumHeight), false);
            return;
        }
        Scope active = scope();
        if (!prepared || !box.equals(viewport) || active.skin != theme || active.mask == null) {
            throw new IllegalStateException("Update before painting");
        }
        if (active.modal || !active.overlays.isEmpty()) {
            frame.suppressNative();
        }
        if (!painting.isEmpty() && frame.restore()) {
            for (Damage damage : painting) {
                Rect area = damage.area;
                if (damage.scope.mask.intersects(area)) {
                    Region focus = damage.scope == active ? active.focus : null;
                    frame.clippedDamage(damage.scope.mask, area, () -> damage.leaf.repaintLeaf(frame, theme, focus, damage.scope.defaultButton));
                    for (int index : shadowIndices) {
                        if (masks.get(index).intersects(area)) {
                            paintShadow(frame, index, area);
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
                    Region focus = layer == active && (active.overlays.isEmpty()
                            || !glyphs.legacy() && active.popupView() instanceof Controls.Choice) ? layer.focus : null;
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
        return layer.tree.bordered() && layer.caption != null && layer.bounds != null
                && box.width() >= (glyphs.legacy() ? 8 : 3) && box.height() >= 3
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
        if (layer.shows(FrameControl.CLOSE) && (glyphs.legacy() || width >= 8)) {
            close = inset;
            start = close + 3;
        }
        if (!enlarged && layer.explicitControls && layer.shows(FrameControl.RESIZE) && end - start >= 6) {
            resize = width - inset - 3;
            end = resize;
        }
        if (layer.shows(FrameControl.ZOOM) && (enlarged && (glyphs.legacy() || end - start >= 5) || end - start >= 8)) {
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
        String captionRole = glyphs.legacy() ? "caption" : "caption windowTitle";
        Theme.Style caption = theme.resolve(new Theme.Node("surface", "", captionRole, state), layer.tree.style);
        Ink ink = Surface.ink(caption);
        if (!glyphs.legacy()) {
            if (frame.profile().palette() == Palette.MONO || frame.profile().palette() == Palette.UNKNOWN) {
                ink = new Ink(ink.foreground(), ink.background(), layer == scope() ? 5 : 0);
            }
            Rect band = box.top(1).split(1)[1].split(box.width() - 2)[0];
            Surface.horizontalLine(frame, band, ink, layer.tree.border);
        }
        String controls = layer.modal ? "frameControl dialogControl" : "frameControl";
        Ink icon = Surface.ink(theme.resolve(new Theme.Node("surface", "", controls, state), caption));
        if (!glyphs.legacy() && ink.reverse()) {
            icon = ink;
        }
        FrameSlots slots = slots(layer);
        if (slots.close() >= 0) {
            Ink close = glyphs.legacy() || ink.reverse() ? icon : Surface.ink(
                    theme.resolve(new Theme.Node("surface", "", controls + " windowClose", state), caption));
            frame.text(box, slots.close(), "[" + frame.glyph(GlyphSet.Role.CLOSE) + "]", close);
        }
        if (slots.move() >= 0) {
            frame.text(box, slots.move(), "[" + frame.glyph(GlyphSet.Role.MOVE) + "]", icon);
        }
        frameLabel(frame, box, slots.start(), slots.end(), glyphs.legacy() ? layer.caption : layer.caption.strip(), ink);
        if (slots.zoom() >= 0) {
            String glyph = "[" + frame.glyph(layer.restoreBounds == null ? GlyphSet.Role.ZOOM : GlyphSet.Role.RESTORE) + "]";
            frame.text(box, slots.zoom(), glyph, icon);
        }
        if (slots.resize() >= 0) {
            frame.text(box, slots.resize(), "[" + frame.glyph(GlyphSet.Role.RESIZE) + "]", icon);
        }
        Rect bottom = box.below(box.height() - 1);
        if (!layer.footer.isEmpty()) {
            Ink footer = glyphs.legacy() ? ink : Surface.ink(
                    theme.resolve(new Theme.Node("surface", "", "windowFooter", state), layer.tree.style));
            frameLabel(frame, bottom, 1, box.width() - 1, layer.footer, footer);
        }
        if (layer.restoreBounds == null && layer.shows(FrameControl.RESIZE)) {
            frame.text(bottom, box.width() - 1, frame.glyph(GlyphSet.Role.RESIZE_CORNER), icon);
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
        if (!frame.glyphs().legacy() && length < width) {
            Matcher clusters = org.egothor.savrita.render.Cells.clusters(label);
            int used = 0;
            while (clusters.find()) {
                int cells = org.egothor.savrita.render.Cells.width(label, clusters.start(), clusters.end(),
                        frame.profile().ascii());
                if (used + cells > length) {
                    break;
                }
                used += cells;
            }
            length = used;
        }
        if (length == 0) {
            return;
        }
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
            if (window.requestDismissal()) {
                window.notifyFrame(FrameAction.CLOSE, x, y);
            }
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
        dragOrigin = layer.managed ? fitted(layer) : layer.bounds;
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
        Rect area = layer.managed ? desktopArea() : viewport;
        int left = area.x();
        int top = area.y();
        int right = left + area.width();
        int bottom = top + area.height();
        if (layer.managed && dx == 0 && dy == 0) {
            return;
        }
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
            if (layer.managed && width == initial.width() && height == initial.height()) {
                return;
            }
            layer.bounds = layer.constrain(new Rect(initial.x(), initial.y(), width, height));
        } else {
            int x = Math.clamp((long) initial.x() + dx, left, Math.max(left, right - initial.width()));
            int y = Math.clamp((long) initial.y() + dy, top, Math.max(top, bottom - initial.height()));
            if (layer.managed && x == initial.x() && y == initial.y()) {
                return;
            }
            layer.bounds = new Rect(x, y, before.width(), before.height());
        }
        layer.notifyGeometry(before);
    }

    /**
     * Routes keyboard and pointer events through the active scope. A popup owns input
     * until dismissed. Otherwise focused and enclosing handlers precede window-local
     * actions and application bindings. An eligible base heading opens its menu
     * outside modal scopes. Built-in Alt shortcuts run only when no explicit
     * assignment claims the letter. Copy and
     * paste use the session clipboard in the active non-modal scope. Pointer
     * events require a current allocation and cannot reach an obscured view.
     *
     * @param input non-null event
     * @throws IllegalStateException on a closed root or wrong thread
     */
    @Override
    public void handle(Screen.Input input) {
        dispatch(input);
    }

    // Only the session can terminate the input loop after an unclaimed quit chord.
    boolean dispatch(Screen.Input input) {
        Cause prior = delivery.begin(input.x() >= 0 ? Cause.POINTER : Cause.KEYBOARD);
        try {
            return process(input);
        } finally {
            finish(prior);
        }
    }

    private boolean process(Screen.Input input) {
        live();
        Scope active = scope();
        if (input.key() == Screen.Key.CONTROL && input.standard() && input.text().equals("g")
                && (active.popupView() != null || operation != null || captured != null || dragOrigin != null)) {
            return process(new Screen.Input(Screen.Key.ESCAPE));
        }
        if (input.standard() && input.key() == Screen.Key.ESCAPE && (captured != null || dragOrigin != null)) {
            cancelCapture();
            dragOrigin = null;
            titlePress = null;
            dirty = true;
            return false;
        }
        if (input.key() == Screen.Key.PASTE_TEXT && (active.popupView() instanceof Controls.Menu || operation != null)) {
            return false;
        }
        if (input.key() != Screen.Key.CLICK && input.key() != Screen.Key.RELEASE) {
            titlePress = null;
        }
        if (prepared && !fits(viewport)) {
            return false;
        }
        if (active.focus != null && active.focus.node.view instanceof Virtual collection
                && active.popupView() == null && operation == null
                && input.standard() && (input.key() == Screen.Key.UP || input.key() == Screen.Key.DOWN)
                && active.focus.focusable() && active.mask != null && active.mask.intersects(active.focus.content)
                && collection.handle(input)) {
            cancelCapture();
            dragOrigin = null;
            return false;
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
            return false;
        }
        if (input.key() == Screen.Key.RELEASE) {
            release(active, input.x(), input.y());
            return false;
        }
        cancelCapture();
        dragOrigin = null;
        if (input.x() >= 0) {
            operation = null;
            routePointer(input);
        } else if (active.popup != null) {
            if (input.key() == Screen.Key.MNEMONIC && active.contexts.containsValue(active.popup)
                    && matches(Builtin.CONTEXT, input.text().charAt(0))
                    && !((Controls.Menu) active.popup.node.view).hasMnemonic(input.text().charAt(0))) {
                active.cancelPopup();
            } else {
                active.popup.node.view.handle(input);
            }
        } else if (operation != null) {
            if (input.standard()) {
                manage(input);
            }
        } else if (keyboard(active, input)) {
            return true;
        }
        Scope origin = active.headingOrigin;
        active.restoreMenu();
        if (origin != null && active.popupView() == null) {
            active.headingOrigin = null;
            if (input.key() == Screen.Key.ESCAPE && scope() == active && layers.contains(origin)) {
                activate(origin);
            }
        }
        return false;
    }

    Delivery delivery() {
        return delivery;
    }

    private void cancelCapture() {
        if (thumbGrab >= 0) {
            captured.gesture(ScrollBar.Kind.DRAG_CANCELLED);
        }
        Region pending = deferredPress ? captured : null;
        captured = null;
        thumbGrab = -1;
        grabTrack = null;
        deferredPress = false;
        heldGeometry = null;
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
        if (thumbGrab >= 0) {
            target.gesture(ScrollBar.Kind.DRAG_FINISHED);
        }
        boolean deferred = deferredPress;
        heldGeometry = null;
        captured = null;
        thumbGrab = -1;
        grabTrack = null;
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

    private boolean navigateBar(Scope active, Region target, Screen.Key key) {
        Controls.Menu menu = (Controls.Menu) target.node.view;
        Region bar = target.parent;
        if (key == Screen.Key.PAGE_DOWN && !menu.opened() && bar.hasOverflow()) {
            advanceBar(active, bar);
            return true;
        }
        if (!menu.navigateHeading(key)) {
            return false;
        }
        List<Region> headings = bar.children;
        int direction = key == Screen.Key.LEFT ? -1 : 1;
        int start = headings.indexOf(target);
        for (int step = 1; step < headings.size(); step++) {
            Region next = headings.get(Math.floorMod(start + direction * step, headings.size()));
            if (next.focusable()) {
                if (menu.opened()) {
                    Scope origin = active.headingOrigin;
                    focusMenu(active, next);
                    active.headingOrigin = origin;
                    ((Controls.Menu) next.node.view).open();
                } else {
                    active.focus(next);
                }
                return true;
            }
        }
        return false;
    }

    private void advanceBar(Scope active, Region bar) {
        Region next = bar.advanceHeadings(active.palette);
        if (active.focus != null && active.focus.parent == bar) {
            for (int page = 1; next == null && page < bar.children.size(); page++) {
                next = bar.advanceHeadings(active.palette);
            }
            if (next != null) {
                active.focus(next);
            }
        }
        active.changed();
    }

    private boolean keyboard(Scope active, Screen.Input input) {
        Region target = active.focus;
        boolean defaultEnter = input.standard() && input.key() == Screen.Key.ENTER && active.defaultButton != null;
        if (target != null && active == base && layers.size() > 1 && active.mask != null
                && !active.mask.intersects(target.content) && active.popupView() == null) {
            // A covered editor must never receive text or execute its own commands.
            if (input.key() == Screen.Key.TEXT || input.key() == Screen.Key.PASTE_TEXT
                    || input.key() == Screen.Key.PASTE_LIMIT) {
                return false;
            }
            target = null;
        }
        if (target != null && target.focusable()) {
            if (input.standard() && input.key() == Screen.Key.ENTER && target.node.view instanceof Button && prepared
                    && active.mask != null && !active.mask.intersects(target.content)) {
                return false;
            }
            if (input.standard() && target.parent != null && target.parent.node.minimumCaptionLength > 0
                    && navigateBar(active, target, input.key())) {
                return false;
            }
            if (target.node.view != null && (defaultEnter
                    ? target.node.view.handleDefaultEnter() : target.node.view.handle(input))) {
                return false;
            }
            if (input.standard() && target.node.kind == Node.Kind.DIVIDER && target.divide(input.key())) {
                active.changed();
                return false;
            }
            if (input.standard() && target.node.kind == Node.Kind.TABS) {
                switch (input.key()) {
                    case LEFT, RIGHT, UP, DOWN, HOME, END -> {
                        if (target.switchTab(input.key())) {
                            active.changed();
                        }
                        return false;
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
                return false;
            }
            if (input.standard() && parent.node.kind == Node.Kind.SCROLL && parent.scroll(input.key())) {
                active.scrolled(parent);
                return false;
            }
        }
        if (defaultEnter) {
            for (Region leaf : active.leaves) {
                if (leaf.node.view instanceof Button button && button.command() == active.defaultButton
                        && leaf.enabled() && leaf.visible() && active.mask != null && active.mask.intersects(leaf.content)) {
                    button.handle(input);
                    return false;
                }
            }
            for (Region region : active.regions.values()) {
                if (region.node.view instanceof Button button && button.command() == active.defaultButton) {
                    return false;
                }
            }
            invoke(active.defaultButton, Observation.Surface.DEFAULT);
            return false;
        }
        if (active.popupView() != null || scope() != active) {
            return false;
        }
        if (input.key() == Screen.Key.HOST_COPY || input.key() == Screen.Key.HOST_COPY_ALT) {
            if (hostClipboard != null && hostClipboard.matches(input.key())) {
                invoke(hostClipboard.command(), Observation.Surface.SHORTCUT);
            }
            return false;
        }
        if (input.key() == Screen.Key.COPY || input.key() == Screen.Key.PASTE) {
            if (!active.modal) {
                invoke(input.key() == Screen.Key.COPY ? clipboard().copy() : clipboard().paste(),
                        Observation.Surface.SHORTCUT);
            }
            return false;
        }
        if (active != base && active.commands != null && active.commands.handle(input, this, active.tree.identity)) {
            return false;
        }
        if (input.key() == Screen.Key.FUNCTION) {
            Region status = activeStatus(active);
            if (status != null && (!active.modal || active.statusLayout != null)
                    && status.node.view.handle(input)) {
                return false;
            }
        }
        if (input.standard() && manage(input)) {
            return false;
        }
        if (input.standard() && input.key() == Screen.Key.ESCAPE && active != base
                && (active.modal || active.handle.dismissal != null)) {
            active.handle.requestDismissal();
            return false;
        }
        Command binding = active.modal ? null : bindings.get(input);
        if (binding != null) {
            invoke(binding, Observation.Surface.SHORTCUT);
        } else if (input.standard()) {
            switch (input.key()) {
                case NEXT -> active.move(1);
                case PREVIOUS -> active.move(-1);
                case CONTROL -> {
                    if (!active.modal && (input.text().equals("d") || input.text().equals("q"))) {
                        return true;
                    }
                    if (input.text().equals("g")) {
                        process(new Screen.Input(Screen.Key.ESCAPE));
                    }
                }
                default -> { }
            }
        }
        return false;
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
            // The one-shot helper historically starts thumb tracking for a subsequent drag.
            if (!deferredPress && captured != null && captured.node.view instanceof Controls.Choice) {
                cancelCapture();
            }
            if (deferredPress && !(captured.node.view instanceof ScrollBar)
                    && !(captured.node.view instanceof Virtual)) {
                handle(new Screen.Input(Screen.Key.RELEASE, x, y));
            }
        }
    }

    private boolean manage(Screen.Input input) {
        Scope active = scope();
        if (operation != null && viewport != null && viewport.width() > 0) {
            if (input.key() == Screen.Key.ENTER || input.key() == Screen.Key.ESCAPE) {
                operation = null;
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
            Rect initial = active.managed ? fitted(active) : active.bounds;
            adjustGeometry(active, initial, dx, dy, operation == FrameControl.RESIZE);
            return true;
        }
        if (input.key() != Screen.Key.MNEMONIC) {
            return false;
        }
        char key = input.text().charAt(0);
        if (active.link(key) || openHeading(active, key)) {
            return true;
        }
        if (!active.modal) {
            if (active != base && openHeading(base, key)) {
                return true;
            }
            Command command = mnemonics.get(key);
            if (command != null) {
                invoke(command, Observation.Surface.SHORTCUT);
                return true;
            }
        }
        return builtin(active, key);
    }

    private boolean matches(Builtin action, char key) {
        return builtinMnemonics.getOrDefault(action, '\0') == key;
    }

    private boolean builtin(Scope active, char key) {
        if (!active.modal && matches(Builtin.CYCLE, key) && layers.size() > 1) {
            cycleWindows();
            return true;
        }
        if (!active.modal && matches(Builtin.SYSTEM_MENU, key)) {
            for (Region heading : base.regions.values()) {
                if (heading.node.view instanceof Controls.Menu menu && menu.system() && heading.enabled()
                        && (!prepared || heading.visible())) {
                    Command open = new Command("system", menu.label(), () -> true,
                            () -> openSystemMenu(heading.node.id));
                    invoke(open, Observation.Surface.SHORTCUT);
                    return true;
                }
            }
        }
        if (matches(Builtin.CONTEXT, key)) {
            popup();
            return active.popup != null;
        }
        if (active != base && matches(Builtin.CLOSE, key)) {
            active.handle.requestDismissal();
            return true;
        }
        if (active.bounds == null) {
            return false;
        }
        if (matches(Builtin.ZOOM, key) && active.allowed.contains(FrameControl.ZOOM)) {
            setZoom(active, active.restoreBounds == null);
            return true;
        }
        if (viewport == null || viewport.width() == 0 || active.restoreBounds != null) {
            return false;
        }
        if (matches(Builtin.MOVE, key) && active.allowed.contains(FrameControl.MOVE)) {
            operation = FrameControl.MOVE;
        } else if (matches(Builtin.RESIZE, key) && active.allowed.contains(FrameControl.RESIZE)) {
            operation = FrameControl.RESIZE;
        }
        return operation != null;
    }

    private Region activeStatus(Scope active) {
        Scope owner = active.statusLayout == null ? active : base;
        Region status = owner.statusLeaf();
        return status != null && ((StatusBar) status.node.view).matchesContext(active.statusLayout)
                && status.visible() && status.enabled() && owner.mask != null
                && owner.mask.intersects(status.content) ? status : null;
    }

    ScopeId selectionScope(Window window) {
        live();
        if (window == null) {
            return scope().id;
        }
        if (!layers.contains(window.layer)) {
            throw new IllegalArgumentException("Unavailable window");
        }
        return window.layer.id;
    }

    Target attachment(ScopeId scopeId, String id) {
        for (Scope layer : layers) {
            if (layer.id.equals(scopeId)) {
                Region region = layer.regions.get(id);
                return region == null ? null : region.identity;
            }
        }
        return null;
    }

    Automation.State inspect(ScopeId scopeId, String id, Target expected) {
        live();
        Scope active = scope();
        Automation.Status status = null;
        if (!active.id.equals(scopeId)) {
            status = layers.stream().noneMatch(layer -> layer.id.equals(scopeId))
                    ? Automation.Status.RETIRED
                    : active.modal ? Automation.Status.BLOCKED : Automation.Status.WRONG_SCOPE;
        } else if (active.popupView() != null || operation != null || exitRequested) {
            status = Automation.Status.BLOCKED;
        } else if (expected == null) {
            status = Automation.Status.MISSING;
        } else if (!active.regions.containsKey(id)) {
            status = Automation.Status.RETIRED;
        } else if (!expected.equals(active.regions.get(id).identity)) {
            status = Automation.Status.REPLACED;
        } else if (invalidated() || !prepared || active.layoutChanged || active.projectionChanged) {
            status = Automation.Status.STALE;
        }
        if (status != null) {
            return new Automation.State(status, false, false, false, false, false);
        }
        Region region = active.regions.get(id);
        boolean projected = region.visible() && active.mask != null;
        boolean visible = projected && active.mask.intersects(region.content);
        // Use the presented traversal rather than calling application focus policies during lookup.
        boolean traversable = active.order.contains(region);
        boolean enabled = region.enabled() && (!(region.node.view instanceof Button button) || button.available());
        if (region.node.view instanceof Controls.Field || region.node.view instanceof Controls.Check
                || region.node.view instanceof Controls.Choice) {
            enabled &= traversable;
        }
        if (!projected) {
            status = Automation.Status.HIDDEN;
        } else if (!visible) {
            status = Automation.Status.COVERED;
        } else if (!enabled) {
            status = Automation.Status.DISABLED;
        } else if (!traversable || !active.leaves.contains(region)) {
            status = Automation.Status.NONINTERACTIVE;
        } else {
            status = Automation.Status.READY;
        }
        boolean partial = visible && (region.clipped() || !active.mask.covers(region.content));
        return new Automation.State(status, true, visible, partial,
                enabled, active.focus == region);
    }

    boolean button(Target target) {
        return scope().regions.get(target.id()).node.view instanceof Button;
    }

    Screen.Input buttonPress(Target target) {
        Region region = scope().regions.get(target.id());
        Rect face = region.content;
        // Buttons accept only the first content row. The viewport limits the scan.
        for (int x = face.x(); x < face.x() + face.width(); x++) {
            Screen.Input press = new Screen.Input(Screen.Key.CLICK, x, face.y());
            if (buttonRoute(target, press)) {
                return press;
            }
        }
        return null;
    }

    boolean buttonRoute(Target target, Screen.Input input) {
        Scope active = scope();
        Region region = active.regions.get(target.id());
        int x = input.x();
        int y = input.y();
        if (!region.hit(x, y) || !active.mask.covers(new Rect(x, y, 1, 1))
                || !((Button) region.node.view).inside(y - region.content.y(), x - region.content.x())) {
            return false;
        }
        if (input.key() == Screen.Key.RELEASE) {
            return captured == region && deferredPress && active.focus == region;
        }
        if (captured != null || dragOrigin != null || titlePress != null
                || pointerLayer(x, y) != active || framed(active) && !Region.contains(active.tree.content, x, y)
                || systemMenuAt(active, x, y) != null || statusAt(active, x, y) != null
                || trackAt(active, x, y) != null || leafAt(active, x, y) != region) {
            return false;
        }
        // Focusing a new child in a scroll region can reveal it by moving the viewport.
        for (Region parent = region.parent; parent != null && active.focus != region; parent = parent.parent) {
            if (parent.node.kind == Node.Kind.SCROLL) {
                return false;
            }
        }
        return true;
    }

    void abandonPress(Target target) {
        if (deferredPress && captured != null && target.equals(captured.identity)) {
            Cause prior = delivery.begin(Cause.POINTER);
            try {
                cancelCapture();
            } finally {
                finish(prior);
            }
        }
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
                if (clickOverflow(active, x, y)) {
                    return;
                }
                for (Region leaf : active.leaves) {
                    if (leaf.hit(x, y) && leaf.node.view instanceof Controls.Menu && leaf.focusable()) {
                        openMenu(leaf.node.id);
                        break;
                    }
                }
            }
            return;
        }
        if (input.key() == Screen.Key.CLICK) {
            Region heading = systemMenuAt(active, x, y);
            if (heading != null) {
                openSystemPopup(heading, (Controls.Menu) heading.node.view);
                return;
            }
            Region status = statusAt(active, x, y);
            if (status != null) {
                status.node.view.hit(y - status.content.y(), x - status.content.x());
                return;
            }
        }
        Scope layer = pointerLayer(x, y);
        if (layer != null) {
            activate(layer);
            if (input.key() != Screen.Key.CLICK || !framePress(layer, x, y, previous)) {
                if (input.key() != Screen.Key.CLICK || !clickOverflow(layer, x, y)) {
                    pointer(layer, input);
                }
            }
        }
    }

    private boolean clickOverflow(Scope active, int x, int y) {
        for (Region bar : active.regions.values()) {
            if (bar.enabled() && bar.overflowAt(x, y)) {
                advanceBar(active, bar);
                return true;
            }
        }
        return false;
    }

    private Region systemMenuAt(Scope active, int x, int y) {
        if (active != base && !active.modal && base.mask != null
                && base.mask.intersects(new Rect(x, y, 1, 1))) {
            for (Region leaf : base.leaves) {
                if (leaf.hit(x, y) && leaf.enabled() && leaf.node.view instanceof Controls.Menu menu && menu.system()) {
                    return leaf;
                }
            }
        }
        return null;
    }

    private Region statusAt(Scope active, int x, int y) {
        Region status = activeStatus(active);
        return status != null && status.hit(x, y)
                && (active.statusLayout == null ? active : base).mask.intersects(new Rect(x, y, 1, 1))
                ? status : null;
    }

    private Scope pointerLayer(int x, int y) {
        for (Scope layer : layers.reversed()) {
            if (Region.contains(layer.tree.box, x, y)) {
                return layer;
            }
            if (layer.modal) {
                break;
            }
        }
        return null;
    }

    private static Region trackAt(Scope active, int x, int y) {
        for (Region bar : active.tracks) {
            if (bar.enabled() && Region.contains(bar.track, x, y)) {
                return bar;
            }
        }
        return null;
    }

    private static Region leafAt(Scope active, int x, int y) {
        for (Region leaf : active.leaves) {
            if (leaf.hit(x, y) && leaf.enabled() && (leaf.node.kind != Node.Kind.TABS
                    || y == leaf.content.y() && leaf.focusable())) {
                return leaf;
            }
        }
        return null;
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
        Region bar = trackAt(active, x, y);
        if (bar != null) {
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
                    grabTrack = bar.track;
                    bar.gesture(ScrollBar.Kind.DRAG_STARTED);
                    return;
                }
            }
            if (click ? bar.trackClick(x, y) : bar.scroll(input.key())) {
                active.scrolled(bar);
            }
            return;
        }
        Region leaf = leafAt(active, x, y);
        if (leaf != null) {
            if (leaf.node.kind == Node.Kind.TABS) {
                active.focus(leaf);
                if (click ? leaf.tabClick(x) : leaf.switchTab(direction < 0
                        ? Screen.Key.LEFT : Screen.Key.RIGHT)) {
                    active.changed();
                }
                return;
            }
            if (click) {
                if (leaf.node.view instanceof Controls.LinkedLabel) {
                    active.link(leaf);
                    return;
                }
                if (leaf.focusable()) {
                    if (leaf.node.view instanceof Controls.Menu menu && !menu.opened()) {
                        openMenu(leaf.node.id);
                        return;
                    } else {
                        active.focus(leaf);
                    }
                }
                ControlEvents events = ControlEvents.of(leaf.node.view);
                if (events != null && events.captionHit(y - leaf.content.y(), x - leaf.content.x())) {
                    return;
                }
                if (leaf.focusable()) {
                    captured = leaf;
                }
                boolean deferred = leaf.node.view.press(y - leaf.content.y(), x - leaf.content.x());
                if (captured == leaf) {
                    deferredPress = deferred;
                    heldGeometry = deferred ? leaf.content : null;
                    if (!deferred && leaf.node.view instanceof Controls.NumberField) {
                        captured = null;
                    }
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
        delivery.mutation();
        RuntimeException failure = null;
        try {
            cancelCapture();
        } catch (RuntimeException error) {
            // A synchronous capture listener must not prevent disposal.
            failure = error;
        }
        if (hostClipboard != null) {
            hostClipboard.close();
        }
        closed = true;
        failure = retire(null, failure);
        quitPolicy = null;
        if (clipboard != null) {
            clipboard.close();
        }
        delivery.close();
        for (Signal<?> signal : java.util.Arrays.asList(focusChanges, scopeChanges, nodeChanges,
                windowChanges, dialogOutcomes, activations)) {
            if (signal != null) {
                signal.retire();
            }
        }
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
        return window.open() && scope() == window.layer;
    }

    boolean eligible(String id) {
        return region(id).enabled();
    }

    Live attachLive(Resources resources) {
        live();
        Scope layer = scope();
        if (layer.updates.size() >= 32) {
            throw new IllegalStateException("Too many live bindings");
        }
        if (timerCleanup == null) {
            timerCleanup = Live.releaseTimer(this, timer);
        }
        Live updates = new Live(resources, timer, delivery, (id, update) -> {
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
        private ScopeId id;
        private boolean dialog;
        private Consumer<DialogResult> result;

        private void observeNodes(boolean notify) {
            for (Region region : regions.values()) {
                boolean visible = region.visible() && mask != null && mask.intersects(region.content);
                boolean enabled = region.enabled();
                if (enabled && (region.node.view instanceof Controls.Check || region.node.view instanceof Controls.Field
                        || region.node.view instanceof Controls.Choice)) {
                    enabled = region.node.view.focusable();
                } else if (enabled && region.node.view instanceof Button button) {
                    enabled = button.available();
                }
                NodeState old = region.observed;
                if (old == null || old.enabled() != enabled || old.visible() != visible) {
                    region.observed = new NodeState(enabled, visible);
                    if (notify && old != null) {
                        nodeChanges.emit(new NodeChange(region.identity, old, region.observed,
                                region.bindingChanged ? Cause.BINDING : delivery.cause()));
                    }
                }
                region.bindingChanged = false;
            }
        }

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
        private Scope headingOrigin;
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
        private boolean managed;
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
            if (!glyphs.legacy()) {
                return Surface.Border.ROUNDED;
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
        private final boolean modal;
        private String caption;
        private boolean frameless;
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

        Scope(Node root, String fallbackId, boolean modal) {
            this.modal = modal;
            id = new ScopeId(identity, identitySequence++, false);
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
            private final Set<Character> headings = new HashSet<>();
            private boolean systemHeading;
            private final int budget;

            Candidate(Region replaced) {
                this.replaced = replaced;
                int existing = base == null ? 0 : count();
                if (replaced != null) {
                    for (Region region : regions.values()) {
                        if (region.node.view instanceof Controls.Menu menu && !inside(region, replaced)) {
                            headings.addAll(menu.headingKeys());
                            systemHeading |= menu.system();
                        }
                        Controls.Menu.Caption caption = Controls.mnemonicOf(region.node.view);
                        if (caption != null && caption.key() != 0 && !inside(region, replaced)) {
                            headings.add(caption.key());
                        }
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
                Controls.Menu.Caption caption = Controls.mnemonicOf(node.view);
                if (caption != null && caption.key() != 0 && (!headings.add(caption.key())
                        || (base == null || Scope.this == base) && mnemonics.containsKey(caption.key()))) {
                    throw new IllegalArgumentException("Unavailable label mnemonic: " + caption.key());
                }
                if (node.view instanceof StatusBar bar && Scope.this == base) {
                    bindings.forEach(bar::checkBinding);
                }
                if (node.view instanceof Controls.Menu menu) {
                    if (menu.system() && (base == null || Scope.this == base)) {
                        if (systemHeading) {
                            throw new IllegalArgumentException("Duplicate system menu");
                        }
                        systemHeading = true;
                    }
                    for (char letter : menu.headingKeys()) {
                        if (!headings.add(letter) || (base == null || Scope.this == base)
                                && mnemonics.containsKey(letter)) {
                            throw new IllegalArgumentException("Unavailable main heading mnemonic: " + letter);
                        }
                    }
                }
                for (Node child : node.children) {
                    region.children.add(register(child, region, depth + 1));
                }
                return region;
            }
        }

        private boolean hasLink(char letter) {
            for (View view : views.keySet()) {
                Controls.Menu.Caption caption = Controls.mnemonicOf(view);
                if (caption != null && caption.key() == letter) {
                    return true;
                }
            }
            return false;
        }

        private boolean link(char letter) {
            for (Region source : regions.values()) {
                Controls.Menu.Caption caption = Controls.mnemonicOf(source.node.view);
                if (caption != null && caption.key() == letter) {
                    return link(source);
                }
            }
            return false;
        }

        private boolean link(Region source) {
            Region target = source;
            if (source.node.view instanceof Controls.LinkedLabel label) {
                target = regions.get(label.targetId);
                if (target == null || target.identity != label.target) {
                    return false;
                }
            }
            if (source.enabled() && target.focusable() && (!prepared || mask != null
                    && mask.intersects(source.content) && mask.intersects(target.content))) {
                focus(target);
                if (source.node.view instanceof Button button) {
                    button.handle(new Screen.Input(Screen.Key.ENTER));
                }
                return true;
            }
            return false;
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
                region.delivery = delivery;
                region.node.owned = true;
                region.identity = new Target(id, region.node.id, identitySequence++);
                if (nodeChanges != null && nodeChanges.active()) {
                    region.observed = new NodeState(region.enabled(), false);
                }
            }
            for (View view : additions.keySet()) {
                Region leaf = additions.get(view);
                if (view instanceof Controls.LinkedLabel label) {
                    Region target = regions.get(label.targetId);
                    label.target = target == null ? null : target.identity;
                }
                DisplayEvents<?> display = DisplayEvents.of(view);
                if (display != null) {
                    display.bind(delivery, leaf.identity);
                }
                localize(view);
                ControlEvents events = ControlEvents.of(view);
                if (events != null) {
                    events.bind(delivery, leaf.identity);
                    if (view instanceof Controls.Field || view instanceof Controls.Choice
                            || view instanceof DocumentSurface || view instanceof HelpBrowser) {
                        events.trackClipboard(Root.this::clipboardChanged);
                    }
                }
                Invocation invocation = Invocation.of(view);
                if (invocation != null) {
                    invocation.attach(Root.this, delivery, leaf.identity);
                    if (view instanceof Controls.Menu menu) {
                        menu.bindObservers(delivery);
                    }
                }
                if (view instanceof StatusBar bar) {
                    bar.bindObservers(delivery);
                    bar.attachPopup((menu, offset) -> {
                        if (viewport == null || viewport.height() < 2 || !leaf.visible()) {
                            return false;
                        }
                        Scope active = scope();
                        active.popupBar = bar;
                        active.popupAnchor = new Rect(leaf.content.x() + offset, leaf.content.y(), 1, 1);
                        active.popup = new Region(Node.leaf("status-menu", menu), null);
                        active.popup.identity = new Target(active.id, "status-menu", identitySequence++);
                        menu.invocation().attach(Root.this, delivery, active.popup.identity);
                        menu.bindObservers(delivery);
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
            if (replacement != null && branch.parent != null && branch.parent.node.minimumCaptionLength > 0) {
                Node.checkHeading(replacement, branch == branch.parent.children.getFirst());
            }
            Scope.Candidate candidate = new Candidate(branch);
            int depth = 1;
            for (Region ancestor = branch.parent; ancestor != null; ancestor = ancestor.parent) {
                depth++;
            }
            Region next = replacement == null ? null : candidate.register(replacement, branch.parent, depth);
            for (Scope layer : layers) {
                if (layer.popupBar != null && inside(views.get(layer.popupBar), branch)) {
                    layer.cancelPopup();
                }
            }
            Region owner = branch.parent;
            if (owner == null) {
                tree = next;
                // The old action tree owned its bindings, default button and contextual hints.
                if (commands != null) {
                    commands = null;
                    defaultButton = null;
                    statusLayout = null;
                }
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

            }
            String prior = focus == null ? null : focus.node.id;
            ArrayList<View> removed = new ArrayList<>();
            for (Region region : List.copyOf(regions.values())) {
                if (inside(region, branch)) {
                    region.retireNavigation();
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
            attach(candidate.nodes, candidate.views);
            if (owner != null && owner.active == branch) {
                owner.selectPage(next);
            }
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
            closeViews(removed, retire(this, null));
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
            target.reportScroll();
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
                headingOrigin = null;
                focus = target;
                if (target != null) {
                    scrollTarget = null;
                    layoutChanged |= target.select();
                    layoutChanged |= target.revealHeading();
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
                popupAnchor = null;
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
            animations = leaves.stream().filter(leaf -> animation(leaf.node.view) != null).toList();
            if (!tracks.contains(scrollTarget)) {
                scrollTarget = null;
            }
            projectionChanged = false;
            for (Region leaf : previous) {
                if (leaf.node.view != null && views.containsKey(leaf.node.view) && !leaves.contains(leaf)) {
                    // A detached projection must not retain an address for local damage.
                    leaf.box = Region.HIDDEN;
                    leaf.content = Region.HIDDEN;
                    AnimatedView animation = animation(leaf.node.view);
                    if (animation != null) {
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

        private void leaveSuggestions() {
            if (focus != null && focus.node.view instanceof Controls.Choice choice) {
                choice.leaveSuggestions();
            }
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
            if (view == null) {
                return;
            }
            if (viewport.height() == 0 || popupAnchor == null && (focus == null || !focus.visible() || !focus.enabled())) {
                cancelPopup();
                return;
            }
            Rect anchor = popupAnchor == null ? focus.content : popupAnchor;
            int width = Math.min(viewport.width(), view instanceof Controls.Menu menu
                    ? menu.dropdownWidth() : Math.max(32, anchor.width()));
            int x = Math.min(anchor.x(), viewport.x() + viewport.width() - width);
            int y = anchor.y();
            boolean outline = !glyphs.legacy();
            int rows = view instanceof Controls.Menu menu ? menu.rows(outline) : ((Controls.Choice) view).rows();
            if (view instanceof Controls.Choice choice && !glyphs.legacy()) {
                int offset = choice.valueOffset();
                int valueWidth = anchor.width() - offset;
                int availableWidth = viewport.x() + viewport.width() - anchor.x() - offset;
                width = Math.min(availableWidth >= 3 ? availableWidth : viewport.width(), Math.max(32, valueWidth));
                x = Math.min(anchor.x() + offset, viewport.x() + viewport.width() - width);
                int above = anchor.y() - viewport.y();
                int below = viewport.y() + viewport.height() - anchor.y() - 1;
                Region overlay = new Region(Node.leaf("popup", choice.overlay()).style("surface", "popup comboPopup"), null);
                overlay.backdrop = tree.style;
                overlay.compactBoundary = width <= 2 || Math.max(above, below) <= 2;
                overlay.measure(theme, palette);
                int edges = Surface.overhead(overlay.style);
                boolean useAbove = below < rows + edges && above > below;
                int available = useAbove ? above : below;
                if (available <= edges || width <= edges) {
                    cancelPopup();
                    return;
                }
                rows = Math.min(rows + edges, available);
                y = useAbove ? anchor.y() - rows : anchor.y() + 1;
                Rect area = new Rect(Math.max(viewport.x(), x), y, width, rows);
                addOverlay(overlay, area);
                return;
            }
            if (popupAnchor != null && popupBar != null) {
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
            } else if (focus != null && focus.parent != null && focus.parent.node.minimumCaptionLength > 0
                    && view == focus.node.view) {
                int below = viewport.y() + viewport.height() - anchor.y() - 1;
                int above = anchor.y() - viewport.y();
                if (below == 0 && above == 0) {
                    cancelPopup();
                    return;
                }
                if (below < rows && above > below) {
                    rows = Math.min(rows, above);
                    y = anchor.y() - rows;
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
                int nextHeight = Math.min(menu.child().rows(outline), viewport.height());
                int nextY = Math.min(area.y() + menu.selectedRow(), viewport.height() - nextHeight);
                area = new Rect(nextX, nextY, width, nextHeight);
                view = menu.child();
                addOverlay(view, area);
            }
        }

        private void addOverlay(View view, Rect area) {
            Region overlay = new Region(Node.leaf("popup", view).style("surface", "popup"), null);
            overlay.compactBoundary = view instanceof Controls.Menu menu && menu.outlined(!glyphs.legacy())
                    && (area.height() < 3 || area.width() < 3);
            overlay.measure(theme, palette);
            addOverlay(overlay, area);
        }

        private void addOverlay(Region overlay, Rect area) {
            overlays.add(overlay);
            View view = overlay.node.view;
            overlay.arrange(area, palette, new ArrayList<>());
            overlay.project(area, 0, 0, new ArrayList<>(), new ArrayList<>());
            if (view instanceof Controls.Menu menu) {
                menu.resize(overlay.content, !glyphs.legacy());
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
                    region.bindingChanged = true;
                    region.enabled = !region.enabled;
                    region.availability(!region.enabled, region.shown, Cause.BINDING);
                    eligibilityChanged = true;
                }
                if (node.visibleWhen != null && region.shown != node.visibleWhen.getAsBoolean()) {
                    region.bindingChanged = true;
                    region.shown = !region.shown;
                    region.availability(region.enabled, !region.shown, Cause.BINDING);
                    layoutChanged = true;
                }
            }
            boolean titled = caption != null && !frameless && !glyphs.legacy();
            if (tree.titled != titled) {
                tree.titled = titled;
                layoutChanged = true;
            }
            layoutChanged |= tree.foreground(this == scope());
            if (layoutChanged || skin != theme || this.palette != palette || !box.equals(tree.box)) {
                skin = theme;
                this.palette = palette;
                tree.modern = !glyphs.legacy();
                tree.asciiLayout = asciiLayout;
                tree.frameless = frameless;
                tree.backdrop = tree.node.adaptiveBoundary && this != base ? base.tree.style : null;
                tree.measure(theme, palette);
                candidates = new ArrayList<>();
                tree.arrange(box, palette, candidates);
                if (focus != null && focus.revealHeading()) {
                    candidates.clear();
                    tree.arrange(box, palette, candidates);
                }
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
                for (Region region : regions.values()) {
                    region.reportScroll();
                }
            }
            if (this == scope() && captured != null && thumbGrab >= 0 && (!tracks.contains(captured) || !captured.enabled()
                    || captured.maximum == 0 || !captured.track.equals(grabTrack))) {
                cancelCapture();
            }
            boolean modern = !glyphs.legacy();
            int shared = 0;
            if (modern) {
                for (View view : views.keySet()) {
                    if (view instanceof Controls.Field field) {
                        shared = Math.max(shared, field.promptWidth(asciiLayout));
                    } else if (view instanceof Controls.Choice choice && choice.combo()) {
                        shared = Math.max(shared, choice.promptWidth(asciiLayout));
                    }
                }
            }
            for (Region leaf : leaves) {
                if (leaf.node.view != null) {
                    if (leaf.node.view instanceof Controls.Field field) {
                        field.presentation(modern, shared);
                    } else if (leaf.node.view instanceof Controls.Choice choice) {
                        choice.presentation(modern, shared, asciiLayout);
                    } else if (leaf.node.view instanceof Virtual collection) {
                        collection.presentation(modern);
                    } else if (leaf.node.view instanceof ScrollBar bar) {
                        bar.presentation(modern);
                    } else if (leaf.node.view instanceof ErrorDisplay error) {
                        error.presentation(modern, asciiLayout);
                    } else if (leaf.node.view instanceof DatePicker date) {
                        date.presentation(modern);
                    }
                    if (leaf.node.view instanceof Button button) {
                        button.defaultCommand(defaultButton);
                    } else if (leaf.node.view instanceof Controls.ManagedBar bar) {
                        bar.defaultCommand(defaultButton);
                    }
                    try {
                        if (leaf.node.view instanceof Profiled profiled) {
                            profiled.asciiLayout(asciiLayout);
                        }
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
            RuntimeException failure = retire(this, null);
            result = null;
            if (popupBar != null && popup != null) {
                Controls.Menu menu = (Controls.Menu) popup.node.view;
                menu.detachObservers();
                menu.invocation().detach();
            }
            if (handle != null) {
                handle.finalBounds = bounds;
                handle.layer = null;
                if (handle.onClose != null) {
                    handle.onClose.run();
                    handle.onClose = null;
                }
            }
            for (Region region : regions.values()) {
                region.retireNavigation();
            }
            List<AutoCloseable> owned = new ArrayList<>(updates.reversed());
            owned.addAll(views.keySet());
            closeViews(owned, failure);
        }

        private void closeViews(Iterable<? extends AutoCloseable> owned, RuntimeException failure) {
            for (AutoCloseable view : owned) {
                try {
                    ControlEvents events = view instanceof View control ? ControlEvents.of(control) : null;
                    if (view instanceof Controls.Choice choice) {
                        choice.detachPopup();
                    }
                    if (events != null) {
                        events.detach();
                    }
                    Invocation invocation = Invocation.of(view);
                    if (invocation != null) {
                        if (view instanceof Controls.Menu menu) {
                            menu.detachObservers();
                        } else if (view instanceof StatusBar bar) {
                            bar.detachPopup();
                        }
                        invocation.detach();
                    }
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
