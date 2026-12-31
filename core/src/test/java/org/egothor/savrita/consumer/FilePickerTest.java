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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.FilePicker;
import org.egothor.savrita.ui.FilePicker.Entry;
import org.egothor.savrita.ui.FilePicker.Kind;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FilePickerTest {
    private static final Rect BOX = new Rect(0, 0, 40, 4);
    private static final List<Entry> FILES = List.of(new Entry("Reports", "folder", true),
            new Entry("Daily", "day", false), new Entry("Weekly", "week", false));

    private static void drain(Resources data, FilePicker picker) {
        long deadline = System.nanoTime() + 2_000_000_000L;
        do {
            data.advance();
            picker.update(BOX);
            assertTrue(System.nanoTime() < deadline, "Directory work did not finish");
        } while (data.metrics().active() + data.metrics().pending() > 0);
    }

    private static Frame paint(Root root, boolean ascii, Palette palette) {
        Screen.Profile profile = new Screen.Profile(40, 4, ascii, palette);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, BOX);
        return frame;
    }

    @Test
    void streamedAdaptersShareTheFinitePolicyAndSortWithoutRereading() {
        AtomicInteger calls = new AtomicInteger();
        FilePicker.DirectorySource entries = (key, context, publish) -> {
            calls.incrementAndGet();
            FILES.forEach(publish);
        };
        FilePicker.MetadataSource metadata = (key, context, publish) ->
                entries.enumerate(key, context, entry -> publish.accept(new FilePicker.Metadata(entry, null, null)));
        FilePicker.Options options = FilePicker.Options.defaults();
        assertThrows(IllegalArgumentException.class,
                () -> new FilePicker.Options(null, options.limits(), Duration.ZERO));
        try (Resources data = new Resources("fixture");
             FilePicker plain = FilePicker.progressive(data, "root", "Documents", entries, ignored -> {})) {
            drain(data, plain);
            assertEquals(FILES.size(), plain.listing().found());
            try (FilePicker picker = FilePicker.browse(data, "root", "Documents",
                    (key, context, publish) -> metadata.enumerate(key, context, publish), options, ignored -> {})) {
                ArrayList<FilePicker.ListingChange> changes = new ArrayList<>();
                picker.observeListing(changes::add);
                drain(data, picker);
                picker.presentation(FilePicker.Presentation.DETAILS);
                picker.sort(FilePicker.Column.NAME, true);
                drain(data, picker);
                assertEquals(2, calls.get());
                assertEquals(FilePicker.Presentation.DETAILS, picker.listing().presentation());
                assertTrue(picker.listing().descending());
                assertTrue(changes.stream().anyMatch(change -> change.kind() == Kind.SORT));
            }
        }
    }

    @Test
    void refreshingACachedListKeepsCancellationAndFailureObservable() {
        AtomicInteger requests = new AtomicInteger();
        CompletableFuture<List<Entry>> gate = new CompletableFuture<List<Entry>>();
        ArrayList<FilePicker.Change> changes = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 int turn = requests.incrementAndGet();
                 if (turn == 2) {
                     return Source.Work.direct(gate);
                 }
                 if (turn == 3) {
                     throw new Source.Failure(Resources.Problem.UNAVAILABLE);
                 }
                 return Source.Work.direct(CompletableFuture.completedFuture(FILES));
             }, ignored -> fail("Stale selection"))) {
            drain(data, picker);
            picker.observe(changes::add);
            picker.refresh();
            long deadline = System.nanoTime() + 2_000_000_000L;
            while (requests.get() < 2) {
                data.advance();
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            picker.update(BOX);
            assertEquals(FilePicker.Status.LOADING, picker.state().status());
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            picker.cancel();
            assertEquals(FilePicker.Status.STALE, picker.state().status());
            gate.complete(FILES);
            drain(data, picker);
            assertEquals(FilePicker.Status.STALE, picker.state().status());
            picker.refresh();
            drain(data, picker);
            assertEquals(FilePicker.Status.STALE, picker.state().status());
            assertEquals(FilePicker.Kind.FAILED, changes.get(changes.size() - 2).kind());
            assertEquals(FilePicker.Kind.LISTING, changes.getLast().kind());
            picker.refresh();
            drain(data, picker);
            assertEquals(FilePicker.Status.READY, picker.state().status());
        }
    }

    @Test
    void viewportReportsAdoptionAndScrollingWithoutRetrievalOrRetiredEvents() {
        AtomicInteger requests = new AtomicInteger();
        ArrayList<Observation.ListViewportChange> changes = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 requests.incrementAndGet();
                 return Source.Work.direct(CompletableFuture.completedFuture(FILES));
             }, item -> fail("Unexpected acceptance"))) {
            drain(data, picker);
            try (Observation.Subscription _ = picker.observeViewport(changes::add)) {
                picker.update(BOX);
                assertTrue(changes.isEmpty());
                Rect small = new Rect(0, 0, 40, 2);
                picker.update(small);
                picker.handle(new Screen.Input(Screen.Key.END));
                picker.update(small);
                picker.update(small);
                assertEquals(2, changes.size());
                assertEquals(2, changes.getLast().after().first());
                assertEquals(1, changes.getLast().after().capacity());
                assertEquals(3, changes.getLast().after().count());
                data.scope("new");
                picker.update(BOX);
                assertEquals(2, changes.size());
                assertEquals(1, requests.get());
            }
        }
    }

    @Test
    void parentRowNavigatesByKeyboardAndPointerWithoutAcceptingOrFetchingOnPaint() {
        ArrayList<String> requests = new ArrayList<>();
        ArrayList<Entry> accepted = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", "Documents", (query, context) -> {
                 requests.add(query);
                 return Source.Work.direct(CompletableFuture.completedFuture(query.equals("root")
                         ? FILES : List.of(new Entry("Old", "old", false))));
             }, accepted::add);
             Root root = new Root(Node.leaf("files", picker), "files", 1, 1, Theme.modernDark())) {
            root.glyphs(GlyphSet.MODERN);
            drain(data, picker);
            Frame home = paint(root, false, Palette.RGB);
            assertTrue(home.row(0).startsWith("Documents"));
            assertFalse(home.row(1).contains(".."));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            drain(data, picker);
            Frame frame = paint(root, false, Palette.RGB);
            assertTrue(frame.row(0).contains("Reports"));
            assertTrue(frame.row(1).contains("..  Backspace up"));
            assertEquals("old", picker.state().highlighted());
            assertEquals(List.of("root", "folder"), requests);
            root.handle(new Screen.Input(Screen.Key.HOME));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            drain(data, picker);
            assertEquals("root", picker.state().directory());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            drain(data, picker);
            assertTrue(paint(root, true, Palette.MONO).row(1).contains(".."));
            root.click(2, 1);
            drain(data, picker);
            assertEquals(List.of("root", "folder", "root", "folder", "root"), requests);
            assertTrue(accepted.isEmpty());
            assertNull(picker.state().committed());
            assertFalse(picker.handle(new Screen.Input(Screen.Key.BACKSPACE)));
        }
    }

    @Test
    void emptyChildKeepsOnlyTheParentAndRetiredScopeCannotNavigate() {
        AtomicInteger requests = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 requests.incrementAndGet();
                 return Source.Work.direct(CompletableFuture.completedFuture(query.equals("root") ? FILES : List.of()));
             }, item -> fail("Parent accepted as file"))) {
            drain(data, picker);
            picker.handle(new Screen.Input(Screen.Key.ENTER));
            drain(data, picker);
            assertEquals(FilePicker.Status.EMPTY, picker.state().status());
            assertTrue(picker.hit(1, 0));
            drain(data, picker);
            picker.handle(new Screen.Input(Screen.Key.ENTER));
            drain(data, picker);
            data.scope("other");
            assertFalse(picker.hit(1, 0));
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            assertEquals(4, requests.get());
        }
    }

    @Test
    void onlyAcceptedFilesUpdateCommittedStatus() {
        AtomicInteger requests = new AtomicInteger();
        ArrayList<Entry> chosen = new ArrayList<>();
        ArrayList<FilePicker.Change> changes = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 requests.incrementAndGet();
                 return Source.Work.direct(CompletableFuture.completedFuture(FILES));
             }, chosen::add)) {
            Consumer<FilePicker.Change> listener = changes::add;
            picker.observe(listener);
            picker.observe(listener);
            assertTrue(changes.isEmpty());
            drain(data, picker);
            assertEquals(List.of(Kind.RESOLVED, Kind.LISTING, Kind.HIGHLIGHT),
                    changes.stream().map(FilePicker.Change::kind).toList());
            assertEquals("folder", picker.state().highlighted());
            assertNull(picker.state().committed());
            changes.clear();
            picker.handle(new Screen.Input(Screen.Key.HOME));
            picker.update(BOX);
            assertTrue(changes.isEmpty());
            picker.handle(new Screen.Input(Screen.Key.DOWN));
            assertTrue(chosen.isEmpty());
            assertNull(picker.state().committed());
            picker.handle(new Screen.Input(Screen.Key.ENTER));
            picker.handle(new Screen.Input(Screen.Key.END));
            assertEquals("day", picker.state().committed());
            assertEquals("week", picker.state().highlighted());
            assertTrue(picker.hit(2, 1));
            assertEquals(List.of(FILES.get(1), FILES.get(1)), chosen);
            assertEquals(List.of(Kind.HIGHLIGHT, Kind.SELECTED, Kind.HIGHLIGHT, Kind.HIGHLIGHT, Kind.SELECTED),
                    changes.stream().map(FilePicker.Change::kind).toList());
            assertEquals(Observation.Cause.KEYBOARD, changes.getFirst().cause());
            assertEquals(Observation.Cause.POINTER, changes.getLast().cause());
            assertEquals(1, requests.get());
        }
    }

    @Test
    void retiredDirectoryNeverResolvesAfterBackNavigation() {
        CompletableFuture<List<Entry>> child = new CompletableFuture<List<Entry>>();
        CompletableFuture<Long> started = new CompletableFuture<Long>();
        ArrayList<FilePicker.Change> changes = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 if (query.equals("folder")) {
                     started.complete(context.generation());
                     return Source.Work.direct(child);
                 }
                 return Source.Work.direct(CompletableFuture.completedFuture(FILES));
             }, file -> fail("Unexpected selection"))) {
            drain(data, picker);
            picker.observe(changes::add);
            assertTrue(picker.hit(1, 0));
            assertEquals(Kind.REQUESTED, changes.getFirst().kind());
            assertEquals(FilePicker.Status.LOADING, picker.state().status());
            assertEquals(started.orTimeout(2, TimeUnit.SECONDS).join(), picker.state().generation());
            assertFalse(picker.hit(2, 0));
            assertTrue(picker.handle(new Screen.Input(Screen.Key.BACKSPACE)));
            child.complete(List.of(new Entry("Retired", "old", false)));
            drain(data, picker);
            assertEquals("root", picker.state().directory());
            assertEquals("folder", picker.state().highlighted());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.RESOLVED).count());
            assertEquals(0, changes.stream().filter(c -> c.kind() == Kind.FAILED).count());
            assertTrue(changes.stream().noneMatch(c -> "old".equals(c.after().highlighted())));
        }
    }

    @Test
    void emptyOversizedAndFailedListingsEachReportOnlyTheActualOutcome() {
        for (int size : List.of(0, 256, 257, -1)) {
            ArrayList<FilePicker.Change> changes = new ArrayList<>();
            try (Resources data = new Resources("fixture");
                 FilePicker picker = new FilePicker(data, "root", (query, context) ->
                         Source.Work.direct(size < 0 ? CompletableFuture.failedFuture(new IllegalStateException("private"))
                                 : CompletableFuture.completedFuture(Collections.nCopies(size, FILES.getFirst()))),
                         file -> fail("Unexpected selection"))) {
                picker.observe(changes::add);
                drain(data, picker);
                assertEquals(size < 0 ? Kind.FAILED : Kind.RESOLVED,
                    changes.stream().filter(c -> c.kind() == Kind.FAILED || c.kind() == Kind.RESOLVED)
                            .findFirst().orElseThrow().kind());
                assertEquals(switch (size) {
                    case 0 -> FilePicker.Status.EMPTY;
                    case 256 -> FilePicker.Status.READY;
                    case 257 -> FilePicker.Status.READY;
                    default -> FilePicker.Status.FAILED;
                }, picker.state().status());
                if (size != 257) {
                    assertEquals(size == 256 ? 3 : 2, changes.size());
                } else {
                    assertEquals(257, picker.discovered());
                    assertTrue(changes.stream().anyMatch(c -> c.kind() == Kind.PROGRESS));
                }
                assertFalse(changes.toString().contains("private"));
                if (size <= 0) {
                    assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
                    assertFalse(picker.hit(1, 0));
                }
            }
        }
    }

    @Test
    void failedCallbackPropagatesWithoutCommittingAFile() {
        ArrayList<FilePicker.Change> changes = new ArrayList<>();
        IllegalStateException failure = new IllegalStateException("accept");
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) ->
                     Source.Work.direct(CompletableFuture.completedFuture(FILES)), file -> { throw failure; })) {
            drain(data, picker);
            picker.observe(changes::add);
            assertSame(failure, assertThrows(IllegalStateException.class, () -> picker.hit(2, 0)));
            assertEquals(Kind.ACCEPT_FAILED, changes.getLast().kind());
            assertNull(picker.state().committed());
        }
    }

    @Test
    void nestedObserverNavigationIsOrderedAndRetiredOnClose() {
        ArrayList<String> changes = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) ->
                     Source.Work.direct(CompletableFuture.completedFuture(FILES)), file -> fail("Unexpected selection"))) {
            drain(data, picker);
            picker.observe(change -> {
                changes.add("first " + change.after().highlighted());
                if ("day".equals(change.after().highlighted())) {
                    picker.handle(new Screen.Input(Screen.Key.DOWN));
                }
            });
            picker.observe(change -> changes.add("second " + change.after().highlighted()));
            picker.handle(new Screen.Input(Screen.Key.DOWN));
            assertEquals(List.of("first day", "second day", "first week", "second week"), changes);
            picker.close();
            assertFalse(picker.handle(new Screen.Input(Screen.Key.UP)));
            assertThrows(IllegalStateException.class, () -> picker.observe(change -> fail("Closed scope")));
        }
    }

    @Test
    void scopeLossDuringAdoptionSuppressesRemainingOldIdentities() {
        ArrayList<Kind> delivered = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) ->
                     Source.Work.direct(CompletableFuture.completedFuture(FILES)), file -> fail("Unexpected selection"))) {
            picker.observe(change -> {
                delivered.add(change.kind());
                data.scope("other");
            });
            picker.observe(change -> delivered.add(change.kind()));
            drain(data, picker);
            assertEquals(List.of(Kind.RESOLVED), delivered);
            assertNull(picker.state().directory());
            assertNull(picker.state().highlighted());
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
        }
    }

    @Test
    void directoryDepthIsBoundedAndBackspaceUsesOnlyKnownParents() {
        AtomicInteger requests = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 int number = requests.incrementAndGet();
                 return Source.Work.direct(CompletableFuture.completedFuture(
                         List.of(new Entry("Folder " + number, "id" + number, true))));
             }, file -> fail("Unexpected selection"))) {
            drain(data, picker);
            for (int i = 0; i < 16; i++) {
                assertTrue(picker.handle(new Screen.Input(Screen.Key.ENTER)));
                drain(data, picker);
            }
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            assertEquals(17, requests.get());
            assertTrue(picker.handle(new Screen.Input(Screen.Key.BACKSPACE)));
            drain(data, picker);
            assertEquals("id15", picker.state().directory());
        }
    }

    @Test
    void statusPaintAndGlyphChangesDoNotRequestOrCommitFiles() {
        AtomicInteger requests = new AtomicInteger();
        ArrayList<FilePicker.Change> changes = new ArrayList<>();
        String[] chosen = {"None"};
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "root", (query, context) -> {
                 requests.incrementAndGet();
                 return Source.Work.direct(CompletableFuture.completedFuture(FILES));
             }, file -> chosen[0] = file.name());
             Root root = new Root(Node.rows("browser", Node.leaf("files", picker),
                     Node.leaf("status", Controls.status(() -> chosen[0])).size(1, 1, 0)),
                     "files", 1, 1, Theme.modernDark())) {
            drain(data, picker);
            root.glyphs(GlyphSet.MODERN);
            picker.observe(changes::add);
            Frame frame = paint(root, false, Palette.RGB);
            assertTrue(frame.row(3).contains("Status: None"));
            assertTrue(picker.hit(2, 0));
            picker.handle(new Screen.Input(Screen.Key.UP));
            int count = changes.size();
            for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
                root.theme(theme);
                frame = paint(root, false, Palette.RGB);
                assertTrue(frame.row(1).contains("▸ Reports"), frame.row(1));
                assertTrue(frame.row(2).contains("✓ • Daily"), frame.row(2));
                assertNotEquals(frame.ink(1, 1).background(), frame.ink(1, 2).background());
                assertTrue(frame.row(3).contains("Status: Daily"));
            }
            frame = paint(root, true, Palette.MONO);
            assertTrue(frame.row(1).contains("+ Reports"), frame.row(1));
            assertTrue(frame.row(2).contains("* . Daily"), frame.row(2));
            root.enabled("files", false);
            frame = paint(root, true, Palette.MONO);
            assertTrue(frame.row(1).startsWith("-"), frame.row(1));
            root.enabled("files", true);
            root.glyphs(GlyphSet.LEGACY);
            frame = paint(root, false, Palette.RGB);
            assertTrue(frame.row(1).startsWith(">/ Reports"), frame.row(1));
            assertEquals(count, changes.size());
            assertEquals(1, requests.get());
            assertEquals("files", changes.getFirst().target().id());
            data.scope("other");
            assertNull(picker.state().committed());
            assertNull(picker.state().highlighted());
            assertFalse(picker.hit(2, 0));
        }
    }

    @Test
    void staleDirectoryCannotActivateAfterScopeChange() {
        ArrayList<FilePicker.Entry> selected = new ArrayList<>();
        try (Resources data = new Resources("fixture");
             FilePicker picker = new FilePicker(data, "Reports", (query, context) ->
                     Source.Work.direct(CompletableFuture.completedFuture(
                             List.of(new FilePicker.Entry("Daily", "report", false)))), selected::add)) {
            picker.update(new Rect(0, 0, 24, 4));
            picker.update(new Rect(0, 0, 24, 1));
            picker.update(new Rect(0, 0, 24, 0));
            picker.update(new Rect(0, 0, 24, 4));
            data.scope("other");
            picker.update(new Rect(0, 0, 24, 4));
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            assertTrue(selected.isEmpty());
            assertThrows(IllegalArgumentException.class, () -> new FilePicker.Entry("", "report", false));
        }
    }

    @Test
    void closingInAcceptancePreservesDeliveryForTheRestoredScope() {
        for (boolean mouse : List.of(false, true)) {
            try (Resources data = new Resources("fixture");
                 Root root = new Root(Node.leaf("base", Controls.input("Base")),
                         "base", 1, 1, Theme.modernDark())) {
                ArrayList<Observation.ScopeChange> scopes = new ArrayList<>();
                root.observeScope(scopes::add);
                FilePicker picker = new FilePicker(data, "Reports", (key, context) -> Source.Work.direct(
                        CompletableFuture.completedFuture(List.of(new FilePicker.Entry("Daily", "d", false)))),
                        file -> root.dismiss());
                root.show(Node.leaf("picker", picker));
                root.update(new Rect(0, 0, 24, 6), Palette.RGB);
                drain(data, picker);
                root.handle(mouse ? new Screen.Input(Screen.Key.CLICK, 1, 1) : new Screen.Input(Screen.Key.ENTER));
                assertEquals("base", root.focused());
                assertEquals(2, scopes.size());
                assertEquals(root.activeScope(), scopes.getLast().current());
            }
        }
    }
}
