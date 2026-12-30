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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.terminal.adapter.HostClipboards.Mode;
import org.egothor.savrita.ui.HostClipboard;
import org.egothor.savrita.ui.HostClipboard.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.egothor.savrita.terminal.adapter.HostClipboards.Mode.*;
import static org.junit.jupiter.api.Assertions.*;

class HostClipboardsTest {
    private static final Map<String, String> LOCAL = Map.of("WAYLAND_DISPLAY", "wayland-0", "DISPLAY", ":0");
    private static final Predicate<String> PRESENT = path -> true;

    @Test
    void providerRefusesDisabledAndUnsupportedRoutesWithoutStartingAHelper() {
        assertThrows(NullPointerException.class, () -> HostClipboards.provider(null, false, null));
        assertEquals(Outcome.DISABLED, HostClipboards.provider(DISABLED, true, null).prepare("data", null).get());
        assertEquals(Outcome.UNAVAILABLE, run(HostClipboards.provider(OSC52, true, null), "data", Duration.ofSeconds(3)));
        assertEquals(Outcome.UNAVAILABLE, run(HostClipboards.provider(OSC52, false, null), "data", Duration.ofSeconds(3)));
    }

    @Test
    void autoPrefersDesktopAndHonorsExplicitChoice() {
        assertEquals(WAYLAND, HostClipboards.select(AUTO, true, "Linux", LOCAL, PRESENT));
        assertEquals(X11, HostClipboards.select(AUTO, true, "Linux", LOCAL, path -> path.endsWith("xclip")));
        assertEquals(X11, HostClipboards.select(X11, true, "Linux", LOCAL, PRESENT));
        assertEquals(WAYLAND, HostClipboards.select(WAYLAND, false, "Linux", Map.of(), PRESENT));
        assertEquals(MACOS, HostClipboards.select(AUTO, true, "Mac OS X", Map.of(), PRESENT));
        assertEquals(WINDOWS, HostClipboards.select(AUTO, true, "Windows 11",
                Map.of("SystemRoot", "C:\\Windows"), PRESENT));
        assertEquals(DISABLED, HostClipboards.select(WINDOWS, true, "Linux", LOCAL, PRESENT));
        assertEquals(DISABLED, HostClipboards.select(WAYLAND, true, "Linux", LOCAL, path -> false));
        assertEquals(DISABLED, HostClipboards.select(DISABLED, true, "Linux", LOCAL, PRESENT));
        assertEquals(DISABLED, HostClipboards.select(AUTO, false, "Linux", Map.of("TERM", "xterm-256color"), PRESENT));
        assertEquals(DISABLED, HostClipboards.select(AUTO, false, "Linux", Map.of("DISPLAY", "remote:1"), PRESENT));
        assertEquals(DISABLED, HostClipboards.select(AUTO, false, "Other", LOCAL, PRESENT));
        assertEquals(DISABLED, HostClipboards.select(AUTO, false, "Windows 11", Map.of("SystemRoot", "."), PRESENT));
        assertEquals(OSC52, HostClipboards.select(AUTO, true, "Linux", LOCAL, path -> false));
    }

    @Test
    void remoteAndMultiplexerIndicatorsNeverSelectRemoteDesktopOrPassthrough() {
        for (String key : List.of("SSH_TTY", "SSH_CONNECTION", "SSH_CLIENT", "SSH_ORIGINAL_COMMAND", "MOSH_IP")) {
            Map<String, String> env = Map.of(key, "present", "DISPLAY", ":0", "WAYLAND_DISPLAY", "wayland-0");
            assertEquals(OSC52, HostClipboards.select(AUTO, true, "Linux", env, PRESENT));
            assertEquals(DISABLED, HostClipboards.select(AUTO, false, "Linux", env, PRESENT));
            assertEquals(DISABLED, HostClipboards.select(X11, true, "Linux", env, PRESENT));
        }
        for (String key : List.of("STY", "TMUX", "ZELLIJ")) {
            assertEquals(DISABLED, HostClipboards.select(OSC52, true, "Linux", Map.of(key, "present"), PRESENT));
        }
        assertEquals(DISABLED, HostClipboards.select(OSC52, true, "Linux", Map.of("TERM", "screen-256color"), PRESENT));
        assertEquals(DISABLED, HostClipboards.select(OSC52, false, "Linux", LOCAL, PRESENT));
        assertEquals(OSC52, HostClipboards.select(OSC52, true, "Linux", LOCAL, PRESENT));
    }

