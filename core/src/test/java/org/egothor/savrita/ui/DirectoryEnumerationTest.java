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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.SpillableObjectStore;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.FilePicker.Column;
import org.egothor.savrita.ui.FilePicker.Entry;
import org.egothor.savrita.ui.FilePicker.Kind;
import org.egothor.savrita.ui.FilePicker.Metadata;
import org.egothor.savrita.ui.FilePicker.Presentation;
import org.egothor.savrita.ui.FilePicker.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DirectoryEnumerationTest {
    private static final Rect BOX = new Rect(0, 0, 76, 8);
    @TempDir Path temp;

    private FilePicker.Options options(long disk) {
        return new FilePicker.Options(temp, new SpillableObjectStore.Limits(8 << 20, 1 << 20,
                4, 32, 32768, 2048, disk, 12, 12), Duration.ofSeconds(30));
    }

    private static void waitFor(Resources data, FilePicker picker, BooleanSupplier done) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            data.advance();
            picker.update(BOX);
            assertTrue(System.nanoTime() < end, () -> "Directory timeout " + picker.listing());
            Thread.yield();
        } while (!done.getAsBoolean());
    }

    private static void ready(Resources data, FilePicker picker) {
        waitFor(data, picker, () -> picker.state().status() == Status.READY);
    }

    private static Frame paint(Root root, int width) {
        Rect box = new Rect(0, 0, width, BOX.height());
        Screen.Profile profile = new Screen.Profile(width, box.height(), false, Palette.RGB);
        root.updateProfile(profile);
        root.update(box, Palette.RGB);
        Frame frame = new Frame(profile);
        root.paint(frame, box);
        return frame;
    }

    @Test
    void tenThousandEntriesUseTypedOrderAndBoundedViewportReads() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        ArrayList<Entry> accepted = new ArrayList<>();
        ArrayList<FilePicker.ListingChange> events = new ArrayList<>();
        try (Resources data = new Resources("directory");
             FilePicker picker = FilePicker.browse(data, "root", "Reports", (key, context, publish) -> {
                 calls.incrementAndGet();
                 assertNotSame(Thread.currentThread(), owner);
                 for (int i = 0; i < 10_000; i++) {
                     publish.accept(new Metadata(new Entry("item" + i + (i % 2 == 0 ? ".csv" : ".txt"),
                             "id" + i, false), (long) i, Instant.ofEpochSecond(10_000 - i)));
                 }
             }, options(1 << 25), accepted::add);
             Root root = new Root(Node.leaf("files", picker), "files", 1, 1, Theme.modernDark())) {
            picker.observeListing(events::add);
            assertTrue(events.isEmpty());
            ready(data, picker);
            assertEquals(10_000, picker.discovered());
            picker.presentation(Presentation.DETAILS);
            picker.sort(Column.SIZE, false);
            ready(data, picker);
            picker.handle(new Input(Key.HOME));
            Frame frame = paint(root, BOX.width());
            assertTrue(frame.row(1).contains("Last Modified"));
            assertTrue(frame.row(2).contains("item0.csv"));
            assertTrue(frame.row(3).contains("item1.txt"));
            assertFalse(paint(root, 24).row(1).contains("Size"));
            paint(root, BOX.width());
            int initialPages = picker.listing().pages();
            picker.update(new Rect(0, 0, 76, 100));
            waitFor(data, picker, () -> picker.listing().pages() > initialPages);
            int pages = picker.listing().pages();
            picker.handle(new Input(Key.END));
            assertFalse(picker.handle(new Input(Key.ENTER)));
            waitFor(data, picker, () -> "id9999".equals(picker.state().highlighted()));
            assertEquals(pages + 1, picker.listing().pages());
            picker.handle(new Input(Key.ENTER));
            assertEquals("id9999", accepted.getFirst().key());
            int after = picker.listing().pages();
            long blocks = picker.inflatedBlocks();
            for (int i = 0; i < 8; i++) {
                picker.handle(new Input(Key.UP));
                paint(root, BOX.width());
            }
            assertEquals(after, picker.listing().pages());
            assertEquals(blocks, picker.inflatedBlocks());
            String selected = picker.state().highlighted();
            assertTrue(picker.hit(1, 49));
            ready(data, picker);
            assertTrue(picker.listing().descending());
            assertEquals(selected, picker.state().highlighted());
            picker.handle(new Input(Key.HOME));
            waitFor(data, picker, () -> "id9999".equals(picker.state().highlighted()));
            picker.handle(new Input(Key.TEXT, "m"));
            ready(data, picker);
            assertEquals(Column.MODIFIED, picker.listing().column());
            assertEquals("id9999", picker.state().highlighted());
            picker.filter("*.csv");
            ready(data, picker);
            assertEquals(5000, picker.listing().visible());
            assertEquals(10_000, picker.listing().found());
            assertEquals(1, calls.get());
            assertTrue(events.stream().anyMatch(e -> e.kind() == Kind.PAGE));
            assertTrue(events.stream().anyMatch(e -> e.kind() == Kind.SORT && e.cause() == Observation.Cause.POINTER));
            assertTrue(events.stream().anyMatch(e -> e.kind() == Kind.SORT && e.cause() == Observation.Cause.KEYBOARD));
            assertFalse(events.toString().contains(".csv"));
            System.out.printf("directory=%d requests=%d pages=%d filtered=%d%n",
                    picker.discovered(), calls.get(), picker.listing().pages(), picker.listing().visible());
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (true) {
            try (Stream<Path> paths = Files.list(temp)) {
                if (paths.findAny().isEmpty()) {
                    break;
                }
            }
            assertTrue(System.nanoTime() < deadline);
            Thread.yield();
        }
    }

    private final Thread owner = Thread.currentThread();

    @Test
    void quotaRetainsKnownTargetsWithoutImplyingCompleteness() {
        ArrayList<Entry> accepted = new ArrayList<>();
        try (Resources data = new Resources("quota");
             FilePicker picker = FilePicker.browse(data, "root", "Reports", (key, context, publish) -> {
                 for (int i = 0; i < 100; i++) {
                     publish.accept(new Metadata(new Entry("item" + i, "id" + i, false), null, null));
                 }
             }, options(0), accepted::add);
             Root root = new Root(Node.leaf("files", picker), "files", 1, 1, Theme.modernDark())) {
            waitFor(data, picker, () -> picker.state().status() == Status.QUOTA);
            assertEquals(32, picker.discovered());
            assertTrue(paint(root, BOX.width()).row(0).contains("incomplete"));
            assertTrue(picker.handle(new Input(Key.ENTER)));
            assertEquals("id0", accepted.getFirst().key());
            assertFalse(picker.listed("item99"));
            picker.filter("item31");
            waitFor(data, picker, () -> picker.state().status() == Status.QUOTA);
            assertEquals(1, picker.listing().visible());
            assertEquals("id31", picker.state().highlighted());
            assertFalse(picker.listed("item0"));
            assertTrue(picker.handle(new Input(Key.ENTER)));
            assertEquals("id31", accepted.getLast().key());
        }
    }

    @Test
    void theWorkerCanPageBeyondTheResidentPrefixBeforeEnumerationCompletes() {
        CountDownLatch gate = new CountDownLatch(1);
        try (Resources data = new Resources("directory");
             FilePicker picker = FilePicker.browse(data, "root", "Reports", (key, context, publish) -> {
                 for (int i = 0; i < 100; i++) {
                     publish.accept(new Metadata(new Entry("item" + i, "id" + i, false), (long) i, null));
                 }
                 gate.await();
             }, options(1 << 20), ignored -> {})) {
            waitFor(data, picker, () -> picker.discovered() == 100);
            assertEquals(Status.PARTIAL, picker.state().status());
            assertTrue(picker.handle(new Input(Key.END)));
            waitFor(data, picker, () -> "id99".equals(picker.state().highlighted()));
            assertEquals(Status.PARTIAL, picker.state().status());
            gate.countDown();
            ready(data, picker);
            assertEquals("id99", picker.state().highlighted());
        } finally {
            gate.countDown();
        }
    }

    @Test
    void filterAndOrderChangesDuringDiscoveryAdoptOnlyTheLatestRequest() {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        ArrayList<Entry> accepted = new ArrayList<>();
        Entry unusual = new Entry("á\t👩‍💻\n.csv", "one", false);
        try (Resources data = new Resources("directory");
             FilePicker picker = FilePicker.browse(data, "root", "Reports", (key, context, publish) -> {
                 calls.incrementAndGet();
                 publish.accept(new Metadata(unusual, 99L, Instant.EPOCH));
                 gate.await();
                 publish.accept(new Metadata(new Entry("other.txt", "two", false), 2L, null));
                 publish.accept(new Metadata(new Entry("folder", "folder", true), null, null));
             }, options(1 << 20), accepted::add)) {
            waitFor(data, picker, () -> picker.state().status() == Status.PARTIAL);
            assertTrue(picker.hit(1, 1));
            assertEquals(List.of(unusual), accepted);
            picker.filter("*.txt");
            picker.filter("*.csv");
            picker.sort(Column.SIZE, true);
            gate.countDown();
            ready(data, picker);
            assertEquals(2, picker.listing().visible());
            assertEquals("one", picker.state().highlighted());
            assertEquals(1, calls.get());
            assertTrue(picker.handle(new Input(Key.ENTER)));
            assertEquals(List.of(unusual, unusual), accepted);
        } finally {
            gate.countDown();
        }
    }
}
