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

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Virtual;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(8)
class VirtualTest {
    private static final Rect BOX = new Rect(0, 0, 40, 21);
    private static final Theme PLAIN = new Theme("split { separation: none }");

    private static class Generated implements PageSource {
        final long size;
        final ConcurrentLinkedQueue<Long> offsets = new ConcurrentLinkedQueue<>();
        final AtomicInteger generated = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();

        Generated(long size) {
            this.size = size;
        }

        @Override
        public Capabilities capabilities() {
            return new Capabilities(true, true, false, true, true, true);
        }

        @Override
        public Work<Page> load(Request request, Context context) {
            offsets.add(request.offset());
            peak.accumulateAndGet(request.limit(), Math::max);
            ArrayList<PageSource.Entry> rows = new ArrayList<>();
            for (long i = request.offset(); i < Math.min(size, request.offset() + request.limit()); i++) {
                long n = request.query().equals("reverse") ? size - i - 1 : i;
                rows.add(new Entry("K" + n, List.of("K" + n, "Item " + n)));
                generated.incrementAndGet();
            }
            return Work.direct(CompletableFuture.completedFuture(new Page(rows, OptionalLong.of(size), null, null)));
        }
    }

    private static void drain(Resources data, Virtual... views) {
        do {
            data.advance();
            for (Virtual view : views) {
                view.update(BOX);
            }
        } while (data.metrics().active() + data.metrics().pending() > 0);
    }

    private static Frame paint(Root root, int height) {
        Frame frame = new Frame(new Screen.Profile(80, height, true));
        Rect box = new Rect(0, 0, 80, height);
        root.update(box, frame.profile().palette());
        root.paint(frame, box);
        return frame;
    }

    @Test
    void emptyAndPartialPagesKeepNeutralSurfacesAfterResize() {
        for (int count : List.of(0, 3)) {
            try (Resources data = new Resources("scope")) {
                Generated source = new Generated(count);
                Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
                Node region = Node.leaf("list", view).style("surface", "info");
                try (Root root = new Root(region, "list", 1, 1, Theme.modernDark())) {
                    root.glyphs(GlyphSet.MODERN);
                    drain(data, view);
                    for (int height : List.of(21, 5, 24)) {
                        Screen.Profile profile = new Screen.Profile(40, height, false, Palette.RGB);
                        root.updateProfile(profile);
                        Frame frame = new Frame(profile);
                        root.paint(frame, new Rect(0, 0, 40, height));
                        for (int y = count + 1; y < height; y++) {
                            assertTrue(frame.row(y).isBlank(), frame.row(y));
                            assertEquals(0x1d2e3d, frame.ink(5, y).background());
                            assertEquals(0, frame.ink(5, y).attributes());
                        }
                        if (count != 0) {
                            assertTrue(view.select());
                            assertEquals(0, frame.ink(5, 1).attributes() & 2);
                            assertEquals(height == 21 ? 0x654516 : 0x135d53, frame.ink(5, 1).background());
                        }
                    }
                    assertEquals(1, source.offsets.size());
                    if (count != 0) {
                        root.enabled("list", false);
                        Screen.Profile profile = new Screen.Profile(40, 24, false, Palette.RGB);
                        root.updateProfile(profile);
                        Frame frame = new Frame(profile);
                        root.paint(frame, new Rect(0, 0, 40, 24));
                        assertEquals(0x303943, frame.ink(5, 1).background());
                        assertEquals(0, frame.ink(5, 1).attributes() & 2);
                    }
                }
            }
        }
    }

