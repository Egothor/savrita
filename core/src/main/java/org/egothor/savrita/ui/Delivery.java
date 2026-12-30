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

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.egothor.savrita.ui.Observation.Cause;
import org.egothor.savrita.ui.Observation.Subscription;

/**
 * Coordinates delivery on the UI owner thread. Each source retains its own registrations and dispatches
 * committed changes through the shared scope.
 */
final class Delivery {
    private static final Logger LOG = Logger.getLogger(Delivery.class.getName());
    private static final int DEPTH = 16;
    private static final int WORK = 128;
    private static final int PENDING = 1024;
    private final Thread owner = Thread.currentThread();
    private ArrayDeque<Notice<?>> queue;
    private int nesting;
    private int depth;
    private int work;
    private boolean delivering;
    private boolean closed;
    private Cause cause = Cause.PROGRAMMATIC;

    void check() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("Wrong observer thread");
        }
    }

    void mutation() {
        check();
        if (delivering && nesting == 0) {
            // Reserve room for a full tree or menu transition before changing state.
            if (depth >= DEPTH || work >= WORK || queue.size() >= PENDING) {
                throw new IllegalStateException("Observer mutation limit reached");
            }
            work++;
        }
    }

    boolean busy() {
        return nesting != 0 || delivering;
    }

    boolean observing() {
        return delivering;
    }

    Cause cause() {
        return delivering && nesting == 0 ? Cause.PROGRAMMATIC : cause;
    }

    Cause begin(Cause origin) {
        mutation();
        return batch(origin);
    }

    Cause batch(Cause origin) {
        Cause prior = cause;
        cause = origin;
        nesting++;
        return prior;
    }

    void end(Cause prior) {
        cause = prior;
        nesting--;
        drain();
    }

    void close() {
        check();
        closed = true;
        if (queue != null) {
            queue.clear();
        }
    }

    private void drain() {
        if (nesting != 0 || delivering || queue == null || queue.isEmpty()) {
            return;
        }
        startDelivery();
        try {
            while (!queue.isEmpty()) {
                Notice<?> next = queue.removeFirst();
                deliver(next);
            }
        } finally {
            delivering = false;
            depth = 0;
            work = 0;
        }
    }

    private void startDelivery() {
        delivering = true;
    }

    private void deliver(Notice<?> notice) {
        depth = notice.depth();
        notice.deliver();
    }

    // Explicit removal leaves existing snapshots intact. Retirement also invalidates
    // callbacks in queued transitions, while the current transition finishes normally.
    private static final class Registration<T> implements Subscription {
        private final Signal<T> source;
        private final Consumer<T> listener;
        private long retiredAfter = Long.MAX_VALUE;

        Registration(Signal<T> source, Consumer<T> listener) {
            this.source = source;
            this.listener = listener;
        }

        @Override public void close() {
            source.delivery.check();
            if (source.listeners.contains(this)) {
                List<Registration<T>> copy = new java.util.ArrayList<>(source.listeners);
                copy.remove(this);
                source.listeners = List.copyOf(copy);
            }
        }

        void retire() {
            close();
            retiredAfter = source.transitions;
        }
    }

    static void retire(Subscription registration) {
        if (registration instanceof Registration<?> entry) {
            entry.retire();
        } else if (registration instanceof Subscriptions group) {
            group.retire();
        } else {
            registration.close();
        }
    }

    private record Notice<T>(Signal<T> source, long generation, List<Registration<T>> snapshot, T event, int depth, java.util.function.BooleanSupplier valid) {
        void deliver() {
            if (generation != source.generation) {
                return;
            }
            long transition = ++source.transitions;
            for (Registration<T> registration : snapshot) {
                if (registration.retiredAfter < transition) {
                    continue;
                }
                if (!source.completeSnapshot && generation != source.generation
                        || source.delivery.closed || valid != null && !valid.getAsBoolean()) {
                    break;
                }
                try {
                    registration.listener.accept(event);
                } catch (RuntimeException failure) {
                    // Exception messages can contain application values.
                    LOG.warning("Semantic observer failed: " + failure.getClass().getName());
                }
            }
        }
    }

    /**
     * Maintains typed subscribers with copy-on-write membership. A dispatch can iterate its snapshot
     * independently of subsequent registration changes.
     */
    static final class Signal<T> {
        private Delivery delivery;
        private final boolean completeSnapshot;
        private List<Registration<T>> listeners = List.of();
        private long generation;
        private long transitions;

        Signal(Delivery delivery) {
            this(delivery, false);
        }

        // Explicitly owned status listeners retain the current transition across a detach.
        Signal(Delivery delivery, boolean completeSnapshot) {
            this.delivery = delivery;
            this.completeSnapshot = completeSnapshot;
        }

        void bind(Delivery owner) {
            delivery.check();
            delivery = owner;
        }

        // Preserve manual callbacks while invalidating queued notices from the old attachment.
        void detach(Delivery owner) {
            bind(owner);
            generation++;
        }

        boolean active() {
            return !listeners.isEmpty() && !delivery.closed;
        }

        Subscription subscribe(Consumer<T> listener) {
            delivery.check();
            Objects.requireNonNull(listener);
            if (delivery.closed) {
                throw new IllegalStateException("Observer scope closed");
            }
            Registration<T> entry = null;
            for (Registration<T> current : listeners) {
                if (current.listener.equals(listener)) {
                    entry = current;
                    break;
                }
            }
            if (entry == null) {
                entry = new Registration<>(this, listener);
                List<Registration<T>> copy = new java.util.ArrayList<>(listeners);
                copy.add(entry);
                listeners = List.copyOf(copy);
            }
            return entry;
        }

        void emit(T event) {
            emit(event, null);
        }

        // Retired asynchronous results can become invalid during a nested mutation.
        void emit(T event, java.util.function.BooleanSupplier valid) {
            if (active()) {
                delivery.check();
                if (delivery.queue == null) {
                    delivery.queue = new ArrayDeque<>();
                }
                delivery.queue.addLast(new Notice<>(this, generation, listeners, event, delivery.depth + 1, valid));
                delivery.drain();
            }
        }

        // Release registrations after snapshotting terminal events.
        void release() {
            delivery.check();
            listeners = List.of();
        }

        void retire() {
            generation++;
            listeners = List.of();
        }
    }
}
