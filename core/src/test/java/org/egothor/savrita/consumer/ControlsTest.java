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

import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Select;
import org.egothor.savrita.ui.Shortcuts;
import org.egothor.savrita.ui.Toggle;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;

class ControlsTest {
    private static final List<String> OPTIONS = List.of("Red", "Green", "Blue", "White");

    private static Root root(View view) {
        return new Root(Node.leaf("control", view), "control", 1, 1, new Theme(""));
    }

    private static Frame paint(Root root, int width, int height) {
        Frame frame = new Frame(new Screen.Profile(width, height, false));
        Rect box = new Rect(0, 0, width, height);
        root.update(box, frame.profile().palette());
        root.paint(frame, box);
        return frame;
    }

    private static void press(View control, Screen.Key... keys) {
        for (Screen.Key key : keys) {
            control.handle(new Input(key));
        }
    }

    @Test
    void configurableCapacityRejectsWholeEditsAndKeepsThePreviousLimit() {
        org.egothor.savrita.ui.TextField field = new org.egothor.savrita.ui.TextField("Name");
        java.util.ArrayList<org.egothor.savrita.ui.Observation.TextChange> changes = new java.util.ArrayList<org.egothor.savrita.ui.Observation.TextChange>();
        java.util.ArrayList<org.egothor.savrita.ui.Observation.Validation> warnings = new java.util.ArrayList<org.egothor.savrita.ui.Observation.Validation>();
        field.textChanges().observeText(changes::add);
        field.observeValidation(warnings::add);
        field.maxLength(16);
        String prefix = "a".repeat(12) + "e\u0301";
        field.value(prefix);
        field.handle(new Input(TEXT, "🙂"));
        assertEquals(16, field.value().length());
        assertThrows(IllegalArgumentException.class, () -> field.maxLength(15));
        assertThrows(IllegalArgumentException.class, () -> field.maxLength(0));
        assertThrows(IllegalArgumentException.class, () -> field.maxLength(129));
        assertThrows(IllegalArgumentException.class, () -> field.value("a".repeat(17)));
        field.handle(new Input(TEXT, "x"));
        assertEquals(2, changes.size());
        assertTrue(warnings.getLast().rejected());
        press(field, BACKSPACE);
        field.handle(new Input(TEXT, "abc"));
        assertEquals(prefix, field.value());
        assertEquals(3, changes.size());
        assertTrue(warnings.getLast().rejected());
        field.handle(new Input(TEXT, "中界"));
        assertEquals(prefix + "中界", field.value());
        assertEquals(4, changes.size());
        field.maxLength(16);
        assertEquals(4, changes.size());
    }

    @Test
    void fieldEditsWholeGraphemesAndRejectsOversizeInputAtomically() {
        Controls.Field field = Controls.input("Name");
        field.value("Ae\u0301B");
        press(field, LEFT, BACKSPACE);
        field.handle(new Input(TEXT, "中"));
        assertEquals("A中B", field.value());
        press(field, HOME, DELETE, END);
        assertEquals("中B", field.value());
        field.value("a".repeat(128));
        field.handle(new Input(TEXT, "z"));
        assertEquals("a".repeat(128), field.value());
        assertThrows(IllegalArgumentException.class, () -> field.value("a".repeat(129)));
        assertThrows(IllegalArgumentException.class, () -> field.value("a\nb"));
        field.readOnly(true);
        press(field, HOME, DELETE, BACKSPACE);
        assertEquals("a".repeat(128), field.value());
        field.enabled(false);
        assertFalse(field.focusable());
        assertFalse(field.handle(new Input(TEXT, "x")));
    }

