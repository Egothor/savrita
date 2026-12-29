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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;

/**
 * Composes one owner-thread root with an optional application menu or desktop.
 * Configure before running a single session. Commands perform actions, while
 * observers on the root and its controls report the resulting changes.
 */
public final class Application implements AutoCloseable {
    private final Map<String, Consumer<Application>> handlers = new HashMap<>();
    private final Command exitCommand = new Command("exit", "Exit", this::canExit, this::exit);
    private Consumer<ExitRequest> exitHandler = ExitRequest::complete;
    private ExitRequest pending;
    private Root root;
    private String themeId = "modernDark";
    private String themeName = "Modern Dark";
    private Theme selectedTheme;
    private ThemeCatalogue catalogue;
    private final Map<String, GlyphSet> glyphs = new java.util.LinkedHashMap<>();

    private Application() {}

    private void install(Node content, String focus) {
        selectedTheme = Theme.modernDark();
        root = new Root(content, focus, 1, 1, selectedTheme);
        root.glyphs(GlyphSet.MODERN);
        root.quitPolicy(this::exit);
    }

    /**
     * Installs caller content directly in a root with modern defaults.
     * The owner supplies every drawing surface, shortcut and command.
     * The session retains its normal input and cleanup responsibilities.
     *
     * @param content application content
     * @param focus fallback focus ID
     * @return application without a shell
     */
    public static Application canvas(Node content, String focus) {
        Application app = new Application();
        app.install(content, focus);
        return app;
    }

    /**
     * Adds an application menu above the supplied content. Escape opens the
     * menu when the focused view does not handle it.
     *
     * @param content application content with IDs distinct from application and menu
     * @param focus fallback focus ID
     * @param groups application command groups
     * @return event-driven application
     */
    public static Application events(Node content, String focus, List<Controls.Group> groups) {
        Node menu = Node.leaf("menu", Controls.menu("Menu", groups)).size(1, 1, 0);
        Application app = canvas(Node.rows("application", menu, content), focus);
        app.root.bind(Screen.Key.ESCAPE, new Command("menu", "Menu", () -> !app.root.activeScope().modal(),
                () -> app.root.openMenu("menu")));
        return app;
    }

    /**
     * Adds the same system commands as the desktop to an event-driven application.
     * The content remains the application's own tree. The shell supplies only
     * the two menu headings, Alt+Y, F2 and the ordinary session lifecycle.
     * Use an application class for About metadata. Menu IDs must be distinct
     * from the application, bar, system and menu nodes.
     *
     * @param content application tree
     * @param focus fallback focus ID
     * @param groups application menu groups
     * @param anchor class belonging to the application
     * @param catalogue available themes
     * @return application with an optional system heading
     */
    public static Application events(Node content, String focus, List<Controls.Group> groups,
                                     Class<?> anchor, ThemeCatalogue catalogue) {
        Application app = new Application();
        Identity identity = identity(anchor);
        Node bar = app.menuBar(identity.name(), identity.details(), groups, catalogue);
        app.install(Node.rows("application", bar, content), focus);
        app.bindSystem();
        return app;
    }

    /**
     * Creates a blank host for a sequence started with {@link #ask}.
     * Each result callback can open another modal on the same root.
     * The caller starts the workflow before running the session.
     *
     * @return application with no persistent chrome
     */
    public static Application dialogs() {
        return canvas(Node.leaf("host", canvas -> {}), "host");
    }

    /**
     * Opens a confirmation without waiting. The callback runs on the owner
     * after removal, before queued observers. It may open the next dialog.
     * Session teardown alone does not deliver a decision.
     *
     * @param question public prompt
     * @param callback receives confirmation, cancellation or dismissal once
     * @return modal window
     */
    public Root.Window ask(String question, Consumer<Observation.DialogResult> callback) {
        return root.confirmResult(new Rect(3, 2, 44, 6), question, callback);
    }

    /**
     * Opens one ordinary text-entry dialog on the owner thread. Enter accepts
     * the field. The callback runs after removal and may start another step.
     * Cancellation or dismissal returns an empty Optional. A confirmed empty
     * string is a present value. This operation is for public text only.
     *
     * @param label prompt for a single-line field
     * @param callback receives the result once, except on session teardown
     * @return the modal window
     * @throws IllegalArgumentException for an invalid caption
     * @throws NullPointerException for a null argument
     */
    public Root.Window prompt(String label, Consumer<java.util.Optional<String>> callback) {
        Objects.requireNonNull(callback);
        var field = Controls.input(label);
        return root.promptResult(new Rect(3, 2, 44, 7), field, "prompt", "Input", result ->
                callback.accept(result == Observation.DialogResult.CONFIRMED
                        ? java.util.Optional.of(field.value()) : java.util.Optional.empty()));
    }

