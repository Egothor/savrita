/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;

class AdoptionTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    private static ActionSet actions(AtomicInteger calls) {
        Command add = new Command("add", "Add entry", () -> true, calls::incrementAndGet);
        Command off = new Command("off", "Disabled", () -> false, calls::incrementAndGet);
        Command secret = new Command("private", "Private", () -> true, calls::incrementAndGet);
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("group", "Group", 0, "", false)),
                List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU, "group", 0, false, false),
                        new ActionSet.Placement("off", ActionSet.Placement.Surface.MENU, "group", 1, false, false),
                        new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS, "", 0, false, false)));
        return new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false),
                new ActionSet.Entry(off, FunctionKey.F9, false),
                new ActionSet.Entry(secret, FunctionKey.NONE, false)), layout);
    }

    @Test
    void startupOverridesAreAtomicAndHintsFollowRouting() {
        AtomicInteger calls = new AtomicInteger();
        ActionSet original = actions(calls);
        for (String key : List.of("F9", "F2", "F21", "NONE", "alt-a")) {
            assertThrows(IllegalArgumentException.class, () -> original.withShortcuts(Map.of("add", key)));
        }
        assertThrows(IllegalArgumentException.class, () -> original.withShortcuts(Map.of("other", "F3")));
        ActionSet changed = original.withShortcuts(Map.of("add", "F3"));
        assertEquals("F8", original.shortcuts().label(original.command("add")));
        assertEquals(FunctionKey.F3, changed.statusItems().getFirst().key());
        assertEquals(2, changed.discoverable().size());
        try (Application app = Application.desktop("Test", "1", changed, ThemeCatalogue.builtIns(), List.of());
             Automation ui = new Automation(PROFILE, app.root())) {
            ui.send(FunctionKey.F8.input());
            assertEquals(0, calls.get());
            ui.send(FunctionKey.F3.input());
            assertEquals(1, calls.get());
            app.root().message(new Rect(1, 1, 25, 6), "Modal", false);
            ui.send(FunctionKey.F3.input());
            assertEquals(1, calls.get());
            assertThrows(IllegalStateException.class, app.root()::palette);
        }
    }

    @Test
    void paletteSearchRestoresFocusAndRejectsInterveningModal() {
        AtomicInteger calls = new AtomicInteger();
        List<Observation.Activation> events = new ArrayList<>();
        try (Application app = Application.desktop("Test", "1", actions(calls), ThemeCatalogue.builtIns(), List.of());
             Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            root.own(root.observeCommands(events::add));
            Observation.Target before = root.focusTarget();
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "entry ADD"));
            ui.resize(60, 16);
            assertEquals(0, calls.get());
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            assertEquals(1, events.size());
            assertEquals(before, root.focusTarget());
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "disabled"));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            root.palette();
            root.message(new Rect(1, 1, 30, 6), "Modal", false);
            ui.send(new Screen.Input(Screen.Key.ENTER));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            assertEquals(before, root.focusTarget());
        }
    }

    @Test
    void pointerChoosesOneAvailableResultAndHiddenMenuEntryCannotRun() {
        AtomicInteger calls = new AtomicInteger();
        try (Application app = Application.desktop("Test", "1", actions(calls), ThemeCatalogue.builtIns(), List.of());
             Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            root.palette();
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.CLICK, 5, 3));
            ui.send(new Screen.Input(Screen.Key.RELEASE, 5, 3));
            assertEquals(1, calls.get());
            app.menu().enabled("add", false);
            root.palette();
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
        }
    }

    @Test
    void suggestionsKeepRetirementChargedAndCommitOnlyExplicitly() throws InterruptedException {
        CompletableFuture<List<String>> old = new CompletableFuture<>();
        CountDownLatch started = new CountDownLatch(1);
        try (Resources resources = new Resources("suggestions")) {
            Controls.Choice field = Controls.combo("Search", List.of("Initial"), true).suggest(resources,
                    (query, context) -> {
                        if (query.equals("a")) {
                            started.countDown();
                            return Source.Work.direct(old);
                        }
                        return Source.Work.direct(CompletableFuture.completedFuture(List.of("Abacus", "About")));
                    });
            field.value("");
            try (Application app = Application.canvas(Node.leaf("query", field), "query");
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                ui.send(new Screen.Input(Screen.Key.TEXT, "a"));
                assertTrue(started.await(2, TimeUnit.SECONDS));
                ui.send(new Screen.Input(Screen.Key.TEXT, "b"));
                assertEquals(2, resources.metrics().active());
                old.complete(List.of("Stale"));
                assertTrue(ui.settle(2000));
                assertEquals("ab", field.value());
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(field.opened());
                assertEquals("Abacus", field.highlight());
                ui.send(new Screen.Input(Screen.Key.DOWN));
                assertEquals("ab", field.value());
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertEquals("About", field.value());
                assertFalse(field.opened());
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(field.opened());
                resources.scope("other");
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertFalse(field.opened());
                assertEquals("About", field.value());
            }
        }
    }

    @Test
    void emptyAndInvalidSuggestionsCannotCommitPlaceholders() {
        try (Resources resources = new Resources("empty")) {
            Controls.Choice field = Controls.combo("Search", List.of("Initial"), true);
            field.value("");
            field.suggest(resources, (query, context) -> Source.Work.direct(CompletableFuture.completedFuture(
                    query.equals("a") ? List.of() : List.of("bad\nvalue"))));
            try (Application app = Application.canvas(Node.leaf("query", field), "query");
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                ui.send(new Screen.Input(Screen.Key.TEXT, "a"));
                assertTrue(ui.settle(2000));
                assertThrows(IllegalStateException.class, () -> field.select(0));
                ui.send(new Screen.Input(Screen.Key.TEXT, "b"));
                assertTrue(ui.settle(2000));
                assertThrows(IllegalStateException.class, () -> field.select(0));
                assertEquals("ab", field.value());
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                assertFalse(field.opened());
            }
        }
    }

    @Test
    void explicitLocaleUsesLanguageThenEnglishAndKeepsLiteralCaptions() {
        Messages cs = Messages.forLocale(Locale.forLanguageTag("cs-CZ"));
        assertEquals("Ukončit", cs.text("system.exit"));
        assertEquals("Exit", Messages.forLocale(Locale.JAPAN).text("system.exit"));
        assertEquals("Zadejte 1 až 12 znaků", cs.format("validation.required", 12));
        assertEquals("Literal", new UiOptions(Map.of(), Map.of(), cs).text("", "Literal"));
    }
}
