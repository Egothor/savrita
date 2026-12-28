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

import java.util.Objects;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Invokes a shared {@link Command} through keyboard or pointer input.
 * The command controls availability and rechecks it on activation. A deferred
 * click is cancelled if the pointer leaves the face or focus changes.
 */
public class Button implements View {
    private final Command command;
    private boolean primary;
    private boolean pressed;
    private int inset;
    private int width;
    private boolean color;

    /**
     * Creates an independently focusable command button.
     *
     * @param command action shared with other presentations, including its eligibility predicate
     * @throws NullPointerException for a null command
     */
    public Button(Command command) {
        this.command = Objects.requireNonNull(command);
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
        width = Editor.cells(command.label()) + (primary ? 5 : 3);
        inset = box.width() >= width + 2 ? 1 : 0;
    }

    /**
     * Draws the command label, focus marker and default-action indicator.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        color = canvas.color();
        boolean down = pressed && command.enabled();
        String state = !command.enabled() ? "disabled" : down ? "pressed" : canvas.focused() ? "focus" : "";
        int face = width - (color ? 1 : 0);
        View.Canvas button = canvas.strip(0, inset, face, "button", state);
        if (!down && button.shadowed()) {
            canvas.buttonShadow(inset, face);
        }
        String marker = !command.enabled() ? "-" : canvas.focused() ? ">" : " ";
        button.text(0, caption(canvas, command, marker, down));
    }

    /**
     * Keeps focus and the default action distinguishable in a fixed-width face.
     *
     * @param canvas current terminal presentation
     * @param command command whose label is displayed
     * @param marker focus or availability marker
     * @param down whether the face is pressed
     * @return caption for the current button state
     */
    static String caption(Canvas canvas, Command command, String marker, boolean down) {
        if (down) {
            return ">" + command.label() + "<";
        }
        if (canvas.defaultButton(command)) {
            String symbol = canvas.ascii() ? "*" : "↵";
            return (canvas.color() ? " " : marker) + command.label() + " " + symbol + " ";
        }
        return canvas.color() ? " " + command.label() + " " : marker + "[" + command.label() + "]";
    }

    private boolean inside(int row, int column) {
        int face = (width == 0 ? Editor.cells(command.label()) + 3 : width) - (color ? 1 : 0);
        return row == 0 && column >= inset && column < inset + face;
    }

    /**
     * Invokes the command for a click inside the button face.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the command ran
     */
    @Override public boolean hit(int row, int column) {
        return inside(row, column) && command.invoke();
    }

    /**
     * Arms an enabled button until release or cancellation.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the press was captured inside the face
     */
    @Override public boolean press(int row, int column) {
        pressed = inside(row, column) && command.enabled();
        return pressed;
    }

    /**
     * Cancels the pending activation when the pointer leaves the face.
     *
     * @param row pointer row relative to the content origin
     * @param column pointer column relative to the content origin
     */
    @Override public void drag(int row, int column) {
        pressed &= inside(row, column);
    }

    /**
     * Invokes the command if the press is still armed and the pointer is inside the face.
     *
     * @param row release row relative to the content origin
     * @param column release column relative to the content origin
     */
    @Override public void release(int row, int column) {
        boolean activate = pressed && inside(row, column);
        pressed = false;
        if (activate) {
            command.invoke();
        }
    }

    /**
     * Disarms the button without invoking its command.
     * A subsequent release has no effect until another press arms the button.
     */
    @Override public void cancelPress() {
        pressed = false;
    }

    /**
     * Cancels any pending activation when the button loses focus.
     * The next focus target receives input without a pending button press.
     */
    @Override public void blur() {
        pressed = false;
    }

    /**
     * Invokes the command for Enter or a single space.
     *
     * @param input focused keyboard or text event
     * @return true if the command ran
     */
    @Override public boolean handle(Input input) {
        return (input.key() == Key.ENTER || input.space()) && command.invoke();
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
