/*
 * SPDX-License-Identifier: BSD-3-Clause
 *
 * BSD 3-Clause License
 *
 * Copyright (c) 2026, Leo Galambos
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package org.egothor.savrita.example;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContextHelpTest {
    private static final Rect BOX = new Rect(0, 0, 100, 25);
    private static final Screen.Profile PROFILE = new Screen.Profile(100, 25, false, Palette.RGB, true);

    private static Frame paint(Root root) {
        root.updateProfile(PROFILE);
        Frame frame = new Frame(PROFILE);
        root.paint(frame, BOX);
        return frame;
    }

    private static void releaseReferenceForm(Root root) {
        int heading = paint(root).row(1).indexOf("Display");
        assertTrue(heading >= 0);
        root.handle(new Screen.Input(Screen.Key.CLICK, heading, 1));
        root.handle(new Screen.Input(Screen.Key.RELEASE, heading, 1));
        Frame menu = paint(root);
        int row = java.util.stream.IntStream.range(2, BOX.height())
                .filter(y -> menu.row(y).contains("Reference form")).findFirst().orElseThrow();
        int column = menu.row(row).indexOf("Reference form");
        root.handle(new Screen.Input(Screen.Key.CLICK, column, row));
        assertTrue(root.activeWindow().isEmpty());
        root.handle(new Screen.Input(Screen.Key.RELEASE, column, row));
    }

    private static Root.Window openDisplayWindow(Root root, int index) {
        paint(root);
        root.openMenu("display");
        root.handle(new Screen.Input(Screen.Key.HOME));
        for (int step = 0; step < index; step++) {
            root.handle(new Screen.Input(Screen.Key.DOWN));
        }
        root.handle(new Screen.Input(Screen.Key.ENTER));
        Root.Window window = root.activeWindow().orElseThrow();
        root.focusBase("table");
        return window;
    }

    @Test
    void referenceFormRaisesExistingWindowAtNodeCapacityOnMouseRelease() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false, true).root()) {
            // These four windows leave room for only ten additional nodes.
            openDisplayWindow(root, 14);
            openDisplayWindow(root, 1);
            openDisplayWindow(root, 2);
            Root.Window form = openDisplayWindow(root, 18);
            assertEquals(5, root.windows());
            releaseReferenceForm(root);
            assertSame(form, root.activeWindow().orElseThrow());
            assertEquals(5, root.windows());
            assertEquals("recipient", root.focused());
        }
    }

    @Test
    void referenceFormReportsCapacityAndOpensOnceSpaceIsReleased() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false, true).root()) {
            Root.Window gallery = openDisplayWindow(root, 14);
            Root.Window charts = openDisplayWindow(root, 8);
            Root.Window inspector = openDisplayWindow(root, 2);
            Root.Window pages = openDisplayWindow(root, 11);
            Root.Window grid = openDisplayWindow(root, 6);
            assertEquals(6, root.windows());
            releaseReferenceForm(root);
            assertEquals(6, root.windows());
            assertTrue(root.activeWindow().isEmpty());
            // Expose the base notice beneath the overlapping windows before the retry.
            gallery.close();
            charts.close();
            inspector.close();
            pages.close();
            grid.close();
            root.focusBase("table");
            String notice = paint(root).row(4);
            assertTrue(notice.contains("Reference form"), notice);
            root.openMenu("display");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(paint(root).row(2).contains("Delivery preferences"));
            assertEquals("recipient", root.focused());
            assertEquals(2, root.windows());
        }
    }

    @Test
    void referenceFormOpensOnDisplayMouseReleaseAndReopensByKeyboard() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false, true).root()) {
            releaseReferenceForm(root);
            assertTrue(paint(root).row(2).contains("Delivery preferences"));
            assertEquals("recipient", root.focused());
            root.handle(new Screen.Input(Screen.Key.TEXT, "Alex"));
            root.activeWindow().orElseThrow().close();
            assertEquals("table", root.focused());
            paint(root);
            root.openMenu("display");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(paint(root).row(2).contains("Delivery preferences"));
            assertEquals("recipient", root.focused());
            assertFalse(paint(root).row(4).contains("Alex"));
            root.activeWindow().orElseThrow().close();
            assertEquals("table", root.focused());
        }
    }

    @Test
    void displayMenuInvokesEachAvailableCommandInAnIndependentWorkbench() throws Exception {
        List<String> commands = List.of("theme", "settings", "inspector", "switch", "context", "calendar",
                "grid", "files", "charts", "outline", "source", "pages", "reportOptions", "documents",
                "widgets", "about", "editor-options", "guide", "referenceForm");
        Path directory = Documents.fixture();
        try {
            for (String id : commands) {
                try (Resources data = new Resources("fixture")) {
                    Workbench bench = new Workbench(data, null, false, true);
                    try (Root root = bench.root()) {
                        bench.documentDirectory(directory);
                        paint(root);
                        ArrayList<Observation.Activation> events = new ArrayList<Observation.Activation>();
                        root.observeCommands(events::add);
                        root.openMenu("display");
                        root.handle(new Screen.Input(Screen.Key.HOME));
                        for (int step = 0; step < commands.indexOf(id); step++) {
                            root.handle(new Screen.Input(Screen.Key.DOWN));
                        }
                        root.handle(new Screen.Input(Screen.Key.ENTER));
                        if (id.equals("theme") || id.equals("editor-options")) {
                            root.handle(new Screen.Input(Screen.Key.ENTER));
                        }
                        paint(root);
                        String expected = switch (id) {
                            case "theme" -> Workbench.CATALOGUE.entries().stream()
                                    .filter(entry -> entry.displayName().equals(Workbench.SETTINGS_THEMES.getFirst()))
                                    .findFirst().orElseThrow().id();
                            case "editor-options" -> "wrap";
                            default -> id;
                        };
                        assertTrue(events.stream().anyMatch(event -> event.commandId().equals(expected)
                                && event.result() == Observation.Result.COMPLETED), id);
                    }
                }
            }
        } finally {
            Documents.clean(directory);
        }
    }

    @Test
    void referenceFormUsesRealPreviewCommitValidationAndStatus() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false, true).root()) {
            root.theme(Theme.modernDark());
            root.glyphs(GlyphSet.MODERN);
            paint(root);
            root.openMenu("display");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(paint(root).row(24).contains("F8 validates delivery"));
            root.handle(new Screen.Input(Screen.Key.TEXT, "Alex"));
            root.handle(new Screen.Input(Screen.Key.NEXT));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            Frame frame = paint(root);
            assertTrue(frame.row(5).contains("Inbox"));
            assertTrue(frame.row(24).contains("Preview Courier"));
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            assertTrue(paint(root).row(6).contains("-Address"));
            root.click(60, 5);
            frame = paint(root);
            assertTrue(frame.row(8).contains("Courier"));
            int valueColumn = frame.row(5).indexOf("Inbox");
            assertEquals(22, valueColumn);
            assertEquals(valueColumn + 2, frame.row(7).indexOf("✓"));
            assertEquals('│', frame.row(6).charAt(8));
            assertEquals('│', frame.row(8).charAt(valueColumn));
            assertNotEquals(frame.ink(21, 8).background(), frame.ink(23, 8).background());
            root.click(valueColumn + 1, 8);
            frame = paint(root);
            assertTrue(frame.row(5).contains("Courier"));
            assertTrue(frame.row(24).contains("Delivery by Courier"));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            frame = paint(root);
            assertEquals("address", root.focused());
            assertTrue(frame.row(7).contains("Enter 1 to 64"));
            root.handle(new Screen.Input(Screen.Key.TEXT, "Grove Road"));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(paint(root).row(24).contains("Validated"));
            root.activeWindow().orElseThrow().close();
            assertTrue(paint(root).row(24).contains("Enter selects record"));
        }
    }

    @Test
    void generatedFormExposesTheSameCapabilitiesAndDirtyComparison() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.MODERN);
            ReportOptions original = new ReportOptions("Example", false, 10, "records", ReportOptions.Format.TEXT,
                    java.util.Set.of(), "");
            Draft<ReportOptions> draft = ReportOptionsForm.open(root, original, saved -> fail("Unexpected apply"));
            ArrayList<Observation.FormChange> events = new ArrayList<Observation.FormChange>();
            draft.observeForm(events::add);
            TextChanges text = draft.control("name", TextChanges.class);
            assertEquals("Example", text.text());
            assertSame(text, draft.control("name", Controls.Field.class).textChanges());
            assertThrows(IllegalStateException.class, () -> draft.control("name", SecretChanges.class));
            ArrayList<Observation.IntChange> numbers = new ArrayList<Observation.IntChange>();
            draft.control("rows", IntValue.class).observeInt(numbers::add);
            ArrayList<Observation.BooleanChange> checks = new ArrayList<Observation.BooleanChange>();
            draft.control("limited", BooleanValue.class).observeBoolean(checks::add);
            paint(root);
            draft.control("limited", Controls.Check.class).checked(true);
            draft.control("rows", Controls.NumberField.class).value(11);
            assertTrue(draft.dirty());
            draft.control("limited", Controls.Check.class).checked(false);
            draft.control("rows", Controls.NumberField.class).value(10);
            assertFalse(draft.dirty());
            assertEquals(2, checks.size());
            assertEquals(2, numbers.size());
            assertEquals(2, events.size());
            draft.cancel();
            assertEquals(Observation.FormKind.CANCELLED, events.getLast().kind());
        }
    }

    @Test
    void modernWorkbenchUsesSystemMenuAndLiveInspectorHelp() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false, true).root()) {
            root.theme(Theme.modernDark());
            root.glyphs(GlyphSet.MODERN);
            ArrayList<Observation.Activation> events = new ArrayList<Observation.Activation>();
            root.observeCommands(events::add);
            Frame frame = paint(root);
            assertTrue(frame.row(1).startsWith(" ❖"));
            assertTrue(frame.row(24).contains("Enter selects record"));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "y"));
            frame = paint(root);
            assertTrue(frame.row(3).contains("About…"));
            assertTrue(frame.row(24).contains("Preview about"));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            frame = paint(root);
            assertTrue(frame.row(24).contains("Preview modernDark"));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            frame = paint(root);
            assertEquals(0xd7ebe8, frame.ink(99, 0).background());
            assertTrue(frame.row(0).contains("Modern Light"));
            assertEquals("table", root.focused());
            assertEquals(List.of("system", "modernLight"), events.stream().map(Observation.Activation::commandId).toList());
            root.handle(FunctionKey.F3.input());
            frame = paint(root);
            assertTrue(frame.row(24).contains("Read"));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            frame = paint(root);
            assertTrue(frame.row(24).contains("Refresh"));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "y"));
            frame = paint(root);
            assertTrue(frame.row(3).contains("About…"));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            frame = paint(root);
            assertTrue(root.activeScope().modal());
            assertTrue(frame.row(3).contains("About"));
            root.handle(FunctionKey.F3.input());
            assertEquals(3, root.windows());
            root.dismiss();
            paint(root);
            assertEquals("commands", root.focused());
            root.activeWindow().orElseThrow().close();
            frame = paint(root);
            assertEquals("table", root.focused());
            assertTrue(frame.row(24).contains("Enter selects record"));
        }
    }

    @Test
    void referenceSurfacesFollowEffectivePaletteAndLiveThemeChanges() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false, true).root()) {
            root.theme(Theme.modernDark());
            root.glyphs(GlyphSet.MODERN);
            paint(root);
            root.openMenu("display");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            paint(root);
            root.focus("delivery");
            root.handle(new Screen.Input(Screen.Key.DOWN));
            for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
                root.theme(theme);
                Frame frame = paint(root);
                assertTrue(frame.row(0).contains(theme.name()));
                int column = frame.row(5).indexOf("Inbox");
                assertEquals(22, column);
                assertEquals(column + 1, frame.row(8).indexOf("›"));
                assertEquals('│', frame.row(8).charAt(8));
                assertEquals('│', frame.row(8).charAt(61));
                assertNotEquals(frame.ink(21, 8).background(), frame.ink(23, 8).background());
                assertNotEquals(frame.ink(23, 7).background(), frame.ink(23, 8).background());
                assertNotEquals(frame.ink(22, 3).background(), frame.ink(22, 5).background());
                assertNotEquals(frame.ink(22, 5).background(), frame.ink(22, 2).background());
                assertEquals(frame.ink(23, 8).background(), frame.ink(59, 8).background());
                assertEquals(frame.ink(7, 8).background(), frame.ink(71, 8).background());
                assertEquals('│', frame.row(8).charAt(column));
                assertEquals('│', frame.row(8).charAt(60));
                assertTrue(frame.row(2).contains("Delivery preferences"));
            }
            root.glyphs(GlyphSet.ASCII);
            Screen.Profile mono = new Screen.Profile(100, 25, true, Palette.MONO);
            root.updateProfile(mono);
            Frame frame = new Frame(mono);
            root.paint(frame, BOX);
            assertEquals('|', frame.row(7).charAt(8));
            assertEquals('|', frame.row(7).charAt(22));
            assertEquals('|', frame.row(7).charAt(60));
            assertEquals('|', frame.row(7).charAt(61));
            assertEquals(frame.row(5).indexOf("Inbox") + 4, frame.row(7).indexOf("Inbox"));
            assertEquals("delivery", root.focused());
            root.click(24, 8);
            root.updateProfile(mono);
            frame = new Frame(mono);
            root.paint(frame, BOX);
            assertTrue(frame.row(5).contains("Courier"));
            assertTrue(frame.row(24).contains("Delivery by Courier"));
        }
    }

    @Test
    void accessPolicyTrackKeepsOneSurfaceAfterPointerFocusAndDrag() {
        try (Resources data = new Resources("fixture")) {
            Workbench app = new Workbench(data, null, false);
            try (Root root = app.root()) {
                app.applyTheme(Workbench.CATALOGUE.entry("retro"));
                app.settings();
                paint(root);
                root.select("tabs", 2);
                Frame initial = paint(root);
                int y = java.util.stream.IntStream.range(8, 21)
                        .filter(row -> initial.row(row).contains("━")).findFirst().orElseThrow();
                int start = initial.row(y).indexOf('━');
                int end = initial.row(y).lastIndexOf('─');
                assertTrue(end > start, initial.row(y));
                root.handle(new Screen.Input(Screen.Key.CLICK, start + 1, y));
                assertEquals("policy", root.focused());
                root.handle(new Screen.Input(Screen.Key.DRAG, end, y));
                Frame dragged = paint(root);
                assertTrue(root.offset("policy") > 0);
                root.handle(new Screen.Input(Screen.Key.RELEASE, end, y));
                for (Frame frame : List.of(initial, dragged, paint(root))) {
                    checkPolicyInk(frame, y, 0x002f67);
                }
                assertEquals(0x00dfd4, initial.ink(start, y).foreground());
                assertEquals(0x00dfd4, dragged.ink(end, y).foreground());
                assertEquals(0xb4e1f1, dragged.ink(start, y).foreground());
                root.focus("token");
                checkPolicyInk(paint(root), y, 0x002f67);
                for (ThemeCatalogue.Entry entry : Workbench.CATALOGUE.entries()) {
                    app.applyTheme(entry);
                    for (Palette palette : Palette.values()) {
                        for (boolean ascii : List.of(false, true)) {
                            Screen.Profile profile = new Screen.Profile(100, 25, ascii, palette, true);
                            root.updateProfile(profile);
                            Frame frame = new Frame(profile);
                            root.paint(frame, BOX);
                            int background = frame.ink(start, y).background();
                            if (entry.id().equals("retro")) {
                                assertEquals(palette.map(0x002f67), background);
                            }
                            checkPolicyInk(frame, y, background);
                            root.focus("policy");
                            root.handle(new Screen.Input(Screen.Key.HOME));
                            root.updateProfile(profile);
                            frame = new Frame(profile);
                            root.paint(frame, BOX);
                            checkPolicyInk(frame, y, background);
                            root.focus("token");
                        }
                    }
                }
            }
        }
    }

    private static void checkPolicyInk(Frame frame, int y, int background) {
        for (int x = 5; x <= 56; x++) {
            Ink ink = frame.ink(x, y);
            assertEquals(background, ink.background(), frame.row(y) + " at " + x);
            assertFalse(ink.reverse(), "reversed track at " + x);
            assertEquals(0, ink.attributes() & 2);
        }
    }

    @Test
    void settingsAndConfirmationsHaveNoDefaultUnderlineAcrossProfiles() {
        try (Resources data = new Resources("fixture")) {
            Workbench app = new Workbench(data, null, false);
            try (Root root = app.root()) {
                app.settings();
                paint(root);
                for (ThemeCatalogue.Entry entry : Workbench.CATALOGUE.entries()) {
                    app.applyTheme(entry);
                    for (GlyphSet glyphs : List.of(GlyphSet.MODERN, GlyphSet.BASIC, GlyphSet.EXTENDED, GlyphSet.ASCII)) {
                        root.glyphs(glyphs);
                        for (Palette palette : Palette.values()) {
                            for (boolean ascii : List.of(false, true)) {
                                Screen.Profile profile = new Screen.Profile(100, 25, ascii, palette, true);
                                root.focus("notes");
                                assertNoUnderline(root, profile, entry.id());
                                root.focus("workspace");
                                assertNoUnderline(root, profile, entry.id());
                                root.confirm(new Rect(20, 6, 48, 7), "Save settings?", () -> {});
                                assertNoUnderline(root, profile, entry.id());
                                root.dismiss();
                            }
                        }
                    }
                }
            }
        }
    }

    private static void assertNoUnderline(Root root, Screen.Profile profile, String theme) {
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, BOX);
        for (int y = 0; y < profile.rows(); y++) {
            for (int x = 0; x < profile.columns(); x++) {
                if ((frame.ink(x, y).attributes() & 2) != 0) {
                    fail(theme + " " + profile + " " + root.focused() + " at " + x + "," + y);
                }
            }
        }
    }

    @Test
    void retroCurrentPresentationShadesDialogAndFormActions() {
        try (Resources data = new Resources("fixture")) {
            Workbench app = new Workbench(data, null, false);
            try (Root root = app.root()) {
                app.applyTheme(Workbench.CATALOGUE.entry("retro"));
                app.settings();
                Frame form = paint(root);
                assertTrue(form.row(20).contains("▖"), form.row(20));
                assertTrue(form.row(21).contains("▀"), form.row(21));
                root.confirm(new Rect(20, 6, 48, 7), "Confirm?", () -> {});
                Frame dialog = paint(root);
                int y = java.util.stream.IntStream.range(7, 12)
                        .filter(row -> dialog.row(row).contains("Cancel")).findFirst().orElseThrow();
                assertTrue(dialog.row(y).contains("▖"), dialog.row(y));
                assertTrue(dialog.row(y + 1).contains("▀"), dialog.row(y + 1));
                assertEquals(0, dialog.ink(dialog.row(y + 1).indexOf('▀'), y + 1).foreground());
            }
        }
    }

    @Test
    void localDesktopPanelFocusLeavesUnusedRowsUnstyled() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false).root()) {
            Screen.Profile profile = new Screen.Profile(100, 32, false, Palette.RGB, true);
            Rect box = new Rect(0, 0, 100, 32);
            long deadline = System.nanoTime() + 5_000_000_000L;
            Frame frame;
            do {
                data.advance();
                root.updateProfile(profile);
                frame = new Frame(profile);
                root.paint(frame, box);
                assertTrue(System.nanoTime() < deadline);
            } while (!frame.row(21).contains("R15") || data.metrics().active() + data.metrics().pending() > 0);
            int list = frame.row(6).indexOf("R0", 40);
            int tree = frame.row(6).lastIndexOf("R0");
            assertTrue(list > 40 && tree > list, frame.row(6));
            for (int x : List.of(list, tree, list)) {
                Resources.PageMetrics metrics = data.pageMetrics();
                root.click(x, 6);
                root.updateProfile(profile);
                frame = new Frame(profile);
                root.paint(frame, box);
                assertEquals(x == list ? "list" : "tree", root.focused());
                assertEquals(0, frame.ink(x, 6).attributes() & 2);
                assertEquals(0x135d53, frame.ink(x, 6).background());
                assertEquals(0x6fe4d7, frame.ink(x, 5).foreground());
                assertEquals(0, frame.ink(x, 5).attributes() & 2);
                for (int column : List.of(list, tree)) {
                    assertEquals(' ', frame.row(22).charAt(column));
                    assertEquals(0x1d2e3d, frame.ink(column, 22).background());
                    assertEquals(0, frame.ink(column, 22).attributes());
                    assertEquals(0, frame.ink(column, 30).attributes());
                }
                assertEquals(metrics, data.pageMetrics());
            }
        }
    }

    @Test
    void collectionHelpTracksCommitAndRestoresAfterModalForKeyboardAndPointer() {
        for (boolean mouse : List.of(false, true)) {
            try (Resources data = new Resources("fixture")) {
                Workbench workbench = new Workbench(data, null, false, true);
                try (Root root = workbench.root()) {
                    root.theme(Theme.modernDark());
                    root.glyphs(GlyphSet.MODERN);
                    long deadline = System.nanoTime() + 5_000_000_000L;
                    Frame ready;
                    do {
                        data.advance();
                        ready = paint(root);
                        assertTrue(System.nanoTime() < deadline);
                    } while (!ready.row(7).contains("R1") || data.metrics().active() + data.metrics().pending() > 0);
                    paint(root);
                    Resources.PageMetrics metrics = data.pageMetrics();
                    assertFalse(workbench.canSave());
                    root.handle(new Screen.Input(Screen.Key.DOWN));
                    String hint = paint(root).row(24);
                    assertTrue(hint.contains("Preview R1"), hint);
                    assertFalse(workbench.canSave());
                    root.handle(mouse ? new Screen.Input(Screen.Key.CLICK, 5, 7) : new Screen.Input(Screen.Key.ENTER));
                    assertTrue(workbench.canSave());
                    assertTrue(paint(root).row(24).contains("Selected R1"));
                    root.handle(FunctionKey.F10.input());
                    assertTrue(paint(root).row(24).contains("Confirm save"));
                    root.dismiss();
                    assertTrue(paint(root).row(24).contains("Selected R1"));
                    assertEquals(metrics, data.pageMetrics());
                    data.scope("new");
                    assertFalse(workbench.canSave());
                    assertFalse(paint(root).row(24).contains("Selected R1"));
                }
            }
        }
    }

    @Test
    void comboOverlayClipsLiveDamageOnlyWhereCovered() throws Exception {
        String[] text = new String[]{"Original value at the left edge"};
        Controls.Choice combo = Controls.combo("Pick", List.of("First", "Second", "Third"), false);
        Node tree = Node.rows("tree", Node.columns("header", Node.leaf("left", Controls.label("Left")).size(12, 12, 0),
                Node.leaf("pick", combo).size(24, 24, 0), Node.leaf("right", Controls.label("Right"))).size(1, 1, 0),
                Node.leaf("line", Controls.text(() -> text[0])).size(1, 1, 0), Node.leaf("rest", Controls.label("Rest")));
        try (Root root = new Root(tree, "pick", 1, 1, Theme.modernDark());
             Screen screen = new Screen() {
                 @Override public Profile profile() { return PROFILE; }
                 @Override public Input read() { return new Input(Key.QUIT); }
                 @Override public void write(Frame.Run run) {}
                 @Override public void flush() {}
                 @Override public void close() {}
             }) {
            root.glyphs(GlyphSet.MODERN);
            Renderer renderer = new Renderer(screen);
            paint(root);
            root.handle(new Screen.Input(Screen.Key.DOWN));
            Frame first = paint(root);
            renderer.present(first);
            assertTrue(first.row(2).contains("First"));
            text[0] = "Live update at the left edge";
            root.invalidate("line", new Rect(0, 0, 32, 1));
            root.updateProfile(PROFILE);
            Frame next = renderer.nextFrame(PROFILE);
            root.paint(next, BOX);
            renderer.present(next);
            assertTrue(next.row(1).startsWith("Live update"));
            assertEquals(first.row(1).substring(19, 51), next.row(1).substring(19, 51));
            assertTrue(next.writes() < 100);
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            assertTrue(paint(root).row(1).startsWith(text[0]));
        }
    }

    @Test
    void livePartialUpdatesKeepCoveredCellsAndRestoreModalStatus() throws Exception {
        AtomicInteger clock = new AtomicInteger(1);
        AtomicInteger calls = new AtomicInteger();
        Command save = new Command("save", "Save", () -> true, calls::incrementAndGet);
        StatusBar.Text right = new StatusBar.Text("clock", () -> "Tick " + clock.get());
        StatusBar status = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F2, save)), List.of(right)));
        String[] text = new String[]{"Original value at the left edge"};
        Node tree = Node.rows("tree", Node.leaf("line", Controls.text(() -> text[0])).size(1, 1, 0),
                Node.leaf("input", new TextField("Field")), Node.leaf("status", status).size(1, 1, 0));
        try (Root root = new Root(tree, "input", 1, 1, new Theme("split { separation: none }"));
             Screen screen = new Screen() {
                 @Override public Profile profile() { return PROFILE; }
                 @Override public Input read() { return new Input(Key.QUIT); }
                 @Override public void write(Frame.Run run) {}
                 @Override public void flush() {}
                 @Override public void close() {}
             }) {
            Renderer renderer = new Renderer(screen);
            paint(root);
            Root.Window outer = root.open(Node.leaf("other", new TextField("Other")), "other", new Rect(12, 0, 24, 6), false);
            Root.Window modal = root.confirm(new Rect(30, 4, 36, 6), "Continue?", () -> {});
            modal.statusBar(new StatusBar.Layout(List.of(new StatusBar.Text("help", () -> "Confirm")), List.of(right)));
            Frame first = paint(root);
            renderer.present(first);
            assertTrue(first.row(24).startsWith("Confirm"));
            assertTrue(first.row(24).endsWith("Tick 1"));
            root.handle(FunctionKey.F2.input());
            assertEquals(0, calls.get());
            text[0] = "Changed text at the left edge";
            assertThrows(IllegalStateException.class, () -> root.focusBase("input"));
            modal.close();
            outer.close();
            paint(root);
            root.open(Node.leaf("other", new TextField("Other")), "other", new Rect(12, 0, 24, 6), false);
            root.focusBase("input");
            first = paint(root);
            renderer.present(first);
            text[0] = "Live update at the left edge";
            root.invalidate("line", new Rect(0, 0, 32, 1));
            root.updateProfile(PROFILE);
            Frame next = renderer.nextFrame(PROFILE);
            root.paint(next, BOX);
            renderer.present(next);
            assertTrue(next.row(0).startsWith("Live update"));
            assertEquals(first.row(0).substring(12, 36), next.row(0).substring(12, 36));
            assertTrue(next.writes() < 100);
            clock.incrementAndGet();
            root.invalidate();
            next = paint(root);
            assertTrue(next.row(24).endsWith("Tick 2"));
            root.handle(FunctionKey.F2.input());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void narrowWorkbenchCompressesHeadingsAndKeepsTheMainMenu() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false).root()) {
            Screen.Profile profile = new Screen.Profile(40, 12, false, Palette.RGB);
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, 40, 12));
            assertTrue(frame.row(1).contains("Probe"));
            assertTrue(frame.row(1).contains("Action Displa"), frame.row(1));
            assertTrue(frame.row(5).contains("Lvl"));
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("menu", root.focused());
            assertTrue(paint(root).row(1).contains("Display"));
        }
    }

    @Test
    void framedTitlesKeepContinuousRulesAcrossThemesAndOverlappingWindows() {
        for (ThemeCatalogue.Entry entry : Workbench.CATALOGUE.entries()) {
            for (boolean ascii : List.of(false, true)) {
                Screen.Profile profile = new Screen.Profile(100, 25, ascii, Palette.RGB, true);
                try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, entry.create())) {
                    root.glyphs(GlyphSet.MODERN);
                    Root.Window first = root.open(Node.leaf("one", Controls.input("One")), "one",
                            new Rect(2, 1, 40, 8), false).title("Report");
                    Root.Window second = root.open(Node.leaf("two", Controls.input("Two")), "two",
                            new Rect(8, 4, 40, 8), false).title("Review");
                    root.updateProfile(profile);
                    Frame frame = new Frame(profile);
                    root.paint(frame, BOX);
                    String rule = ascii ? "-" : "─";
                    for (int y : List.of(1, 4)) {
                        int start = y == 1 ? 2 : 8;
                        String title = y == 1 ? "Report" : "Review";
                        String top = frame.row(y).substring(start, start + 40);
                        assertEquals(rule.repeat(11) + " " + title + " " + rule.repeat(10),
                                top.substring(5, 34), top);
                        assertEquals(1, top.indexOf("[") - 1);
                        assertEquals(35, top.lastIndexOf("["));
                    }
                    root.click(44, 4);
                    assertTrue(second.zoomed());
                    second.unzoom();
                    root.updateProfile(profile);
                    root.click(11, 4);
                    assertFalse(second.open());
                    assertTrue(first.open());
                }
            }
        }
    }

    @Test
    void systemHeadingHasSymmetricFillAndThreeClickableCells() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false).root()) {
            for (int x = 0; x < 3; x++) {
                Frame before = paint(root);
                assertEquals(" ❖ ", before.row(1).substring(0, 3));
                root.click(x, 1);
                Frame open = paint(root);
                assertTrue(open.row(3).contains("About"));
                assertEquals(" ❖ ", open.row(1).substring(0, 3));
                assertEquals(open.ink(1, 1), open.ink(0, 1));
                assertEquals(open.ink(1, 1), open.ink(2, 1));
                assertNotEquals(before.ink(1, 1).background(), open.ink(1, 1).background());
                root.handle(new Screen.Input(Screen.Key.ESCAPE));
                paint(root);
                assertEquals("table", root.focused());
            }
        }
    }

    @Test
    void selectingRetroKeepsCustomGlyphsAndFramesBothMenuLevels() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false).root()) {
            root.glyphs(GlyphSet.MODERN.with(java.util.Map.of(GlyphSet.Role.SYSTEM_MENU, "+")));
            paint(root);
            root.openMenu("display");
            root.handle(new Screen.Input(Screen.Key.ENTER));
            paint(root);
            for (int i = 0; i < 3; i++) {
                root.handle(new Screen.Input(Screen.Key.DOWN));
            }
            root.handle(new Screen.Input(Screen.Key.ENTER));
            Frame retro = paint(root);
            assertTrue(retro.row(0).contains("Retro"));
            assertEquals('+', retro.row(1).charAt(1));
            root.openSystemMenu("system");
            Frame menu = paint(root);
            assertTrue(menu.row(2).startsWith("┌"));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            Frame nested = paint(root);
            assertTrue(nested.row(4).contains("┌"));
            assertTrue(nested.row(5).contains("Modern Dark"));
        }
    }

    @Test
    void everyThemePreservesGlyphPolicyAcrossProfilesAndAnimationCycles() {
        Controls.Menu heading = new SystemMenu(() -> null).menu(List.of(new Command("test", "Test", () -> true, () -> {})));
        ArrayList<Node> rows = new ArrayList<Node>();
        rows.add(Node.leaf("system", heading).size(1, 1, 0));
        rows.add(Node.leaf("check", Controls.checkbox("Ready", true)).size(1, 1, 0));
        rows.add(Node.leaf("radio", Controls.radio("Choice", List.of("One", "Two"))).size(2, 2, 0));
        ArrayList<Spinner> spinners = new ArrayList<Spinner>();
        for (Spinner.Style style : Spinner.Style.values()) {
            Spinner spinner = Spinner.styled("Loading", () -> true, "Ready", style);
            spinners.add(spinner);
            rows.add(Node.leaf(style.name(), spinner).size(1, 1, 0));
        }
        rows.add(Node.leaf("input", Controls.input("Name")));
        List<String> sequences = List.of("⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏", "◐◓◑◒", "◴◷◶◵", "▁▂▃▄▅▆▇█", "-\\|/");
        assertEquals(List.of("Modern Dark", "Modern Light", "Dark", "Light", "Limited", "Retro"),
                Workbench.CATALOGUE.entries().stream().map(entry -> entry.displayName()).toList());
        try (Root root = new Root(Node.rows("panel", rows.toArray(Node[]::new)), "input", 1, 1, Theme.modernDark())) {
            for (GlyphSet set : List.of(GlyphSet.MODERN, GlyphSet.EXTENDED, GlyphSet.BASIC, GlyphSet.ASCII)) {
                root.glyphs(set);
                for (ThemeCatalogue.Entry entry : Workbench.CATALOGUE.entries()) {
                    root.theme(entry.create());
                    assertSame(set, root.glyphs());
                    for (Palette palette : List.of(Palette.RGB, Palette.ANSI16, Palette.ANSI256, Palette.MONO)) {
                        for (boolean ascii : List.of(false, true)) {
                            Screen.Profile profile = new Screen.Profile(40, 12, ascii, palette);
                            boolean detailed = !ascii && (set == GlyphSet.MODERN || set == GlyphSet.EXTENDED);
                            for (int step = 0; step < 40; step++) {
                                root.updateProfile(profile);
                                Frame frame = new Frame(profile);
                                root.paint(frame, new Rect(0, 0, 40, 12));
                                assertTrue(frame.row(0).contains(detailed ? "❖" : "*"), entry.id());
                                assertTrue(frame.row(1).contains(detailed ? "☑︎" : "x"));
                                assertTrue(frame.row(2).contains(detailed ? "◉" : "*"));
                                assertTrue(frame.row(3).contains(detailed ? "◯" : "o"));
                                for (int i = 0; i < spinners.size(); i++) {
                                    String cycle = detailed ? sequences.get(i) : "-\\|/";
                                    assertEquals(cycle.charAt(step % cycle.length()), frame.row(4 + i).charAt(0));
                                    spinners.get(i).advance();
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void legacyPresetRetainsWholeSurfaceFocusWithoutUnderlining() {
        try (Resources data = new Resources("fixture")) {
            Workbench app = new Workbench(data, null, false, false);
            try (Root root = app.root()) {
                Frame frame = paint(root);
                assertSame(GlyphSet.LEGACY, root.glyphs());
                assertEquals(0x74dfdd, frame.ink(1, 5).background());
                assertEquals(0, frame.ink(1, 5).attributes() & 2);
                root.focus("list");
                app.applyTheme(Workbench.CATALOGUE.entry("light"));
                assertTrue(paint(root).ink(50, 5).reverse());
                app.applyTheme(Workbench.CATALOGUE.entry("dark"));
                frame = paint(root);
                assertEquals(0x74dfdd, frame.ink(50, 5).background());
                assertEquals(0, frame.ink(50, 5).attributes() & 2);
            }
        }
    }

    @Test
    void appearanceSelectsGlyphsSeparatelyAndOffersAnExplicitLegacyPreset() {
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false).root()) {
            paint(root);
            root.openSystemMenu("system");
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            assertTrue(paint(root).row(5).contains("◉ Modern Dark"));
            for (int i = 0; i < Workbench.CATALOGUE.entries().size(); i++) {
                root.handle(new Screen.Input(Screen.Key.DOWN));
            }
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            Frame glyphs = paint(root);
            assertTrue(glyphs.row(12).contains("◉ Modern"), glyphs.row(12));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertSame(GlyphSet.BASIC, root.glyphs());
            assertEquals("Modern Dark", root.theme().name());
            paint(root);
            root.openSystemMenu("system");
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals("Modern Light", root.theme().name());
            assertSame(GlyphSet.BASIC, root.glyphs());
            paint(root);
            root.openSystemMenu("system");
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertSame(GlyphSet.LEGACY, root.glyphs());
            assertTrue(paint(root).row(0).contains("Local Dark"));
        }
    }

    @Test
    void allThemesFrameSystemAndAppearanceMenusOnRestrictedAndUnicodeScreens() {
        try (Resources data = new Resources("fixture")) {
            Workbench app = new Workbench(data, null, false);
            try (Root root = app.root()) {
                for (ThemeCatalogue.Entry entry : Workbench.CATALOGUE.entries()) {
                    app.applyTheme(entry);
                    for (GlyphSet glyphs : List.of(GlyphSet.MODERN, GlyphSet.EXTENDED, GlyphSet.BASIC, GlyphSet.ASCII)) {
                        root.glyphs(glyphs);
                        for (boolean ascii : List.of(false, true)) {
                            Screen.Profile profile = new Screen.Profile(100, 25, ascii, Palette.RGB);
                            root.updateProfile(profile);
                            Frame closed = new Frame(profile);
                            root.paint(closed, BOX);
                            assertTrue(closed.row(0).contains(entry.displayName()));
                            root.openSystemMenu("system");
                            root.handle(new Screen.Input(Screen.Key.DOWN));
                            root.handle(new Screen.Input(Screen.Key.RIGHT));
                            root.updateProfile(profile);
                            Frame open = new Frame(profile);
                            root.paint(open, BOX);
                            boolean restricted = ascii || glyphs == GlyphSet.ASCII;
                            char corner = restricted ? '-' : '┌';
                            assertEquals(corner, open.row(2).charAt(0));
                            assertEquals(corner, open.row(4).charAt(29));
                            assertTrue(open.row(5).contains("Modern Dark"));
                            assertEquals(open.ink(1, 1), open.ink(0, 1));
                            assertEquals(open.ink(1, 1), open.ink(2, 1));
                            assertEquals(!restricted && glyphs != GlyphSet.BASIC ? '❖' : '*', open.row(1).charAt(1));
                            root.handle(new Screen.Input(Screen.Key.ESCAPE));
                            root.handle(new Screen.Input(Screen.Key.ESCAPE));
                        }
                    }
                }
            }
        }
    }

    @Test
    void defaultWorkbenchDisplaysAnalyticalPlotsAndRestrictedFallback() {
        try (Resources data = new Resources("fixture")) {
            Workbench workbench = new Workbench(data, null, false);
            try (Root root = workbench.root()) {
                assertEquals("Modern Dark", root.theme().name());
                assertTrue(paint(root).row(1).startsWith(" ❖"));
                workbench.charts();
                Frame trend = paint(root);
                assertTrue(trend.row(6).contains("A Imports / B Exports"));
                root.handle(new Screen.Input(Screen.Key.RIGHT));
                Frame bars = paint(root);
                assertTrue(bars.row(7).contains("Inbox"));
                assertTrue(bars.row(12).contains("95%"));
                for (String series : List.of("Import", "Export")) {
                    root.handle(new Screen.Input(Screen.Key.RIGHT));
                    Frame plot = paint(root);
                    assertTrue(plot.row(6).contains(series + " load (%)"));
                    assertTrue(plot.row(7).contains("100%"));
                    assertTrue(plot.row(13).contains("0%"));
                    assertTrue(plot.row(15).contains("08:00"));
                    assertTrue(plot.row(15).contains("19:00"));
                    assertTrue(java.util.stream.IntStream.range(7, 14).anyMatch(y ->
                            plot.row(y).chars().anyMatch(c -> c > 0x2800 && c <= 0x28ff)));
                    root.glyphs(GlyphSet.BASIC);
                    Frame basic = paint(root);
                    assertTrue(basic.row(15).contains("19:00"));
                    assertTrue(java.util.stream.IntStream.range(7, 14).anyMatch(y -> basic.row(y).contains("*")));
                    root.glyphs(GlyphSet.MODERN);
                }
                root.handle(new Screen.Input(Screen.Key.RIGHT));
                assertTrue(paint(root).row(6).contains("hourly 08-19"));
                root.handle(new Screen.Input(Screen.Key.RIGHT));
                assertTrue(paint(root).row(7).contains("Imports above zero / exports below zero"));
            }
        }
    }

    @Test
    void galleryReportsOnlyRedactedEditsAndRetiresObserversOnClose() {
        try (Resources data = new Resources("fixture")) {
            Workbench workbench = new Workbench(data, null, false);
            try (Root root = workbench.root()) {
                paint(root);
                workbench.widgets();
                paint(root);
                root.focus("password");
                root.inputSecret("private".toCharArray());
                Frame frame = paint(root);
                assertTrue(frame.row(24).contains("Token changed"));
                for (int y = 0; y < PROFILE.rows(); y++) {
                    assertFalse(frame.row(y).contains("private"));
                }
                root.activeWindow().orElseThrow().close();
                assertTrue(paint(root).row(24).contains("Enter selects record"));
            }
        }
    }

    @Test
    void sharedBooleanObserversCanBeRemovedAfterProgrammaticChanges() {
        CheckBox check = new CheckBox("Archive", false);
        Toggle toggle = new Toggle("Updates", false);
        ArrayList<Observation.BooleanChange> changes = new ArrayList<Observation.BooleanChange>();
        for (Controls.Check control : List.of(check, toggle)) {
            BooleanValue flag = control;
            Observation.Subscription subscription = flag.observeBoolean(changes::add);
            control.checked(true);
            control.checked(true);
            subscription.close();
            control.checked(false);
            assertFalse(flag.checked());
        }
        assertEquals(2, changes.size());
    }

    @Test
    void galleryActivationHasIdenticalResultsWithAndWithoutObservers() {
        for (boolean mouse : List.of(false, true)) {
            for (boolean observed : List.of(false, true)) {
                try (Resources data = new Resources("fixture")) {
                    Workbench workbench = new Workbench(data, null, false);
                    try (Root root = workbench.root()) {
                        paint(root);
                        workbench.widgets();
                        Frame initial = paint(root);
                        ArrayList<Observation.Activation> events = new ArrayList<Observation.Activation>();
                        if (observed) {
                            root.observeCommands(events::add);
                        }
                        if (mouse) {
                            int x = initial.row(7).indexOf("Count");
                            assertTrue(x >= 0);
                            root.click(x, 7);
                        } else {
                            root.handle(new Screen.Input(Screen.Key.ENTER));
                        }
                        Frame after = paint(root);
                        assertTrue(after.row(11).contains("Clicks: 1"));
                        assertEquals(observed ? 1 : 0, events.size());
                        if (observed) {
                            assertEquals("increment", events.getFirst().commandId());
                            assertEquals(Observation.Result.COMPLETED, events.getFirst().result());
                        }
                        root.focus("actions");
                        paint(root);
                        root.handle(new Screen.Input(Screen.Key.RIGHT));
                        Frame preview = paint(root);
                        assertTrue(preview.row(24).contains("Reset clears the counter."));
                        assertTrue(preview.row(11).contains("Clicks: 1"));
                        assertEquals(observed ? 1 : 0, events.size());
                    }
                }
            }
        }
    }

    @Test
    void documentMenuKeepsLogTargetAndDefersWindowDismissal() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture")) {
            Workbench bench = new Workbench(data, null, false, true);
            try (Root root = bench.root()) {
                bench.documentDirectory(directory);
                paint(root);
                root.openMenu("display");
                root.handle(new Screen.Input(Screen.Key.END));
                for (int i = 0; i < 5; i++) {
                    root.handle(new Screen.Input(Screen.Key.UP));
                }
                root.handle(new Screen.Input(Screen.Key.ENTER));
                paint(root);
                Documents docs = bench.documents();
                assertTrue(docs.openWindow());
                root.focus("documentLog");
                paint(root);
                root.openMenu("documentMenu");
                paint(root);
                for (int i = 0; i < 40; i++) {
                    Frame frame = paint(root);
                    boolean selected = false;
                    for (int y = 0; y < BOX.height(); y++) {
                        if (frame.row(y).contains("Wrap")) {
                            int x = frame.row(y).indexOf("Wrap");
                            root.click(x, y);
                            selected = true;
                            break;
                        }
                    }
                    if (selected) {
                        break;
                    }
                    root.handle(new Screen.Input(Screen.Key.DOWN));
                }
                assertTrue(docs.log.navigation().wrap());
                assertFalse(docs.editor.navigation().wrap());
                docs.editor.insert("changed");
                root.handle(new Screen.Input(Screen.Key.ESCAPE));
                assertTrue(root.activeScope().modal());
                assertTrue(docs.openWindow());
                root.handle(new Screen.Input(Screen.Key.ESCAPE));
                assertTrue(docs.editor.dirty());
                assertTrue(docs.openWindow());
            }
        } finally {
            Documents.clean(directory);
        }
    }

    @Test
    void expiredDocumentGrantKeepsDirtyContentAndAllowsGuardedClose() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture")) {
            Workbench bench = new Workbench(data, null, false, true);
            try (Root root = bench.root()) {
                bench.documentDirectory(directory);
                paint(root);
                Documents docs = bench.documents();
                docs.editor.insert("dirty");
                data.scope("new");
                root.invalidate();
                Frame frame = paint(root);
                assertTrue(frame.row(18).contains("Grant expired"));
                docs.close();
                assertTrue(root.activeScope().modal());
                root.handle(new Screen.Input(Screen.Key.ESCAPE));
                assertTrue(docs.openWindow());
                assertTrue(docs.editor.dirty());
                docs.close();
                root.handle(new Screen.Input(Screen.Key.ENTER));
                assertFalse(docs.openWindow());
            }
        } finally {
            Documents.clean(directory);
        }
    }
}