    @Test
    void cursorMovementPaintsOnlyTwoRowsAndDoesNotPollTheNeighbor() throws Exception {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(1000);
            Virtual list = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            AtomicInteger reads = new AtomicInteger();
            Node tree = Node.columns("tree", Node.leaf("list", list),
                    Node.leaf("other", Controls.text(() -> "Read " + reads.incrementAndGet())));
            Screen.Profile profile = new Screen.Profile(80, 21, true);
            try (Screen screen = new Screen() {
                @Override
                public Profile profile() {
                    return profile;
                }
                @Override
                public Input read() {
                    return new Input(Key.QUIT);
                }
                @Override
                public void write(Frame.Run run) {}
                @Override
                public void flush() {}
                @Override
                public void close() {}
            };
                 Root root = new Root(tree, "list", 1, 1, PLAIN)) {
                Renderer renderer = new Renderer(screen);
                root.update(new Rect(0, 0, 80, 21), profile.palette());
                drain(data, list);
                renderer.present(paint(root, 21));
                long before = list.visits();
                long demands = list.demands();
                root.handle(new Screen.Input(Screen.Key.DOWN));
                root.update(new Rect(0, 0, 80, 21), profile.palette());
                Frame frame = renderer.nextFrame(profile);
                root.paint(frame, new Rect(0, 0, 80, 21));
                renderer.present(frame);
                assertEquals(2, list.visits() - before);
                assertEquals(1, reads.get());
                assertEquals(demands, list.demands());
                assertTrue(frame.row(2).startsWith(">"));
                assertTrue(frame.row(0).contains("1/1000"));
                assertTrue(frame.row(0).contains("Read 1"));
                for (int i = 0; i < 19; i++) {
                    root.handle(new Screen.Input(Screen.Key.DOWN));
                    root.update(new Rect(0, 0, 80, 21), profile.palette());
                    frame = renderer.nextFrame(profile);
                    root.paint(frame, new Rect(0, 0, 80, 21));
                    renderer.present(frame);
                }
                assertEquals(1, reads.get());
                assertTrue(frame.row(1).contains("K1"));
                assertTrue(frame.row(20).contains("K20"));
            }
        }
    }

    @Test
    void observingRetainedPagesPreservesLargeViewportDemandAndKeyResolution() {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(10_000_000L);
            Virtual.Selection selection = new Virtual.Selection(data);
            Virtual view = new Virtual(data, source, "", selection, Virtual.Mode.LIST);
            view.update(BOX);
            drain(data, view);
            assertTrue(view.seek(9_999_968L));
            drain(data, view);
            Resources.PageMetrics metrics = data.pageMetrics();
            long demands = view.demands();
            long generation = view.position().generation();
            assertEquals(OptionalLong.of(10_000_000L), view.position().total());
            AtomicInteger notifications = new AtomicInteger();
            Observation.Subscription observer = view.observe(change -> notifications.incrementAndGet());
            assertEquals(0, notifications.get());
            assertTrue(view.select());
            assertEquals(1, notifications.get());
            assertTrue(view.position().canTarget());
            assertTrue(view.handle(new Screen.Input(Screen.Key.DOWN)));
            assertEquals(2, notifications.get());
            assertEquals(generation, view.position().generation());
            assertEquals(metrics, data.pageMetrics());
            assertEquals(demands, view.demands());
            observer.close();
            selection.clear();
            assertEquals(2, notifications.get());
            view.close();
        }
    }

    @Test
    void boundedDirectAccessAtBothCardinalities() {
        for (long size : List.of(1_000_000L, 10_000_000L)) {
            try (Resources data = new Resources("scope")) {
                Generated source = new Generated(size);
                Generated other = new Generated(size);
                Virtual.Selection key = new Virtual.Selection(data);
                Virtual table = new Virtual(data, source, "", key, Virtual.Mode.TABLE, 10, 16);
                Virtual list = new Virtual(data, other, "", key, Virtual.Mode.LIST);
                try (Root root = new Root(Node.columns("app", Node.leaf("table", table),
                        Node.leaf("list", list)), "table", 10, 2, PLAIN)) {
                    int active = 0;
                    int pending = 0;
                    int charged = 0;
                    int entries = 0;
                    int inflight = 0;
                    for (int step = 0; step < 3; step++) {
                        int height = step == 2 ? 150 : 21;
                        if (step == 1) {
                            assertTrue(table.seek(size - 7));
                            assertTrue(list.seek(size - 7));
                        } else if (step == 2) {
                            assertTrue(table.seek(32));
                            assertTrue(list.seek(32));
                        }
                        while (true) {
                            paint(root, height);
                            Resources.PageMetrics counts = data.pageMetrics();
                            Resources.Metrics jobs = data.metrics();
                            charged = Math.max(charged, counts.charged());
                            entries = Math.max(entries, counts.entries());
                            inflight = Math.max(inflight, counts.active() + counts.pending());
                            active = Math.max(active, jobs.active());
                            pending = Math.max(pending, jobs.pending());
                            assertTrue(counts.charged() <= 6);
                            assertTrue(counts.entries() <= 96);
                            assertEquals(0, counts.stale());
                            assertTrue(jobs.active() <= 2 && jobs.pending() <= 4);
                            if (jobs.active() + jobs.pending() == 0) {
                                break;
                            }
                            data.advance();
                        }
                        Frame frame = paint(root, height);
                        if (step == 1) {
                            assertTrue(frame.row(1).contains("K" + (size - 7)));
                            assertEquals(32, data.pageMetrics().entries());
                            root.handle(new Screen.Input(Screen.Key.CLICK, 1, 1));
                            assertNotNull(table.selected());
                            assertEquals(list.selected(), table.selected());
                            root.handle(new Screen.Input(Screen.Key.CLICK, 42, 2));
                            assertEquals("K" + (size - 6), key.key());
                            assertEquals("list", root.focused());
                        }
                        Resources.PageMetrics before = data.pageMetrics();
                        long demand = table.demands() + list.demands();
                        for (int i = 0; i < 12; i++) {
                            root.theme(i % 2 == 0 ? new Theme("surface { color: #ffffff }") : PLAIN);
                            paint(root, height);
                            assertFalse(data.advance());
                        }
                        assertEquals(before, data.pageMetrics());
                        assertEquals(demand, table.demands() + list.demands());
                    }
                    assertTrue(table.status().contains("Window"));
                    assertEquals(6, charged);
                    assertEquals(96, entries);
                    assertEquals(16, source.peak.get());
                    assertEquals(16, other.peak.get());
                    assertEquals(12, source.offsets.size() + other.offsets.size());
                    assertEquals(192, source.generated.get() + other.generated.get());
                    assertEquals(192, data.pageMetrics().validated());
                    assertEquals(12, data.pageMetrics().admitted());
                    assertTrue(source.offsets.contains(size - 16));
                    assertTrue(other.offsets.contains(size - 16));
                    System.out.printf("N=%d table=%s list=%s generated=%d metrics=%s peak charged=%d entries=%d"
                            + " inFlight=%d active=%d pending=%d demands=%d visits=%d repeated=0%n",
                            size, source.offsets, other.offsets, source.generated.get() + other.generated.get(),
                            data.pageMetrics(), charged, entries, inflight, active, pending,
                            table.demands() + list.demands(), table.visits() + list.visits());
                }
            }
        }
    }

    @Test
    void indexedKeysUseKnownBoundsWithoutScanning() {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(100);
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            try (Root root = new Root(Node.leaf("list", view), "list", 10, 2, PLAIN)) {
                paint(root, 21);
                drain(data, view);
                assertTrue(view.handle(new Screen.Input(Screen.Key.END)));
                drain(data, view);
                assertTrue(paint(root, 21).row(20).contains("K99"));
                assertTrue(view.handle(new Screen.Input(Screen.Key.HOME)));
                drain(data, view);
                assertTrue(paint(root, 21).row(1).contains("K0"));
                assertTrue(view.handle(new Screen.Input(Screen.Key.PAGE_DOWN)));
                drain(data, view);
                assertTrue(paint(root, 21).row(1).contains("K16"));
                assertTrue(view.handle(new Screen.Input(Screen.Key.PAGE_UP)));
                assertFalse(view.handle(new Screen.Input(Screen.Key.PAGE_UP)));
            }
        }
    }

    @Test
    void partialFinalResponsesAtBothCardinalities() {
        for (long size : List.of(1_000_000L, 10_000_000L)) {
            try (Resources data = new Resources("scope")) {
                Generated source = new Generated(size);
                try (Resources.PageLease lease = data.page(source, new PageSource.Request("", null, size - 7, null, 16))) {
                    while (data.metrics().active() != 0) {
                        data.advance();
                    }
                    assertEquals(7, lease.snapshot().value().entries().size());
                    assertEquals("K" + (size - 1), lease.snapshot().value().entries().getLast().key());
                    assertEquals(List.of(size - 7), List.copyOf(source.offsets));
                    assertEquals(7, source.generated.get());
                    assertEquals(7, data.pageMetrics().validated());
                    System.out.printf("Partial N=%d offsets=%s generated=%d %s%n",
                            size, source.offsets, source.generated.get(), data.pageMetrics());
                }
            }
        }
    }
    @Test
    void stableSelectionAndGuardedTargets() {
        try (Resources data = new Resources("scope")) {
            Virtual.Selection key = new Virtual.Selection(data);
            Generated source = new Generated(16);
            Virtual view = new Virtual(data, source, "", key, Virtual.Mode.LIST);
            view.update(BOX);
            drain(data, view);
            assertTrue(view.hit(2, 0));
            assertTrue(view.canSeek());
            assertTrue(view.canEnd());
            assertTrue(view.canTarget());
            assertFalse(view.canPrevious());
            assertFalse(view.canNext());
            assertEquals("K1", key.key());
            Resources.Target target = view.target("save");
            assertTrue(view.hit(3, 0));
            Resources.Mutation action = data.mutate(target, false, (k, ctx) -> {
                assertEquals("K1", k);
                return PageSource.Work.direct(CompletableFuture.completedFuture(Resources.Outcome.SUCCEEDED));
            });
            drain(data, view);
            assertEquals(Resources.Outcome.SUCCEEDED, action.outcome());
            view.query("reverse");
            drain(data, view);
            assertEquals("K2", view.selected().key());
            view.refresh();
            assertFalse(view.canTarget());
            assertNotNull(view.selected());
            assertEquals(1, data.pageMetrics().stale());
            drain(data, view);
            view.update(new Rect(0, 0, 0, 0));
            assertNull(view.selected());
            assertEquals("K2", key.key());
            view.update(BOX);
            drain(data, view);
            assertEquals("K2", view.selected().key());
            key.clear();
            assertNull(view.target("save"));
            assertTrue(view.select());
            data.scope("other");
            assertNull(key.key());
            assertNull(view.selected());
            assertThrows(IllegalStateException.class, () -> data.mutate(target, false, nullSource()));
            assertFalse(view.seek(Long.MAX_VALUE));
            assertThrows(IllegalArgumentException.class, () -> view.query("x".repeat(129)));
            view.close();
        }
    }

    private static Source<String, Resources.Outcome> nullSource() {
        return (key, ctx) -> { throw new AssertionError(); };
    }

    private static class Cursor implements PageSource {
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public Capabilities capabilities() {
            return new Capabilities(false, false, true, false, false, true);
        }

        @Override
        public Work<Page> load(Request request, Context context) {
            calls.incrementAndGet();
            String key = request.parent() == null ? "root" : request.parent() + "x";
            boolean start = !"second".equals(request.cursor());
            PageSource.Entry row = new Entry(start ? key : key + "2", List.of(key));
            return Work.direct(CompletableFuture.completedFuture(new Page(List.of(row), OptionalLong.empty(),
                    start ? "second" : null, start ? null : "first")));
        }
    }

    @Test
    void pointerAndPagingRespectCursorCapabilities() {
        try (Resources data = new Resources("scope")) {
            Cursor source = new Cursor();
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TREE);
            try (Root root = new Root(Node.leaf("tree", view), "tree", 10, 2, PLAIN)) {
                paint(root, 21);
                drain(data, view);
                paint(root, 21);
                assertFalse(view.handle(new Screen.Input(Screen.Key.END)));
                assertFalse(view.handle(new Screen.Input(Screen.Key.HOME)));
                assertTrue(view.handle(new Screen.Input(Screen.Key.PAGE_DOWN)));
                drain(data, view);
                assertTrue(view.handle(new Screen.Input(Screen.Key.PAGE_UP)));
                drain(data, view);
                assertFalse(view.scroll(-1));
                assertThrows(IllegalArgumentException.class, () -> view.scroll(0));
                root.handle(new Screen.Input(Screen.Key.WHEEL_DOWN, 1, 1));
                drain(data, view);
                assertFalse(view.scroll(1));
                root.handle(new Screen.Input(Screen.Key.CLICK, 1, 1));
                assertEquals("root2", view.selected().key());
                root.handle(new Screen.Input(Screen.Key.CLICK, 0, 1));
                drain(data, view);
                assertTrue(view.status().contains("Depth 1"));
            }
        }
    }

    @Test
    void cursorAndBoundedTreePath() {
        try (Resources data = new Resources("scope")) {
            Cursor source = new Cursor();
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TREE);
            try (Root root = new Root(Node.leaf("tree", view), "tree", 10, 2, PLAIN)) {
                view.update(BOX);
                drain(data, view);
                assertFalse(view.seek(0));
                assertFalse(view.canSeek());
                assertFalse(view.canEnd());
                assertTrue(view.canNext());
                assertFalse(view.canPrevious());
                assertFalse(view.end());
                assertFalse(view.previous());
                assertTrue(view.next());
                drain(data, view);
                assertFalse(view.next());
                assertTrue(view.canPrevious());
                assertTrue(view.previous());
                drain(data, view);
                assertTrue(view.select());
                for (int i = 0; i < 8; i++) {
                    assertTrue(view.expand());
                    drain(data, view);
                    paint(root, 21);
                }
                assertFalse(view.expand());
                assertEquals(11, source.calls.get());
                assertEquals(1, data.pageMetrics().retained());
                assertTrue(view.collapse());
                drain(data, view);
                assertTrue(view.status().contains("Depth 7"));
                System.out.printf("Tree calls=%d visits=%d depth=8 retained=%d%n",
                        source.calls.get(), view.visits(), data.pageMetrics().retained());
            }
        }
    }

    @Test
    void cyclicAncestorIsRejected() {
        try (Resources data = new Resources("scope")) {
            Cursor source = new Cursor() {
                @Override
                public Work<Page> load(Request request, Context context) {
                    return Work.direct(CompletableFuture.completedFuture(new Page(
                            List.of(new Entry("root", List.of("root"))), OptionalLong.empty(), null, null)));
                }
            };
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TREE);
            view.update(BOX);
            drain(data, view);
            assertTrue(view.expand());
            drain(data, view);
            assertFalse(view.expand());
            assertFalse(view.select());
            assertTrue(view.collapse());
            assertFalse(view.collapse());
        }
    }

    @Test
    void malformedPagesFailWithoutAutomaticRetry() {
        PageSource.Entry row = new PageSource.Entry("x", List.of("row"));
        for (PageSource.Page bad : List.of(
                new PageSource.Page(List.of(), OptionalLong.empty(), "more", null),
                new PageSource.Page(List.of(row, row), OptionalLong.empty(), null, null),
                new PageSource.Page(List.of(row), OptionalLong.of(0), null, null),
                new PageSource.Page(List.of(row), OptionalLong.empty(), null, "previous"))) {
            try (Resources data = new Resources("scope")) {
                Cursor source = new Cursor() {
                    @Override
                    public Work<Page> load(Request request, Context context) {
                        calls.incrementAndGet();
                        return Work.direct(CompletableFuture.completedFuture(bad));
                    }
                };
                Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
                view.update(BOX);
                drain(data, view);
                assertTrue(view.status().contains("INVALID_RESPONSE"));
                assertFalse(view.next());
                assertEquals(1, source.calls.get());
                assertTrue(view.retry());
                drain(data, view);
                assertEquals(2, source.calls.get());
            }
        }
    }

    @Test
    void independentFailuresAndLateResponses() {
        try (Resources data = new Resources("scope")) {
            CompletableFuture<PageSource.Page> waiting = new CompletableFuture<PageSource.Page>();
            CompletableFuture<Void> started = new CompletableFuture<Void>();
            Generated source = new Generated(128) {
                @Override
                public Work<Page> load(Request request, Context context) {
                    if (request.offset() == 16 && request.query().isEmpty()) {
                        started.complete(null);
                        return Work.direct(waiting);
                    }
                    return super.load(request, context);
                }
            };
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            view.update(BOX);
            while (!started.isDone()) {
                data.advance();
                view.update(BOX);
            }
            assertTrue(view.select());
            assertEquals("K0", view.selected().key());
            assertFalse(view.hit(17, 0));
            assertTrue(view.status().contains("Loading"));
            view.query("reverse");
            assertEquals(2, data.pageMetrics().charged());
            assertNull(view.selected());
            waiting.complete(new PageSource.Page(List.of(), OptionalLong.of(0), null, null));
            drain(data, view);
            assertNull(view.selected());
            assertEquals(3, data.pageMetrics().admitted());
            assertEquals(2, data.pageMetrics().retained());
            assertTrue(view.select());
            assertEquals("K127", view.selected().key());
        }
    }

    @Test
    void indexedBoundariesAndIncompleteLastPage() {
        try (Resources data = new Resources("scope")) {
            Virtual.Selection key = new Virtual.Selection(data);
            Virtual view = new Virtual(data, new Generated(37), "", key, Virtual.Mode.TABLE, 10);
            view.update(BOX);
            drain(data, view);
            assertTrue(view.seek(36));
            assertFalse(view.seek(37));
            drain(data, view);
            assertTrue(view.select());
            assertEquals("K36", key.key());
            assertFalse(view.hit(2, 0));
            assertTrue(view.select());
            assertFalse(view.handle(new Screen.Input(Screen.Key.DOWN)));
            assertEquals(5, data.pageMetrics().entries());
            assertFalse(view.next());
            assertTrue(view.end());
            drain(data, view);
            assertEquals(21, data.pageMetrics().entries());
            view.close();
            Virtual huge = new Virtual(data, new Generated(Long.MAX_VALUE), "", key, Virtual.Mode.LIST);
            huge.update(BOX);
            drain(data, huge);
            assertTrue(huge.seek(Long.MAX_VALUE - 16));
            drain(data, huge);
            assertFalse(huge.hit(20, 0));
            assertTrue(huge.select());
            assertEquals("K" + (Long.MAX_VALUE - 16), key.key());
        }
    }

    @Test
    void refreshedUnknownIndexedPageReleasesShortBoundary() {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(16) {
                @Override
                public Capabilities capabilities() {
                    return new Capabilities(true, false, false, false, false, false);
                }

                @Override
                public Work<Page> load(Request request, Context context) {
                    ArrayList<PageSource.Entry> rows = new ArrayList<>();
                    int count = generated.getAndIncrement() == 0 ? 1 : 16;
                    for (int i = 0; i < count; i++) {
                        rows.add(new Entry("K" + i, List.of("item")));
                    }
                    return Work.direct(CompletableFuture.completedFuture(new Page(
                            rows, OptionalLong.empty(), null, null)));
                }
            };
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            view.update(BOX);
            drain(data, view);
            assertFalse(view.handle(new Screen.Input(Screen.Key.DOWN)));
            view.refresh();
            drain(data, view);
            assertTrue(view.handle(new Screen.Input(Screen.Key.DOWN)));
            assertTrue(view.select());
            assertEquals("K1", view.selected().key());
            assertFalse(view.canEnd());
        }
    }
    @Test
    void shortUnknownIndexedPageStopsSequentialMovement() {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(1) {
                @Override
                public Capabilities capabilities() {
                    return new Capabilities(true, false, false, false, false, false);
                }

                @Override
                public Work<Page> load(Request request, Context context) {
                    PageSource.Entry value = new Entry("K0", List.of("item"));
                    offsets.add(request.offset());
                    return Work.direct(CompletableFuture.completedFuture(new Page(
                            List.of(value), OptionalLong.empty(), null, null)));
                }
            };
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            view.update(BOX);
            drain(data, view);
            assertFalse(view.handle(new Screen.Input(Screen.Key.DOWN)));
            assertFalse(view.hit(2, 0));
            assertFalse(view.next());
            assertFalse(view.canEnd());
            assertFalse(view.status().contains("/"));
            assertEquals(List.of(0L), List.copyOf(source.offsets));
        }
    }

    @Test
    void saturationChargesAbandonmentAndStaleRefresh() {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(100);
            ArrayList<Resources.PageLease> leases = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                leases.add(data.page(source, new PageSource.Request("", null, i * 16, null, 16)));
            }
            while (data.metrics().active() + data.metrics().pending() > 0) {
                data.advance();
            }
            assertTrue(leases.getFirst().reload());
            assertFalse(leases.getLast().reload());
            Resources.PageMetrics stale = data.pageMetrics();
            assertEquals(6, stale.charged());
            assertEquals(1, stale.stale());
            assertEquals(80, stale.entries());
            assertEquals(1, stale.active());
            leases.getFirst().close();
            assertEquals(5, data.pageMetrics().charged());
            assertNull(data.page(source, new PageSource.Request("", null, 0, null, 16)));
            while (data.metrics().active() > 0) {
                data.advance();
            }
            assertEquals(4, data.pageMetrics().charged());
            assertEquals(5, data.pageMetrics().admitted());
            System.out.printf("Stale refresh=%s after abandonment=%s%n", stale, data.pageMetrics());
        }
    }

    @Test
    void duplicateKeysAndInconsistentTotalsRejectOnlyAffectedPage() {
        for (boolean duplicate : List.of(true, false)) {
            try (Resources data = new Resources("scope")) {
                Generated source = new Generated(17) {
                    @Override
                    public Work<Page> load(Request request, Context context) {
                        if (request.offset() == 0) {
                            return super.load(request, context);
                        }
                        List<PageSource.Entry> rows = duplicate
                            ? List.of(new Entry("K0", List.of("duplicate"))) : List.of();
                        return Work.direct(CompletableFuture.completedFuture(new Page(
                                rows, OptionalLong.of(duplicate ? 17 : 16), null, null)));
                    }
                };
                Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
                view.update(BOX);
                drain(data, view);
                assertTrue(view.select());
                assertFalse(view.hit(17, 0));
                assertTrue(view.status().contains("INVALID_RESPONSE"));
                assertEquals(1, data.pageMetrics().admitted());
                assertEquals("K0", view.selected().key());
            }
        }
    }
    @Test
    void fullBudgetRefreshAndOverlappingRequests() {
        try (Resources data = new Resources("scope")) {
            Generated source = new Generated(128);
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            Rect large = new Rect(0, 0, 40, 100);
            view.update(large);
            while (data.metrics().active() + data.metrics().pending() > 0) {
                data.advance();
                view.update(large);
            }
            assertEquals(6, data.pageMetrics().retained());
            view.refresh();
            assertEquals(6, data.pageMetrics().charged());
            while (data.metrics().active() + data.metrics().pending() > 0) {
                data.advance();
                view.update(large);
                assertTrue(data.pageMetrics().charged() <= 6);
            }
            assertEquals(12, data.pageMetrics().admitted());
            view.close();
            try (Resources.PageLease a = data.page(source, new PageSource.Request("", null, 0, null, 16));
                 Resources.PageLease b = data.page(source, new PageSource.Request("", null, 8, null, 16))) {
                while (data.metrics().active() + data.metrics().pending() > 0) {
                    data.advance();
                }
                assertEquals(Resources.State.READY, a.snapshot().state());
                assertEquals(Resources.State.READY, b.snapshot().state());
                assertEquals(0, b.index("K8"));
            }
        }
    }

    @Test
    void repeatedCursorAndOversizedResponseAreRejected() {
        try (Resources data = new Resources("scope")) {
            Cursor source = new Cursor() {
                @Override
                public Work<Page> load(Request request, Context context) {
                    PageSource.Entry row = new Entry("K0", List.of("item"));
                    return Work.direct(CompletableFuture.completedFuture(new Page(
                            List.of(row, new Entry("K1", List.of("item"))), OptionalLong.empty(), "again", null)));
                }
            };
            try (Resources.PageLease a = data.page(source, new PageSource.Request("", null, 0, "again", 16));
                 Resources.PageLease b = data.page(source, new PageSource.Request("", null, 0, null, 1))) {
                while (data.metrics().active() + data.metrics().pending() > 0) {
                    data.advance();
                }
                assertEquals(Resources.Problem.INVALID_RESPONSE, a.snapshot().problem());
                assertEquals(Resources.Problem.INVALID_RESPONSE, b.snapshot().problem());
                assertEquals(0, data.pageMetrics().admitted());
            }
        }
    }
    @Test
    void retryOnlyFailedPage() {
        try (Resources data = new Resources("scope")) {
            AtomicInteger fail = new AtomicInteger();
            Generated source = new Generated(48) {
                @Override
                public Work<Page> load(Request request, Context context) {
                    if (request.offset() == 16 && fail.getAndIncrement() == 0) {
                        return Work.direct(CompletableFuture.failedFuture(new Failure(Resources.Problem.UNAVAILABLE)));
                    }
                    return super.load(request, context);
                }
            };
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            view.update(BOX);
            drain(data, view);
            assertTrue(view.select());
            assertFalse(view.hit(17, 0));
            assertTrue(view.status().contains("UNAVAILABLE"));
            assertTrue(view.retry());
            drain(data, view);
            assertEquals(List.of(0L, 16L), List.copyOf(source.offsets));
            assertTrue(view.select());
            assertEquals("K16", view.selected().key());
            assertFalse(view.retry());
            assertFalse(view.seek(-1));
            assertFalse(view.seek(Long.MAX_VALUE));
            assertTrue(view.end());
            drain(data, view);
            assertTrue(view.previous());
            assertTrue(view.next());
        }
    }
}
