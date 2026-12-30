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

package org.egothor.savrita.example;

import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import java.io.IOException;
import java.util.List;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.HostClipboards;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Form;
import org.egothor.savrita.ui.HostClipboard;
import org.egothor.savrita.ui.Session;
import org.egothor.savrita.ui.Root;

/**
 * Launches the Savrita workbench, a greeting form or a scripted terminal session.
 *
 * The workbench reads generated records locally by default. The optional HTTP fixture
 * binds to the loopback interface and serves the same data. Diagnostics go to rotating
 * files under {@code .savrita/logs} in the user's home directory.
 */
public final class Example {
    private static final Logger LOG = Logger.getLogger("org.egothor.savrita");
    private static final String HOST = "--host-clipboard=";

    private Example() {}

    /**
     * Runs the selected session on the calling thread and releases its resources on exit.
     *
     * Use {@code --form} for the greeting form or {@code --automation} for the line protocol.
     * The form excludes {@code --http}, {@code --mouse} and automation. Automation accepts one
     * {@code --capture=disabled}, {@code --capture=internal} or {@code --capture=external} option.
     * The modern interactive workbench accepts one explicit {@code --host-clipboard=auto}
     * or provider option. Only {@code --host-clipboard=osc52} authorizes terminal export.
     * Use {@code --host-shortcut=ctrl-alt-y} to replace the default Ctrl+Alt+C.
     * The process exits with status 2 for invalid options or 1 for a startup or session failure.
     *
     * @param args non-null command-line options, including optional {@code --ascii}, {@code --http},
     * {@code --mouse} and at most one of {@code --mono}, {@code --16}, {@code --256} or {@code --rgb}
     * and optionally one workbench theme flag or {@code --legacy} for the original layout.
     * The default is {@code --modern-dark}.
     * @throws NullPointerException if the array or an option is null
     */
    public static void main(String[] args) {
        List<String> options = List.of(args);
        Map<String, Palette> colors = Map.of("--mono", Palette.MONO, "--16", Palette.ANSI16,
                "--256", Palette.ANSI256, "--rgb", Palette.RGB);
        List<String> overrides = options.stream().filter(colors::containsKey).toList();
        boolean automated = options.contains("--automation");
        List<String> captures = options.stream().filter(s -> s.startsWith("--capture=")).toList();
        List<String> hosts = options.stream().filter(s -> s.startsWith(HOST)).toList();
        boolean alternate = options.contains("--host-shortcut=ctrl-alt-y");
        List<String> appearance = options.stream()
                .filter(s -> s.equals("--legacy") || Workbench.CATALOGUE.entries().stream()
                        .anyMatch(entry -> option(entry).equals(s))).toList();
        if (hosts.size() > 1 || !hosts.isEmpty() && (automated || options.contains("--form")
                || options.contains("--legacy") || !List.of("disabled", "auto", "wayland", "x11", "macos",
                "windows", "osc52").contains(hosts.getFirst().substring(HOST.length())))
                || alternate && (hosts.isEmpty() || hosts.contains(HOST + "disabled"))
                || appearance.size() > 1 || !appearance.isEmpty() && options.contains("--form")
                || captures.size() > 1 || !captures.isEmpty() && !automated || automated && options.contains("--form")
                || captures.stream().anyMatch(s -> !List.of("--capture=disabled", "--capture=internal",
                        "--capture=external").contains(s)) || overrides.size() > 1 || options.contains("--form") && (options.contains("--http") || options.contains("--mouse"))
                || options.stream().anyMatch(arg -> !arg.equals("--ascii") && !arg.equals("--http")
                        && !arg.equals("--mouse") && !arg.equals("--form") && !arg.equals("--automation")
                        && !appearance.contains(arg) && !captures.contains(arg) && !colors.containsKey(arg)
                        && !hosts.contains(arg) && !arg.equals("--host-shortcut=ctrl-alt-y"))) {
            System.err.println("Usage: Example [--ascii] [--http|--form] [--mouse] [--mono|--16|--256|--rgb] "
                    + "[" + String.join("|", Workbench.CATALOGUE.entries().stream().map(Example::option).toList())
                    + "|--legacy] [--automation [--capture=disabled|internal|external]]"
                    + " [--host-clipboard=disabled|auto|wayland|x11|macos|windows|osc52]"
                    + " [--host-shortcut=ctrl-alt-y]");
            System.exit(2);
        }
        Palette palette = overrides.isEmpty() ? Palette.ANSI256 : colors.get(overrides.getFirst());
        JLineBackend backend = new JLineBackend(options.contains("--ascii"), palette, options.contains("--mouse"));
        Path directory = Path.of(System.getProperty("user.home"), ".savrita", "logs");
        int status = run(options, palette, backend, automated, directory);
        if (status != 0) {
            System.exit(status);
        }
    }

