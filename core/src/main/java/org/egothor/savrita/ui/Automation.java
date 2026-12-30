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

    /**
     * Outcome of a scoped inspection or input request. Only READY permits
     * an input attempt. SENT reports delivery, subject to normal application
     * validation and command authorization.
     */
    public enum Status {
        /**
         * An exposed, enabled node participates in focus traversal.
         */
        READY,
        /**
         * The input reached ordinary dispatch. Check the application outcome separately.
         */
        SENT,
        /**
         * The ID was absent at selection.
         */
        MISSING,
        /**
         * The selected window or attachment has gone away.
         */
        RETIRED,
        /**
         * The same local ID now identifies a different attachment.
         */
        REPLACED,
        /**
         * Another modeless scope owns input.
         */
        WRONG_SCOPE,
        /**
         * A modal, popup, window operation, pending exit or pointer gesture blocks the request.
         */
        BLOCKED,
        /**
         * Presentation is pending or the original input route changed.
         */
        STALE,
        /**
         * There is no projected content in the viewport.
         */
        HIDDEN,
        /**
         * Other layers cover the entire projected content.
         */
        COVERED,
        /**
         * The node or an ancestor is unavailable.
         */
        DISABLED,
        /**
         * The node is outside supported leaf traversal.
         */
        NONINTERACTIVE,
        /**
         * The requested keyboard anchor does not own focus.
         */
        NOT_FOCUSED,
        /**
         * The control or profile lacks the requested input route.
         */
        UNSUPPORTED,
        /**
         * No safe exposed button cell accepts the press.
         */
        NO_HIT
    }

    /**
     * Safe snapshot of one current attachment. Unresolved or blocked scopes
     * expose no node flags. Partial means some content is clipped or covered.
     *
     * @param status current eligibility or rejection
     * @param exists whether the selected generation is attached in the permitted scope
     * @param visible whether any projected content is exposed
     * @param partial whether only part of the content is exposed
     * @param enabled effective availability from the last presentation
     * @param focused whether this node owns input focus
     */
    public record State(Status status, boolean exists, boolean visible, boolean partial,
                        boolean enabled, boolean focused) {
        /**
         * Checks basic eligibility before applying the chosen input route.
         *
         * @return true for an exposed, enabled, focusable node
         */
        public boolean eligible() {
            return status == Status.READY;
        }
    }

    /**
     * Opaque, session-local selection. Retains the original attachment identity
     * across resize. Obtain a fresh selection after replacement or retirement.
     */
    public final class Selector {
        private final Observation.ScopeId scope;
        private final String id;
        private final Observation.Target target;

        private Selector(Root.Window window, String id) {
            this.id = Controls.caption(Objects.requireNonNull(id));
            Root root = root();
            scope = root.selectionScope(window);
            target = root.attachment(scope, id);
        }

        private boolean belongsTo(Automation driver) {
            return Automation.this == driver;
        }
    }

    private Root root() {
        live();
        if (!(view instanceof Root root) || root.delivery().busy()) {
            throw new IllegalStateException("Expected a Root outside callbacks");
        }
        return root;
    }

    /**
     * Pins the current tree and its local node generation. A missing ID
     * stays missing for this selector.
     *
     * @param id local node ID of 1–128 UTF-16 units, excluding blank strings
     * @return opaque selection for this driver
     * @throws IllegalArgumentException for an invalid ID
     * @throws NullPointerException for a null ID
     * @throws IllegalStateException outside a live owner-thread Root scenario
     */
    public Selector selectCurrent(String id) {
        return new Selector(null, id);
    }

    /**
     * Pins a local node in the specified window without raising it.
     *
     * @param window live handle owned by this root
     * @param id local nonblank ID of 1–128 UTF-16 units
     * @return opaque selection for this driver
     * @throws IllegalArgumentException for an invalid ID or foreign or retired window
     * @throws NullPointerException for a null argument
     * @throws IllegalStateException outside a live owner-thread Root scenario
     */
    public Selector select(Root.Window window, String id) {
        return new Selector(Objects.requireNonNull(window), id);
    }

    /**
     * Reads current presentation flags without advancing resources or changing focus.
     *
     * @param selector selection from this driver
     * @return safe snapshot, including STALE when a presentation is pending
     * @throws IllegalArgumentException for a foreign selector
     * @throws NullPointerException for a null selector
     * @throws IllegalStateException outside a live owner-thread Root scenario
     */
    public State inspect(Selector selector) {
        Root root = root();
        if (!selector.belongsTo(this)) {
            throw new IllegalArgumentException("Foreign selector");
        }
        return root.inspect(selector.scope, selector.id, selector.target);
    }

    /**
     * Sends one ordinary NEXT event from the selected focused node.
     * The application determines the resulting focus.
     *
     * @param selector current focus anchor
     * @return SENT or a refusal status
     * @throws IllegalArgumentException for a foreign selector
     * @throws NullPointerException for a null selector
     * @throws IllegalStateException outside a live owner-thread Root scenario
     */
    public Status next(Selector selector) {
        return keyboard(selector, new Screen.Input(Screen.Key.NEXT));
    }

    /**
     * Sends Space to a focused button, preserving normal command checks.
     *
     * @param selector focused button
     * @return SENT or a refusal status
     * @throws IllegalArgumentException for a foreign selector
     * @throws NullPointerException for a null selector
     * @throws IllegalStateException outside a live owner-thread Root scenario
     */
    public Status activate(Selector selector) {
        return keyboard(selector, new Screen.Input(Screen.Key.TEXT, " "));
    }

    private Status keyboard(Selector selector, Screen.Input input) {
        State state = inspect(selector);
        if (!state.eligible()) {
            return state.status();
        }
        if (pressed || !state.focused()) {
            return pressed ? Status.BLOCKED : Status.NOT_FOCUSED;
        }
        if (input.space() && !root().button(selector.target)) {
            return Status.UNSUPPORTED;
        }
        return guarded(selector, input);
    }

    /**
     * Sends a primary press and release on an exposed button face in at most
     * two turns. A changed route cancels the gesture without retry.
     *
     * @param selector button in the current scope
     * @return SENT or a refusal status, including UNSUPPORTED without mouse support
     * @throws IllegalArgumentException for a foreign selector
     * @throws NullPointerException for a null selector
     * @throws IllegalStateException outside a live owner-thread Root scenario
     */
    public Status click(Selector selector) {
        State state = inspect(selector);
        if (!state.eligible()) {
            return state.status();
        }
        if (pressed) {
            return Status.BLOCKED;
        }
        Root root = root();
        if (!screen.profile.mouse() || !root.button(selector.target)) {
            return Status.UNSUPPORTED;
        }
        Screen.Input press = root.buttonPress(selector.target);
        if (press == null) {
            return Status.NO_HIT;
        }
        Status result = guarded(selector, press);
        if (result != Status.SENT) {
            return result;
        }
        return guarded(selector, new Screen.Input(Screen.Key.RELEASE, press.x(), press.y()));
    }

    // The pump advances posts before consulting this guard. Never retry an
    // input against a new attachment or a different pointer location.
    private Status guarded(Selector selector, Screen.Input input) {
        try {
            Status result = pump.guarded(input, () -> {
                State state = inspect(selector);
                if (!state.eligible()) {
                    return state.status();
                }
                if (input.x() < 0) {
                    return state.focused() ? Status.SENT : Status.NOT_FOCUSED;
                }
                return root().buttonRoute(selector.target, input) ? Status.SENT : Status.STALE;
            });
            if (result != Status.SENT && input.key() == Screen.Key.RELEASE) {
                root().abandonPress(selector.target);
            }
            pump.present();
            return result;
        } catch (IOException failure) {
            abort(failure);
            throw new UncheckedIOException(failure);
        } catch (RuntimeException | Error failure) {
            abort(failure);
            throw failure;
        }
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
