/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.designer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.DocumentFiles;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DesignerTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(100, 32, false, Palette.RGB, true);

    @Test
    void previewProfilesAndInvalidDraft(@TempDir Path grant) {
        try (Resources resources = new Resources("preview")) {
            Designer designer = new Designer(grant, Locale.forLanguageTag("cs-CZ"), resources);
            try (Application app = designer.application;
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                Root root = app.root();
                Theme original = root.theme();
                Theme previous = designer.preview;
                assertTrue(designer.editor.insert("invalid"));
                assertFalse(designer.valid);
                assertSame(previous, designer.preview);
                assertTrue(designer.editor.undo());
                for (int index = 0; index < 3; index++) {
                    designer.profile.select(index);
                    ui.send(FunctionKey.F9.input());
                    assertTrue(root.activeScope().modal());
                    assertSame(designer.preview, root.theme());
                    assertEquals(index == 2 ? GlyphSet.ASCII : GlyphSet.MODERN, root.glyphs());
                    ui.resize(54, 18);
                    assertTrue(ui.screenshot().contains("<svg"));
                    ui.send(new Screen.Input(Screen.Key.ESCAPE));
                    assertSame(original, root.theme());
                    ui.resize(100, 32);
                }
                ui.send(FunctionKey.F8.input());
                assertEquals("selector", root.focused());
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(designer.valid);
                assertNotSame(previous, designer.preview);
                assertTrue(designer.editor.dirty());
            }
        }
    }

    @Test
    void savesThroughChooserAndImportsWithoutChangingOriginal(@TempDir Path grant) throws IOException {
        try (Resources resources = new Resources("save")) {
            Designer designer = new Designer(grant, Locale.ENGLISH, resources);
            try (Application app = designer.application;
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                String rule = "\n.button:focus { color: #FFFFFF; background-color: #145073 }\n";
                designer.editor.select(0, 0, 0, 0);
                assertTrue(designer.editor.insert(rule));
                ui.send(FunctionKey.F4.input());
                assertTrue(ui.settle(3000));
                assertEquals("name", app.root().focused());
                ui.send(new Screen.Input(Screen.Key.TEXT, "saved.css"));
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(ui.settle(3000));
                assertEquals(DocumentFiles.Phase.COMMITTED, designer.files.state().phase());
                assertFalse(designer.editor.dirty());
                Path saved = grant.resolve("saved.css");
                ThemeCatalogue base = ThemeCatalogue.builtIns();
                Theme imported = base.withFile("saved", "Saved", saved).entry("saved").create();
                assertEquals(2, base.entries().size());
                assertEquals(designer.editor.text(), imported.source());
                Theme.Node button = new Theme.Node("button", "", "button", Set.of("focus"));
                assertEquals(designer.preview.resolve(button, null), imported.resolve(button, null));
                assertThrows(IllegalArgumentException.class, () -> base.withFile("modernDark", "New", saved));
                Files.writeString(grant.resolve("bad.css"), "bad");
                ui.send(FunctionKey.F3.input());
                assertTrue(ui.settle(3000));
                ui.send(new Screen.Input(Screen.Key.TEXT, "bad.css"));
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(ui.settle(3000));
                assertEquals(DocumentFiles.Phase.FAILED, designer.files.state().phase());
                assertEquals(imported.source(), designer.editor.text());
            }
        }
    }

    @Test
    void refusesOverwriteAndKeepsNewerEdits(@TempDir Path grant) throws IOException {
        Path existing = grant.resolve("existing.css");
        Files.writeString(existing, Theme.modernLight().source());
        try (Resources resources = new Resources("overwrite")) {
            Designer designer = new Designer(grant, Locale.ENGLISH, resources);
            try (Application app = designer.application;
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                designer.editor.insert(".window { color: white }\n");
                ui.send(FunctionKey.F4.input());
                assertTrue(ui.settle(3000));
                ui.send(new Screen.Input(Screen.Key.TEXT, existing.getFileName().toString()));
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(ui.settle(3000));
                assertEquals(DocumentFiles.Phase.OVERWRITE, designer.files.state().phase());
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                assertEquals(Theme.modernLight().source(), Files.readString(existing));
                assertTrue(designer.editor.dirty());
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                ui.send(FunctionKey.F4.input());
                assertTrue(ui.settle(3000));
                ui.send(new Screen.Input(Screen.Key.TEXT, existing.getFileName().toString()));
                ui.send(new Screen.Input(Screen.Key.ENTER));
                assertTrue(ui.settle(3000));
                String written = designer.editor.text();
                ui.send(new Screen.Input(Screen.Key.ENTER));
                designer.editor.insert(".button { color: white }\n");
                assertTrue(ui.settle(3000));
                assertEquals(written, Files.readString(existing));
                assertTrue(designer.editor.dirty());
            }
        }
    }

    @Test
    void rejectsUnsafeThemeInput() {
        assertThrows(IllegalArgumentException.class, () -> Theme.decode(new byte[16385]));
        assertThrows(IllegalArgumentException.class, () -> Theme.decode(new byte[]{(byte) 0xff}));
        assertThrows(IllegalArgumentException.class, () -> Theme.decode(new byte[]{27}));
        assertThrows(IllegalArgumentException.class, () -> new Theme("@import url(x);"));
        assertEquals(Theme.modernDark().source(), new Theme(Theme.modernDark().source()).source());
    }
}
