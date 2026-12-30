/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.UiOptions;
import org.junit.jupiter.api.Test;

class CounterTest {
    @Test
    void generatedActionsShareLocalizedCommandsAndEffectiveKeys() {
        Locale locale = Locale.forLanguageTag("cs-CZ");
        Messages labels = Messages.load(Counter.class, "demo.messages", locale);
        UiOptions options = new UiOptions(labels.labels(), Map.of("add", FunctionKey.F3),
                Messages.forLocale(locale));
        Messages partial = Messages.load(Counter.class, "demo.messages", Locale.CANADA_FRENCH);
        assertEquals("Ajouter", partial.text("counter.add"));
        assertEquals("Count", partial.text("counter.menu"));
        Counter counter = new Counter(options);
        Screen.Profile profile = new Screen.Profile(80, 24, false, Palette.RGB, true);
        try (Application app = CounterApplication.create(counter, options);
             Automation ui = new Automation(profile, app.root())) {
            assertEquals("Přidat", app.actions().command("add").label());
            assertEquals("F3", app.actions().shortcuts().label(app.actions().command("add")));
            ui.send(FunctionKey.F8.input());
            assertEquals(0, counter.count());
            app.root().palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "přidat"));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, counter.completed());
            ui.send(FunctionKey.F3.input());
            assertEquals(2, counter.count());
            assertEquals(2, counter.completed());
            ui.send(FunctionKey.F9.input());
            assertEquals("name", app.root().focused());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
        }
    }

    @Test
    void routesActionsAndCommitsOnlyConfirmedNames() {
        Counter counter = new Counter();
        Screen.Profile profile = new Screen.Profile(80, 24, false, Palette.RGB, true);
        try (Application app = CounterApplication.create(counter);
             Automation ui = new Automation(profile, app.root())) {
            ui.resize(70, 20);
            assertEquals("button", app.root().focused());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, counter.count());
            assertEquals(1, counter.completed());

            ui.send(FunctionKey.F9.input());
            ui.send(new Screen.Input(Screen.Key.HOME));
            ui.send(new Screen.Input(Screen.Key.DELETE));
            ui.send(FunctionKey.F8.input());
            assertEquals("name", app.root().focused());
            assertEquals("A", counter.name());

            ui.send(new Screen.Input(Screen.Key.TEXT, "Books"));
            ui.send(FunctionKey.F8.input());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals("Books", counter.name());

            ui.send(FunctionKey.F9.input());
            ui.send(new Screen.Input(Screen.Key.TEXT, "X"));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("Books", counter.name());
            assertEquals("button", app.root().focused());
            assertTrue(ui.screenshot().contains("<svg"));
            AtomicBoolean exited = new AtomicBoolean();
            app.onExit(request -> exited.set(request.complete()));
            ui.send(FunctionKey.F2.input());
            assertTrue(exited.get());
        }
    }
}
