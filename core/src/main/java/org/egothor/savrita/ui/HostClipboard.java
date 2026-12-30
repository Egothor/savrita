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

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Observation.Cause;
import org.egothor.savrita.ui.Observation.ScopeId;
import org.egothor.savrita.ui.Observation.Subscription;

/**
 * Optional export of a single authorized logical selection to a host provider.
 * Install it on the root before opening its system menu. The owner advances the
 * same resources as the session and updates the root to adopt completions.
 * No payload reaches observers or the internal clipboard.
 */
public final class HostClipboard {
    /**
     * Admission, dispatch or final disposition of an export.
     */
    public enum Outcome {
        /**
         * The application or its provider disabled export.
         */
        DISABLED,
        /**
         * No compatible provider is available.
         */
        UNAVAILABLE,
        /**
         * The active target has no eligible selection.
         */
        NO_SELECTION,
        /**
         * The resource grant or selected control prohibits export.
         */
        FORBIDDEN,
        /**
         * The complete selection cannot be represented within the limits.
         */
        REJECTED,
        /**
         * An export or its cleanup is outstanding, or capacity is exhausted.
         */
        BUSY,
        /**
         * The owner admitted a bounded snapshot for worker dispatch.
         */
        QUEUED,
        /**
         * The worker has begun provider processing.
         */
        RUNNING,
        /**
         * The helper accepted the submission without a clipboard readback.
         */
        SUBMITTED,
        /**
         * A terminal command was sent without a publication acknowledgement.
         */
        TRANSMITTED,
        /**
         * A known failure prevented submission.
         */
        FAILED,
        /**
         * Cancellation preceded provider dispatch.
         */
        CANCELLED_BEFORE_DISPATCH,
        /**
         * An external effect may have occurred. No retry is performed.
         */
        UNKNOWN
    }

    /**
     * Trusted application adapter. Preparation runs on a bounded resource worker.
     * A native adapter performs its external action there. A terminal adapter
     * defers only its serialized transmission to the owner.
     */
    @FunctionalInterface
    public interface Provider {
        /**
         * Processes one immutable snapshot. Respect cancellation and the deadline
         * across all phases. Never record the payload or launch unrelated operations.
         *
         * @param text validated plain text of at most 65,536 UTF-16 units
         * @param context worker grant and finite deadline
         * @return a non-null single-use owner action returning a terminal outcome
         */
        Supplier<Outcome> prepare(String text, Source.Context context);
    }

    /**
     * A redacted owner-thread transition.
     *
     * @param sequence root-local request number
     * @param before prior disposition
     * @param after new disposition
     * @param cause origin of the transition
     */
    public record Change(long sequence, Outcome before, Outcome after, Cause cause) {}

    private record Prepared(Source.Context context, Supplier<Outcome> action) {}

    // Admission and cancellation race only at the worker boundary. An abandoned
    // worker holds the permit until it really exits, even after logical timeout.
    private static final class Transfer {
        private final AtomicReference<Outcome> phase = new AtomicReference<>(Outcome.QUEUED);
        private final AtomicBoolean occupied;
        private final Provider provider;
        private final String text;

        Transfer(AtomicBoolean occupied, Provider provider, String text) {
            this.occupied = occupied;
            this.provider = provider;
            this.text = text;
        }

        Source.Work<Prepared> prepare(Source.Context context) {
            if (context.cancelled() || !phase.compareAndSet(Outcome.QUEUED, Outcome.RUNNING)) {
                return result(context, () -> Outcome.CANCELLED_BEFORE_DISPATCH);
            }
            try {
                return result(context, Objects.requireNonNull(provider.prepare(text, context)));
            } catch (RuntimeException failure) {
                return result(context, () -> Outcome.UNKNOWN);
            } finally {
                occupied.set(false);
            }
        }

        private static Source.Work<Prepared> result(Source.Context context, Supplier<Outcome> action) {
            return Source.Work.direct(CompletableFuture.completedFuture(new Prepared(context, action)));
        }

