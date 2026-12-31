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

import org.egothor.savrita.ui.Observation.Cause;

/**
 * Connects typed signals to the control’s existing root scope. Attachment and retirement follow the
 * control’s lifetime.
 */
final class ControlEvents {
    private Delivery delivery = new Delivery();
    Messages messages = UiOptions.DEFAULT.messages();
    private Observation.Target target;
    Controls.Menu.Caption caption;
    private int captionStart;
    private int captionEnd;

    void mark(View.Canvas canvas, int start, int limit) {
        if (caption != null) {
            captionStart = start;
            captionEnd = Math.min(limit, start + Editor.cells(caption.text(), canvas.ascii()));
            caption.mark(canvas, start, limit);
        }
    }

    boolean captionHit(int row, int column) {
        return caption != null && row == 0 && column >= captionStart && column < captionEnd;
    }
    private Delivery.Signal<?>[] signals;
    private Runnable changed;
    private Runnable detached;
    private Runnable clipboard;
    private java.util.Set<InputForm> forms;

    // A user exception can contain secrets in its message, cause and suppressed exceptions.
    static RuntimeException confidentialFailure(String message, RuntimeException failure) {
        IllegalStateException safe = new IllegalStateException(message);
        safe.setStackTrace(failure.getStackTrace());
        return safe;
    }

    static ControlEvents of(View view) {
        return switch (view) {
            case DocumentSurface document -> document.events;
            case HelpBrowser browser -> browser.viewer.events;
            case Controls.Check check -> check.events;
            case Controls.Field field -> field.events;
            case Controls.Choice choice -> choice.events;
            case Controls.NumberField number -> number.events;
            case Virtual virtual -> virtual.events;
            case FilePicker picker -> picker.events;
            case TextTable table -> table.events;
            case Tree tree -> tree.events;
            case ScrollBar bar -> bar.events;
            case DatePicker date -> date.events;
            case TriStateCheck check -> check.events;
            default -> null;
        };
    }

    void bind(Delivery owner, Observation.Target identity) {
        delivery.check();
        delivery = owner;
        target = identity;
        if (signals != null) {
            for (Delivery.Signal<?> signal : signals) {
                signal.bind(owner);
            }
        }
    }

    void detach() {
        if (signals != null) {
            for (Delivery.Signal<?> signal : signals) {
                signal.retire();
            }
        }
        changed = null;
        clipboard = null;
        if (detached != null) {
            detached.run();
            detached = null;
        }
        if (forms != null) {
            for (InputForm form : java.util.List.copyOf(forms)) {
                form.detach();
            }
        }
        target = null;
        messages = UiOptions.DEFAULT.messages();
        delivery = new Delivery();
        bind(delivery, null);
    }

    <T> Delivery.Signal<T> signal() {
        Delivery.Signal<T> signal = new Delivery.Signal<T>(delivery);
        int size = signals == null ? 0 : signals.length;
        signals = size == 0 ? new Delivery.Signal<?>[1] : java.util.Arrays.copyOf(signals, size + 1);
        signals[size] = signal;
        return signal;
    }

    private Delivery.Signal<Observation.Access> access;
    private Delivery.Signal<Observation.ListViewportChange> viewport;
    private Observation.ListViewport lastViewport;

    Observation.Subscription observeAccess(java.util.function.Consumer<Observation.Access> listener) {
        if (access == null) {
            access = signal();
        }
        return access.subscribe(listener);
    }

    void access(boolean enabled, boolean readOnly) {
        if (access != null && access.active()) {
            access.emit(new Observation.Access(target, enabled, readOnly, cause()));
        }
        clipboardChanged();
    }

    Observation.Subscription observeViewport(java.util.function.Consumer<Observation.ListViewportChange> listener,
                                             int first, int capacity, int count) {
        if (viewport == null) {
            viewport = signal();
        }
        if (!viewport.active()) {
            lastViewport = new Observation.ListViewport(first, capacity, count);
        }
        return viewport.subscribe(listener);
    }

    boolean observingViewport() {
        return viewport != null && viewport.active();
    }

    void viewport(int first, int capacity, int count, java.util.function.BooleanSupplier valid) {
        if (observingViewport() && (first != lastViewport.first() || capacity != lastViewport.capacity()
                || count != lastViewport.count())) {
            Observation.ListViewport before = lastViewport;
            lastViewport = new Observation.ListViewport(first, capacity, count);
            viewport.emit(new Observation.ListViewportChange(target, before, lastViewport, cause()), valid);
        }
    }

    void track(Runnable update, Runnable close) {
        changed = update;
        detached = close;
    }

    void trackForm(InputForm form) {
        if (forms == null) {
            forms = new java.util.LinkedHashSet<>();
        }
        forms.add(form);
    }

    void untrackForm(InputForm form) {
        if (forms != null) {
            forms.remove(form);
        }
    }

    void changed() {
        if (forms != null) {
            for (InputForm form : forms) {
                form.changed(delivery);
            }
        }
        if (changed != null) {
            changed.run();
        }
        clipboardChanged();
    }

    void trackClipboard(Runnable update) {
        clipboard = update;
    }

    void clipboardChanged() {
        if (clipboard != null) {
            clipboard.run();
        }
    }

    Delivery delivery() {
        return delivery;
    }

    Observation.Target target() {
        return target;
    }

    Cause cause() {
        return delivery.cause();
    }

    Cause begin(Cause fallback) {
        Cause current = cause();
        return delivery.begin(current == Cause.PROGRAMMATIC ? fallback : current);
    }

    void end(Cause previous) {
        delivery.end(previous);
    }
}
