/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;

class BindingTransactionTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(40, 12, true, Palette.MONO, false);
    private static final Screen.Input ESCAPE = new Screen.Input(Screen.Key.ESCAPE);
    private static final ActionSet.Bindings SWAP = new ActionSet.Bindings(
            Map.of("add", FunctionKey.F9, "reset", FunctionKey.F3), Map.of("count", 'e', "clear", 'n'));

    private final AtomicInteger additions = new AtomicInteger();
    private final AtomicInteger resets = new AtomicInteger();
    private final Command add = new Command("add", "Add", () -> true, additions::incrementAndGet);
    private final Command reset = new Command("reset", "Reset", () -> additions.get() > 0, resets::incrementAndGet);

    private Application desktop() {
        ActionSet.Layout layout = new ActionSet.Layout(List.of(
                new ActionSet.Group("count", "~New entries", 0, "", false),
                new ActionSet.Group("clear", "R~enew", 1, "", false)), List.of(
                new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU, "count", 0, false, false),
                new ActionSet.Placement("reset", ActionSet.Placement.Surface.MENU, "clear", 0, false, false),
                new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS, "", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false),
                new ActionSet.Entry(reset, FunctionKey.F9, false)), layout);
        return Application.desktop("Test", "1", actions.withShortcuts(Map.of("add", "F3")),
                ThemeCatalogue.builtIns(), List.of());
    }

    private static Frame paint(Root root) {
        root.updateProfile(PROFILE);
        Frame frame = new Frame(PROFILE);
        root.paint(frame, new Rect(0, 0, 40, 12));
        return frame;
    }

    private static Screen.Input alt(String letter) {
        return new Screen.Input(Screen.Key.MNEMONIC, letter);
    }

    @Test
    void swapsBeforeNextDispatchAndRestoresDeclaredDefaults() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            ActionSet.Bindings startup = app.bindings();
            Observation.Target focus = root.focusTarget();
            Controls.Menu menu = app.menu();
            StatusBar line = app.statusBar();
            AtomicInteger changes = new AtomicInteger();
            root.own(line.observeLine(event -> changes.incrementAndGet()));
            ui.tick();
            int initial = changes.get();
            app.rebind(SWAP);
            root.handle(FunctionKey.F3.input());
            assertEquals(0, additions.get());
            assertEquals(0, resets.get());
            root.handle(alt("c"));
            root.handle(FunctionKey.F3.input());
            assertEquals(1, additions.get());
            assertEquals(1, resets.get());
            assertEquals(focus, root.focusTarget());
            assertSame(menu, app.menu());
            assertSame(line, app.statusBar());
            assertSame(add, app.actions().command("add"));
            String status = paint(root).row(11);
            assertTrue(status.contains("F9 Add"), status);
            assertEquals(initial + 1, changes.get());
            app.rebind(new ActionSet.Bindings(SWAP.commands(), SWAP.headings()));
            ui.tick();
            assertEquals(initial + 1, changes.get());
            ui.send(alt("e"));
            Frame frame = paint(root);
            String row = frame.row(1);
            assertTrue(row.contains("F9"), row);
            int start = row.indexOf("New entries");
            assertNotEquals(frame.ink(start, 1), frame.ink(start + 1, 1));
            assertEquals("add", menu.highlighted().orElseThrow().id());
            assertThrows(IllegalStateException.class, () -> app.rebind(startup));
            ui.send(ESCAPE);
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "add f9"));
            String result = paint(root).row(3);
            assertTrue(result.contains("Add F9"), result);
            assertThrows(IllegalStateException.class, () -> app.rebind(startup));
            ui.send(ESCAPE);
            app.rebind(new ActionSet.Bindings(Map.of("add", FunctionKey.NONE, "reset", FunctionKey.F3),
                    Map.of("count", '\0', "clear", 'n')));
            ui.send(alt("e"));
            assertFalse(menu.opened());
            ui.send(FunctionKey.F9.input());
            assertEquals(1, additions.get());
            assertFalse(paint(root).row(11).contains("Add"));
            app.rebind(startup);
            assertEquals("F3", app.actions().shortcuts().label(add));
            app.rebind(app.defaults());
            assertEquals("F8", app.actions().shortcuts().label(add));
            ui.send(FunctionKey.F8.input());
            assertEquals(2, additions.get());
            ui.send(alt("n"));
            assertEquals("add", menu.highlighted().orElseThrow().id());
        }
    }

    @Test
    void rejectsWholeCandidatesAcrossBothNamespacesAndExternalRoutes() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            app.root().mnemonic('t', reset);
            app.root().mnemonic('h', reset);
            app.rebind(SWAP);
            for (FunctionKey key : List.of(FunctionKey.F1, FunctionKey.F2, FunctionKey.F3,
                    FunctionKey.F5, FunctionKey.F6, FunctionKey.F7)) {
                reject(app, Map.of("add", key, "reset", FunctionKey.F3), SWAP.headings());
            }
            for (char key : "nyzwhsicarxdmG!q".toCharArray()) {
                reject(app, SWAP.commands(), Map.of("count", key, "clear", 'n'));
            }
            reject(app, SWAP.commands(), Map.of("count", 't', "clear", 'n'));
            reject(app, Map.of("stale", FunctionKey.F8, "reset", FunctionKey.F3), SWAP.headings());
            reject(app, Map.of("add", FunctionKey.F8), SWAP.headings());
            reject(app, SWAP.commands(), Map.of("count", 'n', "stale", 'e'));
            reject(app, SWAP.commands(), Map.of());
            Map<String, FunctionKey> excess = new HashMap<>();
            for (int i = 0; i < 129; i++) {
                excess.put("id" + i, FunctionKey.NONE);
            }
            assertThrows(IllegalArgumentException.class, () -> new ActionSet.Bindings(excess, Map.of()));
            assertThrows(IllegalArgumentException.class, () -> new ActionSet.Bindings(
                    Map.of("x".repeat(129), FunctionKey.F3), Map.of()));
            ui.send(FunctionKey.F9.input());
            assertEquals(1, additions.get());
            assertTrue(paint(app.root()).row(11).contains("F9 Add"));
            ui.send(alt("e"));
            assertEquals("add", app.menu().highlighted().orElseThrow().id());
        }
    }

    private static void reject(Application app, Map<String, FunctionKey> commands, Map<String, Character> headings) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> app.rebind(new ActionSet.Bindings(commands, headings)));
        assertFalse(error.getMessage().isBlank());
        assertEquals(SWAP, app.bindings());
    }

    @Test
    void refusesLastStatusShortcutWithoutChangingOtherKeysOrHeadings() {
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", "~New entries", 0, "", false)),
                List.of(new ActionSet.Placement("reset", ActionSet.Placement.Surface.MENU, "count", 0, false, false),
                        new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS, "", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(reset, FunctionKey.F9, false),
                new ActionSet.Entry(add, FunctionKey.F8, false)), layout);
        try (Application app = Application.desktop("Test", "1", actions, ThemeCatalogue.builtIns(), List.of());
             Automation ui = new Automation(PROFILE, app.root())) {
            ActionSet.Bindings startup = app.bindings();
            ActionSet.Bindings proposed = new ActionSet.Bindings(
                    Map.of("reset", FunctionKey.F8, "add", FunctionKey.NONE), Map.of("count", 'e'));
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> app.rebind(proposed));
            assertTrue(error.getMessage().contains("add"));
            assertEquals(startup, app.bindings());
            assertSame(actions, app.actions());
            assertTrue(paint(app.root()).row(11).contains("F8 Add"));
            ui.send(FunctionKey.F8.input());
            assertEquals(1, additions.get());
            assertEquals(0, resets.get());
            ui.send(alt("e"));
            assertFalse(app.menu().opened());
            ui.send(alt("n"));
            assertTrue(paint(app.root()).row(1).contains("F9"));
            ui.send(ESCAPE);
            app.root().palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "add f8"));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(2, additions.get());
            assertEquals(0, resets.get());
        }
    }

    @Test
    void refusesMissingStatusPresentationAndChangedStartupRecoveryKey() {
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", "~New", 0, "", false)),
                List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU, "count", 0, false, false),
                        new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS, "", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false)), layout);
        ActionSet unbound = actions.withOverrides(new UiOptions(Map.of(), Map.of("add", FunctionKey.NONE)));
        try (Application app = Application.events(Node.leaf("text", Controls.input("Name")), "text",
                unbound, List.of())) {
            assertThrows(IllegalStateException.class, () -> app.rebind(app.defaults()));
            assertEquals(FunctionKey.NONE, app.bindings().commands().get("add"));
        }
        ActionSet startup = actions.withOverrides(new UiOptions(Map.of(), Map.of("add", FunctionKey.F2)));
        try (Application app = Application.events(Node.leaf("text", Controls.input("Name")), "text",
                startup, List.of())) {
            assertThrows(IllegalStateException.class, app::bindings);
            assertThrows(IllegalStateException.class, () -> app.rebind(app.defaults()));
            app.root().handle(FunctionKey.F2.input());
            assertEquals(1, additions.get());
        }
    }

    @Test
    void keepsMainHeadingsOutOfContextAndStatusOnlyCommandsOutOfUnboundPalette() {
        ActionSet.Layout layout = new ActionSet.Layout(List.of(
                new ActionSet.Group("main", "~New", 0, "", false),
                new ActionSet.Group("local", "Local", 1, "", true)), List.of(
                new ActionSet.Placement("first", ActionSet.Placement.Surface.MENU, "main", 0, false, false),
                new ActionSet.Placement("reset", ActionSet.Placement.Surface.MENU, "local", 0, false, false),
                new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS, "", 0, false, false)));
        Command first = new Command("first", "First", () -> true, additions::incrementAndGet);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false),
                new ActionSet.Entry(first, FunctionKey.NONE, false),
                new ActionSet.Entry(reset, FunctionKey.F9, false)), layout);
        ActionSet unbound = actions.withOverrides(new UiOptions(Map.of(), Map.of("add", FunctionKey.NONE)));
        assertEquals(List.of(first, reset), unbound.discoverable());
        WindowOptions options = new WindowOptions("Local", "", new Rect(2, 2, 32, 8),
                "field", false, 8, 4, 40, 12, true, true, true, "actions", Controls.Orientation.HORIZONTAL);
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            app.rebind(SWAP);
            Root.Window window = unbound.open(app.root(),
                    Node.rows("form", Node.leaf("field", Controls.input("Name"))), options);
            ui.tick();
            app.root().popup();
            ui.tick();
            Frame frame = paint(app.root());
            assertTrue(java.util.stream.IntStream.range(0, 12).mapToObj(frame::row)
                    .anyMatch(row -> row.contains("Reset")));
            ui.send(ESCAPE);
            window.close();
        }
    }

    @Test
    void usesCellOffsetsAfterCombiningTextAndPreservesCanonicalData() {
        Locale locale = Locale.forLanguageTag("cs-CZ");
        Messages messages = Messages.forLocale(locale);
        String formatted = messages.format("picker.count", 12345);
        LocalDate date = LocalDate.of(2026, 12, 30);
        DatePicker picker = new DatePicker(date);
        picker.locale(locale);
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", "~Po\u0301čítání položek", 0, "", false)),
                List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU, "count", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false)), layout, messages);
        Screen.Profile profile = new Screen.Profile(40, 12, false, Palette.MONO, false);
        try (Application app = Application.events(Node.leaf("calendar", picker), "calendar", actions, List.of());
             Automation ui = new Automation(profile, app.root())) {
            app.rebind(new ActionSet.Bindings(Map.of("add", FunctionKey.F3), Map.of("count", 'n')));
            ui.send(alt("n"));
            Frame frame = new Frame(profile);
            app.root().paint(frame, new Rect(0, 0, 40, 12));
            String row = frame.row(1);
            int start = row.indexOf("Po\u0301čítání");
            assertTrue(start >= 0, row);
            int column = start + 6;
            assertNotEquals(frame.ink(column - 1, 1), frame.ink(column, 1));
            assertEquals(frame.ink(column - 1, 1), frame.ink(column + 1, 1));
            ui.send(ESCAPE);
            assertEquals(date, picker.value());
            assertEquals(formatted, app.actions().messages().format("picker.count", 12345));
            assertEquals(locale, app.actions().messages().locale());
            assertSame(add, app.actions().command("add"));
        }
    }

    @Test
    void refusesRetiredShellAndProtectsRecoveryDuringDispatch() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            ActionSet.Bindings startup = app.bindings();
            AtomicInteger refused = new AtomicInteger();
            root.own(root.observeCommands(event -> {
                if (event.commandId().equals("add")) {
                    try {
                        app.rebind(SWAP);
                    } catch (IllegalStateException expected) {
                        refused.incrementAndGet();
                    }
                }
            }));
            ui.send(FunctionKey.F3.input());
            assertEquals(1, refused.get());
            assertEquals(startup, app.bindings());
            root.enabled("menu", false);
            ui.send(alt("n"));
            assertFalse(app.menu().opened());
            root.enabled("menu", true);
            app.rebind(SWAP);
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertTrue(app.menu().opened());
            ui.send(ESCAPE);
            root.replace("menu", Node.leaf("menu", Controls.label("Replacement")));
            assertThrows(IllegalStateException.class, () -> app.rebind(startup));
            ui.send(alt("n"));
            assertFalse(app.menu().opened());
            assertEquals(SWAP, app.bindings());
            AtomicInteger exits = new AtomicInteger();
            app.onExit(request -> {
                exits.incrementAndGet();
                request.cancel();
            });
            ui.send(FunctionKey.F2.input());
            assertEquals(1, exits.get());
        }
    }

    @Test
    void isolatesSessionsAndProtectsEditorsAndModalOwnership() throws InterruptedException {
        try (Application app = desktop(); Application other = desktop();
             Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread worker = Thread.ofPlatform().start(() -> {
                try {
                    app.rebind(SWAP);
                } catch (IllegalStateException error) {
                    failure.set(error);
                }
            });
            worker.join();
            assertInstanceOf(IllegalStateException.class, failure.get());
            Controls.Field ordinary = Controls.input("Name");
            Controls.Field secret = Controls.password("Secret");
            Root.Window window = root.open(Node.rows("fields", Node.leaf("name", ordinary),
                    Node.leaf("secret", secret)), "name", new Rect(1, 1, 30, 8), false);
            ui.tick();
            Observation.Target origin = root.focusTarget();
            app.rebind(SWAP);
            assertEquals(origin, root.focusTarget());
            assertEquals(FunctionKey.F3, other.bindings().commands().get("add"));
            ui.send(new Screen.Input(Screen.Key.TEXT, "c"));
            assertEquals("c", ordinary.value());
            ui.send(new Screen.Input(Screen.Key.NEXT));
            char[] text = {'c'};
            try {
                ui.sendSecret(text);
                assertTrue(root.confidentialFocus());
                assertEquals(0, additions.get());
            } finally {
                Arrays.fill(text, '\0');
            }
            root.message(new Rect(1, 1, 26, 6), "Modal", false);
            assertThrows(IllegalStateException.class, () -> app.rebind(app.defaults()));
            ui.send(FunctionKey.F9.input());
            assertEquals(0, additions.get());
            ui.send(ESCAPE);
            window.close();
            app.rebind(app.defaults());
            ui.send(FunctionKey.F8.input());
            assertEquals(1, additions.get());
            other.close();
            assertThrows(IllegalStateException.class, () -> other.rebind(SWAP));
        }
    }
}
