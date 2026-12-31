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
public final class Form implements FormChanges {
    /**
     * Identifies the destination for input in the standalone form. Focus can move between editing and
     * submission without changing the field value.
     */
    public enum Focus {
        /**
         * The single-line editor. Input is routed to the editor for changes to the draft value.
         */
        FIELD,
        /**
         * The action button. Activation requests submission through the form action.
         */
        BUTTON
    }

    /**
     * A standalone form moved between its editor and action.
     *
     * @param previous prior destination
     * @param current new destination
     * @param cause origin of the transition
     */
    public record FocusChange(Focus previous, Focus current, Observation.Cause cause) {}

    private final String label;
    private final String button;
    private final Function<String, String> action;
    private final Editor editor = new Editor();
    private final Messages messages;
    private String status;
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
        this(label, button, action, UiOptions.DEFAULT.messages());
    }

    /**
     * Configures the compact form with explicit framework messages.
     *
     * @param label ASCII field caption of 1–6 characters
     * @param button ASCII button caption of 1–16 characters
     * @param action synchronous owner-thread operation returning the status
     * @param messages startup language for guidance and validation
     * @throws IllegalArgumentException for invalid captions
     * @throws NullPointerException for null arguments
     */
    public Form(String label, String button, Function<String, String> action, Messages messages) {
        this.messages = Objects.requireNonNull(messages);
        status = messages.text("suggestion.ready");
        editor.messages = messages;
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
        Observation.Cause prior = events.begin(Observation.Cause.KEYBOARD);
        try {
            Focus previous = focus;
            route(input);
            if (previous != focus && focusChanges != null && focusChanges.active()) {
                focusChanges.emit(new FocusChange(previous, focus, events.cause()));
            }
        } finally {
            events.end(prior);
        }
    }

    private final ControlEvents events = new ControlEvents();
    private final EditEvents edits = new EditEvents(events, editor, false);
    private Delivery.Signal<FocusChange> focusChanges;
    private Delivery.Signal<Observation.FormChange> changes;

    /**
     * Observes changes between editor and button focus, without initial replay.
     * The event compares the previous and new focus targets. A repeated focus operation is silent. Close the
     * registration on the owner thread. Detachment retires it.
     *
     * @param listener owner-thread observer
     * @return scoped removal handle
     */
    public Observation.Subscription observeFocus(java.util.function.Consumer<FocusChange> listener) {
        if (focusChanges == null) {
            focusChanges = events.signal();
        }
        return focusChanges.subscribe(listener);
    }

    /**
     * Exposes ordinary text and caret changes. The form has no independent scroll position.
     *
     * @return shared editor capability for the lifetime of the form
     */
    public TextChanges textChanges() {
        return edits.ordinary();
    }

    /**
     * Observes refused edits and cleared warnings without exposing rejected input.
     * The event carries safe validity and rejection flags. It excludes the rejected input and error text.
     * Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener owner-thread observer without replay
     * @return scoped removal handle
     */
    public Observation.Subscription observeValidation(java.util.function.Consumer<Observation.Validation> listener) {
        return edits.validation(listener);
    }

    @Override public Observation.Subscription observeForm(java.util.function.Consumer<Observation.FormChange> listener) {
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    private void publish(Observation.FormKind kind) {
        if (changes != null && changes.active()) {
            changes.emit(new Observation.FormChange(this, kind, false, java.util.List.of(), events.cause()));
        }
    }

    private void route(Input input) {
        if (!input.standard()) {
            return;
        }
        switch (input.key()) {
            case NEXT, PREVIOUS, UP, DOWN -> focus = focus == Focus.FIELD ? Focus.BUTTON : Focus.FIELD;
            case ENTER -> {
                if (focus == Focus.BUTTON) {
                    publish(Observation.FormKind.SUBMITTED);
                    try {
                        status = Objects.requireNonNull(action.apply(editor.value));
                    } catch (RuntimeException failure) {
                        publish(Observation.FormKind.FAILED);
                        throw failure;
                    }
                } else {
                    focus = Focus.BUTTON;
                }
            }
            case TEXT, PASTE_TEXT, BACKSPACE, DELETE, HOME, END, LEFT, RIGHT, PASTE_LIMIT -> {
                if (focus == Focus.FIELD || input.key() == Key.PASTE_LIMIT) {
                    EditEvents.Before before = edits.before(0, 0);
                    String previous = editor.value;
                    String warning = editor.warning;
                    if (editor.edit(input)) {
                        status = editor.warning == null ? messages.text("suggestion.ready") : editor.warning;
                        edits.after(before, !previous.equals(editor.value), 0, 0);
                        if (editor.rejected() || !Objects.equals(warning, editor.warning)) {
                            edits.validate(editor.warning != null, editor.rejected());
                        }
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
            String hint = messages.text(box.width() < 6 ? "screen.quit" : "screen.quitHint");
            frame.text(box.top(1), 0, hint, false);
            frame.text(box.below(1).top(1), 0, messages.format("screen.resize", 20, 4), false);
            return;
        }
        frame.text(box.top(1), 0, messages.text("screen.title"), false);
        boolean field = focus == Focus.FIELD;
        Rect fieldRow = box.below(1).top(1);
        if (field) {
            frame.text(fieldRow, 0, " ".repeat(Math.min(fieldRow.width(), 4096)), true);
        }
        Rect[] columns = fieldRow.split(Editor.cells(label, frame.profile().ascii()) + 3);
        frame.text(columns[0], 0, (field ? ">" : " ") + label + ": ", field);
        editor.paintForm(frame, columns[1], field);
        frame.text(box.below(2).top(1), 0, (field ? " " : ">") + "[" + button + "]", !field);
        frame.text(box.below(3).top(1), 0, status, false);
    }
}
