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
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.render.GlyphSet.Role;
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
        return canvas.focused() && (!canvas.color() || !canvas.legacy()) ? canvas.glyph(Role.FOCUS) : " ";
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
        return new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                int width = canvas.box().width();
                if (canvas.visible(0, 0, width)) {
                    if (canvas.legacy() || canvas.clippedLeft() > 0) {
                        canvas.label(label);
                    } else {
                        canvas.display(0, 0, width, "displayLabel").text(0, label);
                    }
                }
            }
        };
    }

    /**
     * Displays a single line with optional grapheme-safe truncation.
     *
     * @param value current text
     * @param ellipsis reserve the last cell for a truncation marker
     * @return passive text
     */
    public static View text(Supplier<String> value, boolean ellipsis) {
        Objects.requireNonNull(value);
        if (!ellipsis) {
            return text(value);
        }
        return new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                int width = canvas.box().width();
                if (canvas.visible(0, 0, width)) {
                    String source = value.get();
                    int offset = canvas.clippedLeft();
                    if (Editor.cells(source, canvas.ascii()) > width + offset) {
                        canvas.prefixText(source, width - 1);
                        canvas.text(0, width - 1, canvas.glyph(Role.DIALOG));
                    } else {
                        canvas.label(source);
                    }
                }
            }
        };
    }

    /**
     * Links a non-traversable caption to a focus target in the same tree.
     * A tilde marks one ASCII mnemonic and a doubled tilde displays a literal tilde.
     * Clicking the caption or pressing its Alt shortcut requests focus only.
     * A missing or replaced target leaves this attachment inert.
     *
     * @param label caption of one to 128 UTF-16 units including markup
     * @param targetId stable ID of the intended control
     * @return a label for one scoped attachment
     * @throws IllegalArgumentException for invalid markup or captions
     * @throws NullPointerException for a null argument
     */
    public static View label(String label, String targetId) {
        return new LinkedLabel(Menu.Caption.link(caption(label)), caption(targetId));
    }

    static final class LinkedLabel implements View {
        final Menu.Caption caption;
        final String targetId;
        final View display;
        Observation.Target target;

        LinkedLabel(Menu.Caption caption, String targetId) {
            this.caption = caption;
            this.targetId = targetId;
            display = label(caption.text());
        }

        @Override public boolean focusable() {
            return false;
        }

        @Override public void paint(Canvas canvas) {
            display.paint(canvas);
            caption.mark(canvas, -canvas.clippedLeft(), canvas.box().width());
        }
    }

    /**
     * Interprets tilde markup in a detached form control's caption once.
     * The marked Alt letter requests focus without changing the value.
     * Existing captions remain literal until this method is called.
     *
     * @param <T> concrete control type
     * @param control field, check, choice or numeric control
     * @return the same control with its display caption resolved
     * @throws IllegalArgumentException for an unsupported control or invalid markup
     * @throws IllegalStateException for an attached or previously marked control
     * @throws NullPointerException for a null control
     */
    public static <T extends View> T mnemonic(T control) {
        String text = switch (Objects.requireNonNull(control)) {
            case Field field -> field.label;
            case Check check -> check.label;
            case Choice choice -> choice.label;
            case NumberField number -> number.label;
            default -> throw new IllegalArgumentException("Expected a form control");
        };
        ControlEvents events = ControlEvents.of(control);
        if (events.target() != null || events.caption != null) {
            throw new IllegalStateException("Expected an unmarked detached control");
        }
        events.caption = Menu.Caption.link(text);
        String visible = events.caption.text();
        switch (control) {
            case Field field -> {
                field.label = visible;
                field.cachedLabel = 0;
            }
            case Check check -> check.label = visible;
            case Choice choice -> {
                choice.label = visible;
                choice.cachedLabel = 0;
            }
            case NumberField number -> {
                number.label = visible;
                number.promptWidth = Editor.cells(visible, number.ascii) + 15;
            }
            default -> throw new IllegalStateException();
        }
        return control;
    }

    static Menu.Caption mnemonicOf(View view) {
        if (view == null) {
            return null;
        }
        if (view instanceof LinkedLabel link) {
            return link.caption;
        }
        if (view instanceof Button button) {
            return button.caption();
        }
        ControlEvents events = ControlEvents.of(view);
        return events == null ? null : events.caption;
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
     * Describes the meaning of a status reading. A stale reading and an unknown reading represent different
     * degrees of certainty.
     */
    public enum Status {
        /**
         * Completed. The operation reached a successful outcome.
         */
        OK,
        /**
         * Attention required. The reading warrants attention while remaining available.
         */
        WARNING,
        /**
         * Failed. The source reports an unsuccessful operation.
         */
        ERROR,
        /**
         * Informational. The message supplies context without signaling a failure.
         */
        INFO,
        /**
         * Inactive. The operation is inactive and can resume later.
         */
        IDLE,
        /**
         * Out of date. The last known reading is still available but may be outdated.
         */
        STALE,
        /**
         * No authoritative reading. The source cannot supply a reliable reading.
         */
        UNKNOWN
    }

    /**
     * Displays a status symbol and readable state.
     *
     * @param state current state
     * @param message current description
     * @return passive status
     */
    public static View status(Status state, Supplier<String> message) {
        Objects.requireNonNull(message);
        return new StatusText(message, Objects.requireNonNull(state));
    }

    /**
     * Displays a current status with a textual status cue.
     *
     * @param value non-null status supplier, up to 4088 UTF-16 units
     * @return noninteractive status view
     * @throws NullPointerException for a null status supplier
     */
    public static View status(Supplier<String> value) {
        return new StatusText(Objects.requireNonNull(value), null);
    }

    static final class StatusText implements View {
        private final Supplier<String> value;
        Messages messages = UiOptions.DEFAULT.messages();

        private final Status state;

        StatusText(Supplier<String> value, Status state) {
            this.value = value;
            this.state = state;
        }

        @Override public boolean focusable() {
            return false;
        }

        @Override public void paint(Canvas canvas) {
            int width = canvas.box().width();
            if (canvas.visible(0, 0, width)) {
                if (state != null) {
                    Role role = switch (state) {
                        case OK -> Role.STATUS_OK;
                        case WARNING, STALE -> Role.STATUS_WARNING;
                        case ERROR -> Role.STATUS_ERROR;
                        case INFO -> Role.STATUS_INFO;
                        case IDLE, UNKNOWN -> Role.STATUS_IDLE;
                    };
                    String style = switch (state) {
                        case ERROR -> "displayError";
                        case WARNING, STALE -> "secondaryBar";
                        default -> "bar";
                    };
                    String text = canvas.glyph(role) + " " + messages.text("status." + state.name()) + " " + value.get();
                    canvas.display(0, 0, width, style).text(0, text);
                    return;
                }
                String message = messages.format("data.label", value.get());
                if (canvas.legacy() || canvas.clippedLeft() > 0) {
                    canvas.label(message);
                } else {
                    canvas.display(0, 0, width, "bar").text(0, message);
                }
            }
        }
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
        return value(label, value, "");
    }

    /**
     * Displays a labelled reading with optional units.
     *
     * @param label caption
     * @param value current reading
     * @param units unit suffix or empty string
     * @return passive reading
     */
    public static View value(String label, Supplier<String> value, String units) {
        caption(label);
        Objects.requireNonNull(value);
        if (!units.isEmpty()) {
            caption(units);
        }
        return new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                int width = canvas.box().width();
                if (!canvas.visible(0, 0, width)) {
                    return;
                }
                String reading = String.valueOf(value.get());
                String suffix = units.isEmpty() ? "" : " " + units;
                String prefix = label + ": ";
                if (canvas.legacy() || canvas.clippedLeft() > 0) {
                    canvas.label(prefix + reading + suffix);
                    return;
                }
                int left = Editor.cells(prefix, canvas.ascii());
                int size = Editor.cells(reading, canvas.ascii());
                canvas.display(0, 0, width, "displayLabel").text(0, prefix);
                if (left < width) {
                    canvas.display(0, left, size, "bar").text(0, reading);
                    if (size < width - left) {
                        canvas.display(0, left + size, width - left - size, "displayLabel").text(0, suffix);
                    }
                }
            }
        };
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
        return busy(label, () -> true, label);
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
        return new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                int width = canvas.box().width();
                if (canvas.visible(0, 0, width)) {
                    if (!active.getAsBoolean()) {
                        canvas.label(ready);
                    } else if (canvas.legacy()) {
                        canvas.label("[...] " + label);
                    } else {
                        canvas.display(0, 0, width, "bar")
                                .text(0, "[...] " + label);
                    }
                }
            }
        };
    }

    /**
     * Creates a horizontal rule.
     *
     * @return noninteractive horizontal separator
     */
    public static View separator() {
        return separator(Rule.THIN, "");
    }

    /**
     * Selects the weight or pattern of a separator. The glyph catalogue determines the available stroke
     * shapes.
     */
    public enum Rule {
        /**
         * Single rule. A single stroke separates the adjacent regions.
         */
        THIN,
        /**
         * Heavy rule. The heavier stroke emphasizes the division between regions.
         */
        HEAVY,
        /**
         * Broken rule. The interrupted stroke provides a lighter boundary where supported.
         */
        DASHED
    }

    /**
     * Creates a decorative rule with an optional caption.
     *
     * @param rule style
     * @param title caption or empty string
     * @return passive separator
     */
    public static View separator(Rule rule, String title) {
        Role role = switch (rule) {
            case THIN -> Role.SEPARATOR;
            case HEAVY -> Role.HEAVY_SEPARATOR;
            case DASHED -> Role.DASHED_SEPARATOR;
        };
        if (!title.isEmpty()) {
            caption(title);
        }
        return new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                int width = canvas.box().width();
                Canvas line = canvas.legacy() ? canvas : canvas.display(0, 0, width, "displayLabel");
                line.repeat(0, 0, width, canvas.glyph(role));
                if (!title.isEmpty()) {
                    int length = Editor.cells(title, canvas.ascii());
                    line.text(0, Math.max(0, (width - length - 2) / 2), " " + title + " ");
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
    public static View statusBar(Map<Command, String> commands) {
        LinkedHashMap<Command, String> items = new LinkedHashMap<>(commands);
        if (items.isEmpty() || items.size() > 64) {
            throw new IllegalArgumentException("Expected 1–64 status commands");
        }
        items.values().forEach(Controls::caption);
        return new ProfiledView() {
            private final Invocation invocation = new Invocation();

            @Override public Invocation invocation() {
                return invocation;
            }
            private int width;
            private boolean ascii;

            @Override public void asciiLayout(boolean ascii) {
                this.ascii = ascii;
            }

            @Override
            public boolean focusable() {
                return false;
            }

            @Override
            public void update(org.egothor.savrita.layout.Rect box) {
                width = box.width();
            }

            private int size(Command command) {
                return Editor.cells(items.get(command), ascii) + Editor.cells(command.displayLabel(), ascii) + 3;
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
                    line.shortcut(items.get(item), item.displayLabel(), enabled);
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
                        return invocation.invoke(Observation.Surface.STATUS, item, Observation.Cause.POINTER);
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

    /**
     * Specifies the axis along which a command bar lays out its faces. The orientation also determines the
     * order of the visible positions.
     */
    public enum Orientation {
        /**
         * One row, from left to right. The next face occupies the position to the right.
         */
        HORIZONTAL,
        /**
         * One column, from top to bottom. The next face occupies the position below.
         */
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

    /**
     * Groups commands in a single UI-owned view. Observers can follow selection independently of command
     * execution.
     */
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

        /**
         * Observes completed, denied, failed and cancelled attempts on a built-in bar.
         * The action bar reports routed outcomes, including cancellation of an outstanding press. Selection
         * is independent. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener owner-thread observer, with no initial replay
         * @return scoped removal handle
         * @throws UnsupportedOperationException for an external bar without observation support
         */
        default Observation.Subscription observeActivation(Consumer<Observation.Activation> listener) {
            throw new UnsupportedOperationException("Activation observation unavailable");
        }
    }

    private interface ProfiledView extends View, Profiled, Invocation.Source {}

    interface ManagedBar extends ActionBar, Profiled, Invocation.Source {
        void defaultCommand(Command command);

        @Override
        default boolean handleDefaultEnter() {
            return handle(new Input(Key.ENTER));
        }
    }

    /**
     * Creates a compact single-line command bar. Arrows cycle through enabled
     * actions and Space invokes the current command. Enter invokes the selected command. The current action is kept visible in narrow layouts.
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
        return actionBar(commands, orientation, sideCells, Map.of());
    }

    /**
     * Creates a command bar with separately styled shortcut hints. Hints do not bind keys.
     * With the bar focused, Alt and a marked command letter select and invoke that command.
     *
     * @param commands one to 64 commands with distinct IDs and mnemonic letters
     * @param orientation horizontal row or vertical column
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @param hints optional key designations for commands in the bar, each one to 128 UTF-16 units
     * @return navigable action bar with a snapshot of the hints
     * @throws IllegalArgumentException for invalid actions, duplicate letters, invalid side width or unknown hints
     * @throws NullPointerException for a null argument, command or hint
     */
    public static ActionBar actionBar(List<Command> commands, Orientation orientation, int sideCells,
                                      Map<Command, String> hints) {
        Button.checkedSideCells(sideCells);
        boolean vertical = Objects.requireNonNull(orientation) == Orientation.VERTICAL;
        List<Command> items = new Group("Commands", commands).commands();
        Map<Command, String> shortcuts = Map.copyOf(hints);
        if (!items.containsAll(shortcuts.keySet())) {
            throw new IllegalArgumentException("Unknown action bar shortcut");
        }
        shortcuts.values().forEach(Controls::caption);
        HashSet<String> ids = new HashSet<>();
        Map<Character, Integer> letters = new HashMap<>();
        for (int position = 0; position < items.size(); position++) {
            Command item = items.get(position);
            if (!ids.add(item.id())) {
                throw new IllegalArgumentException("Duplicate command ID");
            }
            char letter = item.caption().key();
            if (letter != 0 && letters.putIfAbsent(letter, position) != null) {
                throw new IllegalArgumentException("Duplicate action bar mnemonic: " + letter);
            }
        }
        return new ManagedBar() {
            private final Invocation invocation = new Invocation();

            @Override public Invocation invocation() {
                return invocation;
            }

            @Override public Observation.Subscription observeActivation(Consumer<Observation.Activation> listener) {
                return invocation.observe(listener);
            }

            private boolean invoke(Command item, Observation.Cause origin) {
                return invocation.invoke(Observation.Surface.ACTION_BAR, item, origin);
            }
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
            private boolean ascii;

            @Override public void asciiLayout(boolean ascii) {
                this.ascii = ascii;
            }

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
                invocation.mutation();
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
                        Button.faceWidth(item, item == primary, sideCells, ascii, shortcuts.getOrDefault(item, "")))
                        .max().orElseThrow();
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
                            gap > 0 || i == items.size() - 1, i == index, Button.Variant.SECONDARY,
                            Button.Chrome.BRACKET, shortcuts.getOrDefault(item, ""));
                    offset += (vertical ? 1 : faceWidth) + gap;
                }
            }

            @Override
            public boolean handle(Input input) {
                if (!input.standard()) {
                    return false;
                }
                initializeSelection();
                switch (input.key()) {
                    case MNEMONIC -> {
                        Integer target = letters.get(input.text().charAt(0));
                        if (target == null) {
                            return false;
                        }
                        Command item = items.get(target);
                        if (item.enabled()) {
                            select(target);
                            invoke(item, Observation.Cause.KEYBOARD);
                        }
                    }
                    case LEFT, UP -> select(nextEnabled(index < 0 ? 0 : index, -1));
                    case RIGHT, DOWN -> select(nextEnabled(index, 1));
                    case HOME -> select(nextEnabled(-1, 1));
                    case END -> select(nextEnabled(0, -1));
                    case ENTER -> selected().ifPresent(item -> invoke(item, Observation.Cause.KEYBOARD));
                    case TEXT -> {
                        if (!input.space()) {
                            return false;
                        }
                        selected().ifPresent(item -> invoke(item, Observation.Cause.KEYBOARD));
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
                return invoke(items.get(target), Observation.Cause.POINTER);
            }

            @Override
            public boolean press(int row, int column) {
                invocation.mutation();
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
                invocation.mutation();
                int target = pressed;
                pressed = -1;
                armed = false;
                if (target >= 0 && target == target(row, column)) {
                    invoke(items.get(target), Observation.Cause.POINTER);
                } else if (target >= 0) {
                    invocation.cancelled(Observation.Surface.ACTION_BAR, items.get(target), Observation.Cause.POINTER);
                }
            }

            @Override
            public void cancelPress() {
                invocation.mutation();
                int prior = pressed;
                pressed = -1;
                armed = false;
                if (prior >= 0) {
                    invocation.cancelled(Observation.Surface.ACTION_BAR, items.get(prior), Observation.Cause.POINTER);
                }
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
    public static class Check implements View, BooleanValue {
        final ControlEvents events = new ControlEvents();
        private Delivery.Signal<Observation.BooleanChange> changes;

        @Override public Observation.Subscription observeBoolean(Consumer<Observation.BooleanChange> listener) {
            if (changes == null) {
                changes = events.signal();
            }
            return changes.subscribe(listener);
        }

        private String label;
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
         * Observes local enablement independently of the checked value and ancestor state.
         * The event describes local enabled and read-only flags. Observe the root for effective ancestor
         * availability. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener owner-thread observer without replay
         * @return scoped removal handle
         */
        public Observation.Subscription observeAccess(Consumer<Observation.Access> listener) {
            return events.observeAccess(listener);
        }

        /**
         * Sets whether the checkbox can receive focus and toggle.
         *
         * @param enabled current availability
         */
        public void enabled(boolean enabled) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                boolean changed = this.enabled != enabled;
                this.enabled = enabled;
                invalidate.run();
                if (changed) {
                    events.access(enabled, false);
                }
            } finally {
                events.end(prior);
            }
        }

        /**
         * Sets the current local value, including when disabled.
         *
         * @param checked new value
         */
        public void checked(boolean checked) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                boolean previous = this.checked;
                this.checked = checked;
                invalidate.run();
                if (previous != checked) {
                    if (changes != null && changes.active()) {
                        changes.emit(new Observation.BooleanChange(this, events.target(), previous, checked, events.cause()));
                    }
                    events.changed();
                }
            } finally {
                events.end(prior);
            }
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
        @Override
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
            boolean active = enabled && !canvas.disabled();
            if (canvas.legacy()) {
                canvas.text(0, (active ? marker(canvas) : "-") + (checked ? "[x] " : "[ ] ") + label);
                events.mark(canvas, 5, canvas.box().width());
                return;
            }
            String state = !active ? "disabled" : canvas.focused() ? checked ? "focus selected" : "focus"
                    : checked ? "selected" : "";
            canvas.text(0, active ? marker(canvas) : "-");
            canvas.strip(0, 1, 1, "checkMark", state).text(0, canvas.glyph(checked ? Role.CHECKED : Role.CHECK_EMPTY));
            canvas.text(0, 2, " " + label);
            events.mark(canvas, 3, canvas.box().width());
        }

        /**
         * Toggles the checkbox on Enter or Space while enabled.
         *
         * @param input focused keyboard or text event
         * @return true if the value changed
         */
        @Override
        public boolean handle(Input input) {
            if (!input.standard() || !enabled || input.key() != Key.ENTER && !input.space()) {
                return false;
            }
            return toggle(Observation.Cause.KEYBOARD);
        }

        @Override public boolean hit(int row, int column) {
            Observation.Cause prior = events.begin(Observation.Cause.POINTER);
            try {
                return handle(new Input(Key.ENTER));
            } finally {
                events.end(prior);
            }
        }

        private boolean toggle(Observation.Cause cause) {
            Observation.Cause prior = events.begin(cause);
            try {
                checked(!checked());
                return true;
            } finally {
                events.end(prior);
            }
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
     * Creates a confidential field with mutable storage and masked display.
     * Use the secret operations for all access. The ordinary String methods reject it.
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
    public static class Field implements View, Profiled {
        final ControlEvents events = new ControlEvents();
        private final EditEvents edits;
        private String placeholder = "";
        private int alignment;
        private boolean modern;
        private int valueRow;
        private int markerOffset;
        private int lineWidth;
        private boolean focused;

        /**
         * Reads ordinary text capability, rejecting confidential fields.
         *
         * @return ordinary text capability, rejecting confidential fields
         */
        public TextChanges textChanges() {
            return edits.ordinary();
        }

        /**
         * Exposes a confidential field's redacted channel. The callback
         * cannot retrieve contents, caret coordinates or input length.
         * Ordinary editors use textChanges instead.
         *
         * @return the existing redacted capability
         * @throws IllegalStateException for an ordinary field
         */
        public SecretChanges secretChanges() {
            return edits.redacted();
        }

        /**
         * Observes validation and rejected edits without input data.
         * The event carries safe validity and rejection flags. It excludes the rejected input and error
         * text. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener observer
         * @return scoped registration
         */
        public Observation.Subscription observeValidation(Consumer<Observation.Validation> listener) {
            return edits.validation(listener);
        }

        /**
         * Observes local availability and read-only transitions.
         * The event describes local enabled and read-only flags. Observe the root for effective ancestor
         * availability. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener observer
         * @return scoped registration
         */
        public Observation.Subscription observeAccess(Consumer<Observation.Access> listener) {
            return events.observeAccess(listener);
        }

        /**
         * Changes the prompt displayed in an empty, unfocused modern field.
         * The prompt is public display text and never becomes the value.
         *
         * @param hint empty-field prompt
         */
        public void placeholder(String hint) {
            placeholder = caption(hint);
            invalidate.run();
        }

        /**
         * Overrides shared prompt alignment in terminal cells. Zero restores
         * automatic sizing. The actual allocation may clip the prompt.
         *
         * @param cells requested label width, zero for automatic sizing
         */
        public void labelWidth(int cells) {
            if (cells < 0 || cells > 4096) {
                throw new IllegalArgumentException("Invalid label width");
            }
            alignment = cells;
            invalidate.run();
        }

        private int cachedLabel;
        private boolean narrowLabel;

        int promptWidth(boolean narrow) {
            if (alignment > 0) {
                return alignment;
            }
            if (cachedLabel == 0 || narrow != narrowLabel) {
                cachedLabel = Editor.cells(label, narrow) + 3;
                narrowLabel = narrow;
            }
            return cachedLabel;
        }

        void presentation(boolean modern, int shared) {
            this.modern = modern;
            sharedWidth = shared;
        }

        private int sharedWidth;

        private int requestedLabelWidth() {
            return alignment > 0 ? alignment : sharedWidth > 0 ? sharedWidth : promptWidth(ascii);
        }

        private int aligned(int width) {
            return Math.min(requestedLabelWidth(), width / 2);
        }

        private String label;
        private final boolean masked;
        private final Editor editor;

        void editorMessages(Messages messages) {
            if (editor != null) {
                editor.messages = messages;
            }
        }
        private boolean enabled = true;
        private boolean readOnly;
        private int labelWidth;
        private boolean ascii;

        @Override public void asciiLayout(boolean ascii) {
            this.ascii = ascii;
        }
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
            if (masked && multiline) {
                throw new IllegalArgumentException("Confidential fields are single-line");
            }
            editor = new Editor(multiline, masked);
            edits = new EditEvents(events, editor, masked);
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
            access(enabled, readOnly);
        }

        /**
         * Allows inspection without editing.
         *
         * @param readOnly true to prevent user edits
         */
        public void readOnly(boolean readOnly) {
            access(enabled, readOnly);
        }

        private void access(boolean enabled, boolean readOnly) {
            if (this.enabled == enabled && this.readOnly == readOnly) {
                return;
            }
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                this.enabled = enabled;
                this.readOnly = readOnly;
                invalidate.run();
                events.access(enabled, readOnly);
            } finally {
                events.end(prior);
            }
        }

        /**
         * Sets the current application diagnostic. Masked fields display a generic
         * error indicator to avoid disclosing a secret embedded in a message.
         *
         * @param message nonblank caption or null to clear
         * @throws IllegalArgumentException for a blank or overlong message
         */
        public void validation(String message) {
            String next = message == null ? null : masked ? events.messages.text("validation.invalid") : caption(message);
            if (!Objects.equals(next, validation)) {
                Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
                try {
                    validation = next;
                    invalidate.run();
                    edits.validate(next != null, false);
                } finally {
                    events.end(prior);
                }
            }
        }

        /**
         * Sets the hard capacity on the owner thread. The default is 128 UTF-16
         * units. A supplementary character takes two units and a line feed in
         * a multiline editor takes one. The limit applies to the complete
         * replacement or insertion, including paste and confidential input.
         * Changing capacity never truncates text or emits a value change.
         * Configure it before capturing form baselines so every saved value fits.
         *
         * @param units maximum accepted length from 1 through 128
         * @throws IllegalArgumentException outside that range or below the occupied length
         * @throws IllegalStateException outside the owning thread or at the observer mutation limit
         */
        public final void maxLength(int units) {
            events.delivery().mutation();
            editor.maxLength(units);
        }

        /**
         * Reports the display policy for a temporary secret.
         *
         * @return true if the control masks its value and diagnostics
         */
        public final boolean masked() {
            return masked;
        }

        Editor clipboardEditor() {
            return enabled && !masked ? editor : null;
        }

        boolean clipboardWritable() {
            return !masked && enabled && !readOnly;
        }

        boolean clipboardEdit(String text) {
            if (clipboardEditor() == null || text != null && !clipboardWritable()) {
                return false;
            }
            return edit(events.cause(), () -> {
                long previous = editor.revision();
                boolean accepted = editor.clipboardEdit(text);
                clearDiagnostic(previous);
                reveal = true;
                invalidate.run();
                return accepted;
            });
        }

        private void confidential() {
            events.delivery().check();
            if (!masked) {
                throw new IllegalStateException("Expected a confidential field");
            }
        }

        /**
         * Replaces a confidential value on the owner thread. The field copies
         * the supplied units and destroys the old contents. The caller retains
         * ownership of the input and should erase it in a finally block.
         * A changed value emits one redacted change. Equal input only resets
         * the caret and any rejected-edit warning.
         *
         * @param units single-line input within the configured UTF-16 limit
         * @throws IllegalStateException for an ordinary field or wrong thread
         * @throws IllegalArgumentException for line breaks or excessive length
         * @throws NullPointerException for null input
         */
        public final void setSecret(char[] units) {
            confidential();
            edit(Observation.Cause.PROGRAMMATIC, () -> {
                editor.setSecret(units);
                invalidate.run();
                return true;
            });
        }

        /**
         * Copies the confidential value on the owner thread. The returned array
         * belongs to the caller, including after field replacement or disposal.
         * Erase it with Arrays.fill in a finally block after the last use.
         *
         * @return an independent array of exactly the occupied UTF-16 units
         * @throws IllegalStateException for an ordinary field or wrong thread
         */
        public final char[] copySecret() {
            confidential();
            return editor.copySecret();
        }

        /**
         * Erases the current confidential value. Repeated clearing does not
         * emit a second value change. Registered forms keep their own baseline
         * until reset or disposal.
         *
         * @throws IllegalStateException for an ordinary field or wrong thread
         */
        public final void clearSecret() {
            setSecret(new char[0]);
        }

        boolean matchesSecret(char[] snapshot) {
            confidential();
            return editor.matches(snapshot);
        }

        void insertSecret(char[] units) {
            confidential();
            if (enabled && !readOnly) {
                edit(Observation.Cause.KEYBOARD, () -> {
                    long previous = editor.revision();
                    editor.insertSecret(units);
                    clearDiagnostic(previous);
                    return true;
                });
            }
        }

        /**
         * Destroys the editor's owned confidential storage on disposal.
         * Root retires subscriptions and form baselines during detachment.
         * Disposal does not publish an editing event.
         */
        @Override public void close() {
            if (masked) {
                confidential();
                events.detach();
                editor.destroy();
            }
        }

        /**
         * Reads the ordinary field value. Confidential values require explicit
         * copying into a mutable array with caller-managed lifetime.
         *
         * @return ordinary text
         * @throws IllegalStateException for a confidential field
         */
        public String value() {
            if (masked) {
                throw new IllegalStateException("Use copySecret");
            }
            return editor.value;
        }

        /**
         * Replaces the text and moves the insertion mark to the end.
         *
         * @param value non-null text within the configured limit, with LF permitted for multiline fields
         * @throws IllegalArgumentException for invalid line breaks or excessive length
         * @throws IllegalStateException for a confidential field
         */
        public void value(String value) {
            if (masked) {
                throw new IllegalStateException("Use setSecret");
            }
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                EditEvents.Before before = edits.before(top, left);
                String previous = editor.value;
                boolean warned = editor.warning != null;
                editor.set(value);
                top = 0;
                left = !scrollbars && !masked ? editor.viewport(lineWidth, ascii, focused) : 0;
                reveal = false;
                invalidate.run();
                edits.after(before, !previous.equals(editor.value), top, left);
                events.clipboardChanged();
                if (warned) {
                    edits.validate(validation != null, false);
                }
            } finally {
                events.end(prior);
            }
        }

        /**
         * Recalculates the multiline viewport and reveals the caret after edits.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            if (!scrollbars && masked) {
                return;
            }
            Observation.Cause prior = events.begin(Observation.Cause.LAYOUT);
            try {
                EditEvents.Before before = edits.before(top, left);
                if (scrollbars) {
                    updateMemo(box);
                } else {
                    int width = box.width();
                    boolean compact = modern && box.height() > 1 && width < requestedLabelWidth() + 4;
                    lineWidth = compact ? width : width - aligned(width);
                    left = editor.viewport(lineWidth, ascii, focused);
                }
                edits.after(before, false, top, left);
            } finally {
                events.end(prior);
            }
        }

        private void updateMemo(org.egothor.savrita.layout.Rect box) {
            int height = box.height() - (modern && box.height() >= 4 || validation != null || editor.warning != null ? 1 : 0);
            labelWidth = modern ? aligned(box.width()) : Math.min(Editor.cells(label, ascii) + 3, box.width() / 2);
            rows = Math.max(0, height - 1);
            columns = Math.max(0, box.width() - labelWidth - 1);
            verticalMax = Math.max(0, editor.lineCount() - rows);
            horizontalMax = Math.max(0, Math.max(editor.longestLine(ascii),
                    editor.cursorColumn(ascii) + editor.caretWidth(ascii)) - columns);
            if (reveal && rows > 0 && columns > 0) {
                top = Math.clamp(top, Math.max(0, editor.cursorRow() - rows + 1), editor.cursorRow());
                left = Math.clamp(left, Math.max(0, editor.cursorColumn(ascii) - columns + editor.caretWidth(ascii)), editor.cursorColumn(ascii));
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
            modern = !canvas.legacy();
            focused = canvas.focused();
            valueRow = 0;
            markerOffset = 0;
            String message = editor.warning == null ? validation : masked ? events.messages.text("validation.invalid") : editor.warning;
            if (modern && height >= (scrollbars ? 4 : 2) && message == null
                    && (scrollbars || width >= requestedLabelWidth() + 4 || height > 2)) {
                height--;
            }
            if (message != null) {
                String error = (height == 1 ? prompt : "") + "! " + message;
                if (canvas.legacy()) {
                    canvas.state(height - 1, error, "error");
                } else {
                    canvas.strip(height - 1, 0, width, "fieldError", "error").text(0, error);
                }
                height--;
            }
            if (height == 0) {
                events.mark(canvas, enabled && !readOnly ? 1 : 2, width);
                return;
            }
            if (scrollbars && height >= 3 && columns > 1) {
                paintMemo(canvas, prompt);
                return;
            }
            labelWidth = modern ? aligned(width) : Math.min(Editor.cells(prompt, canvas.ascii()), width / 2);
            if (modern && height > 1 && width < requestedLabelWidth() + 4) {
                canvas.strip(0, 0, width, "fieldLabel", "").text(0, prompt);
                valueRow = 1;
                height--;
                labelWidth = 0;
            }
            if (canvas.legacy()) {
                canvas.text(0, 0, labelWidth, prompt);
            } else {
                String state = !enabled ? "disabled" : readOnly ? "readOnly" : canvas.focused() ? "focus" : "";
                canvas.strip(0, 0, labelWidth, "fieldLabel", state).text(0, prompt);
            }
            events.mark(canvas, enabled && !readOnly ? 1 : 2, valueRow == 1 ? width : labelWidth);
            boolean hint = modern && editor.empty() && !placeholder.isEmpty() && !canvas.focused();
            String[] lines;
            if (hint) {
                lines = new String[] {" " + placeholder};
            } else if (!scrollbars) {
                lines = new String[] {editor.line(canvas, width - labelWidth, masked)};
                markerOffset = editor.leftMarker();
            } else {
                lines = editor.lines(height, width - labelWidth, canvas.ascii() || masked, masked, canvas.focused());
            }
            for (int row = 0; row < lines.length && lines[row] != null; row++) {
                String line = masked && !hint ? lines[row].replace("*", canvas.glyph(Role.PASSWORD)) : lines[row];
                if (canvas.legacy()) {
                    canvas.text(row, labelWidth, line);
                    editor.paintSelection(canvas, row, labelWidth + markerOffset, row);
                    if (canvas.focused() && editor.caretRow(row)) {
                        canvas.caret(row, labelWidth + markerOffset + editor.caretColumn());
                    }
                } else {
                    String state = !enabled ? "disabled" : readOnly ? "readOnly" : canvas.focused() ? "focus" : "";
                    View.Canvas target = canvas.strip(row + valueRow, labelWidth, width - labelWidth,
                            hint ? "fieldPlaceholder" : "fieldValue", state);
                    target.text(0, 0, hint ? Math.max(0, width - labelWidth - 1) : width - labelWidth, line);
                    editor.paintSelection(target, 0, markerOffset, row);
                    if (!hint && editor.caretRow(row)) {
                        target.caret(0, markerOffset + editor.caretColumn());
                    }
                }
            }
        }

        private void paintMemo(Canvas canvas, String prompt) {
            ScrollBar.TrackInk inks = canvas.scrollInk();
            if (modern) {
                canvas.strip(0, 0, labelWidth, "fieldLabel", "").text(0, prompt);
            } else {
                canvas.text(0, 0, labelWidth, prompt);
            }
            events.mark(canvas, enabled && !readOnly ? 1 : 2, labelWidth);
            for (int row = 0; row < rows; row++) {
                if ((modern || top + row < editor.lineCount()) && canvas.visible(row, labelWidth, columns)) {
                    View.Canvas line = canvas.strip(row, labelWidth, columns, "memo",
                            !modern ? "" : !enabled ? "disabled" : readOnly ? "readOnly" : canvas.focused() ? "focus" : "");
                    if (top + row < editor.lineCount()) {
                        line.text(0, -left, editor.memoLine(top + row));
                        editor.paintMemoSelection(line, top + row, left, canvas.ascii());
                        if (top + row == editor.cursorRow()) {
                            line.caret(0, editor.cursorColumn(canvas.ascii()) - left);
                        }
                    }
                }
                track(canvas, inks, false, row, labelWidth + columns, row, rows, top, verticalMax);
            }
            for (int column = 0; column < columns; column++) {
                track(canvas, inks, true, rows, labelWidth + column, column, columns, left, horizontalMax);
            }
        }

        private static void track(Canvas canvas, ScrollBar.TrackInk inks, boolean horizontal, int y, int x,
                                  int cell, int length, int offset, int maximum) {
            if (!canvas.visible(y, x, 1)) {
                return;
            }
            int thumb = ScrollBar.thumbSize(length, length, length + maximum);
            int start = ScrollBar.thumbStart(length - thumb, offset, maximum);
            boolean selected = maximum > 0 && cell >= start && cell < start + thumb;
            String glyph = maximum == 0 ? " " : canvas.track(horizontal, cell, start, start + thumb);
            canvas.scrollCell(y, x, glyph, inks.cell(selected));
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
            return edit(Observation.Cause.POINTER, () -> {
                int next = Math.clamp(top + Integer.signum(direction), 0, verticalMax);
                boolean moved = next != top;
                top = next;
                return moved;
            });
        }

        /**
         * Moves the captured scrollbar to the pointer position.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         */
        @Override
        public void drag(int row, int column) {
            edit(Observation.Cause.POINTER, () -> {
                if (dragging == 's') {
                    placeCaret(row, column);
                    invalidate.run();
                } else {
                    dragTrack(row, column);
                }
                return true;
            });
        }

        private void dragTrack(int row, int column) {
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
            if (!input.standard()) {
                return false;
            }
            if (masked && (input.key() == Key.TEXT || input.key() == Key.PASTE_TEXT)) {
                throw new IllegalArgumentException("Use confidential input");
            }
            return enabled && edit(Observation.Cause.KEYBOARD, () -> handleEdit(input));
        }

        private boolean edit(Observation.Cause cause, BooleanSupplier action) {
            Observation.Cause prior = events.begin(cause);
            try {
                EditEvents.Before before = edits.before(top, left);
                long previous = editor.revision();
                String warning = editor.warning;
                boolean handled = action.getAsBoolean();
                if (!scrollbars && !masked) {
                    left = editor.viewport(lineWidth, ascii, focused);
                }
                edits.after(before, previous != editor.revision(), top, left);
                events.clipboardChanged();
                if (!Objects.equals(warning, editor.warning) || cause == Observation.Cause.KEYBOARD && editor.rejected()) {
                    edits.validate(validation != null || editor.warning != null, editor.rejected());
                }
                return handled;
            } finally {
                events.end(prior);
            }
        }

        private boolean handleEdit(Input input) {
            editor.resetRejection();
            if (scrollbars && rows >= 2 && (input.key() == Key.PAGE_UP || input.key() == Key.PAGE_DOWN)) {
                top = Math.clamp(top + (input.key() == Key.PAGE_UP ? -rows : rows), 0, verticalMax);
                return true;
            }
            reveal = true;
            if (readOnly) {
                return switch (input.key()) {
                    case LEFT, RIGHT, HOME, END, UP, DOWN -> editor.edit(input);
                    case TEXT, PASTE_TEXT, DELETE, BACKSPACE, PASTE_LIMIT -> true;
                    default -> false;
                };
            }
            long before = editor.revision();
            boolean handled = editor.edit(input);
            clearDiagnostic(before);
            return handled;
        }

        private void clearDiagnostic(long before) {
            if (validation != null && before != editor.revision()) {
                validation = null;
                invalidate.run();
                if (editor.warning == null) {
                    edits.validate(false, false);
                }
            }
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
            return enabled && edit(Observation.Cause.POINTER, () -> place(row, column));
        }

        private boolean place(int row, int column) {
            dragging = 0;
            if (!scrollbars && row == valueRow && editor.navigateMarker(column - labelWidth)) {
                invalidate.run();
                return true;
            }
            editor.clearSelection();
            if (scrollbars && rows >= 2 && columns > 1) {
                if (column == labelWidth + columns && row < rows) {
                    dragging = 'v';
                } else if (row == rows && column >= labelWidth) {
                    dragging = 'h';
                }
                dragTrack(row, column);
            }
            if (dragging == 0) {
                placeCaret(row, column);
                if (!masked) {
                    editor.startSelection();
                    dragging = 's';
                }
            }
            return true;
        }

        private void placeCaret(int row, int column) {
            if (scrollbars && rows >= 2 && columns > 1) {
                if (row >= 0 && row < rows) {
                    editor.memoPlace(top + row, left + Math.max(0, column - labelWidth), ascii);
                }
            } else {
                editor.place(row - valueRow, column - labelWidth - markerOffset);
            }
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
    public static class Choice implements View, SelectionChanges {
        final ControlEvents events = new ControlEvents();
        private final EditEvents edits;
        private Delivery.Signal<Observation.ChoiceChange> changes;
        private boolean modern;
        private int fieldWidth;
        private int fieldOffset;
        private int textLeft;
        private boolean ascii;
        private boolean fieldFocused;
        private int requestedWidth;

        /**
         * Sets a local label width for a combo field.
         *
         * @param cells requested cells or zero for shared alignment
         */
        public void labelWidth(int cells) {
            if (!combo() || cells < 0 || cells > 4096) {
                throw new IllegalArgumentException("Invalid combo label width");
            }
            requestedWidth = cells;
            invalidate.run();
        }
        private int markerOffset;
        private int sharedWidth;
        private boolean enabled = true;
        private String validation;
        private long popupSerial;
        private Suggestions suggestions;

        /**
         * Enables bounded asynchronous suggestions on a fresh editable combo.
         * Typing retains free text. Preview never commits a candidate. The
         * provider runs through the supplied session resources, with at most
         * 128 query units and 32 distinct single-line results of 128 units each.
         * Call on the owner thread before attachment. The session owns resources.
         *
         * @param resources controller used by the session
         * @param provider asynchronous source with authoritative retirement
         * @return this editable combo
         * @throws IllegalStateException for a noneditable, attached or already configured control
         * @throws NullPointerException for a null argument
         */
        public Choice suggest(org.egothor.savrita.data.Resources resources,
                              org.egothor.savrita.data.Source<String, List<String>> provider) {
            if (editor == null || suggestions != null || inputs != null || events.target() != null) {
                throw new IllegalStateException("Expected a fresh editable combo");
            }
            suggestions = new Suggestions(resources, provider);
            suggestions.reset();
            return this;
        }

        private final class Suggestions {
            private final org.egothor.savrita.data.Resources resources;
            private final org.egothor.savrita.data.Source<String, List<String>> provider;
            private org.egothor.savrita.data.Resources.Read<String, List<String>> read;
            private String state = "";
            private boolean pending;
            private long generation;
            private Messages messages = UiOptions.DEFAULT.messages();

            Suggestions(org.egothor.savrita.data.Resources resources,
                        org.egothor.savrita.data.Source<String, List<String>> provider) {
                this.resources = Objects.requireNonNull(resources);
                this.provider = Objects.requireNonNull(provider);
            }

            void reset() {
                if (read != null) {
                    read.dispose();
                    read = null;
                }
                pending = false;
                state = "";
                replaceOptions(List.of(" "));
                selected.clear();
            }

            void request(String query) {
                reset();
                if (query.isBlank()) {
                    return;
                }
                if (query.length() > 128) {
                    state = messages.text("suggestion.long");
                    return;
                }
                try {
                    read = resources.resource();
                    read.load(query, (text, context) -> {
                        org.egothor.savrita.data.Source.Work<List<String>> work = provider.load(text, context);
                        return new org.egothor.savrita.data.Source.Work<>(
                                work.result().thenApply(Suggestions::bounded), work.termination());
                    });
                    generation = read.generation();
                    pending = true;
                    state = messages.text("suggestion.pending");
                } catch (IllegalStateException unavailable) {
                    reset();
                    state = messages.text("suggestion.failed");
                }
            }

            private static List<String> bounded(List<String> values) {
                if (values.size() > 32) {
                    throw new IllegalArgumentException("Too many suggestions");
                }
                List<String> copy = List.copyOf(values);
                if (!copy.isEmpty()) {
                    validateOptions(copy, 1, Mode.EDITABLE);
                    for (String value : copy) {
                        if (value.codePoints().anyMatch(Character::isISOControl)) {
                            throw new IllegalArgumentException("Invalid suggestion");
                        }
                    }
                }
                return copy;
            }

            boolean stale() {
                if (read != null && (resources.closed() || read.generation() != generation)) {
                    reset();
                    invalidate.run();
                    return true;
                }
                return false;
            }

            void reconcile() {
                if (stale() || !pending) {
                    return;
                }
                org.egothor.savrita.data.Resources.Snapshot<List<String>> snapshot = read.snapshot();
                switch (snapshot.state()) {
                    case LOADING -> { return; }
                    case READY -> {
                        List<String> values = snapshot.value();
                        state = messages.text(values.isEmpty() ? "suggestion.empty" : "suggestion.ready");
                        if (!values.isEmpty()) {
                            replaceOptions(values);
                            selected.clear();
                        }
                    }
                    case IDLE, CANCELLED -> reset();
                    default -> state = messages.text("suggestion.failed");
                }
                pending = false;
            }
        }

        @Override public String highlight() {
            return options.get(index);
        }

        @Override public Set<String> committedOptions() {
            return Set.copyOf(ids());
        }

        @Override public Observation.Subscription observeSelection(Consumer<Observation.ChoiceChange> listener) {
            if (changes == null) {
                changes = events.signal();
            }
            return changes.subscribe(listener);
        }

        /**
         * Reads editable combo text capability.
         *
         * @return editable combo text capability
         */
        public TextChanges textChanges() {
            return edits.ordinary();
        }

        /**
         * Observes editable validation and rejected input.
         * The event carries safe validity and rejection flags. It excludes the rejected input and error
         * text. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener observer
         * @return scoped registration
         */
        public Observation.Subscription observeValidation(Consumer<Observation.Validation> listener) {
            edits.ordinary();
            return edits.validation(listener);
        }

        /**
         * Sets message.
         *
         * @param message editable error or null to clear
         */
        public void validation(String message) {
            edits.ordinary();
            String next = message == null ? null : caption(message);
            if (!Objects.equals(next, validation)) {
                Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
                try {
                    validation = next;
                    invalidate.run();
                    edits.validate(next != null, false);
                } finally {
                    events.end(prior);
                }
            }
        }

        /**
         * Observes local enablement after any open preview has been dismissed.
         * The event describes local enabled and read-only flags. Observe the root for effective ancestor
         * availability. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener owner-thread observer without replay
         * @return scoped removal handle
         */
        public Observation.Subscription observeAccess(Consumer<Observation.Access> listener) {
            return events.observeAccess(listener);
        }

        /**
         * Observes changes to the option range without reading or refreshing the option source.
         * A closed combo has zero visible rows.
         *
         * @param listener owner-thread observer without replay
         * @return scoped removal handle
         */
        public Observation.Subscription observeViewport(Consumer<Observation.ListViewportChange> listener) {
            int capacity = optionCapacity();
            return events.observeViewport(listener, firstOption(capacity), capacity, options.size());
        }

        private int optionCapacity() {
            return mode == Mode.INLINE ? 1 : combo() && !open ? 0 : height;
        }

        private int firstOption(int capacity) {
            return capacity == 0 ? 0 : mode == Mode.INLINE ? index : first;
        }

        private void reportViewport() {
            int capacity = optionCapacity();
            events.viewport(firstOption(capacity), capacity, options.size(), null);
        }

        /**
         * Changes local input eligibility. Disabling an open choice rolls
         * back its preview and closes the popup before reporting access.
         *
         * @param enabled whether this choice can receive focus and input
         */
        public void enabled(boolean enabled) {
            if (enabled != this.enabled) {
                Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
                try {
                    this.enabled = enabled;
                    if (!enabled) {
                        blur();
                    }
                    invalidate.run();
                    events.access(enabled, false);
                } finally {
                    events.end(prior);
                }
            }
        }

        @Override public boolean focusable() {
            return enabled;
        }

        private record Snapshot(String highlight, Set<String> selected, List<String> options, boolean open) {}

        private Set<String> ids() {
            Set<String> ids = new LinkedHashSet<>();
            for (int item : selected) {
                ids.add(options.get(item));
            }
            return ids;
        }

        private void notifyChange(Observation.ChoiceKind kind, String before, String after,
                                  Set<String> added, Set<String> removed, Observation.Dismissal reason) {
            changes.emit(new Observation.ChoiceChange(this, events.target(), popupSerial, kind, before, after, added, removed,
                    reason,
                    events.cause()));
        }

        private void notifyChange(Observation.ChoiceKind kind, String before, String after) {
            notifyChange(kind, before, after, Set.of(), Set.of(), null);
        }

        private void publish(Snapshot before, Observation.Dismissal reason, boolean rollback) {
            if (!before.options.equals(options)) {
                notifyChange(Observation.ChoiceKind.OPTIONS, null, null);
            }
            if (!before.open && open) {
                notifyChange(Observation.ChoiceKind.OPENED, null, null);
            }
            if (!before.highlight.equals(highlight())) {
                notifyChange(Observation.ChoiceKind.HIGHLIGHT, before.highlight, highlight());
            }
            Set<String> current = ids();
            String previous = maximum == 1 ? before.selected.stream().findFirst().orElse(null) : null;
            String next = maximum == 1 ? current.stream().findFirst().orElse(null) : null;
            if (!current.equals(before.selected)) {
                Set<String> added = new LinkedHashSet<>(current);
                added.removeAll(before.selected);
                Set<String> removed = new LinkedHashSet<>(before.selected);
                removed.removeAll(current);
                notifyChange(Observation.ChoiceKind.SELECTION, previous, next, added, removed, null);
            }
            if (before.open && !open) {
                if (reason == Observation.Dismissal.ACTIVATION) {
                    notifyChange(Observation.ChoiceKind.COMMITTED, previous, next);
                } else if (rollback && reason != Observation.Dismissal.PROGRAMMATIC) {
                    notifyChange(Observation.ChoiceKind.PREVIEW_CANCELLED, before.highlight, highlight(),
                            Set.of(), Set.of(), reason);
                }
                notifyChange(Observation.ChoiceKind.CLOSED, null, null, Set.of(), Set.of(), reason);
            }
        }

        private boolean transition(Observation.Cause cause, Observation.Dismissal reason, BooleanSupplier action) {
            Observation.Cause prior = events.begin(cause);
            try {
                List<String> priorOptions = options;
                Snapshot before = changes != null && changes.active()
                        ? new Snapshot(highlight(), ids(), options, open) : null;
                EditEvents.Before text = edits.before(0, textLeft);
                String oldValue = editor == null ? null : editor.value;
                String warning = editor == null ? null : editor.warning;
                boolean rollback = open && index != previewStart;
                if (editor != null) {
                    editor.resetRejection();
                }
                int priorIndex = index;
                boolean priorOpen = open;
                boolean result = action.getAsBoolean();
                if (editor != null) {
                    boolean changed = !oldValue.equals(editor.value);
                    if (suggestions != null && changed && !priorOpen) {
                        suggestions.request(editor.value);
                    }
                    boolean cleared = changed && validation != null;
                    if (cleared) {
                        validation = null;
                    }
                    textLeft = editor.viewport(fieldWidth - fieldOffset - 2, ascii, fieldFocused);
                    edits.after(text, changed, 0, textLeft);
                    if (cleared || !Objects.equals(warning, editor.warning) || editor.rejected()) {
                        edits.validate(validation != null || editor.warning != null, editor.rejected());
                    }
                }
                if (before != null) {
                    publish(before, reason, rollback);
                }
                reportViewport();
                if (editor == null) {
                    events.changed();
                } else {
                    events.clipboardChanged();
                }
                if (priorIndex != index || priorOpen != open || cause == Observation.Cause.PROGRAMMATIC
                        || priorOptions != options) {
                    invalidate.run();
                }
                return result;
            } finally {
                events.end(prior);
            }
        }

        private void transition(Observation.Cause cause, Runnable action) {
            transition(cause, Observation.Dismissal.PROGRAMMATIC, () -> {
                action.run();
                return true;
            });
        }

        private String label;
        private List<String> options;
        private Supplier<List<?>> inputs;
        private Supplier<List<String>> source;
        private List<?> lastInputs;
        private String retained;
        private final int maximum;
        private final Mode mode;
        private final Set<Integer> selected = new LinkedHashSet<>();
        private final Editor editor;

        void editorMessages(Messages messages) {
            if (editor != null) {
                editor.messages = messages;
            }
        }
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
            edits = new EditEvents(events, editor, false);
            if (mode != Mode.LIST) {
                selectOption(0);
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
            if (suggestions != null) {
                throw new IllegalStateException("Suggestions already configured");
            }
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
            Observation.Cause prior = events.begin(Observation.Cause.BINDING);
            try {
                refreshChoice();
            } finally {
                events.end(prior);
            }
        }

        private void refreshChoice() {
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
            transition(Observation.Cause.BINDING, Observation.Dismissal.REPLACED, () -> {
                replaceOptions(next);
                return true;
            });
        }

        void replaceOptions(List<String> next) {
            String previous = value();
            cancel();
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
        }

        Object draftValue() {
            return maximum == 1 ? value() : ids();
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
            transition(Observation.Cause.PROGRAMMATIC, () -> selectedChoice(indices));
        }

        private void selectedChoice(Set<Integer> indices) {
            if (mode != Mode.LIST || indices.size() > maximum
                    || indices.stream().anyMatch(i -> i < 0 || i >= options.size())) {
                throw new IllegalArgumentException("Invalid list selection");
            }
            selected.clear();
            selected.addAll(indices);
            retained = null;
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
            transition(Observation.Cause.PROGRAMMATIC, () -> valueChoice(value));
        }

        private void valueChoice(String value) {
            if (editor == null) {
                throw new IllegalStateException("Expected editable combo");
            }
            editor.set(value);
            cancel();
            selected.clear();
            int match = options.indexOf(value);
            if (match >= 0) {
                selected.add(match);
                move(match);
            }
        }

        /**
         * Checks popup visibility.
         *
         * @return whether the drop-down is open
         */
        public boolean opened() {
            return open;
        }

        Editor clipboardEditor() {
            return enabled && !open ? editor : null;
        }

        boolean clipboardEdit(String text) {
            return clipboardEditor() != null && transition(events.cause(), Observation.Dismissal.ACTIVATION, () -> {
                long prior = editor.revision();
                boolean accepted = editor.clipboardEdit(text);
                if (editor.revision() != prior) {
                    matchText();
                }
                invalidate.run();
                return accepted;
            });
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
            transition(Observation.Cause.PROGRAMMATIC, () -> selectOption(index));
        }

        private void selectOption(int index) {
            if (suggestions != null && (suggestions.stale()
                    || !suggestions.messages.text("suggestion.ready").equals(suggestions.state))) {
                throw new IllegalStateException("No current suggestions");
            }
            Objects.checkIndex(index, options.size());
            selected.clear();
            selected.add(index);
            retained = null;
            if (editor != null) {
                editor.set(options.get(index));
            }
            open = false;
            move(index);
        }

        int rows() {
            return options.size();
        }

        boolean combo() {
            return mode == Mode.EDITABLE || mode == Mode.COMBO;
        }

        private void preview() {
            if (suggestions != null && !suggestions.messages.text("suggestion.ready").equals(suggestions.state)) {
                return;
            }
            previewStart = index;
            open = true;
            popupSerial++;
        }

        /**
         * Adjusts the visible option range to keep the highlighted item in view.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            Observation.Cause prior = events.begin(Observation.Cause.LAYOUT);
            try {
                allocate(box);
            } finally {
                events.end(prior);
            }
        }

        private void allocate(org.egothor.savrita.layout.Rect box) {
            if (suggestions != null) {
                suggestions.reconcile();
            }
            fieldWidth = box.width();
            if (editor != null) {
                EditEvents.Before before = edits.before(0, textLeft);
                fieldOffset = aligned(fieldWidth);
                textLeft = editor.viewport(fieldWidth - fieldOffset - 2, ascii, fieldFocused);
                edits.after(before, false, 0, textLeft);
            }
            if (!modern || !combo() || !open) {
                popupSize(box);
            }
        }

        private View overlay;

        View overlay() {
            if (overlay == null) {
                overlay = new View() {
                    @Override public void update(org.egothor.savrita.layout.Rect box) {
                        popupSize(box);
                    }

                    @Override public void paint(Canvas canvas) {
                        paintOptions(canvas);
                    }

                    @Override public boolean hit(int row, int column) {
                        return Choice.this.hit(row, column);
                    }

                    @Override public boolean scroll(int direction) {
                        return Choice.this.scroll(direction);
                    }
                };
            }
            return overlay;
        }

        private void popupSize(org.egothor.savrita.layout.Rect box) {
            height = Math.max(1, box.height());
            width = box.width();
            reveal();
            reportViewport();
        }

        void presentation(boolean modern, int shared, boolean ascii) {
            this.modern = modern;
            this.ascii = ascii;
            sharedWidth = shared;
        }

        private int cachedLabel;
        private boolean narrowLabel;

        int promptWidth(boolean narrow) {
            if (requestedWidth > 0) {
                return requestedWidth;
            }
            if (cachedLabel == 0 || narrow != narrowLabel) {
                cachedLabel = Editor.cells(label, narrow) + 3;
                narrowLabel = narrow;
            }
            return cachedLabel;
        }

        int valueOffset() {
            return aligned(fieldWidth);
        }

        private int aligned(int cells) {
            int requested = requestedWidth > 0 ? requestedWidth : sharedWidth;
            return Math.min(requested, cells / 2);
        }

        private void reveal() {
            first = Math.clamp(first, Math.max(0, index - height + 1), index);
            if (modern) {
                first = Math.min(first, Math.max(0, options.size() - height));
            }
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
                selectOption(index);
            }
        }

        /**
         * Closes an open preview and restores the original highlight.
         * The committed selection is preserved.
         */
        @Override
        public void blur() {
            if (open) {
                transition(Observation.Cause.LIFECYCLE, Observation.Dismissal.BLUR, () -> {
                    cancel();
                    return true;
                });
            }
            if (suggestions != null) {
                suggestions.reset();
                invalidate.run();
            }
        }

        void leaveSuggestions() {
            if (suggestions != null) {
                blur();
            }
        }

        void suggestionMessages(Messages messages) {
            editorMessages(messages);
            if (suggestions != null) {
                suggestions.messages = messages;
            }
        }

        void detachPopup() {
            cancel();
            if (suggestions != null) {
                suggestions.reset();
            }
        }

        private void cancel() {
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
            if (!input.standard()) {
                return false;
            }
            Observation.Dismissal reason = switch (input.key()) {
                case ESCAPE -> Observation.Dismissal.ESCAPE;
                case NEXT, PREVIOUS -> Observation.Dismissal.TRAVERSAL;
                default -> Observation.Dismissal.ACTIVATION;
            };
            return enabled && transition(Observation.Cause.KEYBOARD, reason, () -> handleChoice(input));
        }

        private boolean handleChoice(Input input) {
            if (suggestions != null && suggestions.stale()) {
                return true;
            }
            if (input.space() && (editor == null || open)) {
                activate();
                return true;
            }
            String previous = editor == null ? null : editor.value;
            if (editor != null && !open && editor.edit(input)) {
                if (!previous.equals(editor.value)) {
                    matchText();
                }
                return true;
            }
            if (suggestions != null && !open && !suggestions.messages.text("suggestion.ready").equals(suggestions.state)) {
                if (input.key() == Key.ESCAPE) {
                    suggestions.reset();
                    invalidate.run();
                }
                return false;
            }
            switch (input.key()) {
                case ENTER -> activate();
                case ESCAPE -> {
                    if (!open) {
                        return false;
                    }
                    cancel();
                }
                case NEXT, PREVIOUS -> {
                    cancel();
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
            return enabled && transition(Observation.Cause.POINTER, Observation.Dismissal.ACTIVATION, () -> hitChoice(row, column));
        }

        private void matchText() {
            selected.clear();
            int match = options.indexOf(editor.value);
            if (match >= 0) {
                move(match);
                selected.add(match);
            }
        }

        private boolean hitChoice(int row, int column) {
            if (suggestions != null && suggestions.stale()) {
                return true;
            }
            if (mode == Mode.INLINE) {
                if (row != 0 || column < 0 || column >= width) {
                    return false;
                }
                if (width < 3 || column > 0 && column < width - 1) {
                    return false;
                }
                return scrollChoice(column == 0 && width > 1 ? -1 : 1);
            }
            if (combo() && !open) {
                if (editor != null && column < fieldWidth - 1) {
                    if (row != 0 || column < fieldOffset || column >= fieldWidth - 2
                            || editor.navigateMarker(column - fieldOffset)) {
                        return true;
                    }
                    editor.clearSelection();
                    editor.place(0, column - fieldOffset - markerOffset);
                    editor.startSelection();
                } else {
                    preview();
                }
            } else if (row >= 0 && row < height && row < options.size() - first) {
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
            return enabled && transition(Observation.Cause.POINTER, Observation.Dismissal.ACTIVATION, () -> scrollChoice(direction));
        }

        private boolean scrollChoice(int direction) {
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
                boolean disabled = !enabled || canvas.disabled();
                String state = disabled ? "disabled" : canvas.focused() ? "focus" : "";
                View.Canvas line = canvas.strip(0, 0, cells, "option", state);
                String current = value();
                if (cells < 3) {
                    line.text(0, current);
                    return;
                }
                String prompt = " " + label + ": " + current;
                line.text(0, index > 0 ? canvas.glyph(Role.PREVIOUS) : " ");
                line.text(0, 1, cells - 2, Editor.cells(prompt, canvas.ascii()) <= cells - 2 ? prompt : current);
                if (Editor.cells(prompt, canvas.ascii()) <= cells - 2) {
                    events.mark(canvas, 2, cells - 1);
                }
                if (index + 1 < options.size()) {
                    line.text(0, cells - 1, canvas.glyph(Role.NEXT));
                }
                if (disabled) {
                    line.text(0, "-");
                    line.text(0, cells - 1, "-");
                }
                return;
            }
            modern = !canvas.legacy();
            fieldFocused = canvas.focused();
            ascii = canvas.ascii();
            if (combo() && (!open || !canvas.focused() || modern)) {
                String prompt = marker(canvas) + label + ": ";
                int width = canvas.box().width();
                int offset = modern ? aligned(width) : Math.min(Editor.cells(prompt, canvas.ascii()), width / 2);
                fieldOffset = offset;
                if (modern) {
                    canvas.strip(0, 0, offset, "fieldLabel", "").text(0, prompt);
                } else {
                    canvas.text(0, 0, offset, prompt);
                }
                events.mark(canvas, 1, offset);
                String text = value();
                int available = Math.max(0, width - offset - 2);
                if (editor != null) {
                    text = editor.line(canvas, available, false);
                    markerOffset = editor.leftMarker();
                    String error = editor.warning == null ? validation : editor.warning;
                    if (error != null && canvas.box().height() > 1) {
                        canvas.strip(1, 0, width, "fieldError", "error").text(0, "! " + error);
                    } else if (error != null) {
                        text = "! " + error;
                    }
                }
                if (modern) {
                    View.Canvas target = canvas.strip(0, offset, available, "fieldValue",
                            !enabled ? "disabled" : canvas.focused() ? "focus" : "");
                    target.text(0, text);
                    if (editor != null && available > 0 && (canvas.box().height() > 1
                            || editor.warning == null && validation == null)) {
                        editor.paintSelection(target, 0, markerOffset, 0);
                        if (editor.caretRow(0)) {
                            target.caret(0, markerOffset + editor.caretColumn());
                        }
                    }
                } else {
                    canvas.text(0, offset, available, text);
                    if (editor != null && editor.warning == null && validation == null && editor.caretRow(0)) {
                        editor.paintSelection(canvas, 0, offset + markerOffset, 0);
                        canvas.caret(0, offset + markerOffset + editor.caretColumn());
                    }
                }
                if (suggestions != null && !suggestions.state.isEmpty() && canvas.box().height() > 1
                        && validation == null && editor.warning == null) {
                    canvas.strip(1, 0, width, "fieldLabel", "").text(0, suggestions.state);
                }
                if (width > 0) {
                    canvas.strip(0, width - 1, 1, "comboArrow", !enabled ? "disabled" : canvas.focused() ? "focus" : "")
                            .text(0, canvas.glyph(modern && open ? Role.DROPUP : Role.DROPDOWN));
                }
                return;
            }
            paintOptions(canvas);
        }

        void paintOptions(Canvas canvas) {
            for (int row = 0; row < Math.min(height, options.size() - first); row++) {
                if (!canvas.visible(row, 0, canvas.box().width())) {
                    continue;
                }
                int item = first + row;
                boolean disabled = !enabled || canvas.disabled();
                String prefix = disabled ? "-" : item == index ? marker(canvas) : " ";
                boolean chosen = selected.contains(item);
                String mark = mode == Mode.RADIO ? (chosen ? "(*) " : "( ) ") : (chosen ? "* " : "  ");
                if (!canvas.legacy()) {
                    mark = mode == Mode.RADIO ? canvas.glyph(chosen ? Role.RADIO_SELECTED : Role.RADIO_EMPTY) + " "
                            : (chosen ? canvas.glyph(Role.SELECTION) : " ") + " ";
                }
                int captionWidth = combo() ? 0 : Math.min(Editor.cells(label, canvas.ascii()) + 2,
                        canvas.box().width() / 2);
                if (combo() && open && item == index && !chosen && !canvas.focused()) {
                    mark = canvas.glyph(Role.PREVIEW) + " ";
                }
                String text = prefix + mark + options.get(item);
                String state = disabled ? "disabled" : item == index && canvas.focused()
                        ? chosen && !canvas.legacy() ? "focus selected" : "focus" : chosen ? "selected" : "";
                String role = !canvas.legacy() && canvas.monochrome() ? "option monoFocus" : "option";
                if (row == 0 && captionWidth > 0) {
                    canvas.text(0, 0, captionWidth, label + ": ");
                    events.mark(canvas, 0, captionWidth);
                }
                View.Canvas line = canvas.strip(row, captionWidth, canvas.box().width() - captionWidth, role, state);
                line.text(0, text);
                if (!canvas.legacy() && mode == Mode.RADIO) {
                    line.strip(0, 1, 1, "radioMark", state).text(0, mark);
                }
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
        return spinner(label, minimum, maximum, initial, 1);
    }

    /**
     * Creates a spinner with a fixed positive step. Page keys move by ten steps.
     * User adjustments clamp to the inclusive bounds and leave programmatic assignment exact.
     *
     * @param label nonblank caption of at most 128 UTF-16 units
     * @param minimum inclusive lower bound
     * @param maximum inclusive upper bound
     * @param initial initial value within the range
     * @param step positive increment for arrows, wheel and adjustment buttons
     * @return bounded numeric control with one focus stop
     * @throws IllegalArgumentException for an invalid range, value, caption or step
     * @throws NullPointerException for a null caption
     */
    public static NumberField spinner(String label, int minimum, int maximum, int initial, int step) {
        return new NumberField(label, minimum, maximum, initial, false, step);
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
        return new NumberField(label, minimum, maximum, initial, true, 1);
    }

    /**
     * Local numeric range. Arrow keys step, Home and End select the bounds.
     * Page Up and Page Down move by ten steps, clamping the result to the inclusive bounds.
     */
    public static final class NumberField implements View, IntValue, Profiled {
        final ControlEvents events = new ControlEvents();
        private Delivery.Signal<Observation.IntChange> changes;

        /**
         * Observes actual integer changes, including individual steps during a hold.
         * Close the subscription on the owner thread. Detachment retires it.
         *
         * @param listener non-null change observer
         * @return scoped registration without initial replay
         */
        @Override
        public Observation.Subscription observeInt(Consumer<Observation.IntChange> listener) {
            if (changes == null) {
                changes = events.signal();
            }
            return changes.subscribe(listener);
        }

        private String label;
        private final int minimum;
        private final int maximum;
        private final boolean slider;
        private final int step;
        private final int digits;
        private int promptWidth;
        private boolean ascii;
        private int value;
        private int width;
        private Runnable invalidate = () -> {};

        private NumberField(String label, int minimum, int maximum, int initial, boolean slider, int step) {
            if (step <= 0) {
                throw new IllegalArgumentException("Expected a positive numeric step");
            }
            this.label = caption(label);
            this.minimum = minimum;
            this.maximum = maximum;
            this.slider = slider;
            this.step = step;
            digits = Math.max(Integer.toString(minimum).length(), Integer.toString(maximum).length());
            promptWidth = Editor.cells(label) + 15;
            value(initial);
        }

        int preferredWidth() {
            return slider ? 1 : Editor.cells(label, ascii) + digits + 6;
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
        @Override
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
            change(value, Observation.Cause.PROGRAMMATIC);
            invalidate.run();
        }

        private void change(int next, Observation.Cause cause) {
            if (next == value) {
                return;
            }
            Observation.Cause prior = events.begin(cause);
            try {
                int previous = value;
                value = next;
                if (holding() && !available(heldColumn)) {
                    cancelPress();
                }
                if (changes != null && changes.active()) {
                    changes.emit(new Observation.IntChange(this, events.target(), previous, next, events.cause()));
                }
                events.changed();
            } finally {
                events.end(prior);
            }
        }

        private boolean captured;
        private static final long INITIAL_DELAY = 400_000_000L;
        private static final long REPEAT_INTERVAL = 100_000_000L;
        private static final long HOLD_LIMIT = 5_000_000_000L;
        private int heldColumn = -1;
        private boolean scheduled;
        private long started;
        private long nextRepeat;
        private Role handle = Role.SLIDER_HANDLE;
        private Delivery.Signal<Observation.Gesture> gestures;

        /**
         * Selects the slider handle from the active glyph catalogue.
         *
         * @param role handle, diamond, block or bar
         */
        public void sliderHandle(Role role) {
            if (!slider || !Set.of(Role.SLIDER_HANDLE, Role.SLIDER_DIAMOND, Role.SLIDER_BLOCK, Role.SLIDER_BAR).contains(role)) {
                throw new IllegalArgumentException("Expected a slider handle");
            }
            handle = role;
            invalidate.run();
        }

        /**
         * Observes capture on a slider.
         * The slider reports capture and termination independently of numeric changes. An ordinary number
         * field rejects this channel. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener gesture observer
         * @return scoped registration
         */
        public Observation.Subscription observeGestures(Consumer<Observation.Gesture> listener) {
            if (!slider) {
                throw new IllegalStateException("Expected slider");
            }
            if (gestures == null) {
                gestures = events.signal();
            }
            return gestures.subscribe(listener);
        }

        private void gesture(Observation.GestureKind kind) {
            if (gestures != null && gestures.active()) {
                gestures.emit(new Observation.Gesture(this, events.target(), kind, events.cause()));
            }
        }

        /**
         * Steps immediately on a spinner button and retains capture for repetition.
         * A slider starts tracking on its track.
         *
         * @param row row relative to the control
         * @param column column relative to the control
         * @return true when the session should retain the gesture
         */
        @Override
        public boolean press(int row, int column) {
            if (!slider) {
                cancelPress();
                if (row == 0 && available(column)) {
                    heldColumn = column;
                    adjust(column == width - 2 ? -1 : 1, Observation.Cause.POINTER);
                }
                return holding();
            }
            if (column < trackStart() || width - trackStart() <= 1 || column >= width) {
                return View.super.press(row, column);
            }
            Observation.Cause prior = events.begin(Observation.Cause.POINTER);
            try {
                if (!captured) {
                    captured = true;
                    gesture(Observation.GestureKind.STARTED);
                }
                hit(row, column);
                return true;
            } finally {
                events.end(prior);
            }
        }

        private boolean available(int column) {
            return width >= 2 && (column == width - 2 && value > minimum
                    || column == width - 1 && value < maximum);
        }

        boolean holding() {
            return heldColumn >= 0;
        }

        int heldColumn() {
            return heldColumn;
        }

        long nextWaitNanos(long now) {
            if (!holding()) {
                return Long.MAX_VALUE;
            }
            return scheduled ? Math.max(0, Math.min(nextRepeat - now, HOLD_LIMIT - (now - started))) : 0;
        }

        // The first presentation anchors the hold to the session clock. A late
        // turn advances once and schedules from delivery, never from missed ticks.
        void pulse(long now) {
            if (!holding()) {
                return;
            }
            if (!scheduled) {
                started = now;
                nextRepeat = now + INITIAL_DELAY;
                scheduled = true;
            } else if (now - started >= HOLD_LIMIT) {
                cancelPress();
            } else if (now - nextRepeat >= 0) {
                nextRepeat = now + REPEAT_INTERVAL;
                adjust(heldColumn == width - 2 ? -1 : 1, Observation.Cause.POINTER);
                invalidate.run();
            }
        }

        /**
         * Ends a gesture without another adjustment.
         *
         * @param row release row relative to the control
         * @param column release column relative to the control
         */
        @Override
        public void release(int row, int column) {
            if (!slider) {
                cancelPress();
                return;
            }
            finish(Observation.GestureKind.FINISHED);
        }

        /**
         * Stops tracking and preserves all committed changes.
         */
        @Override
        public void cancelPress() {
            if (holding()) {
                heldColumn = -1;
                scheduled = false;
                invalidate.run();
            }
            finish(Observation.GestureKind.CANCELLED);
        }

        private void finish(Observation.GestureKind kind) {
            if (captured) {
                Observation.Cause prior = events.begin(Observation.Cause.POINTER);
                try {
                    captured = false;
                    gesture(kind);
                } finally {
                    events.end(prior);
                }
            }
        }

        /**
         * Records the available width for the numeric track or step buttons.
         *
         * @param box clipped content allocation in screen cells
         */
        @Override
        public void update(org.egothor.savrita.layout.Rect box) {
            if (holding() && (box.width() != width || box.height() == 0)) {
                cancelPress();
            }
            width = box.width();
        }

        /**
         * Recalculates the caption width under the terminal's text policy.
         *
         * @param ascii true for ASCII replacement
         */
        @Override
        public void asciiLayout(boolean ascii) {
            if (this.ascii != ascii) {
                this.ascii = ascii;
                promptWidth = Editor.cells(label, ascii) + 15;
            }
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
            if (!slider) {
                paintSpinner(canvas);
                return;
            }
            String prompt = marker(canvas) + label + ": " + value;
            int start = trackStart();
            canvas.text(0, 0, start, prompt);
            events.mark(canvas, 1, start);
            int length = width - start;
            if (length > 0) {
                long range = (long) maximum - minimum;
                int thumb = range == 0 ? 0 : (int) (((long) value - minimum) * (length - 1) / range);
                canvas.strip(0, start, thumb, canvas.legacy() ? "" : "sliderFill", "")
                        .repeat(0, 0, thumb, canvas.glyph(Role.SLIDER_FILL));
                canvas.strip(0, start + thumb, 1, canvas.legacy() ? "thumb" : "thumb sliderHandle", "")
                        .text(0, canvas.glyph(handle));
                int remaining = length - thumb - 1;
                canvas.strip(0, start + thumb + 1, remaining, canvas.legacy() ? "" : "sliderTrack", "")
                        .repeat(0, 0, remaining, canvas.glyph(Role.SLIDER_TRACK));
            }
        }

        private void paintSpinner(Canvas canvas) {
            int end = Math.max(0, width - 3);
            int start = Math.max(0, end - digits);
            canvas.text(0, 0, start, marker(canvas) + label + ": ");
            events.mark(canvas, 1, start);
            String text = Integer.toString(value);
            Canvas field = canvas.strip(0, start, end - start, "fieldValue", canvas.focused() ? "focus" : "");
            if (text.length() <= end - start) {
                field.text(0, end - start - text.length(), text);
            } else if (end > 0) {
                field.text(0, 0, canvas.glyph(Role.PREVIOUS));
            }
            if (width >= 2) {
                adjustment(canvas, width - 2, Role.DECREMENT);
                adjustment(canvas, width - 1, Role.INCREMENT);
            }
        }

        private void adjustment(Canvas canvas, int column, Role role) {
            boolean enabled = !canvas.disabled() && available(column);
            boolean pressed = enabled && heldColumn == column;
            Canvas button = canvas.strip(0, column, 1, "button", !enabled ? "disabled" : pressed ? "pressed" : "");
            String glyph = canvas.glyph(enabled ? role : Role.STEP_UNAVAILABLE);
            if (pressed && canvas.monochrome()) {
                button.richCell(0, 0, 1, glyph, 4, false);
            } else {
                button.text(0, glyph);
            }
        }

        private void adjust(int steps, Observation.Cause cause) {
            change(Math.clamp(value + (long) step * steps, minimum, maximum), cause);
        }

        /**
         * Moves by one or ten configured steps, or jumps to a bound, using the focused key.
         *
         * @param input focused keyboard or text event
         * @return true if the control handled the event
         */
        @Override
        public boolean handle(Input input) {
            if (!input.standard()) {
                return false;
            }
            switch (input.key()) {
                case UP, RIGHT -> adjust(1, Observation.Cause.KEYBOARD);
                case DOWN, LEFT -> adjust(-1, Observation.Cause.KEYBOARD);
                case PAGE_UP -> adjust(10, Observation.Cause.KEYBOARD);
                case PAGE_DOWN -> adjust(-10, Observation.Cause.KEYBOARD);
                case HOME -> change(minimum, Observation.Cause.KEYBOARD);
                case END -> change(maximum, Observation.Cause.KEYBOARD);
                default -> {
                    return false;
                }
            }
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
                if (row == 0 && available(column)) {
                    adjust(column == width - 2 ? -1 : 1, Observation.Cause.POINTER);
                }
            } else if (column >= trackStart() && width - trackStart() > 1) {
                int travel = width - trackStart() - 1;
                long range = (long) maximum - minimum;
                change((int) (minimum + (range * (column - trackStart()) + travel / 2) / travel), Observation.Cause.POINTER);
            }
            return true;
        }

        /**
         * Tracks a slider drag or cancels a held spinner button on departure.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         */
        @Override
        public void drag(int row, int column) {
            if (slider) {
                hit(0, Math.clamp(column, trackStart(), Math.max(trackStart(), width - 1)));
            } else if (holding() && (row != 0 || column != heldColumn)) {
                cancelPress();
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
            adjust(-Integer.signum(direction), Observation.Cause.POINTER);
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
     * While open, a marked command letter selects and activates that item
     * case-insensitively at the deepest open level.
     *
     * @param label nonblank caption up to 128 UTF-16 units. In a main heading,
     *        prefix one eligible ASCII letter with {@code ~} for its Alt shortcut.
     *        Use {@code ~~} for a literal tilde.
     * @param groups one to 16 groups containing at most 64 unique commands in total
     * @return focusable menu with a compact one-line presentation
     * @throws IllegalArgumentException for invalid counts, caption, duplicate IDs or sibling mnemonics
     * @throws NullPointerException for a null collection or item
     */
    public static Menu menu(String label, List<Group> groups) {
        Menu.Caption heading = Menu.Caption.parse(caption(label), '\0');
        Menu menu = literalMenu(heading.text(), groups);
        if (heading.key() != 0) {
            menu.assignHeading(heading);
        }
        return menu;
    }

    static Menu literalMenu(String label, List<Group> groups) {
        return new Menu(caption(label), groups);
    }

    /**
     * Keyboard menu with a scrolling one-line presentation on small terminals.
     * Open it with Enter and use the arrow keys to select a command.
     */
    public static final class Menu implements View {
        record Heading(Command first, int groupIndex) {}

        private final Map<Character, Heading> headings = new LinkedHashMap<>();
        private boolean statusPopup;
        private int headingIndex = -1;

        record Caption(String text, char key, int index) {
            static Caption link(String label) {
                return parse(label, '\0');
            }

            static Caption local(String label) {
                if (label.indexOf('~') < 0) {
                    return new Caption(label, '\0', -1);
                }
                return parse(label, '\0');
            }

            void mark(Canvas canvas, int start, int limit) {
                if (index >= 0) {
                    int column = start + Editor.cells(text.substring(0, index), canvas.ascii());
                    if (column >= 0 && column < limit) {
                        canvas.mnemonicCell(column, text.substring(index, index + 1), !canvas.disabled());
                    }
                }
            }

            static Caption parse(String label, char explicit) {
                StringBuilder visible = new StringBuilder(label.length());
                int position = -1;
                char key = explicit;
                int i = 0;
                while (i < label.length()) {
                    char letter = label.charAt(i++);
                    if (letter == '~') {
                        if (i == label.length()) {
                            throw new IllegalArgumentException("Missing letter after ~");
                        }
                        letter = label.charAt(i++);
                        if (letter != '~') {
                            if (position >= 0 || !isAsciiLetter(letter)) {
                                throw new IllegalArgumentException("Expected one ASCII heading marker: " + label);
                            }
                            char marked = Character.toLowerCase(letter);
                            if (explicit != 0 && explicit != marked) {
                                throw new IllegalArgumentException("Conflicting heading mnemonic: " + label);
                            }
                            key = marked;
                            position = visible.length();
                        }
                    }
                    visible.append(letter);
                }
                if (key != 0) {
                    validateMnemonic(key);
                    if (position < 0) {
                        for (int offset = 0; offset < visible.length(); offset++) {
                            char letter = visible.charAt(offset);
                            if (isAsciiLetter(letter) && Character.toLowerCase(letter) == key) {
                                position = offset;
                                break;
                            }
                        }
                    }
                    Matcher clusters = Cells.clusters(visible);
                    if (position < 0 || !clusters.find(position) || clusters.end() != position + 1) {
                        throw new IllegalArgumentException("Expected a standalone mnemonic letter: " + label);
                    }
                }
                return new Caption(caption(visible.toString()), key, position);
            }

            private static boolean isAsciiLetter(char letter) {
                return letter >= 'a' && letter <= 'z' || letter >= 'A' && letter <= 'Z';
            }
        }

        static void validateMnemonic(char letter) {
            if (letter < 'a' || letter > 'z') {
                throw new IllegalArgumentException("Invalid Alt mnemonic: " + (int) letter);
            }
        }

        /**
         * Assigns an Alt shortcut to this detached main menu. The owning node ID
         * identifies the heading independently of its caption. Opening highlights
         * the first entry without invoking it.
         *
         * @param letter lowercase ASCII letter in the caption
         * @return this menu
         * @throws IllegalArgumentException for an absent or invalid letter
         * @throws IllegalStateException for an attached, open, system, status or child menu,
         *         or a second assignment
         */
        public Menu heading(char letter) {
            if (invocation.root() != null || open || system || statusPopup || parent != null || !headings.isEmpty()) {
                throw new IllegalStateException("Expected an unassigned detached main menu");
            }
            assignHeading(Caption.parse(label.replace("~", "~~"), letter));
            return this;
        }

        private void assignHeading(Caption caption) {
            headingIndex = caption.index();
            headings.put(caption.key(), new Heading(items.getFirst().command, -1));
        }

        void statusPopup() {
            if (!headings.isEmpty()) {
                throw new IllegalArgumentException("A status popup cannot have a main heading shortcut");
            }
            statusPopup = true;
        }

        void installHeadings(Map<Character, Heading> candidate) {
            headings.clear();
            headings.putAll(candidate);
        }

        void rebind(Map<Character, Heading> candidate, Shortcuts previous, Shortcuts next) {
            installHeadings(candidate);
            refreshHints(previous, next);
        }

        private void refreshHints(Shortcuts previous, Shortcuts next) {
            Map<String, String> hints = new HashMap<>(shortcuts);
            for (Item item : items) {
                if (!item.separator()) {
                    String id = item.command.id();
                    String hint = next.hint(item.command);
                    if (hint != null) {
                        hints.put(id, hint);
                    } else if (previous.hint(item.command) != null) {
                        hints.remove(id);
                    }
                }
            }
            shortcuts = Map.copyOf(hints);
            submenus.values().forEach(menu -> menu.refreshHints(previous, next));
        }

        Set<Character> headingKeys() {
            return headings.keySet();
        }

        private int groupIndex(Command command) {
            for (Heading heading : headings.values()) {
                if (heading.first() == command) {
                    return heading.groupIndex();
                }
            }
            return -1;
        }

        private static void emphasize(View.Canvas canvas, String text, int index, int limit,
                                      boolean enabled) {
            int column = Editor.cells(text.substring(0, index), canvas.ascii());
            if (column < limit) {
                canvas.mnemonicCell(column, text.substring(index, index + 1), enabled);
            }
        }

        void openHeading(char letter) {
            Command firstCommand = headings.get(letter).first();
            for (int position = 0; position < items.size(); position++) {
                if (items.get(position).command == firstCommand) {
                    openAt(position);
                    return;
                }
            }
        }

        /**
         * Represents the current state of a menu check. A three-state supplier can report partial
         * selection.
         */
        public enum CheckState {
            /**
             * No selection. The supplier reports a clear check.
             */
            UNCHECKED,
            /**
             * Full selection. The supplier reports a set check.
             */
            CHECKED,
            /**
             * Partial selection, available through the three-state supplier. A binary supplier cannot
             * represent this state.
             */
            MIXED
        }

        /**
         * Selects single-cell Unicode marks for unchecked, checked and mixed states. Restricted profiles
         * use the available fallback repertoire.
         */
        public enum CheckStyle {
            /**
             * Ballot boxes with a text check mark, the default. The marks for clear, set and mixed are
             * {@code ☐}, {@code ☑︎}, {@code ⊟}.
             */
            BALLOT("☐", "☑\uFE0E", "⊟"),
            /**
             * Ballot boxes with a cross. The marks for clear, set and mixed are {@code ☐}, {@code ☒},
             * {@code ⊟}.
             */
            CROSS("☐", "☒", "⊟"),
            /**
             * Large squares. The marks for clear, set and mixed are {@code □}, {@code ■}, {@code ▣}.
             */
            SQUARE("□", "■", "▣"),
            /**
             * Nested and shaded squares. The marks for clear, set and mixed are {@code □}, {@code ▣},
             * {@code ▨}.
             */
            SHADED("□", "▣", "▨"),
            /**
             * Medium squares. The marks for clear, set and mixed are {@code ◻}, {@code ◼}, {@code ▣}.
             */
            MEDIUM("◻", "◼", "▣"),
            /**
             * Mathematical box symbols. The marks for clear, set and mixed are {@code ⊡}, {@code ⊠}, {@code
             * ⊟}.
             */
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

        /**
         * Selects a pair of Unicode marks for a radio group. Each option occupies the same marker width
         * whether selected or clear.
         */
        public enum RadioStyle {
            /**
             * Large circles with a central dot, the default. The marks for clear and selected are {@code
             * ◯}, {@code ◉}.
             */
            CIRCLES("◯", "◉"),
            /**
             * Empty and filled circles. The marks for clear and selected are {@code ○}, {@code ●}.
             */
            DOTS("○", "●");

            private final String empty;
            private final String selected;

            RadioStyle(String empty, String selected) {
                this.empty = empty;
                this.selected = selected;
            }
        }

        /**
         * Marks entries that open another menu level. The indicator occupies one cell and does not change
         * the command binding.
         */
        public enum SubmenuIndicator {
            /**
             * Filled right-pointing triangle, the default. The submenu marker is {@code ▶}.
             */
            TRIANGLE("▶"),
            /**
             * Three centered dots. The submenu marker is {@code ⋯}.
             */
            MIDLINE_ELLIPSIS("⋯"),
            /**
             * Three dots on the baseline. The submenu marker is {@code …}.
             */
            ELLIPSIS("…"),
            /**
             * Three vertical dots. The submenu marker is {@code ⋮}.
             */
            VERTICAL_ELLIPSIS("⋮"),
            /**
             * Heavy right-pointing chevron. The submenu marker is {@code ❯}.
             */
            CHEVRON("❯"),
            /**
             * Right angle bracket. The submenu marker is {@code ⟩}.
             */
            ANGLE("⟩");

            private final String glyph;

            SubmenuIndicator(String glyph) {
                this.glyph = glyph;
            }
        }

        /**
         * Identifies transitions at a menu level. Ancestor observers can also receive changes from nested
         * menus.
         */
        public enum Kind {
            /**
             * A menu level opened with an initial highlight. The level is now available for navigation.
             */
            OPENED,
            /**
             * The highlighted item changed before activation. Moving the highlight alone does not run the
             * command.
             */
            HIGHLIGHTED,
            /**
             * A menu level closed. The dismissal reason identifies the route that ended the interaction.
             */
            CLOSED,
            /**
             * A leaf command completed successfully. The outcome follows the command handler.
             */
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
        private Boolean bordered;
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

        private Delivery.Signal<Observation.MenuChange> interactions;
        private Delivery.Signal<Observation.ItemChange> itemChanges;
        private Map<String, Observation.ItemState> sampled;
        private String menuId;
        private final Set<String> dialogs = new HashSet<>();

        /**
         * Observes this level and descendants, with qualified IDs and dismissal reasons.
         * A menu reports opening, highlight, dismissal and successful activation. Submenus retain their
         * originating level. Close the registration on the owner thread. Detachment retires it.
         *
         * @param listener owner-thread observer without initial replay
         * @return scoped removal handle
         */
        public Observation.Subscription observeInteractions(Consumer<Observation.MenuChange> listener) {
            if (interactions == null) {
                interactions = new Delivery.Signal<>(invocation.delivery());
            }
            return interactions.subscribe(listener);
        }

        /**
         * Observes changes between actual samples of actionable item state.
         * The first sample establishes a baseline without a callback.
         *
         * @param listener owner-thread observer for this level and descendants
         * @return scoped removal handle
         */
        public Observation.Subscription observeItems(Consumer<Observation.ItemChange> listener) {
            if (itemChanges == null) {
                itemChanges = new Delivery.Signal<>(invocation.delivery());
            }
            return itemChanges.subscribe(listener);
        }

        /**
         * Marks an action that opens a dialog. This only changes its presentation.
         *
         * @param id local command ID
         * @return this menu
         * @throws IllegalArgumentException for an unknown command or submenu
         */
        public Menu dialog(String id) {
            invocation.mutation();
            if (submenus.containsKey(id) || items.stream().noneMatch(item -> !item.separator()
                    && item.command.id().equals(id))) {
                throw new IllegalArgumentException("Expected a dialog action");
            }
            if (dialogs.add(id)) {
                invalidate.run();
            }
            return this;
        }

        void bindObservers(Delivery delivery) {
            if (interactions != null) {
                interactions.bind(delivery);
            }
            if (itemChanges != null) {
                itemChanges.bind(delivery);
            }
            for (Menu child : submenus.values()) {
                child.invocation.attach(invocation.root(), delivery, invocation.target());
                child.bindObservers(delivery);
            }
        }

        void detachObservers() {
            if (interactions != null) {
                interactions.retire();
            }
            if (itemChanges != null) {
                itemChanges.retire();
            }
            sampled = null;
            for (Menu child : submenus.values()) {
                child.detachObservers();
                child.invocation.detach();
            }
        }

        private boolean observingItems() {
            for (Menu level = this; level != null; level = level.parent) {
                if (level.itemChanges != null && level.itemChanges.active()) {
                    return true;
                }
            }
            return false;
        }

        private void sample(String id, boolean enabled, CheckState check, Boolean radio) {
            if (!observingItems()) {
                return;
            }
            if (sampled == null) {
                sampled = new HashMap<>();
            }
            Observation.ItemState state = new Observation.ItemState(enabled, check, radio);
            Observation.ItemState before = sampled.put(id, state);
            if (before != null && !state.equals(before)) {
                Observation.ItemChange event = new Observation.ItemChange(invocation.target(), menuId, id, before, state,
                        invocation.cause(Observation.Cause.BINDING));
                for (Menu level = this; level != null; level = level.parent) {
                    if (level.itemChanges != null) {
                        level.itemChanges.emit(event);
                    }
                }
            }
        }

        private boolean observingInteractions() {
            for (Menu level = this; level != null; level = level.parent) {
                if (level.interactions != null && level.interactions.active()) {
                    return true;
                }
            }
            return false;
        }

        private void observe(Kind kind, Command command, String previous, Observation.Dismissal reason) {
            Observation.MenuChange event = null;
            for (Menu level = this; level != null; level = level.parent) {
                if (level.interactions != null && level.interactions.active()) {
                    if (event == null) {
                        event = new Observation.MenuChange(invocation.target(), depth - 1, menuId, kind, previous,
                                kind == Kind.CLOSED ? null : command.id(), reason,
                                invocation.cause(Observation.Cause.PROGRAMMATIC));
                    }
                    level.interactions.emit(event);
                }
            }
        }

        private void notifyListeners(Kind kind, Command command, String previous, Observation.Dismissal reason) {
            if (!observingInteractions()) {
                notifyLegacy(kind, command);
                return;
            }
            Delivery owner = invocation.delivery();
            Observation.Cause prior = owner.batch(owner.cause());
            try {
                observe(kind, command, previous, reason);
                notifyLegacy(kind, command);
            } finally {
                owner.end(prior);
            }
        }

        private void notifyLegacy(Kind kind, Command command) {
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
            invocation.mutation();
            if (items.stream().noneMatch(item -> !item.separator() && item.command.id().equals(id))) {
                throw new IllegalArgumentException("Unknown command " + id);
            }
            if (enabled ? disabled.remove(id) : disabled.add(id)) {
                if (!enabled && items.get(index).command.id().equals(id)) {
                    cancelPress();
                    dismissChild();
                }
                invalidate.run();
                if (!enabled && sampled != null && sampled.containsKey(id)) {
                    Observation.ItemState before = sampled.get(id);
                    sample(id, false, before.check(), before.radio());
                }
            }
            return this;
        }

        boolean permits(Command command) {
            return !disabled.contains(command.id())
                    && submenus.values().stream().allMatch(child -> child.permits(command));
        }

        private boolean enabled(Command command) {
            return !disabled.contains(command.id()) && command.enabled();
        }

        /**
         * Draws a single-line frame around the open menu when space permits.
         *
         * @param bordered true to request the outline, false to suppress the automatic outline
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
            explicitIndicator = true;
            invalidate.run();
            return this;
        }

        private record Item(String group, Command command, Caption caption) {
            Item(String group, Command command) {
                this(group, command, command == null ? null : command.caption());
            }

            boolean separator() {
                return command == null;
            }
        }
        private final Invocation invocation = new Invocation();

        Invocation invocation() {
            return invocation;
        }

        private final String label;
        private final List<Item> items = new ArrayList<>();
        private boolean system;

        Menu systemHeading() {
            if (!headings.isEmpty()) {
                throw new IllegalArgumentException("A system menu cannot have a main heading shortcut");
            }
            system = true;
            return this;
        }

        boolean system() {
            return system;
        }

        void checkHostCommand(Command command) {
            if (open) {
                throw new IllegalStateException("System menu already open");
            }
            if (items.size() >= 64 || tree.count >= 256 || items.stream().anyMatch(item ->
                    !item.separator() && item.command.id().equals(command.id()))) {
                throw new IllegalArgumentException("System menu command limit or duplicate ID");
            }
        }

        void appendHostCommand(HostClipboard host) {
            Command command = host.command();
            items.add(new Item(label, command));
            tree.count++;
            Map<String, String> hints = new HashMap<>(shortcuts);
            hints.put(command.id(), host.shortcut());
            shortcuts(hints);
        }

        int dropdownWidth() {
            return system && shortcuts.containsKey("clipboard.host") ? 42 : 32;
        }
        private final Map<String, Menu> submenus = new HashMap<>();
        private boolean explicitCheck;
        private boolean explicitRadio;
        private boolean explicitIndicator;
        private CheckStyle checkStyle = CheckStyle.BALLOT;
        private RadioStyle radioStyle = RadioStyle.CIRCLES;
        private final Map<String, Supplier<CheckState>> checks = new HashMap<>();
        private final Map<String, Supplier<String>> radios = new HashMap<>();
        private Menu child;
        private Menu parent;
        private int first;
        private boolean rotating;
        private boolean separated;
        private int index;
        private boolean open;
        private int height = 1;
        private Map<String, String> shortcuts = Map.of();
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
            explicitCheck = true;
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
            explicitRadio = true;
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

        private String mark(String id, boolean enabled, View.Canvas canvas, Map<Supplier<String>, String> selected) {
            Supplier<CheckState> check = checks.get(id);
            if (check != null) {
                CheckState state = check.get();
                sample(id, enabled, state, null);
                if (canvas.asciiGlyphs()) {
                    return switch (state) {
                        case UNCHECKED -> "[ ] ";
                        case CHECKED -> "[x] ";
                        case MIXED -> "[-] ";
                    };
                }
                if (!canvas.legacy() && (!explicitCheck || canvas.basicGlyphs())) {
                    return canvas.glyph(switch (state) {
                        case UNCHECKED -> Role.CHECK_EMPTY;
                        case CHECKED -> Role.CHECKED;
                        case MIXED -> Role.MIXED;
                    }) + " ";
                }
                return checkStyle.glyph(state) + " ";
            }
            Supplier<String> radio = radios.get(id);
            if (radio == null) {
                sample(id, enabled, null, null);
                return "";
            }
            if (!selected.containsKey(radio)) {
                selected.put(radio, radio.get());
            }
            boolean active = id.equals(selected.get(radio));
            sample(id, enabled, null, active);
            if (canvas.asciiGlyphs()) {
                return active ? "(*) " : "( ) ";
            }
            if (!canvas.legacy() && (!explicitRadio || canvas.basicGlyphs())) {
                return canvas.glyph(active ? Role.RADIO_SELECTED : Role.RADIO_EMPTY) + " ";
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
            Menu next = new Menu(item.caption.text(), groups);
            if (checks.containsKey(id) || radios.containsKey(id) || submenus.containsKey(id) || depth >= 4 || tree.count + next.items.size() > 256) {
                throw new IllegalArgumentException("Duplicate submenu or exceeded menu budget");
            }
            next.attached(invalidate);
            next.parent = this;
            next.menuId = id;
            next.invocation.attach(invocation.root(), invocation.delivery(), invocation.target());
            next.bordered = bordered;
            next.showGroups = showGroups;
            next.indicator = indicator;
            next.explicitCheck = explicitCheck;
            next.explicitRadio = explicitRadio;
            next.explicitIndicator = explicitIndicator;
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

        Caption barCaption() {
            return new Caption(label, headingIndex < 0 ? 0 : Character.toLowerCase(label.charAt(headingIndex)),
                    headingIndex);
        }

        boolean navigateHeading(Key key) {
            return child == null && (key == Key.LEFT || key == Key.RIGHT
                    && (!open || !submenus.containsKey(items.get(index).command.id())));
        }

        void paintHeading(Canvas canvas, MenuBarLayout.Label caption) {
            Canvas line = canvas.focused() ? canvas.strip(0, 0, canvas.box().width(), "menuItem", "focus") : canvas;
            line.text(0, caption.text());
            if (caption.index() >= 0) {
                emphasize(line, caption.text(), caption.index(), line.box().width(), !line.disabled());
            }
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

        int rows(boolean outline) {
            return items.size() + (outlined(outline) ? 2 : 0);
        }

        boolean outlined(boolean automatic) {
            return bordered == null ? automatic : bordered;
        }

        private Menu(String label, List<Group> groups) {
            this.label = label;
            menuId = label;
            if (groups.isEmpty() || groups.size() > 16) {
                throw new IllegalArgumentException("Expected 1–16 menu groups");
            }
            HashSet<String> ids = new HashSet<>();
            Set<Character> letters = new HashSet<>();
            for (Group group : groups) {
                for (Command command : group.commands()) {
                    if (items.size() == 64 || !ids.add(command.id())) {
                        throw new IllegalArgumentException("Too many commands or duplicate ID");
                    }
                    Item item = new Item(group.label(), command);
                    char letter = item.caption.key();
                    if (letter != 0 && !letters.add(letter)) {
                        throw new IllegalArgumentException("Duplicate menu item mnemonic: " + letter);
                    }
                    items.add(item);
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
                resize(box, false);
            }
        }

        void resize(org.egothor.savrita.layout.Rect box, boolean outline) {
            inset = outlined(outline) && box.height() >= 3 && box.width() >= 3 ? 1 : 0;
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
        public Menu shortcuts(Map<String, String> hints) {
            hints.forEach((id, hint) -> {
                caption(hint);
                if (items.stream().noneMatch(item -> !item.separator() && item.command.id().equals(id))) {
                    throw new IllegalArgumentException("Unknown command " + id);
                }
            });
            shortcuts = Map.copyOf(hints);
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
            Map<String, String> hints = new HashMap<>(shortcuts);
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
            openAt(rotating ? index : 0);
        }

        private void openAt(int position) {
            invocation.mutation();
            int previous = index;
            index = position;
            if (!rotating) {
                first = 0;
                height = items.size();
            }
            dismissChild();
            cancelPress();
            reveal();
            boolean opening = !open;
            open = true;
            invalidate.run();
            if (opening) {
                if (system && invocation.root() != null) {
                    invocation.root().hostMenuOpened();
                }
                notifyListeners(Kind.OPENED, items.get(index).command, null, null);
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
                if (system && !canvas.legacy()) {
                    int width = canvas.box().width();
                    if (open || canvas.focused()) {
                        canvas = canvas.clear(new org.egothor.savrita.layout.Rect(0, 0, width, 1),
                                canvas.monochrome() ? "menuItem monoFocus" : "menuItem", "focus");
                    }
                    canvas.text(0, Math.max(0, (width - 1) / 2), canvas.glyph(Role.SYSTEM_MENU));
                } else {
                    String prefix = marker(canvas);
                    String heading = prefix + (system ? canvas.glyph(Role.SYSTEM_MENU) : label);
                    View.Canvas line = !canvas.legacy() && canvas.focused()
                            ? canvas.strip(0, 0, canvas.box().width(), "menuItem", "focus") : canvas;
                    line.text(0, heading);
                    if (headingIndex >= 0) {
                        emphasize(line, heading, prefix.length() + headingIndex, line.box().width(), !line.disabled());
                    }
                }
                return;
            }
            if (inset > 0) {
                canvas = canvas.menuInterior();
            }
            Map<Supplier<String>, String> selected = radios.isEmpty()
                    ? Map.of() : new IdentityHashMap<>();
            for (int row = 0; row < Math.min(items.size(), canvas.box().height()); row++) {
                if (!canvas.visible(row, 0, canvas.box().width())) {
                    continue;
                }
                Menu.Item item = items.get(itemAt(row));
                if (item.separator()) {
                    canvas.strip(row, 0, canvas.box().width(), "menuSeparator", "")
                            .repeat(0, 0, canvas.box().width(), canvas.rule());
                    continue;
                }
                boolean enabled = enabled(item.command);
                String state = !enabled ? "disabled" : row + inset == selectedRow() ? "focus" : "";
                String role = !canvas.legacy() && canvas.monochrome() ? "menuItem monoFocus" : "menuItem";
                View.Canvas line = canvas.strip(row, 0, canvas.box().width(), role, state);
                String prefix = !enabled ? "-" : row + inset == selectedRow() ? marker(canvas) : " ";
                int groupIndex = groupIndex(item.command);
                boolean caption = showGroups && (groupIndex < 0 || !item.group.equals(item.caption.text()));
                String start = prefix + mark(item.command.id(), enabled, canvas, selected);
                String lead = start + (caption ? item.group + ": " : "");
                String text = lead + item.caption.text();
                if (!canvas.legacy() && dialogs.contains(item.command.id())) {
                    text += canvas.glyph(Role.DIALOG);
                }
                String hint = shortcuts.get(item.command.id());
                if (submenus.containsKey(item.command.id())) {
                    String arrow = explicitIndicator && !canvas.asciiGlyphs() && !canvas.basicGlyphs()
                            ? indicator.glyph : canvas.glyph(Role.SUBMENU);
                    hint = hint == null ? arrow : hint + " " + arrow;
                }
                int limit = line.box().width();
                if (hint == null) {
                    line.text(0, text);
                } else {
                    if (canvas.asciiGlyphs() || canvas.basicGlyphs()) {
                        hint = hint.replace('⌘', '@');
                    }
                    int column = Math.max(0, line.box().width() - Editor.cells(hint, canvas.ascii()) - 1);
                    limit = Math.max(0, column - 2);
                    line.text(0, 0, limit, text);
                    if (canvas.legacy() || !canvas.color()) {
                        line.shortcutKey(column, hint, enabled);
                    } else {
                        line.strip(0, column, Math.max(0, line.box().width() - column), "menuHint", state).text(0, hint);
                    }
                }
                if (groupIndex >= 0 && showGroups) {
                    emphasize(line, text, start.length() + groupIndex, limit, enabled);
                }
                if (item.caption.index() >= 0) {
                    emphasize(line, text, lead.length() + item.caption.index(), limit, enabled);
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
            invocation.mutation();
            if (!input.standard()) {
                return open;
            }
            if (!open) {
                if (input.key() == Key.ENTER) {
                    open();
                    return true;
                }
                return false;
            }
            if (child != null) {
                if (input.key() == Key.NEXT || input.key() == Key.PREVIOUS) {
                    dismiss(Observation.Dismissal.TRAVERSAL);
                    return false;
                }
                child.handle(input);
                if (child != null && !child.opened()) {
                    child = null;
                }
                return true;
            }
            if (selectMnemonic(input)) {
                activateItem(true);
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
                case RIGHT, ENTER -> activateItem(input.key() == Key.ENTER);
                case LEFT -> dismiss(Observation.Dismissal.BACK);
                case ESCAPE -> dismiss(Observation.Dismissal.ESCAPE);
                case NEXT, PREVIOUS -> {
                    dismiss(Observation.Dismissal.TRAVERSAL);
                    return false;
                }
                default -> { }
            }
            highlight(previous);
            return true;
        }

        private void activateItem(boolean invokeLeaf) {
            Item item = items.get(index);
            if (!enabled(item.command)) {
                return;
            }
            Menu branch = submenus.get(item.command.id());
            if (branch != null) {
                child = branch;
                child.open();
            } else if (invokeLeaf) {
                Menu top = this;
                while (top.parent != null) {
                    top = top.parent;
                }
                top.dismiss(Observation.Dismissal.ACTIVATION);
                if (invocation.invoke(Observation.Surface.MENU, item.command,
                        invocation.cause(Observation.Cause.KEYBOARD))) {
                    notifyListeners(Kind.ACTIVATED, item.command, null, null);
                }
            }
        }

        boolean hasMnemonic(char letter) {
            if (child != null) {
                return child.hasMnemonic(letter);
            }
            return headings.containsKey(letter) || items.stream()
                    .anyMatch(item -> !item.separator() && item.caption.key() == letter);
        }

        // A marked item takes priority over a group heading at the current level.
        private boolean selectMnemonic(Input input) {
            if ((input.key() != Key.TEXT && input.key() != Key.MNEMONIC) || input.text().length() != 1) {
                return false;
            }
            char letter = input.text().charAt(0);
            if (!Caption.isAsciiLetter(letter)) {
                return false;
            }
            letter = Character.toLowerCase(letter);
            for (int position = 0; position < items.size(); position++) {
                Item item = items.get(position);
                if (!item.separator() && item.caption.key() == letter) {
                    select(position);
                    return true;
                }
            }
            if (headings.containsKey(letter)) {
                openHeading(letter);
            }
            return false;
        }

        private void highlight(int previous) {
            reveal();
            if (previous != index) {
                notifyListeners(Kind.HIGHLIGHTED, items.get(index).command, items.get(previous).command.id(), null);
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
                child.dismiss(Observation.Dismissal.REPLACED);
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
            invocation.mutation();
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
            invocation.mutation();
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

        /**
         * Discards a pending pointer activation and retains the highlight. With no pending press this
         * operation has no effect.
         */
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
            invocation.mutation();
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
            dismiss(Observation.Dismissal.BLUR);
        }

        void dismiss() {
            dismiss(Observation.Dismissal.PROGRAMMATIC);
        }

        private void dismiss(Observation.Dismissal reason) {
            invocation.mutation();
            if (child != null) {
                child.dismiss(reason);
                child = null;
            }
            cancelPress();
            if (open) {
                open = false;
                notifyListeners(Kind.CLOSED, items.get(index).command, items.get(index).command.id(), reason);
            }
        }
    }
}
