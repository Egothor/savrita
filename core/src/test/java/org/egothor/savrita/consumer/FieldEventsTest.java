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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.*;
import org.egothor.savrita.ui.Observation.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FieldEventsTest {
    private static Root root(Node tree, String id) {
        Root root = new Root(tree, id, 1, 1, Theme.modernDark());
        root.glyphs(GlyphSet.MODERN);
        return root;
    }

    private static Frame paint(Root root, int width, int height) {
        Screen.Profile profile = new Screen.Profile(width, height, false, Palette.RGB);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, width, height));
        return frame;
    }

    @Test void localAccessIsSeparateFromEffectiveNodeExposureAndCommittedValue() {
        Toggle check = new Toggle("Updates", true);
        Select choice = new Select("Mode", List.of("One", "Two"));
        ArrayList<Access> access = new ArrayList<Access>();
        ArrayList<BooleanChange> values = new ArrayList<BooleanChange>();
        try (Subscription _ = check.observeAccess(access::add);
             Subscription _ = choice.observeAccess(access::add);
             Subscription _ = check.observeBoolean(values::add)) {
            check.enabled(false);
            check.enabled(false);
            choice.enabled(false);
            assertEquals(2, access.size());
            assertTrue(access.stream().allMatch(event -> !event.enabled() && !event.readOnly() && event.target() == null));
            assertTrue(values.isEmpty());
            assertTrue(check.checked());
            check.enabled(true);
            choice.enabled(true);
            try (Root root = root(Node.rows("tree", Node.leaf("check", check), Node.leaf("choice", choice)), "check")) {
                paint(root, 30, 2);
                check.enabled(false);
                assertEquals("check", access.getLast().target().id());
                root.enabled("choice", false);
                paint(root, 30, 2);
                assertEquals(5, access.size());
            }
            assertEquals(5, access.size());
        }
    }

    @Test void closingPreviewOnDisableReportsRollbackBeforeAccess() {
        Controls.Choice choice = Controls.combo("Pick", List.of("A", "B"), false);
        ArrayList<String> order = new ArrayList<String>();
        try (Subscription _ = choice.observeSelection(e -> order.add(e.kind().name()));
             Subscription _ = choice.observeViewport(e -> order.add("rows=" + e.after().capacity()));
             Subscription _ = choice.observeAccess(e -> order.add("enabled=" + e.enabled()))) {
            choice.update(new Rect(0, 0, 20, 2));
            choice.handle(new Input(Key.DOWN));
            choice.enabled(false);
            assertEquals(List.of("OPENED", "HIGHLIGHT", "rows=2", "HIGHLIGHT", "PREVIEW_CANCELLED",
                    "CLOSED", "rows=0", "enabled=false"), order);
            assertEquals("A", choice.value());
        }
    }

    @Test void optionViewportTracksRealOffsetAndResizeSeparatelyFromSelection() {
        Controls.Choice list = Controls.list("Options", List.of("A", "B", "C", "D"), 2);
        ArrayList<ListViewportChange> changes = new ArrayList<ListViewportChange>();
        try (Subscription _ = list.observeViewport(changes::add)) {
            list.update(new Rect(0, 0, 20, 2));
            list.handle(new Input(Key.END));
            list.handle(new Input(Key.END));
            list.update(new Rect(0, 0, 20, 4));
            assertEquals(List.of(0, 2, 2), changes.stream().map(event -> event.after().first()).toList());
            assertEquals(4, changes.getLast().after().capacity());
            assertTrue(list.committedOptions().isEmpty());
        }
        list.handle(new Input(Key.HOME));
        assertEquals(3, changes.size());
    }

    @Test void checkedAndNumericConsumersShareStateAcrossFactoriesAndWrappers() {
        ArrayList<BooleanChange> booleans = new ArrayList<BooleanChange>();
        for (Controls.Check check : List.of(new Toggle("Toggle", false), new CheckBox("Check", false),
                Controls.checkbox("Factory", false))) {
            BooleanValue value = check;
            Consumer<BooleanChange> listener = booleans::add;
            value.observeBoolean(listener);
            value.observeBoolean(listener);
            check.checked(false);
            check.handle(new Input(Key.ENTER));
            assertTrue(value.checked());
            check.checked(false);
            assertFalse(check.handleDefaultEnter());
        }
        assertEquals(6, booleans.size());
        assertEquals(Cause.KEYBOARD, booleans.getFirst().cause());
        assertEquals(Cause.PROGRAMMATIC, booleans.getLast().cause());
        TriStateCheck check = new TriStateCheck("Mixed", TriStateChanges.State.MIXED);
        ArrayList<TriStateChange> states = new ArrayList<TriStateChange>();
        check.observeState(states::add);
        check.handle(new Input(Key.ENTER));
        assertEquals(TriStateChanges.State.CHECKED, check.state());
        assertEquals(TriStateChanges.State.MIXED, states.getFirst().previous());
        ArrayList<IntChange> numbers = new ArrayList<IntChange>();
        for (Controls.NumberField number : List.of(Controls.spinner("X", Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE),
                Controls.slider("Y", Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE))) {
            IntValue value = number;
            value.observeInt(numbers::add);
            number.handle(new Input(Key.PAGE_DOWN));
            number.handle(new Input(Key.END));
            number.handle(new Input(Key.PAGE_UP));
            assertEquals(Integer.MAX_VALUE, value.value());
            number.value(0);
        }
        assertEquals(4, numbers.size());
        assertEquals(Integer.MIN_VALUE, numbers.getFirst().previous());
        assertEquals(Integer.MAX_VALUE, numbers.getFirst().current());
        Controls.NumberField single = Controls.spinner("Fixed", 2, 2, 2);
        single.observeInt(numbers::add);
        single.scroll(-1);
        assertEquals(4, numbers.size());
        assertThrows(IllegalArgumentException.class, () -> single.value(3));
    }

    @Test void maskedProducerRedactsEvenRejectedInputAndFormDiagnostics() {
        for (Controls.Field field : List.of(Controls.password("Token"), new TextField("Key", TextField.Kind.PASSWORD))) {
            ArrayList<SecretChange> changes = new ArrayList<SecretChange>();
            ArrayList<Validation> errors = new ArrayList<Validation>();
            ArrayList<FormChange> forms = new ArrayList<FormChange>();
            assertThrows(IllegalStateException.class, field::textChanges);
            field.secretChanges().observeSecret(changes::add);
            field.observeValidation(errors::add);
            try (Root root = root(Node.leaf("token", field), "token")) {
                InputForm form = new InputForm().secretField("token", field, value -> false);
                form.observeForm(forms::add);
                field.setSecret("private-123".toCharArray());
                field.setSecret("private-123".toCharArray());
                paint(root, 32, 2);
                root.handle(new Input(Key.LEFT));
                root.handle(new Input(Key.RIGHT));
                root.inputSecret(new char[]{'x'});
                root.handle(new Input(Key.PASTE_LIMIT));
                assertFalse(form.validate(root));
                Frame frame = paint(root, 32, 2);
                assertFalse(frame.row(1).contains("private"));
                assertTrue(frame.row(1).contains("Invalid input"));
                assertEquals(2, changes.size());
                assertEquals(2, errors.size());
                assertTrue(errors.getFirst().rejected());
                assertEquals(ValidationCode.INVALID, errors.getLast().code());
                assertEquals(List.of("token"), forms.getLast().errors());
                assertFalse((changes.toString() + errors + forms).contains("private"));
                assertArrayEquals("private-123x".toCharArray(), field.copySecret());
            }
        }
    }

    @Test void ordinaryEditorReportsCaretViewportRejectionsAndBinding() {
        Controls.Field memo = Controls.multiline("Memo");
        ArrayList<TextChange> changes = new ArrayList<TextChange>();
        ArrayList<Validation> errors = new ArrayList<Validation>();
        ArrayList<Access> access = new ArrayList<Access>();
        memo.textChanges().observeText(changes::add);
        memo.observeValidation(errors::add);
        memo.observeAccess(access::add);
        try (Resources data = new Resources("events"); Root root = root(Node.leaf("memo", memo), "memo")) {
            paint(root, 28, 5);
            Live.attach(root, data).<String>watch(receive -> {
                receive.accept("A\nB\nC\nD\nE");
                return () -> {};
            }, memo::value, "memo");
            assertEquals(Cause.BINDING, changes.getFirst().cause());
            paint(root, 28, 5);
            memo.scroll(1);
            assertEquals(1, changes.getLast().top());
            memo.handle(new Input(Key.LEFT));
            assertEquals(8, changes.getLast().caret());
            memo.handle(new Input(Key.PASTE_LIMIT));
            assertTrue(errors.getLast().rejected());
            memo.readOnly(true);
            memo.readOnly(true);
            memo.enabled(false);
            assertEquals(2, access.size());
        }
    }

    @Test void choiceEventsSeparatePreviewFromImmediateSelectionAndRefresh() {
        ArrayList<ChoiceChange> events = new ArrayList<ChoiceChange>();
        List<String> options = List.of("A", "B", "C");
        for (Controls.Choice choice : List.of(Controls.radio("Radio", options), new Select("Inline", options),
                Controls.list("Single", options, 1))) {
            SelectionChanges selection = choice;
            selection.observeSelection(events::add);
            choice.handle(new Input(Key.DOWN));
            assertEquals(Set.of("B"), selection.committedOptions());
            assertEquals("B", selection.highlight());
        }
        assertEquals(6, events.size());
        assertTrue(events.stream().noneMatch(e -> e.kind() == ChoiceKind.COMMITTED));
        Controls.Choice multi = Controls.list("Multiple", options, 2);
        multi.observeSelection(events::add);
        multi.selected(Set.of(0, 2));
        multi.selected(Set.of(1, 2));
        assertEquals(Set.of("B"), events.getLast().added());
        assertEquals(Set.of("A"), events.getLast().removed());
        assertThrows(UnsupportedOperationException.class, () -> events.getLast().added().clear());
        Controls.Choice combo = Controls.combo("Combo", options, false);
        AtomicInteger generation = new AtomicInteger();
        combo.refreshOn(() -> List.of(generation.get()), () -> List.of("C", "A", "B"));
        events.clear();
        combo.observeSelection(events::add);
        combo.handle(new Input(Key.DOWN));
        combo.handle(new Input(Key.ESCAPE));
        assertEquals(List.of(ChoiceKind.OPENED, ChoiceKind.HIGHLIGHT, ChoiceKind.HIGHLIGHT,
                ChoiceKind.PREVIEW_CANCELLED, ChoiceKind.CLOSED), events.stream().map(ChoiceChange::kind).toList());
        assertEquals(Dismissal.ESCAPE, events.getLast().reason());
        assertEquals("A", combo.value());
        combo.handle(new Input(Key.DOWN));
        combo.handle(new Input(Key.ENTER));
        assertEquals(ChoiceKind.COMMITTED, events.get(events.size() - 2).kind());
        generation.incrementAndGet();
        combo.refresh();
        assertEquals(ChoiceKind.OPTIONS, events.getLast().kind());
        assertEquals("B", combo.value());
        assertEquals(2, combo.committedIndex());
        Controls.Choice editable = Controls.combo("Edit", options, true);
        ArrayList<TextChange> edits = new ArrayList<TextChange>();
        editable.textChanges().observeText(edits::add);
        editable.value("custom");
        assertEquals("custom", edits.getFirst().current());
        assertTrue(editable.committedOptions().isEmpty());
        editable.value("B");
        assertEquals(Set.of("B"), editable.committedOptions());
    }

    @Test void editableChoiceReportsValidationAndRejectsFixedChoiceRegistration() {
        Controls.Choice choice = Controls.combo("Edit", List.of("A"), true);
        ArrayList<Validation> errors = new ArrayList<Validation>();
        Subscription subscription = choice.observeValidation(errors::add);
        choice.validation("Invalid");
        choice.validation("Invalid");
        choice.validation(null);
        subscription.close();
        choice.validation("Invalid");
        assertEquals(List.of(true, false), errors.stream().map(Validation::invalid).toList());
        Controls.Choice fixed = Controls.combo("Fixed", List.of("A"), false);
        assertThrows(IllegalStateException.class, () -> fixed.observeValidation(errors::add));
    }

    @Test void modernLabelsHonorExplicitWidthsAndEmptyFieldHints() {
        Controls.Field field = Controls.input("A");
        Controls.Choice choice = Controls.combo("B", List.of("Option"), false);
        field.placeholder("Hint");
        field.labelWidth(10);
        choice.labelWidth(12);
        Node tree = Node.rows("tree", Node.leaf("field", field), Node.leaf("choice", choice));
        try (Root root = root(tree, "choice")) {
            Frame frame = paint(root, 40, 2);
            assertEquals(11, frame.row(0).indexOf("Hint"));
            int position = frame.row(1).indexOf("Option");
            choice.labelWidth(16);
            assertEquals(position + 4, paint(root, 40, 2).row(1).indexOf("Option"));
            field.labelWidth(4096);
            assertEquals(21, paint(root, 40, 2).row(0).indexOf("Hint"));
            field.labelWidth(0);
            choice.labelWidth(0);
            root.focus("field");
            assertFalse(paint(root, 40, 2).row(0).contains("Hint"));
            field.value("Entered");
            root.focus("choice");
            assertTrue(paint(root, 40, 2).row(0).contains("Entered"));
        }
        assertThrows(IllegalArgumentException.class, () -> field.placeholder(" "));
        assertThrows(IllegalArgumentException.class, () -> field.labelWidth(-1));
        assertThrows(IllegalArgumentException.class, () -> choice.labelWidth(4097));
        Controls.Choice radio = Controls.radio("Radio", List.of("A"));
        assertThrows(IllegalArgumentException.class, () -> radio.labelWidth(10));
    }

    @Test void popupFollowsWindowAndClosesOnModalDisableAndRemoval() {
        Controls.Choice combo = Controls.combo("Choice", List.of("A", "B", "C", "D", "E", "F"), false);
        ArrayList<ChoiceChange> changes = new ArrayList<ChoiceChange>();
        combo.observeSelection(changes::add);
        try (Root root = root(Node.leaf("base", Controls.input("Base")), "base")) {
            Root.Window window = root.open(Node.rows("panel", Node.leaf("choice", combo).size(1, 1, 0),
                    Node.leaf("other", Controls.input("Other"))), "choice", new Rect(4, 1, 24, 4), false);
            paint(root, 44, 10);
            root.handle(new Input(Key.DOWN));
            Frame frame = paint(root, 44, 10);
            assertTrue(frame.row(1).contains("▴"));
            assertTrue(frame.row(4).contains("B"));
            window.place(new Rect(17, 7, 24, 3));
            frame = paint(root, 44, 10);
            assertTrue(frame.row(7).contains("▴"));
            assertTrue(frame.row(2).contains("B"));
            assertEquals(frame.row(7).indexOf("A"), frame.row(2).indexOf("│"));
            root.click(frame.row(2).indexOf("B"), 2);
            assertEquals("B", combo.value());
            assertEquals("choice", root.focused());
            root.handle(new Input(Key.DOWN));
            paint(root, 20, 8);
            assertTrue(combo.opened());
            root.message(new Rect(1, 1, 18, 5), "Modal", false);
            assertFalse(combo.opened());
            root.handle(new Input(Key.DOWN));
            assertEquals("B", combo.value());
            root.dismiss();
            paint(root, 44, 10);
            root.handle(new Input(Key.DOWN));
            combo.enabled(false);
            assertFalse(combo.opened());
            combo.enabled(true);
            root.focus("choice");
            root.handle(new Input(Key.DOWN));
            root.remove("choice");
            assertFalse(combo.opened());
            int count = changes.size();
            combo.select(0);
            assertEquals(count, changes.size());
        }
    }

    @Test void sliderCaptureAndCalendarNavigationHaveRealBoundaries() {
        Controls.NumberField slider = Controls.slider("Level", -10, 10, 0);
        ArrayList<Gesture> gestures = new ArrayList<Gesture>();
        slider.observeGestures(gestures::add);
        DatePicker date = new DatePicker(LocalDate.of(2024, 1, 31));
        ArrayList<DateChange> history = new ArrayList<DateChange>();
        date.observeDate(history::add);
        date.today(date.value());
        try (Root root = root(Node.rows("tree", Node.leaf("slider", slider).size(1, 1, 0),
                Node.leaf("calendar", date)), "slider")) {
            paint(root, 40, 10);
            root.handle(new Input(Key.CLICK, 30, 0));
            root.handle(new Input(Key.DRAG, 39, 0));
            root.handle(new Input(Key.RELEASE, 39, 0));
            assertEquals(10, slider.value());
            root.handle(new Input(Key.CLICK, 20, 0));
            root.handle(new Input(Key.NEXT));
            assertEquals(-10, slider.value());
            assertEquals(List.of(GestureKind.STARTED, GestureKind.FINISHED, GestureKind.STARTED, GestureKind.CANCELLED),
                    gestures.stream().map(Gesture::kind).toList());
            root.handle(new Input(Key.PAGE_DOWN));
            assertEquals(LocalDate.of(2024, 1, 31), date.value());
            assertEquals(LocalDate.of(2024, 2, 29), date.highlight());
            root.handle(new Input(Key.ENTER));
            assertEquals(date.highlight(), date.value());
            date.marked(Set.of(date.value()));
            assertEquals(3, history.size());
        }
    }

    @Test void draftValidationSubmissionApplicationAndCancellationAreDistinct() {
        Controls.Field name = Controls.input("Name");
        ArrayList<String> submitted = new ArrayList<String>();
        ArrayList<FormChange> events = new ArrayList<FormChange>();
        try (Root root = root(Node.leaf("base", Controls.input("Base")), "base")) {
            InputForm rules = new InputForm().field("name", name, InputForm.required(20));
            Draft<String> draft = new Draft<>(root, "Draft", 36, 8,
                    List.of(new Draft.Part(Node.leaf("name", name), "", "", null, null)),
                    rules, name::value, value -> List.of(), submitted::add);
            draft.observeForm(events::add);
            paint(root, 48, 14);
            draft.save();
            assertEquals(FormKind.REJECTED, events.getLast().kind());
            assertEquals(List.of("name"), events.getLast().errors());
            name.value("Alex");
            draft.save();
            assertEquals(FormKind.SUBMITTED, events.getLast().kind());
            assertTrue(submitted.isEmpty());
            root.dismiss();
            assertTrue(draft.window().open());
            assertEquals(FormKind.SUBMITTED, events.getLast().kind());
            draft.save();
            paint(root, 48, 14);
            root.handle(new Input(Key.ENTER));
            assertEquals(List.of("Alex"), submitted);
            assertEquals(FormKind.APPLIED, events.getLast().kind());
            assertFalse(draft.window().open());
            assertThrows(IllegalStateException.class, () -> draft.observeForm(events::add));
        }
    }

    @Test void alignmentSurvivesHiddenFieldsAndCompactWidths() {
        Controls.Field shortField = Controls.input("A");
        TextField wideField = new TextField("中中中");
        shortField.value("abc");
        wideField.value("def");
        try (Root root = root(Node.rows("tree", Node.leaf("short", shortField).size(2, 2, 0),
                Node.leaf("wide", wideField).size(2, 2, 0)), "short")) {
            Frame frame = paint(root, 36, 4);
            assertEquals(10, frame.row(0).indexOf("abc"));
            assertEquals(10, frame.row(2).indexOf("def"));
            root.visible("wide", false);
            assertEquals(10, paint(root, 36, 4).row(0).indexOf("abc"));
            frame = paint(root, 8, 4);
            assertTrue(frame.row(1).contains("abc"));
            shortField.value("abcdefghijklmnop");
            assertTrue(paint(root, 8, 4).row(1).contains("‹"));
            root.handle(new Input(Key.HOME));
            assertTrue(paint(root, 8, 4).row(1).contains("›"));
            assertFalse(paint(root, 1, 1).row(0).contains("abc"));
        }
    }

    @Test void fieldListenersUseSnapshotOrderAndDetachWithTheirOwner() {
        TextField field = new TextField("Name");
        ArrayList<String> order = new ArrayList<String>();
        TextChanges text = field.textChanges();
        Subscription[] remove = new Subscription[1];
        Consumer<TextChange> late = event -> order.add("late " + event.current());
        text.observeText(event -> {
            order.add("first " + event.current());
            if (event.current().equals("A")) {
                remove[0].close();
                text.observeText(late);
                field.value("B");
                throw new IllegalStateException("private");
            }
        });
        remove[0] = text.observeText(event -> order.add("second " + event.current()));
        try (Root root = root(Node.leaf("name", field), "name")) {
            assertEquals("name", root.focused());
            field.value("A");
            assertEquals(List.of("first A", "second A", "first B", "late B"), order);
        }
        assertThrows(IllegalStateException.class, () -> field.value("C"));
        assertEquals(4, order.size());
    }

    @Test void inputFormTracksActualDirtyTransitionsAndResetsAfterLoading() {
        Controls.Field field = Controls.input("Name");
        InputForm form = new InputForm().field("name", field, InputForm.required(20));
        ArrayList<FormChange> events = new ArrayList<FormChange>();
        form.observeForm(events::add);
        field.value("A");
        field.value("B");
        form.markClean();
        field.value("C");
        field.value("B");
        assertEquals(List.of(true, false, true, false), events.stream().map(FormChange::dirty).toList());
        assertFalse(form.dirty());
    }

    @Test void sharedFormMembershipAndRetainedChoiceEndWithTheirOwner() {
        Controls.Field field = Controls.input("Name");
        InputForm first = new InputForm().field("name", field, InputForm.required(20));
        InputForm second = new InputForm().field("name", field, InputForm.required(20));
        ArrayList<FormChange> one = new ArrayList<FormChange>();
        ArrayList<FormChange> two = new ArrayList<FormChange>();
        Subscription registration = first.observeForm(one::add);
        second.observeForm(two::add);
        Controls.Choice combo = Controls.combo("Pick", List.of("A", "B"), false);
        try (Root root = root(Node.rows("tree", Node.leaf("name", field), Node.leaf("choice", combo)), "choice")) {
            field.value("A");
            assertEquals(1, one.size());
            assertEquals(1, two.size());
            registration.close();
            field.value("");
            assertEquals(1, one.size());
            assertEquals(2, two.size());
            root.handle(new Input(Key.DOWN));
            assertTrue(combo.opened());
        }
        assertFalse(combo.opened());
        assertEquals("A", combo.highlight());
    }

    @Test void refreshSupplierReentryDoesNotDuplicateCommitOrClosure() {
        Controls.Choice combo = Controls.combo("Choice", List.of("A", "B"), false);
        ArrayList<ChoiceChange> events = new ArrayList<ChoiceChange>();
        AtomicInteger generation = new AtomicInteger();
        combo.observeSelection(events::add);
        combo.refreshOn(() -> List.of(generation.get()), () -> {
            combo.handle(new Input(Key.ENTER));
            return List.of("B", "A");
        });
        combo.handle(new Input(Key.DOWN));
        generation.incrementAndGet();
        combo.refresh();
        assertEquals(List.of(ChoiceKind.OPENED, ChoiceKind.HIGHLIGHT, ChoiceKind.SELECTION,
                ChoiceKind.COMMITTED, ChoiceKind.CLOSED, ChoiceKind.OPTIONS),
                events.stream().map(ChoiceChange::kind).toList());
        assertEquals("B", combo.value());
        assertEquals(0, combo.index());
    }

    @Test void confidentialDraftReportsOnlySafeErrorsAndPreservesFirstEligibleResult() {
        Controls.Field input = Controls.password("Secret");
        ArrayList<FormChange> events = new ArrayList<FormChange>();
        try (Root root = root(Node.leaf("base", Controls.input("Base")), "base")) {
            Draft<char[]> draft = new Draft<>(root, "Draft", 36, 8,
                    List.of(new Draft.Part(Node.leaf("secret", input), "", "", null, null)),
                    new InputForm(), input::copySecret,
                    value -> List.of(new FieldError("secret", "private-123"), new FieldError("unknown", "private-123")),
                    value -> fail("Unexpected apply"));
            draft.observeForm(events::add);
            assertSame(input.secretChanges(), draft.control("secret", SecretChanges.class));
            assertThrows(IllegalStateException.class, () -> draft.control("secret", TextChanges.class));
            input.setSecret("private-123".toCharArray());
            draft.save();
            assertEquals(List.of("secret"), events.getLast().errors());
            assertFalse(events.toString().contains("private"));
            Frame frame = paint(root, 48, 14);
            for (int row = 0; row < 14; row++) {
                assertFalse(frame.row(row).contains("private"));
            }
            draft.cancel();
        }
    }

    @Test void observersDoNotChangeDispositionOrCreateEndpointEvents() {
        for (boolean observe : List.of(false, true)) {
            Controls.Choice combo = Controls.combo("Pick", List.of("A", "B"), false);
            ArrayList<ChoiceChange> events = new ArrayList<ChoiceChange>();
            if (observe) {
                combo.observeSelection(events::add);
            }
            try (Root root = root(Node.leaf("pick", combo), "pick")) {
                paint(root, 32, 4);
                root.handle(new Input(Key.DOWN));
                root.handle(new Input(Key.DOWN));
                root.handle(new Input(Key.ENTER));
                assertEquals("B", combo.value());
                assertFalse(combo.opened());
                root.click(31, 0);
                paint(root, 32, 4);
                root.handle(new Input(Key.ESCAPE));
                assertEquals("B", combo.value());
                assertEquals("pick", root.focused());
                assertEquals(observe ? 7 : 0, events.size());
                assertTrue(events.stream().noneMatch(e -> e.kind() == ChoiceKind.PREVIEW_CANCELLED));
                root.handle(new Input(Key.UP));
                root.visible("pick", false);
                paint(root, 32, 4);
                assertFalse(combo.opened());
            }
        }
    }

    @Test void modernGlyphsRespectCompactAllocationsAndProfileChanges() {
        Toggle toggle = new Toggle("Updates", true);
        TriStateCheck mixed = new TriStateCheck("Selection", TriStateChanges.State.MIXED);
        Controls.NumberField slider = Controls.slider("Value", Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        slider.sliderHandle(GlyphSet.Role.SLIDER_DIAMOND);
        DatePicker picker = new DatePicker(LocalDate.of(2024, 2, 1));
        picker.today(picker.value());
        picker.locale(java.util.Locale.ENGLISH);
        picker.marked(Set.of(picker.value()));
        try (Root root = root(Node.rows("tree", Node.leaf("toggle", toggle).size(1, 1, 0),
                Node.leaf("mixed", mixed).size(1, 1, 0), Node.leaf("slider", slider).size(1, 1, 0),
                Node.leaf("date", picker)), "toggle")) {
            Frame frame = paint(root, 36, 11);
            assertTrue(frame.row(0).contains("ON ●"));
            assertTrue(frame.row(1).contains("⊟"));
            assertTrue(frame.row(2).contains("◆"));
            assertTrue(frame.row(3).contains("‹"));
            assertTrue(frame.row(5).contains("+ 1"));
            assertTrue(paint(root, 3, 11).row(0).contains("──●"));
            assertEquals("1", paint(root, 1, 11).row(0));
            root.glyphs(GlyphSet.ASCII);
            frame = paint(root, 36, 11);
            assertTrue(frame.row(0).contains("ON *"));
            assertTrue(frame.row(2).contains("#"));
            root.glyphs(GlyphSet.LEGACY);
            assertTrue(paint(root, 36, 11).row(0).contains("[ ON "));
        }
    }

    @Test void boundedBranchingAndFanoutKeepAllCommittedChanges() {
        Controls.Field field = Controls.input("Name");
        AtomicInteger received = new AtomicInteger();
        AtomicInteger admitted = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        TextChanges text = field.textChanges();
        for (int i = 0; i < 300; i++) {
            text.observeText(e -> received.incrementAndGet());
        }
        text.observeText(e -> {
            for (int n = 0; n < 2; n++) {
                try {
                    field.value(Integer.toString(admitted.get() + 1));
                    admitted.incrementAndGet();
                } catch (IllegalStateException limit) {
                    rejected.incrementAndGet();
                }
            }
        });
        field.value("Start");
        assertEquals(128, admitted.get());
        assertEquals("128", field.value());
        assertTrue(rejected.get() > 0);
        assertEquals(129 * 300, received.get());
    }
}
