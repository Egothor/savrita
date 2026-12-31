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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.DocumentSurface;
import org.egothor.savrita.ui.DocumentViewer;
import org.egothor.savrita.ui.DocumentViewer.Follow;
import org.egothor.savrita.ui.DocumentViewer.Kind;
import org.egothor.savrita.ui.DocumentViewer.Read;
import org.egothor.savrita.ui.DocumentViewer.Search;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DocumentViewerTest {
    private static final Rect BOX = new Rect(0, 0, 64, 8);
    private static final Screen.Profile PROFILE = new Screen.Profile(64, 8, false, Palette.RGB);

    private static void settle(Resources data, DocumentViewer viewer) {
        long end = System.nanoTime() + 5_000_000_000L;
        do {
            data.advance();
            viewer.update(BOX);
            assertTrue(System.nanoTime() < end, "Viewer did not settle");
        } while (viewer.state().read() == Read.PENDING);
    }

    private static Root root(DocumentViewer viewer) {
        Root root = new Root(Node.leaf("viewer", viewer), "viewer", 1, 1, Theme.modernDark());
        root.updateProfile(PROFILE);
        return root;
    }

    private static final class Output implements Screen {
        int bytes;
        int runs;

        @Override
        public Profile profile() {
            return PROFILE;
        }

        @Override
        public Input read() {
            throw new IllegalStateException("Output-only test");
        }

        @Override
        public void write(Frame.Run run) {
            runs++;
            bytes += run.text().getBytes(StandardCharsets.UTF_8).length;
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    }

    private static Frame paint(Root root, Renderer renderer) throws IOException {
        Frame frame = renderer.nextFrame(PROFILE);
        root.paint(frame, BOX);
        renderer.present(frame);
        return frame;
    }

    private record Measure(int sourceCalls, long pages, long visits, int retained, int writes,
                           int bytes, int runs, int events) {}

    private static Measure probe(long size, boolean observed) throws IOException {
        AtomicInteger calls = new AtomicInteger();
        ArrayList<DocumentViewer.Change> events = new ArrayList<>();
        try (Output output = new Output(); DocumentViewer viewer = new DocumentViewer(size, index -> {
            calls.incrementAndGet();
            return "record";
        }); Root root = root(viewer)) {
            Renderer renderer = new Renderer(output);
            Frame frame = paint(root, renderer);
            int bytes = output.bytes;
            int runs = output.runs;
            DocumentViewer.State state = viewer.state();
            assertEquals(size, state.total());
            assertEquals(64, calls.get());
            assertEquals(64, state.visits());
            assertEquals(384, state.retained());
            assertEquals(0, state.bytes());
            assertEquals(1, state.requests());
            if (observed) {
                viewer.observeViewer(events::add);
                viewer.observe(change -> fail("Settled paint emitted " + change.kind()));
            }
            assertTrue(events.isEmpty());
            assertEquals(64, calls.get());
            assertEquals(frame.row(0), paint(root, renderer).row(0));
            assertEquals(bytes, output.bytes);
            assertEquals(runs, output.runs);
            assertEquals(state, viewer.state());
            assertEquals(64, calls.get());
            return new Measure(calls.get(), state.requests(), state.visits(), state.retained(),
                    frame.writes(), bytes, runs, events.size());
        }
    }

    @Test
    void fixedViewportDemandAndOutputAreIndependentOfObserversAndLogicalExtent() throws IOException {
        Measure small = probe(1_000_000, false);
        Measure large = probe(10_000_000, false);
        assertEquals(small, probe(1_000_000, true));
        assertEquals(large, probe(10_000_000, true));
        assertEquals(small.visits(), large.visits());
        assertEquals(small.writes() + 1, large.writes());
        assertTrue(small.bytes() > 0);
        assertTrue(large.bytes() > 0);
        System.out.println("1M " + small + " 10M " + large);
    }

    @Test
    void largeFileViewportRetainsOnlyOnePageWithOrWithoutObservers(@TempDir Path temp) throws IOException {
        Path file = temp.resolve("log");
        byte[] chunk = "record\n".repeat(10_000).getBytes(StandardCharsets.UTF_8);
        try (OutputStream stream = Files.newOutputStream(file)) {
            for (int i = 1; i <= 1000; i++) {
                stream.write(chunk);
                if (i == 100 || i == 1000) {
                    stream.flush();
                    DocumentViewer.State plain = fileProbe(file, false);
                    assertEquals(plain, fileProbe(file, true));
                    assertEquals(64, plain.visits());
                    assertEquals(384, plain.retained());
                    assertEquals(8192, plain.bytes());
                    System.out.println("file " + i * 10_000 + " lines " + plain);
                }
            }
        }
    }

    private static DocumentViewer.State fileProbe(Path file, boolean observed) throws IOException {
        try (Output output = new Output(); Resources data = new Resources("fixture");
             DocumentViewer viewer = new DocumentViewer(data, file); Root root = root(viewer)) {
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            if (observed) {
                viewer.observeViewer(events::add);
            }
            settle(data, viewer);
            DocumentViewer.State state = viewer.state();
            assertEquals(1, state.requests());
            if (observed) {
                assertEquals(1, events.size());
                assertEquals(Read.PENDING, events.getFirst().before().read());
                assertEquals(state, events.getFirst().after());
            }
            Renderer renderer = new Renderer(output);
            paint(root, renderer);
            int bytes = output.bytes;
            int runs = output.runs;
            paint(root, renderer);
            assertEquals(bytes, output.bytes);
            assertEquals(runs, output.runs);
            assertEquals(state, viewer.state());
            assertEquals(observed ? 1 : 0, events.size());
            return state;
        }
    }

    @Test
    void indexedJumpUsesDirectDemandAndUnsupportedSearchIsExplicit() {
        AtomicInteger calls = new AtomicInteger();
        try (DocumentViewer viewer = new DocumentViewer(10_000_000, index -> {
            calls.incrementAndGet();
            return "item " + index;
        })) {
            viewer.jump(9_999_999);
            assertEquals(65, calls.get());
            assertEquals(9_999_999, viewer.navigation().caret().row());
            assertTrue(viewer.search("missing", true));
            assertEquals(Search.UNSUPPORTED, viewer.state().search());
            assertEquals(4096, viewer.state().visits());
            assertEquals(9_999_999, viewer.navigation().caret().row());
            assertFalse(viewer.search("x".repeat(257), false));
        }
    }

    @Test
    void logicalSearchHonorsGraphemesDoesNotWrapAndReportsActualEndpoints() {
        try (DocumentViewer viewer = new DocumentViewer("\ufeffa\u0301\t界\r\nword word\n")) {
            viewer.update(BOX);
            assertEquals(3, viewer.state().total());
            assertTrue(viewer.search("a", false));
            assertEquals(Search.MISS, viewer.state().search());
            assertTrue(viewer.search("word", false));
            assertEquals(1, viewer.navigation().anchor().row());
            assertEquals(0, viewer.navigation().anchor().column());
            assertEquals(4, viewer.navigation().caret().column());
            assertTrue(viewer.search("word", false));
            assertEquals(5, viewer.navigation().anchor().column());
            assertTrue(viewer.search("word", false));
            assertEquals(Search.MISS, viewer.state().search());
            assertTrue(viewer.search("word", true));
            assertEquals(0, viewer.navigation().anchor().column());
            assertFalse(viewer.search("word\n", false));
            assertEquals(Search.UNSUPPORTED, viewer.state().search());
            assertThrows(IllegalArgumentException.class, () -> new DocumentViewer("a\0b"));
        }
    }

    @Test
    void manualNavigationPausesTailAndExplicitResumeRestoresIt() {
        try (DocumentViewer viewer = new DocumentViewer("first\nsecond\nthird"); Root root = root(viewer)) {
            viewer.update(BOX);
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            viewer.observeViewer(events::add);
            viewer.follow(true);
            assertEquals(2, viewer.navigation().caret().row());
            root.handle(new Screen.Input(Screen.Key.UP));
            assertEquals(Follow.PAUSED, viewer.state().follow());
            assertEquals(1, viewer.navigation().caret().row());
            assertEquals(Observation.Cause.KEYBOARD, events.getLast().cause());
            viewer.follow(true);
            assertEquals(2, viewer.navigation().caret().row());
            viewer.follow(false);
            assertEquals(Follow.OFF, viewer.state().follow());
            assertTrue(events.stream().anyMatch(event -> event.kind() == Kind.FOLLOW
                    && event.before().follow() == Follow.PAUSED && event.after().follow() == Follow.ON));
        }
    }

    @Test
    void emptySourceAndFollowNoOpsDoNotCreateRequests() {
        try (DocumentViewer viewer = new DocumentViewer("")) {
            assertEquals(Read.EMPTY, viewer.state().read());
            assertEquals(0, viewer.state().total());
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            viewer.observeViewer(events::add);
            viewer.cancel();
            viewer.follow(false);
            assertTrue(events.isEmpty());
            assertFalse(viewer.search("absent", false));
            assertEquals(Search.UNSUPPORTED, viewer.state().search());
            viewer.follow(true);
            assertEquals(Follow.ON, viewer.state().follow());
            long requests = viewer.state().requests();
            viewer.follow(true);
            assertEquals(requests, viewer.state().requests());
            assertEquals(Read.EMPTY, viewer.state().read());
        }
    }

    @Test
    void registrationSnapshotsSurviveRemovalAndNestedActionsRemainFifo() {
        try (DocumentViewer viewer = new DocumentViewer("fixture")) {
            ArrayList<String> sequence = new ArrayList<>();
            Observation.Subscription[] removed = new Observation.Subscription[1];
            viewer.observeViewer(event -> {
                sequence.add("first " + event.after().follow());
                if (event.kind() == Kind.FOLLOW && event.after().follow() == Follow.ON) {
                    removed[0].close();
                    viewer.follow(false);
                }
            });
            viewer.observeViewer(event -> {
                throw new IllegalStateException("private");
            });
            removed[0] = viewer.observeViewer(event -> sequence.add("second " + event.after().follow()));
            viewer.follow(true);
            assertEquals(List.of("first ON", "second ON", "first ON", "second ON", "first ON",
                    "second ON", "first OFF"), sequence);
            viewer.refresh();
            assertEquals("first OFF", sequence.getLast());
            int size = sequence.size();
            viewer.close();
            viewer.follow(true);
            assertEquals(size, sequence.size());
            assertEquals(Read.CLOSED, viewer.state().read());
        }
    }

    @Test
    void realFileUsesBoundedPageThenExplicitSearchAndSequentialCheckpoint(@TempDir Path temp) throws IOException {
        Path file = temp.resolve("log");
        Files.writeString(file, "record\n".repeat(200_000) + "needle");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            assertEquals(Read.PENDING, viewer.state().read());
            settle(data, viewer);
            assertEquals(Read.READY, viewer.state().read());
            assertEquals(-1, viewer.state().total());
            assertEquals(64, viewer.state().visits());
            assertTrue(viewer.state().bytes() < Files.size(file));
            DocumentViewer.State initial = viewer.state();
            viewer.observeViewer(event -> {});
            viewer.update(BOX);
            assertEquals(initial, viewer.state());
            viewer.jump(64);
            settle(data, viewer);
            assertEquals(64, viewer.state().first());
            assertEquals(64, viewer.state().visits());
            assertTrue(viewer.search("needle", false));
            settle(data, viewer);
            assertEquals(Search.MATCH, viewer.state().search());
            assertEquals(200_000, viewer.navigation().anchor().row());
            assertEquals(200_001, viewer.state().total());
            assertEquals(Files.size(file), viewer.state().bytes());
            System.out.println("real file first " + initial + " explicit search " + viewer.state());
        }
    }

    @Test
    void utf8AndLineEndingsSurvivePageAndDecoderBoundaries(@TempDir Path temp) throws IOException {
        String first = "\ufeff" + "x".repeat(4093) + "\r\n" + "y".repeat(4093) + "界\r\n";
        Path file = Files.writeString(temp.resolve("unicode"), first + "a\r\n".repeat(62) + "𝄞e\u0301\t界  ");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            assertEquals(64, viewer.state().lines());
            assertEquals(Read.READY, viewer.state().read());
            viewer.jump(63);
            viewer.handle(new Screen.Input(Screen.Key.DOWN));
            settle(data, viewer);
            assertEquals(64, viewer.navigation().caret().row());
            assertEquals(65, viewer.state().total());
            assertTrue(viewer.search("𝄞e\u0301\t界  ", false));
            settle(data, viewer);
            assertEquals(Search.MATCH, viewer.state().search());
            assertEquals(8, viewer.navigation().caret().column());
            viewer.handle(new Screen.Input(Screen.Key.UP));
            settle(data, viewer);
            assertEquals(63, viewer.navigation().caret().row());
            viewer.jump(65);
            assertEquals(Read.UNAVAILABLE, viewer.state().read());
        }
    }

    @Test
    void sourceReplacementDuringSeekCannotRestoreOldPage(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "a\n".repeat(100));
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            viewer.select(0, 0, 0, 1);
            Files.writeString(file, "other");
            viewer.jump(64);
            settle(data, viewer);
            assertEquals(Read.STALE, viewer.state().read());
            assertEquals(0, viewer.state().retained());
            assertEquals(viewer.navigation().anchor(), viewer.navigation().caret());
            assertEquals(2, viewer.state().generation());
            viewer.refresh();
            settle(data, viewer);
            assertEquals(Read.READY, viewer.state().read());
            assertEquals(1, viewer.state().total());
        }
    }

    @Test
    void longFileLineIsPartialAndDoesNotTriggerWholeFileRead(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("long"), "x".repeat(1_000_000) + "\nend");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            assertEquals(Read.PARTIAL, viewer.state().read());
            assertEquals(4096, viewer.state().retained());
            assertTrue(viewer.state().bytes() < 65_536);
            assertTrue(viewer.search("x", false));
            settle(data, viewer);
            assertEquals(Search.UNSUPPORTED, viewer.state().search());
            viewer.jump(1);
            settle(data, viewer);
            assertEquals(Read.READY, viewer.state().read());
            assertEquals(1, viewer.navigation().caret().row());
        }
    }

    @Test
    void fileChangesInvalidateSelectionAndReportGrowthTruncationReplacement(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "one");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            ArrayList<DocumentViewer.Change> changes = new ArrayList<>();
            viewer.observeViewer(changes::add);
            viewer.follow(true);
            settle(data, viewer);
            Files.writeString(file, "\ntwo", StandardOpenOption.APPEND);
            viewer.refresh();
            settle(data, viewer);
            assertEquals(1, viewer.navigation().caret().row());
            assertEquals(2, viewer.state().generation());
            Files.writeString(file, "a");
            viewer.refresh();
            settle(data, viewer);
            assertEquals(0, viewer.navigation().caret().row());
            assertEquals(3, viewer.state().generation());
            Path replacement = Files.writeString(temp.resolve("replacement"), "b");
            Files.move(replacement, file, StandardCopyOption.REPLACE_EXISTING);
            viewer.refresh();
            settle(data, viewer);
            assertEquals(4, viewer.state().generation());
            assertTrue(changes.stream().anyMatch(event -> event.kind() == Kind.GROWTH));
            assertTrue(changes.stream().anyMatch(event -> event.kind() == Kind.TRUNCATED));
            assertTrue(changes.stream().anyMatch(event -> event.kind() == Kind.REPLACED));
            assertTrue(changes.stream().anyMatch(event -> event.cause() == Observation.Cause.BINDING));
        }
    }

    @Test
    void failedSearchAndCancelledTailRetainDistinctDispositions(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "one");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            viewer.follow(true);
            viewer.cancel();
            assertEquals(Follow.PAUSED, viewer.state().follow());
            assertEquals(Read.CANCELLED, viewer.state().read());
            assertEquals(3, viewer.state().retained());
            Files.delete(file);
            assertTrue(viewer.search("one", false));
            settle(data, viewer);
            assertEquals(Read.FAILED, viewer.state().read());
            assertEquals(Search.FAILED, viewer.state().search());
            assertEquals(0, viewer.state().retained());
        }
    }

    @Test
    void cancellationAndScopeRetirementCannotAdoptLatePages(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "a\n".repeat(100_000));
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            viewer.search("absent", false);
            viewer.cancel();
            assertEquals(Read.CANCELLED, viewer.state().read());
            assertEquals(Search.CANCELLED, viewer.state().search());
            viewer.jump(1000);
            data.scope("next");
            assertEquals(Read.STALE, viewer.state().read());
            settle(data, viewer);
            assertEquals(0, viewer.state().retained());
            assertEquals(0, viewer.state().lines());
            viewer.refresh();
            assertEquals(Read.STALE, viewer.state().read());
        }
    }

    @Test
    void malformedEncodingAndInvalidFilesFailWithoutRawDiagnostics(@TempDir Path temp) throws IOException {
        for (byte[] bytes : List.of(new byte[]{(byte) 0xc3}, new byte[]{0}, new byte[]{13, 65})) {
            Path file = Files.write(temp.resolve("invalid"), bytes);
            try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
                settle(data, viewer);
                assertEquals(Read.FAILED, viewer.state().read());
                assertEquals(0, viewer.state().retained());
            }
        }
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, temp)) {
            settle(data, viewer);
            assertEquals(Read.FAILED, viewer.state().read());
            assertThrows(IllegalArgumentException.class,
                    () -> new DocumentViewer(data, temp, temp.resolve("../outside")));
        }
    }

    @Test
    void horizontalNavigationCrossesTheResidentPageAtLogicalBoundaries() {
        try (DocumentViewer viewer = new DocumentViewer("é\n".repeat(80))) {
            viewer.jump(63);
            viewer.handle(new Screen.Input(Screen.Key.END));
            viewer.handle(new Screen.Input(Screen.Key.RIGHT));
            assertEquals(new DocumentSurface.Position(64, 0), viewer.navigation().caret());
            viewer.handle(new Screen.Input(Screen.Key.LEFT));
            assertEquals(new DocumentSurface.Position(63, 1), viewer.navigation().caret());
        }
    }

    @Test
    void progressEventsPrecedeSearchCompletionOnTheOwner(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "a\n".repeat(20000) + "needle");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            viewer.observeViewer(events::add);
            assertTrue(viewer.search("needle", false));
            settle(data, viewer);
            assertEquals(Search.PENDING, events.getFirst().after().search());
            assertEquals(Search.MATCH, events.getLast().after().search());
            assertTrue(events.stream().anyMatch(event -> event.kind() == DocumentViewer.Kind.PROGRESS
                    && event.after().progress() == 8192
                    && event.after().search() == Search.PENDING));
        }
    }

    @Test
    void cachedJumpAndRefreshReportActualReadAndSearchTransitions() {
        try (DocumentViewer viewer = new DocumentViewer("one\ntwo")) {
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            viewer.observeViewer(events::add);
            viewer.jump(-1);
            assertEquals(Read.UNAVAILABLE, events.getLast().after().read());
            viewer.jump(1);
            assertEquals(Read.READY, events.getLast().after().read());
            assertEquals(1, viewer.state().requests());
            assertTrue(viewer.search("two", false));
            assertEquals(Search.MATCH, events.getLast().after().search());
            viewer.refresh();
            assertEquals(Kind.REFRESH, events.getLast().kind());
            assertEquals(Search.NONE, events.getLast().after().search());
            assertEquals(Read.READY, events.getLast().after().read());
            assertEquals(Read.PENDING, events.getLast().before().read());
        }
    }

    @Test
    void scopeRetirementDuringFollowRedactsAndRetiresPendingDemand(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "one");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            viewer.follow(true);
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            viewer.observeViewer(events::add);
            data.scope("next");
            assertEquals(Read.STALE, viewer.state().read());
            viewer.update(BOX);
            assertEquals(Kind.STALE, events.getFirst().kind());
            assertEquals(Follow.ON, events.getFirst().before().follow());
            assertEquals(Follow.OFF, events.getFirst().after().follow());
            assertEquals(0, events.getFirst().after().retained());
            viewer.refresh();
            viewer.update(BOX);
            assertEquals(1, events.size());
        }
    }

    @Test
    void pendingTailRefreshSupersedesWithoutPausing(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "one\ntwo");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            viewer.follow(true);
            ArrayList<DocumentViewer.Change> events = new ArrayList<>();
            viewer.observeViewer(events::add);
            viewer.refresh();
            assertEquals(Read.CANCELLED, events.getFirst().after().read());
            assertEquals(Follow.ON, events.getFirst().after().follow());
            assertEquals(Read.PENDING, events.get(1).after().read());
            assertEquals(Kind.REFRESH, events.get(1).kind());
            settle(data, viewer);
            assertEquals(Follow.ON, viewer.state().follow());
            assertEquals(1, viewer.navigation().caret().row());
        }
    }

    @Test
    void retirementClearsEveryReachableReadState(@TempDir Path temp) throws IOException {
        DocumentViewer unavailable = new DocumentViewer("one");
        unavailable.jump(-1);
        DocumentViewer failed = new DocumentViewer("a\rb");
        DocumentViewer partial = new DocumentViewer("x".repeat(4097));
        DocumentViewer empty = new DocumentViewer("");
        DocumentViewer ready = new DocumentViewer("ready");
        Path file = Files.writeString(temp.resolve("log"), "one\ntwo");
        try (Resources data = new Resources("fixture")) {
            DocumentViewer cancelled = new DocumentViewer(data, file);
            settle(data, cancelled);
            cancelled.search("two", false);
            cancelled.cancel();
            DocumentViewer pending = new DocumentViewer(data, file);
            DocumentViewer stale = new DocumentViewer(data, file);
            settle(data, stale);
            List<DocumentViewer> views = List.of(empty, partial, failed, cancelled, unavailable, ready, pending);
            assertEquals(List.of(Read.EMPTY, Read.PARTIAL, Read.FAILED, Read.CANCELLED, Read.UNAVAILABLE,
                    Read.READY, Read.PENDING), views.stream().map(v -> v.state().read()).toList());
            for (DocumentViewer view : views) {
                ArrayList<DocumentViewer.Change> changes = new ArrayList<>();
                view.observeViewer(changes::add);
                view.close();
                view.close();
                view.update(BOX);
                assertTrue(changes.isEmpty());
                assertEquals(Read.CLOSED, view.state().read());
                assertEquals(0, view.state().retained());
                assertEquals(Follow.OFF, view.state().follow());
                assertEquals(Search.NONE, view.state().search());
                assertThrows(IllegalStateException.class, () -> view.observeViewer(changes::add));
            }
            data.scope("other");
            stale.update(BOX);
            assertEquals(Read.STALE, stale.state().read());
            stale.close();
            assertEquals(Read.CLOSED, stale.state().read());
        }
    }

    @Test
    void retriesKeepOrderAcrossCancellationAndReplacement(@TempDir Path temp) throws IOException {
        Path file = Files.writeString(temp.resolve("log"), "one\ntwo");
        try (Resources data = new Resources("fixture"); DocumentViewer viewer = new DocumentViewer(data, file)) {
            settle(data, viewer);
            ArrayList<DocumentViewer.Change> changes = new ArrayList<>();
            viewer.observeViewer(changes::add);
            assertFalse(viewer.search("", false));
            assertEquals(Search.UNSUPPORTED, changes.getLast().after().search());
            assertTrue(viewer.search("absent", false));
            settle(data, viewer);
            assertEquals(Search.MISS, changes.getLast().after().search());
            assertTrue(viewer.search("two", false));
            viewer.cancel();
            assertEquals(Search.CANCELLED, changes.getLast().after().search());
            assertTrue(viewer.search("two", false));
            settle(data, viewer);
            assertEquals(Search.MATCH, changes.getLast().after().search());
            assertTrue(viewer.search("one", true));
            settle(data, viewer);
            assertEquals(Search.MATCH, changes.getLast().after().search());
            Files.writeString(file, "replacement");
            assertTrue(viewer.search("two", false));
            settle(data, viewer);
            assertEquals(Search.FAILED, changes.getLast().after().search());
            assertEquals(Read.STALE, changes.getLast().after().read());
            assertEquals(0, viewer.state().retained());
            viewer.refresh();
            settle(data, viewer);
            assertEquals(Search.NONE, viewer.state().search());
            assertEquals(Read.READY, viewer.state().read());
            assertEquals(0, viewer.navigation().caret().column());
        }
    }
}
