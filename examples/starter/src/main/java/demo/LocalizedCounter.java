/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package demo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.UiOptions;

/**
 * Demonstrates explicit startup labels, a shortcut override and an optional
 * local stylesheet without recompiling the application.
 */
public final class LocalizedCounter {
    private LocalizedCounter() {}

    static Application create(Locale locale, Path path) throws IOException {
        Messages captions = Messages.load(LocalizedCounter.class, "demo.messages", locale);
        ThemeCatalogue catalogue = ThemeCatalogue.builtIns();
        if (path != null) {
            catalogue = catalogue.withFile("imported", "Imported", path);
        }
        UiOptions settings = new UiOptions(captions.labels(), Map.of("add", FunctionKey.F3),
                Messages.forLocale(locale), catalogue);
        Application app = CounterApplication.create(new Counter(settings), settings);
        if (path != null) {
            app.selectTheme("imported");
        }
        return app;
    }

    /**
     * Opens the explicitly selected language and optional theme in a terminal.
     *
     * @param args language tag followed by an optional user-selected CSS path
     * @throws IOException for an unreadable stylesheet or terminal failure
     * @throws IllegalArgumentException for an invalid stylesheet
     */
    public static void main(String[] args) throws IOException {
        Locale locale = args.length == 0 ? Locale.ENGLISH : Locale.forLanguageTag(args[0]);
        try (Application app = create(locale, args.length > 1 ? Path.of(args[1]) : null)) {
            app.run(new JLineBackend(false, Palette.RGB, true).open());
        }
    }
}
