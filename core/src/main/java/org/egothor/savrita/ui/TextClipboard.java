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
import java.util.function.Consumer;
import org.egothor.savrita.ui.Observation.Cause;
import org.egothor.savrita.ui.Observation.Subscription;

/**
 * Session-local plain text commands for the active ordinary text control.
 * Text stays in this root until replaced or discarded at close. The service
 * neither reads nor exports the operating system clipboard.
 */
public final class TextClipboard {
    /**
     * Maximum stored UTF-16 units, including line feeds.
     */
    public static final int LIMIT = 65_536;

    /**
     * An explicit editing request or an automatic availability transition.
     */
    public enum Action {
        /**
         * Copy the selected logical text.
         */
        COPY,
        /**
         * Copy and delete the selection together.
         */
        CUT,
        /**
         * Insert text from this root.
         */
        PASTE,
        /**
         * Select the available logical text.
         */
        SELECT_ALL
    }

    /**
     * Disposition of a request or a change in eligibility.
     */
    public enum Result {
        /**
         * The operation was admitted.
         */
        APPLIED,
        /**
         * No eligible target, selection or clipboard value.
         */
        UNAVAILABLE,
        /**
         * The complete range or replacement could not be admitted.
         */
        REJECTED,
        /**
         * The requested selection was already current.
         */
        UNCHANGED,
        /**
         * Eligibility changed independently of the command.
         */
        AVAILABILITY
    }

    /**
     * Eligibility at a single instant. An eligible operation can still fail
     * an admission check, such as a field's smaller size limit.
     *
     * @param copy the active target has a selection
     * @param cut the selection is also editable
     * @param paste the target is editable and this clipboard is occupied
     * @param selectAll the target supports selection
     * @param occupied this root holds a clipboard value
     */
    public record Availability(boolean copy, boolean cut, boolean paste, boolean selectAll, boolean occupied) {}

    /**
     * Redacted operation or availability transition. No target contents,
     * lengths, paths or diagnostics are part of this event.
     *
     * @param action request, or null for an independent availability transition
     * @param result disposition
     * @param before prior eligibility
     * @param after committed eligibility
     * @param cause origin of the transition
     */
    public record Change(Action action, Result result, Availability before, Availability after, Cause cause) {}

    private final Root root;
    private final Delivery delivery;
    private final Command copy;
    private final Command cut;
    private final Command paste;
    private final Command selectAll;
    private String value;
    private Delivery.Signal<Change> changes;
    private Availability last;
    private boolean applying;

    TextClipboard(Root root) {
        this.root = root;
        delivery = root.delivery();
        copy = command(Action.COPY, "copy", root.messages().text("clipboard.copy"));
        cut = command(Action.CUT, "cut", root.messages().text("clipboard.cut"));
        paste = command(Action.PASTE, "paste", root.messages().text("clipboard.paste"));
        selectAll = command(Action.SELECT_ALL, "selectAll", root.messages().text("clipboard.selectAll"));
    }

    private Command command(Action action, String id, String label) {
        return new Command("clipboard." + id, label, () -> enabled(action, available()), () -> request(action));
    }

    /**
     * Supplies the shared command for keyboard and menu copy.
     *
     * @return the same command throughout this root's life
     */
    public Command copy() {
        return copy;
    }

    /**
     * Supplies the shared command for cutting ordinary editable text.
     *
     * @return the root's cut command
     */
    public Command cut() {
        return cut;
    }

    /**
     * Supplies the shared command for inserting the in-app value.
     *
     * @return the root's paste command
     */
    public Command paste() {
        return paste;
    }

    /**
     * Supplies the shared command for selecting text at the active target.
     *
     * @return the root's selection command
     */
    public Command selectAll() {
        return selectAll;
    }

