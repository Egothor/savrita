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
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Observation.Subscription;

/**
 * A single-row status bar with left and right groups. The bar is not a keyboard
 * traversal stop. Its shortcuts and pointer targets share the same actions.
 * Configure it on the UI owner thread.
 */
public final class StatusBar implements View, Profiled {
    /**
     * Identifies an element across status layout changes. The identifier must be unique across both
     * alignment groups.
     */
    public sealed interface Item permits Action, Text, Popup {
        /**
         * Identifies the element across layout changes. The same identifier cannot appear in both alignment
         * groups.
         *
         * @return unique identifier within the layout
         */
        String id();
    }

    /**
     * A command with a function-key binding and live availability.
     *
     * @param key shortcut for the command
     * @param command shared action
     */
    public record Action(FunctionKey key, Command command) implements Item {
        /**
         * Validates the shortcut and command at construction. Reserved keys are rejected before the item
         * can enter a layout.
         */
        public Action {
            checkKey(key);
            Objects.requireNonNull(command);
        }

        /**
         * Uses the command identity for status tracking. An action has no independent identifier.
         *
         * @return the ID of the shared command
         */
        @Override public String id() {
            return command.id();
        }
    }

    /**
     * A single line of read-only text, sampled during updates.
     *
     * @param id unique element ID
     * @param value supplier of up to 4,096 UTF-16 units
     */
    public record Text(String id, Supplier<String> value) implements Item {
        /**
         * Checks the identifier and retains the supplier. Its text is sampled during updates rather than
         * construction.
         */
        public Text {
            Controls.caption(id);
            Objects.requireNonNull(value);
        }
    }

    /**
     * A shortcut that opens a fresh menu above the bar.
     *
     * @param id unique element ID
     * @param key shortcut for opening the menu
     * @param menu menu owned by this bar
     * @param enabled availability predicate
     */
    public record Popup(String id, FunctionKey key, Controls.Menu menu, BooleanSupplier enabled) implements Item {
        /**
         * Checks the identifier and shortcut and retains the menu and predicate. Availability is evaluated
         * when the popup is used. The menu becomes a status popup and cannot
         * subsequently be assigned a main heading shortcut.
         *
         * @throws IllegalArgumentException for an invalid ID, reserved key or main heading shortcut
         * @throws NullPointerException for a null argument
         */
        public Popup {
            Controls.caption(id);
            checkKey(key);
            Objects.requireNonNull(enabled);
            menu.statusPopup();
        }
    }

    private static void checkKey(FunctionKey key) {
        if (key == FunctionKey.NONE) {
            throw new IllegalArgumentException("Expected a nonreserved shortcut");
        }
    }

    /**
     * Immutable layout with up to 64 elements, ordered left to right within each group.
     *
     * @param left elements aligned to the left
     * @param right elements aligned to the right
     */
    public record Layout(List<Item> left, List<Item> right) {
        /**
         * Copies both ordered groups and checks the combined limit of 64 items. Duplicate IDs, shortcuts
         * and menu instances are rejected.
         */
        public Layout {
            left = List.copyOf(left);
            right = List.copyOf(right);
            if (left.size() + right.size() > 64) {
                throw new IllegalArgumentException("Too many status items");
            }
            Set<String> ids = new HashSet<>();
            Set<FunctionKey> keys = EnumSet.noneOf(FunctionKey.class);
            Set<Controls.Menu> menus = new HashSet<>();
            for (List<Item> group : List.of(left, right)) {
                for (Item item : group) {
                    if (!ids.add(item.id()) || item instanceof Action action && !keys.add(action.key())
                            || item instanceof Popup popup && (!keys.add(popup.key()) || !menus.add(popup.menu()))) {
                        throw new IllegalArgumentException("Duplicate status item or shortcut");
                    }
                }
            }
        }
    }

    /**
     * Identifies the layout supplying the visible status line. A contextual layout temporarily takes
     * precedence over the normal layout.
     */
    public enum Mode {
        /**
         * Displays the bar’s own layout. It remains available when a temporary layout ends.
         */
        NORMAL,
        /**
         * Displays the active window’s temporary layout. The bar retains its normal layout for restoration.
         */
        CONTEXTUAL
    }

    /**
     * The effective layout and its source.
     *
     * @param mode normal or contextual presentation
     * @param layout effective left and right groups
     */
    public record LineState(Mode mode, Layout layout) {}

    /**
     * A change of the complete line, independent of changes to its individual items.
     *
     * @param previous previous presentation, empty on the first update
     * @param current new presentation
     */
    public record LineChange(Optional<LineState> previous, LineState current) {}

