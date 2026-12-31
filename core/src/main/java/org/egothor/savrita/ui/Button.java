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
import java.util.Objects;
import java.util.function.Consumer;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Invokes a shared {@link Command} through keyboard or pointer input.
 * The command controls availability and rechecks it on activation. A deferred
 * click activates only on release inside the face while capture is valid.
 */
public class Button implements View, Profiled {
    /**
     * Describes one accepted gesture. A press precedes the corresponding release outcome.
     */
    public enum Kind {
        /**
         * The button accepted the gesture. The command has yet to execute.
         */
        PRESSED,
        /**
         * The gesture ended without a successful command. Inspect the reason to distinguish cancellation,
         * denial and failure.
         */
        RELEASED_WITHOUT_ACTION,
        /**
         * The command returned successfully. The notification follows the handler.
         */
        RELEASED_WITH_ACTION
    }

    /**
     * Identifies how a gesture began. The release retains that source even if focus changes.
     */
    public enum Source {
        /**
         * The gesture began with a pointer press or direct hit. A captured press can end outside the face.
         */
        POINTER,
        /**
         * Space, Enter, a mnemonic or default activation initiated the gesture. A pointer release is unnecessary.
         */
        KEYBOARD
    }

    /**
     * Explains why a press did not execute its command. A pending press or successful action uses NONE.
     */
    public enum Reason {
        /**
         * No failure reason applies. This value accompanies a pending press or successful action.
         */
        NONE,
        /**
         * The pointer left the visible face before release. The original command was not activated.
         */
        OUTSIDE,
        /**
         * Capture ended or focus was lost. The pending gesture can no longer activate the command.
         */
        CANCELLED,
        /**
         * Availability changed before invocation. The command was disabled at the point of execution.
         */
        DISABLED,
        /**
         * The command threw an exception. The outcome carries the failure category rather than the
         * exception.
         */
        FAILED
    }

    /**
     * A synchronous notification on the UI owner thread.
     *
     * @param button originating control
     * @param kind gesture phase
     * @param source input device
     * @param reason outcome detail
     */
    public record Event(Button button, Kind kind, Source source, Reason reason) {}

    /**
     * Controls semantic emphasis on the button face. The window chooses its default action independently.
     */
    public enum Variant {
        /**
         * Emphasizes the main action. Keyboard default activation is configured separately.
         */
        PRIMARY,
        /**
         * Presents an ordinary alternative. The command retains its own availability rules.
         */
        SECONDARY,
        /**
         * Reduces visual emphasis for a supporting action. Its hit target remains the button face.
         */
        TERTIARY,
        /**
         * Highlights a potentially destructive operation. The application supplies any confirmation policy.
         */
        DESTRUCTIVE
    }

    /**
     * Selects the face decoration in current presentation. Theme support and available space determine
     * whether a shadow fits.
     */
    public enum Chrome {
        /**
         * Uses fixed padding and a flat face in current presentation. No shadow is allocated.
         */
        FLAT,
        /**
         * Places brackets around the label. A theme may add a shadow when space permits.
         */
        BRACKET,
        /**
         * Requests a shadow where supported. Brackets provide the fallback when the shadow cannot fit.
         */
        SHADOW
    }

    private Variant variant = Variant.SECONDARY;
    private Chrome chrome = Chrome.BRACKET;
    private Runnable invalidate = () -> {};

    /**
     * Sets modern emphasis and decoration without changing hit geometry.
     *
     * @param variant semantic emphasis
     * @param chrome face decoration
     * @return this button
     * @throws NullPointerException for a null argument
     */
    public Button appearance(Variant variant, Chrome chrome) {
        invocation.mutation();
        Objects.requireNonNull(variant);
        Objects.requireNonNull(chrome);
        if (this.variant != variant || this.chrome != chrome) {
            this.variant = variant;
            this.chrome = chrome;
            invalidate.run();
        }
        return this;
    }

    /**
     * Receives the redraw signal for an appearance change.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override public void attached(Runnable invalidate) {
        this.invalidate = Objects.requireNonNull(invalidate);
    }

    static final int DEFAULT_SIDE_CELLS = 3;
    private final Invocation invocation = new Invocation();

    Invocation invocation() {
        return invocation;
    }

    private final Command command;
    private final Controls.Menu.Caption caption;
    private final String hint;
    private final int sideCells;
    private final List<Consumer<Event>> listeners = new ArrayList<>();
    private boolean primary;
    private boolean captured;
    private boolean pressed;
    private int inset;
    private int width;
    private boolean ascii;

    @Override public void asciiLayout(boolean ascii) {
        this.ascii = ascii;
    }

    /**
     * Creates an independently focusable command button.
     *
     * @param command action shared with other presentations, including its eligibility predicate
     * @throws NullPointerException for a null command
     */
    public Button(Command command) {
        this(command, DEFAULT_SIDE_CELLS);
    }

