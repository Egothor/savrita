/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;

/**
 * A single opening borrows commands from the originating set. Only the
 * filtered presentation survives until the modal closes.
 */
final class CommandPalette {
    private final ActionSet actions;
    private final List<Command> candidates;
    private final List<Command> available = new ArrayList<>();
    private final List<Command> matches = new ArrayList<>();
    private final BiConsumer<Root.Window, Command> accept;
    private final Controls.Field search;
    private Root.Window window;
    private final Controls.Choice results;

    private Controls.Choice results() {
        return new Controls.Choice(actions.messages().text("palette.title"),
                List.of(actions.messages().text("palette.none")), 1, Controls.Mode.LIST) {
            @Override public boolean handle(Screen.Input input) {
                if (input.standard() && input.key() == Screen.Key.ENTER) {
                    choose();
                    return true;
                }
                return super.handle(input);
            }

            @Override public boolean hit(int row, int column) {
                boolean handled = super.hit(row, column);
                if (handled && row >= 0 && row < rows() && !selected().isEmpty()) {
                    choose();
                }
                return handled;
            }
        };
    }

    CommandPalette(ActionSet actions, Controls.Menu menu, BiConsumer<Root.Window, Command> accept) {
        this.actions = actions;
        results = results();
        search = Controls.input(actions.messages().text("palette.search"));
        this.accept = accept;
        candidates = actions.discoverable();
        for (Command command : candidates) {
            if ((menu == null || menu.permits(command)) && command.enabled()) {
                available.add(command);
            }
        }
    }

    Root.Window open(Root root) {
        filter("");
        Node tree = Node.rows("palette", Node.leaf("query", search).size(1, 1, 0),
                Node.leaf("results", results)).onInput(input -> {
            if (input.key() == Screen.Key.ENTER) {
                choose();
                return true;
            }
            return false;
        });
        window = root.open(tree, "query", new Rect(1, 1, 56, 12), true).title(actions.messages().text("palette.title"));
        window.own(search.textChanges().observeText(change -> {
            if (!change.previous().equals(change.current())) {
                filter(change.current());
                root.invalidate();
            }
        }));
        return window;
    }

    private void filter(String query) {
        matches.clear();
        List<String> rows = new ArrayList<>();
        if (query.length() <= 128) {
            String[] tokens = query.strip().toLowerCase(Locale.ROOT).split("\\s+");
            for (Command command : candidates) {
                String hint = actions.shortcuts().hint(command);
                String caption = command.displayLabel();
                String label = caption + (hint == null ? "" : " " + hint);
                String searchable = (label + " " + command.id()).toLowerCase(Locale.ROOT);
                boolean match = true;
                for (String token : tokens) {
                    if (!searchable.contains(token)) {
                        match = false;
                        break;
                    }
                }
                if (match) {
                    matches.add(command);
                    String prefix = matches.size() + (available.contains(command) ? " " : " " + actions.messages().text("palette.disabled") + " ");
                    int end = Math.min(caption.length(), 128 - prefix.length() - 4);
                    if (end < caption.length() && Character.isHighSurrogate(caption.charAt(end - 1))) {
                        end--;
                    }
                    rows.add(prefix + caption.substring(0, end) + (hint == null ? "" : " " + hint));
                }
            }
        }
        results.replaceOptions(rows.isEmpty() ? List.of(actions.messages().text("palette.none")) : rows);
    }

    private void choose() {
        if (!matches.isEmpty()) {
            Command command = matches.get(results.index());
            if (available.contains(command)) {
                accept.accept(window, command);
            }
        }
    }
}
