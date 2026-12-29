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
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.annotation.Label;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;

/**
 * Registers commands for a single application or window in declaration order.
 * Menu, keyboard and status presentations share the same command instances.
 */
public final class ActionSet {
    /**
     * Describes one command in a generated registry.
     *
     * @param command shared action
     * @param key keyboard gesture
     * @param menu group name or empty
     * @param status whether to include a status shortcut
     * @param button whether to include a button in the window
     * @param defaultButton whether this is the default action
     * @param context whether to include the command in the context menu
     * @param cancel whether Escape invokes the command
     */
    public record Entry(Command command, FunctionKey key, String menu, boolean status,
                        boolean button, boolean defaultButton, boolean context, boolean cancel) {
        /**
         * Creates an ordinary registry entry without window-specific roles.
         *
         * @param command shared action
         * @param key keyboard gesture or NONE
         * @param menu menu group
         * @param status whether to include a status shortcut
         */
        public Entry(Command command, FunctionKey key, String menu, boolean status) {
            this(command, key, menu, status, false, false, false, false);
        }
    }

    private final Map<String, Command> commands = new LinkedHashMap<>();
    private final Map<FunctionKey, Command> keys = new EnumMap<>(FunctionKey.class);
    private final Map<String, List<Command>> menus = new LinkedHashMap<>();
    private final Map<Command, String> status = new LinkedHashMap<>();
    private final Shortcuts shortcuts;
    private final List<Command> buttons = new ArrayList<>();
    private final Map<String, List<Command>> contexts = new LinkedHashMap<>();
    private Command primary;
    private Command cancel;

    /**
     * Builds a registry in declaration order.
     *
     * @param entries nonempty list of commands
     * @throws IllegalArgumentException for duplicate IDs, assigned keys, default or cancel roles,
     * or a reserved key
     * @throws NullPointerException for null entries or properties
     */
    public ActionSet(List<Entry> entries) {
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Expected at least one command");
        }
        for (Entry entry : entries) {
            Command command = entry.command();
            if (commands.putIfAbsent(command.id(), command) != null
                    || entry.key() != FunctionKey.NONE && keys.putIfAbsent(entry.key(), command) != null) {
                throw new IllegalArgumentException("Duplicate action");
            }
            if (entry.button() || entry.defaultButton()) {
                buttons.add(command);
            }
            if (entry.defaultButton()) {
                if (primary != null) {
                    throw new IllegalArgumentException("Duplicate default button");
                }
                primary = command;
            }
            if (entry.cancel()) {
                if (cancel != null) {
                    throw new IllegalArgumentException("Duplicate cancel action");
                }
                cancel = command;
            }
            if (entry.context()) {
                contexts.computeIfAbsent(entry.menu(), group -> new ArrayList<>()).add(command);
            }
            if (!entry.menu().isEmpty()) {
                menus.computeIfAbsent(entry.menu(), group -> new ArrayList<>()).add(command);
            }
        }
        shortcuts = new Shortcuts(keys, true);
        keys.forEach((key, command) -> {
            if (entries.stream().anyMatch(entry -> entry.command() == command && entry.status())) {
                status.put(command, key.name());
            }
        });
    }

    /**
     * Opens a declared window with one command instance shared by each presentation.
     *
     * @param root owner of the new window
     * @param owner fresh region instance declaring the window
     * @return window handle
     * @throws IllegalArgumentException for missing or incompatible declarations
     * @throws IllegalStateException for an unavailable owner or window budget
     */
    public Root.Window open(Root root, Object owner) {
        return open(root, owner, UiOptions.DEFAULT);
    }

    /**
     * Opens the annotated window with the same presentation used to create its actions.
     *
     * @param root owner of the draft window on the current UI thread
     * @param owner annotated instance
     * @param options caption and shortcut overrides
     * @return opened window
     */
    public Root.Window open(Root root, Object owner, UiOptions options) {
        Window spec = owner.getClass().getDeclaredAnnotation(Window.class);
        if (spec == null) {
            throw new IllegalArgumentException("Expected a declared window");
        }
        Label label = owner.getClass().getDeclaredAnnotation(Label.class);
        String title = label == null ? spec.title() : options.text(label.value(), spec.title());
        String footer = label == null ? spec.footer() : options.text(label.footer(), spec.footer());
        Node tree = Compose.build(owner, options);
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
                new Rect(spec.x(), spec.y(), spec.width(), spec.height()), spec.modal());
        try {
            window.limits(spec.minWidth(), spec.minHeight(), spec.maxWidth(), spec.maxHeight())
                    .movable(spec.movable()).resizable(spec.resizable()).zoomable(spec.zoomable());
            window.commands(this);
            window.title(title).footer(footer).defaultButton(primary);
            if (!contexts.isEmpty()) {
                List<Controls.Group> groups = contexts.entrySet().stream()
                        .map(entry -> new Controls.Group(entry.getKey(), entry.getValue())).toList();
                Controls.Menu menu = Controls.menu(title, groups).withShortcuts(shortcuts);
                if (cancel != null && shortcuts.hint(cancel) == null && contexts.values().stream()
                        .anyMatch(group -> group.contains(cancel))) {
                    menu.shortcuts(Map.of(cancel.id(), "Ctrl-G")).withShortcuts(shortcuts);
                }
                root.context(tree.id, menu);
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
     * @param name group caption
     * @return immutable commands or an empty list
     */
    public List<Command> group(String name) {
        return List.copyOf(menus.getOrDefault(name, List.of()));
    }

    /**
     * Creates a status view using only marked actions.
     *
     * @return contextual status view
     */
    public View statusBar() {
        return status.isEmpty() ? Controls.text(() -> "") : Controls.statusBar(status);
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
        if (input.key() == Screen.Key.MNEMONIC) {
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
