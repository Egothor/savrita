/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.example;

import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorkbenchNavigationTest {
    @Test
    void headingsAndWindowSwitchRestoreTheOriginalCollection() {
        Screen.Profile profile = new Screen.Profile(100, 25, false, Palette.RGB, true);
        try (Resources data = new Resources("fixture");
             Root root = new Workbench(data, null, false).root();
             Automation ui = new Automation(profile, data, root, Automation.Capture.INTERNAL)) {
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, 100, 25));
            String bar = frame.row(1);
            assertFalse(bar.contains("Alt+"));
            assertFalse(bar.contains("~"));
            int browse = bar.indexOf("Browse");
            int query = bar.indexOf("Query");
            assertNotEquals(frame.ink(browse, 1), frame.ink(browse + 1, 1));
            assertNotEquals(frame.ink(query, 1), frame.ink(query + 1, 1));
            assertEquals(frame.ink(browse, 1), frame.ink(query, 1));
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "b"));
            assertEquals("browse", root.focused());
            ui.send(new Screen.Input(Screen.Key.DOWN));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertEquals("list", root.focused());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "q"));
            assertEquals("query", root.focused());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("list", root.focused());
            ui.send(FunctionKey.F3.input());
            Root.Window inspector = root.activeWindow().orElseThrow();
            ui.send(FunctionKey.F4.input());
            assertEquals("list", root.focused());
            ui.send(FunctionKey.F4.input());
            assertSame(inspector, root.activeWindow().orElseThrow());
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "x"));
            assertFalse(inspector.open());
            ui.resize(40, 12);
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "q"));
            assertEquals("query", root.focused());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals("menu", root.focused());
        }
    }
}