        Outcome abandon() {
            if (phase.compareAndSet(Outcome.QUEUED, Outcome.CANCELLED_BEFORE_DISPATCH)) {
                occupied.set(false);
                return Outcome.CANCELLED_BEFORE_DISPATCH;
            }
            return Outcome.UNKNOWN;
        }
    }

    // Only metadata survives while a menu is open. The payload is captured
    // once, at admission, after checking the original selection and grant.
    private record Selection(View view, long revision, int row, int column, int anchorRow, int anchorColumn) {
        static Selection of(View target) {
            if (target instanceof DocumentSurface surface && surface.hasSelection()) {
                return new Selection(surface, surface.generation(), surface.row, surface.column,
                        surface.anchorRow, surface.anchorColumn);
            }
            Editor editor = TextClipboard.editor(target);
            return editor != null && editor.selected()
                    ? new Selection(target, editor.revision(), 0, editor.caret(), 0, editor.anchor()) : null;
        }
    }

    private final Root root;
    private final Resources resources;
    private final long epoch;
    private final Provider provider;
    private final Screen.Key key;
    private final Command command;
    private final AtomicBoolean occupied = new AtomicBoolean();
    private final Delivery.Signal<Change> changes;
    private Outcome outcome = Outcome.NO_SELECTION;
    private long sequence;
    private Selection menuSelection;
    private boolean menu;
    private ScopeId scope;
    private Selection admitted;
    private Transfer transfer;
    private Resources.Read<Long, Prepared> read;

    HostClipboard(Root root, Resources resources, Provider provider, Screen.Key key) {
        this.root = root;
        this.resources = Objects.requireNonNull(resources);
        this.provider = Objects.requireNonNull(provider);
        this.key = Objects.requireNonNull(key);
        if (key != Screen.Key.HOST_COPY && key != Screen.Key.HOST_COPY_ALT) {
            throw new IllegalArgumentException("Expected a host clipboard shortcut");
        }
        epoch = resources.epoch();
        command = new Command("clipboard.host", root.messages().text("clipboard.host"), this::enabled, this::request);
        changes = new Delivery.Signal<>(root.delivery());
    }

    /**
     * Supplies the shared command for this root. An unavailable shortcut is
     * a no-op, and an unavailable menu item cannot be activated.
     *
     * @return stable export command
     */
    public Command command() {
        return command;
    }

    /**
     * Identifies the configured keyboard gesture.
     *
     * @return the system menu's shortcut caption
     */
    public String shortcut() {
        return key == Screen.Key.HOST_COPY ? "Ctrl+Alt+C" : "Ctrl+Alt+Y";
    }

    /**
     * Reads the current or most recent disposition without accessing text.
     *
     * @return last committed transition, initially no selection
     * @throws IllegalStateException on another thread or after root closure
     */
    public Outcome outcome() {
        root.activeScope();
        return outcome;
    }

    /**
     * Registers an owner-thread observer without replay. The root retires
     * registrations at close. Observers cannot start another export.
     *
     * @param listener redacted transition callback
     * @return scoped removal handle
     * @throws NullPointerException if the listener is absent
     * @throws IllegalStateException on another thread or after root closure
     */
    public Subscription observe(Consumer<Change> listener) {
        root.activeScope();
        return changes.subscribe(listener);
    }

    boolean matches(Screen.Key input) {
        return input == key;
    }

    void menuOpened() {
        menuSelection = Selection.of(root.hostTarget(false));
        menu = true;
    }

    void menuClosed() {
        menu = false;
        menuSelection = null;
    }

    private boolean authorized(View view) {
        return !resources.closed() && !resources.denied() && resources.epoch() == epoch
                && switch (view) {
                    case DocumentEditor editor -> !editor.exportRetired
                            && (editor.files == null || editor.files.authorized());
                    case DocumentViewer viewer -> viewer.live();
                    case Controls.Field field -> !field.masked();
                    case null, default -> true;
                };
    }

