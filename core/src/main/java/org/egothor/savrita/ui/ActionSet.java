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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;

/**
 * Binds one owner's commands to a validated layout and a single shortcut map.
 * Each presentation references the original command. Construction never invokes
 * the command or evaluates its availability.
 */
public final class ActionSet {
    /**
     * Describes one command in the registry.
     *
     * @param command shared action
     * @param key keyboard gesture or NONE
     * @param cancel whether Escape invokes this command in an action window
     */
    public record Entry(Command command, FunctionKey key, boolean cancel) {
        /**
         * Requires a command and an explicit shortcut assignment.
         *
         * @throws NullPointerException for a null command or key
         */
        public Entry {
            Objects.requireNonNull(command);
            Objects.requireNonNull(key);
        }
    }

    /**
     * A group at a single menu level.
     *
     * @param id stable ID independent of the heading
     * @param label heading with an optional {@code ~} before the shortcut letter,
     *        or {@code ~~} for a literal tilde
     * @param order nonnegative sibling position
     * @param parent command opening the submenu, or an empty string at the root
     * @param context whether to include this root group in a window context menu
     * @param mnemonic lowercase ASCII Alt letter for a main group, or zero for no shortcut
     */
    public record Group(String id, String label, int order, String parent, boolean context, char mnemonic) {
        /**
         * Creates a group with an optional shortcut marked in the caption.
         *
         * @param id stable group ID
         * @param label caption with an optional {@code ~} marker
         * @param order nonnegative sibling position
         * @param parent parent command ID or empty at the root
         * @param context inclusion in a window context menu
         * @throws IllegalArgumentException for invalid group metadata
         * @throws NullPointerException for a null property
         */
        public Group(String id, String label, int order, String parent, boolean context) {
            this(id, label, order, parent, context, '\0');
        }

        /**
         * Validates captions, ordering, context membership and the optional main shortcut.
         *
         * @throws IllegalArgumentException for invalid captions, order or mnemonic,
         *         a contextual child group or a shortcut outside the main menu
         * @throws NullPointerException for a null property
         */
        public Group {
            Controls.caption(id);
            mnemonic = Controls.Menu.Caption.parse(Controls.caption(label), mnemonic).key();
            if (mnemonic != 0) {
                if (context || !parent.isEmpty()) {
                    throw new IllegalArgumentException("Expected a main menu group: " + id);
                }
            }
            if (order < 0 || context && !parent.isEmpty()) {
                throw new IllegalArgumentException("Invalid menu group: " + id);
            }
        }

        Controls.Menu.Caption caption() {
            return Controls.Menu.Caption.parse(label, mnemonic);
        }
    }

    /**
     * A presentation of a command at a specific position.
     *
     * @param command command ID
     * @param surface presentation surface
     * @param group group ID for a menu entry or an empty string otherwise
     * @param order nonnegative sibling position
     * @param separator whether a rule precedes this menu entry
     * @param primary whether this button is the window default
     */
    public record Placement(String command, Surface surface, String group, int order,
                            boolean separator, boolean primary) {
        /**
         * Selects an existing command presentation.
         */
        public enum Surface {
            /**
             * Entry in a menu group.
             */
            MENU,
            /**
             * Button in the action bar.
             */
            BUTTON,
            /**
             * Shortcut in the status bar.
             */
            STATUS
        }

        /**
         * Checks the properties applicable to the selected surface.
         *
         * @throws IllegalArgumentException for invalid IDs, order or presentation properties
         * @throws NullPointerException for a null property
         */
        public Placement {
            Controls.caption(command);
            Objects.requireNonNull(surface);
            if (order < 0 || (surface == Surface.MENU ? group.isBlank() : !group.isEmpty() || separator)
                    || primary && surface != Surface.BUTTON) {
                throw new IllegalArgumentException("Invalid placement: " + command);
            }
        }
    }

    /**
     * Validates the ordered menu hierarchy, buttons and status items independently
     * of the command callbacks. The processor checks the same structure at compilation.
     */
    public static final class Layout {
        private final Map<String, List<Group>> levels = new LinkedHashMap<>();
        private final Map<String, List<Placement>> menus = new LinkedHashMap<>();
        private final List<Placement> buttons = new ArrayList<>();
        private final List<Placement> status = new ArrayList<>();

