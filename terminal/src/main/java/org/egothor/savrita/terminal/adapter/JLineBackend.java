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

package org.egothor.savrita.terminal.adapter;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.jline.utils.InfoCmp.Capability.*;

import java.io.IOError;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.TerminalBackend;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.terminal.spi.SystemStream;
import org.jline.terminal.spi.TerminalProvider;
import org.jline.utils.Curses;
import org.jline.utils.InfoCmp.Capability;
import org.jline.utils.NonBlockingReader;

/**
 * Acquires a Linux xterm-compatible terminal through JLine's exec provider.
 * The terminal must support UTF-8, full-screen cursor addressing and the selected
 * display policy. Open and close the lease on the same thread.
 * The decoder accepts standard CSI and SS3 keys and the single-character
 * CSI-u and modifyOtherKeys forms when supplied by the terminal. The lease
 * leaves extended keyboard reporting modes under terminal control.
 */
public final class JLineBackend implements TerminalBackend {
    private static final AtomicBoolean LEASED = new AtomicBoolean();
    private final boolean ascii;
    private final Palette palette;
    private final boolean mouse;
    private final int escapeMillis;
    private final GraphicsPolicy policy;
    private GraphicsTransport graphics;

    /**
     * Selects a monochrome display policy.
     *
     * @param ascii true for ASCII-only output, false for the limited Unicode profile
     */
    public JLineBackend(boolean ascii) {
        this(ascii, Palette.MONO);
    }

    /**
     * Selects an explicit xterm display profile. The caller must know that the
     * terminal and any intermediaries support the chosen colors. TERM alone
     * establishes neither the actual palette entries nor direct RGB support.
     *
     * @param ascii true for ASCII-only output, false for the limited Unicode profile
     * @param palette explicit color model, or MONO or UNKNOWN for default colors
     * @throws NullPointerException for a null palette
     */
    public JLineBackend(boolean ascii, Palette palette) {
        this(ascii, palette, false);
    }

    /**
     * Selects the input and display profile. Enable mouse reporting only when
     * the terminal and intermediaries support xterm SGR button reporting.
     * The lease enables primary presses, motion, release and vertical wheel events and resets
     * reporting on close. Keyboard navigation is always available.
     *
     * @param ascii true for ASCII-only output, false for the limited Unicode profile
     * @param palette explicit color model, or MONO or UNKNOWN for default colors
     * @param mouse true to enable SGR mouse reporting and motion with a button held
     * @throws NullPointerException for a null palette
     */
    public JLineBackend(boolean ascii, Palette palette, boolean mouse) {
        this(ascii, palette, mouse, 150);
    }

    /**
     * Configures the delay for distinguishing standalone Escape from a sequence prefix.
     * Each subsequent character renews the deadline for a fragmented key.
     *
     * @param ascii true for ASCII-only output, false for limited Unicode
     * @param palette explicit color model, or MONO or UNKNOWN for default colors
     * @param mouse true to enable SGR mouse reporting
     * @param escapeMillis inter-character timeout from 10 through 1000 milliseconds
     * @throws IllegalArgumentException if the timeout is outside the supported range
     * @throws NullPointerException for a null palette
     */
    public JLineBackend(boolean ascii, Palette palette, boolean mouse, int escapeMillis) {
        this(ascii, palette, mouse, escapeMillis, GraphicsPolicy.AUTO);
    }

    /**
     * A graphics leaf can trigger a bounded probe for the selected profile.
     * Native transfers require positive capability and geometry evidence.
     *
     * @param ascii true for ASCII-only output
     * @param palette explicit display policy
     * @param mouse whether to enable SGR mouse reporting
     * @param escapeMillis inter-character timeout from 10 through 1000 milliseconds
     * @param policy graphics preference
     * @throws IllegalArgumentException for a timeout outside 10 through 1000
     * @throws NullPointerException for a null palette or policy
     */
    public JLineBackend(boolean ascii, Palette palette, boolean mouse, int escapeMillis, GraphicsPolicy policy) {
        this.policy = Objects.requireNonNull(policy);
        if (escapeMillis < 10 || escapeMillis > 1000) {
            throw new IllegalArgumentException("Expected 10–1000 milliseconds");
        }
        this.escapeMillis = escapeMillis;
        this.ascii = ascii;
        this.palette = Objects.requireNonNull(palette);
        this.mouse = mouse;
    }

