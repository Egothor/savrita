/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.designer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentFiles;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.StatusBar;
import org.egothor.savrita.ui.TextTable;

/**
 * Edits one local stylesheet. The editor owns the draft and history.
 * Only parsed snapshots replace the last valid preview.
 */
public final class Designer {
    private static final List<String> ROLES = List.of(".window", ".windowTitle", ".windowTitle:disabled",
            ".button", ".button:focus", ".button:disabled", ".fieldValue", ".fieldValue:focus",
            ".option:selected", ".optionPreview", ".fieldError", ".menubar", ".bar");
    private final Messages labels;
    final DocumentEditor editor = new DocumentEditor(
            new DocumentEditor.Limits(16384, 16384, 512, 4096, 32, 65536));
    final Application application;
    private final Root root;
    final DocumentFiles files;
    final Controls.Choice profile;
    Theme preview;
    private String baseline;
    String status;
    boolean valid;
    private String writing;

    Designer(Path grant, Locale locale, Resources resources) {
        this(locale, (app, editor) -> new DocumentFiles(app, resources, editor, grant, ".css"));
    }

    Designer(Locale locale, BiFunction<Application, DocumentEditor, DocumentFiles> bind) {
        labels = Messages.load(Designer.class, "org.egothor.savrita.designer.messages", locale);
        profile = Controls.combo(text("profile"), List.of(text("rgb"), text("indexed"), text("mono")), false);
        List<ActionSet.Entry> entries = List.of(entry("newTheme", "new", FunctionKey.F1, this::create),
                entry("load", "open", FunctionKey.F3, () -> files().open()),
                entry("saveAs", "save", FunctionKey.F4, this::save),
                entry("role", "role", FunctionKey.F8, this::role),
                entry("preview", "preview", FunctionKey.F9, this::preview),
                entry("revert", "revert", FunctionKey.F10, this::revert),
                new ActionSet.Entry(new Command("reconcile", text("reconcile"),
                        () -> files().state().phase() == DocumentFiles.Phase.UNKNOWN
                                || files().verificationConflict(), this::reconcile),
                        FunctionKey.NONE, false));
        List<ActionSet.Placement> placements = new ArrayList<>();
        for (ActionSet.Entry entry : entries) {
            placements.add(new ActionSet.Placement(entry.command().id(), ActionSet.Placement.Surface.MENU,
                    "designer", placements.size(), false, false));
        }
        ActionSet actions = new ActionSet(entries, new ActionSet.Layout(
                List.of(new ActionSet.Group("designer", text("menu"), 0, "", false)), placements),
                Messages.forLocale(locale));
        application = Application.desktop(text("title"), "0.9.3", actions, ThemeCatalogue.builtIns(),
                List.of(new StatusBar.Text("draft", () -> status)));
        root = application.root();
        files = bind.apply(application, editor);
        files.admit(Designer::supports);
        application.onExit(files::exit);
        Node content = Node.rows("designer", Node.leaf("profile", profile).size(1, 1, 0),
                Node.leaf("css", editor), Node.leaf("result", Controls.text(() -> status)).size(1, 1, 0));
        Root.Window window = root.open(content, "css", new Rect(0, 1, 100, 28), false).title(text("title"));
        window.onDismiss(application::exit);
        root.own(editor.observeEdits(change -> {
            if (change.accepted()) {
                refresh();
            }
        }));
        root.own(files.observe(change -> disposition(change.after())));
        start(Theme.modernDark());
    }

    private DocumentFiles files() {
        return files;
    }

    private String text(String key) {
        return labels.text("designer." + key);
    }

    private ActionSet.Entry entry(String id, String label, FunctionKey key, Runnable action) {
        return new ActionSet.Entry(new Command(id, text(label), () -> !files().busy(), action), key, false);
    }