    @Test
    void maskedOutputPreservesCursorWithoutLeakingValueOrDiagnostic() {
        assertTrue(Controls.password("Password").masked());
        assertFalse(Controls.input("Text").masked());
        Controls.Field field = Controls.password("Key");
        try (Root root = root(field)) {
            field.setSecret("abcdef".toCharArray());
            String plain = paint(root, 9, 1).row(0);
            field.setSecret("中中中中中中".toCharArray());
            assertEquals(plain, paint(root, 9, 1).row(0));
            assertTrue(plain.endsWith("<**  "));
            assertTrue(paint(root, 9, 1).ink(7, 0).reverse());
            Frame narrow = paint(root, 1, 1);
            assertEquals("<", narrow.row(0));
            assertFalse(narrow.ink(0, 0).reverse());
            field.validation("中");
            assertFalse(paint(root, 40, 1).row(0).contains("中"));
            assertTrue(paint(root, 40, 1).row(0).contains("Invalid input"));
            assertFalse(field.toString().contains("中"));
        }
    }

    @Test
    void multilineNavigationAndValidationShareTheAllocation() {
        Controls.Field field = Controls.multiline("Notes");
        try (Root root = root(field)) {
            field.value("one");
            press(field, ENTER);
            field.handle(new Input(TEXT, "two"));
            press(field, UP, HOME, DELETE);
            assertEquals("ne\ntwo", field.value());
            field.validation("Required");
            Frame frame = paint(root, 24, 3);
            assertTrue(frame.row(0).contains("Notes"));
            assertTrue(frame.row(0).contains("ne"));
            assertTrue(frame.ink(frame.row(0).indexOf("ne"), 0).reverse());
            assertTrue(frame.row(1).contains("two"));
            assertTrue(frame.row(2).contains("Required"));
            root.click(4, 1);
            assertEquals("ne\ntwo", field.value());
            field.validation(null);
            assertThrows(IllegalArgumentException.class, () -> field.validation(""));
            press(field, DOWN, END);
            Frame last = paint(root, 24, 1);
            assertTrue(last.row(0).contains("two "));
            assertTrue(last.ink(last.row(0).indexOf("two") + 3, 0).reverse());
        }
    }

    @Test
    void multilineTracksScrollWithoutChangingTheText() {
        Controls.Field field = Controls.multiline("Notes");
        String text = "first\nsecond\nthird\n012345678901234567890123456789\nlast";
        field.value(text);
        try (Root root = root(field)) {
            Frame frame = paint(root, 24, 4);
            assertTrue(frame.row(0).contains("first"));
            assertTrue(frame.row(3).contains("●"));
            assertTrue(frame.row(3).contains("░"));
            root.click(23, 2);
            assertTrue(paint(root, 24, 4).row(2).contains("last"));
            root.click(22, 3);
            assertTrue(paint(root, 24, 4).row(1).contains("89"));
            root.handle(new Input(DRAG, 8, 3));
            assertTrue(paint(root, 24, 4).row(1).contains("012345"));
            root.handle(new Input(RELEASE, 8, 3));
            assertEquals(text, field.value());
        }
    }

    @Test
    void refreshOnPreservesSelectionAndChecksNewOptions() {
        Controls.Choice choice = Controls.combo("Choice", List.of("A", "B"), false);
        choice.select(1);
        AtomicInteger revision = new AtomicInteger();
        choice.refreshOn(() -> List.of(revision.get()), () -> revision.get() == 1 ? List.of("B") : List.of());
        choice.refresh();
        assertEquals(1, choice.index());
        revision.incrementAndGet();
        choice.refresh();
        assertEquals(0, choice.index());
        assertEquals("B", choice.value());
        revision.incrementAndGet();
        assertThrows(IllegalArgumentException.class, choice::refresh);
        assertEquals("B", choice.value());
        assertThrows(IllegalStateException.class, () -> Controls.list("List", List.of("A", "B"), 2)
                .refreshOn(List::of, List::of));
    }

