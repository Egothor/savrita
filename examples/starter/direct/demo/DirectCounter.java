/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.StatusBar;

/**
 * Starts the desktop using explicit command placements.
 */
public final class DirectCounter {
    private DirectCounter() {}

    private int count;

    private Application create(Locale locale) {
        Messages captions = Messages.load(DirectCounter.class, "demo.messages", locale);
        Command add = new Command("add", captions.text("counter.add"), () -> true, () -> count++);
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", captions.text("counter.menu"), 0, "", false)),
                List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU,
                                "count", 0, false, false),
                        new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS,
                                "", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false)), layout,
                Messages.forLocale(locale));
        Application app = Application.desktop("Counter", "Count accepted entries", actions,
                ThemeCatalogue.builtIns(), List.of(new StatusBar.Text("total", () -> " | Total " + count)));
        app.root().own(app.root().observeCommands(event -> {
            if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
                app.root().invalidate();
            }
        }));
        return app;
    }

    /**
     * Runs the counter in the current terminal until exit.
     *
     * @param args optional language tag
     * @throws IOException if terminal access fails
     */
    public static void main(String[] args) throws IOException {
        Locale locale = args.length == 0 ? Locale.ENGLISH : Locale.forLanguageTag(args[0]);
        try (Application app = new DirectCounter().create(locale)) {
            app.run(new JLineBackend(false, Palette.RGB, true).open());
        }
    }
}
