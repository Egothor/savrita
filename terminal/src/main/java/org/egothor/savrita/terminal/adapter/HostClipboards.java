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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.HostClipboard;
import org.egothor.savrita.ui.HostClipboard.Outcome;

/**
 * Creates optional system clipboard exporters for the terminal adapter.
 * A provider runs only after a host application authorizes an explicit copy.
 * Discovery and helper execution run on the resource worker. Only the active
 * terminal owner may transmit an authorized OSC 52 frame.
 */
public final class HostClipboards {
    private static final int LIMIT = 65_536;
    // Bound cancellation latency even when a helper has stopped reading its pipe.
    private static final long CHECK_NANOS = TimeUnit.MILLISECONDS.toNanos(20);

    private HostClipboards() {}

    /**
     * Selects an export policy. None of the policies enables clipboard reads.
     */
    public enum Mode {
        /**
         * Always refuse host export.
         */
        DISABLED,
        /**
         * Prefer the local desktop, or an authorized client terminal on a remote session.
         */
        AUTO,
        /**
         * Use the installed Wayland clipboard tool.
         */
        WAYLAND,
        /**
         * Use the installed X11 clipboard tool.
         */
        X11,
        /**
         * Use the macOS general pasteboard.
         */
        MACOS,
        /**
         * Use Windows clip.exe for the supported plain-text subset.
         */
        WINDOWS,
        /**
         * Request an authorized write-only OSC 52 transmission.
         */
        OSC52
    }

    /**
     * Configures a single-session provider without starting programs or probing clipboard contents.
     * The caller must authorize the terminal route only when the entire connection supports OSC 52.
     * A terminal name alone is insufficient. A known multiplexer disables this route.
     *
     * <p>Native executables come from the trusted system installation, never a search of the
     * working directory or PATH. The caller must trust the inherited installation environment.
     * Explicit native modes override desktop inference, but known remote sessions refuse them.
     * AUTO cannot identify every remote environment. Choose DISABLED or OSC52 when uncertain.
     *
     * <p>The provider admits one native helper at a time. UTF-8 is used for Unix helpers.
     * Windows accepts ASCII text, tab and LF as little-endian UTF-16 without a BOM.
     * Native admission is bounded by 65,536 UTF-16 units and 196,608 encoded bytes.
     * The macOS helper uses a UTF-8 locale and refuses rich-text and PostScript headers.
     * Successful completion indicates submission without a clipboard read or ownership claim.
     * A background clipboard owner may outlive this application.
     *
     * @param mode export policy
     * @param allowOsc52 explicit permission and known support for terminal transmission
     * @param screen the active terminal lease for OSC 52, or null for native export only
     * @return the session provider, reporting disabled or unavailable export without fallback after dispatch
     * @throws NullPointerException if mode is null
     */
    public static HostClipboard.Provider provider(Mode mode, boolean allowOsc52, Screen.Timed screen) {
        Objects.requireNonNull(mode);
        if (mode == Mode.DISABLED) {
            return (text, context) -> () -> Outcome.DISABLED;
        }
        return single((text, context) -> prepare(mode, allowOsc52, screen, text, context));
    }

    // Retain the permit until the worker has finished cleaning up an abandoned helper.
    static HostClipboard.Provider single(HostClipboard.Provider provider) {
        AtomicBoolean busy = new AtomicBoolean();
        return (text, context) -> {
            if (!busy.compareAndSet(false, true)) {
                return () -> Outcome.BUSY;
            }
            try {
                return provider.prepare(text, context);
            } catch (SecurityException unavailable) {
                return () -> Outcome.UNAVAILABLE;
            } finally {
                busy.set(false);
            }
        };
    }

