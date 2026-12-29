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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen;

/**
 * Owner-thread driver for a real session on an in-memory screen. Every event
 * passes through the session's input, resource, layout and presentation loop.
 * The application owns the driver and must close it on the creating thread.
 */
public final class Automation implements AutoCloseable {
    /**
     * Immutable capture permission fixed when the session is created.
     * Choose the policy when constructing the driver.
     */
    public enum Capture {
        /**
         * Denies all capture requests.
         * Both the driver and its external endpoint reject capture.
         */
        DISABLED,
        /**
         * Permits capture only through the application-owned driver.
         * The external endpoint rejects requests for SVG output.
         */
        INTERNAL,
        /**
         * Also permits capture through an explicitly handed-out endpoint.
         * The driver and its external endpoint can both return SVG output.
         */
        EXTERNAL
    }

    private final Thread owner = Thread.currentThread();
    private final Capture permission;
    private final Session.View view;
    private final Resources resources;
    private final MemoryScreen screen;
    private final Session.Pump pump;
    private boolean closed;
    private boolean pressed;

    /**
     * Starts a session with internal-only capture.
     *
     * @param profile virtual terminal geometry and capabilities
     * @param view retained session view transferred to this driver
     * @throws NullPointerException for a null profile or view
     */
    public Automation(Screen.Profile profile, Session.View view) {
        this(profile, null, view, Capture.INTERNAL);
    }

    /**
     * Transfers ownership of the view and optional resource controller.
     *
     * @param profile virtual terminal geometry and capabilities
     * @param resources controller created on this thread, or null for a local session
     * @param view retained session view
     * @param permission capture policy fixed for the driver lifetime
     * @throws NullPointerException for a missing profile, view or permission
     */
    public Automation(Screen.Profile profile, Resources resources, Session.View view, Capture permission) {
        this.permission = Objects.requireNonNull(permission);
        this.view = Objects.requireNonNull(view);
        this.resources = resources;
        screen = new MemoryScreen(Objects.requireNonNull(profile));
        try {
            pump = new Session.Pump(screen, resources, view::paint, view::handle, view::fits, view);
            pump.present();
        } catch (IOException failure) {
            abort(failure);
            throw new UncheckedIOException(failure);
        } catch (RuntimeException | Error failure) {
            abort(failure);
            throw failure;
        }
    }

    private void abort(Throwable failure) {
        try {
            close();
        } catch (RuntimeException | Error cleanup) {
            if (cleanup != failure) {
                failure.addSuppressed(cleanup);
            }
        }
        java.util.logging.Logger.getLogger(Automation.class.getName())
                .log(java.util.logging.Level.SEVERE, "Automation session failed", failure);
    }

    private void live() {
        if (closed || Thread.currentThread() != owner) {
            throw new IllegalStateException("Closed session or wrong owner");
        }
    }

    /**
     * Inserts synthetic confidential input in the active masked editor on the
     * owner thread. The caller retains the array and must erase it after use.
     * The driver presents only the masked cells.
     *
     * @param units mutable test data
     * @throws IllegalStateException for a closed driver, wrong thread or ordinary focus
     * @throws NullPointerException for null input
     */
    public void sendSecret(char[] units) {
        live();
        Objects.requireNonNull(units);
        if (!(view instanceof Root root) || !root.confidentialFocus()) {
            throw new IllegalStateException("Expected a confidential field");
        }
        root.inputSecret(units);
        tick();
    }

    /**
     * Dispatches one validated input and presents the resulting state.
     * Quit closes the driver. Use resize for a geometry change.
     *
     * @param input keyboard, text or supported pointer event
     * @throws IllegalArgumentException for an unsupported pointer or resize event,
     * or for a drag or release without a preceding primary press
     * @throws IllegalStateException for a closed driver or wrong thread
     * @throws NullPointerException for a null event
     */
    public void send(Screen.Input input) {
        live();
        Objects.requireNonNull(input);
        if (input.key() == Screen.Key.RESIZE || input.x() >= 0 && (!screen.profile.mouse()
                || input.x() >= screen.profile.columns() || input.y() >= screen.profile.rows())) {
            throw new IllegalArgumentException("Unsupported input");
        }
        if (input.key() == Screen.Key.DRAG || input.key() == Screen.Key.RELEASE) {
            if (!pressed) {
                throw new IllegalArgumentException("Expected a primary press first");
            }
        }
        pressed = input.key() == Screen.Key.CLICK || input.key() == Screen.Key.DRAG;
        turn(input);
    }

    /**
     * Advances one bounded data turn without waiting for input.
     *
     * @throws IllegalStateException for a closed driver or wrong thread
     */
    public void tick() {
        live();
        turn(null);
    }