    /**
     * Describes changes to a status item by identity. Layout changes and successful actions have separate
     * notifications.
     */
    public enum Kind {
        /**
         * An item entered the layout. Its identity can be used to follow subsequent changes.
         */
        ADDED,
        /**
         * The text or availability changed. The item retained its identity.
         */
        CHANGED,
        /**
         * An item left the layout. Its previous identity identifies the removed element.
         */
        REMOVED,
        /**
         * The item’s command returned successfully. Opening a popup has a separate outcome.
         */
        ACTIVATED,
        /**
         * The item opened its menu. This does not imply selection of a menu command.
         */
        MENU_OPENED,
        /**
         * The menu stopped displaying. The closure can occur without a command being executed.
         */
        MENU_CLOSED
    }

    /**
     * A snapshot of one status element.
     *
     * @param text rendered caption or supplied text
     * @param enabled whether the item is available
     */
    public record State(String text, boolean enabled) {}

    /**
     * An element notification, with absent snapshots for addition or removal.
     *
     * @param id stable element identifier
     * @param kind change or interaction
     * @param previous state before the event
     * @param current state after the event
     */
    public record Event(String id, Kind kind, Optional<State> previous, Optional<State> current) {}

    private record Slot(Item item, State state, int column, int width) {}

    private final Invocation invocation = new Invocation();

    Invocation invocation() {
        return invocation;
    }

    private Delivery delivery = new Delivery();
    private final Delivery.Signal<Event> itemChanges = new Delivery.Signal<>(delivery, true);
    private final Delivery.Signal<LineChange> lineChanges = new Delivery.Signal<>(delivery, true);
    private final List<Consumer<Event>> itemListeners = new ArrayList<>();
    private final List<Consumer<LineChange>> lineListeners = new ArrayList<>();
    private LineState line;
    private Layout normal;
    private Layout context;
    private Map<String, State> states = Map.of();
    private List<Slot> slots = List.of();
    private Runnable invalidate = () -> {};
    private BiPredicate<Controls.Menu, Integer> openMenu;
    private Popup opened;

    /**
     * Creates a status bar with a normal layout.
     *
     * @param layout initial layout
     */
    public StatusBar(Layout layout) {
        normal = Objects.requireNonNull(layout);
    }

    /**
     * Changes the normal layout. A window override temporarily takes precedence.
     *
     * @param layout replacement layout
     */
    public void layout(Layout layout) {
        delivery.mutation();
        Objects.requireNonNull(layout);
        Root owner = invocation.root();
        if (owner != null && invocation.target().scope().equals(owner.selectionScope(null))) {
            owner.checkStatusLayout(layout);
        }
        detachMenus(normal, layout);
        normal = layout;
        invalidate.run();
    }

    void checkBinding(Screen.Input input, Command command) {
        checkBinding(normal, input, command);
    }

    static void checkBinding(Layout layout, Screen.Input input, Command command) {
        if (input.key() != Screen.Key.FUNCTION || !input.standard()) {
            return;
        }
        for (List<Item> group : List.of(layout.left(), layout.right())) {
            for (Item item : group) {
                if (item instanceof Action action && action.key().input().equals(input) && action.command() != command
                        || item instanceof Popup popup && popup.key().input().equals(input)) {
                    throw new IllegalArgumentException("Conflicting status shortcut: " + input);
                }
            }
        }
    }

    boolean uses(Layout expected) {
        return normal == expected && context == null;
    }

    void rebind(Layout replacement) {
        normal = replacement;
        // A key can arrive before layout samples the new line. Let the root
        // dispatch it rather than activating a slot from the previous layout.
        slots = List.of();
    }

    // A window can close between input turns, before the next layout samples its slots.
    boolean matchesContext(Layout layout) {
        return context == layout;
    }

    void context(Layout layout) {
        detachMenus(context, layout);
        context = layout;
    }

    /**
     * Subscribes to changes of the displayed layout or mode without replay.
     * Each call owns a separate registration. Close it on the owner thread or
     * transfer it to {@link Root#own(View, java.util.function.Supplier)} for
     * automatic removal on detachment. Explicitly owned listeners survive reuse.
     *
     * @param listener callback invoked in registration order
     * @return idempotent handle for this callback
     * @throws NullPointerException if the callback is null
     * @throws IllegalStateException on another thread or after closure of the attached delivery
     */
    public Subscription observeLine(Consumer<LineChange> listener) {
        return lineChanges.subscribe(Objects.requireNonNull(listener)::accept);
    }

    /**
     * Subscribes to changes of individual items and their interactions without replay.
     * Each call owns a separate registration. The caller must close it on the owner
     * thread or transfer it to the active attachment. Explicitly owned listeners
     * survive reuse.
     *
     * @param listener callback invoked in registration order
     * @return idempotent handle for this callback
     * @throws NullPointerException if the callback is null
     * @throws IllegalStateException on another thread or after closure of the attached delivery
     */
    public Subscription observeItem(Consumer<Event> listener) {
        return itemChanges.subscribe(Objects.requireNonNull(listener)::accept);
    }

