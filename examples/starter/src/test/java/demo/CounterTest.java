/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Messages;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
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
        assertEquals("Cou~nt", partial.text("counter.menu"));
        Counter counter = new Counter(options);
        Screen.Profile profile = new Screen.Profile(80, 24, false, Palette.RGB, true);
        try (Application app = CounterApplication.create(counter, options);
             Automation ui = new Automation(profile, app.root())) {
            assertEquals("Přidat", app.actions().command("add").label());
            assertEquals("F3", app.actions().shortcuts().label(app.actions().command("add")));
            ui.send(FunctionKey.F8.input());
            assertEquals(0, counter.count());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "v"));
            assertEquals("reset", app.menu().highlighted().orElseThrow().id());
            Frame frame = new Frame(profile);
            Rect screen = new Rect(0, 0, 80, 24);
            app.root().paint(frame, screen);
            assertTrue(frame.row(3).contains("Vynulování"), frame.row(3));
            assertTrue(frame.ink(frame.row(3).indexOf("Vynulování"), 3).reverse());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(0, counter.count());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("button", app.root().focused());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "p"));
            assertEquals("add", app.menu().highlighted().orElseThrow().id());
            app.root().paint(frame, screen);
            assertTrue(frame.row(1).contains("F3"), frame.row(1));
            int column = frame.row(1).indexOf("Počítání");
            assertNotEquals(frame.ink(column, 1), frame.ink(column + 1, 1));
            assertFalse(frame.row(1).contains("~"));
            assertFalse(frame.row(1).contains("Alt+"));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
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
    void rejectsCollisionsAfterBundleFallback() {
        Messages partial = Messages.load(Counter.class, "demo.messages", Locale.CANADA_FRENCH);
        Map<String, String> labels = new java.util.HashMap<>(partial.labels());
        labels.put("counter.resetGroup", "~Nouveau");
        UiOptions options = new UiOptions(labels, Map.of(), Messages.forLocale(Locale.CANADA_FRENCH));
        assertThrows(IllegalArgumentException.class, () -> CounterApplication.create(new Counter(options), options));
        UiOptions fallback = new UiOptions(partial.labels(), Map.of(), Messages.forLocale(Locale.CANADA_FRENCH));
        try (Application app = CounterApplication.create(new Counter(fallback), fallback)) {
            assertEquals(Map.of("count", 'n', "reset", 'e'), app.bindings().headings());
            assertEquals("Ajouter", app.actions().command("add").label());
        }
    }

    @Test
    void swapsLocalizedBindingsWithoutReplacingCommandsOrListeners() {
        Locale locale = Locale.forLanguageTag("cs-CZ");
        Messages labels = Messages.load(Counter.class, "demo.messages", locale);
        UiOptions options = new UiOptions(labels.labels(), Map.of("add", FunctionKey.F3),
                Messages.forLocale(locale));
        Counter counter = new Counter(options);
        Screen.Profile profile = new Screen.Profile(40, 12, false, Palette.MONO, false);
        try (Application app = CounterApplication.create(counter, options);
             Automation ui = new Automation(profile, app.root())) {
            Command add = app.actions().command("add");
            ActionSet.Bindings startup = app.bindings();
            assertEquals(FunctionKey.F3, startup.commands().get("add"));
            assertEquals(FunctionKey.F8, app.defaults().commands().get("add"));
            assertEquals(Map.of("count", 'p', "reset", 'v'), startup.headings());
            ActionSet.Bindings swapped = new ActionSet.Bindings(
                    Map.of("add", FunctionKey.F9, "settings", FunctionKey.F3, "reset", FunctionKey.NONE),
                    Map.of("count", 'n', "reset", 'v'));
            app.rebind(swapped);
            assertSame(add, app.actions().command("add"));
            assertThrows(IllegalArgumentException.class, () -> app.rebind(new ActionSet.Bindings(
                    startup.commands(), Map.of("count", 'n', "reset", 'n'))));
            assertEquals(swapped, app.bindings());
            ui.send(FunctionKey.F3.input());
            assertEquals("name", app.root().focused());
            app.rebind(startup);
            assertEquals("name", app.root().focused());
            app.rebind(swapped);
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            app.root().palette();
            assertThrows(IllegalStateException.class, () -> app.rebind(startup));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            ui.send(FunctionKey.F9.input());
            assertEquals(1, counter.completed());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "p"));
            assertFalse(app.menu().opened());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "n"));
            assertSame(add, app.menu().highlighted().orElseThrow());
            Frame frame = new Frame(profile);
            app.root().paint(frame, new Rect(0, 0, 40, 12));
            assertTrue(frame.row(1).contains("F9"), frame.row(1));
            assertTrue(frame.row(11).contains("F9 Přidat"), frame.row(11));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            app.rebind(app.defaults());
            ui.send(FunctionKey.F8.input());
            assertEquals(2, counter.count());
            assertEquals(2, counter.completed());
            assertEquals('p', app.bindings().headings().get("count"));
        }
    }

    @Test
    void repeatsSemanticScenarioAcrossProfiles() {
        Screen.Profile wide = new Screen.Profile(80, 24, false, Palette.RGB, true);
        Screen.Profile narrow = new Screen.Profile(56, 16, true, Palette.MONO, true);
        List<String> expected = List.of("add", "add", "invalid", "commit", "cancel");
        assertEquals(expected, scenario(wide));
        assertEquals(expected, scenario(narrow));
        assertEquals(expected, scenario(wide));
    }

    private List<String> scenario(Screen.Profile profile) {
        Counter counter = new Counter();
        List<String> events = new ArrayList<>();
        try (Application app = CounterApplication.create(counter);
             Automation ui = new Automation(profile, app.root())) {
            Command add = app.actions().command("add");
            app.root().own(app.root().observeCommands(event -> {
                if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
                    events.add(event.commandId());
                }
            }));
            Automation.Selector button = ui.selectCurrent("button");
            assertTrue(ui.inspect(button).focused(), "button focus");
            assertEquals(Automation.Status.SENT, ui.activate(button));
            assertEquals(1, counter.count());
            assertEquals(1, counter.completed());
            ui.resize(profile.columns() - 4, profile.rows() - 2);
            app.root().activeWindow().orElseThrow().place(new Rect(profile.columns() / 3, 3, 20, 5));
            ui.tick();
            assertTrue(ui.inspect(button).visible(), "button after resize");
            assertEquals(Automation.Status.SENT, ui.click(button));
            assertSame(add, app.actions().command("add"));
            assertEquals(2, counter.count());
            assertEquals(2, counter.completed());

            ui.send(FunctionKey.F9.input());
            Automation.Selector name = ui.selectCurrent("name");
            assertEquals(Automation.Status.WRONG_SCOPE, ui.click(button));
            assertTrue(ui.inspect(name).focused(), "name focus");
            assertEquals(Automation.Status.SENT, ui.next(name));
            assertFalse(ui.inspect(name).focused(), "next field");
            ui.send(new Screen.Input(Screen.Key.PREVIOUS));
            assertTrue(ui.inspect(name).focused(), "previous field");
            ui.send(new Screen.Input(Screen.Key.HOME));
            ui.send(new Screen.Input(Screen.Key.DELETE));
            ui.send(FunctionKey.F8.input());
            assertTrue(ui.inspect(name).focused(), "validation retains focus");
            assertEquals("A", counter.name(), "validation preserves model");
            events.add("invalid");
            ui.send(new Screen.Input(Screen.Key.TEXT, "Books"));
            ui.send(FunctionKey.F8.input());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals("Books", counter.name(), "commit");
            events.add("commit");
            ui.send(FunctionKey.F9.input());
            Automation.Selector draft = ui.selectCurrent("name");
            assertTrue(ui.inspect(draft).focused());
            ui.send(new Screen.Input(Screen.Key.TEXT, "X"));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("Books", counter.name(), "cancel");
            assertTrue(ui.inspect(button).focused());
            assertEquals(Automation.Status.RETIRED, ui.inspect(draft).status());
            assertTrue(ui.settle(0), "local session did not settle");
            events.add("cancel");
            return List.copyOf(events);
        }
    }

    @Test
    void guideOpensSeparatelyAndRestoresCounterFocusOnClose() {
        Screen.Profile profile = new Screen.Profile(80, 24, false, Palette.RGB, true);
        Counter counter = new Counter();
        try (Application app = CounterApplication.create(counter);
             Automation ui = new Automation(profile, app.root())) {
            int initial = app.root().windows();
            GuideWindow.open(app.root(), new Guide());
            ui.tick();
            assertEquals(initial + 1, app.root().windows());
            assertEquals("guide", app.root().focused());
            Frame frame = new Frame(profile);
            app.root().paint(frame, new Rect(0, 0, 80, 24));
            assertTrue(frame.row(3).contains("F8 adds an entry."));
            app.root().activeWindow().orElseThrow().close();
            ui.tick();
            assertEquals(initial, app.root().windows());
            assertEquals("button", app.root().focused());
            ui.send(FunctionKey.F8.input());
            assertEquals(1, counter.completed());
        }
    }

    @Test
    void pendingWorkExceedsZeroDeadline() {
        Resources data = new Resources("counter");
        Screen.Profile profile = new Screen.Profile(56, 16, true, Palette.MONO, false);
        try (Application app = CounterApplication.create(new Counter());
             Automation ui = new Automation(profile, data, app.root(), Automation.Capture.DISABLED)) {
            assertTrue(data.post(() -> data.post(app.root()::invalidate)));
            assertFalse(ui.settle(0), "one pending post must remain");
            assertTrue(ui.settle(0), "second turn must finish the post");
        }
    }

    @Test
    void refusesInaccessibleAndAmbiguousTargets() {
        Screen.Profile profile = new Screen.Profile(56, 16, true, Palette.MONO, false);
        try (Application app = CounterApplication.create(new Counter());
             Automation ui = new Automation(profile, app.root())) {
            Automation.Selector button = ui.selectCurrent("button");
            assertEquals(Automation.Status.UNSUPPORTED, ui.click(button));
            assertEquals(Automation.Status.MISSING, ui.activate(ui.selectCurrent("missing")));
            app.root().enabled("button", false);
            ui.tick();
            assertEquals(Automation.Status.DISABLED, ui.activate(button));
            Node duplicate = Node.rows("pair", Node.leaf("same", Controls.input("A")),
                    Node.leaf("same", Controls.input("B")));
            assertThrows(IllegalArgumentException.class,
                    () -> app.root().open(duplicate, "same", new Rect(0, 0, 20, 5), false));
        }
    }

    @Test
    void routesActionsAndCommitsOnlyConfirmedNames() {
        Counter counter = new Counter();
        Screen.Profile profile = new Screen.Profile(80, 24, false, Palette.RGB, true);
        try (Application app = CounterApplication.create(counter);
             Automation ui = new Automation(profile, app.root())) {
            Automation.Selector button = ui.selectCurrent("button");
            ui.resize(70, 20);
            assertTrue(ui.inspect(button).focused());
            assertEquals(Automation.Status.SENT, ui.activate(button));
            assertEquals(1, counter.count());
            assertEquals(1, counter.completed());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "n"));
            assertEquals(1, counter.count());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(2, counter.count());
            assertEquals(2, counter.completed());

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
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "e"));
            assertEquals(2, counter.count());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(0, counter.count());
            assertEquals(2, counter.completed());
            AtomicBoolean exited = new AtomicBoolean();
            app.onExit(request -> exited.set(request.complete()));
            ui.send(FunctionKey.F2.input());
            assertTrue(exited.get());
        }
    }
}
