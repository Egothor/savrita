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

import java.util.function.Consumer;
import org.egothor.savrita.ui.Observation.*;

/**
 * Associates command surfaces with their owner scope. Invocation outcomes are reported separately from the
 * command record.
 */
final class Invocation {
    interface Source {
        Invocation invocation();
    }

    private Root root;
    private Delivery delivery;
    private Target target;
    private Delivery.Signal<Activation> local;

    static Invocation of(AutoCloseable view) {
        if (view instanceof Button button) {
            return button.invocation();
        }
        if (view instanceof Controls.Menu menu) {
            return menu.invocation();
        }
        if (view instanceof StatusBar bar) {
            return bar.invocation();
        }
        return view instanceof Source source ? source.invocation() : null;
    }

    void attach(Root root, Delivery owner, Target target) {
        this.root = root;
        this.target = target;
        delivery = owner;
        if (local != null) {
            local.bind(owner);
        }
    }

    void detach() {
        if (local != null) {
            local.retire();
        }
        root = null;
        target = null;
        delivery = null;
    }

    Delivery delivery() {
        if (delivery == null) {
            delivery = new Delivery();
        }
        return delivery;
    }

    Root root() {
        return root;
    }

    Target target() {
        return target;
    }

    Cause cause(Cause fallback) {
        return root == null ? fallback : delivery.cause();
    }

    void mutation() {
        if (delivery != null) {
            delivery.mutation();
        }
    }

    Subscription observe(Consumer<Activation> listener) {
        if (local == null) {
            local = new Delivery.Signal<>(delivery());
        }
        return local.subscribe(listener);
    }

    boolean invoke(Surface surface, Command command, Cause origin) {
        mutation();
        return run(root, target, surface, command, origin, local);
    }

    void cancelled(Surface surface, Command command, Cause origin) {
        if (local != null && local.active()) {
            local.emit(new Activation(target, surface, command.id(), Result.CANCELLED, origin));
        }
    }

    static boolean run(Root root, Target target, Surface surface, Command command,
                       Cause origin, Delivery.Signal<Activation> local) {
        if ((root == null || !root.observesCommands()) && (local == null || !local.active())) {
            return command.invoke();
        }
        Result result = Result.FAILED;
        try {
            boolean ran = command.invoke();
            result = ran ? Result.COMPLETED : Result.DENIED;
            return ran;
        } finally {
            Activation event = new Activation(target, surface, command.id(), result, origin);
            if (root != null) {
                root.commandEvent(event);
            }
            if (local != null) {
                local.emit(event);
            }
        }
    }
}
