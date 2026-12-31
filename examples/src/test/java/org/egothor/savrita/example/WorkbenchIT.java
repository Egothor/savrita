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

import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class WorkbenchIT {
    /**
     * Drives only public view and controller operations.
     * The driver renders a new frame after each input or resize.
     */
    private static final class Driver implements AutoCloseable {
        private final Resources data = new Resources("fixture");
        private final Root root;
        private Rect box = new Rect(0, 0, 40, 12);
        private Frame frame;

        Driver(Loopback http) {
            this(http, conflux.shared.SharedContext.create(error -> fail(error)));
        }

        Driver(Loopback http, conflux.shared.SharedContext shared) {
            root = new Workbench(data, http, true, shared, false).root();
            render();
        }

        void resize(int width, int height) {
            box = new Rect(0, 0, width, height);
            render();
        }

        void input(Screen.Input input) {
            root.handle(input);
            render();
        }

        void key(Screen.Key key) {
            input(new Screen.Input(key));
        }

        void click(int column, int row) {
            input(new Screen.Input(CLICK, column, row));
            input(new Screen.Input(RELEASE, column, row));
        }

        void render() {
            root.update(box, Palette.MONO);
            frame = new Frame(new Screen.Profile(box.width(), box.height(), true));
            root.paint(frame, box);
        }

        String row(int index) {
            return frame.row(index).stripTrailing();
        }

        void command(String label) {
            key(ESCAPE);
            for (int i = 0; i < 64; i++) {
                String item = selectedCommand();
                if (item.endsWith(": " + label)) {
                    key(ENTER);
                    return;
                }
                key(DOWN);
            }
            fail("Missing menu action " + label);
        }

        String selectedCommand() {
            for (int row = 2; row < box.height(); row++) {
                String text = frame.row(row).substring(0, 32).stripTrailing();
                if (text.startsWith(">")) {
                    return text.replaceFirst(" +(?:F[0-9]+|End|>)$", "");
                }
            }
            return "";
        }

        void theme(String name) {
            command("Theme");
            for (int index = 0; index < Workbench.THEMES.indexOf(name); index++) {
                key(DOWN);
            }
            key(ENTER);
            assertTrue(row(0).contains(name), row(0));
        }

        void waitFor(int index, String expected) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
            while (!row(index).contains(expected)) {
                if (System.nanoTime() > deadline) {
                    fail("Missing " + expected + " in " + row(index));
                }
                if (data.advance()) {
                    render();
                }
                Thread.yield();
            }
            System.out.println(row(index));
        }

        void settle() {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
            while (data.metrics().active() + data.metrics().pending() != 0) {
                assertTrue(System.nanoTime() < deadline, "Unfinished work");
                if (data.advance()) {
                    render();
                }
                Thread.yield();
            }
        }

        @Override
        public void close() {
            try (data; root) {}
        }
    }

    @Test
    void settingsAndInspectorShareTheLiveExplorerAndRestoreFocus() throws Exception {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.waitFor(6, "R0");
            ui.input(new Screen.Input(MNEMONIC, "s"));
            assertEquals("workspace", ui.root.focused());
            assertTrue(ui.row(3).contains("Settings"), ui.row(3));
            assertTrue(ui.row(10).contains("[ ON *] Notifications"));
            assertTrue(ui.row(12).contains("Rows:  (*) Compact"), ui.row(12));
            assertTrue(ui.row(15).contains("Review failed imports."));
            assertTrue(ui.row(16).contains("Notify the support team."));
            assertTrue(ui.row(22).contains(" Tab  Space select  Enter save  Esc cancel "));
            assertTrue(ui.row(20).substring(5, 57).isBlank(), ui.row(20));
            ui.input(new Screen.Input(MNEMONIC, "i"));
            assertEquals(3, ui.root.windows());
            assertTrue(ui.row(5).contains("Live inspector"), ui.row(5));
            assertTrue(ui.row(15).contains(" F9 Context   Esc Back "), ui.row(15));
            assertTrue(ui.row(12).substring(25, 71).isBlank(), ui.row(12));
            assertTrue(ui.row(13).contains("Read"), ui.row(13));
            ui.key(ENTER);
            ui.waitFor(8, "READY");
            ui.input(new Screen.Input(MNEMONIC, "s"));
            ui.key(END);
            for (int i = 0; i < 8; i++) {
                ui.key(BACKSPACE);
            }
            ui.input(FunctionKey.F8.input());
            assertTrue(ui.row(6).contains("Enter 1 to 32"));
            ui.input(new Screen.Input(TEXT, "Operations"));
            assertFalse(ui.row(6).contains("Enter 1 to 32"));
            ui.input(FunctionKey.F8.input());
            assertEquals(4, ui.root.windows());
            ui.click(1, 1);
            assertEquals("actions", ui.root.focused());
            ui.key(ESCAPE);
            assertEquals("workspace", ui.root.focused());
            ui.input(FunctionKey.F8.input());
            ui.key(ENTER);
            assertTrue(ui.row(2).contains("Operations"));
            ui.waitFor(3, "READY Local OK");
            assertTrue(ui.row(4).contains("Settings saved"));
            assertEquals(2, ui.root.windows());
            ui.input(new Screen.Input(MNEMONIC, "s"));
            assertTrue(ui.row(5).contains("Operations"));
            ui.key(ESCAPE);
            assertEquals(2, ui.root.windows());
        }
    }

    @Test
    void notificationSwitchDiscardsDraftAndAppliesConfirmedValue() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.click(8, 10);
            assertEquals("notify", ui.root.focused());
            assertTrue(ui.row(10).contains("[* OFF] Notifications"), ui.row(10));
            ui.key(ESCAPE);
            ui.input(FunctionKey.F2.input());
            assertTrue(ui.row(10).contains("[ ON *] Notifications"), ui.row(10));
            for (int i = 0; i < 4; i++) {
                ui.key(NEXT);
            }
            assertEquals("notify", ui.root.focused());
            ui.input(new Screen.Input(TEXT, " "));
            assertTrue(ui.row(10).contains("[* OFF] Notifications"), ui.row(10));
            ui.input(FunctionKey.F8.input());
            assertEquals(3, ui.root.windows());
            ui.key(ENTER);
            assertEquals(1, ui.root.windows());
            assertFalse(ui.row(4).contains("Settings saved"));
            ui.input(FunctionKey.F2.input());
            assertTrue(ui.row(10).contains("[* OFF] Notifications"), ui.row(10));
        }
    }

    @Test
    void invalidTokenReturnsToItsTabWithoutExposingTheSecret() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            ui.key(RIGHT);
            ui.input(new Screen.Input(CLICK, 22, 10));
            ui.root.inputSecret("secret".toCharArray());
            ui.render();
            ui.key(PREVIOUS);
            ui.key(PREVIOUS);
            ui.key(LEFT);
            ui.input(FunctionKey.F8.input());
            assertEquals("token", ui.root.focused());
            assertEquals(2, ui.root.windows());
            assertTrue(ui.row(10).contains("Invalid input"), ui.row(10));
            assertFalse(ui.row(10).contains("secret"));
            ui.key(END);
            for (int i = 0; i < 6; i++) {
                ui.key(BACKSPACE);
            }
            ui.root.inputSecret("AB-1234".toCharArray());
            ui.render();
            assertTrue(ui.row(10).contains("*******"));
            ui.input(FunctionKey.F8.input());
            assertEquals(3, ui.root.windows());
            ui.key(ENTER);
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            ui.key(RIGHT);
            assertFalse(ui.row(10).contains("*"));
        }
    }

    @Test
    void inlineThemeChoiceAppliesOnlyAfterConfirmation() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            ui.key(RIGHT);
            assertTrue(ui.row(12).contains("Theme: Limited"), ui.row(12));
            ui.input(new Screen.Input(CLICK, 5, 12));
            assertEquals("appearance", ui.root.focused());
            assertTrue(ui.row(12).contains("Theme: Light"), ui.row(12));
            ui.key(LEFT);
            assertTrue(ui.row(12).contains("Theme: Dark"));
            ui.key(ESCAPE);
            assertTrue(ui.row(0).contains("Limited"));
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            ui.key(RIGHT);
            ui.input(new Screen.Input(CLICK, 5, 12));
            ui.input(FunctionKey.F8.input());
            ui.key(ENTER);
            assertTrue(ui.row(0).contains("Light"), ui.row(0));
        }
    }

    @Test
    void alertGridAndFlowRearrangeWhenSettingsIsNarrowed() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            assertTrue(ui.row(8).contains("Alerts:    Errors"), ui.row(8));
            assertTrue(ui.row(8).contains("Initial view"));
            assertTrue(ui.row(12).contains("Threshold"), ui.row(12));
            assertTrue(ui.row(12).contains("Retries"), ui.row(12));
            ui.click(36, 12);
            assertEquals("retries", ui.root.focused());
            ui.input(new Screen.Input(MNEMONIC, "r"));
            for (int i = 0; i < 12; i++) {
                ui.key(LEFT);
            }
            assertTrue(ui.row(13).contains("Remote storage"), ui.row(13));
            ui.key(LEFT);
            ui.key(ENTER);
            assertEquals("retries", ui.root.focused());
            assertTrue(ui.row(13).contains("Retries"), ui.row(13));
            assertTrue(ui.row(14).contains("Remote storage"), ui.row(14));
            ui.key(ESCAPE);
        }
    }

    /**
     * Confirms independent selection and the generated binding through the live dialog.
     * The test selects all three alert categories and enables remote storage before saving.
     */
    @Test
    void allAlertsAndRemoteStorageSurviveConfirmation() {
        conflux.shared.SharedContext shared = conflux.shared.SharedContext.create(error -> fail(error));
        try (Driver ui = new Driver(null, shared)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            for (int y = 8; y <= 10; y++) {
                ui.input(new Screen.Input(CLICK, 12, y));
            }
            ui.input(new Screen.Input(CLICK, 12, 13));
            ui.input(FunctionKey.F8.input());
            ui.key(ENTER);
            Settings.Saved saved = shared.snapshot(Workbench.PREFERENCES).value().orElseThrow();
            assertEquals(java.util.Set.of(0, 1, 2), saved.alerts());
            assertTrue(saved.remoteStorage());
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            assertTrue(ui.row(13).contains("[x] Remote storage"), ui.row(13));
            ui.key(ESCAPE);
            ui.waitFor(6, "R0");
            ui.settle();
            ui.key(ENTER);
            ui.waitFor(2, "* R0");
            ui.input(FunctionKey.F10.input());
            assertTrue(ui.row(0).contains("Save R0 to remote demo store?"), ui.row(0));
            ui.key(ENTER);
            ui.waitFor(4, "UNKNOWN R0");
            ui.settle();
            ui.command("Resolve");
            ui.waitFor(4, "Saved R0");
        }
    }

    /**
     * A grab away from the thumb origin must follow the pointer until release.
     * The test drags the horizontal policy scrollbar in both directions.
     */
    @Test
    void accessPolicyThumbDragsInBothDirections() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            ui.key(RIGHT);
            String policy = "The token is discarded when Settings closes.";
            policy += " ".repeat(58 - policy.length()) + "  Preferences apply to this session only.";
            assertEquals(policy.substring(0, 52), ui.row(13).substring(5, 57));
            ui.input(new Screen.Input(CLICK, 14, 19));
            assertEquals(0, ui.root.offset("policy"));
            ui.input(new Screen.Input(DRAG, 38, 19));
            int offset = ui.root.offset("policy");
            assertTrue(offset > 0);
            assertEquals(policy.substring(offset, offset + 52), ui.row(13).substring(5, 57));
            ui.input(new Screen.Input(DRAG, 70, 19));
            assertTrue(ui.row(13).contains("Preferences apply"), ui.row(13));
            assertEquals(policy.substring(51).stripTrailing(), ui.row(13).substring(5, 57).stripTrailing());
            ui.input(new Screen.Input(DRAG, 14, 19));
            assertEquals(0, ui.root.offset("policy"));
            ui.input(new Screen.Input(RELEASE, 14, 19));
            ui.input(new Screen.Input(DRAG, 50, 19));
            assertEquals(0, ui.root.offset("policy"));
            ui.input(new Screen.Input(CLICK, 55, 19));
            assertTrue(ui.root.offset("policy") > 0);
        }
    }

    @Test
    void switchingSettingsTabsKeepsTheWindowBackgroundWhileTheTabStripHasFocus() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Dark");
            ui.input(FunctionKey.F2.input());
            Screen.Profile profile = new Screen.Profile(100, 25, false, Palette.RGB);
            for (int x : new int[]{20, 30, 10}) {
                ui.input(new Screen.Input(CLICK, x, 7));
                assertEquals("tabs", ui.root.focused());
                ui.root.update(ui.box, Palette.RGB);
                Frame frame = new Frame(profile);
                ui.root.paint(frame, ui.box);
                assertEquals(0x172f49, frame.ink(x, 7).background());
                assertEquals(' ', frame.row(20).charAt(50));
                int emptyRow = x == 10 ? 13 : 15;
                assertEquals(' ', frame.row(emptyRow).charAt(50));
                assertEquals(0xfff7e2, frame.ink(50, emptyRow).background(), "tab at " + x);
                assertEquals(0xfff7e2, frame.ink(50, 6).background());
            }
        }
    }

    @Test
    void alertListsKeepTheWindowBackgroundBeyondEachOption() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Dark");
            ui.input(FunctionKey.F2.input());
            ui.key(NEXT);
            ui.key(RIGHT);
            for (String id : List.of("alerts", "source")) {
                ui.root.focus(id);
                ui.root.update(ui.box, Palette.RGB);
                Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
                ui.root.paint(frame, ui.box);
                int window = frame.ink(50, 20).background();
                for (int y = 8; y <= 11; y++) {
                    for (int x : new int[]{28, 55}) {
                        assertEquals(' ', frame.row(y).charAt(x));
                        assertEquals(window, frame.ink(x, y).background(), id + " " + x + "," + y);
                    }
                }
                int row = id.equals("alerts") ? 8 : 9;
                int column = frame.row(row).indexOf(id.equals("alerts") ? "Errors" : "Table");
                assertTrue(column >= 0, frame.row(row));
                assertEquals(0x67dfcc, frame.ink(column, row).background());
            }
        }
    }

    @Test
    void settingsKeepsTheWindowBackgroundOutsideWrittenCells() {
        for (String theme : List.of("Dark", "Light")) {
            try (Driver ui = new Driver(null)) {
                ui.resize(100, 25);
                ui.theme(theme);
                ui.input(FunctionKey.F2.input());
                ui.root.update(ui.box, Palette.RGB);
                Screen.Profile profile = new Screen.Profile(100, 25, false, Palette.RGB);
                Frame frame = new Frame(profile);
                ui.root.paint(frame, ui.box);
                int window = frame.ink(50, 20).background();
                for (int y : new int[]{6, 15}) {
                    assertEquals(' ', frame.row(y).charAt(50));
                    assertEquals(window, frame.ink(50, y).background(), theme);
                }
                for (int y : new int[]{8, 9}) {
                    assertEquals(' ', frame.row(y).charAt(50));
                    assertEquals(frame.ink(40, y).background(), frame.ink(50, y).background(), theme);
                }
                if (theme.equals("Dark")) {
                    assertEquals(0x74dfdd, frame.ink(8, 5).background());
                    assertEquals(0xdceaf2, frame.ink(8, 8).background());
                    assertEquals(0x175a79, frame.ink(frame.row(8).indexOf("▼"), 8).background());
                    assertEquals(0x17668a, frame.ink(frame.row(21).indexOf("Save"), 21).background());
                }
                ui.root.focus("filter");
                ui.root.update(ui.box, Palette.RGB);
                frame = new Frame(profile);
                ui.root.paint(frame, ui.box);
                assertEquals(window, frame.ink(50, 6).background());
                assertEquals(frame.ink(40, 8).background(), frame.ink(50, 8).background());
                if (theme.equals("Dark")) {
                    assertEquals(0xdceaf2, frame.ink(8, 5).background());
                    assertEquals(0x74dfdd, frame.ink(8, 8).background());
                }
            }
        }
    }

    /**
     * Inspect actual cell styles, including unused space in the focused action bar.
     * The test checks the retro theme against the rendered confirmation and combo cells.
     */
    @Test
    void retroConfirmationAndGeneralComboUseDistinctSurfaces() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Retro");
            ui.input(FunctionKey.F2.input());
            ui.root.update(ui.box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
            ui.root.paint(frame, ui.box);
            int arrow = frame.row(10).indexOf("▼");
            assertTrue(arrow > 0, frame.row(10));
            assertNotEquals(frame.ink(arrow - 1, 10).background(), frame.ink(arrow, 10).background());
            ui.input(FunctionKey.F8.input());
            ui.root.update(ui.box, Palette.RGB);
            frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
            ui.root.paint(frame, ui.box);
            assertTrue(frame.row(9).contains("Confirm"));
            assertEquals(0xd7d7d7, frame.ink(45, 9).background());
            assertFalse(frame.ink(45, 9).reverse());
            assertNotEquals(frame.ink(45, 9).background(), frame.ink(15, 9).background());
        }
    }

    /**
     * Default action stays visible and has window-local precedence over selection.
     * The test distinguishes the combo selection from the window save command.
     */
    @Test
    void settingsEnterSavesWhileSpaceSelectsAndMemoKeepsNewlines() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            assertTrue(ui.row(21).contains("Save * "), ui.row(21));
            ui.root.update(ui.box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
            ui.root.paint(frame, ui.box);
            assertTrue(frame.row(21).contains("Save ↵ "), frame.row(21));
            ui.root.focus("filter");
            ui.input(new Screen.Input(TEXT, " "));
            ui.key(DOWN);
            ui.key(ENTER);
            assertEquals(2, ui.root.windows());
            assertTrue(ui.row(8).contains("Filter: even"));
            ui.root.focus("notes");
            ui.key(ENTER);
            assertEquals(2, ui.root.windows());
            ui.root.focus("tabs");
            ui.key(RIGHT);
            ui.root.focus("alerts");
            ui.input(new Screen.Input(TEXT, " "));
            assertTrue(ui.row(8).contains("Alerts: >* Errors"), ui.row(8));
            ui.key(ENTER);
            assertEquals(3, ui.root.windows());
            assertTrue(ui.row(9).contains("Confirm * "), ui.row(9));
            ui.key(RIGHT);
            ui.input(new Screen.Input(TEXT, " "));
            assertEquals(2, ui.root.windows());
            assertEquals("alerts", ui.root.focused());
            ui.key(ENTER);
            ui.key(ENTER);
            assertEquals(1, ui.root.windows());
        }
    }

    @Test
    void annotatedSettingsDropdownAndTabPagesUseWindowLocalInput() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(new Screen.Input(MNEMONIC, "s"));
            ui.key(NEXT);
            assertEquals("tabs", ui.root.focused());
            ui.key(NEXT);
            assertEquals("filter", ui.root.focused());
            ui.input(new Screen.Input(TEXT, " "));
            int entry = ui.row(9).indexOf("all");
            assertTrue(entry >= 0, ui.row(9));
            assertEquals(entry, ui.row(10).indexOf("even"), ui.row(10));
            ui.click(10, 10);
            assertTrue(ui.row(8).contains("Filter: even"));
            ui.key(PREVIOUS);
            ui.key(RIGHT);
            assertTrue(ui.row(8).contains("Alerts:    Errors"), ui.row(8));
            ui.key(RIGHT);
            assertTrue(ui.row(9).substring(5, 57).isBlank());
            assertTrue(ui.row(10).contains("Token"));
            ui.click(12, 10);
            ui.root.inputSecret("secret".toCharArray());
            ui.render();
            assertFalse(ui.row(10).contains("secret"));
            assertTrue(ui.row(10).contains("******"));
            ui.key(ESCAPE);
            assertEquals(1, ui.root.windows());
            assertEquals("table", ui.root.focused());
        }
    }

    @Test
    void switchContextShortcutsAndMouseTracksAreInteractive() throws Exception {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.waitFor(6, "R0");
            assertTrue(ui.row(1).startsWith("Menu Browse Query Probe Action Display"));
            assertTrue(ui.row(24).contains("-F10 Save selected"));
            ui.input(FunctionKey.F10.input());
            assertEquals(1, ui.root.windows());
            ui.key(ESCAPE);
            for (int i = 0; i < 21; i++) {
                ui.key(DOWN);
            }
            assertTrue(java.util.stream.IntStream.range(2, 25).anyMatch(i -> ui.row(i).contains("Save selected")));
            assertTrue(java.util.stream.IntStream.range(2, 25).anyMatch(i -> ui.row(i).contains("F10")));
            ui.key(ESCAPE);
            ui.input(FunctionKey.F4.input());
            assertEquals("list", ui.root.focused());
            ui.input(FunctionKey.F9.input());
            assertTrue(ui.row(5).contains("Query: All"));
            ui.key(ESCAPE);
            ui.input(FunctionKey.F4.input());
            assertEquals("tree", ui.root.focused());
            ui.input(FunctionKey.F4.input());
            assertEquals("table", ui.root.focused());
            ui.input(new Screen.Input(CLICK, 2, 6));
            assertTrue(ui.row(24).contains(" F10 Save selected"));
            ui.input(new Screen.Input(CLICK, 2, 24));
            assertEquals("workspace", ui.root.focused());
            ui.input(new Screen.Input(CLICK, 8, 10));
            assertTrue(ui.row(10).contains("[* OFF] Notifications"));
            ui.click(10, 13);
            assertTrue(ui.row(13).contains("(*) Comfortable"), ui.row(13));
            ui.click(18, 5);
            ui.input(new Screen.Input(TEXT, "A"));
            assertTrue(ui.row(5).contains("AExplorer"));
            int next = ui.row(5).indexOf("Explorer");
            assertNotEquals(ui.frame.ink(next - 1, 5).reverse(), ui.frame.ink(next, 5).reverse());
            ui.key(ESCAPE);
            int track = ui.row(7).indexOf('#');
            assertTrue(track > 0);
            ui.input(new Screen.Input(CLICK, track, 7));
            ui.input(new Screen.Input(DRAG, track, 22));
            ui.input(new Screen.Input(RELEASE, track, 22));
            ui.waitFor(6, "R9999982");
            ui.input(new Screen.Input(DRAG, track, 7));
            assertTrue(ui.row(6).contains("R9999982"));
        }
    }

    @Test
    void clockTicksThroughOwnerQueueDuringModalInteraction() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            String before = ui.row(24).substring(91);
            assertTrue(before.matches("[0-9]{2}:[0-9]{2}:[0-9]{2}"));
            ui.input(new Screen.Input(MNEMONIC, "s"));
            ui.input(FunctionKey.F8.input());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            while (ui.row(24).endsWith(before)) {
                assertTrue(System.nanoTime() < deadline);
                if (ui.data.advance()) {
                    ui.render();
                }
                java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            }
            assertEquals("actions", ui.root.focused());
        }
    }

    @Test
    void settingsButtonsCancelOutsideAndActivateOnlyOnRelease() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            ui.input(new Screen.Input(CLICK, 8, 21));
            assertTrue(ui.row(21).contains("<> Save *  >"), ui.row(21));
            assertEquals(2, ui.root.windows());
            ui.input(new Screen.Input(DRAG, 20, 21));
            assertFalse(ui.row(21).contains("<> Save *  >"));
            ui.input(new Screen.Input(RELEASE, 20, 21));
            assertEquals(2, ui.root.windows());
            ui.input(new Screen.Input(CLICK, 8, 21));
            ui.input(new Screen.Input(RELEASE, 8, 21));
            assertEquals(3, ui.root.windows());
            ui.key(ESCAPE);
            ui.input(new Screen.Input(CLICK, 8, 21));
            ui.key(ESCAPE);
            ui.input(new Screen.Input(RELEASE, 8, 21));
            assertEquals(2, ui.root.windows());
            ui.key(ESCAPE);
            assertEquals(1, ui.root.windows());
        }
    }

    @Test
    void creamForegroundFollowsActivationAndButtonGapIsInert() {
        try (Resources data = new Resources("fixture"); Root root = new Workbench(data, null, false, false).root()) {
            Rect box = new Rect(0, 0, 100, 25);
            Screen.Profile profile = new Screen.Profile(100, 25, false, Palette.RGB);
            root.handle(new Screen.Input(MNEMONIC, "s"));
            root.update(box, Palette.RGB);
            Frame frame = new Frame(profile);
            root.paint(frame, box);
            assertEquals(0xfff7e2, frame.ink(20, 4).background());
            assertEquals(0xfff7e2, frame.ink(18, 21).background());
            assertTrue(frame.row(3).contains("[■]"));
            assertTrue(frame.row(22).contains("◢"));
            root.click(18, 21);
            assertEquals(2, root.windows());
            root.handle(new Screen.Input(MNEMONIC, "i"));
            root.update(box, Palette.RGB);
            frame = new Frame(profile);
            root.paint(frame, box);
            assertEquals(0x243855, frame.ink(20, 4).background());
            assertEquals(0xfff7e2, frame.ink(40, 6).background());
            for (int x : new int[]{25, 39, 53, 67, 70}) {
                assertEquals(frame.ink(x, 12).background(), frame.ink(x, 13).background());
                assertFalse(frame.ink(x, 13).reverse());
            }
            assertEquals(0xffcc62, frame.ink(26, 13).background());
            assertEquals(0x17668a, frame.ink(42, 13).background());
            assertEquals(0x17668a, frame.ink(56, 13).background());
            root.click(27, 5);
            root.update(box, Palette.RGB);
            frame = new Frame(profile);
            root.paint(frame, box);
            assertEquals(0xfff7e2, frame.ink(20, 4).background());
            assertEquals("actions", root.focused());
            root.click(7, 3);
            assertEquals(1, root.windows());
        }
    }

    @Test
    void reportOutlineExpandsInPlaceAndSupportsPointerCollapse() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Report outline");
            assertTrue(ui.row(5).contains("- Imports"));
            assertTrue(ui.row(6).contains("+ Daily imports"));
            ui.key(RIGHT);
            ui.key(RIGHT);
            assertTrue(ui.row(7).contains(". Queued"));
            assertTrue(ui.row(5).contains("- Imports"));
            ui.click(13, 6);
            assertTrue(ui.row(6).contains("+ Daily imports"));
            assertFalse(ui.row(7).contains("Queued"));
            ui.key(ESCAPE);
            assertEquals("table", ui.root.focused());
        }
    }

    @Test
    void formSourceUsesThemeRolesAndScrollsToTheValidationExample() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Light");
            ui.theme("Dark");
            ui.command("Form source");
            assertEquals("code", ui.root.focused());
            assertTrue(ui.row(8).contains("public composition API"));
            assertTrue(ui.row(10).contains("public final class Preferences"));
            Rect box = new Rect(0, 0, 100, 25);
            ui.root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
            ui.root.paint(frame, box);
            assertEquals(0x84cc88, frame.ink(9, 8).foreground());
            assertEquals(0x5bdbe5, frame.ink(9, 10).foreground());
            assertEquals(0xffce65, frame.ink(22, 9).foreground());
            ui.key(END);
            assertTrue(ui.row(12).contains("rules.validate(root)"), ui.row(12));
            ui.key(ESCAPE);
            assertEquals("table", ui.root.focused());
        }
    }

    /**
     * Compare uncovered cells of the action row with the surrounding dialog surface.
     * The test repeats the comparison for each workbench theme.
     */
    @Test
    void focusedActionsKeepDialogBackgroundAcrossThemes() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            for (String theme : Workbench.THEMES) {
                ui.theme(theme);
                for (String command : List.of("About", "Keyboard guide", "Calendar", "Report options")) {
                    ui.command(command);
                    if (command.equals("Calendar")) {
                        ui.root.focus("buttons");
                    } else if (command.equals("Report options")) {
                        ui.root.focus("draft-actions");
                    }
                    ui.root.update(ui.box, Palette.RGB);
                    Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
                    ui.root.paint(frame, ui.box);
                    String button = switch (command) {
                        case "Calendar" -> "Cancel";
                        case "Report options" -> "Save";
                        default -> "Close";
                    };
                    int x = switch (command) {
                        case "Keyboard guide" -> 55;
                        case "Calendar" -> 39;
                        case "Report options" -> 47;
                        default -> 54;
                    };
                    int y = java.util.stream.IntStream.range(1, 24)
                            .filter(row -> frame.row(row).contains(button)).findFirst().orElseThrow();
                    String context = theme + " " + command + " " + frame.row(y);
                    assertEquals(frame.ink(x, y - 1).background(), frame.ink(x, y).background(), context);
                    assertFalse(frame.ink(x, y).reverse(), context);
                    if (theme.equals("Dark") || theme.equals("Retro")) {
                        assertNotEquals(frame.ink(x, y).background(),
                                frame.ink(frame.row(y).indexOf(button), y).background(), context);
                    }
                    ui.key(ESCAPE);
                }
            }
        }
    }

    @Test
    void displayMenuOpensTextToolsAndReturnsToTheExplorer() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("About");
            assertTrue(ui.row(3).contains("About"));
            assertTrue(ui.row(4).contains("###"), ui.row(4));
            assertTrue(ui.row(4).contains("Data explorer"), ui.row(4));
            assertTrue(ui.row(6).contains("Java 25"), ui.row(6));
            ui.key(ESCAPE);
            ui.command("Keyboard guide");
            assertTrue(ui.row(3).contains("Keyboard guide"));
            assertTrue(ui.row(4).contains("F2 opens"));
            ui.input(new Screen.Input(CLICK, 58, 12));
            assertEquals("position", ui.root.focused());
            assertTrue(ui.row(12).contains("application."), ui.row(12));
            ui.key(HOME);
            assertTrue(ui.row(4).contains("F2 opens"));
            ui.input(new Screen.Input(CLICK, 58, 4));
            ui.input(new Screen.Input(DRAG, 58, 12));
            assertTrue(ui.row(12).contains("application."), ui.row(12));
            ui.input(new Screen.Input(MNEMONIC, "r"));
            for (int i = 0; i < 5; i++) {
                ui.key(DOWN);
            }
            ui.key(ENTER);
            assertEquals("close", ui.root.focused());
            ui.key(ESCAPE);
            ui.command("Calendar");
            assertTrue(ui.row(3).contains("Report date"));
            assertTrue(ui.row(12).contains("* Report day"));
            ui.key(HOME);
            assertTrue(ui.row(6).contains("+ 1"));
            ui.key(RIGHT);
            ui.key(NEXT);
            ui.key(ENTER);
            assertTrue(ui.row(4).contains("Report date"));
            ui.command("Editable grid");
            ui.key(ENTER);
            ui.input(new Screen.Input(TEXT, "1"));
            ui.key(ENTER);
            assertTrue(ui.row(7).contains("Imports1"));
            ui.input(new Screen.Input(TEXT, " "));
            ui.key(RIGHT);
            ui.key(DOWN);
            assertTrue(ui.row(7).contains("*Imports1"), ui.row(7));
            assertTrue(ui.row(8).contains(">Support"), ui.row(8));
            assertTrue(ui.row(6).contains("Marked: 2 x 2"), ui.row(6));
            assertTrue(ui.row(7).contains("First: Imports1"), ui.row(7));
            ui.input(new Screen.Input(TEXT, " "));
            assertTrue(ui.row(7).contains(" Imports1"));
            ui.key(ESCAPE);
            ui.command("Choose file");
            ui.waitFor(5, "Archive");
            ui.key(ENTER);
            ui.waitFor(6, "Previous.csv");
            assertTrue(ui.row(5).contains("..  Backspace up"), ui.row(5));
            ui.key(ENTER);
            assertTrue(ui.row(4).contains("Previous.csv"));
            ui.command("Text charts");
            assertTrue(ui.row(5).contains("Trend"));
            assertTrue(ui.row(10).contains("70% ==="), ui.row(10));
            ui.key(RIGHT);
            assertTrue(ui.row(6).contains("20%"));
            ui.key(RIGHT);
            assertTrue(ui.row(6).contains("100%"));
            assertTrue(ui.row(13).contains("08:00"), ui.row(13));
            ui.key(RIGHT);
            assertTrue(ui.row(13).contains("19:00"), ui.row(13));
            ui.key(RIGHT);
            assertTrue(ui.row(6).contains("Import rates"), ui.row(6));
            ui.key(RIGHT);
            assertTrue(ui.row(6).contains("Imports above"), ui.row(6));
            assertTrue(ui.row(10).contains("------------"), ui.row(10));
            ui.key(ESCAPE);
            assertEquals("table", ui.root.focused());
        }
    }

    @Test
    void reportPagesRespondToKeyboardAndPointerNavigation() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Report pages");
            assertTrue(ui.row(5).contains("Current report"));
            assertTrue(ui.row(11).contains("1/2"), ui.row(11));
            ui.key(PAGE_DOWN);
            assertTrue(ui.row(5).contains("Request counters"));
            assertTrue(ui.row(11).contains("2/2"));
            ui.input(new Screen.Input(CLICK, 12, 11));
            assertTrue(ui.row(5).contains("Current report"));
            ui.key(ESCAPE);
            assertEquals("table", ui.root.focused());
        }
    }

    @Test
    void retroThemeDrawsShadowsAndSlantedTabsWithReadableInk() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Retro");
            ui.input(FunctionKey.F2.input());
            Rect box = new Rect(0, 0, 100, 25);
            for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16)) {
                ui.root.update(box, palette);
                Frame frame = new Frame(new Screen.Profile(100, 25, false, palette));
                ui.root.paint(frame, box);
                assertEquals(palette.map(0x060c1a), frame.ink(58, 12).background());
                assertEquals(palette.map(0x060c1a), frame.ink(8, 23).background());
                assertTrue(frame.row(9).contains("General"), frame.row(9));
                assertTrue(frame.row(9).contains("◢"), frame.row(9));
                assertTrue(frame.row(9).contains("◣"));
                assertTrue(frame.row(9).contains("─"));
                assertNotEquals(frame.ink(8, 9).background(), frame.ink(18, 9).background());
                assertTrue(Palette.contrast(frame.ink(8, 9).foreground(),
                        frame.ink(8, 9).background()) >= 4.5);
            }
        }
    }

    @Test
    void builtInThemesAvoidUnreadableMappedInkInExplorerAndForm() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            Rect box = new Rect(0, 0, 100, 25);
            for (int i = 0; i < Workbench.THEMES.size(); i++) {
                ui.theme(Workbench.THEMES.get(i));
                for (boolean settings : new boolean[]{false, true}) {
                    if (settings) {
                        ui.input(FunctionKey.F2.input());
                    }
                    for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16)) {
                        ui.root.update(box, palette);
                        Frame frame = new Frame(new Screen.Profile(100, 25, false, palette));
                        ui.root.paint(frame, box);
                        for (int y = 0; y < box.height(); y++) {
                            for (int x = 0; x < box.width(); x++) {
                                org.egothor.savrita.render.Ink ink = frame.ink(x, y);
                                if (ink.foreground() >= 0 && ink.background() >= 0) {
                                    double contrast = Palette.contrast(ink.foreground(), ink.background());
                                    assertTrue(contrast >= 2.0, "Contrast " + contrast + " at " + x + "," + y);
                                }
                            }
                        }
                        assertTrue(Palette.contrast(frame.ink(1, 0).foreground(),
                                frame.ink(1, 0).background()) >= 4.5);
                    }
                    if (settings) {
                        ui.key(ESCAPE);
                    }
                }
            }
        }
    }

    @Test
    void effectiveWorkbenchColorsFollowEveryProfile() {
        try (Resources data = new Resources("fixture"); Root root = new Workbench(data, null, false, false).root()) {
            Rect box = new Rect(0, 0, 100, 25);
            for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16, Palette.MONO)) {
                root.update(box, palette);
                Frame frame = new Frame(new Screen.Profile(100, 25, true, palette));
                root.paint(frame, box);
                int header = frame.ink(0, 0).background();
                assertEquals(palette.map(0x17469a), header);
                assertEquals(palette.map(0x0c828d), frame.ink(0, 1).background());
                if (palette != Palette.MONO) {
                    assertNotEquals(header >> 16, header & 255);
                    assertNotEquals(frame.ink(1, 6).background(), frame.ink(1, 7).background());
                    assertNotEquals(frame.ink(1, 24), frame.ink(50, 24));
                    assertTrue(frame.row(6).startsWith(">"));
                    root.handle(new Screen.Input(MNEMONIC, "s"));
                    root.focus("actions");
                    root.update(box, palette);
                    Frame settings = new Frame(new Screen.Profile(100, 25, true, palette));
                    root.paint(settings, box);
                    assertEquals(palette.map(0x17668a), settings.ink(6, 10).background());
                    assertNotEquals(settings.ink(6, 21).background(), settings.ink(20, 21).background());
                    root.handle(new Screen.Input(ESCAPE));
                }
            }
        }
    }

    @Test
    void pointerSelectionAndWheelUseTheSameLocalAndLoopbackWorkbench() throws Exception {
        for (boolean remote : new boolean[]{false, true}) {
            try (Loopback http = remote ? new Loopback() : null; Driver ui = new Driver(http)) {
                ui.waitFor(6, "R0");
                ui.input(new Screen.Input(CLICK, 2, 6));
                assertTrue(ui.row(2).contains("* R0"));
                ui.input(new Screen.Input(WHEEL_DOWN, 2, 6));
                ui.key(ENTER);
                assertTrue(ui.row(2).contains("* R1"));
                ui.input(new Screen.Input(CLICK, 1, 1));
                assertTrue(ui.row(2).contains("Browse: Table"));
                ui.key(ESCAPE);
                assertEquals("table", ui.root.focused());
            }
        }
    }

    @Test
    void localAndHttpUseTheSameKeyboardPathAndGuardedAction() throws Exception {
        for (boolean remote : new boolean[]{false, true}) {
            try (Loopback http = remote ? new Loopback() : null; Driver ui = new Driver(http)) {
                ui.waitFor(6, "R0");
                ui.key(ENTER);
                assertTrue(ui.row(2).contains("* R0"));
                ui.command("Cursor list");
                ui.waitFor(6, "R0");
                assertTrue(ui.row(2).contains("* R0"));
                ui.key(RIGHT);
                ui.waitFor(6, "R16");
                ui.key(LEFT);
                ui.waitFor(6, "R0");
                ui.command("Tree");
                ui.waitFor(6, "R0");
                ui.key(RIGHT);
                ui.waitFor(6, "R0.0");
                ui.command("Tree next");
                ui.waitFor(6, "R0.16");
                ui.command("Tree previous");
                ui.waitFor(6, "R0.0");
                ui.command("Tree");
                ui.key(LEFT);
                ui.waitFor(6, "R0");
                ui.command("Table");
                ui.waitFor(6, "R0");
                ui.command("Table jump");
                ui.input(new Screen.Input(TEXT, "9999999"));
                ui.key(NEXT);
                ui.key(ENTER);
                ui.waitFor(6, "R9999999");
                ui.key(ENTER);
                ui.waitFor(2, "* R9999999");
                ui.command("Cursor list");
                ui.waitFor(6, "R0");
                assertTrue(ui.row(2).contains("Unresolved R9999999"));
                ui.command("Table");
                ui.waitFor(6, "R9999999");
                ui.command("Save selected");
                assertTrue(ui.row(0).contains(remote ? "Save R9999999 to remote demo store?" : "Save R9999999?"));
                ui.resize(100, 20);
                ui.key(ENTER);
                ui.waitFor(4, "UNKNOWN R9999999");
                ui.settle();
                ui.command("Resolve");
                ui.waitFor(4, "Saved R9999999");
                ui.theme("Retro");
                ui.theme("Dark");
                ui.resize(40, 12);
                ui.command("Empty");
                ui.waitFor(5, "Empty");
                assertTrue(ui.row(2).contains("No selection"));
                ui.command("All");
                ui.waitFor(6, "R0");
                ui.command("Table");
                ui.key(ENTER);
                assertTrue(ui.row(2).contains("* R0"));
                ui.command("Deny access");
                ui.waitFor(3, "FORBIDDEN");
                assertFalse(ui.row(2).contains("R0"));
                ui.command("New scope");
                ui.waitFor(6, "R0");
                assertTrue(ui.row(2).contains("No selection"));
            }
        }
    }

    @Test
    void realFailuresRetainEligibleProbeAndLeaveReadyRecordsInteractive() throws Exception {
        try (Loopback http = new Loopback(); Driver ui = new Driver(http)) {
            ui.waitFor(6, "R0");
            ui.command("Read");
            ui.waitFor(3, "READY Loopback OK");
            ui.command("Unavailable");
            ui.waitFor(3, "FAILED UNAVAILABLE (stale)");
            ui.resize(100, 25);
            ui.command("Error details");
            assertEquals(2, ui.root.windows());
            assertTrue(ui.row(5).contains("Error: UNAVAILABLE"));
            assertTrue(ui.row(6).contains("service is unavailable"), ui.row(6) + " / " + ui.row(7));
            ui.input(new Screen.Input(CLICK, 11, 13));
            ui.input(new Screen.Input(RELEASE, 11, 13));
            assertEquals("report", ui.root.focused());
            assertTrue(ui.row(6).contains("Operation: Read probe"));
            assertTrue(ui.row(10).contains("Retained result: stale"));
            assertFalse(ui.row(10).contains("Loopback OK"));
            ui.key(END);
            assertTrue(ui.row(12).contains("Probe / Retry"), ui.row(12));
            ui.key(ENTER);
            assertTrue(ui.row(6).contains("service is unavailable"), ui.row(6) + " / " + ui.row(7));
            ui.key(ESCAPE);
            assertEquals("table", ui.root.focused());
            ui.resize(40, 12);
            ui.command("Retry");
            ui.waitFor(3, "READY Loopback OK");
            ui.command("Empty result");
            ui.waitFor(3, "READY (empty)");
            ui.command("Timeout");
            assertTrue(http.awaitRequest(1, TimeUnit.SECONDS));
            assertTrue(ui.row(3).contains("LOADING"));
            ui.command("Table");
            ui.key(DOWN);
            ui.key(ENTER);
            assertTrue(ui.row(2).contains("* R1"));
            ui.waitFor(3, "TIMEOUT");
            http.stopServer();
            ui.command("Read");
            ui.waitFor(3, "FAILED UNAVAILABLE");
            ui.command("Table");
            ui.key(DOWN);
            ui.key(ENTER);
            assertTrue(ui.row(2).contains("* R2"));
        }
    }

    @Test
    void exactBodyLimitAcceptedAndExcessRejectedBeforeParsing() throws Exception {
        try (Loopback http = new Loopback(); Resources data = new Resources("fixture")) {
            Resources.Read<String, String> read = data.<String, String>resource();
            read.load("limit", http);
            while (read.snapshot().state() == Resources.State.LOADING) {
                data.advance();
                Thread.yield();
            }
            assertEquals(1024, read.snapshot().value().length());
            read.load("large", http);
            while (read.snapshot().state() == Resources.State.LOADING) {
                data.advance();
                Thread.yield();
            }
            assertEquals(Resources.Problem.INVALID_RESPONSE, read.snapshot().problem());
            assertNull(read.snapshot().value());
        }
    }

    @Test
    void indexedAndCursorWirePagesMatchGeneratedLocalDomainRecords() throws Exception {
        try (Loopback http = new Loopback(); Resources data = new Resources("fixture")) {
            for (Records.Kind kind : Records.Kind.values()) {
                Records source = new Records(kind, http);
                Records local = new Records(kind, null);
                PageSource.Request request = new PageSource.Request("reverse", kind == Records.Kind.TREE ? "R0" : null,
                        kind == Records.Kind.TABLE ? 9_999_994 : 0, null, 16);
                try (Resources.PageLease page = data.page(source, request)) {
                    while (page.snapshot().state() == Resources.State.LOADING) {
                        data.advance();
                        Thread.yield();
                    }
                    assertEquals(local.load(request, null).result().toCompletableFuture().join(),
                            page.snapshot().value());
                }
            }
        }
    }

    @Test
    void reportOptionsAreGeneratedAndDiscardedOnCancel() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Report options");
            assertTrue(ui.row(1).contains("Report options"), ui.row(1));
            assertTrue(ui.row(3).contains("Name"), ui.row(3));
            ui.root.focus("limited");
            ui.render();
            ui.input(new Screen.Input(TEXT, " "));
            ui.render();
            assertTrue(ui.row(6).contains("OFF"), ui.row(6));
            ui.key(ESCAPE);
            ui.command("Report options");
            ui.root.focus("limited");
            ui.render();
            assertTrue(java.util.stream.IntStream.range(2, 16).anyMatch(i -> ui.row(i).contains("ON") &&
                    ui.row(i).contains("Limit rows")), ui.frame.row(6));
            ui.key(ESCAPE);
        }
    }

    @Test
    void displayMenuOpensStableThemeSubmenuByMouseAndKeyboard() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(new Screen.Input(CLICK, ui.row(1).indexOf("Display"), 1));
            String first = ui.row(2);
            assertTrue(first.contains("Display: Theme"), first);
            assertTrue(ui.row(7).contains("-".repeat(32)), ui.row(7));
            ui.input(new Screen.Input(CLICK, 44, 7));
            assertTrue(ui.row(2).contains("Display: Theme"));
            ui.key(DOWN);
            assertTrue(ui.row(2).contains("Display: Theme"));
            ui.key(UP);
            ui.key(RIGHT);
            assertTrue(ui.row(2).contains("( ) Theme: Dark"), ui.row(2));
            assertTrue(ui.row(4).contains("(*) Theme: Limited"), ui.row(4));
            ui.key(ESCAPE);
            assertTrue(ui.row(2).contains("Display: Theme"));
            ui.input(new Screen.Input(CLICK, 45, 2));
            ui.input(new Screen.Input(RELEASE, 45, 2));
            int light = ui.row(3).indexOf("Theme: Light");
            assertTrue(light >= 0, ui.row(3));
            ui.input(new Screen.Input(CLICK, light, 3));
            ui.input(new Screen.Input(RELEASE, light, 3));
            assertTrue(ui.row(0).contains("Light"));
            assertEquals("table", ui.root.focused());
            ui.input(new Screen.Input(CLICK, ui.row(1).indexOf("Display"), 1));
            assertTrue(ui.row(2).contains("Display: Theme"));
            ui.key(RIGHT);
            assertTrue(ui.row(3).contains("(*) Theme: Light"), ui.row(3));
            assertTrue(ui.row(4).contains("( ) Theme: Limited"), ui.row(4));
            ui.key(ESCAPE);
            ui.key(ESCAPE);
        }
    }

    @Test
    void editorMenuTogglesAreIndependentAndRetained() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(new Screen.Input(CLICK, ui.row(1).indexOf("Display"), 1));
            ui.key(END);
            ui.key(UP);
            ui.key(ENTER);
            assertTrue(ui.row(19).contains("[ ] Editor: Word wrap"), ui.row(19));
            assertTrue(ui.row(20).contains("[x] Editor: Line numbers"), ui.row(20));
            ui.key(ENTER);
            ui.input(new Screen.Input(CLICK, ui.row(1).indexOf("Display"), 1));
            ui.key(END);
            ui.key(UP);
            ui.key(ENTER);
            assertTrue(ui.row(19).contains("[x] Editor: Word wrap"), ui.row(19));
            ui.key(DOWN);
            ui.key(ENTER);
            ui.input(new Screen.Input(CLICK, ui.row(1).indexOf("Display"), 1));
            ui.key(END);
            ui.key(UP);
            ui.key(ENTER);
            assertTrue(ui.row(19).contains("[x] Editor: Word wrap"), ui.row(19));
            assertTrue(ui.row(20).contains("[ ] Editor: Line numbers"), ui.row(20));
        }
    }

    @Test
    void staleSettingsCannotOverwriteNewerPreferences() {
        conflux.shared.SharedContext shared = conflux.shared.SharedContext.create(error -> fail(error));
        try (Driver ui = new Driver(null, shared)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F2.input());
            Settings.Saved remote = new Settings.Saved("Remote", "all", "Operations", 0, java.util.Set.of(),
                    0, 2, 50, true, false, 0, "Notes");
            shared.publish(Workbench.PREFERENCES, remote);
            ui.input(FunctionKey.F8.input());
            ui.key(ENTER);
            assertEquals(3, ui.root.windows());
            assertEquals(remote, shared.snapshot(Workbench.PREFERENCES).value().orElseThrow());
            ui.key(ESCAPE);
            assertEquals("workspace", ui.root.focused());
            ui.key(ESCAPE);
            ui.input(FunctionKey.F2.input());
            assertTrue(ui.row(5).contains("Remote"), ui.row(5));
        }
        assertThrows(IllegalStateException.class, () -> shared.snapshot(Workbench.PREFERENCES));
    }

    /**
     * Cross every partial allocation, including the first and last row of each widget.
     * The test advances the gallery one row at a time in each direction.
     */
    @Test
    void galleryActionHelpChangesBeforeTheSelectedCommandRuns() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Widget gallery");
            ui.root.focus("actions");
            ui.render();
            assertTrue(ui.row(13).contains("Count adds one click."), ui.row(13));
            ui.input(new Screen.Input(TEXT, " "));
            ui.key(RIGHT);
            assertTrue(ui.row(13).contains("Reset clears the counter."), ui.row(13));
            assertTrue(ui.row(11).contains("Clicks: 1"));
            ui.input(new Screen.Input(TEXT, " "));
            assertTrue(ui.row(11).contains("Clicks: 0"));
            assertTrue(ui.row(13).contains("Count adds one click."));
        }
    }

    @Test
    void galleryFileStatusFollowsConfirmationAndExpiresWithScope() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Widget gallery");
            ui.root.focus("file");
            ui.render();
            ui.settle();
            int offset = ui.root.offset("gallery");
            ui.root.scroll("gallery", offset + 4);
            ui.render();
            assertEquals("file", ui.root.focused());
            int status = java.util.stream.IntStream.range(0, ui.box.height())
                    .filter(row -> ui.row(row).contains("Status: No file selected")).findFirst().orElseThrow();
            ui.key(DOWN);
            assertTrue(ui.row(status).contains("Status: No file selected"));
            ui.key(ENTER);
            assertTrue(ui.row(status).contains("Status: Weekly.csv"));
            ui.key(UP);
            assertTrue(ui.row(status).contains("Status: Weekly.csv"));
            ui.data.scope("other");
            ui.render();
            assertTrue(ui.row(status).contains("Status: No file selected"));
        }
    }

    @Test
    void galleryScrollsThroughEveryRowInBothDirections() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Widget gallery");
            ui.settle();
            int previous = -1;
            while (ui.root.offset("gallery") != previous) {
                previous = ui.root.offset("gallery");
                ui.root.scroll("gallery", previous + 1);
                ui.render();
                ui.settle();
            }
            assertTrue(previous > 80);
            for (int offset = previous - 1; offset >= 0; offset--) {
                ui.root.scroll("gallery", offset);
                ui.render();
                assertEquals(offset, ui.root.offset("gallery"));
            }
        }
    }

    @Test
    void galleryWheelMovesAcrossControlsAndGapsWithoutChangingTheirValues() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.command("Widget gallery");
            for (int i = 1; i <= 25; i++) {
                ui.input(new Screen.Input(WHEEL_DOWN, 15, 9));
                assertEquals(i * 3, ui.root.offset("gallery"));
            }
            for (int i = 24; i >= 0; i--) {
                ui.input(new Screen.Input(WHEEL_UP, 15, 9));
                assertEquals(i * 3, ui.root.offset("gallery"));
            }
            assertTrue(ui.row(11).contains("Clicks: 0"));
            ui.input(new Screen.Input(WHEEL_DOWN, 62, 8));
            assertEquals(3, ui.root.offset("gallery"));
        }
    }

    @Test
    void galleryShowsSemanticSyntaxAndVisibleWaveOnEveryTheme() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            for (String theme : Workbench.THEMES) {
                ui.theme(theme);
                ui.command("Widget gallery");
                ui.root.scroll("gallery", Integer.MAX_VALUE);
                ui.render();
                int target = ui.root.offset("gallery") - 15;
                for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16)) {
                    ui.root.update(ui.box, palette);
                    ui.root.scroll("gallery", target);
                    ui.root.update(ui.box, palette);
                    Frame frame = new Frame(new Screen.Profile(100, 25, false, palette));
                    ui.root.paint(frame, ui.box);
                    assertTrue(frame.row(7).contains("int count = 3;"), () -> theme + " " + palette + " "
                            + ui.root.offset("gallery") + " " + java.util.stream.IntStream.range(6, 22)
                            .mapToObj(y -> frame.row(y).substring(7, 62).strip()).toList());
                    assertTrue(frame.row(19).contains("Savrita"), frame.row(19));
                    int source = frame.ink(7, 7).background();
                    assertEquals(palette.map(0x122541), source);
                    assertNotEquals(frame.ink(7, 7).foreground(), frame.ink(11, 7).foreground(), theme);
                    assertNotEquals(frame.ink(7, 7).foreground(), frame.ink(19, 7).foreground(), theme);
                    assertNotEquals(frame.ink(7, 7).foreground(), frame.ink(14, 8).foreground(), theme);
                    assertNotEquals(frame.ink(7, 19).background(), frame.ink(13, 19).background(), theme);
                    assertEquals(palette.map(0xffcc62), frame.ink(7, 19).background(), theme);
                }
                ui.key(ESCAPE);
            }
        }
    }

    @Test
    void galleryFocusKeepsTheWindowBackgroundOutsideChartBarsAndScrollText() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            for (String theme : Workbench.THEMES) {
                ui.theme(theme);
                ui.command("Widget gallery");
                ui.root.focus("charts");
                ui.render();
                ui.root.scroll("gallery", 100);
                ui.root.select("charts", 1);
                ui.render();
                int barsRow = java.util.stream.IntStream.range(6, 22)
                        .filter(row -> ui.row(row).contains("20%")).findFirst().orElseThrow();
                for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16)) {
                    ui.root.update(ui.box, palette);
                    Frame frame = new Frame(new Screen.Profile(100, 25, false, palette));
                    ui.root.paint(frame, ui.box);
                    int background = frame.ink(8, barsRow - 2).background();
                    assertEquals(background, frame.ink(8, barsRow + 4).background(), theme);
                    assertEquals(background, frame.ink(40, barsRow + 6).background(), theme);
                }
                ui.root.scroll("gallery", 111);
                ui.render();
                ui.root.focus("horizontal");
                ui.render();
                ui.root.scroll("gallery", 111);
                ui.render();
                int scrollRow = java.util.stream.IntStream.range(6, 22)
                        .filter(row -> ui.row(row).contains("Horizontal scroll")).findFirst().orElseThrow();
                ui.root.update(ui.box, Palette.RGB);
                Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
                ui.root.paint(frame, ui.box);
                assertEquals(frame.ink(8, scrollRow).background(), frame.ink(8, scrollRow + 1).background(), theme);
                ui.key(ESCAPE);
            }
        }
    }

    @Test
    void galleryButtonMarginsUseTheWindowInkOnEveryTheme() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            for (String theme : Workbench.THEMES) {
                ui.theme(theme);
                ui.command("Widget gallery");
                for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16)) {
                    ui.root.update(ui.box, palette);
                    Frame frame = new Frame(new Screen.Profile(100, 25, false, palette));
                    ui.root.paint(frame, ui.box);
                    assertTrue(frame.row(7).contains("Count"), frame.row(7));
                    for (int x : new int[]{7, 20, 40, 61}) {
                        assertEquals(frame.ink(x, 6).background(), frame.ink(x, 7).background(), theme);
                        assertEquals(frame.ink(x, 6).background(), frame.ink(x, 8).background(), theme);
                    }
                }
                ui.key(ESCAPE);
            }
        }
    }

    /**
     * Exercise the gallery through the menu, scrolling, live controls and window zoom.
     * The first button updates its click counter through keyboard input.
     */
    @Test
    void galleryShowsLiveSamplesAcrossItsScrollableWindow() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Dark");
            ui.command("Widget gallery");
            assertTrue(ui.row(5).contains("Widget gallery"), ui.row(5));
            assertTrue(ui.row(6).contains("Button"), ui.row(6));
            ui.key(ENTER);
            assertTrue(ui.row(11).contains("Clicks: 1"), ui.row(11));
            assertTrue(ui.row(9).substring(7, 62).isBlank(), ui.row(9));
            ui.root.update(ui.box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
            ui.root.paint(frame, ui.box);
            assertEquals(0xfff7e2, frame.ink(8, 6).background());
            assertEquals(frame.ink(8, 6).background(), frame.ink(8, 9).background());
            ui.input(new Screen.Input(WHEEL_DOWN, 62, 8));
            assertTrue(ui.root.offset("gallery") > 0);
            ui.input(new Screen.Input(MNEMONIC, "z"));
            assertTrue(ui.row(5).contains("[U]"));
            assertTrue(ui.row(1).contains("Display"));
            ui.root.scroll("gallery", Integer.MAX_VALUE);
            ui.render();
            assertTrue(ui.row(20).contains("Menu"), ui.row(20));
            ui.root.scroll("gallery", 0);
            ui.render();
            assertTrue(ui.row(11).contains("Clicks: 1"));
            assertFalse(ui.root.invalidated());
            ui.key(ESCAPE);
            assertEquals(1, ui.root.windows());
        }
    }

    @Test
    void retroInspectorAndSettingsHaveButtonShadows() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.theme("Retro");
            for (FunctionKey key : List.of(FunctionKey.F2, FunctionKey.F3)) {
                ui.input(key.input());
                ui.root.update(ui.box, Palette.RGB);
                Frame frame = new Frame(new Screen.Profile(100, 25, false, Palette.RGB));
                ui.root.paint(frame, ui.box);
                int y = key == FunctionKey.F2 ? 20 : 13;
                String row = frame.row(y);
                assertTrue(row.contains("▖"), row);
                assertTrue(frame.row(y + 1).contains("▀"), frame.row(y + 1));
                assertEquals(0, frame.ink(frame.row(y + 1).indexOf('▀'), y + 1).foreground());
                assertTrue(frame.row(y + 1).contains("▘"), frame.row(y + 1));
                ui.key(ESCAPE);
            }
        }
    }

    @Test
    void settingsZoomAndRestorePreserveTheDraftAndInspector() {
        try (Driver ui = new Driver(null)) {
            ui.resize(100, 25);
            ui.input(FunctionKey.F3.input());
            ui.input(FunctionKey.F2.input());
            ui.key(END);
            ui.input(new Screen.Input(TEXT, "2"));
            assertTrue(ui.row(3).contains("[Z]"));
            ui.input(new Screen.Input(CLICK, 55, 3));
            assertTrue(ui.row(5).contains("[U]"), ui.row(5));
            assertTrue(ui.row(7).contains("Explorer2"), ui.row(7));
            assertTrue(ui.row(1).contains("Display"));
            assertTrue(ui.row(24).contains("F10 Save selected"));
            assertEquals("workspace", ui.root.focused());
            ui.resize(80, 20);
            assertTrue(ui.row(5).contains("[U]"));
            assertTrue(ui.row(1).contains("Display"));
            ui.input(new Screen.Input(MNEMONIC, "z"));
            assertTrue(ui.row(3).contains("Settings"));
            assertTrue(ui.row(5).contains("Explorer2"));
            ui.key(ESCAPE);
            assertTrue(ui.row(5).contains("Live inspector"));
        }
    }
}
