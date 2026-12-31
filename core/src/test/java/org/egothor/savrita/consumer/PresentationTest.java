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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresentationTest {
    private static final Rect BOX = new Rect(0, 0, 32, 8);

    private static Frame paint(Root root, boolean ascii, Palette palette) {
        Screen.Profile profile = new Screen.Profile(32, 8, ascii, palette);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, BOX);
        return frame;
    }

    @Test
    void polymorphicConsumersReadLivePrimitiveStateAcrossWrappersAndFactories() {
        Controls.Check check = new CheckBox("Check", false);
        Controls.Check toggle = new Toggle("Toggle", true);
        List<BooleanValue> flags = List.of(check, toggle, Controls.checkbox("Factory", true));
        assertEquals(2, flags.stream().filter(BooleanValue::checked).count());
        check.checked(true);
        assertEquals(3, flags.stream().filter(BooleanValue::checked).count());
        Controls.NumberField slider = Controls.slider("Slider", -10, 10, 5);
        List<IntValue> numbers = List.of(slider, Controls.spinner("Number", 0, 100, 8));
        assertEquals(13, numbers.stream().mapToInt(IntValue::value).sum());
        slider.value(-10);
        assertEquals(-2, numbers.stream().mapToInt(IntValue::value).sum());
        assertThrows(IllegalArgumentException.class, () -> slider.value(11));
    }

    @Test
    void modernAndLegacySwitchWithoutReallocatingOrLosingFocus() {
        AtomicInteger updates = new AtomicInteger();
        View counter = new View() {
            @Override public void update(Rect box) {
                updates.incrementAndGet();
            }
            @Override public void paint(Canvas canvas) {
                canvas.text(0, canvas.glyph(Role.SYSTEM_MENU));
            }
        };
        CheckBox check = new CheckBox("Ready", true);
        Node tree = Node.rows("tree", Node.leaf("check", check).size(1, 1, 0), Node.leaf("counter", counter));
        try (Root root = new Root(tree, "check", 1, 1, Theme.modernDark())) {
            Frame before = paint(root, false, Palette.RGB);
            assertTrue(before.row(0).contains("[x] Ready"));
            int count = updates.get();
            root.glyphs(GlyphSet.MODERN);
            assertTrue(root.invalidated());
            Frame modern = paint(root, false, Palette.RGB);
            assertTrue(modern.row(0).startsWith("›☑\ufe0e Ready"));
            assertEquals(count, updates.get());
            assertEquals("check", root.focused());
            assertFalse(root.invalidated());
            root.glyphs(GlyphSet.MODERN);
            assertFalse(root.invalidated());
            root.glyphs(GlyphSet.MODERN.with(Map.of(Role.CHECKED, "✓")));
            assertTrue(paint(root, false, Palette.MONO).row(0).startsWith("›✓ Ready"));
            assertTrue(paint(root, true, Palette.MONO).row(0).startsWith(">x Ready"));
            root.glyphs(GlyphSet.LEGACY);
            assertEquals(before.row(0), paint(root, false, Palette.RGB).row(0));
            assertThrows(NullPointerException.class, () -> root.glyphs(null));
            assertThrows(NullPointerException.class, () -> root.updateProfile(null));
        }
    }

    @Test
    void cellBasedCaretAndPointerUseTheSameGraphemesAfterProfileChanges() {
        TextField input = new TextField("中");
        input.value("中e\u0301X");
        try (Root root = new Root(Node.leaf("field", input), "field", 1, 1, Theme.modernLight())) {
            root.glyphs(GlyphSet.MODERN);
            Frame unicode = paint(root, false, Palette.RGB);
            assertTrue(unicode.row(0).startsWith("›中·:  中·e\u0301X "));
            assertTrue(unicode.ink(10, 0).reverse());
            root.click(7, 0);
            Frame wide = paint(root, false, Palette.RGB);
            assertTrue(wide.ink(6, 0).reverse());
            assertEquals(wide.ink(6, 0), wide.ink(7, 0));
            root.click(8, 0);
            root.handle(new Screen.Input(Screen.Key.TEXT, "A"));
            assertEquals("中Ae\u0301X", input.value());
            Frame ascii = paint(root, true, Palette.MONO);
            assertTrue(ascii.row(0).startsWith(">?:  ?A?X"));
            assertNotEquals(ascii.ink(6, 0).reverse(), ascii.ink(7, 0).reverse());
            root.click(6, 0);
            root.handle(new Screen.Input(Screen.Key.TEXT, "B"));
            assertEquals("中BAe\u0301X", input.value());
        }
    }

    @Test
    void narrowAsciiSelectorAndShortcutUseTheDisplayedWidth() {
        Select selector = new Select("中", List.of("A", "B"));
        AtomicInteger calls = new AtomicInteger();
        Command action = new Command("save", "中", () -> true, calls::incrementAndGet);
        View status = Controls.statusBar(Map.of(action, "F2"));
        Node tree = Node.rows("tree", Node.leaf("select", selector).size(1, 1, 0), Node.leaf("status", status));
        Screen.Profile profile = new Screen.Profile(7, 2, true);
        try (Root root = new Root(tree, "select", 1, 1, new Theme("split { separation: none }"))) {
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, 7, 2));
            assertEquals("  ?: A>", frame.row(0));
            assertTrue(frame.row(1).contains("F2 ?"));
            root.click(5, 1);
            assertEquals(1, calls.get());
        }
    }

    @Test
    void explicitApplicationUnderliningRemainsAvailableOnFocusedText() {
        Theme theme = new Theme(".fieldValue:focus { underline: true } .fieldLabel { color: white }");
        Controls.Field field = Controls.input("Name");
        field.value("Test");
        try (Root root = new Root(Node.leaf("entry", field), "entry", 1, 1, theme)) {
            root.glyphs(GlyphSet.MODERN);
            for (Palette palette : Palette.values()) {
                Frame frame = paint(root, false, palette);
                assertEquals(0, frame.ink(1, 0).attributes() & 2);
                assertEquals(2, frame.ink(frame.row(0).indexOf("Test"), 0).attributes() & 2);
            }
        }
    }

    @Test
    void modernMemoFocusChangesOnlyTheEditingSurface() {
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            Controls.Field memo = Controls.multiline("Notes");
            memo.value("a".repeat(36) + "\nb\nc\nd\ne");
            Controls.Field input = Controls.input("Name");
            Node tree = Node.rows("form", Node.leaf("memo", memo).size(6, 6, 0), Node.leaf("name", input));
            try (Root root = new Root(tree, "name", 1, 1, theme)) {
                root.glyphs(GlyphSet.MODERN);
                for (Palette palette : Palette.values()) {
                    for (boolean ascii : List.of(false, true)) {
                        root.focus("name");
                        Frame before = paint(root, ascii, palette);
                        root.focus("memo");
                        Frame after = paint(root, ascii, palette);
                        assertEquals(before.ink(1, 0), after.ink(1, 0), "label " + theme.name());
                        assertEquals(before.ink(0, 3), after.ink(0, 3));
                        assertEquals(before.ink(31, 0).background(), after.ink(31, 0).background());
                        if (palette == Palette.RGB) {
                            assertNotEquals(before.ink(15, 0).background(), after.ink(15, 0).background());
                        }
                        for (Frame frame : List.of(before, after)) {
                            for (int row = 0; row < 8; row++) {
                                for (int x = 0; x < 32; x++) {
                                    assertEquals(0, frame.ink(x, row).attributes() & 2, x + "," + row);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void themeStatesKeepGeometryAndContrastAcrossProfiles() {
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            Theme.Style parent = theme.resolve(new Theme.Node("app", "", "", Set.of()), null);
            Theme.Style field = theme.resolve(new Theme.Node("surface", "", "fieldValue", Set.of()), parent);
            Theme.Style focus = theme.resolve(new Theme.Node("surface", "", "fieldValue part", Set.of("focus", "selected")), parent);
            assertEquals(field.padding(), focus.padding());
            assertEquals(field.gap(), focus.gap());
            assertEquals(field.border(), focus.border());
            assertTrue(Palette.contrast(field.foreground(), field.fill()) >= 4.5);
            assertTrue(Palette.contrast(focus.foreground(), focus.fill()) >= 4.5);
            assertEquals(1, focus.attributes() & 3);
            for (String state : List.of("focus", "readOnly", "default", "pressed", "loading", "stale", "error", "disabled")) {
                assertThrows(IllegalArgumentException.class, () -> new Theme(".fieldValue:" + state + " { padding: 1 }"));
            }
            try (Root root = new Root(Node.leaf("field", new TextField("Input")), "field", 1, 1, theme)) {
                root.glyphs(GlyphSet.MODERN);
                for (Palette palette : Palette.values()) {
                    Frame frame = paint(root, false, palette);
                    assertTrue(frame.row(0).startsWith("›Input:  "));
                    assertNotEquals(frame.ink(8, 0).reverse(), frame.ink(9, 0).reverse());
                    assertEquals(palette.map(focus.fill()), frame.ink(8, 0).background());
                }
            }
        }
    }

    @Test
    void shortMenuUsesAnInverseSurfaceAndRetainsPointerActivation() {
        AtomicInteger calls = new AtomicInteger();
        Command action = new Command("save", "Save", () -> true, calls::incrementAndGet);
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("File", List.of(action)))).belowHeading();
        try (Root root = new Root(Node.leaf("menu", menu), "menu", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.ASCII);
            Screen.Profile profile = new Screen.Profile(32, 2, true, Palette.MONO);
            root.updateProfile(profile);
            root.openMenu("menu");
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, 32, 2));
            assertTrue(frame.row(1).contains("Save"));
            assertTrue(frame.ink(20, 1).reverse());
            root.click(4, 1);
            assertEquals(1, calls.get());
        }
    }

    @Test
    void compactMonoPopupRetainsTheLastAvailableRowAndItsHitTarget() {
        Controls.Choice choice = Controls.combo("Pick", List.of("First", "Second"), false);
        try (Root root = new Root(Node.leaf("choice", choice), "choice", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.ASCII);
            Screen.Profile profile = new Screen.Profile(32, 2, true, Palette.MONO);
            root.updateProfile(profile);
            root.handle(new Screen.Input(Screen.Key.DOWN));
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, 32, 2));
            assertTrue(choice.opened());
            assertTrue(frame.row(1).contains("Second"));
            assertTrue(frame.ink(20, 1).reverse());
            assertEquals(frame.row(0).indexOf("First"), frame.row(1).indexOf(">"));
            root.click(frame.row(1).indexOf("Second"), 1);
            assertEquals("Second", choice.value());
            assertFalse(choice.opened());
        }
    }

    @Test
    void adaptiveSurfaceFallsBackWhenTwoDistinctFillsMapToOne() {
        Theme theme = new Theme(":root { background-color: #111B2B }"
                + " .formSurface { background-color: #393939 } split { separation: none }");
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, theme)) {
            root.glyphs(GlyphSet.MODERN);
            root.open(Node.leaf("panel", Controls.input("Title")).style("surface", "formSurface").adaptiveBoundary(),
                    "panel", new Rect(2, 1, 26, 6), false);
            Frame rgb = paint(root, false, Palette.RGB);
            assertEquals(0x393939, rgb.ink(2, 2).background());
            assertEquals("›", rgb.row(1).substring(2, 3));
            assertEquals(Palette.ANSI16.map(0x111B2B), Palette.ANSI16.map(0x393939));
            Frame restricted = paint(root, true, Palette.ANSI16);
            assertEquals('|', restricted.row(2).charAt(2));
            assertEquals('|', restricted.row(2).charAt(27));
            assertEquals("panel", root.focused());
            assertEquals(rgb.row(1), paint(root, false, Palette.RGB).row(1));
        }
    }

    @Test
    void titlesHaveDedicatedChromeInEveryPaletteAndFramelessPanelsOptOut() {
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, theme)) {
                root.glyphs(GlyphSet.MODERN);
                Root.Window outer = root.open(Node.leaf("first", Controls.input("One")),
                        "first", new Rect(1, 1, 29, 6), false).title("First");
                Root.Window modal = root.open(Node.leaf("second", Controls.input("Two")),
                        "second", new Rect(5, 3, 24, 5), true).title("Second");
                for (Palette palette : Palette.values()) {
                    Frame frame = paint(root, false, palette);
                    assertTrue(frame.row(1).contains("First"));
                    assertTrue(frame.row(3).contains("Second"));
                    assertEquals('│', frame.row(4).charAt(5));
                    assertEquals("second", root.focused());
                    if (palette == Palette.RGB) {
                        assertNotEquals(frame.ink(12, 1).background(), frame.ink(12, 3).background());
                    }
                    if (palette == Palette.MONO || palette == Palette.UNKNOWN) {
                        assertFalse(frame.ink(12, 1).reverse());
                        assertTrue(frame.ink(12, 3).reverse());
                    }
                }
                modal.close();
                outer.frameless(true);
                Frame flat = paint(root, false, Palette.RGB);
                assertTrue(flat.row(1).contains("One"));
                assertFalse(flat.row(1).contains("First"));
                outer.frameless(false);
                assertTrue(paint(root, false, Palette.RGB).row(1).contains("First"));
                assertEquals("first", root.focused());
            }
        }
    }

    @Test
    void fieldAndCommandFacesKeepDistinctStatesAndReadableMappedInk() {
        Controls.Field input = Controls.input("Open");
        Controls.Field locked = Controls.input("Locked");
        locked.readOnly(true);
        Controls.Field disabled = Controls.input("Off");
        disabled.enabled(false);
        Button button = new Button(new Command("save", "Save", () -> true, () -> {}));
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            Node tree = Node.rows("tree", Node.leaf("input", input).size(1, 1, 0),
                    Node.leaf("lock", locked).size(1, 1, 0), Node.leaf("off", disabled).size(1, 1, 0),
                    Node.leaf("save", button).size(1, 1, 0));
            try (Root root = new Root(tree, "input", 1, 1, theme)) {
                root.glyphs(GlyphSet.MODERN);
                for (Palette palette : List.of(Palette.RGB, Palette.ANSI256, Palette.ANSI16)) {
                    Frame frame = paint(root, false, palette);
                    assertTrue(frame.row(1).contains("=Locked"));
                    assertTrue(frame.row(2).contains("-Off"));
                    assertTrue(frame.row(3).contains("["));
                    assertTrue(frame.row(3).contains("]"));
                    if (palette == Palette.RGB) {
                        assertNotEquals(frame.ink(14, 0).background(), frame.ink(14, 1).background());
                        assertNotEquals(frame.ink(14, 1).background(), frame.ink(14, 2).background());
                    }
                    for (int y = 0; y < 4; y++) {
                        for (int x = 0; x < 32; x++) {
                            Ink ink = frame.ink(x, y);
                            assertEquals(0, ink.attributes() & 2);
                            if (ink.background() >= 0) {
                                assertTrue(Palette.contrast(ink.foreground(), ink.background()) >= 4.5,
                                        theme.name() + " " + palette + " at " + x + "," + y + " " + ink);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void layeredWindowsKeepControlsAndRestoreFocusAcrossSwitches() {
        try (Root root = new Root(Node.leaf("base", new TextField("Base")), "base", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.MODERN);
            paint(root, false, Palette.RGB);
            Root.Window outer = root.open(Node.leaf("outer", new TextField("Outer")).style("surface", "window"), "outer",
                    new Rect(2, 1, 25, 6), false).title("Inspector");
            Root.Window modal = root.open(Node.leaf("inner", new TextField("Inner")).style("surface", "dialog"), "inner",
                    new Rect(5, 2, 20, 4), true).title("Dialog");
            Frame frame = paint(root, false, Palette.RGB);
            assertTrue(frame.row(2).contains("[×]"));
            root.glyphs(GlyphSet.ASCII);
            assertTrue(paint(root, false, Palette.RGB).row(2).contains("[X]"));
            assertEquals("inner", root.focused());
            modal.close();
            paint(root, false, Palette.RGB);
            assertEquals("outer", root.focused());
            outer.close();
            paint(root, false, Palette.RGB);
            assertEquals("base", root.focused());
        }
    }
}
