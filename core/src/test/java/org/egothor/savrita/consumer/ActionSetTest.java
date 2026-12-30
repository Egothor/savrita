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

package org.egothor.savrita.consumer;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.egothor.savrita.ui.ActionSet.Placement;
import org.egothor.savrita.ui.ActionSet.Placement.Surface;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ActionSetTest {
    /**
     * An unbound action can still participate in a declared window.
     * The window accepts Enter as its default action without a function-key binding.
     */
    @Window(title = "Test", width = 24, height = 6, focus = "name")
    @Region(id = "panel")
    public static final class Panel {
        /**
         * Receives initial focus while Enter invokes the window default.
         * The field provides the focus target for the default-command test.
         */
        @Part(order = 0)
        public final TextField name = new TextField("Name");
    }

    /**
     * Exercises a form with a right-hand action column. Its initial focus is assigned to the adjacent
     * editor.
     */
    @Window(title = "Test", width = 40, height = 8, focus = "name",
            barOrientation = Controls.Orientation.VERTICAL)
    @Region(id = "panel", style = "window")
    public static final class SidePanel {
        /**
         * Provides the editable field beside the commands. The declaration places it first in the fixture.
         */
        @Part(order = 0)
        public final TextField name = new TextField("Name");
    }

    @Test
    void annotatedWindowPlacesEqualWidthActionsToTheRightOfTheForm() {
        AtomicInteger calls = new AtomicInteger();
        Command save = new Command("save", "Save", () -> true, calls::incrementAndGet);
        Command cancel = new Command("cancel", "Cancel", () -> true, () -> {});
        ActionSet actions = new ActionSet(List.of(
                new ActionSet.Entry(save, FunctionKey.NONE, false),
                new ActionSet.Entry(cancel, FunctionKey.NONE, false)), new ActionSet.Layout(List.of(), List.of(
                        new Placement("save", Surface.BUTTON, "", 0, false, true),
                        new Placement("cancel", Surface.BUTTON, "", 1, false, false))));
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1,
                new Theme("split { separation: none } .window { border-style: line }"))) {
            Root.Window window = actions.open(root, SidePanelRegion.build(new SidePanel()),
                    new WindowOptions("Test", "", new Rect(2, 1, 40, 8), "name", false,
                            1, 1, 65536, 65536, true, true, true, "actions", Controls.Orientation.VERTICAL));
            Controls.ActionBar bar = window.actionBar("actions");
            assertSame(save, bar.selected().orElseThrow());
            assertThrows(IllegalArgumentException.class, () -> window.actionBar("name"));
            Rect box = new Rect(0, 0, 50, 12);
            root.update(box, Palette.RGB);
            Frame frame = new Frame(new Screen.Profile(50, 12, false,
                    Palette.RGB));
            root.paint(frame, box);
            int start = frame.row(2).indexOf("[  Save ↵  ]");
            assertTrue(start > frame.row(2).indexOf("Name") && start > 20, frame.row(2));
            assertEquals(start, frame.row(4).indexOf("[  Cancel  ]"));
            assertEquals("name", root.focused());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void defaultCommandNeedsNoShortcutAndIsLocalToItsWindow() {
        AtomicInteger calls = new AtomicInteger();
        Command apply = new Command("apply", "Apply", () -> true, calls::incrementAndGet);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(apply, FunctionKey.NONE, false)),
                new ActionSet.Layout(List.of(new ActionSet.Group("edit", "Edit", 0, "", true)), List.of(
                        new Placement("apply", Surface.MENU, "edit", 0, false, false),
                        new Placement("apply", Surface.BUTTON, "", 0, false, true))));
        assertThrows(IllegalStateException.class, FunctionKey.NONE::input);
        assertThrows(IllegalArgumentException.class, () -> actions.shortcuts().label(apply));
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            Root.Window window = actions.open(root, PanelRegion.build(new Panel()),
                    new WindowOptions("Test", "", new Rect(2, 1, 24, 6), "name", false,
                            1, 1, 65536, 65536, true, true, true, "actions", Controls.Orientation.HORIZONTAL));
            root.update(new Rect(0, 0, 40, 12), Palette.MONO);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            window.close();
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void keyboardMenusAndStatusUseOneCommand() {
        AtomicInteger calls = new AtomicInteger();
        Command save = new Command("save", "Save", () -> true, calls::incrementAndGet);
        ActionSet.Entry entry = new ActionSet.Entry(save, FunctionKey.F8, false);
        ActionSet set = new ActionSet(List.of(entry),
                new ActionSet.Layout(List.of(new ActionSet.Group("edit", "Edit", 0, "", false)), List.of(
                        new Placement("save", Surface.MENU, "edit", 0, false, false),
                        new Placement("save", Surface.STATUS, "", 0, false, false))));
        assertSame(save, set.command("save"));
        assertEquals(List.of(save), set.group("edit"));
        assertEquals("F8", set.shortcuts().label(save));
        assertFalse(set.statusBar().focusable());
        assertTrue(set.handle(FunctionKey.F8.input()));
        assertEquals(1, calls.get());
        assertFalse(set.handle(FunctionKey.F2.input()));
        assertThrows(IllegalArgumentException.class, () -> set.command("missing"));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet(List.of(entry, entry)));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet(List.of()));
    }

    @MenuGroup(id = "formats", label = "Formats", order = 0, parent = "export")
    @MenuGroup(id = "file", label = "File", order = 0)
    static final class Report {
        private int calls;
        private int checks;
        private boolean enabled = true;

        @Action(id = "send", label = "Send", key = FunctionKey.F8, enabledBy = "ready", place = {
                @Place(group = "formats", order = 0),
                @Place(group = "file", order = 1, separator = true),
                @Place(surface = Place.Surface.STATUS, order = 0),
                @Place(surface = Place.Surface.BUTTON, order = 0)})
        void send() {
            calls++;
        }

        boolean ready() {
            checks++;
            return enabled;
        }

        @Action(id = "export", label = "Export", place = @Place(group = "file", order = 0))
        void export() {
            fail("A submenu heading must not invoke its action");
        }
    }

    private static Frame paint(Root root) {
        Screen.Profile profile = new Screen.Profile(80, 24, false, Palette.RGB, true);
        Rect bounds = new Rect(0, 0, 80, 24);
        root.updateProfile(profile);
        root.update(bounds, profile.palette());
        Frame frame = new Frame(profile);
        root.paint(frame, bounds);
        return frame;
    }

    @Test
    void generatedMenusStatusAndButtonsShareOneCommandPerOwner() {
        Report first = new Report();
        Report second = new Report();
        ActionSet actions = ReportActions.create(first);
        ActionSet other = ReportActions.create(second);
        Command send = actions.command("send");
        assertNotSame(send, other.command("send"));
        assertSame(send, actions.group("file").getLast());
        assertSame(send, actions.group("formats").getFirst());
        assertSame(send, actions.buttons().getFirst());
        assertSame(send, actions.statusItems().getFirst().command());
        assertEquals(0, first.checks);
        assertEquals(0, second.checks);

        try (Application app = Application.desktop("Report", "Sample", actions, ThemeCatalogue.builtIns(),
                List.of(new StatusBar.Text("total", () -> "Count " + first.calls)))) {
            Root root = app.root();
            assertSame(actions, app.actions());
            String line = paint(root).row(23);
            assertTrue(line.contains("Count 0"));
            assertTrue(line.contains("F8 Send"));
            assertTrue(line.contains("F2 Exit"));
            root.openMenu("menu");
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            assertEquals(0, first.calls);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, first.calls);
            assertEquals("workspace", root.focused());
            root.handle(FunctionKey.F8.input());
            assertEquals(2, first.calls);
            int column = paint(root).row(23).indexOf("F8 Send");
            root.click(column + 1, 23);
            assertEquals(3, first.calls);
            assertEquals(0, second.calls);
            assertEquals(0, second.checks);

            first.enabled = false;
            paint(root);
            int before = first.checks;
            root.handle(FunctionKey.F8.input());
            assertEquals(before, first.checks);
            assertEquals(3, first.calls);
            first.enabled = true;
            Root.Window dialog = app.ask("Continue?", result -> {});
            paint(root);
            root.handle(FunctionKey.F8.input());
            assertEquals(3, first.calls);
            dialog.close();
            paint(root);
            root.handle(FunctionKey.F8.input());
            assertEquals(4, first.calls);
            assertTrue(other.command("send").invoke());
            assertEquals(1, second.calls);
        }
    }

    /**
     * A window-local action reuses the desktop shortcut and supplies its own status item.
     */
    @Region(id = "popup")
    @Window(title = "Popup", width = 32, height = 8, focus = "name")
    @MenuGroup(id = "popupMenu", label = "Popup", order = 0, context = true)
    public static final class LocalReport {
        /**
         * Receives initial focus when the window opens.
         */
        @Part(order = 0)
        public final TextField name = new TextField("Name");
        private int calls;

        @Action(id = "local", label = "Local", key = FunctionKey.F8, place = {
                @Place(group = "popupMenu", order = 0),
                @Place(surface = Place.Surface.BUTTON, order = 0, primary = true),
                @Place(surface = Place.Surface.STATUS, order = 0)})
        void local() {
            calls++;
        }
    }

    @Test
    void localPlacementsOverrideDesktopOnlyWhileTheWindowIsActive() {
        Report owner = new Report();
        ActionSet actions = ReportActions.create(owner);
        try (Application app = Application.desktop("Report", "Sample", actions, ThemeCatalogue.builtIns(), List.of())) {
            Root root = app.root();
            paint(root);
            LocalReport local = new LocalReport();
            Root.Window window = LocalReportWindow.open(root, local);
            assertTrue(paint(root).row(23).contains("F8 Local"));
            root.handle(FunctionKey.F8.input());
            assertEquals(1, local.calls);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(2, local.calls);
            root.handle(FunctionKey.F9.input());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(3, local.calls);
            assertEquals(0, owner.calls);
            window.close();
            assertTrue(paint(root).row(23).contains("F8 Send"));
            root.handle(FunctionKey.F8.input());
            assertEquals(1, owner.calls);
            assertEquals(3, local.calls);
        }
    }

    @Test
    void directShellRejectsReservedCommandsAndConflictingStatusItems() {
        Command exit = new Command("exit", "Exit", () -> true, () -> {});
        ActionSet reserved = new ActionSet(List.of(new ActionSet.Entry(exit, FunctionKey.NONE, false)));
        assertThrows(IllegalArgumentException.class, () -> Application.dialogs(reserved));
        ActionSet actions = ReportActions.create(new Report());
        assertThrows(IllegalArgumentException.class, () -> Application.desktop("Report", "Sample", actions,
                ThemeCatalogue.builtIns(), List.of(new StatusBar.Text("send", () -> "Conflict"))));
        assertThrows(IllegalArgumentException.class, () -> Application.events(
                Node.leaf("input", new TextField("Input")), "input", ActionSet.empty(), List.of()));
    }
}
