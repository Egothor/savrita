/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Preferences.Snapshot;
import org.egothor.savrita.ui.Preferences.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PreferencesTest {
    @TempDir Path directory;

    private static Application desktop(Locale locale) {
        String caption = locale.equals(Locale.ENGLISH) ? "Cou~nt" : "~Počítání";
        Command add = new Command("add", "Add", () -> true, () -> {});
        ActionSet.Layout layout = new ActionSet.Layout(
                List.of(new ActionSet.Group("count", caption, 0, "", false)),
                List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU, "count", 0, false, false)));
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(add, FunctionKey.F8, false)),
                layout, Messages.forLocale(locale));
        return Application.desktop("Test", "1", actions, ThemeCatalogue.builtIns(), List.of());
    }

    private Preferences open(boolean replace) {
        return Preferences.open(directory.resolve("prefs"), "test", "step", 1, replace, PreferencesTest::desktop);
    }

    private static Snapshot choice(int number) {
        return new Snapshot("modernLight", "ascii", Application.Workspace.DARK, "cs",
                Map.of("add", FunctionKey.F3), Map.of("count", 'o'), number);
    }

    private static void finish(Preferences prefs) {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (prefs.status() == Status.SAVING && System.nanoTime() < deadline) {
            prefs.update();
            Thread.yield();
        }
        assertNotEquals(Status.SAVING, prefs.status());
    }

    @Test
    void olderSaveCannotConfirmNewerApplication() throws IOException {
        Preferences prefs = open(true);
        List<Preferences.Change> events = new ArrayList<>();
        Thread owner = Thread.currentThread();
        try (Application app = prefs.application()) {
            prefs.observe(event -> {
                assertEquals(owner, Thread.currentThread());
                events.add(event);
            });
            assertEquals(Status.MISSING, prefs.status());
            prefs.apply(choice(99));
            prefs.apply(choice(99));
            prefs.save();
            prefs.save();
            prefs.apply(choice(0));
            finish(prefs);
            assertTrue(prefs.dirty());
            assertEquals(4, events.size());
            assertEquals(Locale.ENGLISH, app.actions().messages().locale());
            assertEquals(PosixFilePermissions.fromString("rw-------"),
                    Files.getPosixFilePermissions(directory.resolve("prefs")));
            prefs.save();
            finish(prefs);
            assertFalse(prefs.dirty());
            assertEquals(6, events.size());
        }
        assertThrows(IllegalStateException.class, prefs::update);
        Preferences next = open(false);
        try (Application app = next.application()) {
            assertEquals(choice(0), next.applied());
            assertEquals(Locale.forLanguageTag("cs"), app.actions().messages().locale());
            next.apply(next.defaults());
            next.save();
            assertEquals(Status.FAILED, next.status());
            assertTrue(next.dirty());
        }
    }

    @Test
    void invalidChoiceAndModalPreserveOriginal() {
        Preferences prefs = open(true);
        try (Application app = prefs.application()) {
            Snapshot before = prefs.applied();
            assertThrows(IllegalArgumentException.class, () -> prefs.apply(new Snapshot("modernLight", "ascii",
                    Application.Workspace.DARK, "cs", before.commands(), Map.of("count", 'p'), 1)));
            assertThrows(IllegalArgumentException.class, () -> prefs.apply(choice(100)));
            assertThrows(IllegalArgumentException.class, () -> prefs.apply(new Snapshot("gone", "ascii",
                    Application.Workspace.DARK, "cs", before.commands(), Map.of(), 1)));
            Root.Window modal = prefs.dialog();
            assertTrue(app.root().activeScope().modal());
            assertThrows(IllegalStateException.class, () -> prefs.apply(choice(2)));
            assertEquals(before, prefs.applied());
            modal.close();
            prefs.save();
            prefs.cancelSave();
            assertTrue(prefs.dirty());
        }
    }

    @Test
    void collisionsAndInvalidBytesRemainUntouched() throws IOException {
        Path path = directory.resolve("prefs");
        Preferences prefs = open(true);
        try (Application app = prefs.application()) {
            Files.writeString(path, "private");
            assertEquals(Locale.ENGLISH, app.actions().messages().locale());
            prefs.save();
            finish(prefs);
            assertEquals(Status.CONFLICT, prefs.status());
        }
        Preferences invalid = open(true);
        try (Application app = invalid.application()) {
            assertEquals(Status.INVALID, invalid.status());
            assertEquals(app.defaults(), app.bindings());
            invalid.save();
            assertEquals("private", Files.readString(path));
        }
    }

    @Test
    void failuresAndUnknownPublicationPreserveGuardAndUnrelatedFile() throws IOException {
        Path path = directory.resolve("prefs");
        Path other = Files.writeString(directory.resolve("other"), "keep");
        Preferences first = open(true);
        try (Application app = first.application()) {
            first.save();
            finish(first);
            assertEquals(Status.SAVED, first.status());
            assertEquals(app.defaults(), app.bindings());
        }
        String old = Files.readString(path);
        LocalDocumentStore unsupported = new LocalDocumentStore(directory) {
            @Override void publish(Path temp, Path target, boolean replace) throws IOException {
                throw new AtomicMoveNotSupportedException(null, null, "unsupported");
            }
        };
        Preferences denied = Preferences.open(path, "test", "step", 1, true, PreferencesTest::desktop, unsupported);
        try (Application app = denied.application()) {
            denied.apply(choice(2));
            denied.save();
            finish(denied);
            assertEquals(Status.FAILED, denied.status());
            assertEquals(old, Files.readString(path));
            assertEquals(FunctionKey.F3, app.bindings().commands().get("add"));
        }
        LocalDocumentStore ambiguous = new LocalDocumentStore(directory) {
            @Override void afterPublish(Path target) throws IOException {
                throw new IOException("lost acknowledgement");
            }
        };
        Preferences uncertain = Preferences.open(path, "test", "step", 1, true, PreferencesTest::desktop, ambiguous);
        try (Application app = uncertain.application()) {
            uncertain.apply(choice(3));
            uncertain.save();
            finish(uncertain);
            assertEquals(Status.UNKNOWN, uncertain.status());
            uncertain.save();
            assertEquals(Status.UNKNOWN, uncertain.status());
            assertTrue(uncertain.dirty());
            assertEquals(FunctionKey.F3, app.bindings().commands().get("add"));
        }
        assertEquals("keep", Files.readString(other));
        try (java.util.stream.Stream<Path> files = Files.list(directory)) {
            assertEquals(2, files.count());
        }
    }

    @Test
    void migrationAndExactByteLimit() {
        PreferenceFile file = new PreferenceFile("test", "step");
        String v2 = "app=test\nversion=2\nscalar.step=1\ntheme=modernLight\nglyph=ascii\n"
                + "workspace=DARK\nlanguage=cs\nkey.add=F3\nheading.count=o\n";
        assertEquals(choice(1), file.decode(v2.getBytes(java.nio.charset.StandardCharsets.UTF_8), 9));
        String v1 = v2.replace("version=2", "version=1").replace("scalar.step=1\n", "");
        assertEquals(choice(9), file.decode(v1.getBytes(java.nio.charset.StandardCharsets.UTF_8), 9));
        assertEquals(81303, PreferenceFile.LIMIT);
        assertThrows(IllegalArgumentException.class, () -> file.decode(new byte[PreferenceFile.LIMIT + 1], 9));
        assertThrows(IllegalArgumentException.class, () -> file.decode(new byte[]{-1, 10}, 9));
        assertThrows(IllegalArgumentException.class, () ->
                file.decode((v1 + "app=test\n").getBytes(java.nio.charset.StandardCharsets.UTF_8), 9));
    }

    @Test
    void narrowDialogValidatesBeforeOwnerAdoption() throws IOException {
        Preferences prefs = open(true);
        Root root = prefs.application().root();
        try (Automation ui = new Automation(new Screen.Profile(40, 12, true, Palette.MONO, true), root)) {
            prefs.dialog();
            ui.tick();
            assertEquals("theme", root.focused());
            ui.send(new Screen.Input(Screen.Key.END));
            ui.send(new Screen.Input(Screen.Key.TEXT, "x"));
            ui.send(FunctionKey.F8.input());
            prefs.update();
            ui.tick();
            assertTrue(root.activeScope().modal());
            assertEquals(prefs.defaults(), prefs.applied());
            assertFalse(Files.exists(directory.resolve("prefs")));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertFalse(root.activeScope().modal());
        }
    }

    @Test
    void startupOverridesAreDistinctFromDeclaredResetAndSessionsAreIsolated() throws IOException {
        Path path = directory.resolve("first");
        Preferences first = Preferences.open(path, "test", "step", 1, true, locale -> {
            Application app = desktop(locale);
            app.rebind(new ActionSet.Bindings(Map.of("add", FunctionKey.F3), app.bindings().headings()));
            return app;
        });
        Preferences second = open(true);
        try (Application left = first.application(); Application right = second.application()) {
            assertEquals(FunctionKey.F3, left.bindings().commands().get("add"));
            first.apply(first.defaults());
            assertEquals(FunctionKey.F8, left.bindings().commands().get("add"));
            first.apply(choice(5));
            assertEquals(right.defaults(), right.bindings());
            assertEquals(1, second.applied().scalar());
            first.save();
            finish(first);
            assertTrue(Files.exists(path));
            assertFalse(Files.exists(directory.resolve("prefs")));
        }
        Preferences foreign = Preferences.open(path, "other", "step", 1, true, PreferencesTest::desktop);
        try (Application app = foreign.application()) {
            assertEquals(Status.INVALID, foreign.status());
            assertEquals(app.defaults(), app.bindings());
        }
    }

    @Test
    void refusedPathAndOversizedFileCannotBeWritten() throws IOException {
        Path path = directory.resolve("prefs");
        assertThrows(IllegalArgumentException.class, () ->
                Preferences.open(Path.of("prefs"), "test", "step", 1, true, PreferencesTest::desktop));
        Path other = Files.writeString(directory.resolve("other"), "keep");
        Files.createSymbolicLink(path, other);
        Preferences linked = open(true);
        try (Application app = linked.application()) {
            assertEquals(Status.INVALID, linked.status());
            linked.save();
            assertEquals(app.defaults(), app.bindings());
            assertEquals("keep", Files.readString(other));
        }
        Files.delete(path);
        Files.write(path, new byte[PreferenceFile.LIMIT + 1]);
        Preferences oversized = open(true);
        try (Application app = oversized.application()) {
            assertEquals(Status.INVALID, oversized.status());
            oversized.save();
            assertEquals(app.defaults(), app.bindings());
            assertEquals(PreferenceFile.LIMIT + 1, Files.size(path));
        }
    }

    @Test
    void pointerApplyResetCancelAndSupersededSubmission() {
        Preferences prefs = open(true);
        Root root = prefs.application().root();
        try (Automation ui = new Automation(new Screen.Profile(80, 24, false, Palette.RGB, true), root)) {
            prefs.apply(choice(5));
            prefs.dialog();
            ui.tick();
            root.click(6, 16);
            ui.tick();
            root.click(41, 16);
            prefs.update();
            assertEquals(prefs.defaults(), prefs.applied());
            prefs.dialog();
            ui.tick();
            root.click(42, 17);
            assertFalse(root.activeScope().modal());
            prefs.dialog();
            ui.tick();
            ui.send(FunctionKey.F8.input());
            Root.Window other = root.palette();
            prefs.update();
            assertEquals(Status.MISSING, prefs.status());
            other.close();
            prefs.dialog();
            ui.tick();
            assertTrue(root.activeScope().modal());
        }
    }

    @Test
    void stagedFailureAndRetirementNeverDeliverLateConfirmation() throws IOException {
        Path path = directory.resolve("prefs");
        LocalDocumentStore failure = new LocalDocumentStore(directory) {
            @Override void beforePublish(Path stage, Path target) throws IOException {
                Files.writeString(stage, "partial");
                throw new IOException("injected");
            }
        };
        Preferences prefs = Preferences.open(path, "test", "step", 1, true, PreferencesTest::desktop, failure);
        try (Application app = prefs.application()) {
            prefs.save();
            finish(prefs);
            assertEquals(Status.FAILED, prefs.status());
            assertFalse(Files.exists(path));
            assertEquals(app.defaults(), app.bindings());
        }
        List<Preferences.Change> events = new ArrayList<>();
        Preferences retired = open(true);
        try (Application app = retired.application()) {
            retired.observe(events::add);
            retired.save();
            assertEquals(app.defaults(), app.bindings());
        }
        assertThrows(IllegalStateException.class, retired::update);
        assertEquals(1, events.size());
        assertEquals(Status.SAVING, events.getFirst().status());
    }

    @Test
    void exactCommandLimitAndStaleIds() {
        Map<String, FunctionKey> keys = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 128; i++) {
            keys.put("cmd" + i, FunctionKey.NONE);
        }
        Snapshot boundary = new Snapshot("modernDark", "modern", Application.Workspace.LIGHT, "en", keys, Map.of(), 0);
        keys.put("extra", FunctionKey.NONE);
        assertEquals(128, boundary.commands().size());
        assertThrows(IllegalArgumentException.class, () -> new Snapshot("modernDark", "modern",
                Application.Workspace.LIGHT, "en", keys, Map.of(), 0));
        Preferences prefs = open(true);
        try (Application app = prefs.application()) {
            assertThrows(IllegalArgumentException.class, () -> prefs.apply(boundary));
            assertEquals(app.defaults(), app.bindings());
        }
    }

    @Test
    void fullSchemaRoundTripsEveryCodeUnitAtTheByteCeiling() {
        String identity = "a".repeat(64);
        PreferenceFile file = new PreferenceFile(identity, identity);
        Map<String, FunctionKey> keys = new java.util.LinkedHashMap<>();
        Map<String, Character> letters = new java.util.LinkedHashMap<>();
        String prefix = " Ž.\n=\u0000😀" + Character.toString((char) 0xd800);
        for (int i = 0; i < 128; i++) {
            String id = prefix + "x".repeat(127 - prefix.length()) + (char) i;
            keys.put(id, FunctionKey.NONE);
            if (i < 16) {
                letters.put(id, '\0');
            }
        }
        Snapshot full = new Snapshot(identity, "extended", Application.Workspace.MEDIUM, "cs", keys, letters, 99);
        byte[] encoded = file.encode(full);
        assertEquals(full, file.decode(encoded, 1));
        StringBuilder text = new StringBuilder(new String(encoded, java.nio.charset.StandardCharsets.UTF_8));
        for (int i = 0; i < 9; i++) {
            text.append("x.").append(i).append("x".repeat(517)).append('=').append("a".repeat(128)).append('\n');
        }
        assertEquals(PreferenceFile.LIMIT, text.length());
        assertEquals(full, file.decode(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8), 1));
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(identity, "ascii",
                Application.Workspace.DARK, "cs", Map.of("x".repeat(129), FunctionKey.F8), Map.of(), 0));
        assertThrows(IllegalArgumentException.class, () -> new Snapshot(identity, "ascii",
                Application.Workspace.DARK, "cs", Map.of(), Map.of("  ", 'o'), 0));
    }

    private static String largeId(int i) {
        return "cmd. Ž 😀 = " + "x".repeat(113) + String.format(Locale.ROOT, "%03d", i);
    }

    private static ActionSet largeActions(Locale locale, int size) {
        List<ActionSet.Entry> entries = new ArrayList<>();
        List<ActionSet.Placement> placements = new ArrayList<>();
        List<ActionSet.Group> groups = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            String id = largeId(i);
            Command command = new Command(id, "Item " + i, () -> true, () -> {});
            entries.add(new ActionSet.Entry(command, i == 0 ? FunctionKey.F8 : FunctionKey.NONE, false));
            if (i == 0) {
                placements.add(new ActionSet.Placement(id, ActionSet.Placement.Surface.STATUS, "", 0, false, false));
            } else if (i <= 4) {
                String group = "ž.".repeat(63) + "g" + i % 4;
                groups.add(new ActionSet.Group(group, "~" + "befg".charAt(i - 1) + " Group", i, "", false));
                placements.add(new ActionSet.Placement(id, ActionSet.Placement.Surface.MENU, group, 0, false, false));
            }
        }
        return new ActionSet(entries, new ActionSet.Layout(groups, placements), Messages.forLocale(locale));
    }

    private Preferences large(int size, List<Locale> desktops) {
        return Preferences.open(directory.resolve("large" + size), "test", "step", 1, true,
                locale -> largeActions(locale, size), locale -> {
                    desktops.add(locale);
                    return Application.desktop("Test", "1", largeActions(locale, size),
                            ThemeCatalogue.builtIns(), List.of());
                });
    }

    private static void editBinding(Automation ui, Root root, String value) {
        root.focus("binding");
        ui.tick();
        ui.send(new Screen.Input(Screen.Key.END));
        for (int i = 0; i < 4; i++) {
            ui.send(new Screen.Input(Screen.Key.BACKSPACE));
        }
        ui.send(new Screen.Input(Screen.Key.TEXT, value));
    }

    @Test
    void focusedEditorPreservesAllAssignmentsAcrossValidationAndReopen() {
        for (int size : List.of(33, 128)) {
            List<Locale> desktops = new ArrayList<>();
            Preferences prefs = large(size, desktops);
            Root root = prefs.application().root();
            Snapshot saved;
            try (Automation ui = new Automation(new Screen.Profile(40, 12, true, Palette.MONO, true), root)) {
                prefs.dialog();
                ui.tick();
                root.focus("binding-id");
                ui.send(new Screen.Input(Screen.Key.END));
                assertTrue(ui.screenshot().replaceAll("<[^>]+>", "").contains("000"));
                editBinding(ui, root, "NONE");
                root.focus("bindings");
                ui.send(new Screen.Input(Screen.Key.DOWN));
                root.focus("binding-id");
                ui.send(new Screen.Input(Screen.Key.END));
                assertTrue(ui.screenshot().replaceAll("<[^>]+>", "").contains("001"));
                editBinding(ui, root, "F3");
                ui.send(FunctionKey.F8.input());
                prefs.update();
                ui.tick();
                assertTrue(root.activeScope().modal());
                assertEquals(prefs.defaults(), prefs.applied());
                editBinding(ui, root, "F9");
                ui.send(FunctionKey.F8.input());
                prefs.update();
                finish(prefs);
                assertEquals(Status.SAVED, prefs.status());
                saved = prefs.applied();
                assertEquals(size, saved.commands().size());
                assertEquals(FunctionKey.F9, saved.commands().get(largeId(0)));
                assertEquals(FunctionKey.F3, saved.commands().get(largeId(1)));
                assertEquals(128, largeId(0).length());
                root.focus("bindings");
                ui.send(new Screen.Input(Screen.Key.END));
                editBinding(ui, root, "-");
                root.focus("bindings");
                ui.send(new Screen.Input(Screen.Key.UP));
                ui.send(new Screen.Input(Screen.Key.UP));
                ui.send(new Screen.Input(Screen.Key.UP));
                ui.send(new Screen.Input(Screen.Key.UP));
                editBinding(ui, root, "F4");
                ui.send(FunctionKey.F8.input());
                prefs.update();
                finish(prefs);
                assertEquals(Status.SAVED, prefs.status());
                saved = prefs.applied();
                assertEquals(FunctionKey.F4, saved.commands().get(largeId(size - 1)));
                assertEquals(Map.of("ž.".repeat(63) + "g3", '\0'), saved.headings());
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                assertFalse(root.activeScope().modal());
            }
            Preferences reopened = large(size, desktops);
            try (Application app = reopened.application()) {
                assertEquals(saved, reopened.applied());
                assertEquals(saved.commands(), app.bindings().commands());
                assertEquals(saved.headings().get("ž.".repeat(63) + "g3"),
                        app.bindings().headings().get("ž.".repeat(63) + "g3"));
                assertEquals(List.of(Locale.ENGLISH, Locale.ENGLISH), desktops);
            }
        }
    }

    @Test
    void timedSessionRetiresSettings() throws IOException {
        Preferences prefs = open(true);
        prefs.run(new Screen.Timed() {
            @Override public Profile profile() {
                return new Profile(40, 12, true, Palette.MONO);
            }

            @Override public Input read() {
                return new Input(Key.QUIT);
            }

            @Override public Input poll(int timeoutMillis) {
                return read();
            }

            @Override public void write(Frame.Run run) {}

            @Override public void flush() {}

            @Override public void close() {}
        });
        assertThrows(IllegalStateException.class, prefs::application);
    }
}
