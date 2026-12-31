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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.FilePicker.Entry;
import org.egothor.savrita.ui.FilePicker.Kind;
import org.egothor.savrita.ui.FilePicker.Status;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressivePickerTest {
    private static final Rect BOX = new Rect(0, 0, 48, 6);
    private static final Screen.Profile PROFILE = new Screen.Profile(48, 6, false, Palette.RGB);
    private static final Entry FIRST = new Entry("zeta", "z", false);
    private static final Entry SECOND = new Entry("alpha", "a", false);
    private static final Entry DIRECTORY = new Entry("folder", "folder", true);

    private static void until(Resources resources, FilePicker picker, BooleanSupplier done) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            resources.advance();
            picker.update(BOX);
            assertTrue(System.nanoTime() < deadline, "Directory did not settle");
            Thread.yield();
        } while (!done.getAsBoolean());
    }

    private static void await(Resources resources, FilePicker picker, Status status) {
        until(resources, picker, () -> picker.state().status() == status);
    }

    private static Frame paint(Root root) {
        Frame frame = new Frame(PROFILE);
        root.paint(frame, BOX);
        return frame;
    }

    private static Root root(FilePicker picker) {
        Root root = new Root(Node.leaf("files", picker), "files", 1, 1, Theme.modernDark());
        root.updateProfile(PROFILE);
        root.update(BOX, Palette.RGB);
        return root;
    }

    @Test
    void partialSelectionSurvivesFinalSortingAndAnimationStops() {
        CountDownLatch gate = new CountDownLatch(1);
        ArrayList<Entry> accepted = new ArrayList<>();
        ArrayList<FilePicker.Change> events = new ArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 calls.incrementAndGet();
                 publish.accept(FIRST);
                 gate.await();
                 publish.accept(SECOND);
                 publish.accept(DIRECTORY);
             }, accepted::add);
             Root root = root(picker)) {
            picker.observe(events::add);
            await(data, picker, Status.PARTIAL);
            assertEquals(1, picker.discovered());
            root.update(BOX, Palette.RGB);
            root.animate(1L, true);
            String first = paint(root).row(0);
            int before = events.size();
            root.animate(TimeUnit.SECONDS.toNanos(1), false);
            assertNotEquals(first, paint(root).row(0));
            assertEquals(before, events.size());
            assertEquals(1, calls.get());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            root.click(3, 1);
            assertEquals(List.of(FIRST, FIRST), accepted);
            assertEquals("z", picker.state().highlighted());
            gate.countDown();
            await(data, picker, Status.READY);
            root.update(BOX, Palette.RGB);
            assertEquals("z", picker.state().highlighted());
            assertEquals("z", picker.state().committed());
            assertTrue(paint(root).row(1).contains("zeta"));
            root.handle(new Screen.Input(Screen.Key.HOME));
            root.update(BOX, Palette.RGB);
            Frame settled = paint(root);
            assertTrue(settled.row(1).contains("folder"));
            assertTrue(settled.row(2).contains("alpha"));
            assertTrue(settled.row(3).contains("zeta"));
            int count = events.size();
            root.animate(TimeUnit.SECONDS.toNanos(2), true);
            assertEquals(settled.row(0), paint(root).row(0));
            assertEquals(count, events.size());
            assertEquals(1, calls.get());
            assertTrue(events.stream().anyMatch(event -> event.kind() == Kind.PROGRESS
                    && event.after().status() == Status.PARTIAL));
            assertTrue(events.stream().anyMatch(event -> event.kind() == Kind.SELECTED
                    && event.cause() == Observation.Cause.POINTER));
        } finally {
            gate.countDown();
        }
    }

    @Test
    void cancelledOrSupersededWorkersCannotPublishLateEntries() {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 if (calls.incrementAndGet() == 1) {
                     publish.accept(FIRST);
                     gate.await();
                     publish.accept(DIRECTORY);
                 } else {
                     publish.accept(SECOND);
                 }
             }, ignored -> fail("Unexpected acceptance"))) {
            await(data, picker, Status.PARTIAL);
            long previous = picker.state().generation();
            picker.cancel();
            assertEquals(Status.CANCELLED, picker.state().status());
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            picker.refresh();
            await(data, picker, Status.READY);
            assertTrue(picker.state().generation() > previous);
            gate.countDown();
            until(data, picker, () -> data.metrics().active() + data.metrics().posts() == 0);
            assertEquals(1, picker.discovered());
            assertEquals("a", picker.state().highlighted());
            assertEquals(2, calls.get());
        } finally {
            gate.countDown();
        }
    }

    @Test
    void failedPartialEntriesCannotBeAccepted() {
        for (Resources.Problem problem : List.of(Resources.Problem.TIMEOUT, Resources.Problem.BUSY,
                Resources.Problem.UNAVAILABLE, Resources.Problem.INTERNAL)) {
            CountDownLatch gate = new CountDownLatch(1);
            ArrayList<Entry> accepted = new ArrayList<>();
            try (Resources data = new Resources("fixture");
                 FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                     publish.accept(FIRST);
                     gate.await();
                     throw new Source.Failure(problem);
                 }, accepted::add)) {
                await(data, picker, Status.PARTIAL);
                gate.countDown();
                await(data, picker, problem == Resources.Problem.INTERNAL
                        ? Status.FAILED : Status.valueOf(problem.name()));
                assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
                assertFalse(picker.hit(1, 3));
                assertTrue(accepted.isEmpty());
            } finally {
                gate.countDown();
            }
        }
    }

    @Test
    void ioFailureAndExpiredScopePreventAcceptance() {
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 throw new IOException("unavailable");
             }, ignored -> fail("Unexpected acceptance"))) {
            await(data, picker, Status.UNAVAILABLE);
            data.scope("next");
            picker.update(BOX);
            assertEquals(Status.IDLE, picker.state().status());
            assertEquals(0, picker.discovered());
            assertFalse(picker.hit(1, 3));
        }
    }

    @Test
    void capacityAndObserverParityUseOneDirectoryRequest() {
        for (int size : List.of(0, 256, 257)) {
            assertEquals(measure(size, false), measure(size, true));
        }
    }

    private record Measure(FilePicker.State state, int discovered, int calls, List<String> rows, List<Entry> accepted) {}

    private static Measure measure(int size, boolean observed) {
        AtomicInteger calls = new AtomicInteger();
        ArrayList<FilePicker.Change> events = new ArrayList<>();
        ArrayList<Entry> accepted = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 calls.incrementAndGet();
                 for (int i = 0; i < size; i++) {
                     publish.accept(new Entry("item" + i, "id" + i, false));
                 }
             }, accepted::add);
             Root root = root(picker)) {
            if (observed) {
                picker.observe(events::add);
                assertTrue(events.isEmpty());
            }
            await(data, picker, size == 0 ? Status.EMPTY : Status.READY);
            assertEquals(size, picker.discovered());
            assertEquals(1, calls.get());
            if (size > 0) {
                assertTrue(picker.handle(new Screen.Input(Screen.Key.END)));
                until(data, picker, () -> data.metrics().active() + data.metrics().pending() == 0);
                assertTrue(picker.handle(new Screen.Input(Screen.Key.ENTER)));
                assertEquals(1, accepted.size());
            }
            root.update(BOX, Palette.RGB);
            int notices = events.size();
            Frame frame = paint(root);
            List<String> rows = new ArrayList<>();
            for (int i = 0; i < BOX.height(); i++) {
                rows.add(frame.row(i));
            }
            paint(root);
            assertEquals(notices, events.size());
            assertEquals(1, calls.get());
            return new Measure(picker.state(), picker.discovered(), calls.get(), rows, accepted);
        }
    }

    @Test
    void loadingIsAnimatedAndLateScopeUpdatesAreIgnored() {
        CountDownLatch gate = new CountDownLatch(1);
        ArrayList<FilePicker.Change> events = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 gate.await();
                 publish.accept(FIRST);
             }, ignored -> fail("Unexpected acceptance"));
             Root root = root(picker)) {
            picker.observe(events::add);
            assertEquals(Status.LOADING, picker.state().status());
            assertEquals(0, picker.discovered());
            root.animate(1L, true);
            String first = paint(root).row(0);
            root.animate(TimeUnit.SECONDS.toNanos(1), false);
            assertNotEquals(first, paint(root).row(0));
            assertTrue(events.isEmpty());
            data.scope("next");
            gate.countDown();
            until(data, picker, () -> data.metrics().active() + data.metrics().posts() == 0);
            assertEquals(Status.IDLE, picker.state().status());
            assertEquals(0, picker.discovered());
            assertTrue(events.isEmpty());
            assertFalse(picker.hit(1, 3));
        } finally {
            gate.countDown();
        }
    }

    @Test
    void clickResolvesTheDisplayedKeyAcrossUnadoptedInsertion() throws InterruptedException {
        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch published = new CountDownLatch(1);
        ArrayList<Entry> accepted = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 publish.accept(FIRST);
                 gate.await();
                 publish.accept(SECOND);
                 published.countDown();
             }, accepted::add)) {
            await(data, picker, Status.PARTIAL);
            gate.countDown();
            assertTrue(published.await(2, TimeUnit.SECONDS));
            assertTrue(picker.hit(1, 0));
            assertEquals(List.of(FIRST), accepted);
            await(data, picker, Status.READY);
            assertEquals("z", picker.state().committed());
            assertEquals("z", picker.state().highlighted());
        } finally {
            gate.countDown();
        }
    }

    @Test
    void wakeWinsOverSpinnerDamageAndSettledRepaintEmitsNothing() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch published = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        AtomicInteger requests = new AtomicInteger();
        AtomicInteger runs = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 requests.incrementAndGet();
                 gate.await();
                 publish.accept(FIRST);
                 published.countDown();
                 finish.await();
             }, ignored -> {});
             Root root = root(picker);
             Screen output = new Screen() {
                 @Override
                 public Profile profile() {
                     return PROFILE;
                 }
                 @Override
                 public Input read() {
                     throw new IllegalStateException("Output only");
                 }
                 @Override
                 public void write(Frame.Run run) {
                     runs.incrementAndGet();
                 }
                 @Override
                 public void flush() {}
                 @Override
                 public void close() {}
             }) {
            root.animate(1L, true);
            gate.countDown();
            assertTrue(published.await(2, TimeUnit.SECONDS));
            long revision = data.revision();
            assertTrue(data.advance());
            assertEquals(revision, data.revision());
            root.animate(TimeUnit.SECONDS.toNanos(1), true);
            root.updateProfile(PROFILE);
            assertEquals(Status.PARTIAL, picker.state().status());
            assertTrue(paint(root).row(1).contains("zeta"));
            finish.countDown();
            await(data, picker, Status.READY);
            root.invalidate();
            root.updateProfile(PROFILE);
            Renderer renderer = new Renderer(output);
            Frame frame = renderer.nextFrame(PROFILE);
            root.paint(frame, BOX);
            renderer.present(frame);
            int sent = runs.get();
            assertTrue(sent > 0);
            root.updateProfile(PROFILE);
            frame = renderer.nextFrame(PROFILE);
            root.paint(frame, BOX);
            renderer.present(frame);
            assertEquals(sent, runs.get());
            assertEquals(1, requests.get());
        } finally {
            gate.countDown();
            finish.countDown();
        }
    }

    @Test
    void fullWorkerQueueRejectsAListingWithoutCallingItsProvider() {
        CountDownLatch release = new CountDownLatch(1);
        try (Resources data = new Resources("fixture")) {
            for (int i = 0; i < 6; i++) {
                Resources.Read<Integer, String> read = data.resource();
                read.load(i, (key, context) -> {
                    release.await();
                    return Source.Work.direct(CompletableFuture.completedFuture("done"));
                });
            }
            assertEquals(2, data.metrics().active());
            assertEquals(4, data.metrics().pending());
            try (FilePicker picker = FilePicker.progressive(data, "root", "Documents",
                    (key, context, publish) -> fail("Unexpected provider call"), ignored -> {})) {
                await(data, picker, Status.BUSY);
                assertEquals(0, picker.discovered());
                assertEquals(2, data.metrics().active());
                assertEquals(4, data.metrics().pending());
            }
        } finally {
            release.countDown();
        }
    }

    @Test
    void admissionExhaustionAndRefreshHaveDistinctOutcomes() {
        AtomicInteger calls = new AtomicInteger();
        try (Resources data = new Resources("fixture")) {
            for (int i = 0; i < 16; i++) {
                assertTrue(data.post(() -> {}));
            }
            CountDownLatch completed = new CountDownLatch(1);
            try (FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                try {
                    calls.incrementAndGet();
                    publish.accept(FIRST);
                } finally {
                    completed.countDown();
                }
            }, ignored -> {})) {
                assertTrue(completed.await(2, TimeUnit.SECONDS));
                await(data, picker, Status.BUSY);
                assertEquals(0, picker.discovered());
                picker.refresh();
                await(data, picker, Status.READY);
                assertEquals(1, picker.discovered());
                assertEquals(2, calls.get());
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            fail(interrupted);
        }
    }
}