    private static Supplier<Outcome> prepare(Mode mode, boolean allowOsc52, Screen.Timed screen,
                                             String text, Source.Context context) {
        if (context.cancelled()) {
            return () -> Outcome.CANCELLED_BEFORE_DISPATCH;
        }
        Map<String, String> env = System.getenv();
        boolean osc = allowOsc52 && JLineBackend.osc52(screen) != null;
        Mode selected = select(mode, osc, System.getProperty("os.name", ""), env, HostClipboards::installed);
        if (selected == Mode.DISABLED) {
            return () -> Outcome.UNAVAILABLE;
        }
        if (selected == Mode.OSC52) {
            return Osc52.prepare(screen, text);
        }
        Outcome result = launch(selected, command(selected, env), text, context);
        return () -> result;
    }

    private static boolean installed(String executable) {
        Path path = Path.of(executable);
        return path.isAbsolute() && Files.isRegularFile(path) && Files.isExecutable(path);
    }

    private static boolean present(Map<String, String> env, String name) {
        return !env.getOrDefault(name, "").isBlank();
    }

    private static boolean remote(Map<String, String> env) {
        return present(env, "SSH_CONNECTION") || present(env, "SSH_TTY") || present(env, "SSH_CLIENT")
                || present(env, "SSH_ORIGINAL_COMMAND") || present(env, "MOSH_IP");
    }

    private static boolean direct(Map<String, String> env) {
        String term = env.getOrDefault("TERM", "");
        return !present(env, "TMUX") && !present(env, "STY") && !present(env, "ZELLIJ")
                && !term.startsWith("screen") && !term.startsWith("tmux") && !term.equals("dumb");
    }

    static Mode select(Mode mode, boolean osc, String system, Map<String, String> env,
                       Predicate<String> available) {
        Mode fallback = osc && direct(env) ? Mode.OSC52 : Mode.DISABLED;
        if (mode == Mode.DISABLED || mode == Mode.OSC52) {
            return mode == Mode.DISABLED ? Mode.DISABLED : fallback;
        }
        if (remote(env)) {
            return mode == Mode.AUTO ? fallback : Mode.DISABLED;
        }
        String os = system.toLowerCase(Locale.ROOT);
        if (mode != Mode.AUTO) {
            return supported(mode, os, env, available) ? mode : Mode.DISABLED;
        }
        if (os.equals("linux")) {
            String display = env.getOrDefault("DISPLAY", "");
            if (present(env, "WAYLAND_DISPLAY") && supported(Mode.WAYLAND, os, env, available)) {
                return Mode.WAYLAND;
            }
            if ((display.startsWith(":") || display.startsWith("unix:"))
                    && supported(Mode.X11, os, env, available)) {
                return Mode.X11;
            }
        } else if (supported(Mode.MACOS, os, env, available)) {
            return Mode.MACOS;
        } else if (supported(Mode.WINDOWS, os, env, available)) {
            return Mode.WINDOWS;
        }
        return fallback;
    }

    private static boolean supported(Mode mode, String os, Map<String, String> env,
                                     Predicate<String> available) {
        boolean platform = switch (mode) {
            case WAYLAND, X11 -> os.equals("linux");
            case MACOS -> os.equals("mac os x") || os.equals("macos");
            case WINDOWS -> os.startsWith("windows ") && systemRoot(env) != null;
            case AUTO, DISABLED, OSC52 -> false;
        };
        return platform && available.test(command(mode, env).getFirst());
    }

    private static String systemRoot(Map<String, String> env) {
        String root = env.getOrDefault("SystemRoot", "");
        // Restrict discovery to a drive-qualified Windows installation directory.
        return root.matches("(?i)[a-z]:\\\\Windows") ? root : null;
    }

    static List<String> command(Mode mode, Map<String, String> env) {
        return switch (mode) {
            case WAYLAND -> List.of("/usr/bin/wl-copy", "--type", "text/plain");
            case X11 -> List.of("/usr/bin/xclip", "-selection", "clipboard", "-in");
            case MACOS -> List.of("/usr/bin/pbcopy", "-pboard", "general");
            case WINDOWS -> List.of(Objects.requireNonNull(systemRoot(env)) + "\\System32\\clip.exe");
            case DISABLED, AUTO, OSC52 -> throw new IllegalArgumentException("Expected a native provider");
        };
    }