    @Test
    void singleAndMultipleListsUseVisibleRowsAndRespectSelectionLimits() {
        Controls.Choice single = Controls.list("Colour", OPTIONS, 1);
        press(single, END);
        assertEquals(Set.of(3), single.selected());
        Controls.Choice multiple = Controls.list("Colour", OPTIONS, 2);
        try (Root root = root(multiple)) {
            paint(root, 24, 2);
            root.click(0, 0);
            root.click(0, 1);
            press(multiple, END, ENTER);
            assertFalse(multiple.scroll(1));
            assertEquals(Set.of(0, 1), multiple.selected());
            assertTrue(paint(root, 24, 2).row(1).contains("White"));
            root.click(0, 1);
            assertEquals(Set.of(0, 1), multiple.selected());
            press(multiple, HOME, ENTER, PAGE_DOWN, ENTER);
            assertEquals(Set.of(1, 2), multiple.selected());
            assertThrows(IllegalArgumentException.class, () -> Controls.list("Colour", OPTIONS, 0));
            assertThrows(IllegalArgumentException.class, () -> Controls.list("Colour", OPTIONS, 5));
        }
    }

    @Test
    void radiosAndCombosCommitExactlyOneOptionOrCancelPreview() {
        Controls.Choice radio = Controls.radio("Colour", OPTIONS);
        press(radio, DOWN);
        assertEquals(Set.of(1), radio.selected());
        radio.select(3);
        assertEquals("White", radio.value());
        assertThrows(IndexOutOfBoundsException.class, () -> radio.select(4));
        assertThrows(IllegalArgumentException.class, () -> Controls.radio("Colour", List.of("A", "A")));
        Controls.Choice combo = Controls.combo("Colour", OPTIONS, false);
        press(combo, ENTER, DOWN);
        assertTrue(combo.opened());
        assertEquals("Red", combo.value());
        press(combo, ESCAPE);
        assertEquals(0, combo.index());
        press(combo, ENTER, END, ENTER);
        assertEquals("White", combo.value());
        assertFalse(combo.opened());
        assertFalse(combo.handle(new Input(TEXT, "x")));
        Controls.Choice editable = Controls.combo("Colour", OPTIONS, true);
        editable.handle(new Input(TEXT, "wood"));
        assertEquals("Redwood", editable.value());
        assertTrue(editable.selected().isEmpty());
        press(editable, ENTER, END, ESCAPE);
        assertEquals(0, editable.index());
        assertEquals("Redwood", editable.value());
        press(editable, ENTER, DOWN, ENTER);
        assertEquals("Green", editable.value());
        assertThrows(IllegalArgumentException.class, () -> Controls.combo("Colour", List.of("Red\n"), true));
        try (Root root = root(editable)) {
            editable.handle(new Input(PASTE_LIMIT));
            assertTrue(paint(root, 32, 1).row(0).contains("Paste discarded"));
            assertEquals("Green", editable.value());
        }
    }

    @Test
    void integerControlsClampWithoutOverflowAndUseTrackEndpoints() {
        Controls.NumberField spinner = Controls.spinner("Attempts", -1, 3, 0);
        press(spinner, PAGE_UP);
        assertEquals(3, spinner.value());
        press(spinner, PAGE_DOWN);
        assertEquals(-1, spinner.value());
        assertThrows(IllegalArgumentException.class, () -> spinner.value(4));
        assertThrows(IllegalArgumentException.class, () -> Controls.slider("Rate", 5, 0, 0));
        try (Root root = root(spinner)) {
            assertTrue(paint(root, 32, 1).row(0).endsWith("-1 .+"));
            root.click(31, 0);
            assertEquals(0, spinner.value());
            root.click(30, 0);
            assertEquals(-1, spinner.value());
        }
        Controls.NumberField slider = Controls.slider("Rate", Integer.MIN_VALUE, Integer.MAX_VALUE, 0);
        try (Root root = root(slider)) {
            paint(root, 32, 1);
            root.click(31, 0);
            press(slider, RIGHT);
            assertEquals(Integer.MAX_VALUE, slider.value());
            root.click(16, 0);
            press(slider, LEFT);
            assertEquals(Integer.MIN_VALUE, slider.value());
        }
    }

