/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.Preferences.Snapshot;

/**
 * One modal occurrence. The form owns its fields until dismissal.
 */
final class PreferenceDialog {
    private final Preferences settings;
    private final Root root;
    private final Messages messages;
    private final InputForm form = new InputForm();
    private final Map<String, Controls.Field> fields = new LinkedHashMap<>();
    private final List<Node> rows = new ArrayList<>();
    private final List<String> ids = new ArrayList<>();
    private final List<String> draft = new ArrayList<>();
    private final List<String> baseline = new ArrayList<>();
    private final int commands;
    private final Controls.Field binding;
    private final Controls.Field identity;
    private int selected;
    private String error;
    final Root.Window window;

    PreferenceDialog(Preferences settings, String scalar, Snapshot candidate, String error) {
        this.settings = settings;
        this.error = error;
        root = settings.application().root();
        messages = root.messages();
        binding = Controls.input(text("value"));
        identity = Controls.input(text("identity"));
        Snapshot current = settings.applied();
        field("theme", text("theme"), current.theme(), 64);
        field("glyph", text("glyph"), current.glyph(), 8);
        field("workspace", text("workspace"), current.workspace().name(), 6);
        field("language", text("language"), current.language(), 2);
        field("scalar", scalar, Integer.toString(current.scalar()), 2);
        ids.addAll(new TreeMap<>(current.commands()).keySet());
        commands = ids.size();
        ids.addAll(new TreeMap<>(settings.application().bindings().headings()).keySet());
        if (!ids.isEmpty()) {
            bindings();
        }
        fill(current);
        baseline.addAll(draft);
        form.markClean();
        if (!candidate.equals(current)) {
            fill(candidate);
        }
        this.error = error;
        Node body = Node.scroll("preferences-scroll", false, rows.toArray(Node[]::new));
        Node actions = Node.grid("preferences-actions", 2, 1, 0,
                button("reset", () -> fill(settings.defaults())),
                button("apply", () -> submit(false)),
                button("save", () -> submit(true)),
                button("cancel", this::cancel)).size(2, 2, 0);
        Node tree = Node.rows("preferences",
                Node.leaf("preferences-head", Controls.label(text("columns"))).size(1, 1, 0), body,
                Node.leaf("preferences-message", Controls.text(this::message)).size(1, 1, 0), actions);
        window = root.open(tree, "theme", root.preferenceBounds(), true).title(text("title"));
        window.own(form::close);
        window.commands(new ActionSet(List.of(new ActionSet.Entry(
                new Command("save", text("save"), () -> true, () -> submit(true)), FunctionKey.F8, false))));
    }

    private String text(String id) {
        return messages.text("prefs." + id);
    }

    private String message() {
        if (!error.isEmpty()) {
            return error;
        }
        String state = text(settings.status().name().toLowerCase(java.util.Locale.ROOT));
        boolean edited = form.dirty() || !draft.equals(baseline)
                || !ids.isEmpty() && !binding.value().equals(baseline.get(selected));
        return (edited ? text("draft") + " / " : "") + state + (settings.dirty() ? " / " + text("dirty") : "");
    }

    // Numbered choices distinguish equal IDs across the two namespaces and
    // remain unique even when the visible caption is clipped or sanitized.
    private void bindings() {
        List<String> choices = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            String prefix = (i + 1) + " " + text(i < commands ? "key" : "heading") + " ";
            String id = displayId(i);
            int end = Math.min(id.length(), 128 - prefix.length());
            if (end < id.length() && Character.isHighSurrogate(id.charAt(end - 1))) {
                end--;
            }
            choices.add(prefix + id.substring(0, end));
        }
        Controls.Choice list = Controls.list(text("bindings"), choices, 1);
        list.select(0);
        identity.readOnly(true);
        identity.value(displayId(0));
        list.observeSelection(event -> {
            if (event.kind() == Observation.ChoiceKind.SELECTION) {
                draft.set(selected, binding.value());
                selected = list.index();
                identity.value(displayId(selected));
                binding.value(draft.get(selected));
                error = "";
                root.invalidate();
            }
        });
        binding.maxLength(4);
        rows.add(Node.leaf("bindings", list).size(2, 3, 0));
        rows.add(Node.leaf("binding-id", identity).size(1, 1, 0));
        rows.add(Node.columns("binding-row",
                Node.leaf("binding-current", Controls.text(this::currentBinding)).size(4, 12, 0),
                Node.leaf("binding", binding)).size(1, 1, 0));
    }

    private String displayId(int index) {
        return ids.get(index).replaceAll("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]", "?");
    }

    private String currentBinding() {
        String id = ids.get(selected);
        ActionSet.Bindings current = settings.application().bindings();
        if (selected < commands) {
            return current.commands().get(id).name();
        }
        char letter = current.headings().get(id);
        return letter == 0 ? "-" : Character.toString(letter);
    }

    private Node button(String id, Runnable action) {
        return Node.leaf("prefs-" + id, new Button(new Command(id, text(id), () -> true, action)));
    }

    private void field(String id, String label, String current, int limit) {
        Controls.Field input = Controls.input(label);
        input.maxLength(limit);
        input.value(current);
        fields.put(id, input);
        form.field(id, input, InputForm.required(limit));
        rows.add(Node.columns("row-" + id,
                Node.leaf("current-" + id, Controls.text(() -> current)).size(4, 12, 0),
                Node.leaf(id, input)).size(1, 1, 0));
    }

    private void fill(Snapshot value) {
        error = "";
        fields.get("theme").value(value.theme());
        fields.get("glyph").value(value.glyph());
        fields.get("workspace").value(value.workspace().name());
        fields.get("language").value(value.language());
        fields.get("scalar").value(Integer.toString(value.scalar()));
        draft.clear();
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (i < commands) {
                draft.add(value.commands().get(id).name());
            } else {
                Character proposed = value.headings().get(id);
                draft.add(proposed == null ? "." : proposed == 0 ? "-" : proposed.toString());
            }
        }
        if (!ids.isEmpty()) {
            binding.value(draft.get(selected));
        }
        root.invalidate();
    }

    private String value(String id) {
        return fields.get(id).value();
    }

    private Snapshot read() {
        Map<String, FunctionKey> keys = new LinkedHashMap<>();
        Map<String, Character> letters = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            draft.set(selected, binding.value());
        }
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            String proposed = draft.get(i);
            if (i < commands) {
                keys.put(id, FunctionKey.valueOf(proposed));
            } else if (proposed.length() != 1) {
                throw new IllegalArgumentException("Invalid heading");
            } else if (!proposed.equals(".")) {
                letters.put(id, proposed.equals("-") ? '\0' : proposed.charAt(0));
            }
        }
        return new Snapshot(value("theme"), value("glyph"), Application.Workspace.valueOf(value("workspace")),
                value("language"), keys, letters, Integer.parseInt(value("scalar")));
    }

    private void submit(boolean save) {
        if (!form.validate(root)) {
            error = text("invalid");
            return;
        }
        try {
            Snapshot candidate = read();
            if (settings.submit(candidate, save)) {
                window.close();
            } else {
                error = text("failed");
            }
        } catch (IllegalArgumentException failure) {
            error = text("invalid");
        }
        root.invalidate();
    }

    private void cancel() {
        window.close();
    }
}
