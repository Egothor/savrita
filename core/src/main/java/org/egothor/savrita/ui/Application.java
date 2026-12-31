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
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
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
    private static final Set<String> SYSTEM_IDS = Set.of("about", "nextWindow", "previousWindow", "maximize",
            "restoreWindow", "closeWindow", "themes", "glyphs", "workspace", "menu", "system", "new", "exit", "theme");
    private final Map<String, Consumer<Application>> handlers = new HashMap<>();
    private final Command exitCommand;
    private final Messages messages;
    private Consumer<ExitRequest> exitHandler = ExitRequest::complete;
    private ExitRequest pending;
    private Root root;
    private String themeId = "modernDark";
    private String themeName;
    private Theme selectedTheme;
    private ThemeCatalogue catalogue;
    private final Map<String, GlyphSet> glyphs = new java.util.LinkedHashMap<>();

    private Workspace workspace;
    private Delivery.Signal<WorkspaceChange> workspaceChanges;

    private ActionSet actions;
    private StatusBar.Layout normalStatus;
    private Controls.Menu menu;
    private StatusBar status;

    private Application(ActionSet actions) {
        this.actions = Objects.requireNonNull(actions);
        actions.validateApplication(false);
        messages = actions.messages();
        exitCommand = new Command("exit", messages.text("system.exit"), this::canExit, this::exit);
        themeName = messages.text("system.modernDark");
    }

    /**
     * Identifies commands and status items reserved by the standard system shell.
     *
     * @param id candidate application command ID
     * @return whether the shell reserves the ID
     * @throws NullPointerException for a null ID
     */
    public static boolean reservedId(String id) {
        return SYSTEM_IDS.contains(id) || id.startsWith("theme-") || id.startsWith("glyph-")
                || id.startsWith("workspace-") || id.startsWith("clipboard.");
    }

    /**
     * Returns the same commands used by the application's presentations.
     *
     * @return the current action set, initially the supplied set, or an empty set
     *         for direct factories without one
     */
    public ActionSet actions() {
        return actions;
    }

    /**
     * Reads the current assignments on the root owner thread.
     *
     * @return an immutable snapshot, including unbound commands and configurable headings
     * @throws IllegalStateException for a closed root, a different thread or a startup change to F2
     * @throws IllegalArgumentException if the application exceeds the snapshot limits
     */
    public ActionSet.Bindings bindings() {
        root.activeScope();
        return actions.bindings();
    }

    /**
     * Reads the declared assignments before startup overrides, using this session's captions.
     *
     * @return immutable defaults suitable for resetting the application
     * @throws IllegalStateException for a closed root or a different thread
     * @throws IllegalArgumentException if the application exceeds the snapshot limits
     */
    public ActionSet.Bindings defaults() {
        root.activeScope();
        return actions.defaults();
    }

    /**
     * Atomically replaces application shortcuts and marked main group letters on the
     * root owner thread. Supply both complete maps. An equal snapshot has no effect.
     * The current action set changes, retaining commands, controls and registrations.
     * Status observations follow normal layout sampling. Window-local bindings keep priority.
     *
     * @param proposed complete assignments, or {@link #defaults()} to reset
     * @throws IllegalArgumentException for missing or unknown IDs, invalid letters,
     *         conflicts, reserved keys or removal of a status-only command's last shortcut
     * @throws IllegalStateException for a closed root, a different thread, a busy
     *         session, a changed shell or missing presentation for a configurable heading
     * @throws NullPointerException for a null snapshot
     */
    public void rebind(ActionSet.Bindings proposed) {
        if (bindings().equals(Objects.requireNonNull(proposed))) {
            return;
        }
        root.checkBindings(menu, status);
        ActionSet next = actions.resolve(proposed);
        if (status != null && !status.uses(normalStatus)
                || menu == null && !proposed.headings().isEmpty()
                || menu != null && status == null && !next.statusItems().isEmpty()) {
            throw new IllegalStateException("Bindings require the original application menu and status line");
        }
        Map<Character, Controls.Menu.Heading> headings = next.headings();
        StatusBar.Layout line = null;
        if (status != null) {
            List<StatusBar.Item> right = new ArrayList<>(next.statusItems());
            if (normalStatus.right().contains(new StatusBar.Action(FunctionKey.F2, exitCommand))) {
                right.add(new StatusBar.Action(FunctionKey.F2, exitCommand));
            }
            line = new StatusBar.Layout(normalStatus.left(), right);
        }
        root.rebind(next, menu, headings);
        if (status != null) {
            normalStatus = line;
            status.rebind(line);
        }
        actions = next;
    }

    /**
     * Returns the application heading's menu for customization or observation.
     *
     * @return the installed application menu
     * @throws IllegalStateException if the shell was created without a menu
     */
    public Controls.Menu menu() {
        if (menu == null) {
            throw new IllegalStateException("No application menu");
        }
        return menu;
    }

    /**
     * Returns the status line supplied by the shell.
     *
     * @return the installed status bar
     * @throws IllegalStateException if the shell was created without a status line
     */
    public StatusBar statusBar() {
        if (status == null) {
            throw new IllegalStateException("No application status bar");
        }
        return status;
    }

    private void install(Node content, String focus) {
        selectedTheme = Theme.modernDark();
        root = new Root(content, focus, 1, 1, selectedTheme);
        root.glyphs(GlyphSet.MODERN);
        root.applicationActions(actions);
        root.quitPolicy(this::exit);
        actions.shortcuts().bind(root);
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
        return canvas(content, focus, ActionSet.empty());
    }

    /**
     * Installs content and its shared shortcuts without adding chrome.
     * The caller may use the same commands for custom menus and controls.
     *
     * @param content application content
     * @param focus fallback focus ID
     * @param actions commands and shortcut assignments for the root
     * @return application without a shell
     * @throws IllegalArgumentException for window-only actions or reserved command IDs
     * @throws NullPointerException for null actions
     */
    public static Application canvas(Node content, String focus, ActionSet actions) {
        Application app = new Application(actions);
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
        Application app = new Application(ActionSet.empty());
        app.menu = Controls.literalMenu(app.messages.text("system.menuTitle"), groups);
        return app.installEvents(content, focus, List.of());
    }

    /**
     * Adds an application menu and, when requested, a status line to supplied content.
     * The shell installs the action set's shortcuts and reserves Escape for the menu.
     *
     * @param content application tree with distinct IDs and no additional status bar
     * @param focus fallback focus ID
     * @param actions shared commands with at least one menu group
     * @param text status text items in left-to-right order, empty for no text
     * @return application with an application menu
     * @throws IllegalArgumentException for invalid menu or status placements
     */
    public static Application events(Node content, String focus, ActionSet actions, List<StatusBar.Text> text) {
        Application app = new Application(actions);
        app.menu = actions.menu(app.messages.text("system.menuTitle"));
        return app.installEvents(content, focus, text);
    }

    private Application installEvents(Node content, String focus, List<StatusBar.Text> text) {
        Node heading = Node.leaf("menu", menu).size(1, 1, 0);
        Node tree = text.isEmpty() && actions.statusItems().isEmpty()
                ? Node.rows("application", heading, content)
                : Node.rows("application", heading, content, statusLine(text, false));
        install(tree, focus);
        root.bind(Screen.Key.ESCAPE, new Command("menu", messages.text("system.menuTitle"), () -> root.activeWindow().isEmpty(),
                () -> root.openMenu("menu")));
        return this;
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
        Application app = new Application(ActionSet.empty());
        Identity identity = identity(anchor);
        app.menu = Controls.literalMenu(identity.name(), groups);
        return app.installSystemEvents(content, focus, identity.name(), identity.details(), catalogue, List.of());
    }

    /**
     * Adds both menu headings and optional status items to an event-driven application.
     * When a status line is requested it includes the theme and policy-controlled Exit.
     *
     * @param content application tree with distinct IDs and no additional status bar
     * @param focus fallback focus ID
     * @param name application name for About and the menu heading
     * @param version public application description
     * @param actions shared commands with at least one menu group
     * @param catalogue available themes
     * @param text extra status text in left-to-right order
     * @return application with system commands
     * @throws IllegalArgumentException for conflicting system keys, invalid menu or status placements
     */
    public static Application events(Node content, String focus, String name, String version,
                                     ActionSet actions, ThemeCatalogue catalogue, List<StatusBar.Text> text) {
        Application app = new Application(actions);
        app.menu = actions.menu(name);
        return app.installSystemEvents(content, focus, name, version, catalogue, text);
    }

    private Application installSystemEvents(Node content, String focus, String name, String version,
                                            ThemeCatalogue catalogue, List<StatusBar.Text> text) {
        Node bar = menuBar(name, version, catalogue);
        Node tree = text.isEmpty() && actions.statusItems().isEmpty()
                ? Node.rows("application", bar, content)
                : Node.rows("application", bar, content, statusLine(text, true));
        install(tree, focus);
        bindSystem();
        return this;
    }

    /**
     * Creates a blank host for a sequence started with {@link #ask}.
     * Each result callback can open another modal on the same root.
     * The caller starts the workflow before running the session.
     *
     * @return application with no persistent chrome
     */
    public static Application dialogs() {
        return dialogs(ActionSet.empty());
    }

    /**
     * Creates a dialog host with application commands and no persistent chrome.
     * A modal dialog retains priority over root shortcuts.
     *
     * @param actions commands for the host and caller-supplied dialogs
     * @return application ready for a dialog sequence
     * @throws IllegalArgumentException for window-only actions or reserved command IDs
     * @throws NullPointerException for null actions
     */
    public static Application dialogs(ActionSet actions) {
        return canvas(Node.leaf("host", canvas -> {}), "host", actions);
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
        Controls.Field field = Controls.input(label);
        return root.promptResult(new Rect(3, 2, 44, 7), field, "prompt", messages.text("system.input"), result ->
                callback.accept(result == Observation.DialogResult.CONFIRMED
                        ? java.util.Optional.of(field.value()) : java.util.Optional.empty()));
    }

    /**
     * Uses development metadata and the built-in catalogue.
     * The desktop starts with a textured workspace and a menu for creating
     * an editable window. About and Exit use the default system handlers.
     *
     * @return desktop with New window and Exit actions
     */
    public static Application desktop() {
        return desktop(UiOptions.DEFAULT.messages().text("system.application"),
                UiOptions.DEFAULT.messages().text("system.development"), List.of(), ThemeCatalogue.builtIns());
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
        Identity fallback = new Identity(UiOptions.DEFAULT.messages().text("system.application"),
                UiOptions.DEFAULT.messages().text("system.development"));
        try {
            CodeSource source = anchor.getProtectionDomain().getCodeSource();
            CodeSource library = Application.class.getProtectionDomain().getCodeSource();
            if (source == null || source.equals(library) || source.getLocation() == null
                    || !"file".equals(source.getLocation().getProtocol())) {
                return fallback;
            }
            Path path = Path.of(source.getLocation().toURI());
            if (!java.nio.file.Files.isRegularFile(path)) {
                return fallback;
            }
            try (JarFile jar = new JarFile(path.toFile())) {
                Manifest manifest = jar.getManifest();
                if (manifest == null) {
                    return fallback;
                }
                Attributes attributes = manifest.getMainAttributes();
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
     * Composes a system heading, application menu, textured workspace and status bar.
     *
     * @param name application name for About
     * @param version public application version or description
     * @param groups application commands, empty for New window and Exit
     * @param catalogue built-in and application theme choices
     * @return desktop with the existing window manager
     */
    public static Application desktop(String name, String version, List<Controls.Group> groups,
                                      ThemeCatalogue catalogue) {
        Application app = new Application(ActionSet.empty());
        app.menu = Controls.literalMenu(name, groups.isEmpty() ? app.defaultGroups() : groups);
        return app.installDesktop(name, version, catalogue, List.of());
    }

    /**
     * Installs a standard desktop with shared application commands and status items.
     * The status line starts with the theme, followed by supplied text. Its right side
     * contains ordered status shortcuts followed by the built-in F2 Exit command.
     *
     * @param name application name for About and the menu heading
     * @param version public application version or description
     * @param actions shared commands, using the default menu when no groups are declared
     * @param catalogue built-in and application theme choices
     * @param text additional status text items
     * @return desktop with its standard workspace, menu and status bar
     * @throws IllegalArgumentException for conflicting system keys, invalid menu or status placements
     */
    public static Application desktop(String name, String version, ActionSet actions,
                                      ThemeCatalogue catalogue, List<StatusBar.Text> text) {
        Application app = new Application(actions);
        app.menu = actions.hasMenus() ? actions.menu(name) : Controls.literalMenu(name, app.defaultGroups());
        return app.installDesktop(name, version, catalogue, text);
    }

    private Application installDesktop(String name, String version, ThemeCatalogue catalogue,
                                       List<StatusBar.Text> text) {
        workspace = Workspace.LIGHT;
        Node bar = menuBar(name, version, catalogue);
        install(Node.rows("desktop", bar, Node.leaf("workspace", canvas -> canvas.workspace(workspace.role)),
                statusLine(text, true)), "workspace");
        root.zoomInsets(1, 0, 1, 0);
        bindSystem();
        return this;
    }

    private Node statusLine(List<StatusBar.Text> text, boolean system) {
        List<StatusBar.Item> left = new ArrayList<>();
        List<StatusBar.Item> right = new ArrayList<>(actions.statusItems());
        if (system) {
            left.add(new StatusBar.Text("theme", this::themeLabel));
            right.add(new StatusBar.Action(FunctionKey.F2, exitCommand));
        }
        left.addAll(text);
        normalStatus = new StatusBar.Layout(left, right);
        status = new StatusBar(normalStatus);
        return Node.leaf("status", status).size(1, 1, 0);
    }

    private Node menuBar(String name, String version, ThemeCatalogue choices) {
        actions.validateApplication(true);
        catalogue = choices;
        SystemMenu system = new SystemMenu(this::root, messages);
        List<Command> entries = new ArrayList<>(List.of(handler(system.about(name, version, new Rect(3, 3, 44, 6))),
                heading("themes", messages.text("system.themes")), heading("glyphs", messages.text("system.glyphs")),
                handler(system.next()), handler(system.previous()), handler(system.maximize()),
                handler(system.restore()), handler(system.close(Root.Window::close)), exitCommand));
        if (workspace != null) {
            entries.add(3, heading("workspace", messages.text("system.workspace")));
        }
        Controls.Menu menu = system.menu(entries);
        List<Command> themes = catalogue.entries().stream().map(this::themeChoice).toList();
        glyphs.put("modern", GlyphSet.MODERN);
        glyphs.put("basic", GlyphSet.BASIC);
        glyphs.put("extended", GlyphSet.EXTENDED);
        glyphs.put("ascii", GlyphSet.ASCII);
        glyphs.put("legacy", GlyphSet.LEGACY);
        List<Command> symbols = List.of(glyphChoice("modern", messages.text("system.modern")), glyphChoice("basic", messages.text("system.basic")),
                glyphChoice("extended", messages.text("system.extended")), glyphChoice("ascii", messages.text("system.ascii")), glyphChoice("legacy", messages.text("system.legacy")));
        menu.submenu("themes", List.of(new Controls.Group(messages.text("system.theme"), themes)))
                .radioGroup(themes.stream().map(Command::id).toList(), this::themeSelection);
        menu.submenu("glyphs", List.of(new Controls.Group(messages.text("system.glyphs"), symbols)))
                .radioGroup(symbols.stream().map(Command::id).toList(), this::glyphSelection);
        if (workspace != null) {
            List<Command> patterns = java.util.Arrays.stream(Workspace.values())
                    .map(choice -> handler(heading(choice.id, messages.text("system." + choice.id.substring(10)), () -> workspace(choice)))).toList();
            menu.submenu("workspace", List.of(new Controls.Group(messages.text("system.workspace"), patterns)))
                    .radioGroup(patterns.stream().map(Command::id).toList(), () -> workspace.id);
        }
        return Node.columns("bar", Node.leaf("system", menu).size(3, 3, 0),
                Node.leaf("menu", this.menu)).size(1, 1, 0);
    }

    private void bindSystem() {
        root.mnemonic('y', heading("system", messages.text("system.menu"), () -> root.openSystemMenu("system")));
        // A modeless window without a contextual bar routes shortcuts through the root.
        root.mnemonic(FunctionKey.F2.mnemonic(), exitCommand);
        root.bind(Screen.Key.ESCAPE, new Command("menu", messages.text("system.menuTitle"),
                () -> root.activeWindow().isEmpty(), () -> root.openMenu("menu")));
    }

    private List<Controls.Group> defaultGroups() {
        Command create = heading("new", messages.text("system.new"), () -> root.open(Node.leaf("text", Controls.input(messages.text("system.text"))),
                "text", new Rect(4, 3, 38, 6), false).title(messages.text("system.text")));
        return List.of(new Controls.Group(messages.text("system.application"), List.of(create, exitCommand)));
    }

    /**
     * Desktop background preference. Restricted profiles display a solid fill
     * while retaining the selected pattern.
     */
    public enum Workspace {
        /**
         * Plain background.
         */
        SOLID("solid", null),
        /**
         * Fine shading, the initial desktop choice.
         */
        LIGHT("light", GlyphSet.Role.WORKSPACE_LIGHT),
        /**
         * Intermediate shading.
         */
        MEDIUM("medium", GlyphSet.Role.WORKSPACE_MEDIUM),
        /**
         * Dense shading.
         */
        DARK("dark", GlyphSet.Role.WORKSPACE_DARK);

        private final String id;
        private final GlyphSet.Role role;

        Workspace(String id, GlyphSet.Role role) {
            this.id = "workspace-" + id;
            this.role = role;
        }
    }

    /**
     * A change of preference, independent of the effective terminal fallback.
     *
     * @param previous former selection
     * @param current new selection
     * @param cause origin of the change
     */
    public record WorkspaceChange(Workspace previous, Workspace current, Observation.Cause cause) {}

    /**
     * Reads the selected desktop pattern on the owner thread.
     *
     * @return preference even when the profile displays a solid background
     * @throws IllegalStateException for a closed application, wrong thread or non-desktop shell
     */
    public Workspace workspace() {
        root.activeScope();
        if (workspace == null) {
            throw new IllegalStateException("No desktop workspace");
        }
        return workspace;
    }

    /**
     * Changes the desktop preference on the owner thread. A different choice
     * invalidates the workspace and reports one transition. Repeating the
     * current choice has no effect.
     *
     * @param choice desired pattern
     * @throws IllegalStateException for a closed application, wrong thread or non-desktop shell
     * @throws NullPointerException for a null choice
     */
    public void workspace(Workspace choice) {
        Workspace previous = workspace();
        if (previous != Objects.requireNonNull(choice)) {
            root.invalidateWorkspace();
            workspace = choice;
            if (workspaceChanges != null) {
                workspaceChanges.emit(new WorkspaceChange(previous, choice, root.delivery().cause()));
            }
        }
    }

    /**
     * Observes desktop preference changes on the owner thread without replay.
     * Profile and theme changes alone do not trigger this channel.
     *
     * @param listener callback registered once
     * @return handle to close on the owner thread before application disposal
     * @throws IllegalStateException for a closed application, wrong thread or non-desktop shell
     * @throws NullPointerException for a null listener
     */
    public Observation.Subscription observeWorkspace(Consumer<WorkspaceChange> listener) {
        workspace();
        if (workspaceChanges == null) {
            workspaceChanges = new Delivery.Signal<>(root.delivery());
        }
        return workspaceChanges.subscribe(listener);
    }

    private Command heading(String id, String label) {
        return heading(id, label, () -> {});
    }

    private Command heading(String id, String label, Runnable action) {
        return new Command(id, label, () -> !root.activeScope().modal(), action);
    }

    private Command themeChoice(ThemeCatalogue.Entry entry) {
        return handler(heading("theme-" + entry.id(), themeCaption(entry), () -> selectTheme(entry.id())));
    }

    private String themeCaption(ThemeCatalogue.Entry entry) {
        return switch (entry.id()) {
            case "modernDark", "modernLight" -> messages.text("system." + entry.id());
            default -> entry.displayName();
        };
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
        themeName = themeCaption(entry);
    }

    String preferenceTheme() {
        if (root.theme() != selectedTheme) {
            throw new IllegalStateException("Unregistered theme");
        }
        return themeId;
    }

    String preferenceGlyph() {
        String selection = glyphSelection();
        if (selection == null) {
            throw new IllegalStateException("Unregistered glyphs");
        }
        return selection.substring("glyph-".length());
    }

    // Prepare all fallible choices before committing the guarded binding transaction.
    // Workspace notification comes last, after the preference snapshot is installed.
    void adopt(Preferences.Snapshot value, ActionSet.Bindings bindings, Runnable installed) {
        root.checkBindings(menu, status);
        workspace();
        ThemeCatalogue.Entry entry = catalogue.entry(value.theme());
        GlyphSet symbols = glyphs.get(value.glyph());
        Theme next = entry.id().equals(preferenceTheme()) ? selectedTheme : entry.create();
        String caption = themeCaption(entry);
        rebind(bindings);
        if (next != selectedTheme) {
            root.theme(next);
            selectedTheme = next;
            themeId = entry.id();
            themeName = caption;
        }
        if (symbols != root.glyphs()) {
            root.glyphs(symbols);
        }
        installed.run();
        workspace(value.workspace());
    }

    private String themeLabel() {
        if (root.theme() == selectedTheme) {
            return themeName;
        }
        String name = root.theme().name();
        return name.isEmpty() ? messages.text("system.custom") : name;
    }

    private String themeSelection() {
        if (root.theme() == selectedTheme) {
            return "theme-" + themeId;
        }
        String name = root.theme().name();
        for (ThemeCatalogue.Entry entry : catalogue.entries()) {
            if (entry.displayName().equals(name)) {
                return "theme-" + entry.id();
            }
        }
        return null;
    }

    private String glyphSelection() {
        for (Map.Entry<String, GlyphSet> entry : glyphs.entrySet()) {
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
     * modern, basic, extended, ascii or legacy. Desktop choices use workspace-
     * followed by solid, light, medium or dark. Use {@link #onExit} for Exit.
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
