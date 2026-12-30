/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.designer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Locale;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DesignerLocaleTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(38, 17, false, Palette.RGB, true);

    private static String text(Root root) {
        root.updateProfile(PROFILE);
        Frame frame = new Frame(PROFILE);
        root.paint(frame, new Rect(0, 0, PROFILE.columns(), PROFILE.rows()));
        StringBuilder text = new StringBuilder();
        for (int row = 0; row < PROFILE.rows(); row++) {
            text.append(frame.row(row)).append('\n');
        }
        return text.toString();
    }

    @Test
    void narrowCzechEditorRoleAndPreviewAcceptMouseAndRestoreFocus(@TempDir Path grant) {
        try (Resources resources = new Resources("locale")) {
            Designer designer = new Designer(grant, Locale.forLanguageTag("cs-CZ"), resources);
            try (Application app = designer.application;
                 Automation ui = new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL)) {
                Root root = app.root();
                assertTrue(text(root).contains("Návrhář motivů"));
                String draft = designer.editor.text();
                ui.send(FunctionKey.F8.input());
                assertTrue(text(root).contains("Upravit roli"));
                assertTrue(text(root).contains("Popředí"));
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                ui.send(FunctionKey.F9.input());
                String before = text(root);
                assertTrue(before.contains("Náhled"));
                assertTrue(before.contains("Povinné"));
                ui.send(new Screen.Input(Screen.Key.CLICK, 5, 6));
                ui.send(new Screen.Input(Screen.Key.RELEASE, 5, 6));
                assertEquals("checked", root.focused());
                assertNotEquals(before, text(root));
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                assertEquals("css", root.focused());
                assertEquals(draft, designer.editor.text());
                assertFalse(designer.editor.dirty());
                ui.send(FunctionKey.F4.input());
                assertTrue(ui.settle(3000));
                assertTrue(text(root).contains("Uložit jako"));
                ui.send(new Screen.Input(Screen.Key.ESCAPE));
                assertEquals(draft, designer.editor.text());
            }
        }
    }
}