        /**
         * Resolves the group tree and orders each set of siblings.
         *
         * @param groups menu groups at all levels
         * @param placements command references across all surfaces
         * @throws IllegalArgumentException for ambiguous positions, missing groups or parents,
         *         duplicate items or shortcuts, cycles, invalid separators or exceeded menu limits
         * @throws NullPointerException for null lists or entries
         */
        public Layout(List<Group> groups, List<Placement> placements) {
            Set<Character> headings = new HashSet<>();
            for (Group group : groups.stream().sorted(Comparator.comparingInt(Group::order)).toList()) {
                if (group.mnemonic() != 0 && !headings.add(group.mnemonic())) {
                    throw new IllegalArgumentException("Duplicate heading mnemonic: " + group.mnemonic());
                }
                List<Group> siblings = levels.computeIfAbsent(group.parent(), key -> new ArrayList<>());
                if (menus.putIfAbsent(group.id(), new ArrayList<>()) != null || siblings.size() == 16
                        || !siblings.isEmpty() && siblings.getLast().order() == group.order()) {
                    throw new IllegalArgumentException("Duplicate group, order or excessive groups: " + group.id());
                }
                siblings.add(group);
            }
            for (Placement item : placements.stream().sorted(Comparator.comparingInt(Placement::order)).toList()) {
                List<Placement> siblings = switch (item.surface()) {
                    case MENU -> menus.get(item.group());
                    case BUTTON -> buttons;
                    case STATUS -> status;
                };
                if (siblings == null) {
                    throw new IllegalArgumentException("Unknown menu group: " + item.group());
                }
                if (!siblings.isEmpty() && siblings.getLast().order() == item.order()
                        || siblings.stream().anyMatch(other -> other.command().equals(item.command()))) {
                    throw new IllegalArgumentException("Duplicate placement or order: " + item.command());
                }
                siblings.add(item);
            }
            if (buttons.size() > 64 || status.size() > 64 || buttons.stream().filter(Placement::primary).count() > 1) {
                throw new IllegalArgumentException("Duplicate default button or excessive bar items");
            }
            validateMenus();
        }

        private void validateMenus() {
            Map<String, String> parents = new LinkedHashMap<>();
            int total = 0;
            for (Map.Entry<String, List<Group>> level : levels.entrySet()) {
                Set<String> ids = new HashSet<>();
                for (Group group : level.getValue()) {
                    List<Placement> items = menus.get(group.id());
                    if (items.isEmpty()) {
                        throw new IllegalArgumentException("Empty menu group: " + group.id());
                    }
                    for (Placement item : items) {
                        if (item.separator() && ids.isEmpty() || !ids.add(item.command()) || ids.size() > 64) {
                            throw new IllegalArgumentException("Invalid separator or duplicate menu item: " + item.command());
                        }
                        if (levels.containsKey(item.command())
                                && parents.putIfAbsent(item.command(), level.getKey()) != null) {
                            throw new IllegalArgumentException("Ambiguous submenu parent: " + item.command());
                        }
                        total += item.separator() ? 2 : 1;
                    }
                }
            }
            if (total > 256) {
                throw new IllegalArgumentException("Too many menu items");
            }
            for (String parent : levels.keySet()) {
                String current = parent;
                Set<String> path = new HashSet<>();
                while (!current.isEmpty()) {
                    if (!path.add(current)) {
                        throw new IllegalArgumentException("Cyclic submenu: " + parent);
                    }
                    current = parents.get(current);
                    if (current == null) {
                        throw new IllegalArgumentException("Missing submenu parent: " + parent);
                    }
                    if (path.size() >= 4) {
                        throw new IllegalArgumentException("Excessive submenu depth: " + parent);
                    }
                }
            }
        }
    }

    private final Map<String, Command> commands = new LinkedHashMap<>();
    private final Map<FunctionKey, Command> keys = new EnumMap<>(FunctionKey.class);
    private final Layout layout;
    private final Messages messages;
    private final Shortcuts shortcuts;
    private final Map<String, FunctionKey> assignments;
    private final Map<String, Character> letters;
    private final ActionSet original;
    private final List<Command> buttons = new ArrayList<>();
    private final List<StatusBar.Action> status = new ArrayList<>();
    private Command primary;
    private Command cancel;

