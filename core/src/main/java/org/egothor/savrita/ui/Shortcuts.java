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

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import org.egothor.savrita.terminal.FunctionKey;

/**
 * Shared function-key bindings for a root, its menus and its status bar.
 * On non-modal floating windows explicit bindings take precedence over the
 * default window cycle and context gestures. An open popup retains input.
 * The bar lists commands in function-key order. Menus show only their own commands.
 */
public final class Shortcuts {
    private final EnumMap<FunctionKey, Command> bindings = new EnumMap<>(FunctionKey.class);

    /**
     * Copies a set of application bindings. F5 through F7 belong to window management.
     *
     * @param commands function keys mapped to shared commands
     * @throws IllegalArgumentException for an empty set, reserved keys or duplicate command IDs
     * @throws NullPointerException for null keys or commands
     */
    public Shortcuts(Map<FunctionKey, Command> commands) {
        this(commands, false);
    }

    Shortcuts(Map<FunctionKey, Command> commands, boolean allowEmpty) {
        if (!allowEmpty && commands.isEmpty()) {
            throw new IllegalArgumentException("Expected at least one shortcut");
        }
        HashSet<String> ids = new HashSet<>();
        commands.forEach((key, command) -> {
            if (key == FunctionKey.NONE || "mrx".indexOf(key.mnemonic()) >= 0 || !ids.add(command.id())) {
                throw new IllegalArgumentException("Reserved key or duplicate command ID: " + key + " / " + command.id());
            }
            bindings.put(key, command);
        });
    }

    /**
     * Registers the bindings on the owner thread. Existing mnemonic conflicts are rejected.
     *
     * @param root application root
     * @throws IllegalArgumentException if a mnemonic is already bound
     * @throws IllegalStateException for a closed root or a different thread
     */
    public void bind(Root root) {
        root.bindShortcuts(bindings);
    }

    /**
     * Creates a status bar with live command availability.
     *
     * @return status view in function-key order
     */
    public View statusBar() {
        LinkedHashMap<Command, String> labels = new LinkedHashMap<>();
        bindings.forEach((key, command) -> labels.put(command, key.name()));
        return Controls.statusBar(labels);
    }

    /**
     * Looks up the label for a command in custom help text.
     *
     * @param command shared command instance
     * @return function key label
     * @throws IllegalArgumentException if the command has no shortcut
     */
    public String label(Command command) {
        String label = hint(command);
        if (label == null) {
            throw new IllegalArgumentException("Unbound command");
        }
        return label;
    }

    Map<FunctionKey, Command> assignments() {
        return Collections.unmodifiableMap(bindings);
    }

    String hint(Command command) {
        for (Map.Entry<FunctionKey, Command> entry : bindings.entrySet()) {
            if (entry.getValue() == command) {
                return entry.getKey().name();
            }
        }
        return null;
    }
}
