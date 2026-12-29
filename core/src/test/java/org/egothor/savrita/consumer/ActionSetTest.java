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
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ActionSetTest {
    /**
     * An unbound action can still participate in a declared window.
     * The window accepts Enter as its default action without a function-key binding.
     */
    @org.egothor.savrita.annotation.Window(title = "Test", width = 24, height = 6, focus = "name")
    @org.egothor.savrita.annotation.Region(id = "panel")
    public static final class Panel {
        /**
         * Receives initial focus while Enter invokes the window default.
         * The field provides the focus target for the default-command test.
         */
        @org.egothor.savrita.annotation.Part(order = 0)
        public final TextField name = new TextField("Name");
    }

    /**
     * Exercises a form with a right-hand action column. Its initial focus is assigned to the adjacent
     * editor.
     */
    @org.egothor.savrita.annotation.Window(title = "Test", width = 40, height = 8, focus = "name",
            barOrientation = Controls.Orientation.VERTICAL)
    @org.egothor.savrita.annotation.Region(id = "panel", style = "window")
    public static final class SidePanel {
        /**
         * Provides the editable field beside the commands. The declaration places it first in the fixture.
         */
        @org.egothor.savrita.annotation.Part(order = 0)
        public final TextField name = new TextField("Name");
    }

    @Test
    void annotatedWindowPlacesEqualWidthActionsToTheRightOfTheForm() {
        AtomicInteger calls = new AtomicInteger();
        Command save = new Command("save", "Save", () -> true, calls::incrementAndGet);
        Command cancel = new Command("cancel", "Cancel", () -> true, () -> {});
        ActionSet actions = new ActionSet(List.of(
                new ActionSet.Entry(save, FunctionKey.NONE, "", false, true, true, false, false),
                new ActionSet.Entry(cancel, FunctionKey.NONE, "", false, true, false, false, false)));
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1,
                new Theme("split { separation: none } .window { border-style: line }"))) {
            Root.Window window = actions.open(root, new SidePanel());
            var bar = window.actionBar("actions");
            assertSame(save, bar.selected().orElseThrow());
            assertThrows(IllegalArgumentException.class, () -> window.actionBar("name"));
            var box = new org.egothor.savrita.layout.Rect(0, 0, 50, 12);
            root.update(box, org.egothor.savrita.render.Palette.RGB);
            var frame = new org.egothor.savrita.render.Frame(new Screen.Profile(50, 12, false,
                    org.egothor.savrita.render.Palette.RGB));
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
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(apply, FunctionKey.NONE, "Edit", false,
                true, true, true, false)));
        assertThrows(IllegalStateException.class, FunctionKey.NONE::input);
        assertThrows(IllegalArgumentException.class, () -> actions.shortcuts().label(apply));
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            Root.Window window = actions.open(root, new Panel());
            root.update(new org.egothor.savrita.layout.Rect(0, 0, 40, 12), org.egothor.savrita.render.Palette.MONO);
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
        ActionSet.Entry entry = new ActionSet.Entry(save, FunctionKey.F8, "Edit", true);
        ActionSet set = new ActionSet(List.of(entry));
        assertSame(save, set.command("save"));
        assertEquals(List.of(save), set.group("Edit"));
        assertEquals("F8", set.shortcuts().label(save));
        assertFalse(set.statusBar().focusable());
        assertTrue(set.handle(FunctionKey.F8.input()));
        assertEquals(1, calls.get());
        assertFalse(set.handle(FunctionKey.F2.input()));
        assertThrows(IllegalArgumentException.class, () -> set.command("missing"));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet(List.of(entry, entry)));
        assertThrows(IllegalArgumentException.class, () -> new ActionSet(List.of()));
    }
}