    /**
     * Creates an empty registry for a shell without application commands.
     *
     * @return an independent empty set
     */
    public static ActionSet empty() {
        return new ActionSet(List.of(), new Layout(List.of(), List.of()));
    }

    /**
     * Registers commands and shortcuts without predefined presentation surfaces.
     *
     * @param entries nonempty list of commands
     * @throws IllegalArgumentException for empty entries, duplicate IDs, keys or cancellation roles
     * @throws NullPointerException for a null list or entry
     */
    public ActionSet(List<Entry> entries) {
        this(entries, new Layout(List.of(), List.of()));
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Expected at least one command");
        }
    }

    /**
     * Resolves the layout against one owner's commands. A shortcut override of NONE
     * omits its status item. Menu entries and buttons remain available.
     *
     * @param entries commands and their resolved function keys
     * @param layout validated placement metadata
     * @throws IllegalArgumentException for unknown commands, duplicate IDs, conflicting,
     *         reserved keys or duplicate cancellation roles
     * @throws NullPointerException for null arguments or entries
     */
    public ActionSet(List<Entry> entries, Layout layout) {
        this(entries, layout, UiOptions.DEFAULT.messages());
    }

    /**
     * Resolves the shared actions with an explicit startup language.
     *
     * @param entries commands and keys
     * @param layout validated placements
     * @param messages framework bundle for the resulting shell
     * @throws IllegalArgumentException for invalid command or shortcut bindings
     * @throws NullPointerException for null arguments
     */
    public ActionSet(List<Entry> entries, Layout layout, Messages messages) {
        this(entries, layout, messages, null, null);
    }

    private ActionSet(List<Entry> entries, Layout layout, Messages messages, ActionSet original,
                      Map<String, Character> headings) {
        this.messages = Objects.requireNonNull(messages);
        this.layout = Objects.requireNonNull(layout);
        Map<String, FunctionKey> resolved = new LinkedHashMap<>();
        for (Entry entry : entries) {
            Command command = entry.command();
            if (commands.putIfAbsent(command.id(), command) != null
                    || entry.key() != FunctionKey.NONE && keys.putIfAbsent(entry.key(), command) != null) {
                throw new IllegalArgumentException("Duplicate action or shortcut " + entry.key() + ": " + command.id());
            }
            resolved.put(command.id(), entry.key());
            if (entry.cancel()) {
                if (cancel != null) {
                    throw new IllegalArgumentException("Duplicate cancel action");
                }
                cancel = command;
            }
        }
        shortcuts = new Shortcuts(keys, true);
        Map<String, Character> marked = new LinkedHashMap<>();
        for (Group group : roots(false)) {
            if (group.mnemonic() != 0) {
                marked.put(group.id(), headings == null ? group.mnemonic() : headings.get(group.id()));
            }
        }
        assignments = Map.copyOf(resolved);
        letters = Map.copyOf(marked);
        this.original = original == null ? this : original;
        layout.menus.values().forEach(items -> items.forEach(item -> command(item.command())));
        for (Placement item : layout.buttons) {
            Command command = command(item.command());
            buttons.add(command);
            if (item.primary()) {
                primary = command;
            }
        }
        for (Placement item : layout.status) {
            Command command = command(item.command());
            FunctionKey key = assignments.get(item.command());
            if (key != FunctionKey.NONE) {
                status.add(new StatusBar.Action(key, command));
            }
        }
    }

    /**
     * Resolves startup overrides atomically against this set. Only exact function
     * key names are accepted. Escape, cancel commands and F2 remain reserved.
     * Apply the result before constructing an application or opening a window.
     *
     * @param overrides stable command IDs mapped to function key names
     * @return a fresh set sharing the original commands and placement metadata
     * @throws IllegalArgumentException for unknown IDs, reserved keys or collisions
     * @throws NullPointerException for null mappings or entries
     */
    public ActionSet withShortcuts(Map<String, String> overrides) {
        Map<String, String> requested = Map.copyOf(overrides);
        for (String id : requested.keySet()) {
            Command action = command(id);
            if (action == cancel || "F2".equals(shortcuts.hint(action))) {
                throw new IllegalArgumentException("Reserved command: " + id);
            }
        }
        List<Entry> resolved = new ArrayList<>();
        for (Command action : commands.values()) {
            String name = requested.get(action.id());
            String current = shortcuts.hint(action);
            FunctionKey key = FunctionKey.valueOf(name == null ? Objects.requireNonNullElse(current, "NONE") : name);
            if (name != null && (key == FunctionKey.NONE || key == FunctionKey.F2)) {
                throw new IllegalArgumentException("Reserved shortcut: " + name);
            }
            resolved.add(new Entry(action, key, action == cancel));
        }
        return new ActionSet(resolved, layout, messages, original, letters);
    }

    /**
     * Applies typed startup overrides while preserving the original assignments for reset.
     * Captions and messages must already have been resolved when constructing this set.
     *
     * @param options startup settings, including NONE for an unbound command
     * @return a set sharing the commands and placements, or this set for empty overrides
     * @throws IllegalArgumentException for unknown IDs, duplicate keys or reserved shortcuts
     * @throws NullPointerException for null options
     */
    public ActionSet withOverrides(UiOptions options) {
        if (options.shortcuts().isEmpty()) {
            return this;
        }
        options.shortcuts().keySet().forEach(this::command);
        List<Entry> resolved = new ArrayList<>();
        for (Command action : commands.values()) {
            FunctionKey key = options.shortcut(action.id(), assignments.get(action.id()));
            resolved.add(new Entry(action, key, action == cancel));
        }
        return new ActionSet(resolved, layout, messages, original, letters);
    }

    /**
     * Complete immutable application assignments. The two ID spaces are independent.
     * Validation against the installed scope occurs on application.
     *
     * @param commands every command ID, including unbound commands with {@link FunctionKey#NONE}
     * @param headings every explicitly marked main group ID, with a lowercase ASCII letter
     *        in the resolved caption or zero for no shortcut
     */
    public record Bindings(Map<String, FunctionKey> commands, Map<String, Character> headings) {
        /**
         * Copies both maps. IDs must be nonblank and at most 128 UTF-16 units.
         *
         * @throws IllegalArgumentException for invalid IDs, more than 128 commands or 16 headings
         * @throws NullPointerException for null maps, keys or values
         */
        public Bindings {
            if (commands.size() > 128 || headings.size() > 16) {
                throw new IllegalArgumentException("Expected at most 128 commands and 16 headings");
            }
            commands = Map.copyOf(commands);
            headings = Map.copyOf(headings);
            commands.keySet().forEach(Controls::caption);
            headings.keySet().forEach(Controls::caption);
        }
    }

    Bindings bindings() {
        if (keys.get(FunctionKey.F2) != original.keys.get(FunctionKey.F2)) {
            throw new IllegalStateException("Runtime bindings require a fixed F2 assignment");
        }
        return new Bindings(assignments, letters);
    }

    Bindings defaults() {
        return original.bindings();
    }

    ActionSet resolve(Bindings proposed) {
        requireIds("command", assignments, proposed.commands());
        requireIds("heading", letters, proposed.headings());
        List<Entry> entries = new ArrayList<>();
        for (Command command : commands.values()) {
            FunctionKey key = proposed.commands().get(command.id());
            if (key != assignments.get(command.id())
                    && (key == FunctionKey.F2 || assignments.get(command.id()) == FunctionKey.F2)) {
                throw new IllegalArgumentException("Reserved F2: " + command.id());
            }
            if (key == FunctionKey.NONE && status.stream().anyMatch(item -> item.command() == command)
                    && !hasOtherPlacement(command)) {
                throw new IllegalArgumentException("Cannot remove the last status shortcut: " + command.id());
            }
            entries.add(new Entry(command, key, false));
        }
        return new ActionSet(entries, layout, messages, original, proposed.headings());
    }

    private static void requireIds(String kind, Map<String, ?> current, Map<String, ?> proposed) {
        for (String id : proposed.keySet()) {
            if (!current.containsKey(id)) {
                throw new IllegalArgumentException("Unknown " + kind + ": " + id);
            }
        }
        for (String id : current.keySet()) {
            if (!proposed.containsKey(id)) {
                throw new IllegalArgumentException("Missing " + kind + ": " + id);
            }
        }
    }

    Messages messages() {
        return messages;
    }

    private boolean hasOtherPlacement(Command action) {
        return buttons.contains(action) || layout.menus.values().stream().anyMatch(items ->
                items.stream().anyMatch(item -> item.command().equals(action.id())));
    }

    List<Command> discoverable() {
        List<Command> result = new ArrayList<>();
        for (Command action : commands.values()) {
            String id = action.id();
            if (action != cancel && !layout.levels.containsKey(id)
                    && (hasOtherPlacement(action) || status.stream().anyMatch(item -> item.command() == action))) {
                if (result.size() == 128) {
                    throw new IllegalArgumentException("Palette limit is 128 commands");
                }
                result.add(action);
            }
        }
        return result;
    }

    /**
     * Opens an action window on the root owner thread. The window takes ownership
     * of the fresh tree and uses this registry for commands, shortcuts and buttons.
     * A window with buttons requires a vertical split for its content.
     *
     * @param root owner of the window stack
     * @param tree fresh detached content
     * @param spec resolved window settings
     * @return the attached window
     * @throws IllegalArgumentException for incompatible content or invalid window settings
     * @throws IllegalStateException for an unavailable owner or exhausted window budget
     */
    public Root.Window open(Root root, Node tree, WindowOptions spec) {
        if (!buttons.isEmpty()) {
            if (tree.kind != Node.Kind.SPLIT || tree.horizontal) {
                throw new IllegalArgumentException("Action bar requires a vertical split");
            }
            Node gap = Node.leaf(spec.bar() + "-gap", Controls.text(() -> "")).size(1, 1, 0);
            Node bar = Node.leaf(spec.bar(), Controls.bar(buttons, spec.barOrientation()));
            if (spec.barOrientation() == Controls.Orientation.VERTICAL) {
                int width = buttons.stream().mapToInt(command ->
                        Button.faceWidth(command, command == primary, Button.DEFAULT_SIDE_CELLS, false)).max().orElseThrow();
                Node form = Node.rows(spec.bar() + "-row", tree.children.toArray(Node[]::new));
                tree = Node.columns(tree.id, form, gap, bar.size(1, width + 2, 0)).style(tree.type, tree.cssClass);
            } else {
                tree.children.add(gap);
                tree.children.add(bar.size(1, 1, 0));
            }
        }
        tree.onInput(this::handle);
        Root.Window window = root.open(tree, spec.focus().isEmpty() ? null : spec.focus(),
                spec.bounds(), spec.modal());
        try {
            window.limits(spec.minWidth(), spec.minHeight(), spec.maxWidth(), spec.maxHeight())
                    .movable(spec.movable()).resizable(spec.resizable()).zoomable(spec.zoomable());
            window.commands(this);
            window.installStatusIfPresent(status);
            window.title(spec.title()).footer(spec.footer()).defaultButton(primary);
            if (!roots(true).isEmpty()) {
                root.context(tree.id, menu(spec.title(), true));
            }
            return window;
        } catch (RuntimeException | Error failure) {
            try {
                window.close();
            } catch (RuntimeException | Error cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /**
     * Resolves a command by ID.
     *
     * @param id local command ID
     * @return shared command
     * @throws IllegalArgumentException for an unknown ID
     */
    public Command command(String id) {
        Command result = commands.get(id);
        if (result == null) {
            throw new IllegalArgumentException("Unknown command: " + id);
        }
        return result;
    }

    /**
     * Returns the complete keyboard map for menu hints and root registration.
     *
     * @return shortcuts shared by all presentations
     */
    public Shortcuts shortcuts() {
        return shortcuts;
    }

    /**
     * Selects a menu group in declared order.
     *
     * @param id stable group ID
     * @return immutable commands or an empty list for an unknown group
     */
    public List<Command> group(String id) {
        return layout.menus.getOrDefault(id, List.of()).stream().map(item -> command(item.command())).toList();
    }

    /**
     * Supplies commands for an ordinary button or tool bar.
     *
     * @return immutable commands in presentation order
     */
    public List<Command> buttons() {
        return List.copyOf(buttons);
    }

    /**
     * Supplies bound status shortcuts for a standard or contextual status line.
     *
     * @return immutable items in presentation order
     */
    public List<StatusBar.Action> statusItems() {
        return List.copyOf(status);
    }

    /**
     * Builds a fresh menu hierarchy that shares the registry's commands.
     *
     * @param label menu heading
     * @return detached menu with nested groups, heading mnemonics, shortcuts and separators
     * @throws IllegalArgumentException if the heading is invalid or no groups are declared
     */
    public Controls.Menu menu(String label) {
        return menu(label, false);
    }

    private List<Group> roots(boolean context) {
        return layout.levels.getOrDefault("", List.of()).stream()
                .filter(group -> !context || group.context()).toList();
    }

    private Controls.Menu menu(String label, boolean context) {
        List<Group> groups = roots(context);
        Controls.Menu menu = Controls.literalMenu(label, menuGroups(groups));
        if (!context) {
            menu.installHeadings(headings());
        }
        configure(menu, groups);
        return menu;
    }

    Map<Character, Controls.Menu.Heading> headings() {
        Map<Character, Controls.Menu.Heading> result = new LinkedHashMap<>();
        for (Group group : roots(false)) {
            char letter = letters.getOrDefault(group.id(), '\0');
            if (letter != 0) {
                Controls.Menu.Caption caption = group.caption();
                if (letter != caption.key()) {
                    caption = Controls.Menu.Caption.parse(caption.text().replace("~", "~~"), letter);
                }
                Command first = command(layout.menus.get(group.id()).getFirst().command());
                if (result.putIfAbsent(letter, new Controls.Menu.Heading(first, caption.index())) != null) {
                    throw new IllegalArgumentException("Duplicate heading mnemonic: " + letter + " / " + group.id());
                }
            }
        }
        return result;
    }

    private List<Controls.Group> menuGroups(List<Group> groups) {
        return groups.stream().map(group -> new Controls.Group(group.caption().text(), group(group.id()))).toList();
    }

    private void configure(Controls.Menu menu, List<Group> groups) {
        menu.withShortcuts(shortcuts);
        for (Group group : groups) {
            for (Placement item : layout.menus.get(group.id())) {
                if (item.separator()) {
                    menu.separatorBefore(item.command());
                }
                if (cancel != null && cancel.id().equals(item.command()) && shortcuts.hint(cancel) == null) {
                    menu.shortcuts(Map.of(cancel.id(), "Esc")).withShortcuts(shortcuts);
                }
                List<Group> children = layout.levels.get(item.command());
                if (children != null) {
                    configure(menu.submenu(item.command(), menuGroups(children)), children);
                }
            }
        }
    }

    void validateApplication(boolean system) {
        if (cancel != null || !roots(true).isEmpty()) {
            throw new IllegalArgumentException("Window-only action roles are unavailable in an application");
        }
        if (commands.containsKey("exit") || commands.keySet().stream().anyMatch(id -> id.startsWith("clipboard."))
                || system && (keys.containsKey(FunctionKey.F2)
                || commands.keySet().stream().anyMatch(Application::reservedId))) {
            throw new IllegalArgumentException("Reserved system command ID or F2 shortcut");
        }
    }

    boolean hasMenus() {
        return !layout.levels.isEmpty();
    }

    /**
     * Creates a status view using only marked actions.
     *
     * @return contextual status view
     */
    public View statusBar() {
        Map<Command, String> labels = new LinkedHashMap<>();
        status.forEach(item -> labels.put(item.command(), item.key().name()));
        return labels.isEmpty() ? Controls.text(() -> "") : Controls.statusBar(labels);
    }

    /**
     * Dispatches a window-local mnemonic or the cancel command on Escape.
     * A matching gesture is consumed even if the command is disabled.
     *
     * @param input event received in the active window
     * @return whether the gesture belongs to the registry
     * @throws NullPointerException for a null event
     */
    public boolean handle(Screen.Input input) {
        return handle(input, null, null);
    }

    boolean handle(Screen.Input input, Root root, Observation.Target target) {
        if (input.key() == Screen.Key.ESCAPE && cancel != null) {
            Invocation.run(root, target, Observation.Surface.ACTION_SET, cancel, Observation.Cause.KEYBOARD, null);
            return true;
        }
        if (input.key() == Screen.Key.MNEMONIC || input.key() == Screen.Key.FUNCTION) {
            for (Map.Entry<FunctionKey, Command> entry : keys.entrySet()) {
                if (entry.getKey().mnemonic() == input.text().charAt(0)) {
                    Invocation.run(root, target, Observation.Surface.ACTION_SET, entry.getValue(),
                            Observation.Cause.KEYBOARD, null);
                    return true;
                }
            }
        }
        return false;
    }
}
