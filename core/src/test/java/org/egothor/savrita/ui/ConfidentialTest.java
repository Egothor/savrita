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

package org.egothor.savrita.ui;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfidentialTest {
    private static Root root(Node tree, String id) {
        Root root = new Root(tree, id, 1, 1, Theme.modernDark());
        root.glyphs(GlyphSet.MODERN);
        return root;
    }

    private static Frame paint(Root root) {
        Screen.Profile profile = new Screen.Profile(56, 16, false, Palette.RGB);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, 56, 16));
        return frame;
    }

    private static Object member(Object instance, String name) throws ReflectiveOperationException {
        Class<?> type = instance instanceof Controls.Field ? Controls.Field.class : instance.getClass();
        MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(type, MethodHandles.lookup());
        VarHandle field = lookup.findVarHandle(type, name, type.getDeclaredField(name).getType());
        return field.get(instance);
    }

    private static void erased(char[] array) {
        assertArrayEquals(new char[array.length], array);
    }

    @Test
    void confidentialCapacityPreservesStorageAndRedactedRejections() {
        Controls.Field field = Controls.password("Key");
        ArrayList<Observation.SecretChange> changes = new ArrayList<>();
        ArrayList<Observation.Validation> warnings = new ArrayList<>();
        field.secretChanges().observeSecret(changes::add);
        field.observeValidation(warnings::add);
        field.maxLength(16);
        char[] input = "12345678901234🙂".toCharArray();
        try (Root root = root(Node.leaf("key", field), "key")) {
            field.setSecret(input);
            assertThrows(IllegalArgumentException.class, () -> field.maxLength(15));
            assertThrows(IllegalArgumentException.class, () -> field.setSecret(new char[17]));
            root.inputSecret(new char[]{'x'});
            assertEquals(1, changes.size());
            assertTrue(warnings.getLast().rejected());
            char[] copy = field.copySecret();
            try {
                assertArrayEquals(input, copy);
            } finally {
                Arrays.fill(copy, '\0');
            }
            root.handle(new Input(Key.BACKSPACE));
            root.inputSecret(new char[]{'x', 'y', 'z'});
            assertEquals(2, changes.size());
            assertTrue(warnings.getLast().rejected());
            root.inputSecret(new char[]{'e', '\u0301'});
            assertEquals(3, changes.size());
            root.handle(new Input(Key.BACKSPACE));
            assertEquals(4, changes.size());
            assertTrue(paint(root).row(0).contains("•".repeat(14)));
        } finally {
            Arrays.fill(input, '\0');
        }
    }

    @Test
    void boundedStorageErasesRemovedUnitsAndNeverExposesTheEditor() throws ReflectiveOperationException {
        Controls.Field field = Controls.password("Key");
        Object editor = member(field, "editor");
        char[] storage = (char[]) member(editor, "secret");
        char[] input = {'a', '\u0301', '中', '\ud83d', '\ude03'};
        ArrayList<Observation.SecretChange> changes = new ArrayList<>();
        field.secretChanges().observeSecret(changes::add);
        assertThrows(IllegalStateException.class, field::value);
        assertThrows(IllegalStateException.class, () -> field.value("x"));
        assertThrows(IllegalArgumentException.class, () -> field.handle(new Input(Key.TEXT, "x")));
        assertThrows(IllegalStateException.class, () -> Controls.input("Ordinary").copySecret());
        try (Root root = root(Node.leaf("key", field), "key")) {
            field.setSecret(input);
            field.setSecret(input);
            assertEquals(1, changes.size());
            Arrays.fill(input, '\0');
            char[] copy = field.copySecret();
            assertNotSame(copy, storage);
            assertEquals(5, copy.length);
            Arrays.fill(copy, '\0');
            assertEquals("", member(editor, "value"));
            Frame frame = paint(root);
            assertFalse(frame.row(0).contains("中"));
            root.handle(new Input(Key.LEFT));
            root.handle(new Input(Key.BACKSPACE));
            assertArrayEquals(new char[]{'a', '\u0301', '\ud83d', '\ude03'}, field.copySecret());
            assertEquals(0, storage[4]);
            root.handle(new Input(Key.HOME));
            root.handle(new Input(Key.DELETE));
            assertArrayEquals(new char[]{'\ud83d', '\ude03'}, field.copySecret());
            assertEquals(0, storage[2]);
            root.inputSecret(new char[127]);
            assertEquals(2, field.copySecret().length);
            assertThrows(IllegalArgumentException.class, () -> field.setSecret(new char[129]));
            assertThrows(IllegalArgumentException.class, () -> field.setSecret(new char[]{'\n'}));
            field.setSecret(new char[]{'z'});
            assertEquals(0, storage[1]);
            field.clearSecret();
            erased(storage);
            field.setSecret(new char[]{'x'});
        }
        erased(storage);
        assertEquals(0, field.copySecret().length);
    }

    @Test
    void validationUsesEphemeralCopiesAndExactCleanBaselines() throws ReflectiveOperationException {
        Controls.Field field = Controls.password("Key");
        field.setSecret(new char[]{'a', 'b'});
        ArrayList<char[]> borrowed = new ArrayList<>();
        ArrayList<Observation.FormChange> changes = new ArrayList<>();
        try (Root root = root(Node.leaf("key", field), "key");
             InputForm form = new InputForm().secretField("key", field, units -> {
                 borrowed.add(units);
                 return units.length == 2;
             })) {
            form.observeForm(changes::add);
            assertThrows(IllegalArgumentException.class, () -> new InputForm().field("key", field, v -> null));
            field.setSecret(new char[]{'b', 'a'});
            assertTrue(form.dirty());
            field.setSecret(new char[]{'a', 'b'});
            assertFalse(form.dirty());
            assertEquals(2, changes.size());
            assertTrue(form.validate(root));
            erased(borrowed.getFirst());
            List<?> fields = (List<?>) member(form, "fields");
            char[] old = (char[]) member(fields.getFirst(), "baseline");
            field.setSecret(new char[]{'c'});
            form.markClean();
            erased(old);
            assertFalse(form.validate(root));
            assertEquals(List.of("key"), changes.getLast().errors());
            erased(borrowed.getLast());
            char[] next = (char[]) member(fields.getFirst(), "baseline");
            root.close();
            erased(next);
        }
    }

    @Test
    void dependentDisableRestoresLastValidValueAndDestroysItsSnapshots() throws ReflectiveOperationException {
        AtomicBoolean enabled = new AtomicBoolean(true);
        Controls.Field field = Controls.password("Key");
        InputForm rules = new InputForm().field("key", field, InputForm.optional(InputForm.template("AA")));
        try (Root root = root(Node.leaf("base", Controls.input("Base")), "base")) {
            Draft<String> draft = new Draft<>(root, "Entry", 40, 8,
                    List.of(new Draft.Part(Node.leaf("key", field), "", "", enabled::get, null)),
                    rules, () -> "record", value -> List.of(), value -> fail());
            field.setSecret(new char[]{'A', 'B'});
            paint(root);
            field.setSecret(new char[]{'1'});
            enabled.set(false);
            paint(root);
            assertArrayEquals(new char[]{'A', 'B'}, field.copySecret());
            List<?> fields = (List<?>) member(rules, "fields");
            char[] accepted = (char[]) member(fields.getFirst(), "accepted");
            char[] inspected = (char[]) member(fields.getFirst(), "inspected");
            char[] initial = (char[]) ((Map<?, ?>) member(draft, "initial")).get(field);
            draft.cancel();
            erased(accepted);
            erased(inspected);
            erased(initial);
            assertEquals(0, field.copySecret().length);
        }
    }

    @Test
    void throwingCaptureListenerCannotPreventSecretDisposal() {
        Controls.Field field = Controls.password("Key");
        field.setSecret(new char[]{'x'});
        Button button = new Button(new Command("save", "Save", () -> true, () -> {}));
        button.addListener(event -> {
            if (event.kind() == Button.Kind.RELEASED_WITHOUT_ACTION) {
                throw new IllegalStateException("Capture cancelled");
            }
        });
        Node content = Node.rows("form", Node.leaf("key", field).size(2, 2, 0), Node.leaf("save", button));
        try (Root root = root(content, "key")) {
            Frame frame = paint(root);
            int x = frame.row(2).indexOf("Save");
            assertTrue(x >= 0);
            root.handle(new Input(Key.CLICK, x, 2));
            assertThrows(IllegalStateException.class, root::close);
            assertEquals(0, field.copySecret().length);
        }
    }

    @Test
    void candidateIsErasedOnRejectionCancellationFailureAndTeardownButTransferredOnSuccess() {
        for (String action : List.of("reject", "cancel", "validate", "apply", "close", "success")) {
            Controls.Field field = Controls.password("Key");
            ArrayList<char[]> candidates = new ArrayList<>();
            try (Root root = root(Node.leaf("base", Controls.input("Base")), "base")) {
                Draft<char[]> draft = new Draft<>(root, "Entry", 40, 8,
                        List.of(new Draft.Part(Node.leaf("key", field), "", "", null, null)),
                        new InputForm(), field::copySecret, value -> {
                            candidates.add(value);
                            if (action.equals("validate")) {
                                throw new IllegalStateException("private");
                            }
                            return action.equals("reject") ? List.of(new FieldError("key", "invalid")) : List.of();
                        }, value -> {
                            if (action.equals("apply")) {
                                throw new IllegalStateException("private");
                            }
                        });
                field.setSecret(new char[]{'x', 'y'});
                paint(root);
                if (action.equals("validate")) {
                    IllegalStateException failure = assertThrows(IllegalStateException.class, draft::save);
                    assertNull(failure.getCause());
                    assertFalse(failure.toString().contains("private"));
                } else {
                    draft.save();
                    paint(root);
                    switch (action) {
                        case "cancel" -> root.dismiss();
                        case "apply" -> assertThrows(IllegalStateException.class, () -> root.handle(new Input(Key.ENTER)));
                        case "success" -> root.handle(new Input(Key.ENTER));
                        default -> {}
                    }
                }
            }
            if (action.equals("success")) {
                assertArrayEquals(new char[]{'x', 'y'}, candidates.getFirst());
                Arrays.fill(candidates.getFirst(), '\0');
            }
            erased(candidates.getFirst());
        }
    }
}
