/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import java.io.IOException;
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
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.UiOptions;

/**
 * Counts entries and observes completed additions independently.
 */
@SavritaApplication(start = "ready", name = "Counter", about = "Count accepted entries")
@MenuGroup(id = "count", label = "Count", resource = "counter.menu", order = 0)
public final class Counter {
    private int count;
    private int completed;
    private Application application;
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
    record Options(@Label("counter.name") @Input(label = "Name", required = true, max = 16, trim = true) String name) {}

    @Label("counter.settings")
    @Action(id = "settings", label = "Settings", key = FunctionKey.F9,
            place = {@Place(group = "count", order = 1)})
    void settings() {
        OptionsForm.open(application.root(), options, accepted -> options = accepted, java.util.Map.of(), optionsUi);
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
        count++;
    }

    @StatusText(id = "total", order = 0)
    String total() {
        return " | " + name() + " " + count + " / Added " + completed;
    }

    /**
     * Runs the counter in the current terminal until exit.
     *
     * @param args unused command-line arguments
     * @throws IOException if terminal access fails
     */
    public static void main(String[] args) throws IOException {
        CounterApplication.run(new Counter(), new JLineBackend(false, Palette.RGB, true).open());
    }
}