    /**
     * Uses development metadata and the built-in catalogue.
     * The desktop starts with a dotted workspace and a menu for creating
     * an editable window. About and Exit use the default system handlers.
     *
     * @return desktop with New window and Exit actions
     */
    public static Application desktop() {
        return desktop("Application", "Development", List.of(), ThemeCatalogue.builtIns());
    }

    /**
     * Opens the default shell using the manifest of the application anchor.
     * Only the anchor's local JAR is inspected. Missing metadata, a directory
     * or an inaccessible archive uses development defaults. An explicit name
     * and description can instead be supplied to the four-argument factory.
     *
     * @param anchor application class, distinct from the Savrita library
     * @return desktop with application-specific About information
     * @throws NullPointerException for a null anchor
     */
    public static Application desktop(Class<?> anchor) {
        Identity identity = identity(anchor);
        return desktop(identity.name(), identity.details(), List.of(), ThemeCatalogue.builtIns());
    }

    private record Identity(String name, String details) {}

    private static Identity identity(Class<?> anchor) {
        Objects.requireNonNull(anchor);
        Identity fallback = new Identity("Application", "Development");
        try {
            var source = anchor.getProtectionDomain().getCodeSource();
            var library = Application.class.getProtectionDomain().getCodeSource();
            if (source == null || source.equals(library) || source.getLocation() == null
                    || !"file".equals(source.getLocation().getProtocol())) {
                return fallback;
            }
            var path = java.nio.file.Path.of(source.getLocation().toURI());
            if (!java.nio.file.Files.isRegularFile(path)) {
                return fallback;
            }
            try (var jar = new java.util.jar.JarFile(path.toFile())) {
                var manifest = jar.getManifest();
                if (manifest == null) {
                    return fallback;
                }
                var attributes = manifest.getMainAttributes();
                String title = metadata(attributes.getValue("Implementation-Title"), fallback.name());
                String version = metadata(attributes.getValue("Implementation-Version"), fallback.details());
                String vendor = metadata(attributes.getValue("Implementation-Vendor"), "");
                String details = vendor.isEmpty() ? version : version + " " + vendor;
                if (title.length() + details.length() > 116) {
                    return fallback;
                }
                return new Identity(title, details);
            }
        } catch (IOException | java.net.URISyntaxException | IllegalArgumentException | SecurityException unavailable) {
            return fallback;
        }
    }

    private static String metadata(String text, String fallback) {
        return text == null || text.isBlank() || text.chars().anyMatch(Character::isISOControl)
                ? fallback : text.strip();
    }

    /**
     * Composes a system heading, application menu, dotted workspace and status bar.
     *
     * @param name application name for About
     * @param version public application version or description
     * @param groups application commands, empty for New window and Exit
     * @param catalogue built-in and application theme choices
     * @return desktop with the existing window manager
     */
    public static Application desktop(String name, String version, List<Controls.Group> groups,
                                      ThemeCatalogue catalogue) {
        Application app = new Application();
        app.installDesktop(name, version, groups, catalogue);
        return app;
    }

    private void installDesktop(String name, String version, List<Controls.Group> groups,
                                ThemeCatalogue catalogue) {
        Node bar = menuBar(name, version, groups.isEmpty() ? defaults() : groups, catalogue);
        StatusBar status = new StatusBar(new StatusBar.Layout(
                List.of(new StatusBar.Text("theme", this::themeLabel)),
                List.of(new StatusBar.Action(FunctionKey.F2, exitCommand))));
        install(Node.rows("desktop", bar, Node.leaf("workspace", Application::workspace),
                Node.leaf("status", status).size(1, 1, 0)), "workspace");
        root.zoomInsets(1, 0, 1, 0);
        bindSystem();
    }