    @Test
    void commandBarSkipsDisabledActionsAndInvokesByVisibleHit() {
        AtomicInteger count = new AtomicInteger();
        Command blocked = new Command("blocked", "Off", () -> false, () -> fail("disabled"));
        Command run = new Command("run", "Run", () -> true, count::incrementAndGet);
        View bar = Controls.bar(List.of(blocked, run));
        try (Root root = root(bar)) {
            paint(root, 24, 1);
            root.click(0, 0);
            assertEquals(0, count.get());
            root.click(11, 0);
            press(bar, LEFT, ENTER);
            assertEquals(2, count.get());
        }
        assertFalse(Controls.button(blocked).focusable());
        assertFalse(Controls.bar(List.of(blocked)).focusable());
        assertThrows(IllegalArgumentException.class, () -> Controls.bar(List.of(run, run)));
    }

    @Test
    void constructingABarDoesNotReadTheModelBeforeItIsReady() {
        java.util.concurrent.atomic.AtomicBoolean ready = new java.util.concurrent.atomic.AtomicBoolean();
        Command save = new Command("save", "Save", () -> {
            assertTrue(ready.get());
            return true;
        }, () -> {});
        View plain = Controls.bar(List.of(save));
        Controls.ActionBar observed = Controls.actionBar(List.of(save));
        ready.set(true);
        assertTrue(plain.focusable());
        assertSame(save, observed.selected().orElseThrow());
    }

    @Test
    void selectionListenersTrackNavigationPointerAndAvailabilityWithoutInvokingActions() {
        java.util.concurrent.atomic.AtomicBoolean enabled = new java.util.concurrent.atomic.AtomicBoolean(true);
        AtomicInteger calls = new AtomicInteger();
        Command save = new Command("save", "Save", enabled::get, calls::incrementAndGet);
        Command off = new Command("off", "Off", () -> false, () -> fail("disabled"));
        Command reset = new Command("reset", "Reset", enabled::get, calls::incrementAndGet);
        for (Controls.Orientation direction : Controls.Orientation.values()) {
            Controls.ActionBar bar = Controls.actionBar(List.of(save, off, reset), direction, 3);
            java.util.ArrayList<Controls.SelectionChange> events = new java.util.ArrayList<Controls.SelectionChange>();
            java.util.function.Consumer<Controls.SelectionChange> observer = events::add;
            bar.addSelectionListener(observer);
            bar.addSelectionListener(observer);
            assertSame(save, bar.selected().orElseThrow());
            try (Root root = root(bar)) {
                paint(root, 48, 6);
                root.handle(new Input(DOWN));
                root.handle(new Input(END));
                assertSame(reset, bar.selected().orElseThrow());
                assertEquals(1, events.size());
                assertSame(save, events.getFirst().previous().orElseThrow());
                assertSame(reset, events.getFirst().current().orElseThrow());
                root.handle(new Input(CLICK, 3, 0));
                root.handle(new Input(RELEASE, 3, 1));
                assertEquals(0, calls.get());
                assertEquals(2, events.size());
                assertSame(save, events.getLast().current().orElseThrow());
                enabled.set(false);
                paint(root, 48, 6);
                paint(root, 48, 6);
                assertEquals(3, events.size());
                assertTrue(bar.selected().isEmpty());
                assertTrue(events.getLast().current().isEmpty());
                enabled.set(true);
                paint(root, 48, 6);
                assertEquals(4, events.size());
                assertTrue(events.getLast().previous().isEmpty());
                bar.removeSelectionListener(observer);
                root.handle(new Input(DOWN));
                assertEquals(4, events.size());
            }
        }
    }

    @Test
    void commandBarsCenterCaptionsInEqualWidthFaces() {
        Command save = new Command("save", "Save", () -> true, () -> {});
        Command cancel = new Command("cancel", "Cancel", () -> true, () -> {});
        List<Command> commands = List.of(save, cancel);
        try (Root root = root(Controls.bar(commands, Controls.Orientation.HORIZONTAL, 2))) {
            assertEquals(" [> Save  ] [ Cancel ] ", paint(root, 23, 1).row(0));
        }
        try (Root root = root(Controls.bar(commands, Controls.Orientation.VERTICAL, 2))) {
            Frame frame = paint(root, 12, 2);
            assertEquals(" [> Save  ] ", frame.row(0));
            assertEquals(" [ Cancel ] ", frame.row(1));
        }
    }

