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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentFiles;
import org.egothor.savrita.ui.FilePicker;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DocumentPresentationTest {
    private static final Rect BOX = new Rect(0, 0, 100, 25);
    private static final Screen.Profile PROFILE = new Screen.Profile(100, 25, false, Palette.RGB);

    private static Frame paint(Root root) {
        Frame frame = new Frame(PROFILE);
        root.update(BOX, PROFILE.palette());
        root.paint(frame, BOX);
        return frame;
    }

    private static void key(Root root, Key key) {
        root.handle(new Screen.Input(key));
    }

    @Test
    void explicitPreviewPreservesEditorAndHelpUsesCurrentFocus() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            Documents documents = new Documents(root, data, directory);
            documents.open();
            documents.editor.insert("# Reports\n**Daily** summary\n");
            String source = documents.editor.text();
            DocumentEditor.State state = documents.editor.state();
            paint(root);
            root.handle(FunctionKey.F8.input());
            assertTrue(root.activeScope().modal());
            assertEquals("markdownPreview", root.focused());
            String preview = paint(root).row(5);
            assertTrue(preview.contains("Daily summary"), preview);
            key(root, Key.ESCAPE);
            assertEquals(source, documents.editor.text());
            assertEquals(state, documents.editor.state());
            assertEquals("documentEditor", root.focused());
            paint(root);
            root.handle(FunctionKey.F1.input());
            assertFalse(root.activeScope().modal());
            assertEquals("documentHelp", root.focused());
            assertTrue(paint(root).row(5).contains("Editing reports"));
            key(root, Key.ESCAPE);
            root.focus("documentLog");
            paint(root);
            root.handle(FunctionKey.F1.input());
            assertTrue(paint(root).row(5).contains("Reading the report log"));
            key(root, Key.ESCAPE);
            assertEquals("documentLog", root.focused());
        } finally {
            Documents.clean(directory);
        }
    }

    @Test
    void oversizedPreviewShowsDiagnosticWithoutEditingSource() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            Documents documents = new Documents(root, data, directory);
            documents.open();
            String source = "# Report\n".repeat(50_001);
            assertTrue(documents.editor.load(source.getBytes(StandardCharsets.UTF_8)));
            paint(root);
            root.handle(FunctionKey.F8.input());
            assertTrue(root.activeScope().modal());
            assertNotEquals("markdownPreview", root.focused());
            key(root, Key.ESCAPE);
            assertEquals(source, documents.editor.text());
            assertFalse(documents.editor.dirty());
            assertEquals("documentEditor", root.focused());
        } finally {
            Documents.clean(directory);
        }
    }

    @Test
    void dirtyTitleAndKeyboardDialogTrackCommittedDocumentState() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            Documents documents = new Documents(root, data, directory);
            documents.open();
            assertFalse(paint(root).row(2).contains("Documents *"));
            documents.editor.insert("change");
            assertTrue(paint(root).row(2).contains("Documents *"));
            assertTrue(documents.editor.undo());
            assertFalse(paint(root).row(2).contains("Documents *"));
            root.openMenu("documentMenu");
            key(root, Key.END);
            key(root, Key.ENTER);
            assertTrue(root.activeScope().modal());
            paint(root);
            root.focus("tabs");
            root.handle(new Screen.Input(Key.TEXT, "L5 C12 R24"));
            root.focus("ruler");
            root.handle(new Screen.Input(Key.TEXT, " "));
            root.focus("actions");
            key(root, Key.ENTER);
            assertFalse(root.activeScope().modal());
            assertTrue(documents.editor.presentation().ruler());
            assertEquals(3, documents.editor.presentation().stops().size());
            assertFalse(documents.editor.dirty());
            assertFalse(documents.log.presentation().ruler());
            root.openMenu("documentMenu");
            key(root, Key.END);
            key(root, Key.ENTER);
            key(root, Key.ESCAPE);
            assertTrue(documents.editor.presentation().ruler());
        } finally {
            Documents.clean(directory);
        }
    }

    private static void settle(Resources data, Root root, BooleanSupplier done) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!done.getAsBoolean()) {
            data.advance();
            root.update(BOX, PROFILE.palette());
            assertTrue(System.nanoTime() < end);
            Thread.yield();
        }
    }

    @Test
    void saveUpdatesTitleForSnapshotAndLaterEdits() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            Documents documents = new Documents(root, data, directory);
            documents.open();
            paint(root);
            documents.editor.insert("change");
            documents.files.save();
            settle(data, root, () -> documents.files.state().listing() == FilePicker.Status.READY);
            root.focus("name");
            root.handle(new Screen.Input(Key.TEXT, "saved.txt"));
            key(root, Key.ENTER);
            settle(data, root, () -> documents.files.state().phase() == DocumentFiles.Phase.WRITING);
            assertTrue(paint(root).row(2).contains("Documents * - Saving"));
            documents.editor.insert("later");
            settle(data, root, () -> documents.files.state().phase() == DocumentFiles.Phase.COMMITTED);
            assertTrue(paint(root).row(2).contains("Documents *"));
            assertTrue(documents.editor.undo());
            assertFalse(paint(root).row(2).contains("Documents *"));
            documents.editor.insert("again");
            documents.files.save();
            settle(data, root, () -> documents.files.state().phase() == DocumentFiles.Phase.COMMITTED);
            assertFalse(paint(root).row(2).contains("Documents *"));
        } finally {
            Documents.clean(directory);
        }
    }

    @Test
    void keyboardReflowUsesFocusedEditorAndOneUndoTransaction() throws Exception {
        Path directory = Documents.fixture();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            Documents documents = new Documents(root, data, directory);
            documents.open();
            paint(root);
            assertTrue(documents.editor.load("one two three".getBytes(StandardCharsets.UTF_8)));
            documents.editor.margin(7);
            root.openMenu("documentMenu");
            key(root, Key.END);
            for (int i = 0; i < 11; i++) {
                key(root, Key.UP);
            }
            key(root, Key.ENTER);
            assertEquals("one two\nthree", documents.editor.text());
            assertEquals(1, documents.editor.state().undo());
            assertTrue(documents.editor.undo());
            assertFalse(documents.editor.dirty());
        } finally {
            Documents.clean(directory);
        }
    }
}
