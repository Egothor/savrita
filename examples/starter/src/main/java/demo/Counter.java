/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Input;
import org.egothor.savrita.annotation.Label;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.StatusText;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.Preferences;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.UiOptions;

/**
 * Counts entries and observes completed additions independently.
 */
@SavritaApplication(start = "ready", name = "Counter", about = "Count accepted entries")
@MenuGroup(id = "count", label = "Cou~nt", resource = "counter.menu", order = 0)
@MenuGroup(id = "reset", label = "R~eset", resource = "counter.resetGroup", order = 1)
public final class Counter {
    private int count;
    private int completed;
    private Application application;
    private Preferences preferences;
    private Options options = new Options("A");

    private final UiOptions optionsUi;

    Counter() {
        this(UiOptions.DEFAULT);
    }

    Counter(UiOptions optionsUi) {
        this.optionsUi = optionsUi;
    }

    void ready(Application app) {
        application = app;
        Button button = new Button(app.actions().command("add"));
        app.root().open(Node.leaf("button", button), "button", new Rect(2, 2, 20, 5), false)
                .title("Counter");
    }

    @Label("counter.settings")
    @Form(title = "Counter settings", width = 42, height = 10)
    record Options(@Label("counter.name") @Input(label = "Name", required = true, max = 16, trim = true)
                   String name) {}

    @Label("counter.settings")
    @Action(id = "settings", label = "Settings", key = FunctionKey.F9,
            place = {@Place(group = "count", order = 1)})
    void settings() {
        if (preferences != null) {
            preferences.dialog();
            return;
        }
        OptionsForm.open(application.root(), options, accepted -> options = accepted, Map.of(), optionsUi);
    }

    @Listen(channel = "observeCommands")
    void activated(Observation.Activation event) {
        if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
            completed++;
        }
    }

    int count() {
        return count;
    }

    int completed() {
        return completed;
    }

    String name() {
        return options.name();
    }

    @Label("counter.add")
    @Action(id = "add", label = "Add", key = FunctionKey.F8,
            place = {@Place(group = "count", order = 0),
                     @Place(surface = Place.Surface.STATUS, order = 0)})
    void add() {
        count += preferences == null ? 1 : preferences.applied().scalar();
    }

    @Label("counter.reset")
    @Action(id = "reset", label = "Reset", enabledBy = "canReset", place = @Place(group = "reset", order = 0))
    void reset() {
        count = 0;
    }

    boolean canReset() {
        return count > 0;
    }

    @StatusText(id = "total", order = 0)
    String total() {
        return " | " + name() + " " + count + " / Added " + completed;
    }

    private static Counter localized(java.util.Locale locale) {
        Messages captions = Messages.load(Counter.class, "demo.messages", locale);
        return new Counter(new UiOptions(captions.labels(), Map.of(), Messages.forLocale(locale)));
    }

    static Preferences preferences(Path path) {
        Map<Application, Counter> owners = new java.util.IdentityHashMap<>();
        Preferences settings = Preferences.open(path, "counter", "step", 1, true, locale -> {
            Counter owner = localized(locale);
            return CounterActions.create(owner, owner.optionsUi);
        }, locale -> {
            Counter owner = localized(locale);
            Application app = CounterApplication.create(owner, owner.optionsUi);
            owners.put(app, owner);
            return app;
        });
        owners.get(settings.application()).preferences = settings;
        return settings;
    }

    /**
     * Runs the counter in the current terminal until exit.
     *
     * @param args optional --report for a guide window, --preferences followed by an authorized absolute path
     *        or --workspace or --workspace-save followed by an authorized absolute path
     * @throws IOException if terminal access or the requested save fails
     */
    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--report")) {
            try (Application app = CounterApplication.create(new Counter())) {
                GuideWindow.open(app.root(), new Guide());
                app.run(new JLineBackend(false, Palette.RGB, true).open());
            }
            return;
        }
        if (args.length == 2 && (args[0].equals("--workspace") || args[0].equals("--workspace-save"))) {
            WorkspaceTools.run(CounterApplication.create(new Counter()), Path.of(args[1]),
                    args[0].equals("--workspace-save"));
            return;
        }
        if (args.length == 2 && args[0].equals("--preferences")) {
            Preferences settings = preferences(Path.of(args[1]));
            try (Application app = settings.application()) {
                app.root().invalidate();
                settings.run(new JLineBackend(false, Palette.RGB, true).open());
            }
            return;
        }
        CounterApplication.run(new Counter(), new JLineBackend(false, Palette.RGB, true).open());
    }
}
