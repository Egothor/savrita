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
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.terminal.Screen;

/**
 * Runs an interactive view on the calling thread until quit or failure.
 * Each overload takes ownership of the supplied screen lease. The timed
 * overload also advances asynchronous work and schedules animation frames.
 */
public final class Session {
    private static final Logger LOG = Logger.getLogger(Session.class.getName());

    private Session() {}

    /**
     * Retained session view. Callbacks execute on the UI owner.
     * The session updates the view before drawing a new frame.
     */
    public interface View extends AutoCloseable {
        /**
         * Reconciles the allocation and demand before a new presentation.
         *
         * @param box available rectangle in screen cells
         * @param palette effective terminal palette
         */
        default void update(Rect box, Palette palette) {}

        /**
         * Checks for pending visual work.
         *
         * @return whether a local update requires presentation
         */
        default boolean invalidated() {
            return false;
        }

        /**
         * Releases the view and all owned children on exit.
         * The default implementation has no resources to release.
         */
        @Override
        default void close() {}

        /**
         * Indicates whether the allocation can show the interactive controls.
         *
         * @param box available rectangle in screen cells
         * @return true to accept ordinary keys, false for resize guidance only
         */
        default boolean fits(Rect box) {
            return formFits(box);
        }

        /**
         * Paints from current snapshots only, without dispatch or blocking work.
         *
         * @param frame fresh frame
         * @param box available rectangle in screen cells
         */
        void paint(Frame frame, Rect box);

        /**
         * Handles one input promptly. Resize and quit remain session-owned.
         *
         * @param input keyboard, pointer or text event
         */
        void handle(Screen.Input input);
    }

    /**
     * Paints the initial frame, processes input and restores the terminal on exit.
     *
     * @param screen open lease transferred to this session
     * @param form local view and action
     * @throws IOException on transport or restoration failure
     * @throws NullPointerException for a null form
     */
    public static void run(Screen screen, Form form) throws IOException {
        loop(screen, null, form::paint, form::handle, Session::formFits, null);
    }

    /**
     * Runs a local view with blocking input and no resource controller.
     *
     * @param screen active lease transferred to the session
     * @param view retained local view, closed with the lease on exit
     * @throws IOException on terminal or restoration failure
     * @throws NullPointerException for a null view
     */
    public static void run(Screen screen, View view) throws IOException {
        loop(screen, null, view::paint, view::handle, view::fits, view);
    }

    /**
     * Runs the input, data and presentation loop on the calling thread.
     * On exit, closes the view, resource controller and screen in that order,
     * including when a callback fails.
     *
     * @param screen active timed lease transferred to the session
     * @param resources controller created on this UI thread
     * @param view retained local view transferred to the session
     * @throws IOException on terminal or restoration failure
     * @throws NullPointerException for a null view
     */
    public static void run(Screen.Timed screen, Resources resources, View view) throws IOException {
        loop(screen, resources, view::paint, view::handle, view::fits, view);
    }

    private static boolean formFits(Rect box) {
        return box.width() >= 20 && box.height() >= 4;
    }

    private static void loop(Screen screen, Resources resources, BiConsumer<Frame, Rect> paint,
                             Consumer<Screen.Input> handle, Predicate<Rect> fits, View view) throws IOException {
        Pump pump = null;
        try (screen; resources; view) {
            if (resources != null && screen instanceof Screen.Wakeable events) {
                resources.wakeup(events::wake);
            }
            pump = new Pump(screen, resources, paint, handle, fits, view);
            LOG.fine("Session started");
            pump.present();
            while (!(view instanceof Root root && root.exitRequested())) {
                pump.phase = "read input";
                Screen.Input input = pump.read();
                if (!pump.turn(input)) {
                    pump.phase = "cleanup";
                    break;
                }
                pump.present();
            }
        } catch (IOException | RuntimeException | Error failure) {
            String phase = pump == null ? "initialization" : pump.phase;
            LOG.log(Level.SEVERE, "Session failed during " + phase, failure);
            throw failure;
        }
        LOG.fine("Session ended");
    }

    /**
     * The same owner-thread input, data and presentation sequence serves both transports.
     * The interactive session and the in-memory driver share this loop.
     */
    static final class Pump {
        private final Screen screen;
        private final Resources resources;
        private final BiConsumer<Frame, Rect> paint;
        private final Consumer<Screen.Input> handle;
        private final Predicate<Rect> fits;
        private final View view;
        private final Renderer renderer;
        private Screen.Profile profile;
        private Rect box;
        private boolean dirty = true;
        private Frame presented;
        private Observation.Target confidentialTarget;
        private String phase;

        Pump(Screen screen, Resources resources, BiConsumer<Frame, Rect> paint,
             Consumer<Screen.Input> handle, Predicate<Rect> fits, View view) throws IOException {
            this.screen = screen;
            this.resources = resources;
            this.paint = paint;
            this.handle = handle;
            this.fits = fits;
            this.view = view;
            renderer = new Renderer(screen);
            resize();
        }

        private void resize() throws IOException {
            profile = screen.profile();
            box = new Rect(0, 0, profile.columns(), profile.rows());
            renderer.invalidate();
            presented = null;
        }

