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
import java.util.concurrent.LinkedBlockingQueue;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Columns;
import org.egothor.savrita.ui.Virtual;
import org.egothor.savrita.ui.Virtual.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(8)
class VirtualEventsTest {
    private static final Rect BOX = new Rect(0, 0, 32, 5);

    private static final class Source implements PageSource {
        final LinkedBlockingQueue<CompletableFuture<Page>> requests = new LinkedBlockingQueue<>();
        final boolean indexed;

        Source(boolean indexed) {
            this.indexed = indexed;
        }

        @Override
        public Capabilities capabilities() {
            return new Capabilities(indexed, indexed, !indexed, false, false, true);
        }

        @Override
        public Work<Page> load(Request request, Context context) {
            CompletableFuture<PageSource.Page> pending = new CompletableFuture<Page>();
            requests.add(pending);
            return Work.direct(pending);
        }

        void supply(String prefix, int count) throws InterruptedException {
            ArrayList<PageSource.Entry> rows = new ArrayList<Entry>();
            for (int i = 0; i < count; i++) {
                rows.add(new Entry(prefix + i, List.of("value", "17")));
            }
            requests.take().complete(new Page(rows, indexed ? OptionalLong.of(64) : OptionalLong.empty(),
                    indexed ? null : "opaque-private-token", null));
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

    @Test
    void sharedSelectionCommitsOnceAndPreservesFreshness() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Source source = new Source(true);
            Virtual.Selection selection = new Virtual.Selection(data);
            Virtual table = new Virtual(data, source, "", selection, Virtual.Mode.TABLE, 10, 4);
            Virtual list = new Virtual(data, source, "", selection, Virtual.Mode.LIST);
            ArrayList<Virtual.Change> changes = new ArrayList<>();
            ArrayList<Virtual.Selection.Change> commits = new ArrayList<>();
            selection.observe(commits::add);
            table.observe(changes::add);
            table.columns(new Columns(2).header(0, "Item").right(1, true));
            assertThrows(IllegalArgumentException.class, () -> table.columns(new Columns(1)));
            assertThrows(IllegalStateException.class, () -> list.columns(new Columns(1)));
            table.update(BOX);
            list.update(BOX);
            source.supply("K", 16);
            drain(data, list, table);
            assertEquals(1, data.pageMetrics().admitted());
            assertEquals("K0", table.position().activeKey());
            assertFalse(table.position().canTarget());
            assertTrue(list.select());
            assertTrue(list.select());
            assertEquals(1, commits.size());
            assertEquals("K0", commits.getFirst().after());
            assertTrue(table.position().canTarget());
            assertTrue(table.handle(new Screen.Input(Screen.Key.DOWN)));
            assertEquals("K1", table.position().activeKey());
            assertEquals("K0", table.position().selectedKey());
            assertTrue(table.position().canTarget());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.SELECTION).count());
            table.refresh();
            assertTrue(table.position().stale());
            assertFalse(table.position().canTarget());
            source.supply("K", 16);
            drain(data, list, table);
            assertTrue(table.position().canTarget());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.REFRESH).count());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.COLUMNS).count());
            assertEquals(2, data.pageMetrics().admitted());
            selection.clear();
            selection.clear();
            assertEquals(2, commits.size());
            assertNull(table.position().selectedKey());
            table.close();
            list.close();
            assertThrows(IllegalStateException.class, () -> list.observe(changes::add));
        }
    }

    @Test
    void failedSeekAndRetryPublishOnlyCurrentPageOutcomes() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Source source = new Source(true);
            Virtual.Selection selection = new Virtual.Selection(data);
            Virtual view = new Virtual(data, source, "", selection, Virtual.Mode.LIST);
            ArrayList<Virtual.Change> changes = new ArrayList<>();
            ArrayList<Virtual.Selection.Change> commits = new ArrayList<>();
            selection.observe(commits::add);
            view.observe(changes::add);
            view.update(BOX);
            source.supply("A", 16);
            drain(data, view);
            changes.clear();
            assertFalse(view.seek(-1));
            assertTrue(view.seek(16));
            long request = view.position().generation();
            assertTrue(changes.stream().anyMatch(c -> c.kind() == Kind.SEEK_REQUESTED));
            assertFalse(changes.stream().anyMatch(c -> c.kind() == Kind.SEEK_RESOLVED));
            source.requests.take().completeExceptionally(new IllegalArgumentException("private"));
            drain(data, view);
            assertTrue(changes.stream().anyMatch(c -> c.kind() == Kind.SEEK_FAILED));
            assertTrue(view.retry());
            assertTrue(view.position().generation() > request);
            source.supply("B", 16);
            drain(data, view);
            assertEquals("B0", view.position().activeKey());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.RETRY).count());
            assertFalse(view.retry());
            changes.clear();
            assertTrue(view.seek(32));
            CompletableFuture<PageSource.Page> late = source.requests.take();
            view.query("other");
            late.complete(new PageSource.Page(List.of(), OptionalLong.of(0), null, null));
            source.supply("C", 16);
            drain(data, view);
            assertEquals("C0", view.position().activeKey());
            assertFalse(changes.stream().anyMatch(c -> c.kind() == Kind.SEEK_RESOLVED));
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.QUERY).count());
            assertTrue(view.select());
            data.scope("different");
            assertNull(view.position().selectedKey());
            assertFalse(view.position().canTarget());
            view.update(BOX);
            assertTrue(changes.stream().anyMatch(c -> c.kind() == Kind.SCOPE));
            assertTrue(commits.getLast().retired());
            assertNull(commits.getLast().before());
            assertNull(commits.getLast().after());
            view.close();
        }
    }

    @Test
    void cursorTreeReportsOnlyKnownNavigation() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Source source = new Source(false);
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TREE);
            ArrayList<Virtual.Change> changes = new ArrayList<>();
            view.observe(changes::add);
            view.update(BOX);
            source.supply("A", 1);
            drain(data, view);
            assertTrue(view.position().offset().isEmpty());
            assertTrue(view.position().total().isEmpty());
            assertFalse(view.seek(0));
            assertTrue(view.expand());
            assertEquals("A0", view.position().parent());
            source.supply("B", 1);
            drain(data, view);
            assertTrue(view.collapse());
            source.supply("A", 1);
            drain(data, view);
            assertTrue(view.next());
            assertNotNull(view.position().anchor());
            assertFalse(view.position().toString().contains("opaque-private-token"));
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.DESCENDED).count());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.ASCENDED).count());
            assertFalse(changes.stream().anyMatch(c -> c.kind() == Kind.SEEK_REQUESTED));
            view.close();
        }
    }

    @Test
    void thumbCaptureEndsOnceOnReleaseOrCancellation() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Source source = new Source(true);
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            ArrayList<Virtual.Change> changes = new ArrayList<>();
            view.observe(changes::add);
            view.update(BOX);
            source.supply("A", 16);
            drain(data, view);
            assertTrue(view.press(2, 31));
            view.release(2, 31);
            view.release(2, 31);
            assertTrue(view.press(2, 31));
            view.cancelPress();
            view.blur();
            assertEquals(2, changes.stream().filter(c -> c.kind() == Kind.DRAG_STARTED).count());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.DRAG_FINISHED).count());
            assertEquals(1, changes.stream().filter(c -> c.kind() == Kind.DRAG_CANCELLED).count());
            view.close();
        }
    }

    @Test
    void supersededSeekWithinOnePageHasNoLateSuccess() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Source source = new Source(true);
            Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.LIST);
            ArrayList<Virtual.Change> changes = new ArrayList<>();
            view.observe(changes::add);
            view.update(BOX);
            source.supply("A", 16);
            drain(data, view);
            assertTrue(view.seek(16));
            assertTrue(view.handle(new Screen.Input(Screen.Key.DOWN)));
            source.supply("B", 16);
            drain(data, view);
            assertEquals("B1", view.position().activeKey());
            assertFalse(changes.stream().anyMatch(c -> c.kind() == Kind.SEEK_RESOLVED));
            view.close();
        }
    }

    @Test
    void observersCanClearSharedKeyWithoutNestedDelivery() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Source source = new Source(true);
            Virtual.Selection selection = new Virtual.Selection(data);
            Virtual view = new Virtual(data, source, "", selection, Virtual.Mode.LIST);
            ArrayList<String> order = new ArrayList<>();
            selection.observe(change -> {
                order.add("model:" + change.after());
                if (change.after() != null) {
                    selection.clear();
                }
            });
            view.observe(change -> {
                if (change.kind() == Kind.SELECTION) {
                    order.add("view:" + change.after().selectedKey());
                }
            });
            view.update(BOX);
            source.supply("A", 16);
            drain(data, view);
            assertTrue(view.select());
            assertEquals(List.of("model:A0", "view:A0", "model:null", "view:null"), order);
            assertNull(selection.key());
            assertEquals(1, data.pageMetrics().admitted());
            view.close();
        }
    }

    @Test
    void modernTableUsesSharedHeadersAndIndependentPreviewAndCommit() throws InterruptedException {
        for (Theme theme : List.of(Theme.modernDark(), Theme.modernLight())) {
            try (Resources data = new Resources("scope")) {
                Source source = new Source(true);
                Virtual view = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TABLE, 10, 4);
                view.columns(new Columns(2).header(0, "Item").header(1, "Qty").right(1, true));
                try (Root root = new Root(Node.leaf("table", view), "table", 1, 1, theme)) {
                    root.glyphs(GlyphSet.MODERN);
                    Screen.Profile profile = new Screen.Profile(BOX.width(), BOX.height(), false, Palette.RGB);
                    root.updateProfile(profile);
                    source.supply("A", 16);
                    drain(data, view);
                    root.handle(new Screen.Input(Screen.Key.ENTER));
                    root.handle(new Screen.Input(Screen.Key.DOWN));
                    Frame frame = new Frame(profile);
                    root.updateProfile(profile);
                    root.paint(frame, BOX);
                    assertTrue(frame.row(0).contains("Item"));
                    assertTrue(frame.row(0).contains("│ Qty"));
                    assertTrue(frame.row(1).contains("✓"));
                    assertTrue(frame.row(2).contains("›"));
                    assertTrue(frame.row(2).contains("│  17"));
                    assertNotEquals(frame.ink(0, 1).background(), frame.ink(0, 2).background());
                    assertEquals('┃', frame.row(2).charAt(31));
                    assertEquals('│', frame.row(3).charAt(31));
                    root.glyphs(GlyphSet.ASCII);
                    Screen.Profile ascii = new Screen.Profile(BOX.width(), BOX.height(), true, Palette.MONO);
                    root.updateProfile(ascii);
                    Frame mono = new Frame(ascii);
                    root.paint(mono, BOX);
                    assertTrue(mono.row(1).contains("*"));
                    assertTrue(mono.row(2).contains(">"));
                    assertTrue(mono.row(2).contains("|  17"));
                    assertEquals(1, data.pageMetrics().admitted());
                }
            }
        }
    }

    @Test
    void generationDistinguishesReadAndLeaseRequests() throws InterruptedException {
        try (Resources data = new Resources("scope")) {
            Resources.Read<String, String> read = data.<String, String>resource();
            assertEquals(0, read.generation());
            read.bind("value", "ready");
            assertEquals(1, read.generation());
            Source source = new Source(true);
            PageSource.Request request = new PageSource.Request("", null, 0, null, 16);
            try (Resources.PageLease a = data.page(source, request);
                 Resources.PageLease b = data.page(source, request)) {
                assertEquals(a.generation(), b.generation());
                long initial = a.generation();
                source.supply("A", 16);
                drain(data);
                assertTrue(a.reload());
                assertTrue(b.generation() > initial);
                assertEquals(a.generation(), b.generation());
                source.supply("A", 16);
                drain(data);
                a.close();
                assertThrows(IllegalStateException.class, a::generation);
            }
        }
    }
}