    /**
     * Observes the first presentation and subsequent changes of mode or layout.
     * Text ticks and command availability are reported only to item observers.
     * This synchronous registration stays until explicitly removed, even after
     * detachment. Exceptions propagate to the caller.
     *
     * @param listener callback registered at most once
     * @throws NullPointerException if the callback is null
     */
    public void addLineListener(Consumer<LineChange> listener) {
        Objects.requireNonNull(listener);
        if (!lineListeners.contains(listener)) {
            lineListeners.add(listener);
        }
    }

    /**
     * Stops observing changes of the complete line.
     *
     * @param listener callback to remove
     */
    public void removeLineListener(Consumer<LineChange> listener) {
        lineListeners.remove(listener);
    }

    /**
     * Observes individual elements on the UI thread, in registration order.
     * This synchronous registration stays until explicitly removed, even after
     * detachment. Exceptions propagate to the caller.
     *
     * @param listener callback registered at most once
     * @throws NullPointerException if the callback is null
     */
    public void addItemListener(Consumer<Event> listener) {
        Objects.requireNonNull(listener);
        if (!itemListeners.contains(listener)) {
            itemListeners.add(listener);
        }
    }

    /**
     * Stops observing this bar.
     *
     * @param listener callback to remove
     */
    public void removeItemListener(Consumer<Event> listener) {
        itemListeners.remove(listener);
    }

    private void emit(String id, Kind kind, State previous, State current) {
        if (itemChanges.active() || !itemListeners.isEmpty()) {
            Event event = new Event(id, kind, Optional.ofNullable(previous), Optional.ofNullable(current));
            itemChanges.emit(event);
            for (Consumer<Event> listener : List.copyOf(itemListeners)) {
                listener.accept(event);
            }
        }
    }

    @Override public boolean focusable() {
        return false;
    }

    @Override public void attached(Runnable invalidate) {
        this.invalidate = Objects.requireNonNull(invalidate);
    }

    void bindObservers(Delivery owner) {
        lineChanges.bind(owner);
        itemChanges.bind(owner);
        delivery = owner;
    }

    void attachPopup(BiPredicate<Controls.Menu, Integer> callback) {
        openMenu = callback;
    }

    void detachPopup() {
        delivery = new Delivery();
        lineChanges.detach(delivery);
        itemChanges.detach(delivery);
        invalidate = () -> {};
        openMenu = null;
        detachMenus(normal, null);
        detachMenus(context, null);
        opened = null;
        exposure = null;
    }

    private void detachMenus(Layout old, Layout retained) {
        if (old == null || old == retained) {
            return;
        }
        for (List<Item> group : List.of(old.left(), old.right())) {
            for (Item item : group) {
                if (item instanceof Popup popup && !contains(retained, popup.menu())) {
                    if (popup.menu().opened()) {
                        popup.menu().blur();
                    }
                    popup.menu().detachObservers();
                    popup.menu().invocation().detach();
                    popup.menu().attached(() -> {});
                }
            }
        }
    }

    private boolean contains(Layout layout, Controls.Menu menu) {
        return layout != null && (layout.left().stream().anyMatch(item -> item instanceof Popup p && p.menu() == menu)
                || layout.right().stream().anyMatch(item -> item instanceof Popup p && p.menu() == menu));
    }

    private static State sample(Item item) {
        return switch (item) {
            case Text text -> {
                String value = Objects.requireNonNull(text.value().get());
                if (value.length() > 4096) {
                    throw new IllegalArgumentException("Status text too long");
                }
                yield new State(value, true);
            }
            case Action action -> new State(action.key().name() + " " + action.command().displayLabel(),
                    action.command().enabled());
            case Popup popup -> new State(popup.key().name() + " " + popup.menu().label(), popup.enabled().getAsBoolean());
        };
    }

    @Override public void update(Rect box) {
        Delivery owner = delivery;
        Observation.Cause prior = owner.begin(Observation.Cause.LAYOUT);
        try {
            updateLine(box);
        } finally {
            owner.end(prior);
        }
    }

