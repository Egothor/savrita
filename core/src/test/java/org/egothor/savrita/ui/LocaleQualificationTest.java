/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;

class LocaleQualificationTest {
    private static final Locale CZECH = Locale.forLanguageTag("cs-CZ");
    private static final String CAPTION = "Český 中 e\u0301 — delší popisek nabídky";
    private static final Screen.Profile NARROW = new Screen.Profile(34, 13, false, Palette.RGB, true);

    private static Application desktop(Locale locale, AtomicInteger calls) {
        Command command = new Command("local", CAPTION, () -> true, calls::incrementAndGet);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(command, FunctionKey.F8, false)),
                new ActionSet.Layout(List.of(new ActionSet.Group("group", "Příkazy", 0, "", false)),
                        List.of(new ActionSet.Placement("local", ActionSet.Placement.Surface.MENU,
                                "group", 0, false, false))), Messages.forLocale(locale));
        return Application.desktop("Test", "1", actions, ThemeCatalogue.builtIns(), List.of());
    }

    private static String rows(Root root) {
        root.updateProfile(NARROW);
        Frame frame = new Frame(NARROW);
        root.paint(frame, new Rect(0, 0, NARROW.columns(), NARROW.rows()));
        StringBuilder text = new StringBuilder();
        for (int row = 0; row < NARROW.rows(); row++) {
            String line = frame.row(row);
            assertFalse(line.contains("\033"));
            text.append(line).append('\n');
        }
        return text.toString();
    }

    @Test
    void independentNarrowMenusDialogsAndPaletteUseTheSelectedLocale() {
        AtomicInteger calls = new AtomicInteger();
        try (Application cs = desktop(CZECH, calls); Application en = desktop(Locale.ENGLISH, calls);
             Automation ui = new Automation(NARROW, cs.root()); Automation other = new Automation(NARROW, en.root())) {
            Root root = cs.root();
            root.openSystemMenu("system");
            ui.tick();
            assertTrue(rows(root).contains("O aplikaci"));
            en.root().openSystemMenu("system");
            other.tick();
            assertTrue(rows(en.root()).contains("About"));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            root.openMenu("menu");
            ui.tick();
            assertTrue(rows(root).contains("Český"));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            root.palette();
            ui.send(new Screen.Input(Screen.Key.TEXT, "český"));
            String palette = rows(root);
            assertTrue(palette.contains("Hledat"));
            assertTrue(palette.contains("中·"));
            assertTrue(palette.contains("e\u0301"));
            assertEquals(2, Cells.width("中", false));
            assertEquals(1, Cells.width("e\u0301", false));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            root.message(new Rect(1, 1, 32, 6), "Český údaj", true);
            ui.tick();
            assertTrue(rows(root).contains("Chyba"));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertFalse(root.activeScope().modal());
            assertTrue(rows(en.root()).contains("About"));
        }
    }

    @Test
    void parentDirectoryHintUsesTheSessionLanguage() {
        try (Resources data = new Resources("picker");
             FilePicker picker = new FilePicker(data, "root", "Dokumenty", (query, context) ->
                     Source.Work.direct(CompletableFuture.completedFuture(query.equals("root")
                             ? List.of(new FilePicker.Entry("Složka", "child", true)) : List.of())), entry -> {});
             Application app = Application.canvas(Node.leaf("files", picker), "files");
             Automation ui = new Automation(NARROW, data, app.root(), Automation.Capture.INTERNAL)) {
            picker.messages(Messages.forLocale(CZECH));
            assertTrue(ui.settle(2000));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertTrue(ui.settle(2000));
            assertTrue(rows(app.root()).contains("Backspace nahoru"));
        }
    }

    @Test
    void narrowFormAndErrorDisclosureRetainValidationAndData() {
        try (Application app = desktop(CZECH, new AtomicInteger()); Automation ui = new Automation(NARROW, app.root())) {
            Root root = app.root();
            Controls.Field name = Controls.input("Jméno");
            InputForm rules = new InputForm().field("name", name, InputForm.required(12));
            List<String> accepted = new java.util.ArrayList<>();
            new Draft<>(root, "Nastavení", 32, 9,
                    List.of(new Draft.Part(Node.leaf("name", name).size(2, 2, 0), "", "", null, null)),
                    rules, name::value, value -> List.of(), accepted::add);
            ui.send(FunctionKey.F8.input());
            assertTrue(rows(root).contains("Zadejte 1 až 12"));
            assertEquals("name", root.focused());
            ui.send(new Screen.Input(Screen.Key.TEXT, "中e\u0301"));
            ui.send(FunctionKey.F8.input());
            assertTrue(rows(root).contains("Potvrdit"));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals(List.of("中e\u0301"), accepted);
            root.error(new Rect(0, 0, 34, 12), "Kategorie", new ErrorDisplay("Souhrn", "Popis"));
            ui.tick();
            assertTrue(rows(root).contains("Chyba"));
            assertTrue(rows(root).contains("Podrobnosti"));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            DatePicker calendar = new DatePicker(LocalDate.of(2026, 12, 30));
            calendar.locale(CZECH);
            root.open(Node.leaf("calendar", calendar), "calendar", new Rect(0, 0, 34, 12), false);
            ui.tick();
            assertTrue(rows(root).contains(java.time.DayOfWeek.MONDAY.getDisplayName(
                    java.time.format.TextStyle.SHORT, CZECH)));
        }
    }
}
