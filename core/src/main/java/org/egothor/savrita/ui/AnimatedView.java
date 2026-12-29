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
import java.util.function.BooleanSupplier;

/**
 * An owner-thread animation with a local cadence and no background worker.
 * A timed session supplies monotonic timestamps. Missed frames are coalesced.
 * Pausing freezes the current frame. The activity predicate still controls
 * the inactive presentation.
 */
public abstract class AnimatedView implements View {
    /**
     * Owner-controlled scheduling state, independent of the activity supplier.
     *
     * @param paused whether scheduling is paused
     * @param intervalMillis period in milliseconds
     */
    public record State(boolean paused, int intervalMillis) {}
    /**
     * A pause, resume or interval transition.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param previous prior state
     * @param current resulting state
     */
    public record ActivityStateChanged(Observation.Target target, Observation.Cause cause,
                                       State previous, State current) {}

    final DisplayEvents<ActivityStateChanged> events = new DisplayEvents<>();

    /**
     * Observes scheduling configuration without replay or frame notifications.
     * Only changes to pause state or interval are observable. Animation ticks and repainting are silent.
     * Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener owner-thread observer
     * @return removable subscription
     */
    public final Observation.Subscription observeActivity(java.util.function.Consumer<ActivityStateChanged> listener) {
        return events.subscribe(listener);
    }

    private void configure(boolean pause, int milliseconds) {
        if (paused != pause || interval != milliseconds) {
            events.mutation();
            State previous = new State(paused, interval);
            paused = pause;
            interval = milliseconds;
            scheduled = false;
            events.emit(new ActivityStateChanged(events.target(), events.cause(), previous, new State(paused, interval)));
        }
    }

    private final BooleanSupplier active;
    private int interval = 100;
    private boolean paused;
    private boolean scheduled;
    private boolean lastActive;
    private boolean exposed;
    private long lastStep;
    private Invalidation changes;

    /**
     * Creates an animation with a 100 millisecond interval.
     *
     * @param active predicate evaluated on the UI owner thread to choose the active presentation
     * @throws NullPointerException for a null activity predicate
     */
    protected AnimatedView(BooleanSupplier active) {
        this.active = Objects.requireNonNull(active);
    }

    /**
     * Sets the period between frames and restarts the interval.
     *
     * @param milliseconds interval in milliseconds, from 1 through 86,400,000 inclusive
     * @throws IllegalArgumentException outside the supported range
     */
    public final void intervalMillis(int milliseconds) {
        if (milliseconds < 1 || milliseconds > 86_400_000) {
            throw new IllegalArgumentException("Invalid animation interval");
        }
        configure(paused, milliseconds);
    }

    /**
     * Freezes the current frame until resumed.
     * The activity predicate still determines whether the inactive presentation is shown.
     */
    public final void pause() {
        configure(true, interval);
    }

    /**
     * Resumes with a fresh interval and no replay of missed frames.
     * The next visible pulse starts a new interval.
     */
    public final void resume() {
        configure(false, interval);
    }

    /**
     * Reports whether {@link #pause()} has suspended frame advancement.
     *
     * @return true until {@link #resume()} is called
     */
    public final boolean paused() {
        return paused;
    }

    /**
     * Requests one step on the owner thread. Inactive and paused animations
     * keep their phase. Timed sessions normally drive this automatically.
     */
    public void advance() {
        if (!paused && active.getAsBoolean()) {
            step(changes);
        }
    }

    /**
     * Moves to the next frame and invalidates the affected cells.
     *
     * @param changes local redraw signal, or null before attachment
     */
    protected abstract void step(Invalidation changes);

    /**
     * Evaluates the activity predicate independently of the pause state.
     *
     * @return true to draw the active presentation
     */
    protected final boolean active() {
        return active.getAsBoolean();
    }

    /**
     * Installs the redraw signal and resets the animation schedule.
     *
     * @param changes owner-thread signal for the attached leaf
     */
    @Override
    public void attach(Invalidation changes) {
        this.changes = changes;
        scheduled = false;
        exposed = false;
    }

    /**
     * A newly exposed leaf may have changed state while it was off screen.
     *
     * @param visible whether the root currently exposes the leaf
     */
    void exposed(boolean visible) {
        if (visible != exposed) {
            exposed = visible;
            scheduled = false;
            if (visible) {
                lastActive = active();
            }
        }
    }

    /**
     * Starts a newly visible animation without an immediate empty turn.
     *
     * @param now monotonic owner-thread timestamp in nanoseconds
     * @return remaining nanoseconds, or {@code Long.MAX_VALUE} when paused or inactive
     */
    long nextWaitNanos(long now) {
        if (paused || !lastActive) {
            return Long.MAX_VALUE;
        }
        if (!scheduled) {
            lastStep = now;
            scheduled = true;
        }
        return Math.max(0, interval * 1_000_000L - (now - lastStep));
    }

    /**
     * Only the owner calls this for projected, exposed leaves.
     *
     * @param now monotonic owner-thread timestamp in nanoseconds
     */
    void pulse(long now) {
        boolean current = active();
        if (current != lastActive) {
            lastActive = current;
            scheduled = false;
            changes.content();
        }
        if (!current || paused) {
            return;
        }
        long period = interval * 1_000_000L;
        long elapsed = now - lastStep;
        if (!scheduled) {
            lastStep = now;
            scheduled = true;
        } else if (elapsed >= period) {
            // Preserve the original cadence even if the owner woke late.
            lastStep = now - elapsed % period;
            step(changes);
        }
    }

    /**
     * Detaches the redraw signal and clears the pending frame deadline.
     * The animation no longer receives scheduled pulses from its former owner.
     */
    @Override
    public void close() {
        events.retire();
        changes = null;
        exposed = false;
        scheduled = false;
    }
}
