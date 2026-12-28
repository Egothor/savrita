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
import java.util.function.Function;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Collects one line of input and displays the result of a synchronous action.
 * Use {@link Session#run(org.egothor.savrita.terminal.Screen, Form)} to present the form and let the session restore the terminal.
 */
public final class Form {
    private enum Focus { FIELD, BUTTON }

    private final String label;
    private final String button;
    private final Function<String, String> action;
    private final Editor editor = new Editor();
    private String status = "Ready";
    private Focus focus = Focus.FIELD;

    /**
     * Creates a form initially focused on the field. The action runs on the UI
     * thread and must return promptly with a non-null status of at most 4096 units.
     *
     * @param label field label of 1–6 printable ASCII characters
     * @param button button text of 1–16 printable ASCII characters
     * @param action synchronous local operation on the original input
     * @throws IllegalArgumentException for invalid labels
     * @throws NullPointerException for a null label, button text or action
     */
    public Form(String label, String button, Function<String, String> action) {
        if (!label.matches("[ -~]{1,6}") || !button.matches("[ -~]{1,16}")) {
            throw new IllegalArgumentException("Invalid control label");
        }
        this.label = label;
        this.button = button;
        this.action = Objects.requireNonNull(action);
    }

    /**
     * Routes keyboard input to the focused control. The session owns resize and quit.
     *
     * @param input one event, with text limited to 128 UTF-16 units in total
     */
    public void handle(Input input) {
        switch (input.key()) {
            case NEXT, PREVIOUS, UP, DOWN -> focus = focus == Focus.FIELD ? Focus.BUTTON : Focus.FIELD;
            case ENTER -> {
                if (focus == Focus.BUTTON) {
                    status = Objects.requireNonNull(action.apply(editor.value));
                } else {
                    focus = Focus.BUTTON;
                }
            }
            case TEXT, BACKSPACE, DELETE, HOME, END, LEFT, RIGHT, PASTE_LIMIT -> {
                if (focus == Focus.FIELD || input.key() == Key.PASTE_LIMIT) {
                    if (editor.edit(input)) {
                        status = editor.warning == null ? "Ready" : editor.warning;
                    }
                }
            }
            default -> { }
        }
    }

    /**
     * Draws the form inside its allocation. Below 20 by 4 cells only the
     * resize and quit guidance is visible. The field shows its trailing text.
     *
     * @param frame unpresented target
     * @param box available cells
     * @throws IllegalStateException if the frame is sealed
     * @throws IllegalArgumentException for an oversized status
     */
    public void paint(Frame frame, Rect box) {
        if (box.width() < 20 || box.height() < 4) {
            String hint = box.width() < 6 ? "Quit" : "Ctrl-Q quit";
            frame.text(box.top(1), 0, hint, false);
            frame.text(box.below(1).top(1), 0, "Resize to 20x4", false);
            return;
        }
        frame.text(box.top(1), 0, "Savrita  Ctrl-Q quit", false);
        boolean field = focus == Focus.FIELD;
        Rect fieldRow = box.below(1).top(1);
        if (field) {
            frame.text(fieldRow, 0, " ".repeat(Math.min(fieldRow.width(), 4096)), true);
        }
        Rect[] columns = fieldRow.split(label.length() + 3);
        frame.text(columns[0], 0, (field ? ">" : " ") + label + ": ", field);
        frame.text(columns[1], 0, editor.tail(columns[1].width()), field);
        frame.text(box.below(2).top(1), 0, (field ? " " : ">") + "[" + button + "]", !field);
        frame.text(box.below(3).top(1), 0, status, false);
    }
}
