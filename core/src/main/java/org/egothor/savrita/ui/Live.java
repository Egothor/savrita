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

import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.BiFunction;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.savrita.annotation.UpdateKind;
import java.util.function.Function;
import org.egothor.savrita.data.Resources;

/**
 * Owner-thread subscriptions and coalesced timers for one retained tree.
 * Producers may submit values from any thread. Only the owner runs callbacks.
 */
public final class Live implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final Resources resources;
    private final BiFunction<String, UpdateKind, Runnable> resolve;
    private final List<Registration> handles = new ArrayList<>();
    private final ScheduledThreadPoolExecutor timer;
    private final Consumer<Live> detach;
    private volatile boolean closed;
    private int registering;

    /**
     * One shared, idle cleanup worker, created only for managed registrations.
     * The worker releases service handles when their owners are abandoned.
     */
    private static final class Cleanup {
        private static final Cleaner CLEANER = Cleaner.create();
    }

    /**
     * The owner retains delivery strongly. The independent cleanup action retains only a service handle.
     * This separation allows the owning tree to become unreachable.
     */
    private record Registration(Delivery<?> delivery, AutoCloseable handle, Cleaner.Cleanable cleanup,
                                Release release) {
        void close() throws Exception {
            if (cleanup == null) {
                handle.close();
                return;
            }
            cleanup.clean();
            if (release.failure != null) {
                throw release.failure;
            }
        }
    }

    /**
     * Never capture the delivery, the owner or its window in a cleanup action.
     * The action may outlive the UI session and run on the cleaner thread.
     */
    private static final class Release implements Runnable {
        private final AutoCloseable handle;
        private Exception failure;

        Release(AutoCloseable handle) {
            this.handle = handle;
        }

        @Override
        public void run() {
            try {
                handle.close();
            } catch (Exception error) {
                failure = error;
                Logger.getLogger(Live.class.getName())
                        .log(Level.WARNING, "Live registration cleanup failed", error);
            }
        }
    }

    static Cleaner.Cleanable releaseTimer(Root root, ScheduledThreadPoolExecutor timer) {
        return Cleanup.CLEANER.register(root, timer::shutdownNow);
    }

    private final org.egothor.savrita.ui.Delivery events;

    Live(Resources resources, ScheduledThreadPoolExecutor timer, org.egothor.savrita.ui.Delivery events,
         BiFunction<String, UpdateKind, Runnable> resolve, Consumer<Live> detach) {
        this.events = events;
        this.resources = Objects.requireNonNull(resources);
        this.timer = timer;
        this.resolve = resolve;
        this.detach = detach;
    }

    /**
     * Attaches a group to the currently active tree. Closing the tree closes the group.
     *
     * @param root owner of the tree
     * @param resources owner-thread queue for the same session
     * @return new group
     * @throws IllegalStateException on a closed root, wrong thread or exhausted group budget
     * @throws NullPointerException for null arguments
     */
    public static Live attach(Root root, Resources resources) {
        return root.attachLive(resources);
    }

    private List<Runnable> targets(String[] ids, UpdateKind update, boolean optional) {
        if (closed || owner != Thread.currentThread() || handles.size() + registering >= 256) {
            throw new IllegalStateException("Closed, wrong thread or too many bindings");
        }
        if (!optional && ids.length == 0 || ids.length > 256) {
            throw new IllegalArgumentException("Expected 1–256 targets");
        }
        return Arrays.stream(ids).map(id -> resolve.apply(id, update)).toList();
    }

    /**
     * Retains a subscription and delivers the latest value on the owner thread.
     * Registration may synchronously supply an initial value.
     *
     * @param <T> snapshot type
     * @param subscribe registration that returns a handle owned by this group
     * @param receive owner-thread callback
     * @param ids one to 256 leaf IDs in the attached tree
     * @throws IllegalArgumentException for unknown or invalid targets
     * @throws IllegalStateException for wrong thread, closed group or exhausted budget
     * @throws NullPointerException for null arguments or handle
     */
    public <T> void watch(Function<Consumer<T>, ? extends AutoCloseable> subscribe,
                          Consumer<T> receive, String... ids) {
        watch(subscribe, receive, UpdateKind.CONTENT, ids);
    }

    /**
     * Delivers the latest snapshot and invalidates the owning scope according to its effect.
     *
     * @param <T> snapshot type
     * @param subscribe registration that returns a handle owned by this group
     * @param receive owner-thread callback
     * @param update content, eligibility or layout change
     * @param ids one to 256 leaf IDs in the attached tree
     * @throws IllegalArgumentException for unknown or invalid targets
     * @throws IllegalStateException for wrong thread, closed group or exhausted budget
     * @throws NullPointerException for null arguments or handle
     */
    public <T> void watch(Function<Consumer<T>, ? extends AutoCloseable> subscribe,
                          Consumer<T> receive, UpdateKind update, String... ids) {
        register(subscribe, receive, update, false, ids);
    }

    /**
     * Registers a service subscription with fallback cleanup if its owning tree is abandoned.
     * The handle must be safe to close on a background thread and must not reference
     * the UI owner, its tree or the consumer except through the supplied weak listener.
     *
     * @param <T> snapshot type
     * @param subscribe registration returning an independently closeable service handle
     * @param receive owner-thread callback
     * @param update effect on the owning tree
     * @param ids one to 256 leaf IDs in the attached tree
     * @throws IllegalArgumentException for invalid targets
     * @throws IllegalStateException for a closed group, wrong thread or exhausted budget
     * @throws NullPointerException for null arguments or handle
     */
    public <T> void watchManaged(Function<Consumer<T>, ? extends AutoCloseable> subscribe,
                                 Consumer<T> receive, UpdateKind update, String... ids) {
        register(subscribe, receive, update, true, ids);
    }

    private <T> void register(Function<Consumer<T>, ? extends AutoCloseable> subscribe,
                              Consumer<T> receive, UpdateKind update, boolean managed, String[] ids) {
        Delivery<T> delivery = new Delivery<>(Objects.requireNonNull(receive),
                targets(ids, Objects.requireNonNull(update), false));
        AutoCloseable handle;
        registering++;
        try {
            handle = Objects.requireNonNull(subscribe.apply(listener(delivery)));
        } finally {
            registering--;
        }
        if (closed) {
            try {
                handle.close();
            } catch (Exception failure) {
                throw new IllegalStateException("Subscription cleanup failed", failure);
            }
            throw new IllegalStateException("Group closed during registration");
        }
        retain(delivery, handle, managed);
    }

    private void retain(Delivery<?> delivery, AutoCloseable handle, boolean managed) {
        Release release = managed ? new Release(handle) : null;
        Cleaner.Cleanable cleanup = managed ? Cleanup.CLEANER.register(delivery, release) : null;
        handles.add(new Registration(delivery, handle, cleanup, release));
    }

    private static <T> Consumer<T> listener(Delivery<T> delivery) {
        WeakReference<Delivery<T>> reference = new WeakReference<>(delivery);
        return value -> {
            Delivery<T> target = reference.get();
            if (target != null) {
                target.offer(value);
            }
        };
    }

    /**
     * A discarded post must release the pending flag without delivering stale data.
     * A later delivery can then schedule a fresh owner-thread post.
     */
    private static final class Queued implements Resources.QueuedUpdate {
        private final WeakReference<Delivery<?>> reference;

        Queued(Delivery<?> delivery) {
            reference = new WeakReference<>(delivery);
        }

        @Override
        public void run() {
            Delivery<?> target = reference.get();
            if (target != null) {
                target.deliver();
            }
        }

        @Override
        public void discarded() {
            Delivery<?> target = reference.get();
            if (target != null) {
                target.discard();
            }
        }
    }

    private static Runnable task(Delivery<?> delivery, Consumer<Delivery<?>> action) {
        WeakReference<Delivery<?>> reference = new WeakReference<>(delivery);
        return () -> {
            Delivery<?> target = reference.get();
            if (target != null) {
                action.accept(target);
            }
        };
    }

    /**
     * Runs a periodic callback on the owner, merging ticks while a delivery is pending.
     *
     * @param milliseconds interval in milliseconds, from 1 through 86,400,000 inclusive
     * @param callback owner-thread action
     * @param ids optional leaf IDs for callbacks that do not invalidate their own controls
     * @throws IllegalArgumentException for invalid period or targets
     * @throws IllegalStateException for wrong thread, closed group or exhausted budget
     * @throws NullPointerException for null arguments
     */
    public void every(long milliseconds, Runnable callback, String... ids) {
        if (milliseconds < 1 || milliseconds > 86400000) {
            throw new IllegalArgumentException("Invalid period");
        }
        Objects.requireNonNull(callback);
        Delivery<Boolean> delivery = new Delivery<>(tick -> callback.run(), targets(ids, UpdateKind.CONTENT, true));
        Consumer<Boolean> tick = listener(delivery);
        ScheduledFuture<?> task = timer.scheduleAtFixedRate(() -> tick.accept(true),
                milliseconds, milliseconds, TimeUnit.MILLISECONDS);
        retain(delivery, () -> task.cancel(false), true);
    }

    private final class Delivery<T> {
        private final Consumer<T> receive;
        private final List<Runnable> invalidations;
        private boolean pending;
        private T latest;
        private final Runnable queued = new Queued(this);
        private final Runnable retry = task(this, Delivery::enqueue);

        Delivery(Consumer<T> receive, List<Runnable> invalidations) {
            this.receive = receive;
            this.invalidations = invalidations;
        }

        void offer(T value) {
            synchronized (this) {
                if (closed) {
                    return;
                }
                latest = value;
                if (pending) {
                    return;
                }
                pending = true;
            }
            if (Thread.currentThread() == owner) {
                deliver();
            } else {
                enqueue();
            }
        }

        private void enqueue() {
            synchronized (timer) {
                if (!closed && !resources.post(queued) && !resources.closed()) {
                    timer.schedule(retry, 20, TimeUnit.MILLISECONDS);
                }
            }
        }

        private synchronized void discard() {
            pending = false;
            latest = null;
        }

        private void deliver() {
            T value;
            synchronized (this) {
                value = latest;
                latest = null;
                pending = false;
            }
            if (!closed) {
                Observation.Cause prior = events.begin(Observation.Cause.BINDING);
                try {
                    receive.accept(value);
                    invalidations.forEach(Runnable::run);
                } finally {
                    events.end(prior);
                }
            }
        }
    }

    /**
     * Stops delivery, releases subscriptions and cancels pending ticks.
     *
     * @throws IllegalStateException on a wrong thread or failed subscription cleanup
     */
    @Override
    public void close() {
        if (owner != Thread.currentThread()) {
            throw new IllegalStateException("Wrong thread");
        }
        if (closed) {
            return;
        }
        synchronized (timer) {
            closed = true;
        }
        detach.accept(this);
        RuntimeException failure = null;
        for (Registration handle : handles.reversed()) {
            try {
                handle.close();
            } catch (Exception error) {
                if (failure == null) {
                    failure = new IllegalStateException("Subscription cleanup failed", error);
                } else {
                    failure.addSuppressed(error);
                }
            }
        }
        handles.clear();
        if (failure != null) {
            throw failure;
        }
    }
}
