/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;

class ScopeQualificationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);
    private static final WindowOptions WINDOW = new WindowOptions("Local", "", new Rect(2, 2, 40, 10),
            "field", false, 8, 4, 80, 24, true, true, true, "actions", Controls.Orientation.HORIZONTAL);
    private final AtomicInteger global = new AtomicInteger();
    private final AtomicInteger local = new AtomicInteger();
    private final AtomicInteger cancelled = new AtomicInteger();
    private final List<Observation.Activation> events = new ArrayList<>();

    private Application desktop() {
        Command action = new Command("global", "Global", () -> true, global::incrementAndGet);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(action, FunctionKey.F8, false)),
                layout("global")).withShortcuts(Map.of("global", "F3"));
        Application app = Application.desktop("Shell", "1", actions, ThemeCatalogue.builtIns(), List.of());
        app.root().own(app.root().observeCommands(events::add));
        return app;
    }

    private static ActionSet.Layout layout(String id) {
        return new ActionSet.Layout(List.of(new ActionSet.Group("group", "Group", 0, "", false)),
                List.of(new ActionSet.Placement(id, ActionSet.Placement.Surface.MENU, "group", 0, false, false),
                        new ActionSet.Placement(id, ActionSet.Placement.Surface.STATUS, "", 0, false, false)));
    }

    private Root.Window localWindow(Root root) {
        Command action = new Command("local", "Local action", () -> !root.activeScope().modal(), local::incrementAndGet);
        Command cancel = new Command("cancel", "Cancel", () -> true, cancelled::incrementAndGet);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(action, FunctionKey.F8, false),
                new ActionSet.Entry(cancel, FunctionKey.NONE, true)), layout("local"));
        assertThrows(IllegalArgumentException.class, () -> actions.withShortcuts(Map.of("cancel", "F4")));
        return actions.withShortcuts(Map.of("local", "F3")).open(root,
                Node.rows("form", Node.leaf("field", Controls.input("Name"))), WINDOW);
    }

    private static Frame paint(Root root) {
        root.updateProfile(PROFILE);
        Frame frame = new Frame(PROFILE);
        root.paint(frame, new Rect(0, 0, PROFILE.columns(), PROFILE.rows()));
        return frame;
    }

    private static void enter(Automation ui) {
        ui.send(new Screen.Input(Screen.Key.ENTER));
    }

    @Test
    void localScopeWinsAndPaletteUsesTheSameAttachedCommand() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            Root.Window window = localWindow(root);
            ui.tick();
            Observation.Target focus = root.focusTarget();
            assertTrue(paint(root).row(23).contains("F3 Local action"));
            ui.send(FunctionKey.F3.input());
            assertEquals(1, local.get());
            assertEquals(0, global.get());
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "global"));
            enter(ui);
            assertTrue(root.activeScope().modal());
            assertEquals(1, events.size());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "action f3"));
            assertTrue(paint(root).row(3).contains("Local action F3"));
            enter(ui);
            assertEquals(2, local.get());
            assertEquals(2, events.size());
            assertEquals("local", events.getLast().commandId());
            assertEquals(focus.scope(), events.getLast().target().scope());
            assertEquals(focus, root.focusTarget());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals(1, cancelled.get());
            window.close();
            ui.send(FunctionKey.F3.input());
            assertEquals(1, global.get());
            root.openMenu("menu");
            ui.tick();
            assertTrue(paint(root).row(1).contains("F3"));
        }
    }

    @Test
    void attachmentReplacementDuringDismissalRejectsTheOldSelection() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            Root.Window origin = localWindow(root);
            ui.tick();
            Observation.Target previous = root.focusTarget();
            Root.Window palette = root.palette();
            assertThrows(IllegalStateException.class, origin::close);
            palette.own(() -> root.replace("form", Node.rows("form", Node.leaf("field", Controls.input("New")))));
            enter(ui);
            assertEquals(0, local.get());
            assertEquals(0, global.get());
            assertTrue(events.isEmpty());
            assertFalse(palette.open());
            assertEquals("field", root.focused());
            assertNotEquals(previous.generation(), root.focusTarget().generation());
            assertEquals(previous.scope(), root.activeScope());
            ui.send(FunctionKey.F3.input());
            assertEquals(0, local.get());
        }
    }

    @Test
    void closingOwnerRetiresOpenPaletteWithoutAnyActivation() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            Root root = app.root();
            Root.Window origin = localWindow(root);
            ui.tick();
            Root.Window palette = root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "local"));
            app.close();
            assertFalse(origin.open());
            assertFalse(palette.open());
            assertThrows(IllegalStateException.class, () -> root.handle(new Screen.Input(Screen.Key.ENTER)));
            assertEquals(0, local.get());
            assertEquals(0, global.get());
            assertTrue(events.isEmpty());
        }
    }

    @Test
    void ordinaryAndConfidentialTextCannotBecomeShortcutInput() {
        try (Application app = desktop(); Automation ui = new Automation(PROFILE, app.root())) {
            Controls.Field ordinary = Controls.input("Name");
            Controls.Field secret = Controls.password("Token");
            Root root = app.root();
            root.open(Node.rows("fields", Node.leaf("ordinary", ordinary), Node.leaf("secret", secret)),
                    "ordinary", new Rect(2, 2, 34, 8), false);
            ui.send(new Screen.Input(Screen.Key.TEXT, "i"));
            assertEquals("i", ordinary.value());
            ui.send(new Screen.Input(Screen.Key.NEXT));
            char[] text = {'i'};
            try {
                ui.sendSecret(text);
                assertEquals(0, global.get());
                assertTrue(events.isEmpty());
                assertTrue(root.confidentialFocus());
            } finally {
                Arrays.fill(text, '\0');
            }
            ui.send(FunctionKey.F3.input());
            assertEquals(1, global.get());
            assertEquals(1, events.size());
        }
    }
}