    private static boolean supports(byte[] image) {
        try {
            Theme.decode(image);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private void start(Theme theme) {
        baseline = theme.source();
        if (!editor.load(baseline.getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalStateException("Unsupported built-in stylesheet");
        }
        refresh();
    }

    private void refresh() {
        try {
            preview = Theme.decode(editor.snapshot());
            valid = true;
            status = text(editor.dirty() ? "dirty" : "valid");
        } catch (IllegalArgumentException invalid) {
            valid = false;
            status = text("invalid");
        }
        if (files.verificationConflict()) {
            status = text("conflict");
        } else if (files.state().phase() == DocumentFiles.Phase.UNKNOWN) {
            status = text("unknown");
        }
        root.invalidate();
    }

    private void disposition(DocumentFiles.State state) {
        switch (state.phase()) {
            case WRITING -> writing = editor.text();
            case COMMITTED -> {
                if (state.operation() == DocumentFiles.Operation.NEW) {
                    start(Theme.modernDark());
                } else if (state.operation() == DocumentFiles.Operation.OPEN) {
                    baseline = editor.text();
                    refresh();
                } else if (state.operation() == DocumentFiles.Operation.SAVE_AS
                        || state.operation() == DocumentFiles.Operation.SAVE) {
                    baseline = writing;
                    status = text(editor.dirty() ? "newer" : "saved");
                }
            }
            case FAILED -> status = text("failed");
            case CONFLICT -> status = text("conflict");
            case UNKNOWN -> status = text("unknown");
            default -> { }
        }
        root.invalidate();
    }

    private void reconcile() {
        if (files.verificationConflict()) {
            root.confirm(new Rect(1, 1, 64, 6), text("keepDraft"), () -> files.reconcile(false));
            return;
        }
        try {
            files.verifyWrite();
        } catch (IllegalStateException unavailable) {
            root.message(new Rect(1, 1, 64, 6), text("unknown"), true);
        }
    }

    private void create() {
        files.newDocument();
    }

    private void save() {
        if (valid) {
            files.saveAs();
        } else {
            root.message(new Rect(1, 1, 56, 6), text("invalid"), true);
        }
    }

    private void revert() {
        root.confirm(new Rect(1, 1, 52, 6), text("confirm"), () -> replace(baseline));
    }

    private void replace(String css) {
        String current = editor.text();
        int last = current.lastIndexOf('\n');
        editor.select(0, 0, editor.state().lines() - 1, current.length() - last - 1);
        editor.insert(css);
    }

    private void role() {
        Controls.Choice selector = Controls.combo(text("selector"), ROLES, false);
        Controls.Field foreground = Controls.input(text("foreground"));
        Controls.Field background = Controls.input(text("background"));
        foreground.value("#FFFFFF");
        background.value("#25476B");
        Controls.Check bold = Controls.checkbox(text("bold"), false);
        Controls.Check underline = Controls.checkbox(text("underline"), false);
        Command apply = new Command("apply", text("apply"), () -> true, () -> {
            if (!foreground.value().matches("#[0-9a-fA-F]{6}") || !background.value().matches("#[0-9a-fA-F]{6}")) {
                foreground.validation(text("colors"));
                root.focus("foreground");
                return;
            }
            String rule = selector.value() + " { color: " + foreground.value() + "; background-color: "
                    + background.value() + "; font-weight: " + (bold.checked() ? "bold" : "normal")
                    + "; underline: " + underline.checked() + " }\n";
            String next = editor.text() + "\n" + rule;
            if (!supports(next.getBytes(StandardCharsets.UTF_8))) {
                foreground.validation(text("invalid"));
                return;
            }
            root.dismiss();
            replace(next);
        });
        Node form = Node.rows("role", Node.leaf("selector", selector).size(1, 1, 0),
                Node.leaf("foreground", foreground).size(2, 2, 0), Node.leaf("background", background).size(1, 1, 0),
                Node.leaf("bold", bold).size(1, 1, 0), Node.leaf("underline", underline).size(1, 1, 0),
                Node.leaf("apply", new Button(apply)).size(1, 1, 0));
        root.open(form, "selector", new Rect(1, 1, 52, 12), true).title(text("role")).defaultButton(apply);
    }

    private void preview() {
        Palette palette = switch (profile.committedIndex()) {
            case 1 -> Palette.ANSI16;
            case 2 -> Palette.MONO;
            default -> Palette.RGB;
        };
        Controls.Field field = Controls.input(text("focus"));
        field.validation(text("required"));
        Controls.Field disabled = Controls.input(text("disabled"));
        disabled.enabled(false);
        Controls.Choice choice = Controls.combo(text("choice"), List.of(text("first"), text("second")), false);
        TextTable table = new TextTable(List.of(text("name"), text("value")),
                List.of(List.of(text("first"), "24"), List.of(text("second"), "68")));
        Command details = new Command("details", text("details"), () -> true,
                () -> root.message(new Rect(2, 2, 38, 6), text("overlay"), false));
        Node sample = Node.rows("sample", Node.leaf("field", field).size(2, 2, 0),
                Node.leaf("disabled", disabled).size(1, 1, 0),
                Node.leaf("checked", Controls.checkbox(text("checked"), true)).size(1, 1, 0),
                Node.leaf("radio", Controls.radio(text("choice"), List.of(text("first"), text("second")))).size(2, 2, 0),
                Node.leaf("combo", choice).size(1, 1, 0), Node.leaf("table", table),
                Node.leaf("progress", Controls.progress(() -> 68)).size(1, 1, 0),
                Node.leaf("details", new Button(details)).size(1, 1, 0),
                Node.leaf("diagnostic", Controls.label(diagnostic(palette))).size(1, 1, 0));
        root.open(sample, "field", new Rect(2, 2, 60, 19), true).title(text("preview"))
                .footer(text("return")).preview(preview, palette, palette == Palette.MONO ? GlyphSet.ASCII : GlyphSet.MODERN);
    }

    private String diagnostic(Palette palette) {
        Theme.Style parent = preview.resolve(new Theme.Node("root", "", "", Set.of()), null);
        Theme.Style normal = preview.resolve(new Theme.Node("button", "", "button", Set.of()), parent);
        Theme.Style focused = preview.resolve(new Theme.Node("button", "", "button", Set.of("focus")), parent);
        int foreground = palette.map(focused.foreground());
        int background = palette.map(focused.fill());
        if (foreground >= 0 && background >= 0 && Palette.contrast(foreground, background) < 4.5) {
            return text("low");
        }
        return text(palette.map(normal.fill()) == background && palette.map(normal.foreground()) == foreground
                ? "collapse" : "distinct");
    }

    /**
     * Starts the Designer with one explicit directory grant and optional locale.
     *
     * @param args directory and optional BCP 47 language tag
     * @throws IOException if terminal acquisition or output fails
     * @throws IllegalArgumentException for an invalid invocation or directory
     */
    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 2) {
            throw new IllegalArgumentException("savrita-designer DIRECTORY [LANGUAGE]");
        }
        Locale locale = args.length == 2 ? Locale.forLanguageTag(args[1]) : Locale.ENGLISH;
        try (Resources resources = new Resources("designer")) {
            Designer designer = new Designer(Path.of(args[0]).toAbsolutePath().normalize(), locale, resources);
            try (Application app = designer.application) {
                app.run(new JLineBackend(false, Palette.RGB, true).open(), resources);
            }
        }
    }
}