    private Node menuBar(String name, String version, List<Controls.Group> groups, ThemeCatalogue choices) {
        catalogue = choices;
        SystemMenu system = new SystemMenu(this::root);
        List<Command> entries = List.of(handler(system.about(name, version, new Rect(3, 3, 44, 6))),
                heading("themes", "Themes"), heading("glyphs", "Glyphs"),
                handler(system.next()), handler(system.previous()), handler(system.maximize()),
                handler(system.restore()), handler(system.close(Root.Window::close)), exitCommand);
        Controls.Menu menu = system.menu(entries);
        List<Command> themes = catalogue.entries().stream().map(this::themeChoice).toList();
        glyphs.put("modern", GlyphSet.MODERN);
        glyphs.put("basic", GlyphSet.BASIC);
        glyphs.put("extended", GlyphSet.EXTENDED);
        glyphs.put("ascii", GlyphSet.ASCII);
        glyphs.put("legacy", GlyphSet.LEGACY);
        List<Command> symbols = List.of(glyphChoice("modern", "Modern"), glyphChoice("basic", "Basic"),
                glyphChoice("extended", "Extended"), glyphChoice("ascii", "ASCII"), glyphChoice("legacy", "Legacy"));
        menu.submenu("themes", List.of(new Controls.Group("Theme", themes)))
                .radioGroup(themes.stream().map(Command::id).toList(), this::themeSelection);
        menu.submenu("glyphs", List.of(new Controls.Group("Glyphs", symbols)))
                .radioGroup(symbols.stream().map(Command::id).toList(), this::glyphSelection);
        return Node.columns("bar", Node.leaf("system", menu).size(3, 3, 0),
                Node.leaf("menu", Controls.menu(name, groups))).size(1, 1, 0);
    }

    private void bindSystem() {
        root.mnemonic('y', heading("system", "System", () -> root.openSystemMenu("system")));
        // A modeless window without a contextual bar routes shortcuts through the root.
        root.mnemonic(FunctionKey.F2.mnemonic(), exitCommand);
        root.bind(Screen.Key.ESCAPE, heading("menu", "Menu", () -> root.openMenu("menu")));
    }

    private List<Controls.Group> defaults() {
        Command create = heading("new", "New window", () -> root.open(Node.leaf("text", Controls.input("Text")),
                "text", new Rect(4, 3, 38, 6), false).title("Text"));
        return List.of(new Controls.Group("Application", List.of(create, exitCommand)));
    }

    private static void workspace(View.Canvas canvas) {
        int width = canvas.box().width();
        String dots = ".   ".repeat(Math.min(1024, (width + 3) / 4));
        for (int row = 0; row < canvas.box().height(); row += 2) {
            for (int column = 0; column < width; column += 4096) {
                int cells = Math.min(4096, width - column);
                if (canvas.visible(row, column, cells)) {
                    canvas.strip(row, column, cells, "displayLabel", "disabled").text(0, dots);
                }
            }
        }
    }

    private Command heading(String id, String label) {
        return heading(id, label, () -> {});
    }

    private Command heading(String id, String label, Runnable action) {
        return new Command(id, label, () -> !root.activeScope().modal(), action);
    }

    private Command themeChoice(ThemeCatalogue.Entry entry) {
        return handler(heading("theme-" + entry.id(), entry.displayName(), () -> selectTheme(entry.id())));
    }

    private Command glyphChoice(String id, String label) {
        return handler(heading("glyph-" + id, label, () -> root.glyphs(glyphs.get(id))));
    }

    /**
     * Applies a catalogue theme on the owner thread without changing glyphs.
     * A replacement system handler can call this method to select a different
     * entry while retaining accurate status and menu marks.
     *
     * @param id stable catalogue identifier
     * @throws IllegalStateException if the application has no system heading
     * @throws IllegalArgumentException for an unknown theme
     */
    public void selectTheme(String id) {
        root.activeScope();
        if (catalogue == null) {
            throw new IllegalStateException("No system theme catalogue");
        }
        ThemeCatalogue.Entry entry = catalogue.entry(id);
        Theme next = entry.create();
        root.theme(next);
        selectedTheme = next;
        themeId = id;
        themeName = entry.displayName();
    }

    private String themeLabel() {
        if (root.theme() == selectedTheme) {
            return themeName;
        }
        String name = root.theme().name();
        return name.isEmpty() ? "Custom" : name;
    }

    private String themeSelection() {
        if (root.theme() == selectedTheme) {
            return "theme-" + themeId;
        }
        String name = root.theme().name();
        for (var entry : catalogue.entries()) {
            if (entry.displayName().equals(name)) {
                return "theme-" + entry.id();
            }
        }
        return null;
    }