    private void updateLine(Rect box) {
        Layout layout = context == null ? normal : context;
        Map<String, State> next = new LinkedHashMap<>();
        for (List<Item> group : List.of(layout.left(), layout.right())) {
            for (Item item : group) {
                next.put(item.id(), sample(item));
            }
        }
        List<Slot> visible = new ArrayList<>();
        int right = box.width();
        for (Item item : layout.right().reversed()) {
            State state = next.get(item.id());
            int width = width(item, state);
            if (width > right) {
                break;
            }
            right -= width;
            visible.add(new Slot(item, state, right, width));
        }
        int column = 0;
        for (Item item : layout.left()) {
            State state = next.get(item.id());
            int width = width(item, state);
            if (column + width > right) {
                if (item instanceof Text && column < right) {
                    visible.add(new Slot(item, state, column, right - column));
                }
                break;
            }
            visible.add(new Slot(item, state, column, width));
            column += width;
        }
        if (opened != null && visible.stream().noneMatch(slot -> slot.item() == opened && slot.state().enabled())) {
            opened.menu().blur();
        }
        slots = List.copyOf(visible);
        Map<String, State> previous = states;
        states = next;
        LineState current = new LineState(context == null ? Mode.NORMAL : Mode.CONTEXTUAL, layout);
        if (!current.equals(line)) {
            LineState old = line;
            line = current;
            if (lineChanges.active() || !lineListeners.isEmpty()) {
                LineChange change = new LineChange(Optional.ofNullable(old), current);
                lineChanges.emit(change);
                for (Consumer<LineChange> listener : List.copyOf(lineListeners)) {
                    listener.accept(change);
                }
            }
        }
        for (String id : previous.keySet()) {
            if (!next.containsKey(id)) {
                emit(id, Kind.REMOVED, previous.get(id), null);
            }
        }
        next.forEach((id, state) -> {
            State old = previous.get(id);
            if (!state.equals(old)) {
                emit(id, old == null ? Kind.ADDED : Kind.CHANGED, old, state);
            }
        });
    }

    private boolean ascii;
    private org.egothor.savrita.render.Visibility exposure;
    private Rect allocation;

    void exposure(org.egothor.savrita.render.Visibility mask, Rect box) {
        exposure = mask;
        allocation = box;
    }

    private boolean displayed(Slot slot) {
        if (exposure == null) {
            return true;
        }
        int start = allocation.x() + slot.column();
        return exposure.covers(new Rect(start, allocation.y(), slot.width(), 1));
    }

    @Override public void asciiLayout(boolean ascii) {
        this.ascii = ascii;
    }

    private int width(Item item, State state) {
        return Editor.cells(state.text(), ascii) + (item instanceof Text ? 0 : 2);
    }

    @Override public void paint(Canvas canvas) {
        for (Slot slot : slots) {
            State state = slot.state();
            if (slot.item() instanceof Text) {
                if (canvas.legacy()) {
                    canvas.text(0, slot.column(), slot.width(), state.text());
                } else {
                    canvas.strip(0, slot.column(), slot.width(), "statusHint", "").text(0, state.text());
                }
            } else {
                Canvas line = canvas.strip(0, slot.column(), slot.width(), "shortcut", state.enabled() ? "" : "disabled");
                int separator = state.text().indexOf(' ');
                line.shortcut(state.text().substring(0, separator), state.text().substring(separator + 1), state.enabled());
            }
        }
    }

    @Override public boolean hit(int row, int column) {
        if (row == 0) {
            for (Slot slot : slots) {
                if (column >= slot.column() && column < slot.column() + slot.width()) {
                    return activate(slot, Observation.Cause.POINTER);
                }
            }
        }
        return false;
    }

    @Override public boolean handle(Screen.Input input) {
        if (input.key() != Screen.Key.FUNCTION) {
            return false;
        }
        for (Slot slot : slots) {
            FunctionKey key = switch (slot.item()) {
                case Action action -> action.key();
                case Popup popup -> popup.key();
                case Text ignored -> FunctionKey.NONE;
            };
            if (key != FunctionKey.NONE && key.input().equals(input)) {
                activate(slot, Observation.Cause.KEYBOARD);
                return true;
            }
        }
        return false;
    }

    private boolean activate(Slot slot, Observation.Cause origin) {
        invocation.mutation();
        if (!slot.state().enabled() || !displayed(slot)) {
            return false;
        }
        if (slot.item() instanceof Action action && invocation.invoke(Observation.Surface.STATUS, action.command(), origin)) {
            emit(action.id(), Kind.ACTIVATED, slot.state(), slot.state());
            return true;
        }
        if (slot.item() instanceof Popup popup && popup.enabled().getAsBoolean() && openMenu != null) {
            if (!openMenu.test(popup.menu(), slot.column())) {
                return false;
            }
            opened = popup;
            emit(popup.id(), Kind.MENU_OPENED, slot.state(), slot.state());
            return true;
        }
        return false;
    }

    void popupClosed() {
        if (opened != null) {
            String id = opened.id();
            opened = null;
            emit(id, Kind.MENU_CLOSED, states.get(id), states.get(id));
        }
    }
}