    /**
     * Creates a button with a separately styled key designation before the caption.
     * The hint describes a binding supplied by the application.
     *
     * @param command shared action
     * @param hint nonblank designation of at most 128 UTF-16 units
     * @throws IllegalArgumentException for an invalid hint
     * @throws NullPointerException for a null argument
     */
    public Button(Command command, String hint) {
        this(command, DEFAULT_SIDE_CELLS, Controls.caption(hint));
    }

    /**
     * Creates a button with equal space on both sides of the caption.
     *
     * @param command shared action
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @throws IllegalArgumentException for an invalid side width
     * @throws NullPointerException for a null command
     */
    public Button(Command command, int sideCells) {
        this(command, sideCells, "");
    }

    private Button(Command command, int sideCells, String hint) {
        this.command = Objects.requireNonNull(command);
        this.sideCells = checkedSideCells(sideCells);
        caption = command.caption();
        this.hint = hint;
    }

    Controls.Menu.Caption caption() {
        return caption;
    }

    static int checkedSideCells(int sideCells) {
        if (sideCells < 2 || sideCells > 128) {
            throw new IllegalArgumentException("Expected 2 to 128 cells per side");
        }
        return sideCells;
    }

    /**
     * Exposes the button action.
     *
     * @return the shared action
     */
    public final Command command() {
        return command;
    }

