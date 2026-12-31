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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.HelpBrowser.Change;
import org.egothor.savrita.ui.HelpBrowser.Kind;
import org.egothor.savrita.ui.HelpBrowser.Result;
import org.egothor.savrita.ui.HelpBrowser.Topic;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HelpBrowserTest {
    private static final Rect BOX = new Rect(0, 0, 40, 10);
    private static final RichText EMPTY = RichText.builder().build();
    private static final Topic START = new Topic("start", "Start",
            RichText.builder().paragraph("Intro").link("Next", "go")
                    .paragraph("").link("Lost", "gone")
                    .paragraph("").link("Web", "https://example.invalid").build(),
            Map.of("go", "end", "gone", "missing"));
    private static final Topic END = new Topic("end", "Finish",
            RichText.builder().paragraph("Other text").build(), Map.of());

    private static HelpBrowser browser() {
        return new HelpBrowser(new RichTextViewer(EMPTY), List.of(START, END));
    }

    private static Frame paint(Root root) {
        root.update(BOX, Palette.RGB);
        Frame frame = new Frame(new Screen.Profile(40, 10, false, Palette.RGB));
        root.paint(frame, BOX);
        return frame;
    }

    @Test
    void orderedContentsSearchAndLinkNavigationUseOneViewer() {
        try (HelpBrowser help = browser()) {
            RichTextViewer viewer = help.viewer;
            ArrayList<Change> events = new ArrayList<>();
            AtomicInteger calls = new AtomicInteger();
            viewer.onLink(link -> calls.incrementAndGet());
            help.observe(events::add);
            assertTrue(events.isEmpty());
            assertEquals("Contents\nStart\nFinish", viewer.source().text());
            assertFalse(help.open("missing"));
            assertEquals(Result.MISSING, events.getLast().result());
            assertTrue(viewer.focusLink(1));
            assertTrue(viewer.activate());
            assertEquals("start", help.current());
            assertSame(START.content(), viewer.source());
            assertTrue(viewer.focusLink(1));
            DocumentSurface.State state = viewer.navigation();
            assertTrue(viewer.activate());
            assertEquals("end", help.current());
            assertTrue(help.back());
            assertEquals(state, viewer.navigation());
            assertTrue(viewer.focusLink(1));
            assertTrue(viewer.activate());
            assertEquals(Result.BROKEN, events.getLast().result());
            assertTrue(viewer.focusLink(1));
            assertTrue(viewer.activate());
            assertEquals(Result.UNMAPPED, events.getLast().result());
            assertEquals("start", help.current());
            assertEquals(0, calls.get());
            assertTrue(help.forward());
            assertTrue(help.search("Other"));
            assertEquals(1, help.state().results());
            assertTrue(viewer.focusLink(1));
            assertTrue(viewer.activate());
            assertEquals("end", help.current());
            assertTrue(help.back());
            assertTrue(help.search("Start"));
            assertEquals(1, help.state().results());
            assertFalse(help.search("start"));
            assertEquals(Result.MISS, events.getLast().result());
            assertEquals(0, help.state().results());
            assertFalse(help.search(""));
            assertEquals(Result.REJECTED, events.getLast().result());
            assertFalse(help.search("x".repeat(257)));
            assertFalse(help.search("\u001b"));
            assertFalse(help.search("x".repeat(256)));
            assertEquals(Result.MISS, events.getLast().result());
            assertTrue(events.stream().noneMatch(change -> change.toString().contains("Other")));
            help.contents();
            assertNull(help.current());
            assertEquals(-1, help.state().results());
        }
    }

    @Test
    void replacementRemovesOldQueriesAndHistoryAndRefreshesTheCurrentId() {
        try (HelpBrowser help = browser()) {
            ArrayList<Change> events = new ArrayList<>();
            help.observe(events::add);
            help.open("start");
            help.open("end");
            help.back();
            help.beginSearch();
            help.handle(new Input(Key.TEXT, "old"));
            assertEquals(3, help.state().units());
            Topic replacement = new Topic("start", "Updated", END.content(), Map.of());
            help.replace(List.of(replacement));
            assertEquals(2, help.state().generation());
            assertFalse(help.state().editing());
            assertEquals(Result.CANCELLED, events.get(events.size() - 2).result());
            assertEquals(Kind.REGISTRY, events.getLast().kind());
            assertEquals("start", help.current());
            assertSame(END.content(), help.viewer.source());
            assertFalse(help.forward());
            assertFalse(help.back());
            assertFalse(help.search("old"));
            help.replace(List.of());
            assertEquals("Contents\nNo topics", help.viewer.source().text());
            assertNull(help.current());
            assertFalse(help.open("start"));
            assertThrows(IllegalArgumentException.class, () -> help.replace(List.of(START, START)));
            assertEquals(Result.REJECTED, events.getLast().result());
            assertEquals(3, help.state().generation());
        }
    }

    @Test
    void capacityIsAtomicAndHistoryEvictsTheOldestVisit() {
        try (HelpBrowser help = browser()) {
            assertThrows(IllegalArgumentException.class, () -> new Topic("bad id", "Title", EMPTY, Map.of()));
            assertThrows(IllegalArgumentException.class, () -> new Topic("id", "Bad\nTitle", EMPTY, Map.of()));
            assertThrows(IllegalArgumentException.class, () -> new Topic("id", "Title", EMPTY,
                    Map.of("go", "\u0000")));
            assertThrows(IllegalArgumentException.class, () -> new HelpBrowser(help.viewer, List.of(), 0));
            assertThrows(IllegalArgumentException.class, () -> new HelpBrowser(help.viewer, List.of(), 65));
            List<Topic> topics = IntStream.range(0, 256)
                    .mapToObj(index -> new Topic("id" + index, "Title", EMPTY, Map.of())).toList();
            help.replace(topics);
            assertTrue(help.search("Title"));
            assertEquals(256, help.state().results());
            ArrayList<Topic> tooMany = new ArrayList<>(topics);
            tooMany.add(START);
            assertThrows(IllegalArgumentException.class, () -> help.replace(tooMany));
            assertEquals(256, help.state().results());
            for (int i = 0; i < 34; i++) {
                assertTrue(help.open("id" + i));
            }
            assertEquals(32, help.state().back());
            for (int i = 0; i < 32; i++) {
                assertTrue(help.back());
            }
            assertEquals("id1", help.current());
            assertFalse(help.back());
            assertTrue(help.open("id0"));
            assertFalse(help.forward());
        }
    }

    @Test
    void registryChargesSharedContentPerTopicIncludingTitlesAndIds() {
        String line = "x".repeat(16383) + "\n";
        RichText body = RichText.builder().paragraph(line.repeat(63) + "x".repeat(16382)).build();
        List<Topic> entries = IntStream.range(0, 4)
                .mapToObj(i -> new Topic(Integer.toString(i), "T", body, Map.of())).toList();
        try (HelpBrowser help = new HelpBrowser(new RichTextViewer(EMPTY), entries, 64)) {
            assertTrue(help.open("1"));
            assertThrows(IllegalArgumentException.class,
                    () -> help.replace(List.of(entries.get(0), entries.get(1), entries.get(2), START, entries.get(3))));
            assertEquals("1", help.current());
            assertEquals(1, help.state().generation());
        }
    }

    @Test
    void listenerSnapshotsAreFifoIsolatedAndRetired() {
        HelpBrowser help = browser();
        ArrayList<String> trace = new ArrayList<>();
        Consumer<Change> second = change -> trace.add("B" + change.after().topic());
        Observation.Subscription sub = help.observe(second);
        help.observe(change -> {
            trace.add("A" + change.after().topic());
            if (change.after().topic() == 0) {
                help.open("end");
                sub.close();
                throw new IllegalStateException("private");
            }
        });
        help.open("start");
        assertEquals(List.of("B0", "A0", "B1", "A1"), trace);
        help.contents();
        assertEquals("A-1", trace.getLast());
        help.close();
        help.close();
        assertNull(help.viewer.source());
        assertThrows(IllegalStateException.class, help::state);
        assertThrows(IllegalStateException.class, () -> help.observe(second));
        assertThrows(IllegalStateException.class, () -> help.open("start"));
        sub.close();
    }

    @Test
    void contextResolutionUsesFallbackAndRejectsSupersededRequests() {
        try (HelpBrowser help = browser()) {
            ArrayList<Change> events = new ArrayList<>();
            help.observe(events::add);
            AtomicInteger shows = new AtomicInteger();
            AtomicInteger fallback = new AtomicInteger();
            Runnable show = shows::incrementAndGet;
            Runnable other = fallback::incrementAndGet;
            assertTrue(help.help(() -> "end", show, other).invoke());
            assertEquals("end", help.current());
            assertEquals(1, shows.get());
            assertEquals(Kind.CONTEXT, events.getLast().kind());
            assertTrue(help.help(() -> null, show, other).invoke());
            assertTrue(help.help(() -> "missing", show, other).invoke());
            assertEquals(Result.FALLBACK, events.getLast().result());
            assertTrue(help.help(() -> {
                throw new IllegalArgumentException("private");
            }, show, other).invoke());
            assertEquals(Result.FAILED, events.getLast().result());
            assertTrue(help.help(() -> {
                help.replace(List.of(START));
                return "start";
            }, show, other).invoke());
            assertEquals(Result.STALE, events.getLast().result());
            assertEquals(1, shows.get());
            assertEquals(3, fallback.get());
        }
    }

    @Test
    void promptEditsClusterBoundariesAndCancelsWithoutChangingPage() {
        try (HelpBrowser help = browser()) {
            ArrayList<Change> events = new ArrayList<>();
            help.observe(events::add);
            assertTrue(help.handle(new Input(Key.MNEMONIC, "s")));
            assertTrue(help.handle(new Input(Key.TEXT, "Othera\u0301")));
            assertTrue(help.handle(new Input(Key.BACKSPACE)));
            assertEquals(5, help.state().units());
            assertTrue(help.handle(new Input(Key.TEXT, "x".repeat(252))));
            assertEquals(Result.REJECTED, events.getLast().result());
            assertEquals(5, help.state().units());
            assertTrue(help.handle(new Input(Key.ENTER)));
            assertEquals(1, help.state().results());
            assertFalse(help.state().editing());
            assertTrue(help.handle(new Input(Key.TEXT, "/")));
            help.cancelSearch();
            assertEquals(Result.CANCELLED, events.getLast().result());
            assertEquals(1, help.state().results());
            help.beginSearch();
            assertTrue(help.handle(new Input(Key.ESCAPE)));
            assertFalse(help.state().editing());
            assertTrue(help.handle(new Input(Key.MNEMONIC, "b")));
            assertTrue(help.handle(new Input(Key.MNEMONIC, "f")));
            assertTrue(help.handle(new Input(Key.MNEMONIC, "i")));
            assertEquals(-1, help.state().results());
            assertTrue(help.handle(new Input(Key.TEXT, "[")));
            assertEquals(1, help.state().results());
            assertTrue(help.handle(new Input(Key.TEXT, "]")));
            assertEquals(-1, help.state().results());
            assertTrue(help.handle(new Input(Key.TEXT, "?")));
        }
    }

    @Test
    void f1ThroughStatusBarOpensModalOrModelessViewAndRestoresFocus() {
        for (boolean modal : List.of(false, true)) {
            try (HelpBrowser help = browser()) {
                StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(), List.of()));
                Node content = Node.rows("desktop", Node.leaf("input", Controls.input("Name")),
                        Node.leaf("status", bar).size(1, 1, 0));
                try (Root root = new Root(content, "input", 1, 1, new Theme("split { separation: none }"))) {
                    AtomicInteger legacy = new AtomicInteger();
                    Command old = new Command("old", "Help", () -> true, legacy::incrementAndGet);
                    bar.layout(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, old)), List.of()));
                    paint(root);
                    root.handle(FunctionKey.F1.input());
                    assertEquals(1, legacy.get());
                    Command command = help.help(root::focused, () -> fail("Unexpected launch"), old::invoke);
                    bar.layout(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, command)), List.of()));
                    paint(root);
                    root.handle(FunctionKey.F1.input());
                    assertEquals(2, legacy.get());
                    Command launch = help.help(() -> "start", () -> root.open(Node.leaf("help", help), "help",
                            new Rect(1, 1, 30, 7), modal).title("Guide"), old::invoke);
                    bar.layout(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, launch)), List.of()));
                    paint(root);
                    root.handle(FunctionKey.F1.input());
                    paint(root);
                    assertEquals("help", root.focused());
                    assertEquals("start", help.current());
                    assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.SELECT_ALL));
                    assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.COPY));
                    assertFalse(root.clipboard().available().cut());
                    if (modal) {
                        root.dismiss();
                    } else {
                        root.activeWindow().orElseThrow().close();
                    }
                    assertEquals("input", root.focused());
                    assertFalse(launch.enabled());
                    assertEquals(2, legacy.get());
                }
            }
        }
    }

    @Test
    void repeatedRequestsAndRejectedPromptPreserveTheCurrentPage() {
        try (HelpBrowser help = browser()) {
            ArrayList<Change> events = new ArrayList<>();
            help.observe(events::add);
            help.contents();
            assertEquals(Result.UNCHANGED, events.getLast().result());
            help.replace(List.of(START, END));
            assertEquals(Result.COMMITTED, events.getLast().result());
            help.open("start");
            help.open("start");
            assertEquals(Result.UNCHANGED, events.getLast().result());
            help.beginSearch();
            int count = events.size();
            help.beginSearch();
            help.handle(new Input(Key.BACKSPACE));
            assertEquals(count, events.size());
            help.handle(new Input(Key.ENTER));
            assertTrue(help.state().editing());
            assertEquals(Result.REJECTED, events.getLast().result());
            assertThrows(IllegalArgumentException.class, () -> help.replace(List.of(START, START)));
            assertTrue(help.state().editing());
            assertEquals(Result.REJECTED, events.getLast().result());
            Runnable unexpected = () -> fail("Unexpected launch");
            Runnable fallback = () -> {};
            help.help(() -> null, unexpected, fallback).invoke();
            assertEquals(Result.FALLBACK, events.getLast().result());
            assertTrue(help.state().editing());
            help.help(() -> {
                throw new IllegalStateException("private");
            }, unexpected, fallback).invoke();
            assertEquals(Result.FAILED, events.getLast().result());
            assertTrue(help.state().editing());
            help.help(() -> "start", fallback, unexpected).invoke();
            assertFalse(help.state().editing());
            assertEquals(Result.COMMITTED, events.getLast().result());
            help.beginSearch();
            help.contents();
            assertEquals(Result.CANCELLED, events.get(events.size() - 2).result());
            assertEquals(Result.COMMITTED, events.getLast().result());
            assertTrue(help.search("Start"));
            int visits = help.state().back();
            assertTrue(help.search("Start"));
            assertEquals(visits, help.state().back());
            help.contents();
            help.open("end");
            assertTrue(help.search("Finish"));
            help.open("start");
            help.replace(List.of(END));
            assertNull(help.current());
            assertEquals("Contents\nFinish", help.viewer.source().text());
            help.beginSearch();
            help.blur();
            assertEquals(Result.CANCELLED, events.getLast().result());
            help.beginSearch();
        }
    }

    @Test
    void scopeClosureRetiresQueuedChangesAndPreventsFurtherCallbacks() {
        HelpBrowser help = browser();
        AtomicInteger calls = new AtomicInteger();
        try (Root root = new Root(Node.leaf("help", help), "help", 1, 1, Theme.modernDark())) {
            help.observe(change -> {
                help.open("end");
                root.close();
            });
            help.observe(change -> calls.incrementAndGet());
            assertTrue(help.open("start"));
            assertEquals(0, calls.get());
            assertNull(help.viewer.source());
            assertThrows(IllegalStateException.class, () -> help.search("Start"));
        }
    }

    @Test
    void oneRowPromptIsVisibleAndRestoresTheViewerOnCancel() {
        HelpBrowser help = browser();
        Rect box = new Rect(0, 0, 14, 1);
        Screen.Profile profile = new Screen.Profile(14, 1, true, Palette.MONO);
        try (Root root = new Root(Node.leaf("help", help), "help", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            root.handle(new Input(Key.TEXT, "/"));
            root.handle(new Input(Key.TEXT, "title"));
            root.update(box, Palette.MONO);
            Frame frame = new Frame(profile);
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("Find title"));
            root.handle(new Input(Key.ESCAPE));
            root.update(box, Palette.MONO);
            frame = new Frame(profile);
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("Contents"), frame.row(0));
        }
    }

    @Test
    void pointerHeaderAndBodyUseTranslatedCoordinatesAndSharedScope() {
        HelpBrowser help = browser();
        ArrayList<Change> changes = new ArrayList<>();
        try (Root root = new Root(Node.leaf("help", help), "help", 1, 1, new Theme("split { separation: none }"))) {
            help.observe(changes::add);
            assertTrue(paint(root).row(0).contains("Contents"));
            root.click(1, 2);
            assertEquals("start", help.current());
            assertEquals(Observation.Cause.POINTER, changes.getLast().cause());
            assertEquals(root.focusTarget(), changes.getLast().target());
            assertTrue(paint(root).row(0).contains("Start"));
            root.click(1, 0);
            assertNull(help.current());
            paint(root);
            root.click(4, 0);
            assertEquals("start", help.current());
            paint(root);
            root.click(10, 0);
            assertTrue(help.state().editing());
            root.handle(new Input(Key.TEXT, "Finish"));
            assertTrue(paint(root).row(0).contains("Find Finish"));
            root.handle(new Input(Key.ENTER));
            assertTrue(paint(root).row(0).contains("Matches 1"));
            root.click(7, 0);
            assertEquals(-1, help.state().results());
        }
        assertThrows(IllegalStateException.class, help::current);
    }
}
