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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.SystemHandler;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.DocumentFiles.Mode;
import org.egothor.savrita.ui.DocumentFiles.Phase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DocumentFilesTest {
    private static final Rect BOX = new Rect(0, 0, 80, 24);
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    @TempDir Path temp;

    private final DocumentEditor editor = new DocumentEditor();
    private final Application app = FileSessionApplication.create(new FileSession());
    private final Root root = app.root();
    private final Resources resources = new Resources("fixture");
    private DocumentFiles files;

    @SavritaApplication(mode = SavritaApplication.Mode.CANVAS, content = "content", focus = "editor")
    final class FileSession {
        Node content() {
            return Node.leaf("editor", editor);
        }

        @SystemHandler("exit")
        void exit(Application.ExitRequest request) {
            files.exit(request);
        }
    }

    private void start(LocalDocumentStore store) {
        files = new DocumentFiles(root, resources, editor, temp, ".txt", store);
        root.updateProfile(PROFILE);
        render();
    }

    private Frame render() {
        if (resources.advance()) {
            root.invalidate();
        }
        root.update(BOX, Palette.RGB);
        Frame frame = new Frame(PROFILE);
        root.paint(frame, BOX);
        return frame;
    }

    private boolean visible(String message) {
        Frame frame = render();
        for (int row = 0; row < BOX.height(); row++) {
            if (frame.row(row).contains(message)) {
                return true;
            }
        }
        return false;
    }

    private void await(BooleanSupplier done) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!done.getAsBoolean()) {
            render();
            assertTrue(System.nanoTime() < deadline, () -> "Timed out: " + files.state());
            Thread.yield();
        }
    }

    private void phase(Phase expected) {
        await(() -> files.state().phase() == expected);
        render();
        assertEquals(expected, files.state().phase());
    }

    private void key(Key key) {
        root.handle(new Input(key));
    }

    private void name(String value) {
        await(() -> files.state().listing() == FilePicker.Status.READY
                || files.state().listing() == FilePicker.Status.EMPTY);
        root.focus("name");
        root.handle(new Input(Key.TEXT, value));
        key(Key.ENTER);
    }

    private void noStage() throws IOException {
        try (Stream<Path> stream = Files.list(temp)) {
            assertFalse(stream.anyMatch(file -> file.getFileName().toString().startsWith(".savrita-")));
        }
    }

    @Test void selectionIsIndependentAndRoundTripPreservesEncodingAndLaterEdits() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            editor.highlight(SyntaxHighlighter.javaLines());
            Path source = temp.resolve("sample.txt");
            byte[] data = "\ufeffe\u0301\t界  \r\n\r\n".getBytes(StandardCharsets.UTF_8);
            Files.write(source, data);
            ArrayList<DocumentFiles.Change> events = new ArrayList<>();
            AtomicReference<Optional<DocumentFiles.Target>> chosen = new AtomicReference<>();
            files.observe(events::add);
            assertTrue(events.isEmpty());
            files.choose(Mode.OPEN, chosen::set);
            name("sample.txt");
            phase(Phase.SELECTED);
            assertEquals("", editor.text());
            assertEquals(source, chosen.get().orElseThrow().path());
            files.open(chosen.get().orElseThrow());
            phase(Phase.COMMITTED);
            assertArrayEquals(data, editor.snapshot());
            assertEquals(Optional.of(source), files.path());
            assertThrows(IllegalArgumentException.class, () -> files.open(chosen.get().orElseThrow()));
            assertTrue(editor.insert("first"));
            byte[] captured = editor.snapshot();
            DocumentFiles.State before = files.state();
            editor.highlight(null);
            editor.highlight(SyntaxHighlighter.javaLines());
            root.theme(Theme.modernLight());
            render();
            assertEquals(before, files.state());
            assertArrayEquals(data, Files.readAllBytes(source));
            assertArrayEquals(captured, editor.snapshot());
            files.save();
            assertTrue(editor.insert("later"));
            phase(Phase.COMMITTED);
            assertArrayEquals(captured, Files.readAllBytes(source));
            assertTrue(editor.dirty());
            assertTrue(editor.undo());
            assertFalse(editor.dirty());
            assertEquals("editor", root.focused());
            assertTrue(events.stream().anyMatch(e -> e.before().phase() == Phase.WRITING
                    && e.after().phase() == Phase.COMMITTED && e.after().bound()
                    && e.cause() == Observation.Cause.BINDING));
            assertTrue(events.stream().noneMatch(e -> e.toString().contains("sample.txt")));
            assertTrue(events.stream().anyMatch(e -> e.after().validName() && e.after().nameRevision() == 1
                    && e.after().listing() == FilePicker.Status.READY));
            noStage();
        }
    }

    @Test void parentRowAndInvalidNameRetainTheChooserAndFocus() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Files.createDirectory(temp.resolve("child"));
            Files.writeString(temp.resolve("other.bin"), "ignored");
            files.open();
            await(() -> visible("child"));
            assertFalse(visible("other.bin"));
            root.focus("files");
            key(Key.ENTER);
            await(() -> visible("Backspace up") && files.state().listing() == FilePicker.Status.EMPTY);
            key(Key.ENTER);
            await(() -> visible("child") && !visible("Backspace up"));
            name("../bad.txt");
            phase(Phase.FAILED);
            assertTrue(visible("../bad.txt"));
            key(Key.ESCAPE);
            phase(Phase.CANCELLED);
            assertEquals("editor", root.focused());
            assertTrue(files.path().isEmpty());
        }
    }

    @Test void deniedOverwriteAndStaleSelectionsNeverTouchTheDocument() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Path file = Files.writeString(temp.resolve("a.txt"), "old");
            assertTrue(editor.insert("dirty"));
            files.saveAs();
            name("a.txt");
            phase(Phase.OVERWRITE);
            key(Key.ESCAPE);
            phase(Phase.DECLINED);
            assertTrue(visible("a.txt"));
            key(Key.ENTER);
            phase(Phase.OVERWRITE);
            Files.writeString(file, "external change");
            key(Key.ENTER);
            phase(Phase.CONFLICT);
            assertEquals("external change", Files.readString(file));
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            noStage();
        }
    }

    @Test void publicationRaceCannotClobberANewFile() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void publish(Path stage, Path target, boolean replace) throws IOException {
                    Files.writeString(target, "racing creator");
                    super.publish(stage, target, replace);
                }
            });
            assertTrue(editor.insert("new"));
            files.save();
            name("a.txt");
            phase(Phase.CONFLICT);
            assertEquals("racing creator", Files.readString(temp.resolve("a.txt")));
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            noStage();
        }
    }

    @Test void failureBeforePublicationAndUnsupportedAtomicMoveKeepTheOriginal() throws IOException {
        try (resources; app) {
            AtomicInteger attempts = new AtomicInteger();
            start(new LocalDocumentStore(temp) {
                @Override void beforePublish(Path stage, Path target) throws IOException {
                    if (attempts.getAndIncrement() == 0) {
                        throw new IOException("injected");
                    }
                }

                @Override void publish(Path stage, Path target, boolean replace) throws IOException {
                    throw new AtomicMoveNotSupportedException("stage", "target", "injected");
                }
            });
            Path file = Files.writeString(temp.resolve("a.txt"), "old");
            assertTrue(editor.insert("dirty"));
            for (int i = 0; i < 2; i++) {
                files.saveAs();
                name("a.txt");
                phase(Phase.OVERWRITE);
                key(Key.ENTER);
                phase(Phase.FAILED);
                assertEquals("old", Files.readString(file));
                assertTrue(editor.dirty());
                assertTrue(files.path().isEmpty());
                noStage();
            }
        }
    }

    @Test void ambiguousPublicationRequiresExplicitReconciliation() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void afterPublish(Path target) throws IOException {
                    throw new IOException("acknowledgment lost");
                }
            });
            assertTrue(editor.insert("new"));
            files.save();
            name("a.txt");
            phase(Phase.UNKNOWN);
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            assertThrows(IllegalStateException.class, files::save);
            assertEquals("new", Files.readString(temp.resolve("a.txt")));
            await(() -> resources.metrics().active() == 0);
            files.reconcile(true);
            phase(Phase.COMMITTED);
            assertFalse(editor.dirty());
            assertEquals(Optional.of(temp.resolve("a.txt")), files.path());
            noStage();
        }
    }

    @Test void cancellationBeforeCommitAndScopeExpiryPreserveTheBuffer() throws IOException {
        CountDownLatch staged = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void beforePublish(Path stage, Path target) throws IOException {
                    staged.countDown();
                    try {
                        if (!release.await(5, TimeUnit.SECONDS)) {
                            throw new IOException("timed out");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException(interrupted);
                    }
                }
            });
            assertTrue(editor.insert("new"));
            files.saveAs();
            name("a.txt");
            await(() -> staged.getCount() == 0);
            files.cancel();
            phase(Phase.CANCELLING);
            release.countDown();
            phase(Phase.CANCELLED);
            assertFalse(Files.exists(temp.resolve("a.txt")));
            noStage();
            files.open();
            phase(Phase.DECIDE);
            resources.scope("other");
            phase(Phase.CLOSED);
            assertTrue(editor.dirty());
            assertThrows(IllegalStateException.class, files::path);
            assertFalse(root.activeScope().modal());
        } finally {
            release.countDown();
        }
    }

    @Test void generatedExitKeepsDirtyDocumentAfterFailedOrUnknownPublication() throws IOException {
        try (resources; app) {
            AtomicInteger attempts = new AtomicInteger();
            start(new LocalDocumentStore(temp) {
                @Override void beforePublish(Path stage, Path target) throws IOException {
                    if (attempts.getAndIncrement() == 0) {
                        throw new IOException("injected");
                    }
                }

                @Override void afterPublish(Path target) throws IOException {
                    throw new IOException("acknowledgment lost");
                }
            });
            assertTrue(editor.insert("pending"));
            for (Phase expected : List.of(Phase.FAILED, Phase.UNKNOWN)) {
                app.exit();
                phase(Phase.DECIDE);
                key(Key.ENTER);
                phase(Phase.PICK);
                name("pending.txt");
                phase(expected);
                assertFalse(root.exitRequested());
                assertTrue(editor.dirty());
            }
            await(() -> resources.metrics().active() == 0);
            files.reconcile(true);
            phase(Phase.COMMITTED);
            assertFalse(root.exitRequested());
            assertFalse(editor.dirty());
            app.exit();
            assertTrue(root.exitRequested());
        }
    }

    @Test void dirtyExitWaitsForSaveAndAbortsWhenNewerEditsAppear() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            assertTrue(editor.insert("first"));
            app.exit();
            phase(Phase.DECIDE);
            key(Key.ESCAPE);
            phase(Phase.CANCELLED);
            assertFalse(root.exitRequested());
            app.exit();
            phase(Phase.DECIDE);
            key(Key.ENTER);
            phase(Phase.PICK);
            name("a.txt");
            await(() -> files.state().phase() == Phase.WRITING);
            assertTrue(editor.insert("later"));
            phase(Phase.COMMITTED);
            assertFalse(root.exitRequested());
            assertTrue(editor.dirty());
            app.exit();
            phase(Phase.DECIDE);
            key(Key.ENTER);
            phase(Phase.COMMITTED);
            assertTrue(root.exitRequested());
            assertEquals(editor.text(), Files.readString(temp.resolve("a.txt")));
        }
    }

    @Test void linksAndInvalidEncodingCannotBecomeEditableDocuments() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Path file = Files.write(temp.resolve("bad.txt"), new byte[]{(byte) 0xff});
            Files.createSymbolicLink(temp.resolve("linked.txt"), file);
            files.open();
            name("linked.txt");
            phase(Phase.FAILED);
            assertTrue(visible("linked.txt"));
            key(Key.ESCAPE);
            files.open();
            name("bad.txt");
            phase(Phase.FAILED);
            assertTrue(files.path().isEmpty());
            assertEquals("", editor.text());
            assertThrows(IOException.class, () -> new LocalDocumentStore(temp).inspect(temp.resolve("../escape.txt"), true));
        }
    }

    @Test void provisionalSelectionSurvivesRelocationOfTheSameCapture() throws Exception {
        try (resources; app) {
            Path selected = selectDuringRelocation(false);
            assertEquals(Phase.COMMITTED, files.state().phase(), () -> files.state().toString());
            assertEquals(Optional.of(selected), files.path());
            assertEquals(Files.readString(selected), editor.text());
        }
    }

    @Test void relocationCannotAuthorizeAChangedFile() throws Exception {
        try (resources; app) {
            selectDuringRelocation(true);
            assertEquals(Phase.CONFLICT, files.state().phase());
            assertTrue(files.path().isEmpty());
            assertEquals("", editor.text());
        }
    }

    private Path selectDuringRelocation(boolean changeFile) throws Exception {
        CountDownLatch finishListing = new CountDownLatch(1);
        CountDownLatch finishCheck = new CountDownLatch(1);
        AtomicReference<Thread> worker = new AtomicReference<>();
        AtomicReference<Path> first = new AtomicReference<>();
        try {
            start(new LocalDocumentStore(temp) {
                @Override Selection listed(Path path, BasicFileAttributes attributes) throws IOException {
                    if (!first.compareAndSet(null, path)) {
                        worker.set(Thread.currentThread());
                        waitFor(finishListing);
                    }
                    return super.listed(path, attributes);
                }

                @Override Selection inspect(Path path, boolean writing) throws IOException {
                    waitFor(finishCheck);
                    return super.inspect(path, writing);
                }

                private void waitFor(CountDownLatch gate) throws IOException {
                    try {
                        if (!gate.await(5, TimeUnit.SECONDS)) {
                            throw new IOException("Worker gate timed out");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException(interrupted);
                    }
                }
            });
            Path child = Files.createDirectory(temp.resolve("child"));
            Files.writeString(child.resolve("alpha.txt"), "alpha");
            Files.writeString(child.resolve("beta.txt"), "beta");
            files.open();
            await(() -> visible("child"));
            root.handle(new Input(Key.CLICK, 6, 4));
            root.handle(new Input(Key.RELEASE, 6, 4));
            await(() -> worker.get() != null && files.state().listing() == FilePicker.Status.PARTIAL);
            assertTrue(visible(first.get().getFileName().toString()));
            long initial = files.state().listingGeneration();

            // Finish the worker's original page before changing the highlight, but leave
            // the owner's provisional snapshot visible until after Enter.
            finishListing.countDown();
            worker.get().join(5000);
            assertFalse(worker.get().isAlive());
            root.focus("files");
            key(Key.HOME);
            key(Key.DOWN);
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            await(() -> files.state().listing() == FilePicker.Status.READY
                    && files.state().listingGeneration() > initial);
            assertEquals(Phase.CHECK, files.state().phase());
            if (changeFile) {
                Files.writeString(first.get(), "Changed during validation");
            }
            finishCheck.countDown();
            await(() -> files.state().phase() == Phase.COMMITTED || files.state().phase() == Phase.CONFLICT);
            return first.get();
        } finally {
            finishListing.countDown();
            finishCheck.countDown();
        }
    }

    @Test void selectedFileAndFolderUseTheSamePickerByPointerAndKeyboard() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Path sub = Files.createDirectory(temp.resolve("child"));
            Files.writeString(sub.resolve("file.txt"), "selected");
            files.open();
            await(() -> visible("child"));
            assertFalse(visible(temp.toString()));
            root.handle(new Input(Key.CLICK, 6, 4));
            root.handle(new Input(Key.RELEASE, 6, 4));
            await(() -> visible("Documents/child") && visible("file.txt"));
            root.focus("files");
            key(Key.DOWN);
            key(Key.ENTER);
            phase(Phase.COMMITTED);
            assertEquals("selected", editor.text());
            assertEquals(Optional.of(sub.resolve("file.txt")), files.path());
        }
    }

    @Test void guardedWindowDismissalRetainsChangesUntilDiscardIsExplicit() {
        try (resources; app) {
            DocumentEditor view = new DocumentEditor();
            Root.Window window = root.open(Node.leaf("floating", view), "floating", new Rect(2, 2, 50, 12), false);
            files = new DocumentFiles(root, resources, view, temp);
            window.onDismiss(() -> files.closeDocument(window::close));
            render();
            assertTrue(view.insert("unsaved"));
            key(Key.ESCAPE);
            phase(Phase.DECIDE);
            key(Key.ESCAPE);
            phase(Phase.CANCELLED);
            assertTrue(window.open());
            assertTrue(view.dirty());
            key(Key.ESCAPE);
            phase(Phase.DECIDE);
            key(Key.RIGHT);
            key(Key.ENTER);
            assertFalse(window.open());
            assertEquals(Phase.CLOSED, files.state().phase());
            assertEquals("editor", root.focused());
        }
    }

    @Test void newAndCancelledOpenKeepUnsavedContentUntilAdoption() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            assertTrue(editor.insert("unsaved"));
            files.open();
            phase(Phase.DECIDE);
            key(Key.RIGHT);
            key(Key.ENTER);
            phase(Phase.PICK);
            key(Key.ESCAPE);
            phase(Phase.CANCELLED);
            assertEquals("unsaved", editor.text());
            assertTrue(editor.dirty());
            files.newDocument();
            phase(Phase.DECIDE);
            key(Key.RIGHT);
            key(Key.ENTER);
            phase(Phase.COMMITTED);
            assertEquals("", editor.text());
            assertFalse(editor.dirty());
            assertFalse(editor.undo());
            assertTrue(files.path().isEmpty());
        }
    }

    @Test void staleReadAndDetachedObserversCannotReplaceTheBuffer() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Path source = Files.writeString(temp.resolve("read.txt"), "old");
            AtomicReference<Optional<DocumentFiles.Target>> chosen = new AtomicReference<>();
            ArrayList<DocumentFiles.Change> events = new ArrayList<>();
            Observation.Subscription handle = files.observe(events::add);
            files.choose(Mode.OPEN, chosen::set);
            name("read.txt");
            phase(Phase.SELECTED);
            Files.writeString(source, "external change");
            files.open(chosen.get().orElseThrow());
            phase(Phase.CONFLICT);
            assertEquals("", editor.text());
            handle.close();
            int count = events.size();
            files.open();
            name("read.txt");
            phase(Phase.COMMITTED);
            assertEquals("external change", editor.text());
            assertEquals(count, events.size());
            files.close();
            assertThrows(IllegalStateException.class, () -> files.observe(events::add));
            assertEquals(Phase.CLOSED, files.state().phase());
        }
    }

    @Test void newIdentityCannotInheritPendingSaveDestination() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            assertTrue(editor.insert("old"));
            files.saveAs();
            name("old.txt");
            await(() -> files.state().phase() == Phase.WRITING);
            editor.reset();
            assertTrue(editor.insert("new"));
            phase(Phase.STALE);
            assertEquals("old", Files.readString(temp.resolve("old.txt")));
            assertEquals("new", editor.text());
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            noStage();
        }
    }

    @Test void negativeReconciliationLeavesUnsavedContentAndNoBinding() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void publish(Path stage, Path target, boolean replace) throws IOException {
                    throw new IOException("Unknown publication outcome");
                }
            });
            assertTrue(editor.insert("unsaved"));
            files.saveAs();
            name("pending.txt");
            phase(Phase.UNKNOWN);
            await(() -> resources.metrics().active() == 0);
            assertThrows(IllegalStateException.class, () -> files.reconcile(true));
            files.reconcile(false);
            phase(Phase.FAILED);
            assertTrue(editor.dirty());
            assertEquals("unsaved", editor.text());
            assertTrue(files.path().isEmpty());
            assertFalse(Files.exists(temp.resolve("pending.txt")));
            noStage();
        }
    }

    @Test void cleanupFailureIsReportedWithoutDeletingTheOriginal() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void beforePublish(Path stage, Path target) throws IOException {
                    Files.delete(stage);
                    Files.createDirectory(stage);
                    Files.writeString(stage.resolve("fixture"), "retained");
                    throw new IOException("Staging stopped");
                }
            });
            assertTrue(editor.insert("unsaved"));
            files.saveAs();
            name("new.txt");
            phase(Phase.FAILED);
            assertTrue(files.state().cleanupFailed());
            assertFalse(Files.exists(temp.resolve("new.txt")));
            assertEquals("unsaved", editor.text());
            assertTrue(editor.dirty());
        }
    }

    @Test void deadlineAfterPublicationRequiresAnExplicitDecision() throws IOException {
        CountDownLatch release = new CountDownLatch(1);
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                private Path stage;

                @Override void beforePublish(Path temporary, Path target) {
                    stage = temporary;
                }

                @Override void afterPublish(Path target) throws IOException {
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IOException("late publication");
                        }
                        Files.delete(stage);
                        Files.createDirectory(stage);
                        Files.writeString(stage.resolve("fixture"), "retained");
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException(interrupted);
                    }
                }
            });
            ArrayList<DocumentFiles.Change> changes = new ArrayList<>();
            files.observe(changes::add);
            assertTrue(editor.insert("saved"));
            files.saveAs();
            name("late.txt");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (files.state().phase() != Phase.UNKNOWN) {
                render();
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            assertEquals("saved", Files.readString(temp.resolve("late.txt")));
            assertFalse(files.state().cleanupFailed());
            release.countDown();
            await(() -> resources.metrics().active() == 0);
            files.update();
            assertTrue(files.state().cleanupFailed());
            assertEquals(1, changes.stream().filter(e -> e.before().phase() == Phase.UNKNOWN
                    && e.after().phase() == Phase.UNKNOWN && !e.before().cleanupFailed()
                    && e.after().cleanupFailed()).count());
            files.update();
            assertEquals(1, changes.stream().filter(e -> e.before().phase() == Phase.UNKNOWN
                    && e.after().phase() == Phase.UNKNOWN).count());
            files.reconcile(true);
            phase(Phase.COMMITTED);
            assertFalse(editor.dirty());
        } finally {
            release.countDown();
        }
    }

    @Test void pendingSelectionCanBeSupersededOrCancelledWithoutAStaleCallback() {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            ArrayList<DocumentFiles.Change> changes = new ArrayList<>();
            files.observe(changes::add);
            assertEquals(Phase.IDLE, files.state().phase());
            files.choose(Mode.SAVE_AS, selected::add);
            name("one.txt");
            assertEquals(Phase.CHECK, files.state().phase());
            root.handle(new Input(Key.TEXT, "x"));
            assertEquals(Phase.PICK, files.state().phase());
            assertFalse(files.state().validName());
            key(Key.BACKSPACE);
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            files.cancel();
            assertEquals(Phase.CANCELLED, files.state().phase());
            await(() -> resources.metrics().active() == 0);
            assertEquals(1, selected.size());
            assertTrue(selected.getFirst().isEmpty());
            assertTrue(changes.stream().anyMatch(e -> e.before().phase() == Phase.CHECK
                    && e.after().phase() == Phase.PICK && e.after().nameRevision() == 2
                    && e.cause() == Observation.Cause.KEYBOARD));
            assertTrue(changes.stream().anyMatch(e -> e.before().phase() == Phase.CHECK
                    && e.after().phase() == Phase.CANCELLED));
            int count = changes.size();
            files.cancel();
            render();
            assertEquals(count, changes.size());
            assertFalse(root.activeScope().modal());
        }
    }

    @Test void overwriteCancellationAndListingConflictKeepTheOriginal() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Path source = Files.writeString(temp.resolve("a.txt"), "old");
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            files.choose(Mode.SAVE_AS, selected::add);
            name("a.txt");
            phase(Phase.OVERWRITE);
            files.cancel();
            assertEquals(Phase.CANCELLED, files.state().phase());
            assertTrue(selected.getFirst().isEmpty());
            assertFalse(root.activeScope().modal());
            files.saveAs();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            Files.writeString(source, "external change");
            name("a.txt");
            phase(Phase.CONFLICT);
            assertTrue(root.activeScope().modal());
            assertTrue(visible("a.txt"));
            assertEquals("external change", Files.readString(source));
            key(Key.ESCAPE);
            phase(Phase.CANCELLED);
        }
    }

    @Test void revisedDecisionAndCancelledReadDoNotAdoptTheOldRequest() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Files.writeString(temp.resolve("read.txt"), "source");
            assertTrue(editor.insert("old"));
            files.newDocument();
            phase(Phase.DECIDE);
            assertTrue(editor.insert("edit"));
            key(Key.RIGHT);
            key(Key.ENTER);
            phase(Phase.CANCELLED);
            assertEquals("oldedit", editor.text());
            files.open();
            phase(Phase.DECIDE);
            key(Key.RIGHT);
            key(Key.ENTER);
            name("read.txt");
            await(() -> files.state().phase() == Phase.READING);
            files.cancel();
            phase(Phase.CANCELLED);
            await(() -> resources.metrics().active() == 0);
            assertEquals("oldedit", editor.text());
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
        }
    }

    @Test void cancellationAfterPublicationStillCommitsTheSnapshot() throws IOException {
        CountDownLatch published = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void afterPublish(Path target) throws IOException {
                    published.countDown();
                    try {
                        if (!release.await(5, TimeUnit.SECONDS)) {
                            throw new IOException("timed out");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException(interrupted);
                    }
                }
            });
            assertTrue(editor.insert("published"));
            files.saveAs();
            name("saved.txt");
            await(() -> published.getCount() == 0);
            files.cancel();
            phase(Phase.CANCELLING);
            release.countDown();
            phase(Phase.COMMITTED);
            assertEquals("published", Files.readString(temp.resolve("saved.txt")));
            assertFalse(editor.dirty());
            assertEquals(Optional.of(temp.resolve("saved.txt")), files.path());
        } finally {
            release.countDown();
        }
    }

    @Test void reconciledFormerDocumentCannotAdoptAStaleSnapshot() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override void afterPublish(Path target) throws IOException {
                    throw new IOException("acknowledgment lost");
                }
            });
            assertTrue(editor.insert("former"));
            files.saveAs();
            name("former.txt");
            phase(Phase.UNKNOWN);
            await(() -> resources.metrics().active() == 0);
            editor.reset();
            assertTrue(editor.insert("current"));
            files.reconcile(true);
            assertEquals(Phase.STALE, files.state().phase());
            assertEquals("current", editor.text());
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            assertEquals("former", Files.readString(temp.resolve("former.txt")));
        }
    }

    @Test void higherModalBlocksCancellationAndClosureWithoutMutatingEitherDialog() {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            assertTrue(editor.insert("dirty"));
            files.newDocument();
            phase(Phase.DECIDE);
            DocumentFiles.State decision = files.state();
            app.ask("Nested?", ignored -> {});
            render();
            assertThrows(IllegalStateException.class, files::cancel);
            assertThrows(IllegalStateException.class, files::close);
            assertEquals(decision, files.state());
            key(Key.ESCAPE);
            files.cancel();
            phase(Phase.CANCELLED);
            assertTrue(editor.dirty());
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            files.choose(Mode.OPEN, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.EMPTY);
            DocumentFiles.State picker = files.state();
            app.ask("Nested?", ignored -> {});
            render();
            assertThrows(IllegalStateException.class, files::cancel);
            assertThrows(IllegalStateException.class, files::close);
            assertEquals(picker, files.state());
            assertTrue(selected.isEmpty());
            key(Key.ESCAPE);
            files.close();
            assertEquals(Phase.CLOSED, files.state().phase());
            assertFalse(root.activeScope().modal());
            assertTrue(selected.isEmpty());
        }
    }

    @Test void coveredChooserDefersRetirementUntilTheModalBarrierIsRemoved() {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            files.choose(Mode.OPEN, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.EMPTY);
            app.ask("Nested?", ignored -> {});
            resources.scope("other");
            render();
            assertEquals(Phase.PICK, files.state().phase());
            assertThrows(IllegalStateException.class, files::path);
            assertTrue(selected.isEmpty());
            key(Key.ESCAPE);
            phase(Phase.CLOSED);
            assertTrue(selected.isEmpty());
            assertFalse(root.activeScope().modal());
        }
    }

    @Test void pickerReportsOpaqueKeyboardAndPointerHighlightsWithoutReplay() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Files.writeString(temp.resolve("first.txt"), "a");
            Files.writeString(temp.resolve("second.txt"), "b");
            files.open();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            root.focus("files");
            key(Key.HOME);
            ArrayList<DocumentFiles.PickerChange> events = new ArrayList<>();
            Observation.Subscription handle = files.observePicker(events::add);
            assertTrue(events.isEmpty());
            key(Key.DOWN);
            DocumentFiles.PickerChange next = events.getLast();
            assertEquals(FilePicker.Kind.HIGHLIGHT, next.kind());
            assertEquals(Observation.Cause.KEYBOARD, next.cause());
            assertNotNull(next.before().highlighted());
            assertNotNull(next.after().highlighted());
            assertNotEquals(next.before().highlighted(), next.after().highlighted());
            assertEquals(next.before().generation(), next.after().generation());
            assertEquals("editor", next.target().id());
            assertFalse(next.toString().contains(".txt"));
            root.handle(new Input(Key.CLICK, 6, 4));
            root.handle(new Input(Key.RELEASE, 6, 4));
            assertTrue(events.stream().anyMatch(e -> e.kind() == FilePicker.Kind.HIGHLIGHT
                    && e.cause() == Observation.Cause.POINTER
                    && e.before().highlighted().equals(next.after().highlighted())
                    && e.after().highlighted().equals(next.before().highlighted())));
            assertTrue(events.stream().anyMatch(e -> e.kind() == FilePicker.Kind.SELECTED
                    && next.before().highlighted().equals(e.after().committed())));
            handle.close();
            int count = events.size();
            phase(Phase.COMMITTED);
            assertEquals("a", editor.text());
            files.open();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            assertEquals(count, events.size());
            files.cancel();
            files.close();
            assertThrows(IllegalStateException.class, () -> files.observePicker(events::add));
        }
    }

    @Test void retirementAdoptsCompletedWriteBeforeDroppingTheLocalBinding() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            assertTrue(editor.insert("snapshot"));
            ArrayList<DocumentFiles.Change> changes = new ArrayList<>();
            files.observe(changes::add);
            files.saveAs();
            name("saved.txt");
            await(() -> files.state().phase() == Phase.WRITING);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (resources.metrics().active() != 0) {
                resources.advance();
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            assertEquals(Phase.WRITING, files.state().phase());
            files.close();
            assertEquals(Phase.CLOSED, files.state().phase());
            assertEquals(Phase.COMMITTED, changes.getLast().before().phase());
            assertTrue(changes.getLast().before().bound());
            assertFalse(changes.getLast().after().bound());
            assertFalse(editor.dirty());
            assertEquals("snapshot", Files.readString(temp.resolve("saved.txt")));
        }
    }

    @Test void cleanSaveResumesOnlyItsOwnDestructiveContinuation() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            ArrayList<DocumentFiles.Change> changes = new ArrayList<>();
            files.observe(changes::add);
            assertTrue(editor.insert("first"));
            files.save();
            name("first.txt");
            phase(Phase.COMMITTED);
            assertFalse(editor.dirty());
            assertEquals(DocumentFiles.Operation.SAVE, files.state().operation());
            assertEquals(1, editor.state().undo());
            assertTrue(editor.insert("second"));
            files.newDocument();
            key(Key.ENTER);
            await(() -> files.state().operation() == DocumentFiles.Operation.NEW
                    && files.state().phase() == Phase.COMMITTED);
            assertEquals("firstsecond", Files.readString(temp.resolve("first.txt")));
            assertEquals("", editor.text());
            assertFalse(editor.dirty());
            assertEquals(0, editor.state().undo());
            assertTrue(files.path().isEmpty());
            assertTrue(editor.insert("third"));
            files.open();
            key(Key.ENTER);
            name("third.txt");
            await(() -> files.state().operation() == DocumentFiles.Operation.OPEN
                    && files.state().phase() == Phase.PICK);
            assertEquals("third", Files.readString(temp.resolve("third.txt")));
            assertFalse(editor.dirty());
            name("first.txt");
            phase(Phase.COMMITTED);
            assertEquals("firstsecond", editor.text());
            key(Key.END);
            assertTrue(editor.insert("last"));
            AtomicInteger closed = new AtomicInteger();
            files.closeDocument(closed::incrementAndGet);
            key(Key.ENTER);
            await(() -> closed.get() == 1);
            assertEquals("firstsecondlast", Files.readString(temp.resolve("first.txt")));
            assertFalse(editor.dirty());
            assertEquals(DocumentFiles.Operation.CLOSE, files.state().operation());
            assertEquals(Phase.COMMITTED, files.state().phase());
            assertEquals(1, closed.get());
            assertEquals(List.of("SAVE", "SAVE", "NEW", "SAVE", "OPEN", "SAVE", "CLOSE"),
                    changes.stream().filter(e -> e.after().phase() == Phase.COMMITTED
                            && (e.before().phase() != Phase.COMMITTED || e.before().operation() != e.after().operation()))
                            .map(e -> e.after().operation().name()).toList());
        }
    }

    @Test void coveredValidationResumesAndDismissalKeepsInputCause() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Files.writeString(temp.resolve("open.txt"), "loaded");
            ArrayList<DocumentFiles.Change> changes = new ArrayList<>();
            files.observe(changes::add);
            files.open();
            name("open.txt");
            assertEquals(Phase.CHECK, files.state().phase());
            app.ask("Nested?", ignored -> {});
            await(() -> resources.metrics().active() == 0);
            render();
            assertEquals(Phase.CHECK, files.state().phase());
            assertEquals("", editor.text());
            key(Key.ESCAPE);
            phase(Phase.COMMITTED);
            assertEquals("loaded", editor.text());
            assertTrue(editor.insert("x"));
            files.newDocument();
            key(Key.ESCAPE);
            assertEquals(Phase.CANCELLED, changes.getLast().after().phase());
            assertEquals(Observation.Cause.KEYBOARD, changes.getLast().cause());
            files.saveAs();
            key(Key.ESCAPE);
            assertEquals(Phase.CANCELLED, changes.getLast().after().phase());
            assertEquals(Observation.Cause.KEYBOARD, changes.getLast().cause());
            assertTrue(editor.dirty());
        }
    }

    @Test void pickerFanoutAndNestedCancellationPreserveSnapshotOrder() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            Files.writeString(temp.resolve("a.txt"), "a");
            Files.writeString(temp.resolve("b.txt"), "b");
            files.open();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            root.focus("files");
            key(Key.HOME);
            ArrayList<String> log = new ArrayList<>();
            files.observe(change -> log.add(change.after().phase().name()));
            files.observePicker(change -> {
                log.add("first " + change.kind());
                files.cancel();
            });
            files.observePicker(change -> {
                throw new IllegalStateException("observer");
            });
            Observation.Subscription handle = files.observePicker(change -> log.add("last " + change.kind()));
            assertTrue(log.isEmpty());
            key(Key.DOWN);
            assertEquals(List.of("first HIGHLIGHT", "last HIGHLIGHT", "CANCELLED"), log);
            assertEquals(Phase.CANCELLED, files.state().phase());
            assertEquals("", editor.text());
            assertFalse(root.activeScope().modal());
            handle.close();
            files.close();
            assertEquals("CLOSED", log.getLast());
            assertThrows(IllegalStateException.class, () -> files.observePicker(change -> {}));
        }
    }

    @Test void queuedContinuationReportsItsOwnCancellationAndAdmissionFailure() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            assertTrue(editor.insert("base"));
            files.saveAs();
            name("bound.txt");
            phase(Phase.COMMITTED);
            assertFalse(files.busy());
            ArrayList<DocumentFiles.Change> changes = new ArrayList<>();
            files.observe(changes::add);
            assertTrue(editor.insert("a"));
            files.newDocument();
            key(Key.ENTER);
            await(() -> files.state().phase() == Phase.COMMITTED);
            assertTrue(files.busy());
            assertEquals(DocumentFiles.Operation.SAVE, files.state().operation());
            files.cancel();
            assertEquals(DocumentFiles.Operation.NEW, changes.getLast().after().operation());
            assertEquals(Phase.CANCELLED, changes.getLast().after().phase());
            assertFalse(files.busy());
            render();
            assertEquals("basea", editor.text());
            assertFalse(editor.dirty());
            assertTrue(editor.insert("b"));
            files.open();
            key(Key.ENTER);
            await(() -> files.state().phase() == Phase.COMMITTED);
            assertTrue(editor.insert("c"));
            render();
            assertEquals(DocumentFiles.Operation.OPEN, files.state().operation());
            assertEquals(Phase.CANCELLED, files.state().phase());
            assertTrue(editor.dirty());
            assertFalse(root.activeScope().modal());
            assertEquals("baseab", Files.readString(temp.resolve("bound.txt")));
            files.newDocument();
            key(Key.ENTER);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (resources.metrics().active() != 0) {
                resources.advance();
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            for (int i = 0; i < 16; i++) {
                assertTrue(resources.post(() -> {}));
            }
            files.update();
            assertEquals(Phase.FAILED, files.state().phase());
            assertEquals(DocumentFiles.Operation.NEW, files.state().operation());
            assertEquals(Phase.COMMITTED, changes.getLast().before().phase());
            assertEquals(DocumentFiles.Operation.SAVE, changes.getLast().before().operation());
            assertEquals("baseabc", editor.text());
            assertFalse(editor.dirty());
            assertFalse(files.busy());
        }
    }

    /**
     * Pauses a selected listing inspection so the owner can act on an incomplete listing.
     */
    private static final class PartialStore extends LocalDocumentStore {
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicInteger inspections = new AtomicInteger();
        private final AtomicReference<Path> first = new AtomicReference<>();
        private final int blockedEntry;

        PartialStore(Path root) {
            this(root, 2);
        }

        PartialStore(Path root, int blockedEntry) {
            super(root);
            this.blockedEntry = blockedEntry;
        }

        @Override Selection inspect(Path path, boolean writing) throws IOException {
            inspections.incrementAndGet();
            return super.inspect(path, writing);
        }

        @Override Selection listed(Path path, BasicFileAttributes attributes) throws IOException {
            int number = inspections.incrementAndGet();
            if (number == 1) {
                first.set(path);
            }
            if (number == blockedEntry) {
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("Listing gate timed out");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException(interrupted);
                }
            }
            return super.listed(path, attributes);
        }
    }

    @Test void loadingWithoutRowsAllowsIndependentOpen() throws IOException {
        PartialStore store = new PartialStore(temp, 1);
        try (resources; app) {
            start(store);
            Path file = Files.writeString(temp.resolve("first.txt"), "contents");
            ArrayList<Optional<DocumentFiles.Target>> targets = new ArrayList<>();
            files.choose(Mode.OPEN, targets::add);
            await(() -> store.first.get() != null);
            assertEquals(FilePicker.Status.LOADING, files.state().listing());
            root.handle(new Input(Key.TEXT, "first.txt"));
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            phase(Phase.SELECTED);
            assertEquals(file, targets.getFirst().orElseThrow().path());
            assertEquals(2, store.inspections.get());
            store.release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertEquals(1, targets.size());
        } finally {
            store.release.countDown();
        }
    }

    @Test void partialListingValidatesANewNameWithoutWaitingForEnumeration() throws IOException {
        PartialStore store = new PartialStore(temp);
        try (resources; app) {
            start(store);
            Files.createFile(temp.resolve("alpha.txt"));
            Files.createFile(temp.resolve("beta.txt"));
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            files.choose(Mode.SAVE_AS, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.PARTIAL && store.inspections.get() == 2);
            root.handle(new Input(Key.TEXT, "new.txt"));
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            phase(Phase.SELECTED);
            assertEquals(3, store.inspections.get());
            assertEquals(temp.resolve("new.txt"), selected.getFirst().orElseThrow().path());
            assertFalse(Files.exists(temp.resolve("new.txt")));
            assertEquals("", editor.text());
            store.release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertEquals(1, selected.size());
        } finally {
            store.release.countDown();
        }
    }

    @Test void partialListingOpensAnUnpublishedFile() throws IOException {
        PartialStore store = new PartialStore(temp);
        try (resources; app) {
            start(store);
            Path alpha = Files.writeString(temp.resolve("alpha.txt"), "a");
            Path beta = Files.writeString(temp.resolve("beta.txt"), "b");
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            ArrayList<DocumentFiles.Change> events = new ArrayList<>();
            files.observe(events::add);
            files.choose(Mode.OPEN, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.PARTIAL && store.inspections.get() == 2);
            Path other = alpha.equals(store.first.get()) ? beta : alpha;
            String text = other.getFileName().toString();
            assertFalse(visible(text));
            root.handle(new Input(Key.TEXT, text));
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            phase(Phase.SELECTED);
            assertEquals(other, selected.getFirst().orElseThrow().path());
            assertEquals(3, store.inspections.get());
            assertFalse(events.toString().contains(text));
            assertEquals("", editor.text());
            store.release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertEquals(1, selected.size());
        } finally {
            store.release.countDown();
        }
    }

    @Test void partialListingRechecksTheSelectedVersion() throws IOException {
        PartialStore store = new PartialStore(temp);
        try (resources; app) {
            start(store);
            Files.writeString(temp.resolve("alpha.txt"), "a");
            Files.writeString(temp.resolve("beta.txt"), "b");
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            ArrayList<DocumentFiles.PickerChange> events = new ArrayList<>();
            files.observePicker(events::add);
            files.choose(Mode.SAVE_AS, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.PARTIAL && store.inspections.get() == 2);
            assertTrue(events.stream().anyMatch(e -> e.kind() == FilePicker.Kind.PROGRESS
                    && e.after().status() == FilePicker.Status.PARTIAL));
            Path first = store.first.get();
            assertTrue(visible(first.getFileName().toString()));
            root.focus("files");
            key(Key.ENTER);
            phase(Phase.OVERWRITE);
            assertEquals(3, store.inspections.get());
            key(Key.ENTER);
            phase(Phase.SELECTED);
            assertEquals(first, selected.getFirst().orElseThrow().path());
            assertFalse(Files.exists(temp.resolve("new.txt")));
            assertEquals("", editor.text());
            store.release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertEquals(1, selected.size());
        } finally {
            store.release.countDown();
        }
    }

    @Test void expiredPartialListingCannotSelectOrPublishASecondEntry() throws IOException {
        PartialStore store = new PartialStore(temp);
        try (resources; app) {
            start(store);
            Files.writeString(temp.resolve("first.txt"), "first");
            Files.writeString(temp.resolve("second.txt"), "second");
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            ArrayList<DocumentFiles.PickerChange> events = new ArrayList<>();
            files.observePicker(events::add);
            files.choose(Mode.OPEN, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.PARTIAL && store.inspections.get() == 2);
            int count = events.size();
            resources.scope("next");
            phase(Phase.CLOSED);
            store.release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertEquals(count, events.size());
            assertTrue(selected.isEmpty());
            assertEquals("", editor.text());
            assertThrows(IllegalStateException.class, files::path);
            assertFalse(root.activeScope().modal());
        } finally {
            store.release.countDown();
        }
    }

    @Test void filteredEntriesDoNotConsumeTheAcceptedListingBudget() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            for (int i = 0; i < 257; i++) {
                Files.createFile(temp.resolve("ignored" + i + ".bin"));
            }
            Files.writeString(temp.resolve("only.txt"), "selected");
            files.open();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            assertTrue(visible("only.txt"));
            assertFalse(visible(".bin"));
            key(Key.ESCAPE);
            for (int i = 0; i < 256; i++) {
                Files.createFile(temp.resolve("entry" + i + ".txt"));
            }
            ArrayList<DocumentFiles.ListingChange> listing = new ArrayList<>();
            files.observeListing(listing::add);
            files.open();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            assertTrue(visible("257 entries"));
            assertEquals(257, listing.getLast().after().found());
            assertFalse(visible(".bin"));
            root.focus("filter");
            root.handle(new Input(Key.TEXT, "only"));
            await(() -> files.state().listing() == FilePicker.Status.READY && visible("only.txt"));
            assertEquals(1, listing.getLast().after().visible());
            assertFalse(listing.toString().contains("only"));
            assertEquals(Phase.PICK, files.state().phase());
            assertTrue(files.path().isEmpty());
            assertEquals("", editor.text());
            files.cancel();
            assertEquals(Phase.CANCELLED, files.state().phase());
        }
    }

    private void forceQuota() throws IOException {
        files.listingOptions(new FilePicker.Options(null,
                new org.egothor.savrita.data.SpillableObjectStore.Limits(2 << 20, 1 << 20,
                        2, 1, 8192, 2048, 0, 4, 4), java.time.Duration.ofSeconds(10)));
        Files.writeString(temp.resolve("a.txt"), "a");
        Files.writeString(temp.resolve("b.txt"), "b");
    }

    @Test void quotaAllowsIndependentValidationOfNewAndRetainedTargets() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            forceQuota();
            ArrayList<Optional<DocumentFiles.Target>> targets = new ArrayList<>();
            files.choose(Mode.SAVE_AS, targets::add);
            await(() -> files.state().listing() == FilePicker.Status.QUOTA);
            assertThrows(IllegalStateException.class, () -> files.listingOptions(FilePicker.Options.defaults()));
            root.handle(new Input(Key.TEXT, "new.txt"));
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            phase(Phase.SELECTED);
            assertEquals(temp.resolve("new.txt"), targets.getFirst().orElseThrow().path());
            assertFalse(Files.exists(temp.resolve("new.txt")));
            files.choose(Mode.SAVE_AS, targets::add);
            await(() -> files.state().listing() == FilePicker.Status.QUOTA);
            root.focus("files");
            key(Key.ENTER);
            phase(Phase.OVERWRITE);
            key(Key.ENTER);
            phase(Phase.SELECTED);
            assertEquals(2, targets.size());
            assertTrue(Files.exists(targets.getLast().orElseThrow().path()));
            assertFalse(Files.exists(temp.resolve("new.txt")));
        }
    }

    @Test void quotaChecksUnlistedFilesAndRequiresOverwriteConsent() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp));
            forceQuota();
            ArrayList<Optional<DocumentFiles.Target>> targets = new ArrayList<>();
            files.choose(Mode.OPEN, targets::add);
            await(() -> files.state().listing() == FilePicker.Status.QUOTA);
            Path other = Files.writeString(temp.resolve("other.txt"), "original");
            root.handle(new Input(Key.TEXT, "other.txt"));
            key(Key.ENTER);
            phase(Phase.SELECTED);
            assertEquals(other, targets.getFirst().orElseThrow().path());
            assertTrue(editor.insert("dirty"));
            files.saveAs();
            await(() -> files.state().listing() == FilePicker.Status.QUOTA);
            Path target = Files.writeString(temp.resolve("later.txt"), "original");
            long generation = files.state().listingGeneration();
            root.handle(new Input(Key.TEXT, "later.txt"));
            key(Key.ENTER);
            phase(Phase.OVERWRITE);
            key(Key.ESCAPE);
            phase(Phase.DECLINED);
            assertEquals(generation, files.state().listingGeneration());
            assertEquals("original", Files.readString(target));
            key(Key.ENTER);
            phase(Phase.OVERWRITE);
            Files.writeString(target, "racing replacement");
            key(Key.ENTER);
            phase(Phase.CONFLICT);
            assertEquals("racing replacement", Files.readString(target));
            assertTrue(editor.dirty());
            assertTrue(files.path().isEmpty());
            noStage();
        }
    }

    @Test void directValidationRejectsUnavailableTargetsAndRetainsInput() throws IOException {
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override Selection inspect(Path path, boolean writing) throws IOException {
                    if (path.endsWith("denied.txt")) {
                        throw new java.nio.file.AccessDeniedException(path.toString());
                    }
                    if (path.endsWith("provider.txt")) {
                        throw new IOException("Provider unavailable");
                    }
                    if (path.endsWith("metadata.txt")) {
                        Version observed = super.inspect(path, writing).version();
                        return new Selection(path, new Version(new Object(), observed.modified(),
                                observed.size(), observed.mode()));
                    }
                    return super.inspect(path, writing);
                }
            });
            forceQuota();
            ArrayList<Optional<DocumentFiles.Target>> targets = new ArrayList<>();
            for (String text : List.of("missing.txt", "denied.txt", "provider.txt", "metadata.txt", "folder.txt")) {
                files.choose(Mode.OPEN, targets::add);
                await(() -> files.state().listing() == FilePicker.Status.QUOTA);
                if (text.equals("metadata.txt")) {
                    Files.createFile(temp.resolve(text));
                } else if (text.equals("folder.txt")) {
                    Files.createDirectory(temp.resolve(text));
                }
                root.handle(new Input(Key.TEXT, text));
                key(Key.ENTER);
                phase(Phase.FAILED);
                assertTrue(visible(text));
                assertTrue(targets.isEmpty());
                key(Key.ESCAPE);
                phase(Phase.CANCELLED);
                assertEquals(List.of(Optional.empty()), targets);
                targets.clear();
            }
        }
    }

    @Test void pendingDirectValidationCannotSurviveNavigationOrDismissal() throws IOException {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (resources; app) {
            start(new LocalDocumentStore(temp) {
                @Override Selection inspect(Path path, boolean writing) throws IOException {
                    if (path.endsWith("pending.txt")) {
                        entered.countDown();
                        try {
                            if (!release.await(5, TimeUnit.SECONDS)) {
                                throw new IOException("Target gate timed out");
                            }
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IOException(interrupted);
                        }
                    }
                    return super.inspect(path, writing);
                }
            });
            Files.createDirectory(temp.resolve("child"));
            ArrayList<Optional<DocumentFiles.Target>> targets = new ArrayList<>();
            files.choose(Mode.SAVE_AS, targets::add);
            name("pending.txt");
            await(() -> entered.getCount() == 0);
            long generation = files.state().listingGeneration();
            root.focus("files");
            key(Key.ENTER);
            await(() -> files.state().listingGeneration() > generation
                    && files.state().listing() == FilePicker.Status.EMPTY);
            assertEquals(Phase.PICK, files.state().phase());
            release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertTrue(targets.isEmpty());
            assertFalse(Files.exists(temp.resolve("pending.txt")));
            root.focus("name");
            key(Key.ENTER);
            assertEquals(Phase.CHECK, files.state().phase());
            key(Key.ESCAPE);
            phase(Phase.CANCELLED);
            await(() -> resources.metrics().active() == 0);
            assertEquals(List.of(Optional.empty()), targets);
            assertFalse(Files.exists(temp.resolve("child/pending.txt")));
        } finally {
            release.countDown();
        }
    }

    @Test void returningToParentSupersedesPartialDiscoveryAndInvalidatesItsVersion() throws IOException {
        PartialStore store = new PartialStore(temp);
        try (resources; app) {
            start(store);
            Path folder = Files.createDirectory(temp.resolve("child"));
            Files.writeString(folder.resolve("one.txt"), "a");
            Files.writeString(folder.resolve("two.txt"), "b");
            ArrayList<DocumentFiles.PickerChange> events = new ArrayList<>();
            files.observePicker(events::add);
            files.open();
            await(() -> files.state().listing() == FilePicker.Status.READY);
            root.focus("files");
            key(Key.ENTER);
            await(() -> files.state().listing() == FilePicker.Status.PARTIAL && store.inspections.get() == 2);
            long oldGeneration = files.state().listingGeneration();
            assertTrue(visible("Documents/child"));
            key(Key.BACKSPACE);
            await(() -> files.state().listingGeneration() > oldGeneration
                    && files.state().listing() == FilePicker.Status.READY);
            assertTrue(events.stream().anyMatch(e -> e.kind() == FilePicker.Kind.SUPERSEDED
                    && e.before().generation() == oldGeneration));
            assertFalse(visible("Documents/child"));
            store.release.countDown();
            await(() -> resources.metrics().active() == 0);
            assertFalse(visible("one.txt"));
            assertFalse(visible("two.txt"));
            assertEquals(Phase.PICK, files.state().phase());
            assertEquals("", editor.text());
            files.cancel();
            assertEquals(Phase.CANCELLED, files.state().phase());
        } finally {
            store.release.countDown();
        }
    }

    @Test void failedEnumerationInvalidatesAnOutstandingOverwriteDecision() throws IOException {
        assertEquals(Phase.CANCELLED, failedOverwrite(false));
    }

    @Test void coveredOverwriteFailureDefersDismissalUntilTheHigherModalCloses() throws IOException {
        assertEquals(Phase.CANCELLED, failedOverwrite(true));
    }

    private Phase failedOverwrite(boolean covered) throws IOException {
        PartialStore store = new PartialStore(temp);
        try (resources; app) {
            start(store);
            Files.writeString(temp.resolve("first.txt"), "a");
            Files.writeString(temp.resolve("second.txt"), "b");
            ArrayList<Optional<DocumentFiles.Target>> selected = new ArrayList<>();
            files.choose(Mode.SAVE_AS, selected::add);
            await(() -> files.state().listing() == FilePicker.Status.PARTIAL && store.inspections.get() == 2);
            root.focus("files");
            key(Key.ENTER);
            phase(Phase.OVERWRITE);
            Path first = store.first.get();
            Path other = temp.resolve(first.endsWith("first.txt") ? "second.txt" : "first.txt");
            Files.delete(other);
            if (covered) {
                app.ask("Nested?", ignored -> {});
                render();
            }
            store.release.countDown();
            if (covered) {
                await(() -> resources.metrics().active() == 0);
                assertEquals(Phase.OVERWRITE, files.state().phase());
                key(Key.ESCAPE);
            }
            await(() -> files.state().listing() == FilePicker.Status.UNAVAILABLE);
            phase(Phase.PICK);
            key(Key.ENTER);
            assertTrue(selected.isEmpty());
            assertTrue(Files.exists(first));
            assertTrue(files.path().isEmpty());
            files.cancel();
            assertEquals(List.of(Optional.empty()), selected);
            return files.state().phase();
        } finally {
            store.release.countDown();
        }
    }
}
