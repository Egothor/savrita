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

import java.util.LinkedHashMap;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Independent controls intended for {@link Node#leaf(String, View)}. Values and callbacks
 * belong to the UI owner. Suppliers must be prompt snapshot reads and text
 * must fit the frame limit of 4096 UTF-16 units.
 */
public final class Controls {
    private Controls() {}

    static String caption(String text) {
        if (text.isBlank() || text.length() > 128) {
            throw new IllegalArgumentException("Expected 1–128 units of caption");
        }
        return text;
    }

    private static String marker(View.Canvas canvas) {
        return canvas.focused() && !canvas.color() ? ">" : " ";
    }

    /**
     * Creates a static noninteractive caption.
     *
     * @param label nonblank caption up to 128 UTF-16 units
     * @return label view
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption
     */
    public static View label(String label) {
        caption(label);
        return text(() -> label);
    }

    /**
     * Displays a single clipped line of current text.
     *
     * @param value non-null text supplier
     * @return noninteractive text view
     * @throws NullPointerException for a null text supplier
     */
    public static View text(Supplier<String> value) {
        Objects.requireNonNull(value);
        return new View() {
            @Override
            public boolean focusable() {
                return false;
            }

            @Override
            public void paint(Canvas canvas) {
                if (canvas.visible(0, 0, canvas.box().width())) {
                    canvas.label(value.get());
                }
            }
        };
    }

    /**
     * Displays a current status with a textual status cue.
     *
     * @param value non-null status supplier, up to 4088 UTF-16 units
     * @return noninteractive status view
     * @throws NullPointerException for a null status supplier
     */
    public static View status(Supplier<String> value) {
        Objects.requireNonNull(value);
        return text(() -> "Status: " + value.get());
    }

    /**
     * Displays numeric progress and a ten-cell bar.
     *
     * @param percent current percent, clamped to 0–100
     * @return noninteractive progress view
     * @throws NullPointerException for a null percentage supplier
     */
    public static View progress(IntSupplier percent) {
        return progress(percent, new GaugeFormat("%d%% [%s]", GaugeFormat.Style.BLOCKS));
    }

    /**
     * Displays a fixed ten-cell bar with a custom layout and glyphs.
     *
     * @param percent current percentage, clamped to 0 through 100
     * @param format gauge presentation
     * @return noninteractive progress view
     * @throws NullPointerException for a null argument
     */
    public static View progress(IntSupplier percent, GaugeFormat format) {
        Objects.requireNonNull(percent);
        Objects.requireNonNull(format);
        return new View() {
            @Override
            public boolean focusable() {
                return false;
            }

            @Override
            public void paint(Canvas canvas) {
                if (canvas.visible(0, 0, canvas.box().width())) {
                    format.paint(canvas, Math.clamp(percent.getAsInt(), 0, 100), 10, true);
                }
            }
        };
    }

    /**
     * Displays a labelled snapshot value.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param value prompt supplier of text up to 3966 UTF-16 units
     * @return noninteractive indicator
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption or supplier
     */
    public static View value(String label, Supplier<String> value) {
        caption(label);
        Objects.requireNonNull(value);
        return text(() -> label + ": " + value.get());
    }

    /**
     * Displays an indeterminate activity cue without scheduling redraws.
     *
     * @param label nonblank operation caption of at most 128 UTF-16 units
     * @return noninteractive progress indicator
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption
     */
    public static View busy(String label) {
        caption(label);
        return text(() -> "[...] " + label);
    }

    /**
     * Displays a busy cue during outstanding work and a completion label otherwise.
     *
     * @param label nonblank operation caption of at most 128 UTF-16 units
     * @param active true while work remains
     * @param ready nonblank completion caption of at most 128 UTF-16 units
     * @return noninteractive indicator
     * @throws IllegalArgumentException for a blank or overlong caption
     * @throws NullPointerException for a null caption or activity predicate
     */
    public static View busy(String label, BooleanSupplier active, String ready) {
        caption(label);
        caption(ready);
        Objects.requireNonNull(active);
        return text(() -> active.getAsBoolean() ? "[...] " + label : ready);
    }

    /**
     * Creates a horizontal rule.
     *
     * @return noninteractive horizontal separator
     */
    public static View separator() {
        return new View() {
            @Override
            public boolean focusable() {
                return false;
            }

            @Override
            public void paint(Canvas canvas) {
                int width = canvas.box().width();
                for (int offset = 0; offset < width; offset += 4096) {
                    canvas.text(0, offset, canvas.rule().repeat(Math.min(4096, width - offset)));
                }
            }
        };
    }

    /**
     * Displays context-sensitive shortcuts and their command availability.
     * Each visible command is clickable. Disabled commands have a distinct
     * semantic state and a minus sign on terminals without color.
     *
     * @param commands ordered actions with their shortcut captions
     * @return non-traversable status line
     * @throws NullPointerException for a null collection or item
     */
    public static View statusBar(java.util.Map<Command, String> commands) {
        LinkedHashMap<Command, String> items = new LinkedHashMap<>(commands);
        if (items.isEmpty() || items.size() > 64) {
            throw new IllegalArgumentException("Expected 1–64 status commands");
        }
        items.values().forEach(Controls::caption);
        return new View() {
            private int width;

            @Override
            public boolean focusable() {
                return false;
            }

            @Override
            public void update(org.egothor.savrita.layout.Rect box) {
                width = box.width();
            }

            private int size(Command command) {
                return Editor.cells(items.get(command)) + Editor.cells(command.label()) + 3;
            }

            @Override
            public void paint(Canvas canvas) {
                int offset = 0;
                for (Command item : items.keySet()) {
                    int length = size(item);
                    if (offset + length > width) {
                        break;
                    }
                    boolean enabled = item.enabled();
                    View.Canvas line = canvas.strip(0, offset, length, "shortcut", enabled ? "" : "disabled");
                    line.shortcut(items.get(item), item.label(), enabled);
                    offset += length;
                }
            }

            @Override
            public boolean hit(int row, int column) {
                int offset = 0;
                for (Command item : items.keySet()) {
                    offset += size(item);
                    if (offset > width) {
                        break;
                    }
                    if (column < offset) {
                        return item.invoke();
                    }
                }
                return false;
            }
        };
    }

    /**
     * Creates a status bar with typed shortcuts, text and optional menus.
     *
     * @param layout initial left and right groups
     * @return configurable status bar
     * @throws NullPointerException for a null layout
     */
    public static StatusBar statusBar(StatusBar.Layout layout) {
        return new StatusBar(layout);
    }

    /** Direction in which a command bar arranges its faces. */
    public enum Orientation {
        /** One row, from left to right. */
        HORIZONTAL,
        /** One column, from top to bottom. */
        VERTICAL
    }

    /**
     * A change in the current action, independent of activation.
     * An empty selection means that no command is enabled.
     *
     * @param previous selection before the change
     * @param current selection after the change
     */
    public record SelectionChange(Optional<Command> previous, Optional<Command> current) {}

    /** A command bar with observable selection, owned by the UI thread. */
    public interface ActionBar extends View {
        /**
         * Returns the current command even when the bar is out of focus.
         *
         * @return the selected command, or empty when no command is available
         */
        Optional<Command> selected();

        /**
         * Registers a synchronous observer once. Registration does not emit an initial event.
         * Use {@link #selected()} to initialize a help display.
         *
         * @param listener observer of changes in the selected command
         * @throws NullPointerException for a null listener
         */
        void addSelectionListener(Consumer<SelectionChange> listener);

        /**
         * Removes an observer. Changes to registration take effect on the next event.
         *
         * @param listener previously registered observer
         */
        void removeSelectionListener(Consumer<SelectionChange> listener);
    }

    interface ManagedBar extends ActionBar {
        void defaultCommand(Command command);

        @Override
        default boolean handleDefaultEnter() {
            return false;
        }
    }

    /**
     * Creates a compact single-line command bar. Arrows cycle through enabled
     * actions and Space invokes the current command. Enter invokes it without a window default. The current action is kept visible in narrow layouts.
     *
     * @param commands one to 64 commands with unique IDs
     * @return one focus stop, excluded when all commands are unavailable
     * @throws IllegalArgumentException for invalid count or duplicate IDs
     * @throws NullPointerException for a null collection or item
     */
    public static View bar(List<Command> commands) {
        return bar(commands, Button.DEFAULT_SIDE_CELLS);
    }

    /**
     * Creates a command bar with a common side width for each face.
     *
     * @param commands actions in display order
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @return navigable action bar
     * @throws IllegalArgumentException for invalid actions or side width
     */
    public static View bar(List<Command> commands, int sideCells) {
        return bar(commands, Orientation.HORIZONTAL, sideCells);
    }

    /**
     * Creates a command bar with three cells on each side of the captions.
     *
     * @param commands actions in display order
     * @param orientation horizontal row or vertical column
     * @return one focus stop for the entire bar
     * @throws IllegalArgumentException for invalid actions
     * @throws NullPointerException for a null orientation, collection or command
     */
    public static View bar(List<Command> commands, Orientation orientation) {
        return bar(commands, orientation, Button.DEFAULT_SIDE_CELLS);
    }

    /**
     * Creates an oriented command bar with a common side width.
     *
     * @param commands one to 64 commands with distinct IDs
     * @param orientation horizontal row or vertical column
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @return navigable action bar
     * @throws IllegalArgumentException for invalid actions or side width
     * @throws NullPointerException for a null orientation, collection or command
     */
    public static View bar(List<Command> commands, Orientation orientation, int sideCells) {
        return actionBar(commands, orientation, sideCells);
    }

    /**
     * Creates an observable horizontal bar using the default side width.
     *
     * @param commands actions in display order
     * @return bar with a readable and observable selection
     * @throws IllegalArgumentException for invalid actions
     * @throws NullPointerException for a null collection or command
     */
    public static ActionBar actionBar(List<Command> commands) {
        return actionBar(commands, Orientation.HORIZONTAL, Button.DEFAULT_SIDE_CELLS);
    }

    /**
     * Creates an observable bar in either orientation.
     *
     * @param commands one to 64 commands with distinct IDs
     * @param orientation horizontal row or vertical column
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @return bar with a readable and observable selection
     * @throws IllegalArgumentException for invalid actions or side width
     * @throws NullPointerException for a null orientation, collection or command
     */
    public static ActionBar actionBar(List<Command> commands, Orientation orientation, int sideCells) {
        Button.checkedSideCells(sideCells);
        boolean vertical = Objects.requireNonNull(orientation) == Orientation.VERTICAL;
        List<Command> items = new Group("Commands", commands).commands();
        HashSet<String> ids = new HashSet<>();
        for (Command item : items) {
            if (!ids.add(item.id())) {
                throw new IllegalArgumentException("Duplicate command ID");
            }
        }
        return new ManagedBar() {
            private Command primary;
            private int index = -1;
            private boolean initialized;
            private final List<Consumer<SelectionChange>> listeners = new ArrayList<>();
            private int first;
            private boolean armed;
            private int pressed = -1;
            private int inset;
            private int gap;
            private int faceWidth;

            // The model may only be available after the bar has been constructed.
            private void initializeSelection() {
                if (!initialized) {
                    index = nextEnabled(-1, 1);
                    initialized = true;
                }
            }

            @Override
            public Optional<Command> selected() {
                initializeSelection();
                return index < 0 ? Optional.empty() : Optional.of(items.get(index));
            }

            @Override
            public void addSelectionListener(Consumer<SelectionChange> listener) {
                Objects.requireNonNull(listener);
                if (!listeners.contains(listener)) {
                    listeners.add(listener);
                }
            }

            @Override
            public void removeSelectionListener(Consumer<SelectionChange> listener) {
                listeners.remove(listener);
            }

            private void select(int target) {
                if (index == target) {
                    return;
                }
                Optional<Command> previous = selected();
                index = target;
                if (!listeners.isEmpty()) {
                    SelectionChange change = new SelectionChange(previous, selected());
                    for (Consumer<SelectionChange> listener : List.copyOf(listeners)) {
                        listener.accept(change);
                    }
                }
            }

            @Override
            public void defaultCommand(Command command) {
                primary = command;
            }

            @Override
            public boolean focusable() {
                return items.stream().anyMatch(Command::enabled);
            }

            @Override
            public void update(org.egothor.savrita.layout.Rect box) {
                initializeSelection();
                if (index < 0 || !items.get(index).enabled()) {
                    select(nextEnabled(index, 1));
                }
                if (pressed >= 0) {
                    return;
                }
                faceWidth = items.stream().mapToInt(item ->
                        Button.faceWidth(item, item == primary, sideCells)).max().orElseThrow();
                int current = Math.max(0, index);
                if (vertical) {
                    inset = box.width() >= faceWidth + 2 ? 1 : 0;
                    gap = box.height() >= 2 * items.size() ? 1 : 0;
                    int capacity = Math.max(1, box.height() / (gap + 1));
                    first = Math.clamp(first, Math.max(0, current - capacity + 1), current);
                    return;
                }
                int natural = faceWidth * items.size();
                int separators = items.size() - 1;
                gap = box.width() >= natural + items.size() ? 1 : 0;
                if (box.height() >= 2 && box.width() >= natural + 2 * separators + 3) {
                    gap = 2;
                }
                inset = box.width() >= natural + gap * separators + 2 ? 1 : 0;
                int remaining = box.width() - inset * 2;
                first = current;
                while (first > 0 && remaining >= 2 * faceWidth + gap) {
                    remaining -= faceWidth + gap;
                    first--;
                }
            }

            private int nextEnabled(int start, int direction) {
                for (int step = 1; step <= items.size(); step++) {
                    int target = Math.floorMod(start + direction * step, items.size());
                    if (items.get(target).enabled()) {
                        return target;
                    }
                }
                return -1;
            }

            @Override
            public void paint(Canvas canvas) {
                int offset = vertical ? 0 : inset;
                int limit = vertical ? canvas.box().height() : canvas.box().width();
                for (int i = first; i < items.size() && offset < limit; i++) {
                    Command item = items.get(i);
                    boolean selected = i == index && canvas.focused();
                    int row = vertical ? offset : 0;
                    int column = vertical ? inset : offset;
                    Button.paintFace(canvas, item, row, column, faceWidth, selected, armed && pressed == i,
                            gap > 0 || i == items.size() - 1);
                    offset += (vertical ? 1 : faceWidth) + gap;
                }
            }

            @Override
            public boolean handle(Input input) {
                initializeSelection();
                switch (input.key()) {
                    case LEFT, UP -> select(nextEnabled(index < 0 ? 0 : index, -1));
                    case RIGHT, DOWN -> select(nextEnabled(index, 1));
                    case HOME -> select(nextEnabled(-1, 1));
                    case END -> select(nextEnabled(0, -1));
                    case ENTER -> selected().ifPresent(Command::invoke);
                    case TEXT -> {
                        if (!input.space()) {
                            return false;
                        }
                        selected().ifPresent(Command::invoke);
                    }
                    default -> {
                        return false;
                    }
                }
                return true;
            }

            private int target(int row, int column) {
                if (vertical) {
                    int item = first + row / (gap + 1);
                    return row >= 0 && row % (gap + 1) == 0 && item < items.size()
                            && column >= inset && column < inset + faceWidth ? item : -1;
                }
                if (row != 0 || column < inset) {
                    return -1;
                }
                column -= inset;
                for (int i = first; i < items.size(); i++) {
                    column -= faceWidth;
                    if (column < 0) {
                        return i;
                    }
                    if (column < gap) {
                        return -1;
                    }
                    column -= gap;
                }
                return -1;
            }

            @Override
            public boolean hit(int row, int column) {
                int target = target(row, column);
                if (target < 0 || !items.get(target).enabled()) {
                    return false;
                }
                select(target);
                return items.get(target).invoke();
            }

            @Override
            public boolean press(int row, int column) {
                pressed = target(row, column);
                if (pressed < 0 || !items.get(pressed).enabled()) {
                    pressed = -1;
                    return false;
                }
                select(pressed);
                armed = true;
                return true;
            }

            @Override
            public void drag(int row, int column) {
                armed = pressed >= 0 && pressed == target(row, column);
            }

            @Override
            public void release(int row, int column) {
                int target = pressed;
                cancelPress();
                if (target >= 0 && target == target(row, column)) {
                    items.get(target).invoke();
                }
            }

            @Override
            public void cancelPress() {
                pressed = -1;
                armed = false;
            }

            @Override
            public void blur() {
                cancelPress();
            }
        };
    }

    /**
     * Creates an Enter-activated button, marked with a minus when disabled.
     *
     * @param command shared action
     * @return button participating in traversal while enabled
     * @throws NullPointerException for a null command
     */
    public static View button(Command command) {
        return new Button(command);
    }

    /**
     * Creates a command button with a specified side width.
     *
     * @param command shared action
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @return configurable button
     * @throws IllegalArgumentException for an invalid side width
     * @throws NullPointerException for a null action
     */
    public static Button button(Command command, int sideCells) {
        return new Button(command, sideCells);
    }

    /**
     * Creates a two-state control toggled by Space or standalone Enter.
     *
     * @param label nonblank caption up to 128 UTF-16 units
     * @param initial initial checked state
     * @return focusable checkbox
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption
     */
    public static Check checkbox(String label, boolean initial) {
        return new CheckBox(label, initial);
    }

    /**
     * Retained checkbox with a readable value.
     * Enter and Space toggle the value while the control is enabled.
     */
    public static class Check implements View {
        private final String label;
        private boolean checked;
        private boolean enabled = true;
        private Runnable invalidate = () -> {};

        /**
         * Creates an extensible checkbox.
         *
         * @param label nonblank caption of at most 128 UTF-16 units
         * @param checked initial value
         * @throws IllegalArgumentException for a blank or overlong caption
         * @throws NullPointerException for a null caption
         */
        protected Check(String label, boolean checked) {
            this.label = caption(label);
            this.checked = checked;
        }

        /**
         * Registers the redraw callback for a programmatic checkbox change.
         *
         * @param invalidate owner-thread redraw signal
         */
        @Override
        public void attached(Runnable invalidate) {
            this.invalidate = invalidate;
        }

        /**
         * Checks whether the checkbox is enabled.
         *
         * @return true if the checkbox accepts focus
         */
        @Override
        public boolean focusable() {
            return enabled;
        }

        /**
         * Sets whether the checkbox can receive focus and toggle.
         *
         * @param enabled current availability
         */
        public void enabled(boolean enabled) {
            this.enabled = enabled;
            invalidate.run();
        }

        /**
         * Sets the current local value, including when disabled.
         *
         * @param checked new value
         */
        public void checked(boolean checked) {
            this.checked = checked;
            invalidate.run();
        }

        /**
         * Returns the caption for a custom two-state presentation.
         *
         * @return associated label
         */
        protected String label() {
            return label;
        }

        /**
         * Reads the checkbox value.
         *
         * @return current checked state
         */
        public boolean checked() {
            return checked;
        }

        /**
         * Draws the checkbox marker and its associated caption.
         *
         * @param canvas drawing target valid for this paint call only
         */
        @Override
        public void paint(Canvas canvas) {
            canvas.text(0, marker(canvas) + (enabled ? "" : "-") + (checked ? "[x] " : "[ ] ") + label);
        }

        /**
         * Toggles the checkbox on Enter or Space while enabled.
         *
         * @param input focused keyboard or text event
         * @return true if the value changed
         */
        @Override
        public boolean handle(Input input) {
            if (!enabled || input.key() != Key.ENTER && !input.space()) {
                return false;
            }
            checked = !checked;
            return true;
        }

        /**
         * Defers Enter to the default button without toggling the checkbox.
         *
         * @return false to let the window dispatch Enter
         */
        @Override
        public boolean handleDefaultEnter() {
            return false;
        }
    }

    /**
     * Creates an empty field with a 128-unit single-line limit.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @return editable input
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption
     */
    public static Field input(String label) {
        return new TextField(label);
    }

    /**
     * Creates a masked field. Only explicit value access reveals entered text.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @return masked single-line input limited to 128 UTF-16 units
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption
     */
    public static Field password(String label) {
        return new TextField(label, TextField.Kind.PASSWORD);
    }

    /**
     * Creates a text area with horizontal and vertical tracks when space permits.
     * Enter inserts a line break. Wheel and page keys scroll the viewport.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @return editor limited to 128 UTF-16 units including newlines
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null caption
     */
    public static Field multiline(String label) {
        return new TextField(label, TextField.Kind.MULTILINE);
    }

    /**
     * Retained input with grapheme navigation and bounded editing on the UI thread.
     * A field holds at most 128 UTF-16 units, including line breaks in multiline mode.
     */
    public static class Field implements View {
        private final String label;
        private final boolean masked;
        private final Editor editor;
        private boolean enabled = true;
        private boolean readOnly;
        private int labelWidth;
        final boolean scrollbars;
        private int top;
        private int left;
        private int rows;
        private int columns;
        private int verticalMax;
        private int horizontalMax;
        private char dragging;
        private boolean reveal;
        private String validation;
        private Runnable invalidate = () -> {};

        /**
         * Creates an extensible text control.
         *
         * @param label nonblank caption of at most 128 UTF-16 units
         * @param masked conceal input
         * @param multiline allow line breaks and scrolling
         * @throws IllegalArgumentException for a blank or overlong caption
         * @throws NullPointerException for a null caption
         */
        protected Field(String label, boolean masked, boolean multiline) {
            this.label = caption(label);
            this.masked = masked;
            editor = new Editor(multiline);
            scrollbars = multiline;
        }

        /**
         * Registers the redraw callback for a programmatic text or validation change.
         *
         * @param invalidate owner-thread redraw signal
         */
        @Override
        public void attached(Runnable invalidate) {
            this.invalidate = invalidate;
        }

        /**
         * Checks whether the field is enabled, including read-only fields.
         *
         * @return true if the field accepts keyboard focus
         */
        @Override
        public boolean focusable() {
            return enabled;
        }

        /**
         * Sets input availability and traversal eligibility.
         *
         * @param enabled whether this field accepts focus and input
         */
        public void enabled(boolean enabled) {
            if (this.enabled != enabled) {
                this.enabled = enabled;
                invalidate.run();
            }
        }

        /**
         * Allows inspection without editing.
         *
         * @param readOnly true to prevent user edits
         */
        public void readOnly(boolean readOnly) {
            this.readOnly = readOnly;
            invalidate.run();
        }

        /**
         * Sets the current application diagnostic. Masked fields display a generic
         * error indicator to avoid disclosing a secret embedded in a message.
         *
         * @param message nonblank caption or null to clear
         * @throws IllegalArgumentException for a blank or overlong message
         */
        public void validation(String message) {
            validation = message == null ? null : caption(message);
            if (masked && validation != null) {
                validation = "Invalid input";
            }
            invalidate.run();
        }

        /**
         * Reports the display policy for a temporary secret.
         *
         * @return true if the control masks its value and diagnostics
         */
        public final boolean masked() {
            return masked;
        }

        /**
         * Reads the current value.
         *
         * @return original text, including any secret, for explicit application use
         * @throws NullPointerException for null text
         */
        public String value() {
            return editor.value;
        }

        /**
         * Replaces the text and moves the insertion mark to the end.
         *
         * @param value non-null text of at most 128 UTF-16 units, with LF permitted for multiline fields
         * @throws IllegalArgumentException for invalid line breaks or over 128 UTF-16 units
         */
        public void value(String value) {
            editor.set(value);
            top = 0;
            left = 0;
            reveal = false;
            invalidate.run();
        }

        /**
         * Recalculates the multiline viewport and reveals the caret after edits.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            if (!scrollbars) {
                return;
            }
            int height = box.height() - (validation != null || editor.warning != null ? 1 : 0);
            labelWidth = Math.min(label.length() + 3, box.width() / 2);
            rows = Math.max(0, height - 1);
            columns = Math.max(0, box.width() - labelWidth - 1);
            verticalMax = Math.max(0, editor.lineCount() - rows);
            horizontalMax = Math.max(0, editor.longestLine() + 1 - columns);
            if (reveal && rows > 0 && columns > 0) {
                top = Math.clamp(top, Math.max(0, editor.cursorRow() - rows + 1), editor.cursorRow());
                left = Math.clamp(left, Math.max(0, editor.cursorColumn() - columns + 1), editor.cursorColumn());
            }
            top = Math.min(verticalMax, top);
            left = Math.min(horizontalMax, left);
            reveal = false;
        }

        /**
         * Draws the prompt, editor and any validation message within the available cells.
         *
         * @param canvas drawing target valid for this paint call only
         */
        @Override
        public void paint(Canvas canvas) {
            int width = canvas.box().width();
            int height = canvas.box().height();
            String prompt = marker(canvas) + (enabled ? readOnly ? "=" : "" : "-") + label + ": ";
            String message = editor.warning == null ? validation : editor.warning;
            if (message != null) {
                canvas.state(height - 1, (height == 1 ? prompt : "") + "! " + message, "error");
                height--;
            }
            if (height == 0) {
                return;
            }
            if (scrollbars && height >= 3 && columns > 1) {
                paintMemo(canvas, prompt);
                return;
            }
            labelWidth = Math.min(prompt.length(), width / 2);
            canvas.text(0, 0, labelWidth, prompt);
            String[] lines = editor.lines(height, width - labelWidth, canvas.ascii() || masked,
                    masked, canvas.focused());
            for (int row = 0; row < lines.length && lines[row] != null; row++) {
                canvas.text(row, labelWidth, lines[row]);
            }
        }

        private void paintMemo(Canvas canvas, String prompt) {
            canvas.text(0, 0, labelWidth, prompt);
            for (int row = 0; row < rows; row++) {
                if (top + row < editor.lineCount() && canvas.visible(row, labelWidth, columns)) {
                    View.Canvas line = canvas.strip(row, labelWidth, columns, "memo", "");
                    line.text(0, -left, editor.memoLine(top + row, canvas.focused()));
                }
                track(canvas, row, labelWidth + columns, row, rows, top, verticalMax);
            }
            for (int column = 0; column < columns; column++) {
                track(canvas, rows, labelWidth + column, column, columns, left, horizontalMax);
            }
        }

        private static void track(Canvas canvas, int y, int x, int cell, int length, int offset,
                                  int maximum) {
            if (!canvas.visible(y, x, 1)) {
                return;
            }
            int thumb = ScrollBar.thumbSize(length, length, length + maximum);
            int start = ScrollBar.thumbStart(length - thumb, offset, maximum);
            boolean selected = cell >= start && cell < start + thumb;
            View.Canvas target = canvas.strip(y, x, 1, selected ? "thumb" : "track", "");
            target.text(0, ScrollBar.glyph(canvas.ascii(), cell, start, start + thumb));
        }

        private static int position(int cell, int length, int maximum) {
            if (length <= 1 || maximum == 0) {
                return 0;
            }
            return (int) Math.round((double) Math.clamp(cell, 0, length - 1) * maximum / (length - 1));
        }

        /**
         * Scrolls the multiline viewport by one row when a track is available.
         *
         * @param direction -1 for up or 1 for down
         * @return true if the viewport moved or the fallback handler consumed the event
         */
        @Override
        public boolean scroll(int direction) {
            if (!scrollbars || rows < 2) {
                return View.super.scroll(direction);
            }
            int next = Math.clamp(top + Integer.signum(direction), 0, verticalMax);
            boolean moved = next != top;
            top = next;
            return moved;
        }

        /**
         * Moves the captured scrollbar to the pointer position.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         */
        @Override
        public void drag(int row, int column) {
            if (dragging == 'v') {
                top = position(row, rows, verticalMax);
            } else if (dragging == 'h') {
                left = position(column - labelWidth, columns, horizontalMax);
            }
        }

        /**
         * Navigates or edits the field, respecting disabled and read-only states.
         *
         * @param input focused keyboard or text event
         * @return true if the control handled the event
         */
        @Override
        public boolean handle(Input input) {
            if (!enabled) {
                return false;
            }
            if (scrollbars && rows >= 2 && (input.key() == Key.PAGE_UP || input.key() == Key.PAGE_DOWN)) {
                top = Math.clamp(top + (input.key() == Key.PAGE_UP ? -rows : rows), 0, verticalMax);
                return true;
            }
            reveal = true;
            if (readOnly) {
                return switch (input.key()) {
                    case LEFT, RIGHT, HOME, END, UP, DOWN -> editor.edit(input);
                    case TEXT, DELETE, BACKSPACE, PASTE_LIMIT -> true;
                    default -> false;
                };
            }
            String before = editor.value;
            boolean handled = editor.edit(input);
            if (validation != null && !before.equals(editor.value)) {
                validation(null);
            }
            return handled;
        }

        /**
         * Places the caret or captures a multiline scrollbar.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         * @return true if the control handled the click
         */
        @Override
        public boolean hit(int row, int column) {
            dragging = 0;
            if (!enabled) {
                return false;
            }
            if (scrollbars && rows >= 2 && columns > 1) {
                if (column == labelWidth + columns && row < rows) {
                    dragging = 'v';
                } else if (row == rows && column >= labelWidth) {
                    dragging = 'h';
                } else if (row < rows) {
                    editor.memoPlace(top + row, left + Math.max(0, column - labelWidth));
                }
                drag(row, column);
            } else {
                editor.place(row, column - labelWidth);
            }
            return true;
        }
    }

    /**
     * Creates a radio group with its first option selected.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param options one to 256 unique captions
     * @return one traversal stop with arrow-key selection
     * @throws IllegalArgumentException for invalid options or caption
     * @throws NullPointerException for a null caption, option list or option
     */
    public static Choice radio(String label, List<String> options) {
        return new ChoiceField(label, options, ChoiceField.Kind.RADIO, 1);
    }

    /**
     * Creates a list with no initial selection. Space toggles the current item.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param options one to 256 unique captions
     * @param maximum selection limit from one to the option count
     * @return single or bounded multiple selection list
     * @throws IllegalArgumentException for invalid options, limit or caption
     * @throws NullPointerException for a null caption, option list or option
     */
    public static Choice list(String label, List<String> options, int maximum) {
        return new ChoiceField(label, options, ChoiceField.Kind.LIST, maximum);
    }

    /**
     * Creates a drop-down with optional free text. Space opens a fixed choice and Enter commits an open choice,
     * Escape cancels a preview and typing edits an editable closed combo.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param options one to 256 unique captions
     * @param editable whether to accept free text up to 128 UTF-16 units
     * @return combo initially showing the first option
     * @throws IllegalArgumentException for invalid options or caption
     * @throws NullPointerException for a null caption, option list or option
     */
    public static Choice combo(String label, List<String> options, boolean editable) {
        return new ChoiceField(label, options, editable ? ChoiceField.Kind.EDITABLE : ChoiceField.Kind.COMBO, 1);
    }

    enum Mode { RADIO, LIST, COMBO, EDITABLE, INLINE }

    /**
     * Local selection state with one focus stop, bounded options and visible rows.
     * A popup can preview an option independently of the committed selection.
     */
    public static class Choice implements View {
        private final String label;
        private List<String> options;
        private Supplier<List<?>> inputs;
        private Supplier<List<String>> source;
        private List<?> lastInputs;
        private String retained;
        private final int maximum;
        private final Mode mode;
        private final Set<Integer> selected = new LinkedHashSet<>();
        private final Editor editor;
        private boolean open;
        private int previewStart;
        private int index;
        private int height = 1;
        private int width;
        private int first;
        private Runnable invalidate = () -> {};

        Choice(String label, List<String> options, int maximum, Mode mode) {
            this.label = caption(label);
            validateOptions(options, maximum, mode);
            this.options = List.copyOf(options);
            this.maximum = maximum;
            this.mode = mode;
            editor = mode == Mode.EDITABLE ? new Editor() : null;
            if (mode != Mode.LIST) {
                select(0);
            }
        }

        private static void validateOptions(List<String> options, int maximum, Mode mode) {
            if (options.size() > 256 || maximum < 1 || maximum > options.size()
                    || new HashSet<>(options).size() != options.size()) {
                throw new IllegalArgumentException("Expected 1–256 unique options and a valid selection limit");
            }
            options.forEach(Controls::caption);
            if ((mode == Mode.EDITABLE || mode == Mode.INLINE) && options.stream().anyMatch(text -> text.indexOf('\r') >= 0
                    || text.indexOf('\n') >= 0)) {
                throw new IllegalArgumentException("Options must fit one line");
            }
        }

        /**
         * Rebuilds the available captions when the supplied draft values change.
         * Call refresh before reading a changed set of inputs. Generated drafts
         * do this in dependency order.
         *
         * @param inputs supplier of immutable snapshots compared to detect changes
         * @param source supplier of option captions for the current inputs
         * @throws IllegalStateException for multiple selection
         */
        public void refreshOn(Supplier<List<?>> inputs, Supplier<List<String>> source) {
            if (maximum != 1) {
                throw new IllegalStateException("Expected a single choice");
            }
            this.inputs = Objects.requireNonNull(inputs);
            this.source = Objects.requireNonNull(source);
            lastInputs = List.copyOf(inputs.get());
        }

        /**
         * Refreshes the options if a bound input changed.
         * The provider runs only when its input snapshot differs from the previous one.
         */
        public void refresh() {
            if (inputs == null) {
                return;
            }
            List<?> current = List.copyOf(inputs.get());
            if (current.equals(lastInputs)) {
                return;
            }
            List<String> next = List.copyOf(source.get());
            validateOptions(next, maximum, mode);
            lastInputs = current;
            if (options.equals(next)) {
                return;
            }
            String previous = value();
            options = next;
            selected.clear();
            int match = options.indexOf(previous);
            retained = match < 0 && editor == null ? previous : null;
            if (match >= 0) {
                selected.add(match);
            }
            index = Math.max(0, match);
            first = 0;
            open = false;
            invalidate.run();
        }

        boolean missingChoice() {
            return inputs != null && editor == null && selected.isEmpty();
        }

        /**
         * Registers the redraw callback for the committed selection changes.
         *
         * @param invalidate owner-thread redraw signal
         */
        @Override
        public void attached(Runnable invalidate) {
            this.invalidate = invalidate;
        }

        /**
         * Identifies the highlighted option.
         *
         * @return zero-based index of the highlighted option, including an uncommitted preview
         */
        public int index() {
            return index;
        }

        /**
         * Reports whether this control accepts a set of selected indices.
         *
         * @return true for list mode
         */
        public boolean listMode() {
            return mode == Mode.LIST;
        }

        /**
         * Reads the committed single selection independently of the popup preview.
         *
         * @return selected index, or -1 when no option is committed
         * @throws IllegalStateException for a multiple-selection list or editable combo
         */
        public int committedIndex() {
            if (maximum != 1 || editor != null) {
                throw new IllegalStateException("Expected a fixed single choice");
            }
            return selected.isEmpty() ? -1 : selected.iterator().next();
        }

        /**
         * Reads the committed selection.
         *
         * @return immutable snapshot of committed option indices
         */
        public Set<Integer> selected() {
            return Set.copyOf(selected);
        }

        /**
         * Replaces the committed multiple selection without simulating pointer input.
         *
         * @param indices zero-based option indices, with at most the configured number of selections
         * @throws IllegalArgumentException for an invalid list or selection
         * @throws NullPointerException for a null set or index
         */
        public void selected(Set<Integer> indices) {
            if (mode != Mode.LIST || indices.size() > maximum
                    || indices.stream().anyMatch(i -> i < 0 || i >= options.size())) {
                throw new IllegalArgumentException("Invalid list selection");
            }
            selected.clear();
            selected.addAll(indices);
            retained = null;
            invalidate.run();
        }

        /**
         * Reads the current value.
         *
         * @return committed text, or the first selected caption in selection order, or empty
         */
        public String value() {

            if (editor != null) {
                return editor.value;
            }
            return selected.isEmpty() ? Objects.requireNonNullElse(retained, "") : options.get(selected.iterator().next());
        }

        /**
         * Sets committed free text on an editable combo, closing any preview.
         *
         * @param value single-line text up to 128 UTF-16 units
         * @throws IllegalStateException for a fixed choice
         */
        public void value(String value) {
            if (editor == null) {
                throw new IllegalStateException("Expected editable combo");
            }
            editor.set(value);
            open = false;
            selected.clear();
            int match = options.indexOf(value);
            if (match >= 0) {
                selected.add(match);
                move(match);
            }
            invalidate.run();
        }

        /**
         * Checks popup visibility.
         *
         * @return whether the drop-down is open
         */
        public boolean opened() {
            return open;
        }

        /**
         * Loads a string by caption for a fixed choice or as free text for an
         * editable combo. Matching uses the exact option caption.
         *
         * @param value committed string to load
         * @throws IllegalArgumentException for an unknown fixed caption or invalid free text
         * @throws NullPointerException for a null value
         * @throws IllegalStateException for list mode
         */
        public void loadText(String value) {
            Objects.requireNonNull(value);
            if (editor != null) {
                value(value);
                return;
            }
            if (listMode()) {
                throw new IllegalStateException("Expected a single choice");
            }
            int match = options.indexOf(value);
            if (match < 0) {
                throw new IllegalArgumentException("Unknown choice caption");
            }
            select(match);
        }

        /**
         * Replaces the selection with one option and closes any preview.
         *
         * @param index zero-based option
         * @throws IndexOutOfBoundsException for an invalid index
         */
        public void select(int index) {
            Objects.checkIndex(index, options.size());
            selected.clear();
            selected.add(index);
            retained = null;
            if (editor != null) {
                editor.set(options.get(index));
            }
            open = false;
            move(index);
            invalidate.run();
        }

        int rows() {
            return options.size();
        }

        boolean combo() {
            return mode == Mode.EDITABLE || mode == Mode.COMBO;
        }

        private void preview() {
            previewStart = index;
            open = true;
        }

        /**
         * Adjusts the visible option range to keep the highlighted item in view.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            height = Math.max(1, box.height());
            width = box.width();
            reveal();
        }

        private void reveal() {
            first = Math.clamp(first, Math.max(0, index - height + 1), index);
        }

        private void move(int target) {
            index = Math.clamp(target, 0, options.size() - 1);
            reveal();
            if (mode == Mode.RADIO || mode == Mode.INLINE || mode == Mode.LIST && maximum == 1) {
                selected.clear();
                selected.add(index);
            }
        }

        /**
         * Accepts an open preview or defers Enter to the window default.
         *
         * @return true if an open popup handled Enter
         */
        @Override
        public boolean handleDefaultEnter() {
            return open && handle(new Input(Key.ENTER));
        }

        private void activate() {
            if (combo() && !open) {
                preview();
            } else if (mode == Mode.LIST && maximum > 1) {
                if (!selected.remove(index) && selected.size() < maximum) {
                    selected.add(index);
                }
            } else {
                select(index);
            }
        }

        /**
         * Closes an open preview and restores the original highlight.
         * The committed selection is preserved.
         */
        @Override
        public void blur() {
            if (open) {
                open = false;
                move(previewStart);
            }
        }

        /**
         * Navigates options, edits free text or accepts the highlighted item.
         *
         * @param input focused keyboard or text event
         * @return true if the control handled the event
         */
        @Override
        public boolean handle(Input input) {
            if (input.space() && (editor == null || open)) {
                activate();
                return true;
            }
            if (editor != null && !open && editor.edit(input)) {
                if (!options.get(index).equals(editor.value)) {
                    selected.clear();
                } else {
                    selected.add(index);
                }
                return true;
            }
            switch (input.key()) {
                case ENTER -> activate();
                case ESCAPE -> {
                    if (!open) {
                        return false;
                    }
                    blur();
                }
                case NEXT, PREVIOUS -> {
                    blur();
                    return false;
                }
                case UP, LEFT, DOWN, RIGHT, HOME, END, PAGE_UP, PAGE_DOWN -> {
                    if (combo() && !open) {
                        preview();
                    }
                    move(switch (input.key()) {
                        case UP, LEFT -> index - 1;
                        case DOWN, RIGHT -> index + 1;
                        case HOME -> 0;
                        case END -> options.size() - 1;
                        case PAGE_UP -> index - height;
                        default -> index + height;
                    });
                }
                default -> {
                    return open;
                }
            }
            return true;
        }

        /**
         * Selects an option or interacts with a dropdown using the clicked cell.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         * @return true if the control handled the click
         */
        @Override
        public boolean hit(int row, int column) {
            if (mode == Mode.INLINE) {
                if (row != 0 || column < 0 || column >= width) {
                    return false;
                }
                return scroll(column == 0 && width > 1 ? -1 : 1);
            }
            if (combo() && !open) {
                preview();
            } else if (row < options.size() - first) {
                move(first + row);
                activate();
            }
            return true;
        }

        /**
         * Moves the highlight one option in the wheel direction.
         *
         * @param direction -1 for up or 1 for down
         * @return true if the highlight moved
         */
        @Override
        public boolean scroll(int direction) {
            int target = index + Integer.signum(direction);
            if (target < 0 || target >= options.size() || target == index) {
                return false;
            }
            if (combo() && !open) {
                preview();
            }
            move(target);
            return true;
        }

        /**
         * Draws the selected value or the visible portion of the options.
         *
         * @param canvas clipped drawing context valid only during this callback
         */
        @Override
        public void paint(Canvas canvas) {
            if (mode == Mode.INLINE) {
                int cells = canvas.box().width();
                String state = canvas.focused() ? "focus" : "";
                View.Canvas line = canvas.strip(0, 0, cells, "option", state);
                String current = value();
                if (cells < 3) {
                    line.text(0, current);
                    return;
                }
                String prompt = " " + label + ": " + current;
                line.text(0, index > 0 ? "<" : " ");
                line.text(0, 1, cells - 2, Editor.cells(prompt) <= cells - 2 ? prompt : current);
                if (index + 1 < options.size()) {
                    line.text(0, cells - 1, ">");
                }
                return;
            }
            if (combo() && (!open || !canvas.focused())) {
                String prompt = marker(canvas) + label + ": ";
                int width = canvas.box().width();
                int offset = Math.min(prompt.length(), width / 2);
                canvas.text(0, 0, offset, prompt);
                String text = value();
                if (editor != null) {
                    text = editor.warning == null
                            ? editor.lines(1, width - offset, canvas.ascii(), false, canvas.focused())[0]
                            : editor.warning;
                }
                canvas.text(0, offset, Math.max(0, width - offset - 2), text);
                if (width > 2) {
                    canvas.strip(0, width - 1, 1, "comboArrow", canvas.focused() ? "focus" : "")
                            .text(0, canvas.ascii() ? "v" : "▼");
                }
                return;
            }
            for (int row = 0; row < Math.min(height, options.size() - first); row++) {
                if (!canvas.visible(row, 0, canvas.box().width())) {
                    continue;
                }
                int item = first + row;
                String prefix = item == index ? marker(canvas) : " ";
                boolean chosen = selected.contains(item);
                String mark = mode == Mode.RADIO ? (chosen ? "(*) " : "( ) ") : (chosen ? "*" : " ");
                String text = prefix + mark + label + ": " + options.get(item);
                String state = item == index && canvas.focused() ? "focus" : chosen ? "selected" : "";
                canvas.strip(row, 0, canvas.box().width(), "option", state).text(0, text);
            }
        }
    }

    /**
     * Creates an integer spinner with unit steps and ten-unit page steps.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param minimum inclusive lower bound
     * @param maximum inclusive upper bound
     * @param initial initial value
     * @return bounded numeric control
     * @throws IllegalArgumentException for an invalid range, value or caption
     */
    public static NumberField spinner(String label, int minimum, int maximum, int initial) {
        return new NumberField(label, minimum, maximum, initial, false);
    }

    /**
     * Creates an integer slider with a clickable track.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param minimum inclusive lower bound
     * @param maximum inclusive upper bound
     * @param initial initial value
     * @return bounded numeric control
     * @throws IllegalArgumentException for an invalid range, value or caption
     * @throws NullPointerException for a null caption
     */
    public static NumberField slider(String label, int minimum, int maximum, int initial) {
        return new NumberField(label, minimum, maximum, initial, true);
    }

    /**
     * Local numeric range. Arrow keys step, Home and End select the bounds.
     * Page Up and Page Down step by ten, clamping the result to the inclusive bounds.
     */
    public static final class NumberField implements View {
        private final String label;
        private final int minimum;
        private final int maximum;
        private final boolean slider;
        private final int promptWidth;
        private int value;
        private int width;
        private Runnable invalidate = () -> {};

        private NumberField(String label, int minimum, int maximum, int initial, boolean slider) {
            this.label = caption(label);
            this.minimum = minimum;
            this.maximum = maximum;
            this.slider = slider;
            promptWidth = Editor.cells(label) + 15;
            value(initial);
        }

        /**
         * Registers the redraw callback for the numeric value changes.
         *
         * @param invalidate owner-thread redraw signal
         */
        @Override
        public void attached(Runnable invalidate) {
            this.invalidate = invalidate;
        }

        /**
         * Reads the current value.
         *
         * @return current value within the inclusive range
         */
        public int value() {
            return value;
        }

        /**
         * Replaces the current value.
         *
         * @param value integer within the configured range
         * @throws IllegalArgumentException for a value outside the range
         */
        public void value(int value) {
            if (value < minimum || value > maximum) {
                throw new IllegalArgumentException("Value outside numeric range");
            }
            this.value = value;
            invalidate.run();
        }

        /**
         * Records the available width for the numeric track or step buttons.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            width = box.width();
        }

        private int trackStart() {
            return Math.min(promptWidth, width / 2);
        }

        /**
         * Draws the current number with a slider or increment and decrement buttons.
         *
         * @param canvas clipped drawing context valid only during this callback
         */
        @Override
        public void paint(Canvas canvas) {
            String prompt = marker(canvas) + label + ": " + value;
            if (!slider) {
                int start = Math.max(0, width - 2);
                canvas.text(0, 0, start, prompt);
                canvas.strip(0, start, 2, "button", "").text(0, "-+");
                return;
            }
            int start = trackStart();
            canvas.text(0, 0, start, prompt);
            int length = width - start;
            if (length > 0) {
                long range = (long) maximum - minimum;
                int thumb = range == 0 ? 0 : (int) (((long) value - minimum) * (length - 1) / range);
                canvas.text(0, start, thumb, canvas.rule().repeat(Math.min(thumb, 4096)));
                canvas.strip(0, start + thumb, 1, "thumb", "").text(0, "#");
                int remaining = length - thumb - 1;
                canvas.text(0, start + thumb + 1, canvas.rule().repeat(Math.min(remaining, 4096)));
            }
        }

        /**
         * Steps by one or ten, or jumps to a bound, using the focused key.
         *
         * @param input focused keyboard or text event
         * @return true if the control handled the event
         */
        @Override
        public boolean handle(Input input) {
            long next;
            switch (input.key()) {
                case UP, RIGHT -> next = (long) value + 1;
                case DOWN, LEFT -> next = (long) value - 1;
                case PAGE_UP -> next = (long) value + 10;
                case PAGE_DOWN -> next = (long) value - 10;
                case HOME -> next = minimum;
                case END -> next = maximum;
                default -> {
                    return false;
                }
            }
            value = Math.clamp(next, minimum, maximum);
            return true;
        }

        /**
         * Maps the clicked cell to a step button or slider position.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         * @return true if the control handled the click
         */
        @Override
        public boolean hit(int row, int column) {
            if (!slider) {
                int start = Math.max(0, width - 2);
                if (column >= start) {
                    value = Math.clamp((long) value + (column == start ? -1 : 1), minimum, maximum);
                }
            } else if (column >= trackStart() && width - trackStart() > 1) {
                int travel = width - trackStart() - 1;
                long range = (long) maximum - minimum;
                value = (int) (minimum + (range * (column - trackStart()) + travel / 2) / travel);
            }
            return true;
        }

        /**
         * Updates the slider value as the pointer moves along its track.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         */
        @Override
        public void drag(int row, int column) {
            if (slider) {
                hit(0, Math.clamp(column, trackStart(), Math.max(trackStart(), width - 1)));
            }
        }

        /**
         * Steps within the numeric bounds in response to a wheel event.
         *
         * @param direction -1 for up or 1 for down
         * @return true even when the value is already at a bound
         */
        @Override
        public boolean scroll(int direction) {
            value = Math.clamp((long) value - Integer.signum(direction), minimum, maximum);
            return true;
        }
    }

    /**
     * Named group of one to 64 commands.
     *
     * @param label nonblank group caption up to 128 UTF-16 units
     * @param commands ordered, non-null commands
     */
    public record Group(String label, List<Command> commands) {
        /**
         * Copies the bounded command list.
         *
         * @throws IllegalArgumentException for an invalid caption or count
         * @throws NullPointerException for a null list or command
         */
        public Group {
            caption(label);
            if (commands.isEmpty() || commands.size() > 64) {
                throw new IllegalArgumentException("Expected 1–64 commands");
            }
            commands = List.copyOf(commands);
        }
    }

    /**
     * Creates a grouped command menu. Enter opens or selects, arrows navigate,
     * Escape dismisses. A disabled item remains discoverable but cannot run.
     *
     * @param label nonblank caption up to 128 UTF-16 units
     * @param groups one to 16 groups containing at most 64 unique commands in total
     * @return focusable menu with a compact one-line presentation
     * @throws IllegalArgumentException for invalid counts, caption or duplicate IDs
     * @throws NullPointerException for a null collection or item
     */
    public static Menu menu(String label, List<Group> groups) {
        return new Menu(caption(label), groups);
    }

    /**
     * Keyboard menu with a scrolling one-line presentation on small terminals.
     * Open it with Enter and use the arrow keys to select a command.
     */
    public static final class Menu implements View {
        /** Current state of an independent menu check. */
        public enum CheckState {
            /** No selection. */
            UNCHECKED,
            /** Full selection. */
            CHECKED,
            /** Partial selection, available through the three-state supplier. */
            MIXED
        }

        /** Single-cell Unicode marks in unchecked, checked and mixed order. */
        public enum CheckStyle {
            /** Ballot boxes with a text check mark, the default. */
            BALLOT("☐", "☑\uFE0E", "⊟"),
            /** Ballot boxes with a cross. */
            CROSS("☐", "☒", "⊟"),
            /** Large squares. */
            SQUARE("□", "■", "▣"),
            /** Nested and shaded squares. */
            SHADED("□", "▣", "▨"),
            /** Medium squares. */
            MEDIUM("◻", "◼", "▣"),
            /** Mathematical box symbols. */
            BOX("⊡", "⊠", "⊟");

            private final String unchecked;
            private final String checked;
            private final String mixed;

            CheckStyle(String unchecked, String checked, String mixed) {
                this.unchecked = unchecked;
                this.checked = checked;
                this.mixed = mixed;
            }

            private String glyph(CheckState state) {
                return switch (state) {
                    case UNCHECKED -> unchecked;
                    case CHECKED -> checked;
                    case MIXED -> mixed;
                };
            }
        }

        /** Single-cell Unicode marks for radio groups. */
        public enum RadioStyle {
            /** Large circles with a central dot, the default. */
            CIRCLES("◯", "◉"),
            /** Empty and filled circles. */
            DOTS("○", "●");

            private final String empty;
            private final String selected;

            RadioStyle(String empty, String selected) {
                this.empty = empty;
                this.selected = selected;
            }
        }

        /** Single-cell Unicode indicators for items that open submenus. */
        public enum SubmenuIndicator {
            /** Filled right-pointing triangle, the default. */
            TRIANGLE("▶"),
            /** Three centered dots. */
            MIDLINE_ELLIPSIS("⋯"),
            /** Three dots on the baseline. */
            ELLIPSIS("…"),
            /** Three vertical dots. */
            VERTICAL_ELLIPSIS("⋮"),
            /** Heavy right-pointing chevron. */
            CHEVRON("❯"),
            /** Right angle bracket. */
            ANGLE("⟩");

            private final String glyph;

            SubmenuIndicator(String glyph) {
                this.glyph = glyph;
            }
        }

        /** Events delivered by a menu level and its ancestors. */
        public enum Kind {
            /** A menu level opened with an initial highlight. */
            OPENED,
            /** The highlighted item changed before activation. */
            HIGHLIGHTED,
            /** A menu level closed. */
            CLOSED,
            /** A leaf command completed successfully. */
            ACTIVATED
        }

        /**
         * Snapshot of a menu interaction. The command can be disabled when highlighted.
         *
         * @param menu originating menu level
         * @param kind event type
         * @param command highlighted or activated command
         * @param enabled availability at the time of delivery
         */
        public record Event(Menu menu, Kind kind, Command command, boolean enabled) {}

        private enum Channel {
            ALL, MENU, ITEM;

            boolean accepts(Kind kind) {
                return switch (this) {
                    case ALL -> true;
                    case MENU -> kind == Kind.OPENED || kind == Kind.CLOSED;
                    case ITEM -> kind == Kind.HIGHLIGHTED || kind == Kind.ACTIVATED;
                };
            }
        }

        private record Subscription(Channel channel, Consumer<Event> listener) {}

        private final List<Subscription> listeners = new ArrayList<>();
        private final Set<String> disabled = new HashSet<>();
        private boolean bordered;
        private boolean showGroups = true;
        private SubmenuIndicator indicator = SubmenuIndicator.TRIANGLE;
        private int inset;
        private int pressed = -1;
        private int width;

        /**
         * Observes this menu and its descendants. Registering twice has no extra effect.
         * Callbacks run synchronously on the UI owner thread.
         *
         * @param listener event observer
         * @throws NullPointerException for a null observer
         */
        public void addListener(Consumer<Event> listener) {
            subscribe(Channel.ALL, listener);
        }

        /**
         * Removes an observer of this menu tree.
         *
         * @param listener registered observer
         */
        public void removeListener(Consumer<Event> listener) {
            listeners.remove(new Subscription(Channel.ALL, listener));
        }

        /**
         * Observes opening and closing of this menu and its descendants.
         *
         * @param listener observer of {@link Kind#OPENED} and {@link Kind#CLOSED}
         * @throws NullPointerException for a null observer
         */
        public void addMenuListener(Consumer<Event> listener) {
            subscribe(Channel.MENU, listener);
        }

        /**
         * Removes an observer of menu opening and closing.
         *
         * @param listener registered observer
         */
        public void removeMenuListener(Consumer<Event> listener) {
            listeners.remove(new Subscription(Channel.MENU, listener));
        }

        /**
         * Observes highlight changes and successful actions in this menu and its descendants.
         *
         * @param listener observer of {@link Kind#HIGHLIGHTED} and {@link Kind#ACTIVATED}
         * @throws NullPointerException for a null observer
         */
        public void addItemListener(Consumer<Event> listener) {
            subscribe(Channel.ITEM, listener);
        }

        /**
         * Removes an observer of item highlights and activations.
         *
         * @param listener registered observer
         */
        public void removeItemListener(Consumer<Event> listener) {
            listeners.remove(new Subscription(Channel.ITEM, listener));
        }

        private void subscribe(Channel channel, Consumer<Event> listener) {
            Subscription subscription = new Subscription(channel, Objects.requireNonNull(listener));
            if (!listeners.contains(subscription)) {
                listeners.add(subscription);
            }
        }

        private void notifyListeners(Kind kind, Command command) {
            Event event = null;
            for (Menu level = this; level != null; level = level.parent) {
                if (!level.listeners.isEmpty()) {
                    for (Subscription subscription : List.copyOf(level.listeners)) {
                        if (subscription.channel().accepts(kind)) {
                            if (event == null) {
                                event = new Event(this, kind, command, enabled(command));
                            }
                            subscription.listener().accept(event);
                        }
                    }
                }
            }
        }

        /**
         * Returns the current highlight at this level, including unavailable items.
         *
         * @return the highlighted command, or empty for a closed menu
         */
        public Optional<Command> highlighted() {
            return open ? Optional.of(items.get(index).command) : Optional.empty();
        }

        /**
         * Enables or disables a local menu item without changing the shared command.
         * Enabling an item still requires its command to be available.
         *
         * @param id command ID at this level
         * @param enabled whether this presentation permits activation
         * @return this menu
         * @throws IllegalArgumentException for an unknown ID
         */
        public Menu enabled(String id, boolean enabled) {
            if (items.stream().noneMatch(item -> !item.separator() && item.command.id().equals(id))) {
                throw new IllegalArgumentException("Unknown command " + id);
            }
            if (enabled ? disabled.remove(id) : disabled.add(id)) {
                if (!enabled && items.get(index).command.id().equals(id)) {
                    cancelPress();
                    dismissChild();
                }
                invalidate.run();
            }
            return this;
        }

        private boolean enabled(Command command) {
            return !disabled.contains(command.id()) && command.enabled();
        }

        /**
         * Draws a single-line frame around the open menu when space permits.
         *
         * @param bordered whether to reserve a one-cell outline
         * @return this menu
         * @throws IllegalStateException if this level is open
         */
        public Menu bordered(boolean bordered) {
            if (open) {
                throw new IllegalStateException("Menu already open");
            }
            this.bordered = bordered;
            return this;
        }

        /**
         * Selects whether group captions precede item labels.
         *
         * @param show true to include the group name, the default
         * @return this menu
         */
        public Menu showGroups(boolean show) {
            showGroups = show;
            invalidate.run();
            return this;
        }

        /**
         * Selects the indicator for all submenu entries at this level.
         * New child menus inherit this choice. ASCII always uses a greater-than sign.
         *
         * @param indicator Unicode indicator, including when the menu is already open
         * @return this menu
         * @throws NullPointerException for a null indicator
         */
        public Menu submenuIndicator(SubmenuIndicator indicator) {
            this.indicator = Objects.requireNonNull(indicator);
            invalidate.run();
            return this;
        }

        private record Item(String group, Command command) {
            boolean separator() {
                return command == null;
            }
        }
        private final String label;
        private final List<Item> items = new ArrayList<>();
        private final java.util.Map<String, Menu> submenus = new java.util.HashMap<>();
        private CheckStyle checkStyle = CheckStyle.BALLOT;
        private RadioStyle radioStyle = RadioStyle.CIRCLES;
        private final java.util.Map<String, Supplier<CheckState>> checks = new java.util.HashMap<>();
        private final java.util.Map<String, Supplier<String>> radios = new java.util.HashMap<>();
        private Menu child;
        private Menu parent;
        private int first;
        private boolean rotating;
        private boolean separated;
        private int index;
        private boolean open;
        private int height = 1;
        private java.util.Map<String, String> shortcuts = java.util.Map.of();
        private boolean below;

        /**
         * Displays the current state of an independent toggle beside its command.
         * The command changes the application state. The supplier reads that state
         * on the UI thread, including after a change made outside the menu.
         *
         * @param id command ID at this level
         * @param checked current state
         * @return this menu
         * @throws IllegalArgumentException for an unknown, marked or submenu ID
         * @throws IllegalStateException if this level is open
         */
        public Menu check(String id, BooleanSupplier checked) {
            Objects.requireNonNull(checked);
            return checkState(id, () -> checked.getAsBoolean() ? CheckState.CHECKED : CheckState.UNCHECKED);
        }

        /**
         * Displays a check that may also represent a partial selection.
         * The command controls state changes. Painting reads the supplied state.
         *
         * @param id command ID at this level
         * @param checked supplier of the current non-null state
         * @return this menu
         * @throws IllegalArgumentException for an unknown, marked or submenu ID
         * @throws IllegalStateException if this level is open
         */
        public Menu checkState(String id, Supplier<CheckState> checked) {
            requireMarkable(id);
            checks.put(id, Objects.requireNonNull(checked));
            return this;
        }

        /**
         * Sets Unicode checks at this level and for subsequently created children.
         *
         * @param style check symbols
         * @return this menu
         */
        public Menu checkStyle(CheckStyle style) {
            checkStyle = Objects.requireNonNull(style);
            return this;
        }

        /**
         * Sets Unicode radio marks at this level and for subsequently created children.
         *
         * @param style radio symbols
         * @return this menu
         */
        public Menu radioStyle(RadioStyle style) {
            radioStyle = Objects.requireNonNull(style);
            return this;
        }

        /**
         * Displays a single selected command among the supplied IDs. The selected
         * ID is read once per visible group per paint. An absent ID leaves all
         * items unmarked. Commands retain their original actions and availability.
         *
         * @param ids distinct command IDs within this level
         * @param selected current command ID or null
         * @return this menu
         * @throws IllegalArgumentException for empty, repeated, unknown, marked or submenu IDs
         * @throws IllegalStateException if this level is open
         */
        public Menu radioGroup(List<String> ids, Supplier<String> selected) {
            Objects.requireNonNull(selected);
            if (ids.isEmpty() || ids.size() > items.size() || new HashSet<>(ids).size() != ids.size()) {
                throw new IllegalArgumentException("Expected distinct radio command IDs");
            }
            for (String id : ids) {
                requireMarkable(id);
            }
            for (String id : ids) {
                radios.put(id, selected);
            }
            return this;
        }

        private void requireMarkable(String id) {
            if (open) {
                throw new IllegalStateException("Menu already open");
            }
            if (checks.containsKey(id) || radios.containsKey(id) || submenus.containsKey(id)
                    || items.stream().noneMatch(item -> !item.separator() && item.command.id().equals(id))) {
                throw new IllegalArgumentException("Expected an unmarked command: " + id);
            }
        }

        private String mark(String id, boolean ascii, java.util.Map<Supplier<String>, String> selected) {
            Supplier<CheckState> check = checks.get(id);
            if (check != null) {
                CheckState state = check.get();
                if (ascii) {
                    return switch (state) {
                        case UNCHECKED -> "[ ] ";
                        case CHECKED -> "[x] ";
                        case MIXED -> "[-] ";
                    };
                }
                return checkStyle.glyph(state) + " ";
            }
            Supplier<String> radio = radios.get(id);
            if (radio == null) {
                return "";
            }
            if (!selected.containsKey(radio)) {
                selected.put(radio, radio.get());
            }
            boolean active = id.equals(selected.get(radio));
            if (ascii) {
                return active ? "(*) " : "( ) ";
            }
            return (active ? radioStyle.selected : radioStyle.empty) + " ";
        }

        /**
         * Replaces a command's activation with an ordered submenu. The original
         * command supplies the caption and availability. Its action is bypassed.
         *
         * @param id command ID at this level
         * @param groups child groups, with the usual menu limits
         * @return the new submenu for further configuration
         * @throws IllegalArgumentException for unknown or repeated IDs, invalid groups
         * or more than four levels or 256 total items
         * @throws IllegalStateException if this menu is open
         */
        public Menu submenu(String id, List<Group> groups) {
            if (open) {
                throw new IllegalStateException("Menu already open");
            }
            Item item = items.stream().filter(entry -> !entry.separator() && entry.command.id().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown command " + id));
            Menu next = new Menu(item.command.label(), groups);
            if (checks.containsKey(id) || radios.containsKey(id) || submenus.containsKey(id) || depth >= 4 || tree.count + next.items.size() > 256) {
                throw new IllegalArgumentException("Duplicate submenu or exceeded menu budget");
            }
            next.attached(invalidate);
            next.parent = this;
            next.bordered = bordered;
            next.showGroups = showGroups;
            next.indicator = indicator;
            next.checkStyle = checkStyle;
            next.radioStyle = radioStyle;
            next.depth = depth + 1;
            next.tree = tree;
            tree.count += next.items.size();
            submenus.put(id, next);
            return next;
        }

        private static final class Budget {
            int count;
        }

        private Budget tree = new Budget();
        private int depth = 1;

        /**
         * Inserts a horizontal rule before a command in this menu level.
         * The rule occupies one row and cannot receive selection or activation.
         *
         * @param id ID of a command other than the first
         * @return this menu
         * @throws IllegalArgumentException for an unknown or first command, a duplicate
         * separator or an exhausted tree budget
         * @throws IllegalStateException if this level is open or rotating
         */
        public Menu separatorBefore(String id) {
            if (open || rotating) {
                throw new IllegalStateException("Separators require a closed, fixed menu");
            }
            for (int i = 1; i < items.size(); i++) {
                Item item = items.get(i);
                if (!item.separator() && item.command.id().equals(id)) {
                    if (items.get(i - 1).separator() || tree.count == 256) {
                        throw new IllegalArgumentException("Duplicate separator or exceeded menu budget");
                    }
                    items.add(i, new Item("", null));
                    if (index >= i) {
                        index++;
                    }
                    reveal();
                    tree.count++;
                    separated = true;
                    invalidate.run();
                    return this;
                }
            }
            throw new IllegalArgumentException("Expected a noninitial command: " + id);
        }

        /**
         * Selects the optional rotating presentation for this level.
         * Fixed ordering starts at the first item on each opening and scrolls
         * only when necessary. Rotation keeps the last selection at the top.
         *
         * @param enabled true to rotate the entries around the current item
         * @return this menu
         * @throws IllegalStateException if enabling rotation on a level with separators
         */
        public Menu rotate(boolean enabled) {
            if (enabled && separated) {
                throw new IllegalStateException("Menus with separators have fixed order");
            }
            rotating = enabled;
            reveal();
            invalidate.run();
            return this;
        }

        String label() {
            return label;
        }

        Menu child() {
            return child;
        }

        int selectedRow() {
            return inset + Math.floorMod(index - first, items.size());
        }

        private void reveal() {
            // Keep the pressed row under the pointer until the gesture ends.
            if (pressed < 0) {
                first = rotating ? index : Math.clamp(first, Math.max(0, index - height + 1), index);
            }
        }

        private int itemAt(int row) {
            return (first + row) % items.size();
        }

        /**
         * Places the dropdown below its heading.
         *
         * @return this menu with its dropdown positioned below the heading
         */
        public Menu belowHeading() {
            below = true;
            return this;
        }

        boolean below() {
            return below;
        }
        private Runnable invalidate = () -> {};

        int rows() {
            return items.size() + (bordered ? 2 : 0);
        }

        private Menu(String label, List<Group> groups) {
            this.label = label;
            if (groups.isEmpty() || groups.size() > 16) {
                throw new IllegalArgumentException("Expected 1–16 menu groups");
            }
            HashSet<String> ids = new HashSet<>();
            for (Group group : groups) {
                for (Command command : group.commands()) {
                    if (items.size() == 64 || !ids.add(command.id())) {
                        throw new IllegalArgumentException("Too many commands or duplicate ID");
                    }
                    items.add(new Item(group.label(), command));
                }
            }
            tree.count = items.size();
        }

        /**
         * Registers the redraw callback for menu state changes.
         *
         * @param invalidate owner-thread redraw signal
         */
        @Override
        public void attached(Runnable invalidate) {
            this.invalidate = invalidate;
            submenus.values().forEach(menu -> menu.attached(invalidate));
        }

        /**
         * Fits the open menu to its allocation and reveals the selected item.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            if (!open) {
                resize(box);
            }
        }

        void resize(org.egothor.savrita.layout.Rect box) {
            inset = bordered && box.height() >= 3 && box.width() >= 3 ? 1 : 0;
            width = box.width();
            height = Math.max(1, box.height() - 2 * inset);
            reveal();
        }

        /**
         * Associates command IDs with display hints shown only inside the dropdown.
         *
         * @param hints command labels keyed by ID
         * @return this menu
         * @throws IllegalArgumentException for unknown IDs or invalid captions
         */
        public Menu shortcuts(java.util.Map<String, String> hints) {
            hints.forEach((id, hint) -> {
                caption(hint);
                if (items.stream().noneMatch(item -> !item.separator() && item.command.id().equals(id))) {
                    throw new IllegalArgumentException("Unknown command " + id);
                }
            });
            shortcuts = java.util.Map.copyOf(hints);
            invalidate.run();
            return this;
        }

        /**
         * Adds function-key hints for shared command instances in this menu.
         * Existing hints for other commands remain available.
         *
         * @param bindings application shortcuts
         * @return this menu
         */
        public Menu withShortcuts(Shortcuts bindings) {
            java.util.Map<String, String> hints = new java.util.HashMap<>(shortcuts);
            for (Item item : items) {
                if (item.separator()) {
                    continue;
                }
                String hint = bindings.hint(item.command);
                if (hint != null) {
                    hints.put(item.command.id(), hint);
                }
            }
            return shortcuts(hints);
        }

        /**
         * Opens at the first item, or the last selection when rotation is enabled.
         * Focus the menu before opening.
         */
        public void open() {
            int previous = index;
            if (!rotating) {
                index = 0;
                first = 0;
                height = items.size();
            }
            dismissChild();
            cancelPress();
            boolean opening = !open;
            open = true;
            invalidate.run();
            if (opening) {
                notifyListeners(Kind.OPENED, items.get(index).command);
            } else {
                highlight(previous);
            }
        }

        /**
         * Checks popup visibility.
         *
         * @return whether the menu is open
         */
        public boolean opened() {
            return open;
        }

        /**
         * Draws the menu caption or the visible items of a focused open menu.
         *
         * @param canvas clipped drawing context valid only during this callback
         */
        @Override
        public void paint(Canvas canvas) {
            if (!open || !canvas.focused()) {
                canvas.text(0, marker(canvas) + label);
                return;
            }
            if (inset > 0) {
                canvas = canvas.menuInterior();
            }
            java.util.Map<Supplier<String>, String> selected = radios.isEmpty()
                    ? java.util.Map.of() : new java.util.IdentityHashMap<>();
            for (int row = 0; row < Math.min(items.size(), canvas.box().height()); row++) {
                if (!canvas.visible(row, 0, canvas.box().width())) {
                    continue;
                }
                Menu.Item item = items.get(itemAt(row));
                if (item.separator()) {
                    canvas.strip(row, 0, canvas.box().width(), "menuSeparator", "")
                            .text(0, canvas.rule().repeat(canvas.box().width()));
                    continue;
                }
                boolean enabled = enabled(item.command);
                String state = !enabled ? "disabled" : row + inset == selectedRow() ? "focus" : "";
                View.Canvas line = canvas.strip(row, 0, canvas.box().width(), "menuItem", state);
                String prefix = !enabled ? "-" : row + inset == selectedRow() ? marker(canvas) : " ";
                String text = prefix + mark(item.command.id(), canvas.ascii(), selected)
                        + (showGroups ? item.group + ": " : "") + item.command.label();
                String hint = shortcuts.get(item.command.id());
                if (submenus.containsKey(item.command.id())) {
                    String arrow = canvas.ascii() ? ">" : indicator.glyph;
                    hint = hint == null ? arrow : hint + " " + arrow;
                }
                if (hint == null) {
                    line.text(0, text);
                } else {
                    if (canvas.ascii()) {
                        hint = hint.replace('⌘', '@');
                    }
                    int column = Math.max(0, line.box().width() - Editor.cells(hint, canvas.ascii()) - 1);
                    line.text(0, 0, Math.max(0, column - 2), text);
                    line.text(0, column, hint);
                }
            }
        }

        /**
         * Navigates menu entries, opens a submenu or invokes an enabled command.
         *
         * @param input focused keyboard or text event
         * @return true if the control handled the event
         */
        @Override
        public boolean handle(Input input) {
            if (!open) {
                if (input.key() == Key.ENTER) {
                    open();
                    return true;
                }
                return false;
            }
            if (child != null) {
                if (input.key() == Key.NEXT || input.key() == Key.PREVIOUS) {
                    dismiss();
                    return false;
                }
                child.handle(input);
                if (child != null && !child.opened()) {
                    child = null;
                }
                return true;
            }
            int previous = index;
            switch (input.key()) {
                case UP -> move(-1);
                case DOWN -> move(1);
                case HOME -> index = 0;
                case END -> index = items.size() - 1;
                case PAGE_UP -> page(-height);
                case PAGE_DOWN -> page(height);
                case RIGHT, ENTER -> {
                    Item item = items.get(index);
                    if (enabled(item.command)) {
                        Menu branch = submenus.get(item.command.id());
                        if (branch != null) {
                            child = branch;
                            child.open();
                        } else if (input.key() == Key.ENTER) {
                            Menu top = this;
                            while (top.parent != null) {
                                top = top.parent;
                            }
                            top.dismiss();
                            if (item.command.invoke()) {
                                notifyListeners(Kind.ACTIVATED, item.command);
                            }
                        }
                    }
                }
                case LEFT, ESCAPE -> dismiss();
                case NEXT, PREVIOUS -> {
                    dismiss();
                    return false;
                }
                default -> { }
            }
            highlight(previous);
            return true;
        }

        private void highlight(int previous) {
            reveal();
            if (previous != index) {
                notifyListeners(Kind.HIGHLIGHTED, items.get(index).command);
            }
        }

        private void move(int direction) {
            do {
                index = Math.floorMod(index + direction, items.size());
            } while (items.get(index).separator());
        }

        private void page(int delta) {
            index = Math.clamp(index + delta, 0, items.size() - 1);
            if (items.get(index).separator()) {
                move(Integer.signum(delta));
            }
        }

        private void dismissChild() {
            if (child != null) {
                child.dismiss();
                child = null;
            }
        }

        /**
         * Opens the menu or activates a visible item other than a separator.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         * @return true if the control handled the click
         */
        @Override
        public boolean hit(int row, int column) {
            if (!open) {
                return handle(new Input(Key.ENTER));
            }
            int target = target(row, column);
            if (target < 0) {
                return false;
            }
            select(target);
            return handle(new Input(Key.ENTER));
        }

        private int target(int row, int column) {
            int relative = row - inset;
            if (relative < 0 || relative >= Math.min(height, items.size())
                    || column < inset || width > 0 && column >= width - inset) {
                return -1;
            }
            int target = itemAt(relative);
            return items.get(target).separator() ? -1 : target;
        }

        private void select(int target) {
            dismissChild();
            int previous = index;
            index = target;
            highlight(previous);
        }

        /**
         * Highlights a menu item on pointer down and defers activation until release.
         *
         * @param row row relative to the menu
         * @param column column relative to the menu
         * @return true for an enabled item awaiting release
         */
        @Override
        public boolean press(int row, int column) {
            cancelPress();
            if (!open) {
                open();
                return false;
            }
            int target = target(row, column);
            if (target < 0) {
                return false;
            }
            pressed = enabled(items.get(target).command) ? target : -1;
            select(target);
            return open && pressed >= 0;
        }

        /**
         * Activates only the original item on release over that item.
         *
         * @param row row relative to the menu
         * @param column column relative to the menu
         */
        @Override
        public void release(int row, int column) {
            boolean activate = open && pressed >= 0 && pressed == target(row, column) && pressed == index;
            cancelPress();
            if (activate) {
                handle(new Input(Key.ENTER));
            }
        }

        /** Discards a pending pointer activation and retains the highlight. */
        @Override
        public void cancelPress() {
            if (pressed >= 0) {
                pressed = -1;
                reveal();
            }
        }

        /**
         * Moves the highlight in the open menu and dismisses any submenu.
         *
         * @param direction -1 for up or 1 for down
         * @return true while the menu is open
         */
        @Override
        public boolean scroll(int direction) {
            if (!open) {
                return false;
            }
            dismissChild();
            int previous = index;
            if (direction != 0) {
                move(Integer.signum(direction));
            }
            highlight(previous);
            return true;
        }

        /**
         * Dismisses the menu and its submenus when focus leaves.
         * The next activation starts with the menu closed.
         */
        @Override
        public void blur() {
            dismiss();
        }

        void dismiss() {
            dismissChild();
            cancelPress();
            if (open) {
                open = false;
                notifyListeners(Kind.CLOSED, items.get(index).command);
            }
        }
    }
}