    @Test
    void helpersHaveFixedArgumentsAndAbsoluteInstallationPaths() {
        assertEquals(List.of("/usr/bin/wl-copy", "--type", "text/plain"), HostClipboards.command(WAYLAND, LOCAL));
        assertEquals(List.of("/usr/bin/xclip", "-selection", "clipboard", "-in"), HostClipboards.command(X11, LOCAL));
        assertEquals(List.of("/usr/bin/pbcopy", "-pboard", "general"), HostClipboards.command(MACOS, LOCAL));
        assertEquals(List.of("C:\\Windows\\System32\\clip.exe"),
                HostClipboards.command(WINDOWS, Map.of("SystemRoot", "C:\\Windows")));
    }

    private static Outcome run(HostClipboard.Provider provider, String text, Duration timeout) {
        try (Resources resources = new Resources("fixture")) {
            CompletableFuture<Outcome> result = new CompletableFuture<>();
            Resources.Read<String, Boolean> read = resources.resource();
            read.load("export", (key, context) -> {
                result.complete(provider.prepare(text, context).get());
                return Source.Work.direct(CompletableFuture.completedFuture(true));
            }, timeout);
            return result.orTimeout(8, TimeUnit.SECONDS).join();
        }
    }

    private static List<String> fixture(Path file, String operation) throws Exception {
        Path executable = Path.of(System.getProperty("java.home"), "bin", "java");
        Path classes = Path.of(Sink.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return List.of(executable.toString(), "-cp", classes.toString(), Sink.class.getName(),
                operation, file.toString());
    }

    private static void waitFor(Path path) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!Files.exists(path) && System.nanoTime() < end) {
            Thread.yield();
        }
        assertTrue(Files.exists(path));
    }

    @Test
    void submittedHelperCanLeaveAClipboardOwnerAfterSessionClose(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("clipboard");
        List<String> command = fixture(file, "owner");
        assertEquals(Outcome.SUBMITTED, run((text, context) ->
                () -> HostClipboards.launch(WAYLAND, command, text, context), "data", Duration.ofSeconds(3)));
        Files.createFile(Path.of(file + ".release"));
        waitFor(Path.of(file + ".owned"));
        assertEquals("data", Files.readString(file));
    }

    @Test
    void realProcessReceivesOnlyExactStdinAndMacLocale(@TempDir Path temp) throws Exception {
        String text = "  e\u0301\t界🙂\n$(echo unsafe); \"quotes\"\n\n";
        for (Mode mode : List.of(WAYLAND, X11, MACOS)) {
            Path file = temp.resolve(mode.name());
            List<String> command = fixture(file, "copy");
            assertEquals(Outcome.SUBMITTED, run((data, context) ->
                    () -> HostClipboards.launch(mode, command, data, context), text, Duration.ofSeconds(3)));
            assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file));
            if (mode == MACOS) {
                assertEquals("en_US.UTF-8", Files.readString(Path.of(file + ".locale")));
            }
        }
    }

    @Test
    void windowsSendsUtf16LeWithoutBomAndRefusesAmbiguousEncoding(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("windows");
        List<String> command = fixture(file, "copy");
        for (String text : List.of("A", "line\t1\n\n")) {
            assertEquals(Outcome.SUBMITTED, run((data, context) ->
                    () -> HostClipboards.launch(WINDOWS, command, data, context), text, Duration.ofSeconds(3)));
            assertArrayEquals(text.getBytes(StandardCharsets.UTF_16LE), Files.readAllBytes(file));
        }
        for (String text : List.of("界", "Ａ", "e\u0301", "🙂")) {
            assertEquals(Outcome.REJECTED, HostClipboards.launch(WINDOWS, command, text, null));
        }
    }

    @Test
    void rejectsUnsupportedDataAndPreservesTheExactCapacityBoundary(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("boundary");
        List<String> command = fixture(file, "copy");
        assertEquals(Outcome.NO_SELECTION, HostClipboards.launch(X11, command, "", null));
        for (String text : List.of("\uFEFFmarker", "x\u0000", "\uD800", "界".repeat(65_537))) {
            assertEquals(Outcome.REJECTED, HostClipboards.launch(X11, command, text, null));
        }
        for (String text : List.of("{\\rtf1 hello}", "%!PS-Adobe-3.0")) {
            assertEquals(Outcome.REJECTED, HostClipboards.launch(MACOS, command, text, null));
        }
        assertFalse(Files.exists(file));
        String text = "界".repeat(65_536);
        assertEquals(Outcome.SUBMITTED, run((data, context) ->
                () -> HostClipboards.launch(WAYLAND, command, data, context), text, Duration.ofSeconds(3)));
        assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file));
    }

    @Test
    void missingHelperAndNonzeroExitDoNotBecomeSuccessfulSubmissions(@TempDir Path temp) throws Exception {
        List<String> missing = List.of(temp.resolve("missing").toString());
        assertEquals(Outcome.FAILED, run((text, context) ->
                () -> HostClipboards.launch(X11, missing, text, context), "data", Duration.ofSeconds(3)));
        List<String> failing = fixture(temp.resolve("failed"), "fail");
        assertEquals(Outcome.FAILED, run((text, context) ->
                () -> HostClipboards.launch(WAYLAND, failing, text, context), "data", Duration.ofSeconds(3)));
    }

    @Test
    void stalledWriteAndCompletionObserveDeadlines(@TempDir Path temp) throws Exception {
        for (String operation : List.of("blocked", "waiting")) {
            Path file = temp.resolve(operation);
            List<String> fixture = fixture(file, operation);
            assertEquals(Outcome.UNKNOWN, run((text, context) ->
                    () -> HostClipboards.launch(X11, fixture, text, context), "界".repeat(65_536),
                    Duration.ofSeconds(1)));
            assertTrue(Files.exists(file));
        }
    }

    @Test
    void cancellationStopsAnOutstandingHelper(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("started");
        List<String> command = fixture(file, "waiting");
        HostClipboard.Provider provider = HostClipboards.single((text, context) -> {
            Outcome result = HostClipboards.launch(WAYLAND, command, text, context);
            return () -> result;
        });
        try (Resources resources = new Resources("fixture")) {
            Resources.Read<String, Outcome> read = resources.resource();
            CompletableFuture<Outcome> done = new CompletableFuture<>();
            read.load("key", (key, context) -> {
                Outcome result = provider.prepare("text", context).get();
                done.complete(result);
                return Source.Work.direct(CompletableFuture.completedFuture(result));
            }, Duration.ofSeconds(5));
            waitFor(file);
            assertEquals(Outcome.BUSY, run(provider, "second", Duration.ofSeconds(3)));
            read.cancel();
            assertEquals(Outcome.UNKNOWN, done.get(3, TimeUnit.SECONDS));
            assertEquals(Resources.State.CANCELLED, read.snapshot().state());
            assertEquals("text", Files.readString(file));
        }
    }

    @Test
    void cancelledWorkerDoesNotStartANewHelper(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("cancelled");
        List<String> command = fixture(file, "copy");
        CompletableFuture<Source.Context> started = new CompletableFuture<>();
        CompletableFuture<Boolean> release = new CompletableFuture<>();
        CompletableFuture<Outcome> done = new CompletableFuture<>();
        try (Resources resources = new Resources("fixture")) {
            Resources.Read<String, Outcome> read = resources.resource();
            read.load("key", (key, context) -> {
                started.complete(context);
                release.get(3, TimeUnit.SECONDS);
                Outcome result = HostClipboards.launch(WAYLAND, command, "text", context);
                done.complete(result);
                return Source.Work.direct(CompletableFuture.completedFuture(result));
            });
            started.get(3, TimeUnit.SECONDS);
            read.cancel();
            release.complete(true);
            assertEquals(Outcome.CANCELLED_BEFORE_DISPATCH, done.get(3, TimeUnit.SECONDS));
            assertFalse(Files.exists(file));
        }
    }

    // The test helper is a separate JVM rather than a shell, so quoting cannot alter
    // the payload. Its inert modes simulate helpers that fail to consume or release stdin.
    static final class Sink {
        private Sink() {}

        /**
         * Exercises stdin transfer, helper failure, delayed completion or background ownership.
         *
         * @param args fixture mode and private output path
         * @throws Exception if the fixture fails or its wait is interrupted
         */
        public static void main(String[] args) throws Exception {
            Path file = Path.of(args[1]);
            if (args[0].equals("retained")) {
                Path release = Path.of(file + ".release");
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (!Files.exists(release) && System.nanoTime() < end) {
                    Thread.yield();
                }
                if (Files.exists(release)) {
                    Files.createFile(Path.of(file + ".owned"));
                }
                return;
            }
            if (args[0].equals("blocked")) {
                Files.createFile(file);
            } else {
                Files.write(file, System.in.readAllBytes());
                Files.writeString(Path.of(file + ".locale"), System.getenv().getOrDefault("LC_ALL", ""));
            }
            if (args[0].equals("fail")) {
                throw new IOException("Fixture failure");
            }
            if (args[0].equals("owner")) {
                new ProcessBuilder(fixture(file, "retained"))
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
            }
            if (args[0].equals("blocked") || args[0].equals("waiting")) {
                new CountDownLatch(1).await(10, TimeUnit.SECONDS);
            }
        }
    }
}