    private static String option(ThemeCatalogue.Entry entry) {
        return "--" + entry.id().replaceAll("([a-z])([A-Z])", "$1-$2").toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Runs one session with a temporary logging handler and restores the logger on exit.
     *
     * @param options validated command-line arguments
     * @param palette color model for the workbench or automation screen
     * @param backend source of the interactive terminal lease
     * @param automated whether to use the standard-stream protocol
     * @param directory directory for rotating diagnostic logs, created if absent
     * @return zero on normal exit or one if initialization or execution fails
     */
    static int run(List<String> options, Palette palette, JLineBackend backend, boolean automated, Path directory) {
        FileHandler handler;
        try {
            Files.createDirectories(directory);
            String pattern = directory.toAbsolutePath().toString().replace("%", "%%") + "/savrita-%u-%g.log";
            handler = new FileHandler(pattern, 1_048_576, 3, true);
            handler.setFormatter(new SimpleFormatter());
        } catch (IOException | RuntimeException failure) {
            System.err.println("Cannot initialize Savrita logging in " + directory);
            failure.printStackTrace(System.err);
            return 1;
        }
        Level previousLevel = LOG.getLevel();
        boolean previousParent = LOG.getUseParentHandlers();
        LOG.setUseParentHandlers(false);
        LOG.setLevel(Level.FINE);
        // The session may already have reported this same throwable after cleanup.
        java.util.concurrent.atomic.AtomicReference<Throwable> reported = new java.util.concurrent.atomic.AtomicReference<>();
        handler.setFilter(record -> {
            if (record.getThrown() != null) {
                reported.set(record.getThrown());
            }
            return true;
        });
        LOG.addHandler(handler);
        String stage = "initialize application";
        try {
            LOG.info(automated ? "Starting automation" : "Starting interactive application");
            if (options.contains("--form")) {
                Form form = new Form("Name", "Greet", name -> "Hello, " + name);
                stage = "open terminal and run form";
                Session.run(backend.open(), form);
            } else {
                try (Loopback loopback = options.contains("--http") ? new Loopback() : null;
                     Resources resources = new Resources("fixture")) {
                    boolean modern = !options.contains("--legacy");
                    Workbench workbench = new Workbench(resources, loopback, palette == Palette.MONO, modern);
                    Path documents = modern ? Documents.fixture() : null;
                    try (Root root = workbench.root()) {
                        if (modern) {
                            workbench.documentDirectory(documents);
                        }
                        Workbench.CATALOGUE.entries().stream().filter(entry -> options.contains(option(entry)))
                                .findFirst().ifPresent(workbench::applyTheme);
                        if (automated) {
                            stage = "run automation";
                            Automation.Capture policy = options.contains("--capture=external") ? Automation.Capture.EXTERNAL
                                    : options.contains("--capture=disabled") ? Automation.Capture.DISABLED
                                    : Automation.Capture.INTERNAL;
                            Scenario.run(root, resources, palette, options.contains("--ascii"), policy);
                        } else {
                            stage = "open terminal and run workbench";
                            Session.run(backend.open(screen -> configureHostClipboard(options, workbench, screen)),
                                    resources, root);
                        }
                    } finally {
                        Documents.clean(documents);
                    }
                }
            }
            LOG.info("Application stopped normally");
            return 0;
        } catch (IOException | RuntimeException | Error failure) {
            if (reported.get() != failure) {
                LOG.log(Level.SEVERE, "Application failed during " + stage, failure);
            }
            StackTraceElement[] frames = failure.getStackTrace();
            String location = frames.length == 0 ? "" : " at " + frames[0];
            System.err.println("Savrita failed during " + stage + " (" + failure.getClass().getName()
                    + location + "). Diagnostics in " + directory);
            return 1;
        } finally {
            LOG.removeHandler(handler);
            handler.close();
            LOG.setLevel(previousLevel);
            LOG.setUseParentHandlers(previousParent);
        }
    }

    private static void configureHostClipboard(List<String> options, Workbench workbench, Screen.Timed screen) {
        String selection = options.stream().filter(option -> option.startsWith(HOST))
                .findFirst().orElse(HOST + "disabled").substring(HOST.length());
        HostClipboards.Mode mode = HostClipboards.Mode.valueOf(selection.toUpperCase(java.util.Locale.ROOT));
        if (mode != HostClipboards.Mode.DISABLED) {
            HostClipboard.Provider provider = HostClipboards.provider(mode, mode == HostClipboards.Mode.OSC52, screen);
            workbench.hostClipboard(provider, options.contains("--host-shortcut=ctrl-alt-y")
                    ? Screen.Key.HOST_COPY_ALT : Screen.Key.HOST_COPY);
        }
    }
}