        /**
         * Wait for the next event, retaining bounded polling for legacy timed leases.
         *
         * @return the next event, or null when a timed wait expires
         * @throws IOException if terminal input fails
         */
        // Both instanceof bindings borrow the screen owned by Session.loop.
        @SuppressWarnings("PMD.CloseResource")
        private Screen.Input read() throws IOException {
            Observation.Target target = view instanceof Root root && root.confidentialFocus()
                    ? root.focusTarget() : null;
            if (screen instanceof Screen.Confidential secure) {
                if (confidentialTarget != null && target != null && !confidentialTarget.equals(target)) {
                    // Retire a partial paste even when both editors are confidential.
                    secure.confidential(false);
                }
                secure.confidential(target != null);
                confidentialTarget = target;
            } else if (target != null) {
                throw new IOException("Screen lacks confidential input support");
            }
            if (screen instanceof Screen.Wakeable events) {
                long wait = resources == null ? Long.MAX_VALUE : resources.nextWaitNanos();
                if (view instanceof Root root) {
                    wait = Math.min(wait, root.nextWaitNanos(System.nanoTime()));
                }
                return events.await(view != null && view.invalidated() ? 0 : wait);
            }
            if (screen instanceof Screen.Timed timed) {
                if (view != null && view.invalidated()) {
                    return timed.poll(1);
                }
                if (resources != null) {
                    return timed.poll(20);
                }
                if (view instanceof Root root) {
                    long wait = root.nextWaitNanos(System.nanoTime());
                    if (wait != Long.MAX_VALUE) {
                        return timed.poll(Math.clamp((wait + 999_999L) / 1_000_000L, 1, 20));
                    }
                }
            }
            return screen.read();
        }

        // Session.loop reads the last phase if a callback fails.
        boolean turn(Screen.Input input) throws IOException {
            advance();
            return dispatch(input);
        }

        Automation.Status guarded(Screen.Input input, java.util.function.Supplier<Automation.Status> guard) throws IOException {
            advance();
            Automation.Status status = guard.get();
            if (status == Automation.Status.SENT) {
                dispatch(input);
            }
            return status;
        }

        private void advance() {
            phase = "advance resources";
            long before = resources == null ? 0 : resources.revision();
            dirty = resources != null && resources.advance();
            if (dirty && view instanceof Root root && before != resources.revision()) {
                root.advancePreferences(resources);
                root.invalidate();
            }
        }

        private boolean dispatch(Screen.Input input) throws IOException {
            if (input == null) {
                return true;
            }
            phase = "handle " + input.key();
            if (input.key() == Screen.Key.QUIT) {
                return !screen.endOfInput() && view instanceof Root root && root.requestUserQuit();
            }
            if (input.key() == Screen.Key.TEXT && screen instanceof Screen.Confidential secure) {
                char[] units = secure.takeSecret();
                if (units != null) {
                    try {
                        if (view instanceof Root root && root.confidentialFocus()
                                && root.focusTarget().equals(confidentialTarget)) {
                            root.inputSecret(units);
                            dirty = true;
                        }
                    } finally {
                        java.util.Arrays.fill(units, '\0');
                    }
                    return true;
                }
            }
            boolean quit = input.key() == Screen.Key.CONTROL && input.standard()
                    && (input.text().equals("q") || input.text().equals("d"));
            if (quit && (!(view instanceof Root) || !fits.test(box))) {
                return view instanceof Root root && root.requestUserQuit();
            }
            if (input.key() == Screen.Key.RESIZE) {
                resize();
            } else if (fits.test(box) && (input.x() < 0 || profile.mouse()
                    && (input.key() == Screen.Key.RELEASE || input.key() == Screen.Key.DRAG
                    || input.x() < box.width() && input.y() < box.height()))) {
                if (view instanceof Root root) {
                    if (root.dispatch(input)) {
                        return root.requestUserQuit();
                    }
                } else {
                    handle.accept(input);
                }
            }
            dirty = true;
            return true;
        }

        // The failure log identifies the exact stage that interrupted presentation.
        // The session owns the screen and its optional extension.
        @SuppressWarnings("PMD.CloseResource")
        Frame present() throws IOException {
            phase = "check invalidation";
            if (view instanceof Root root) {
                root.animate(System.nanoTime(), dirty || root.invalidated());
            }
            if (screen instanceof org.egothor.savrita.render.RasterScreen graphics && graphics.refresh()) {
                dirty = true;
                if (view instanceof Root root) {
                    root.invalidate();
                }
            }
            if (dirty || view != null && view.invalidated()) {
                phase = "update layout";
                Screen.Profile display = profile;
                if (view instanceof Root root) {
                    display = root.displayProfile(profile);
                    root.updateProfile(display);
                } else if (view != null) {
                    view.update(box, profile.palette());
                }
                Frame frame = renderer.nextFrame(display);
                phase = "paint";
                paint.accept(frame, box);
                phase = "present terminal output";
                renderer.present(frame);
                presented = frame;
                dirty = false;
            }
            return presented;
        }
    }
}