    private String glyphSelection() {
        for (var entry : glyphs.entrySet()) {
            if (root.glyphs() == entry.getValue()) {
                return "glyph-" + entry.getKey();
            }
        }
        return null;
    }

    private Command handler(Command command) {
        handlers.put(command.id(), app -> command.action().run());
        return new Command(command.id(), command.label(), command::enabled, () -> handlers.get(command.id()).accept(this));
    }

    /**
     * Replaces one system action without changing its availability or routing.
     * IDs are about, nextWindow, previousWindow, maximize, restoreWindow,
     * closeWindow, theme- followed by the catalogue ID or glyph- followed by
     * modern, basic, extended, ascii or legacy. Use {@link #onExit} for Exit.
     *
     * @param id system command ID
     * @param action replacement on the owner thread
     * @throws IllegalArgumentException for an unknown action
     */
    public void onSystem(String id, Consumer<Application> action) {
        root.activeScope();
        if (handlers.replace(id, Objects.requireNonNull(action)) == null) {
            throw new IllegalArgumentException("Unknown system action: " + id);
        }
    }

    /**
     * Installs the policy for future exit attempts. The default completes immediately.
     * A policy may ask for confirmation, cancel the request or defer completion.
     * The callback must return promptly and must not wait on the owner thread.
     *
     * @param policy receives a single-use decision, which may be deferred
     */
    public void onExit(Consumer<ExitRequest> policy) {
        root.activeScope();
        exitHandler = Objects.requireNonNull(policy);
    }

    private boolean canExit() {
        return !root.activeScope().modal() && pending == null && !root.exitRequested();
    }

    /**
     * Requests graceful termination on the owner thread. A modal, an outstanding
     * decision or an earlier completion prevents a second policy invocation.
     * The default handler requests shutdown after the current turn.
     */
    public void exit() {
        if (canExit()) {
            pending = new ExitRequest();
            try {
                exitHandler.accept(pending);
            } catch (RuntimeException failure) {
                pending = null;
                throw failure;
            }
        }
    }

    /**
     * A single-use decision belonging to one exit attempt. Keep the handle
     * only while the policy is pending. A worker must post its completion
     * through Resources. Both methods reject stale attempts and require the
     * application's owner thread.
     */
    public final class ExitRequest {
        private ExitRequest() {}

        /**
         * Requests session shutdown for this outstanding attempt.
         * Call on the owner thread after closing any confirmation modal.
         * The decision remains pending if a modal blocks the request.
         *
         * @return true only on the first effective completion
         * @throws IllegalStateException for a closed root, wrong thread or active modal
         */
        public boolean complete() {
            root.activeScope();
            if (pending == this) {
                root.requestExit();
                pending = null;
                return true;
            }
            return false;
        }

        /**
         * Releases this attempt without terminating. A later exit request
         * can start a fresh policy decision. A stale decision cannot
         * cancel a newer request.
         *
         * @return true only for the current outstanding decision
         * @throws IllegalStateException for a closed root or wrong thread
         */
        public boolean cancel() {
            root.activeScope();
            if (pending != this) {
                return false;
            }
            pending = null;
            return true;
        }
    }

    /**
     * Exposes the existing root for window management and observation.
     * The application owns the root. Configure and use it on the owner
     * thread and release it through the application or its session.
     *
     * @return application root
     */
    public Root root() {
        return root;
    }

    /**
     * Transfers ownership to the ordinary session until shutdown.
     * Call once on the creating thread. The session closes the root and
     * terminal even if a command or transport fails. A user quit passes
     * through the installed exit policy. An actual end of input is final.
     *
     * @param screen terminal
     * @throws IOException on terminal failure
     */
    public void run(Screen screen) throws IOException {
        Session.run(screen, root);
    }

    /**
     * Runs the same session with bounded asynchronous resources.
     * The session owns the controller and closes it with the root and
     * terminal. Workers can post a deferred decision to the owner queue.
     * A rejected post must be handled by the application.
     *
     * @param screen timed terminal
     * @param resources application resources owned by the session
     * @throws IOException on terminal failure
     */
    public void run(Screen.Timed screen, Resources resources) throws IOException {
        Session.run(screen, resources, root);
    }

    /**
     * Closes the root on its owner thread and releases any pending exit request. This also covers setup
     * that ends before a session starts.
     */
    @Override public void close() {
        root.close();
        pending = null;
    }
}
