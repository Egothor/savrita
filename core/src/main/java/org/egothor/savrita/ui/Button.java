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
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Invokes a shared {@link Command} through keyboard or pointer input.
 * The command controls availability and rechecks it on activation. A deferred
 * click activates only on release inside the face while capture is valid.
 */
public class Button implements View {
    /** Notifications for one accepted gesture, in delivery order. */
    public enum Kind {
        /** The button accepted the press. */
        PRESSED,
        /** The gesture ended without executing the command. */
        RELEASED_WITHOUT_ACTION,
        /** The command returned successfully. */
        RELEASED_WITH_ACTION
    }

    /** Input that started a gesture. */
    public enum Source {
        /** Pointer press or direct hit. */
        POINTER,
        /** Space or Enter, including default activation. */
        KEYBOARD
    }

    /** Reason for a release without an action. */
    public enum Reason {
        /** The press is pending or the action succeeded. */
        NONE,
        /** The pointer was released outside the visible face. */
        OUTSIDE,
        /** Capture ended or focus was lost. */
        CANCELLED,
        /** The command became unavailable. */
        DISABLED,
        /** The command threw an exception. */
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

    static final int DEFAULT_SIDE_CELLS = 3;
    private final Command command;
    private final int sideCells;
    private final List<Consumer<Event>> listeners = new ArrayList<>();
    private boolean primary;
    private boolean captured;
    private boolean pressed;
    private int inset;
    private int width;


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
     * Creates a button with equal space on both sides of the caption.
     *
     * @param command shared action
     * @param sideCells cells per side including the outer edge, from 2 through 128
     * @throws IllegalArgumentException for an invalid side width
     * @throws NullPointerException for a null command
     */
    public Button(Command command, int sideCells) {
        this.command = Objects.requireNonNull(command);
        this.sideCells = checkedSideCells(sideCells);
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

    /**
     * Checks whether the shared command is currently available.
     *
     * @return true when the command is enabled
     */
    @Override public boolean focusable() {
        return command.enabled();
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
        width = faceWidth(command, primary, sideCells);
        inset = box.width() >= width + 2 ? 1 : 0;
    }

    static int faceWidth(Command command, boolean primary, int sideCells) {
        return Editor.cells(command.label()) + 2 * sideCells + (primary ? 2 : 0);
    }

    /**
     * Draws the command label, focus marker and default-action indicator.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        paintFace(canvas, command, 0, inset, width, canvas.focused(), pressed, true);
    }

    static void paintFace(Canvas canvas, Command command, int row, int start, int width,
                          boolean focused, boolean pressed, boolean allowShadow) {
        boolean enabled = command.enabled();
        boolean down = enabled && pressed;
        String state = !enabled ? "disabled" : down ? "pressed" : focused ? "focus" : "";
        View.Canvas face = canvas.strip(row, start, width, "button", state);
        boolean shadow = !down && allowShadow && face.shadowed() && canvas.buttonShadow(row, start, width);
        String label = command.label();
        if (canvas.defaultButton(command)) {
            label += canvas.ascii() ? " *" : " ↵";
        }
        // Keep the label stationary. The outer padding cells carry the outline.
        String left = down ? "<" : shadow ? " " : "[";
        String right = down ? ">" : shadow ? " " : "]";
        String marker = !enabled ? "-" : focused && !canvas.color() ? ">" : " ";
        int padding = width - Editor.cells(label);
        int before = padding / 2;
        face.text(0, left + marker + " ".repeat(before - 2) + label + " ".repeat(padding - before - 1));
        // ASCII replaces a wide glyph with a single cell. Keep the edge at the hit boundary.
        face.text(0, width - 1, right);
    }

    private boolean inside(int row, int column) {
        int face = width == 0 ? faceWidth(command, primary, sideCells) : width;
        return row == 0 && column >= inset && column < inset + face;
    }

    private boolean activate(Source source) {
        if (!command.enabled()) {
            return false;
        }
        notifyListeners(Kind.PRESSED, source, Reason.NONE);
        return invoke(source);
    }

    private boolean invoke(Source source) {
        boolean ran;
        try {
            ran = command.invoke();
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
        return (input.key() == Key.ENTER || input.space()) && activate(Source.KEYBOARD);
    }

    /**
     * Defers Enter to the window default action.
     *
     * @return false so the window can dispatch Enter
     */
    @Override public boolean handleDefaultEnter() {
        return false;
    }
}