    @Test
    void verticalBarScrollsSkipsDisabledEntriesAndIgnoresShadowRows() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "Save", () -> true, calls::incrementAndGet);
        Command off = new Command("off", "Off", () -> false, () -> fail("disabled"));
        Command last = new Command("last", "Cancel", () -> true, () -> calls.addAndGet(10));
        View bar = Controls.bar(List.of(first, off, last), Controls.Orientation.VERTICAL);
        try (Root root = root(bar)) {
            paint(root, 16, 2);
            root.handle(new Input(DOWN));
            Frame frame = paint(root, 16, 2);
            assertTrue(frame.row(0).contains("Off"));
            assertTrue(frame.row(1).contains("Cancel"));
            root.click(4, 0);
            assertEquals(0, calls.get());
            root.click(4, 1);
            assertEquals(10, calls.get());
            root.handle(new Input(DOWN));
            assertTrue(paint(root, 16, 2).row(0).contains("Save"));
            root.handle(new Input(END));
            root.handle(new Input(ENTER));
            assertEquals(20, calls.get());
            root.handle(new Input(HOME));
            paint(root, 16, 6);
            root.click(4, 1);
            root.click(4, 3);
            root.click(4, 5);
            assertEquals(20, calls.get());
            root.click(4, 4);
            assertEquals(30, calls.get());
        }
    }

    @Test
    void commandBarUsesTheSameGraphemeSlotsForPaintingAndHitTesting() {
        AtomicInteger count = new AtomicInteger();
        Command wide = new Command("wide", "界", () -> true, () -> count.set(1));
        Command composed = new Command("composed", "e\u0301", () -> true, () -> count.set(2));
        Command last = new Command("last", "Last", () -> true, () -> count.set(3));
        try (Root root = root(Controls.bar(List.of(wide, composed, last)))) {
            paint(root, 24, 1);
            root.click(4, 0);
            assertEquals(1, count.get());
            root.click(12, 0);
            assertEquals(2, count.get());
            root.click(21, 0);
            assertEquals(3, count.get());
        }
    }

    @Test
    void statusBarUsesSharedAvailabilityForDrawingAndClicks() {
        AtomicInteger count = new AtomicInteger();
        Command action = new Command("save", "Save", () -> count.get() == 0, count::incrementAndGet);
        View status = Controls.statusBar(java.util.Map.of(action, "F8"));
        status.update(new Rect(0, 0, 10, 1));
        assertTrue(status.hit(0, 2));
        assertFalse(status.hit(0, 2));
        assertEquals(1, count.get());
        assertThrows(IllegalArgumentException.class, () -> Controls.statusBar(java.util.Map.of()));
        Controls.Menu menu = Controls.menu("Actions", List.of(new Controls.Group("File", List.of(action))));
        assertSame(menu, menu.shortcuts(java.util.Map.of("save", "F8")).belowHeading());
        assertThrows(IllegalArgumentException.class, () -> menu.shortcuts(java.util.Map.of("missing", "F9")));
    }

    @Test
    void checkboxAndStaticIndicatorsExposeLocalState() {
        Controls.Check check = Controls.checkbox("Enabled", false);
        check.checked(true);
        check.enabled(false);
        press(check, ENTER);
        assertTrue(check.checked());
        assertFalse(check.focusable());
        check.enabled(true);
        press(check, ENTER);
        assertFalse(check.checked());
        Node content = Node.rows("screen", Node.leaf("check", check),
                Node.leaf("busy", Controls.busy("Saving")),
                Node.leaf("line", Controls.separator()),
                Node.leaf("value", Controls.value("Mode", () -> "Auto")));
        try (Root root = new Root(content, "check", 1, 1, new Theme("split { separation: none }"))) {
            Frame frame = paint(root, 20, 4);
            assertTrue(frame.row(1).contains("Saving"));
            assertEquals("─".repeat(20), frame.row(2));
            assertTrue(frame.row(3).contains("Mode: Auto"));
        }
    }

    @Test
    void shortcutLabelsFollowTheKeyAndStayLocalToTheCommandInstance() {
        Command save = new Command("save", "Save", () -> true, () -> {});
        Command other = new Command("save", "Other", () -> true, () -> {});
        Shortcuts bindings = new Shortcuts(java.util.Map.of(FunctionKey.F3, save));
        assertEquals("F3", bindings.label(save));
        assertThrows(IllegalArgumentException.class, () -> bindings.label(other));
        Node screen = Node.rows("screen", Node.leaf("status", bindings.statusBar()).size(1, 1, 0),
                Node.leaf("control", Controls.button(save)));
        try (Root root = new Root(screen, "control", 1, 1, new Theme(""))) {
            assertTrue(paint(root, 32, 2).row(0).contains("F3 Save"));
        }
        for (Command command : List.of(save, other)) {
            Controls.Menu menu = Controls.menu("Actions", List.of(new Controls.Group("File", List.of(command))))
                    .withShortcuts(bindings);
            try (Root root = root(menu)) {
                paint(root, 32, 5);
                root.openMenu("control");
                Frame frame = paint(root, 32, 5);
                assertEquals(command == save, frame.row(0).contains("F3") || frame.row(1).contains("F3"));
            }
        }
    }

    @Test
    void toggleHandlesSingleSpaceAndActivationOnlyWhenEnabled() {
        Toggle toggle = new Toggle("Notifications", false);
        AtomicInteger invalidations = new AtomicInteger();
        toggle.attached(invalidations::incrementAndGet);
        assertFalse(toggle.handle(new Input(TEXT, "  ")));
        assertTrue(toggle.handle(new Input(TEXT, " ")));
        assertTrue(toggle.checked());
        assertEquals(1, invalidations.get());
        assertTrue(toggle.hit(0, 2));
        assertFalse(toggle.checked());
        toggle.enabled(false);
        assertFalse(toggle.focusable());
        assertFalse(toggle.handle(new Input(TEXT, " ")));
        assertFalse(toggle.hit(0, 2));
        assertFalse(toggle.handle(new Input(ENTER)));
        assertFalse(toggle.checked());
        assertEquals(3, invalidations.get());
    }

    @Test
    void toggleShowsTextualStateAndDisabledMarkerInAscii() {
        Toggle toggle = new Toggle("Alerts", false);
        Node screen = Node.rows("screen", Node.leaf("toggle", toggle).size(1, 1, 0),
                Node.leaf("fallback", Controls.input("Name")));
        try (Root root = new Root(screen, "fallback", 1, 1, new Theme(""))) {
            Screen.Profile profile = new Screen.Profile(24, 3, true);
            Rect box = new Rect(0, 0, 24, 3);
            root.update(box, profile.palette());
            root.focus("toggle");
            Frame frame = new Frame(profile);
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("[* OFF] Alerts"), frame.row(0));
            toggle.checked(true);
            toggle.enabled(false);
            root.update(box, profile.palette());
            frame = new Frame(profile);
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("-[ ON *] Alerts"), frame.row(0));
            assertEquals("fallback", root.focused());
            assertEquals("1", paint(root, 1, 3).row(0));
            toggle.checked(false);
            assertEquals("OFF", paint(root, 3, 3).row(0));
        }
    }

    @Test
    void inlineSelectCommitsImmediatelyWithoutOpeningAPopup() {
        Select select = new Select("Color", OPTIONS);
        try (Root root = root(select)) {
            assertTrue(paint(root, 24, 2).row(0).contains("Color: Red"));
            root.handle(new Input(RIGHT));
            assertEquals("Green", select.value());
            assertEquals(Set.of(1), select.selected());
            assertFalse(select.opened());
            root.click(23, 0);
            assertEquals("Blue", select.value());
            root.click(0, 0);
            assertEquals("Green", select.value());
            root.handle(new Input(END));
            assertFalse(select.scroll(1));
            assertEquals("White", select.value());
            root.handle(new Input(HOME));
            assertFalse(select.scroll(-1));
            assertEquals("Red", select.value());
            assertEquals("R", paint(root, 1, 2).row(0));
            assertEquals(" Red>", paint(root, 5, 2).row(0));
        }
    }

    @Test
    void shadowedCommandBarReservesAnInertGapWhenItFits() {
        AtomicInteger calls = new AtomicInteger();
        Command first = new Command("first", "Run", () -> true, calls::incrementAndGet);
        Command second = new Command("second", "End", () -> true, () -> calls.addAndGet(10));
        Theme theme = new Theme(":root { background-color: white } .button { shadow: true; background-color: blue }"
                + " .shadow { background-color: black }");
        try (Root root = new Root(Node.leaf("bar", Controls.bar(List.of(first, second))), "bar", 1, 1, theme)) {
            Rect box = new Rect(0, 0, 23, 2);
            org.egothor.savrita.render.Palette palette = org.egothor.savrita.render.Palette.RGB;
            root.update(box, palette);
            Frame frame = new Frame(new Screen.Profile(23, 2, false, palette));
            root.paint(frame, box);
            assertEquals("    Run   ▖    End   ▖ ", frame.row(0));
            assertEquals("  ▀▀▀▀▀▀▀▀▘  ▀▀▀▀▀▀▀▀▘ ", frame.row(1));
            assertEquals(0, frame.ink(2, 1).foreground());
            assertEquals(0xffffff, frame.ink(2, 1).background());
            assertEquals(0, frame.ink(10, 1).foreground());
            assertEquals(0xffffff, frame.ink(10, 1).background());
            assertEquals(0, frame.ink(10, 0).foreground());
            assertEquals(0xffffff, frame.ink(10, 0).background());
            assertEquals(0xffffff, frame.ink(11, 0).background());
            assertEquals(0xffffff, frame.ink(11, 1).background());
            root.click(10, 0);
            root.click(11, 0);
            root.click(11, 1);
            assertEquals(0, calls.get());
            root.click(12, 0);
            assertEquals(10, calls.get());
            Rect narrow = new Rect(0, 0, 20, 2);
            root.update(narrow, palette);
            frame = new Frame(new Screen.Profile(20, 2, false, palette));
            root.paint(frame, narrow);
            assertEquals("   Run   ▖   End   ▖", frame.row(0));
            assertEquals(" ▀▀▀▀▀▀▀▀▘ ▀▀▀▀▀▀▀▀▘", frame.row(1));
            root.click(10, 0);
            assertEquals(20, calls.get());
            Frame ascii = new Frame(new Screen.Profile(20, 2, true, palette));
            root.paint(ascii, narrow);
            assertEquals("   Run   |   End   |", ascii.row(0));
        }
    }

    @Test
    void choiceLoadsFixedCaptionsAndEditableValues() {
        Controls.Choice fixed = Controls.combo("Filter", List.of("all", "even"), false);
        fixed.loadText("even");
        assertEquals(1, fixed.index());
        assertFalse(fixed.listMode());
        press(fixed, Screen.Key.UP);
        assertEquals(0, fixed.index());
        assertEquals(1, fixed.committedIndex());
        assertEquals("even", fixed.value());
        assertThrows(IllegalArgumentException.class, () -> fixed.loadText("unknown"));
        assertEquals("even", fixed.value());
        assertThrows(NullPointerException.class, () -> fixed.loadText(null));
        Controls.Choice editable = new org.egothor.savrita.ui.ChoiceField("Team", List.of("A", "B"),
                org.egothor.savrita.ui.ChoiceField.Kind.EDITABLE, 1);
        editable.loadText("Custom");
        assertEquals("Custom", editable.value());
        assertThrows(IllegalStateException.class, editable::committedIndex);
        Controls.Choice list = Controls.list("Options", List.of("A", "B"), 2);
        assertTrue(list.listMode());
        assertThrows(IllegalStateException.class, list::committedIndex);
        assertThrows(IllegalStateException.class, () -> list.loadText("A"));
    }
}