    private Outcome eligibility(View view) {
        if (root.delivery().observing() || transfer != null || occupied.get()) {
            return Outcome.BUSY;
        }
        if (!authorized(view)) {
            return Outcome.FORBIDDEN;
        }
        Selection current = Selection.of(view);
        return current != null && (!menu || current.equals(menuSelection))
                ? Outcome.QUEUED : Outcome.NO_SELECTION;
    }

    private boolean enabled() {
        return eligibility(root.hostTarget(menu)) == Outcome.QUEUED;
    }

    /**
     * Attempts an explicit export of the current selection. A refused request
     * never replaces a running operation. No implicit retry or fallback occurs.
     *
     * @return immediate admission or refusal, before asynchronous completion
     * @throws IllegalStateException on another thread or after root closure
     */
    public Outcome request() {
        View view = root.hostTarget(menu);
        Outcome admission = eligibility(view);
        if (admission == Outcome.BUSY) {
            return admission;
        }
        sequence++;
        if (admission != Outcome.QUEUED) {
            return transition(admission);
        }
        String text = TextClipboard.selection(view);
        if (text == null) {
            return transition(Outcome.REJECTED);
        }
        try {
            read = resources.resource();
        } catch (IllegalStateException unavailable) {
            return transition(Outcome.BUSY);
        }
        admitted = Selection.of(view);
        scope = root.activeScope();
        occupied.set(true);
        transfer = new Transfer(occupied, provider, text);
        Transfer work = transfer;
        read.load(sequence, (number, context) -> work.prepare(context), Duration.ofSeconds(5));
        if (read.snapshot().problem() == Resources.Problem.BUSY) {
            work.abandon();
            return finish(Outcome.BUSY);
        }
        return transition(Outcome.QUEUED);
    }

    /**
     * Abandons pending work without waiting for the worker. After dispatch
     * the external effect can be unknown. An idle cancellation is silent.
     *
     * @throws IllegalStateException on another thread or after root closure
     */
    public void cancel() {
        root.activeScope();
        if (transfer != null && !root.delivery().observing()) {
            abandon();
        }
    }

    private void abandon() {
        Outcome result = transfer.abandon();
        read.cancel();
        finish(result);
    }

    private Outcome finish(Outcome result) {
        read.dispose();
        read = null;
        transfer = null;
        admitted = null;
        scope = null;
        return transition(result);
    }

    private Outcome transition(Outcome result) {
        Outcome prior = outcome;
        outcome = result;
        root.invalidate();
        changes.emit(new Change(sequence, prior, result, root.delivery().cause()));
        return result;
    }

    void checkScope() {
        if (transfer != null && (!scope.equals(root.activeScope()) || !authorized(admitted.view()))) {
            abandon();
        }
    }

    void update() {
        checkScope();
        if (transfer == null) {
            return;
        }
        // Layout can retire, replace or hide a selection without changing
        // the scope. A deferred owner action must never use that stale grant.
        if (!admitted.equals(Selection.of(root.hostTarget(menu)))) {
            abandon();
            return;
        }
        Resources.Snapshot<Prepared> result = read.snapshot();
        if (transfer.phase.get() == Outcome.RUNNING && outcome == Outcome.QUEUED) {
            transition(Outcome.RUNNING);
        }
        if (result.state() == Resources.State.READY) {
            Prepared prepared = result.value();
            if (prepared.context().cancelled()) {
                abandon();
            } else {
                finish(complete(prepared));
            }
        } else if (result.state() != Resources.State.LOADING) {
            abandon();
        }
    }

    private static Outcome complete(Prepared prepared) {
        try {
            return switch (prepared.action().get()) {
                case QUEUED, RUNNING -> Outcome.UNKNOWN;
                case Outcome result -> result;
            };
        } catch (RuntimeException failure) {
            return Outcome.UNKNOWN;
        }
    }

    void close() {
        changes.retire();
        menuClosed();
        if (transfer != null) {
            abandon();
        }
    }
}
