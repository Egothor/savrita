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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentSurface;
import org.egothor.savrita.ui.Markdown;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.RichText;
import org.egothor.savrita.ui.RichTextViewer;
import org.egothor.savrita.ui.RichTextViewer.Action;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextClipboard;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RichTextViewerTest {
    private static final Rect BOX = new Rect(0, 0, 64, 8);
    private static final Screen.Profile PROFILE = new Screen.Profile(64, 8, false, Palette.RGB);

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
        root.update(BOX, Palette.RGB);
        Frame frame = renderer.nextFrame(PROFILE);
        root.paint(frame, BOX);
        renderer.present(frame);
        return frame;
    }

    @Test
    void boundedSourceAndSettledRenderingPreserveLogicalSelection() throws IOException {
        String text = ("a".repeat(16_383) + "\n").repeat(64);
        RichText source = RichText.builder().paragraph(text).build();
        RichTextViewer viewer = new RichTextViewer(source);
        try (Output output = new Output(); Root root = new Root(Node.leaf("viewer", viewer),
                "viewer", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            Renderer renderer = new Renderer(output);
            viewer.jump(63);
            assertTrue(viewer.search("aaa", false));
            DocumentSurface.State selected = viewer.navigation();
            ArrayList<RichTextViewer.Change> events = new ArrayList<>();
            viewer.observeRich(events::add);
            viewer.update(new Rect(0, 0, 1, 4));
            assertEquals(selected.caret(), viewer.navigation().caret());
            assertEquals(selected.anchor(), viewer.navigation().anchor());
            root.theme(Theme.modernLight());
            Frame frame = paint(root, renderer);
            int bytes = output.bytes;
            int runs = output.runs;
            assertTrue(bytes > 0);
            viewer.observe(change -> fail("Settled navigation"));
            assertEquals(frame.row(0), paint(root, renderer).row(0));
            assertEquals(bytes, output.bytes);
            assertEquals(runs, output.runs);
            assertTrue(events.isEmpty());
            assertSame(source, viewer.source());
        }
    }

    @Test
    void logicalSearchAndClipboardUseLabelsAcrossLinesAndProfiles() {
        RichTextViewer viewer = new RichTextViewer(Markdown.parse("# A\n[中](topic) é"));
        DocumentEditor editor = new DocumentEditor();
        try (Root root = new Root(Node.rows("both", Node.leaf("editor", editor),
                Node.leaf("viewer", viewer)), "viewer", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            ArrayList<String> changes = new ArrayList<>();
            viewer.observe(change -> changes.add(change.result()));
            assertFalse(viewer.search("e", false));
            assertFalse(viewer.search("x".repeat(257), false));
            assertTrue(viewer.search("A\n中", false));
            assertFalse(viewer.search("A\n中", false));
            viewer.jump(1);
            assertTrue(viewer.search("A", true));
            assertTrue(changes.containsAll(List.of("started", "missing", "rejected", "match")));
            viewer.select(0, 0, 1, 4);
            viewer.asciiLayout(true);
            viewer.update(new Rect(0, 0, 2, 4));
            assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.COPY));
            root.focus("editor");
            assertEquals(TextClipboard.Result.APPLIED, root.clipboard().request(TextClipboard.Action.PASTE));
            assertEquals("A\n中 é", editor.text());
        }
    }

    @Test
    void oneActionPerClickOrEnterIncludingReplacementAndFailure() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().paragraph("a").link("中", "file:/x")
                .link("z", "https://example.invalid").build());
        ArrayList<String> calls = new ArrayList<>();
        ArrayList<Action> events = new ArrayList<>();
        viewer.observeRich(event -> events.add(event.action()));
        viewer.update(BOX);
        assertTrue(viewer.focusLink(1));
        assertFalse(viewer.activate());
        viewer.onLink(link -> calls.add(link.target()));
        assertTrue(viewer.handle(new Screen.Input(Screen.Key.ENTER)));
        assertTrue(viewer.handle(new Screen.Input(Screen.Key.TEXT, "n")));
        assertTrue(viewer.hit(0, 3));
        assertTrue(viewer.press(0, 1));
        viewer.release(0, 1);
        viewer.press(0, 1);
        viewer.drag(0, 3);
        viewer.release(0, 3);
        assertEquals(List.of("file:/x", "https://example.invalid", "file:/x"), calls);
        viewer.onLink(link -> { throw new IllegalStateException("private"); });
        assertFalse(viewer.activate());
        assertTrue(events.containsAll(List.of(Action.UNSUPPORTED, Action.ACTIVATED, Action.FOCUS, Action.FAILED)));
        viewer.onLink(link -> viewer.source(RichText.builder().paragraph("new").build()));
        assertTrue(viewer.activate());
        assertEquals("new", viewer.source().text());
        assertEquals(Action.ACTIVATED, events.getLast());
        viewer.close();
        assertNull(viewer.source());
        assertThrows(IllegalStateException.class, viewer::activate);
    }

    @Test
    void rejectedMarkdownIsAtomicAndNestedListenersUseCapturedMembership() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().paragraph("old").build());
        viewer.update(BOX);
        viewer.select(0, 0, 0, 2);
        DocumentSurface.State before = viewer.navigation();
        ArrayList<String> queue = new ArrayList<>();
        AtomicInteger count = new AtomicInteger();
        Observation.Subscription[] registration = new Observation.Subscription[1];
        viewer.observeRich(event -> {
            queue.add("first " + event.action());
            if (event.action() == Action.REJECTED) {
                registration[0].close();
                assertEquals(before, viewer.navigation());
                viewer.markdown("**new**");
            }
        });
        registration[0] = viewer.observeRich(event -> queue.add("second " + event.action()));
        viewer.observeRich(event -> { throw new IllegalStateException("private"); });
        viewer.observeRich(event -> count.incrementAndGet());
        assertFalse(viewer.markdown("bad\033"));
        assertEquals(List.of("first REJECTED", "second REJECTED", "first MARKDOWN"), queue);
        assertEquals(2, count.get());
        assertEquals("new", viewer.source().text());
        viewer.close();
        assertThrows(IllegalStateException.class, () -> viewer.observeRich(event -> {}));
    }

    @Test
    void clippedWideGlyphCannotActivateFromBlankSpace() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().paragraph("a").link("中", "target").build());
        AtomicInteger calls = new AtomicInteger();
        viewer.onLink(link -> calls.incrementAndGet());
        viewer.wrap(false);
        viewer.update(new Rect(0, 0, 2, 4));
        viewer.hit(0, 1);
        assertEquals(0, calls.get());
        viewer.jump(0);
        viewer.update(new Rect(0, 0, 3, 4));
        viewer.hit(0, 2);
        assertEquals(1, calls.get());
        viewer.close();
    }

    @Test
    void failedHandlerReportsOriginAfterReplacementAndCloseReleasesScope() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().link("go", "target").build());
        ArrayList<RichTextViewer.Change> events = new ArrayList<>();
        viewer.observeRich(events::add);
        viewer.onLink(link -> {
            viewer.source(RichText.builder().link("other", "new").build());
            throw new IllegalArgumentException("private");
        });
        assertFalse(viewer.activate());
        assertEquals(Action.FAILED, events.getLast().action());
        assertEquals(1, events.getLast().revision());
        viewer.onLink(link -> viewer.close());
        assertTrue(viewer.handle(new Screen.Input(Screen.Key.ENTER)));
        assertNull(viewer.source());
    }

    @Test
    void tallNarrowAllocationBoundsVisibleRowsAndOversizedClusters() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().paragraph("a".repeat(16_384)).build());
        viewer.update(new Rect(0, 0, 1, 2000));
        assertEquals(0, viewer.navigation().first());
        assertFalse(viewer.hit(1500, 0));
        viewer.source(RichText.builder().paragraph("x" + "́".repeat(5000)).build());
        try (Root root = new Root(Node.leaf("viewer", viewer), "viewer", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            root.update(BOX, Palette.RGB);
            Frame frame = new Frame(PROFILE);
            root.paint(frame, BOX);
            assertTrue(frame.row(0).contains("?"));
        }
    }

    @Test
    void alignedTabMeasurementStopsAtTheLogicalLine() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().paragraph("a\tb\nlong field here").build());
        viewer.tabStops(List.of(new DocumentSurface.TabStop(9, DocumentSurface.Alignment.RIGHT)));
        try (Root root = new Root(Node.leaf("viewer", viewer), "viewer", 1, 1, Theme.modernDark())) {
            root.updateProfile(PROFILE);
            root.update(BOX, Palette.RGB);
            Frame frame = new Frame(PROFILE);
            root.paint(frame, BOX);
            assertEquals("a       b", frame.row(0).stripTrailing());
        }
    }
}