    /**
     * Checks current eligibility without obtaining text or scheduling work.
     *
     * @return current eligibility and occupancy
     * @throws IllegalStateException on another thread or after root closure
     */
    public Availability available() {
        View target = root.clipboardTarget();
        Editor editor = editor(target);
        boolean selected = editor != null && editor.selected();
        boolean writable = editor != null && (!(target instanceof Controls.Field field) || field.clipboardWritable());
        boolean selectable = editor != null;
        if (target instanceof DocumentSurface surface && !surface.closed()) {
            selectable = surface.canSelectAll();
            selected = surface.hasSelection();
            writable = surface.writable();
        }
        return new Availability(selected, selected && writable, writable && value != null, selectable, value != null);
    }

    static Editor editor(View target) {
        return switch (target) {
            case Controls.Field field -> field.clipboardEditor();
            case Controls.Choice choice -> choice.clipboardEditor();
            case null, default -> null;
        };
    }

    private static boolean enabled(Action action, Availability state) {
        return switch (action) {
            case COPY -> state.copy();
            case CUT -> state.cut();
            case PASTE -> state.paste();
            case SELECT_ALL -> state.selectAll();
        };
    }

    /**
     * Observes committed operations and eligibility changes without replay.
     * A registration belongs to the root owner. Closing it removes future
     * deliveries, and closing the root retires all registrations.
     *
     * @param listener receives bounded redacted transitions in FIFO order
     * @return owner-thread subscription
     */
    public Subscription observe(Consumer<Change> listener) {
        root.activeScope();
        if (changes == null || !changes.active()) {
            changes = new Delivery.Signal<>(delivery);
            last = available();
        }
        return changes.subscribe(listener);
    }

    void changed() {
        if (!applying && changes != null && changes.active()) {
            Availability next = available();
            if (!next.equals(last)) {
                Change change = new Change(null, Result.AVAILABILITY, last, next, delivery.cause());
                last = next;
                changes.emit(change);
            }
        }
    }

    /**
     * Explicitly requests a command, including an unavailable request.
     * Eligibility and the active target are checked at execution time.
     * A failed cut or paste leaves both text and clipboard intact.
     *
     * @param action requested operation
     * @return the disposition of this request
     * @throws IllegalStateException on another thread or after closure
     */
    public Result request(Action action) {
        Objects.requireNonNull(action);
        Availability before = available();
        Cause prior = delivery.begin(delivery.cause());
        applying = true;
        try {
            Result result = Result.UNAVAILABLE;
            if (enabled(action, before)) {
                View target = root.clipboardTarget();
                if (action == Action.SELECT_ALL && target instanceof DocumentSurface surface
                        && surface.allSelected()) {
                    result = Result.UNCHANGED;
                } else {
                    result = apply(action, target) ? Result.APPLIED : Result.REJECTED;
                }
            }
            if (changes != null && changes.active()) {
                last = available();
                changes.emit(new Change(action, result, before, last, delivery.cause()));
            }
            return result;
        } finally {
            applying = false;
            delivery.end(prior);
        }
    }

    private boolean apply(Action action, View target) {
        if (action == Action.SELECT_ALL) {
            if (target instanceof DocumentSurface surface) {
                surface.selectAllText();
                return true;
            }
            return edit(target, null);
        }
        if (action == Action.PASTE) {
            return edit(target, value);
        }
        String text = selection(target);
        if (text == null) {
            return false;
        }
        if (action == Action.CUT && !edit(target, "")) {
            return false;
        }
        value = text;
        return true;
    }

    static String selection(View target) {
        String text = target instanceof DocumentSurface surface ? surface.selected() : editor(target).selection();
        return text != null && !text.isEmpty() && text.length() <= LIMIT && valid(text) ? text : null;
    }

    private static boolean valid(String text) {
        return text.codePoints().noneMatch(unit -> unit >= Character.MIN_SURROGATE && unit <= Character.MAX_SURROGATE
                || Character.isISOControl(unit) && unit != '\n' && unit != '\t');
    }

    private static boolean edit(View target, String text) {
        return switch (target) {
            case DocumentSurface surface -> text.isEmpty() ? surface.cut() : surface.paste(text);
            case Controls.Field field -> field.clipboardEdit(text);
            case Controls.Choice choice -> choice.clipboardEdit(text);
            default -> false;
        };
    }

    void close() {
        value = null;
        if (changes != null) {
            changes.retire();
        }
    }
}