    /**
     * Registers an observer once. Changes during delivery apply to the next event.
     * Observers run synchronously and should return promptly without throwing.
     *
     * @param listener observer of this button only
     * @throws NullPointerException for a null observer
     */
    public void addListener(Consumer<Event> listener) {
        Objects.requireNonNull(listener);
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    /**
     * Removes a previously registered observer.
     *
     * @param listener observer to remove
     */
    public void removeListener(Consumer<Event> listener) {
        listeners.remove(listener);
    }

    private void notifyListeners(Kind kind, Source source, Reason reason) {
        if (!listeners.isEmpty()) {
            Event event = new Event(this, kind, source, reason);
            for (Consumer<Event> listener : List.copyOf(listeners)) {
                listener.accept(event);
            }
        }
    }

    private boolean available = true;

    boolean available() {
        return available;
    }

    /**
     * Checks whether the shared command is currently available.
     *
     * @return true when the command is enabled
     */
    @Override public boolean focusable() {
        available = command.enabled();
        return available;
    }

    void defaultCommand(Command action) {
        primary = command == action;
    }

    /**
     * Recomputes the face width and inset for the allocated space.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(org.egothor.savrita.layout.Rect box) {
        width = faceWidth(command, primary, sideCells, ascii, hint);
        inset = box.width() >= width + 2 ? 1 : 0;
    }

    static int faceWidth(Command command, boolean primary, int sideCells, boolean ascii) {
        return faceWidth(command, primary, sideCells, ascii, "");
    }

    static int faceWidth(Command command, boolean primary, int sideCells, boolean ascii, String hint) {
        int shortcut = hint.isEmpty() ? 0 : Editor.cells(hint, ascii) + 1;
        return shortcut + Editor.cells(command.displayLabel(), ascii) + 2 * sideCells + (primary ? 2 : 0);
    }

    /**
     * Draws the command label, focus marker and default-action indicator.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        paintFace(canvas, command, 0, inset, width, canvas.focused(), pressed, true, false, variant, chrome, hint);
    }

    static void paintFace(Canvas canvas, Command command, int row, int start, int width,
                          boolean focused, boolean pressed, boolean allowShadow, boolean selected,
                          Variant variant, Chrome chrome, String hint) {
        boolean enabled = command.enabled();
        boolean down = enabled && pressed;
        String state = !enabled ? "disabled" : down ? "pressed" : focused ? "focus" : "";
        if (!canvas.legacy() && enabled && focused && down) {
            state = "focus pressed";
        }
        if (!canvas.legacy() && enabled && canvas.defaultButton(command)) {
            state = state.isEmpty() ? "default" : state + " default";
        }
        String role = canvas.legacy() ? "button" : "button " + switch (variant) {
            case PRIMARY -> "primary";
            case SECONDARY -> "secondary";
            case TERTIARY -> "tertiary";
            case DESTRUCTIVE -> "destructive";
        };
        // The selection strip styles only the face. The shadow uses the full allocation.
        View.Canvas face = selected && !canvas.legacy()
                ? canvas.strip(row, start, width, "actionSelection", "selected").strip(0, 0, width, role, state)
                : canvas.strip(row, start, width, role, state);
        boolean flat = !canvas.legacy() && chrome == Chrome.FLAT;
        boolean shadow = !flat && !down && allowShadow && (face.shadowed() || !canvas.legacy() && chrome == Chrome.SHADOW)
                && canvas.buttonShadow(row, start, width);
        Controls.Menu.Caption caption = command.caption();
        String label = hint.isEmpty() ? caption.text() : hint + " " + caption.text();
        if (canvas.defaultButton(command)) {
            label += canvas.asciiGlyphs() || canvas.basicGlyphs() ? " *" : " ↵";
        }
        // Keep the label stationary. The outer padding cells carry the outline.
        String left = down ? "<" : shadow || flat ? " " : "[";
        String right = down ? ">" : shadow || flat ? " " : "]";
        String marker = !enabled ? "-" : focused && (!canvas.color() || !canvas.legacy())
                ? canvas.glyph(Role.FOCUS) : " ";
        int padding = width - Editor.cells(label, canvas.ascii());
        int before = padding / 2;
        face.text(0, left + marker + " ".repeat(before - 2) + label + " ".repeat(padding - before - 1));
        int startColumn = before;
        if (!hint.isEmpty()) {
            face.shortcutKey(startColumn, hint, enabled);
            startColumn += Editor.cells(hint, canvas.ascii()) + 1;
        }
        caption.mark(face, startColumn, width - 1);
        // ASCII replaces a wide glyph with a single cell. Keep the edge at the hit boundary.
        face.text(0, width - 1, right);
    }

    boolean inside(int row, int column) {
        int face = width == 0 ? faceWidth(command, primary, sideCells, ascii, hint) : width;
        return row == 0 && column >= inset && column < inset + face;
    }

    private boolean activate(Source source) {
        invocation.mutation();
        if (!command.enabled()) {
            return false;
        }
        notifyListeners(Kind.PRESSED, source, Reason.NONE);
        return invoke(source);
    }

    private boolean invoke(Source source) {
        boolean ran;
        try {
            ran = invocation.invoke(Observation.Surface.BUTTON, command, source == Source.POINTER
                    ? Observation.Cause.POINTER : Observation.Cause.KEYBOARD);
        } catch (RuntimeException | Error failure) {
            notifyListeners(Kind.RELEASED_WITHOUT_ACTION, source, Reason.FAILED);
            throw failure;
        }
        notifyListeners(ran ? Kind.RELEASED_WITH_ACTION : Kind.RELEASED_WITHOUT_ACTION,
                source, ran ? Reason.NONE : Reason.DISABLED);
        return ran;
    }

    /**
     * Invokes the command for a click inside the button face.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the command ran
     */
    @Override public boolean hit(int row, int column) {
        return inside(row, column) && activate(Source.POINTER);
    }

    /**
     * Arms an enabled button until release or cancellation.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the press was captured inside the face
     */
    @Override public boolean press(int row, int column) {
        invocation.mutation();
        cancelPress();
        captured = inside(row, column) && command.enabled();
        pressed = captured;
        if (captured) {
            notifyListeners(Kind.PRESSED, Source.POINTER, Reason.NONE);
        }
        return captured;
    }

    /**
     * Updates the pressed appearance while retaining capture outside the face.
     *
     * @param row pointer row relative to the content origin
     * @param column pointer column relative to the content origin
     */
    @Override public void drag(int row, int column) {
        pressed = captured && inside(row, column);
    }

    /**
     * Invokes the command if the press is still armed and the pointer is inside the face.
     *
     * @param row release row relative to the content origin
     * @param column release column relative to the content origin
     */
    @Override public void release(int row, int column) {
        invocation.mutation();
        if (!inside(row, column)) {
            releaseOutside();
        } else if (captured) {
            captured = false;
            pressed = false;
            invoke(Source.POINTER);
        }
    }

    @Override public void releaseOutside() {
        finishWithoutAction(Reason.OUTSIDE);
    }

    private void finishWithoutAction(Reason reason) {
        invocation.mutation();
        if (captured) {
            captured = false;
            pressed = false;
            notifyListeners(Kind.RELEASED_WITHOUT_ACTION, Source.POINTER, reason);
        }
    }

    /**
     * Disarms the button without invoking its command.
     * A subsequent release has no effect until another press arms the button.
     */
    @Override public void cancelPress() {
        finishWithoutAction(Reason.CANCELLED);
    }

    /**
     * Cancels any pending activation when the button loses focus.
     * The next focus target receives input without a pending button press.
     */
    @Override public void blur() {
        cancelPress();
    }

    /**
     * Invokes the command for Enter or a single space.
     *
     * @param input focused keyboard or text event
     * @return true if the command ran
     */
    @Override public boolean handle(Input input) {
        return input.standard() && (input.key() == Key.ENTER || input.space()) && activate(Source.KEYBOARD);
    }

    /**
     * Gives this focused button priority over the window default.
     *
     * @return true after handling the focused activation
     */
    @Override public boolean handleDefaultEnter() {
        activate(Source.KEYBOARD);
        return true;
    }
}
