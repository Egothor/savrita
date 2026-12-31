/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.consumer;

import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.SystemMenu;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuBarTest {
    private static Node heading(String id, String caption) {
        Command command = new Command(id, "Run " + id, () -> true, () -> {});
        return Node.leaf(id, Controls.menu(caption, List.of(new Controls.Group("Main", List.of(command))))
                .showGroups(false));
    }

    private static Root root(Node bar) {
        return new Root(Node.rows("tree", bar, Node.leaf("field", Controls.input("Name"))),
                "field", 1, 1, Theme.modernDark());
    }

    private static Frame paint(Root root, int width, boolean ascii) {
        Rect box = new Rect(0, 0, width, 10);
        root.update(box, Palette.RGB);
        Frame frame = new Frame(new Screen.Profile(width, 10, ascii, Palette.RGB, true));
        root.paint(frame, box);
        return frame;
    }

    private static void key(Root root, Screen.Key key) {
        root.handle(new Screen.Input(key));
    }

    private static Node bar() {
        return Node.menuBar("bar", heading("file", "~File"), heading("edit", "~Edit"),
                heading("record", "~Recording"), heading("go", "~Go"));
    }

    @Test
    void compressesProgressivelyAndRestoresFullCaptions() {
        try (Root root = root(bar())) {
            assertEquals("File Edit Recording Go", paint(root, 22, false).row(0));
            assertEquals("File Edit Recor Go", paint(root, 18, false).row(0));
            assertEquals("Fil Edi Rec Go", paint(root, 14, false).row(0));
            assertEquals("File Edit Recording Go", paint(root, 22, false).row(0));
        }
        try (Root root = root(bar().minimumCaptionLength(2))) {
            assertEquals("Fi Ed Re Go", paint(root, 11, false).row(0));
            assertTrue(paint(root, 10, true).row(0).endsWith(">"));
        }
        assertThrows(IllegalArgumentException.class, () -> bar().minimumCaptionLength(0));
        assertThrows(IllegalArgumentException.class, () -> bar().minimumCaptionLength(129));
    }

    @Test
    void interiorMarkAndWideGraphemesSurviveCompression() {
        Node bar = Node.menuBar("bar", heading("wide", "界e\u0301dit~R"), heading("short", "~Go"));
        try (Root root = root(bar)) {
            Frame frame = paint(root, 7, false);
            assertEquals("界·e\u0301R Go", frame.row(0));
            assertNotEquals(frame.ink(2, 0), frame.ink(3, 0));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            assertEquals("wide", root.focused());
            assertTrue(paint(root, 20, false).row(0).startsWith("界·e\u0301ditR Go"));
        }
        try (Root root = root(Node.menuBar("bar", heading("one", "A … ~Beta"), heading("two", "~Go")))) {
            assertEquals("ABe Go", paint(root, 6, false).row(0));
        }
    }

    @Test
    void mouseAndKeyboardPageAndWrap() {
        try (Root root = root(bar())) {
            assertEquals("Fil Edi>", paint(root, 8, true).row(0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 7, 0));
            assertEquals("Reco Go>", paint(root, 8, true).row(0));
            assertEquals("field", root.focused());
            root.handle(new Screen.Input(Screen.Key.CLICK, 5, 0));
            assertEquals("go", root.focused());
            key(root, Screen.Key.ESCAPE);
            paint(root, 8, true);
            root.focus("record");
            key(root, Screen.Key.PAGE_DOWN);
            assertEquals("Fil Edi>", paint(root, 8, true).row(0));
            assertEquals("file", root.focused());
            key(root, Screen.Key.PAGE_DOWN);
            assertEquals("Reco Go>", paint(root, 8, true).row(0));
            assertEquals("record", root.focused());
            key(root, Screen.Key.PAGE_DOWN);
            paint(root, 8, true);
            root.enabled("record", false);
            paint(root, 8, true);
            key(root, Screen.Key.PAGE_DOWN);
            assertEquals("Reco Go>", paint(root, 8, true).row(0));
            assertEquals("go", root.focused());
            key(root, Screen.Key.PAGE_DOWN);
            paint(root, 8, true);
            root.enabled("go", false);
            paint(root, 8, true);
            key(root, Screen.Key.PAGE_DOWN);
            assertEquals("Fil Edi>", paint(root, 8, true).row(0));
            assertEquals("file", root.focused());
        }
    }

    @Test
    void hiddenMnemonicAndArrowNavigationPreserveSelectionAndReturnFocus() {
        try (Root root = root(bar())) {
            paint(root, 11, false);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            Frame frame = paint(root, 11, false);
            assertEquals("record", root.focused());
            assertEquals("Recordi Go▶", frame.row(0));
            assertTrue(frame.row(1).contains("Run record"), frame.row(1));
            key(root, Screen.Key.LEFT);
            assertEquals("edit", root.focused());
            assertEquals("Edi Rec Go▶", paint(root, 11, false).row(0));
            key(root, Screen.Key.RIGHT);
            assertEquals("record", root.focused());
            assertTrue(paint(root, 30, false).row(1).contains("Run record"));
            assertTrue(paint(root, 8, false).row(0).startsWith("Reco"));
            assertEquals("record", root.focused());
            key(root, Screen.Key.ESCAPE);
            assertEquals("field", root.focused());
        }
    }

    @Test
    void replacementReflowsThePageAndDisabledHeadingsAreSkipped() {
        try (Root root = root(bar())) {
            paint(root, 8, true);
            root.replace("record", heading("record", "En~registrer"));
            root.enabled("edit", false);
            root.focus("file");
            key(root, Screen.Key.RIGHT);
            assertEquals("record", root.focused());
            assertEquals("Enre Go>", paint(root, 8, true).row(0));
            key(root, Screen.Key.LEFT);
            assertEquals("file", root.focused());
            assertEquals("Fil Edi>", paint(root, 8, true).row(0));
            root.visible("record", false);
            paint(root, 8, true);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            assertEquals("file", root.focused());
            assertThrows(IllegalArgumentException.class,
                    () -> root.replace("edit", Node.leaf("edit", Controls.input("Edit"))));
        }
    }

    @Test
    void arrowOnlyPageRetainsKeyboardFocusAndBottomBarOpensUpwards() {
        try (Root root = root(bar())) {
            assertEquals(">", paint(root, 1, true).row(0));
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            paint(root, 1, true);
            assertEquals("record", root.focused());
            assertTrue(paint(root, 20, true).row(1).contains("Run record"));
        }
        Node tree = Node.rows("tree", Node.leaf("field", Controls.input("Name")), bar());
        try (Root root = new Root(tree, "field", 1, 1, Theme.modernDark())) {
            paint(root, 20, true);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            Frame frame = paint(root, 20, true);
            assertTrue(frame.row(8).contains("Run record"), frame.row(8));
        }
    }

    @Test
    void pinnedSystemHeadingSurvivesPageRemovalAndOneCellWidth() {
        Controls.Menu system = new SystemMenu(() -> null).menu(
                List.of(new Command("test", "Test", () -> true, () -> {})));
        Node bar = Node.menuBar("bar", Node.leaf("system", system), heading("file", "~File"),
                heading("edit", "~Edit"), heading("record", "~Recording"));
        try (Root root = root(bar)) {
            paint(root, 11, true);
            root.handle(new Screen.Input(Screen.Key.CLICK, 10, 0));
            assertTrue(paint(root, 11, true).row(0).contains("Recordi>"));
            root.visible("record", false);
            assertTrue(paint(root, 11, true).row(0).contains("File Edi"));
            paint(root, 1, true);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "y"));
            paint(root, 1, true);
            assertTrue(system.opened());
            assertEquals("system", root.focused());
        }
    }

    @Test
    void modalBlocksBaseMnemonicUntilDismissed() {
        try (Root root = root(bar())) {
            paint(root, 8, false);
            Root.Window dialog = root.open(Node.leaf("modal", Controls.input("M")), "modal",
                    new Rect(0, 1, 8, 6), true);
            paint(root, 8, false);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            assertEquals("modal", root.focused());
            dialog.close();
            paint(root, 8, false);
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "r"));
            assertEquals("record", root.focused());
        }
    }
}