    /**
     * Reports the last effective representation on the owner thread.
     *
     * @return the active protocol or a character fallback reason
     */
    public String graphicsStatus() {
        return graphics == null ? "CHARACTER_ONLY: no graphics request" : graphics.status();
    }

    /**
     * Acquires the system terminal on the calling thread. The caller must close the lease.
     *
     * @return an active, wakeable screen with one reserved column to prevent wrap
     * @throws IOException if standard input or output is not a terminal, required
     *         capabilities are unavailable or terminal setup fails
     */
    @Override
    public Screen.Timed open() throws IOException {
        return open(screen -> {});
    }

    /**
     * Acquires the system terminal and configures the live lease on its owner thread.
     * The callback borrows the screen for configuration and must not close it.
     * If configuration throws, the backend closes the lease before propagating
     * the failure. On success the caller owns the returned lease.
     *
     * @param configure synchronous callback invoked once after terminal setup
     * @return the configured, active screen to close or transfer to a session
     * @throws NullPointerException if the callback is null
     * @throws IOException if terminal acquisition or setup fails
     */
    public Screen.Timed open(Consumer<Screen.Timed> configure) throws IOException {
        Objects.requireNonNull(configure);
        java.util.logging.Logger log = java.util.logging.Logger.getLogger(JLineBackend.class.getName());
        log.fine("Opening system terminal");
        requireTerminal();
        claim();
        graphics = null;
        Connection screen;
        try {
            screen = new Connection(ascii, palette, mouse, escapeMillis, this);
        } catch (IOException | RuntimeException | Error failure) {
            release();
            throw failure;
        }
        try {
            screen.start();
            configure.accept(screen);
            log.fine("Terminal lease acquired");
            return screen;
        } catch (IOException | RuntimeException | Error failure) {
            try {
                screen.close();
            } catch (IOException | RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    static void claim() throws IOException {
        if (!LEASED.compareAndSet(false, true)) {
            throw new IOException("Terminal already leased");
        }
    }

    static void release() {
        LEASED.set(false);
    }

    static void requireTerminal() throws IOException {
        TerminalProvider provider = TerminalProvider.load("exec");
        if (!provider.isSystemStream(SystemStream.Input) || !provider.isSystemStream(SystemStream.Output)) {
            throw new IOException("Savrita needs a TTY on stdin and stdout");
        }
    }

    static Terminal systemTerminal() throws IOException {
        return TerminalBuilder.builder().system(true).provider("exec").dumb(false)
                .systemOutput(TerminalBuilder.SystemOutput.SysOut).devTty(false)
                .encoding(UTF_8).nativeSignals(true).build();
    }

    /**
     * Acquires exclusive main-buffer output without entering raw mode or
     * starting a reader. Start on a fresh line with normal xterm margins.
     * The caller must prevent all other output until the lease closes.
     *
     * @param rows fixed status height from 1 to 8, with space for a log and a free row below
     * @return owner-thread passive display
     * @throws IllegalArgumentException for an invalid height
     * @throws IOException for an unavailable or unsuitable terminal
     */
    public InlineDisplay inline(int rows) throws IOException {
        return InlineDisplay.open(rows, ascii, palette);
    }

    // Only a lease acquired here can expose the trusted control channel.
    static Osc52 osc52(Screen.Timed screen) {
        return screen instanceof Connection connection ? connection.osc52 : null;
    }

    static String sgr(Ink ink, Palette palette) {
        StringBuilder codes = new StringBuilder();
        if ((ink.attributes() & 1) != 0) {
            codes.append("\033[1m");
        }
        if ((ink.attributes() & 2) != 0) {
            codes.append("\033[4m");
        }
        if (ink.reverse()) {
            codes.append("\033[7m");
        }
        if ((ink.attributes() & 8) != 0) {
            codes.append("\033[2m");
        }
        color(codes, palette, ink.foreground(), 30);
        color(codes, palette, ink.background(), 40);
        return codes.toString();
    }

    private static void color(StringBuilder codes, Palette palette, int rgb, int base) {
        if (rgb == -1 || palette == Palette.MONO || palette == Palette.UNKNOWN) {
            return;
        }
        codes.append("\033[");
        switch (palette) {
            case RGB -> codes.append(base + 8).append(";2;").append(rgb >> 16)
                    .append(';').append(rgb >> 8 & 255).append(';').append(rgb & 255);
            case ANSI256 -> codes.append(base + 8).append(";5;").append(palette.index(rgb));
            case ANSI16 -> {
                int index = palette.index(rgb);
                codes.append(base + (index < 8 ? index : 60 + index - 8));
            }
            default -> throw new IllegalStateException("Unsupported palette");
        }
        codes.append('m');
    }

    /**
     * Owns the active JLine terminal and its input reader.
     * The session thread performs decoding and output while the reader transfers raw characters.
     */
    private static final class Connection implements Screen.Wakeable, Screen.Confidential,
            org.egothor.savrita.render.RasterScreen {
        private final JLineBackend backend;
        private GraphicsTransport graphics;
        private final Terminal terminal;
        private final Osc52 osc52;
        private final boolean ascii;
        private final Palette palette;
        private final AtomicBoolean resized = new AtomicBoolean();
        private final int[] incoming = new int[64];
        private final long[] received = new long[incoming.length];
        private int head;
        private int queued;
        private boolean ended;
        private boolean stopped;
        private Thread reader;
        private boolean signalled;
        private IOException inputFailure;
        private final KeyDecoder decoder;
        private final boolean mouse;
        private Profile currentProfile;
        private boolean clearOnResize;
        private boolean active;
        private Ink current = new Ink(-1, -1, 0);

        Connection(boolean ascii, Palette palette, boolean mouse, int escapeMillis, JLineBackend backend) throws IOException {
            this.backend = backend;
            this.ascii = ascii;
            this.palette = palette;
            this.mouse = mouse;
            decoder = new KeyDecoder(mouse, escapeMillis);
            terminal = systemTerminal();
            osc52 = new Osc52(terminal.output(), () -> active && !stopped);
        }

        @Override public void confidential(boolean enabled) {
            decoder.confidential(enabled);
        }

        @Override public char[] takeSecret() {
            return decoder.takeSecret();
        }

        @Override public boolean endOfInput() {
            return ended;
        }

        void start() throws IOException {
            String type = terminal.getType();
            if (!"xterm".equals(type) && !"xterm-256color".equals(type)
                    && !"xterm-kitty".equals(type) && !"konsole".equals(type)) {
                throw new IOException("Savrita requires an xterm-compatible TTY");
            }
            for (Capability capability : new Capability[]{enter_ca_mode, exit_ca_mode, cursor_address,
                    cursor_invisible, cursor_normal, enter_reverse_mode, exit_attribute_mode, clear_screen}) {
                if (terminal.getStringCapability(capability) == null) {
                    throw new IOException("Missing fullscreen terminal capability");
                }
            }
            terminal.handle(Terminal.Signal.WINCH, signal -> {
                resized.set(true);
                wake();
            });
            profile();
            terminal.enterRawMode();
            active = true;
            control(enter_ca_mode);
            control(exit_attribute_mode);
            control(cursor_invisible);
            output("\033[?2004h");
            if (mouse) {
                output("\033[?1006h\033[?1002h");
            }
            control(clear_screen);
            flush();
            reader = Thread.ofVirtual().name("savrita-input").start(this::receive);
        }

        /**
         * Reads the current usable geometry and reserves the final physical column.
         *
         * @return the current profile after applying the configured display policy
         * @throws IOException if the terminal dimensions are unsupported
         */
        @Override
        public Profile profile() throws IOException {
            org.jline.terminal.Size size = terminal.getSize();
            try {
                currentProfile = new Profile(size.getColumns() - 1, size.getRows(), ascii, palette, mouse);
                if (graphics != null && clearOnResize) {
                    graphics.reset(currentProfile);
                }
                if (clearOnResize) {
                    // A narrower terminal can move old content into the reserved column.
                    control(exit_attribute_mode);
                    current = new Ink(-1, -1, 0);
                    control(clear_screen);
                    clearOnResize = false;
                }
                return currentProfile;
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Unsupported TTY dimensions", invalid);
            }
        }

        /**
         * Transfers raw characters to the owner thread through a bounded queue.
         * The owner alone decodes events and updates UI state.
         */
        private void receive() {
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    int character = terminal.reader().read();
                    synchronized (incoming) {
                        while (!stopped && queued == incoming.length) {
                            incoming.wait();
                        }
                        if (stopped) {
                            return;
                        }
                        int tail = (head + queued) % incoming.length;
                        incoming[tail] = character;
                        received[tail] = System.nanoTime();
                        queued++;
                        incoming.notifyAll();
                    }
                    if (character == NonBlockingReader.EOF) {
                        return;
                    }
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (IOError failure) {
                // JLine's exec provider wraps an interrupted stty operation during reader cancellation.
                synchronized (incoming) {
                    if (!stopped || !(failure.getCause() instanceof InterruptedIOException)) {
                        throw failure;
                    }
                }
                Thread.currentThread().interrupt();
            } catch (IOException failure) {
                synchronized (incoming) {
                    inputFailure = failure;
                    incoming.notifyAll();
                }
            }
        }

        /**
         * Signals the owner thread that a pending update needs attention.
         * The signal remains pending until the next wait and can be sent from any thread.
         */
        @Override
        public void wake() {
            synchronized (incoming) {
                signalled = true;
                incoming.notifyAll();
            }
        }

        /**
         * Waits until the decoder supplies a complete event.
         *
         * @return the next event, including a quit event at end of input
         * @throws IOException if the input stream fails or the wait is interrupted
         */
        @Override
        public Input read() throws IOException {
            Input input;
            do {
                input = await(Long.MAX_VALUE);
            } while (input == null);
            return input;
        }

        /**
         * Checks for a complete event within the requested interval.
         *
         * @param timeoutMillis positive upper bound on the wait in milliseconds
         * @return an event, or null if none is ready
         * @throws IllegalArgumentException if the timeout is nonpositive
         * @throws IOException if the input stream fails or the wait is interrupted
         */
        @Override
        public Input poll(int timeoutMillis) throws IOException {
            if (timeoutMillis <= 0) {
                throw new IllegalArgumentException("Positive input timeout required");
            }
            return await(TimeUnit.MILLISECONDS.toNanos(timeoutMillis));
        }

        /**
         * Waits for a complete event, a resize, an external signal or expiry.
         *
         * @param nanos wait limit in nanoseconds, zero for an immediate check or
         *         {@link Long#MAX_VALUE} for an indefinite wait
         * @return the next event, or null if no event is ready
         * @throws IllegalArgumentException if the timeout is negative
         * @throws IOException if the input stream fails or the wait is interrupted
         */
        @Override
        public Input await(long nanos) throws IOException {
            if (nanos < 0) {
                throw new IllegalArgumentException("Negative input timeout");
            }
            synchronized (incoming) {
                nanos = Math.min(nanos, decoder.remaining(System.nanoTime()));
                if (graphics != null) {
                    nanos = Math.min(nanos, graphics.remaining(System.nanoTime()));
                }
                if (queued == 0 && !signalled && inputFailure == null && nanos > 0) {
                    try {
                        if (nanos == Long.MAX_VALUE) {
                            incoming.wait();
                        } else {
                            TimeUnit.NANOSECONDS.timedWait(incoming, nanos);
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while waiting for input", interrupted);
                    }
                }
                signalled = false;
                if (resized.getAndSet(false)) {
                    clearOnResize = true;
                    return new Input(Key.RESIZE);
                }
                // Drain only the bounded batch already available, through one decoded event.
                while (queued > 0) {
                    // Compare arrival times even when rendering delayed the owner.
                    long arrival = received[head];
                    Input expired = decoder.expire(arrival);
                    if (expired != null) {
                        return expired;
                    }
                    int character = incoming[head];
                    incoming[head] = 0;
                    head = (head + 1) % incoming.length;
                    queued--;
                    incoming.notifyAll();
                    if (character == NonBlockingReader.EOF) {
                        ended = true;
                        decoder.clear();
                        return new Input(Key.QUIT);
                    }
                    Input input = decoder.accept((char) character, arrival);
                    if (input != null && (input.key() == Key.RELEASE || input.key() == Key.DRAG
                            || input.x() < currentProfile.columns() && input.y() < currentProfile.rows())) {
                        return input;
                    }
                }
                if (inputFailure != null) {
                    throw inputFailure;
                }
                if (graphics != null) {
                    graphics.expire(System.nanoTime());
                }
                return decoder.expire(System.nanoTime());
            }
        }

        @Override
        public org.egothor.savrita.render.Raster.Metrics metrics() {
            if (graphics == null) {
                graphics = new GraphicsTransport(terminal.output(), backend.policy, System.getenv());
                backend.graphics = graphics;
                decoder.graphics(graphics);
                graphics.initialize(currentProfile);
            }
            return graphics.metrics();
        }

        @Override
        public boolean refresh() {
            return graphics != null && graphics.refresh();
        }

        @Override
        public java.util.List<org.egothor.savrita.layout.Rect> reconcile(
                java.util.List<Placement> proposed) throws IOException {
            if (graphics == null) {
                return java.util.List.of();
            }
            java.util.List<org.egothor.savrita.layout.Rect> dirty = graphics.reconcile(proposed);
            if (!dirty.isEmpty()) {
                current = new Ink(-1, -1, 0);
            }
            return dirty;
        }

        @Override
        public boolean place() throws IOException {
            if (graphics != null && graphics.place()) {
                current = new Ink(-1, -1, 0);
                return true;
            }
            return false;
        }

        /**
         * Positions the cursor and writes the run with its effective style.
         *
         * @param run sanitized text and screen coordinates supplied by the renderer
         * @throws IOException if the terminal rejects the output
         */
        @Override
        public void write(Frame.Run run) throws IOException {
            control(cursor_address, run.y(), run.x());
            if (!current.equals(run.ink())) {
                control(exit_attribute_mode);
                output(sgr(run.ink(), palette));
                current = run.ink();
            }
            output(run.text());
        }

        private void control(Capability capability, Object... parameters) throws IOException {
            output(Curses.tputs(terminal.getStringCapability(capability), parameters));
        }

        private void output(String text) throws IOException {
            terminal.output().write(text.getBytes(UTF_8));
        }

        /**
         * Flushes the current output batch to the terminal.
         *
         * @throws IOException if the output stream cannot be flushed
         */
        @Override
        public void flush() throws IOException {
            terminal.output().flush();
            if (graphics != null) {
                graphics.commit();
            }
        }

        /**
         * Stops the reader and restores terminal modes before releasing the lease.
         *
         * @throws IOException if restoration or terminal closure fails
         */
        @Override
        public void close() throws IOException {
            synchronized (incoming) {
                if (stopped) {
                    return;
                }
                stopped = true;
                Arrays.fill(incoming, 0);
                queued = 0;
                decoder.clear();
                incoming.notifyAll();
            }
            try (terminal) {
                if (reader != null) {
                    reader.interrupt();
                    // The exec provider can set VMIN and VTIME during a read.
                    // Let the interrupted reader finish before JLine restores the lease.
                    try {
                        reader.join(java.time.Duration.ofSeconds(1));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (active) {
                    active = false;
                    if (graphics != null) {
                        try {
                            graphics.retire();
                        } finally {
                            restore();
                        }
                        return;
                    }
                    restore();
                }
            } finally {
                release();
            }
        }

        private void restore() throws IOException {
            if (mouse) {
                output("\033[?1002l\033[?1006l");
            }
            output("\033[?2004l");
            control(exit_attribute_mode);
            control(cursor_normal);
            control(exit_ca_mode);
            flush();
        }
    }
}