    static Outcome launch(Mode mode, List<String> command, String text, Source.Context context) {
        if (text.isEmpty()) {
            return Outcome.NO_SELECTION;
        }
        if (text.length() > LIMIT || text.startsWith("\uFEFF") || text.codePoints().anyMatch(unit ->
                unit >= Character.MIN_SURROGATE && unit <= Character.MAX_SURROGATE
                        || Character.isISOControl(unit) && unit != '\n' && unit != '\t')) {
            return Outcome.REJECTED;
        }
        // pbcopy detects rich text and PostScript from the initial bytes even on the general pasteboard.
        if (mode == Mode.MACOS && (text.startsWith("{\\rtf") || text.startsWith("%!PS"))) {
            return Outcome.REJECTED;
        }
        // clip.exe has no encoding flag. Avoid relying on its Unicode detection for non-ASCII text.
        if (mode == Mode.WINDOWS && text.chars().anyMatch(unit -> unit > 127)) {
            return Outcome.REJECTED;
        }
        if (context.cancelled()) {
            return Outcome.CANCELLED_BEFORE_DISPATCH;
        }
        byte[] bytes = text.getBytes(mode == Mode.WINDOWS ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_8);
        ProcessBuilder builder = new ProcessBuilder(command)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD);
        if (mode == Mode.MACOS) {
            builder.environment().put("LC_ALL", "en_US.UTF-8");
        }
        return new Transfer(builder, bytes, context).run();
    }

    // One supervised task per admitted operation keeps the resource worker available to
    // interrupt a stalled launch, pipe write or completion wait. Its slot stays charged
    // until the helper task retires, even if the owner has already reported a deadline.
    private static final class Transfer {
        private final ProcessBuilder builder;
        private final byte[] bytes;
        private final Source.Context context;
        private volatile Process process;
        private Outcome result = Outcome.FAILED;

        Transfer(ProcessBuilder builder, byte[] bytes, Source.Context context) {
            this.builder = builder;
            this.bytes = bytes;
            this.context = context;
        }

        Outcome run() {
            Thread task = Thread.ofVirtual().name("savrita-clipboard").start(this::send);
            boolean interrupted = false;
            try {
                while (task.isAlive() && !context.cancelled()) {
                    TimeUnit.NANOSECONDS.timedJoin(task, Math.min(CHECK_NANOS, context.remainingNanos()));
                }
            } catch (InterruptedException cancelled) {
                interrupted = true;
            }
            if (task.isAlive()) {
                task.interrupt();
                stop();
                while (task.isAlive()) {
                    try {
                        task.join();
                    } catch (InterruptedException cancelled) {
                        interrupted = true;
                    }
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            return result;
        }

        private void send() {
            try {
                if (context.cancelled() || Thread.currentThread().isInterrupted()) {
                    result = Outcome.CANCELLED_BEFORE_DISPATCH;
                    return;
                }
                process = builder.start();
                if (context.cancelled() || Thread.currentThread().isInterrupted()) {
                    result = Outcome.UNKNOWN;
                    return;
                }
                try (OutputStream input = process.getOutputStream()) {
                    input.write(bytes);
                }
                result = process.waitFor() == 0 ? Outcome.SUBMITTED : Outcome.FAILED;
            } catch (IOException | SecurityException failure) {
                result = process == null ? Outcome.FAILED : Outcome.UNKNOWN;
            } catch (InterruptedException cancelled) {
                result = Outcome.UNKNOWN;
                Thread.currentThread().interrupt();
            } finally {
                Arrays.fill(bytes, (byte) 0);
                if (result != Outcome.SUBMITTED) {
                    stop();
                }
            }
        }

        private void stop() {
            Process child = process;
            if (child != null && child.isAlive()) {
                // A ProcessHandle avoids waiting for the writer's stream lock. Never signal
                // descendants, which may be the desktop's new clipboard owners.
                child.toHandle().destroyForcibly();
            }
        }
    }
}
