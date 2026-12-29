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

/**
 * Shares attachment and retirement for owned display models. Detaching a source ends its scoped
 * registrations.
 */
final class DisplayEvents<T> {
    static DisplayEvents<?> of(View view) {
        return switch (view) {
            case TextChart chart -> chart.events;
            case AnimatedView animation -> animation.events;
            case Paragraph paragraph -> paragraph.events;
            case ErrorDisplay error -> error.events;
            default -> null;
        };
    }

    private Delivery delivery = new Delivery();
    private DisplayEvents<?> child;
    private Observation.Target target;
    private Delivery.Signal<T> changes;

    void bind(Delivery owner, Observation.Target identity) {
        delivery = owner;
        target = identity;
        if (child != null) {
            child.bind(owner, identity);
        }
        if (ranges != null) {
            ranges.bind(owner);
        }
        if (changes != null) {
            changes.bind(owner);
        }
    }

    private Delivery.Signal<ScrollBar.RangeChange> ranges;

    Delivery.Signal<ScrollBar.RangeChange> signal() {
        ranges = new Delivery.Signal<>(delivery);
        return ranges;
    }

    void retire() {
        if (ranges != null) {
            ranges.retire();
        }
        if (changes != null) {
            changes.retire();
        }
        bind(new Delivery(), null);
    }

    Observation.Subscription subscribe(Consumer<T> listener) {
        if (changes == null) {
            changes = new Delivery.Signal<>(delivery);
        }
        return changes.subscribe(listener);
    }

    Observation.Cause begin(Observation.Cause cause) {
        return delivery.begin(cause);
    }

    void end(Observation.Cause previous) {
        delivery.end(previous);
    }

    void mutation() {
        delivery.mutation();
    }

    void include(DisplayEvents<?> nested) {
        child = nested;
    }

    Observation.Target target() {
        return target;
    }

    Observation.Cause cause() {
        return delivery.cause();
    }

    void emit(T event) {
        if (changes != null) {
            changes.emit(event);
        }
    }
}