    /**
     * Advances bounded turns until active and pending data requests finish.
     * Periodic application timers may still run. Call only from the scenario
     * owner, outside UI callbacks.
     *
     * @param timeoutMillis maximum wait from 0 to 10,000 milliseconds inclusive
     * @return true if no data work remains, false on timeout or interruption
     * @throws IllegalArgumentException for a timeout outside the allowed range
     * @throws IllegalStateException for a closed driver or wrong thread
     */
    public boolean settle(int timeoutMillis) {
        live();
        if (timeoutMillis < 0 || timeoutMillis > 10000) {
            throw new IllegalArgumentException("Invalid timeout");
        }
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        do {
            tick();
            if (resources == null) {
                return true;
            }
            Resources.Metrics metrics = resources.metrics();
            if (metrics.active() == 0 && metrics.pending() == 0 && metrics.posts() == 0) {
                return true;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0 || Thread.currentThread().isInterrupted()) {
                return false;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(Math.min(remaining, 1_000_000L));
        } while (true);
    }

    /**
     * Changes the viewport with the same resize event as the adapter.
     *
     * @param columns positive viewport width in cells
     * @param rows positive viewport height in cells, with an area of at most 65,536 cells
     * @throws IllegalArgumentException for invalid dimensions
     * @throws IllegalStateException for a closed driver or wrong thread
     */
    public void resize(int columns, int rows) {
        live();
        Screen.Profile previous = screen.profile;
        screen.profile = new Screen.Profile(columns, rows, previous.ascii(), previous.palette(), previous.mouse());
        pressed = false;
        turn(new Screen.Input(Screen.Key.RESIZE));
    }

    private void turn(Screen.Input input) {
        try {
            if (pump.turn(input)) {
                pump.present();
            } else {
                close();
            }
        } catch (IOException failure) {
            abort(failure);
            throw new UncheckedIOException(failure);
        } catch (RuntimeException | Error failure) {
            abort(failure);
            throw failure;
        }
    }

    /**
     * Captures the current composed frame as a standalone SVG document.
     *
     * @return SVG text with effective cell colors and styles
     * @throws SecurityException when capture is disabled
     * @throws IllegalStateException for a closed session or wrong thread
     */
    public String screenshot() {
        live();
        if (permission == Capture.DISABLED) {
            throw new SecurityException("Capture disabled");
        }
        try {
            return Screenshot.svg(pump.present());
        } catch (IOException failure) {
            abort(failure);
            throw new UncheckedIOException(failure);
        } catch (RuntimeException | Error failure) {
            abort(failure);
            throw failure;
        }
    }

    /**
     * Supplies a restricted endpoint for an application-selected external adapter.
     *
     * @return owner-thread input and policy-checked capture capability
     * @throws IllegalStateException for a closed driver or wrong thread
     */
    public External external() {
        live();
        return new External();
    }

    /**
     * Limited interface for a trusted adapter. It cannot change the capture policy
     * or obtain the application view, unmasked input values or raw frame.
     */
    public final class External {
        private External() {}

        /**
         * Forwards an input through the normal session path.
         *
         * @param input keyboard, text or supported pointer event within the viewport
         * @throws IllegalStateException for a closed driver or wrong thread
         * @throws IllegalArgumentException for unsupported events or pointer motion without a primary press
         * @throws NullPointerException for a null event
         */
        public void send(Screen.Input input) {
            Automation.this.send(input);
        }

        /**
         * Advances the resource controller by one turn.
         *
         * @throws IllegalStateException for a closed driver or wrong thread
         */
        public void tick() {
            Automation.this.tick();
        }

        /**
         * Waits for active data requests in bounded turns.
         *
         * @param timeoutMillis maximum wait from 0 to 10,000 milliseconds inclusive
         * @return true if data work has finished, false on timeout or interruption
         * @throws IllegalStateException for a closed driver or wrong thread
         * @throws IllegalArgumentException for a timeout outside 0 through 10,000 milliseconds
         */
        public boolean settle(int timeoutMillis) {
            return Automation.this.settle(timeoutMillis);
        }

        /**
         * Changes the viewport.
         *
         * @param columns positive viewport width in cells
         * @param rows positive viewport height in cells, with an area of at most 65,536 cells
         * @throws IllegalStateException for a closed driver or wrong thread
         * @throws IllegalArgumentException for invalid dimensions
         */
        public void resize(int columns, int rows) {
            Automation.this.resize(columns, rows);
        }

        /**
         * Captures the current frame only with explicit external permission.
         *
         * @return standalone SVG
         * @throws SecurityException unless external capture is enabled
         * @throws IllegalStateException for a closed driver or wrong thread
         */
        public String screenshot() {
            live();
            if (permission != Capture.EXTERNAL) {
                throw new SecurityException("External capture denied");
            }
            return Automation.this.screenshot();
        }
    }

    /**
     * Releases the view, resources and virtual screen once.
     *
     * @throws IllegalStateException when closed on another thread
     */
    @Override public void close() {
        if (closed) {
            return;
        }
        live();
        closed = true;
        try (screen; resources; view) {
            // Views release their resources before the controller closes.
        }
    }

    private static final class MemoryScreen implements Screen {
        private Profile profile;

        MemoryScreen(Profile profile) {
            this.profile = profile;
        }

        @Override public Profile profile() {
            return profile;
        }

        @Override public Input read() {
            throw new UnsupportedOperationException("Explicit input required");
        }

        @Override public void write(Frame.Run run) {}
        @Override public void flush() {}
        @Override public void close() {}
    }
}
