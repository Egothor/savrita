/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DocumentViewer;
import org.egothor.savrita.ui.Draft;
import org.egothor.savrita.ui.InputForm;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Preferences;
import org.egothor.savrita.ui.StatusBar;
import org.egothor.savrita.ui.UiOptions;

/**
 * Starts the desktop using explicit command placements.
 */
public final class DirectCounter {
    DirectCounter() {}

    private int count;
    private int completed;
    private Application application;
    private UiOptions optionsUi;
    private Preferences preferences;
    private Options options = new Options("A");

    record Options(String name) {}

    private Application create(Locale locale) {
        return create(locale, Map.of());
    }

    Application create(Locale locale, Map<String, FunctionKey> shortcuts) {
        optionsUi = presentation(locale, shortcuts);
        ActionSet actions = actions(optionsUi);
        application = Application.desktop("Counter", "Count accepted entries", actions,
                optionsUi.catalogue(), List.of(new StatusBar.Text("total", this::total)));
        try {
            application.root().own(application.root().observeCommands(this::activated));
            Button button = new Button(actions.command("add"));
            application.root().open(Node.leaf("button", button), "button", new Rect(2, 2, 20, 5), false)
                    .title("Counter");
            return application;
        } catch (RuntimeException | Error failure) {
            application.close();
            throw failure;
        }
    }

    private void activated(Observation.Activation event) {
        if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
            completed++;
        }
    }

    String total() {
        return " | " + options.name() + " " + count + " / Added " + completed;
    }

    private void settings() {
        if (preferences != null) {
            preferences.dialog();
            return;
        }
        Controls.Field name = Controls.input(optionsUi.text("counter.name", "Name"));
        name.value(options.name());
        InputForm rules = new InputForm();
        rules.field("name", name, InputForm.required(16));
        Draft.Part field = new Draft.Part(Node.leaf("name", name).size(2, 2, 0), "", "", null, null);
        new Draft<>(application.root(), optionsUi.text("counter.settings", "Counter settings"), 42, 10,
                List.of(field), rules, () -> new Options(name.value().strip()), candidate -> List.of(),
                accepted -> options = accepted, optionsUi);
    }

    private static UiOptions presentation(Locale locale, Map<String, FunctionKey> shortcuts) {
        Messages captions = Messages.load(DirectCounter.class, "demo.messages", locale);
        return new UiOptions(captions.labels(), shortcuts, Messages.forLocale(locale));
    }

    private ActionSet actions(UiOptions ui) {
        Command add = new Command("add", ui.text("counter.add", "Add"), () -> true,
                () -> count += preferences == null ? 1 : preferences.applied().scalar());
        Command reset = new Command("reset", ui.text("counter.reset", "Reset"), () -> count > 0, () -> count = 0);
        Command settings = new Command("settings", ui.text("counter.settings", "Settings"), () -> true,
                this::settings);
        List<ActionSet.Entry> entries = List.of(new ActionSet.Entry(add, FunctionKey.F8, false),
                new ActionSet.Entry(reset, FunctionKey.NONE, false),
                new ActionSet.Entry(settings, FunctionKey.F9, false));
        List<ActionSet.Placement> placements = List.of(
                new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU, "count", 0, false, false),
                new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS, "", 0, false, false),
                new ActionSet.Placement("reset", ActionSet.Placement.Surface.MENU, "reset", 0, false, false),
                new ActionSet.Placement("settings", ActionSet.Placement.Surface.MENU, "count", 1, false, false));
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", ui.text("counter.menu", "Cou~nt"), 0, "", false),
                        new ActionSet.Group("reset", ui.text("counter.resetGroup", "R~eset"), 1, "", false)),
                placements);
        return new ActionSet(entries, layout, ui.messages()).withOverrides(ui);
    }

    Preferences preferences(Path path) {
        preferences = Preferences.open(path, "counter", "step", 1, true,
                locale -> actions(presentation(locale, Map.of())),
                this::create);
        return preferences;
    }

    /**
     * Runs the counter in the current terminal until exit.
     *
     * @param args optional language tag, --report for a guide window, or --preferences followed
     *        by an authorized absolute path
     *        or --workspace or --workspace-save followed by an authorized absolute path
     * @throws IOException if terminal access or the requested save fails
     */
    public static void main(String[] args) throws IOException {
        if (args.length == 2 && (args[0].equals("--workspace") || args[0].equals("--workspace-save"))) {
            WorkspaceTools.run(new DirectCounter().create(Locale.ENGLISH), Path.of(args[1]),
                    args[0].equals("--workspace-save"));
            return;
        }
        if (args.length == 2 && args[0].equals("--preferences")) {
            Preferences settings = new DirectCounter().preferences(Path.of(args[1]));
            try (Application app = settings.application()) {
                app.root().invalidate();
                settings.run(new JLineBackend(false, Palette.RGB, true).open());
            }
            return;
        }
        boolean report = args.length == 1 && args[0].equals("--report");
        Locale locale = args.length == 0 || report ? Locale.ENGLISH : Locale.forLanguageTag(args[0]);
        try (Application app = new DirectCounter().create(locale)) {
            if (report) {
                DocumentViewer guide = new DocumentViewer("F8 adds an entry.\nF9 edits the name.\nF2 exits.");
                Node notes = Node.rows("notes", Node.leaf("guide", guide));
                app.root().open(notes, "guide", new Rect(24, 2, 32, 8), false).title("Counter guide");
            }
            app.run(new JLineBackend(false, Palette.RGB, true).open());
        }
    }
}
