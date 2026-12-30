/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class WorkspaceLayoutTest {
    @TempDir Path directory;

    private static Root root() {
        return new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, Theme.modernDark());
    }

    private static Frame paint(Root root, int width, int height) {
        Screen.Profile profile = new Screen.Profile(width, height, false, Palette.RGB);
        root.updateProfile(profile);
        Rect area = new Rect(0, 0, width, height);
        root.update(area, Palette.RGB);
        Frame frame = new Frame(profile);
        root.paint(frame, area);
        return frame;
    }

    private static Node tree(boolean horizontal) {
        return Node.splitPane("pane", horizontal, Node.tabs("tabs",
                Node.leaf("first", Controls.input("First")), Node.leaf("second", Controls.input("Second"))),
                Node.leaf("other", Controls.input("Other")));
    }

    private WorkspaceLayout layout(Root root) {
        WorkspaceLayout layout = new WorkspaceLayout(root, directory.resolve("state"), "demo", true);
        layout.register("left", () -> tree(true), "first", new Rect(1, 1, 30, 10), "tabs", "pane");
        layout.register("right", () -> tree(false), "first", new Rect(12, 3, 32, 12), "tabs", "pane");
        return layout;
    }

    private static Outcome finish(Resources resources, Resources.Mutation mutation) {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (mutation.outcome() == Outcome.QUEUED || mutation.outcome() == Outcome.RUNNING) {
            assertTrue(System.nanoTime() < deadline);
            resources.advance();
            Thread.yield();
        }
        return mutation.outcome();
    }

    @Test
    void arrangementPreservesFocusAndStackAndRefusesIncompleteFit() {
        try (Root root = root()) {
            root.zoomInsets(1, 0, 1, 0);
            Root.Window excluded = root.open(tree(true), "first", new Rect(1, 1, 14, 8), false);
            WorkspaceLayout layout = layout(root);
            Root.Window left = layout.open("left").limits(12, 6, 100, 50);
            Root.Window right = layout.open("right");
            Root.Window third = root.open(tree(true), "first", new Rect(3, 3, 22, 10), false).managed(true);
            paint(root, 62, 18);
            root.focus("other");
            root.mnemonic('t', new Command("tile", "Tile", () -> true, root::tile));
            root.handle(new Input(Key.MNEMONIC, "t"));
            assertEquals(new Rect(0, 1, 21, 16), left.bounds());
            assertEquals(new Rect(21, 1, 21, 16), right.bounds());
            assertEquals(new Rect(42, 1, 20, 16), third.bounds());
            assertEquals("other", root.focused());
            assertSame(third, root.activeWindow().orElseThrow());
            assertTrue(root.cascade());
            assertEquals(new Rect(2, 3, 60, 14), third.bounds());
            assertEquals(new Rect(1, 1, 14, 8), excluded.bounds());
            paint(root, 20, 7);
            assertFalse(root.tile());
            assertFalse(root.cascade());
            assertEquals(new Rect(0, 1, 20, 5), third.effectiveBounds());
            paint(root, 62, 18);
            assertEquals(third.bounds(), third.effectiveBounds());
            root.handle(new Input(Key.MNEMONIC, "w"));
            assertNotSame(third, root.activeWindow().orElse(null));
            assertEquals(5, root.windows());

            root.open(tree(false), "first", new Rect(2, 2, 18, 8), true);
            assertThrows(IllegalStateException.class, root::tile);
            assertThrows(IllegalStateException.class, layout::restore);
        }
    }

    @Test
    void effectiveTransitionsKeepPreferenceAcrossClampedNoOps() {
        for (boolean horizontal : List.of(true, false)) {
            try (Root root = new Root(tree(horizontal), "first", 1, 1, new Theme("split { separation: none }"))) {
                Observation.Target target = root.dividerTarget("pane");
                List<Observation.DividerChange> events = new ArrayList<>();
                root.observeDivider("pane", events::add);
                assertEquals(-1, root.effectiveDivider(target));
                paint(root, 30, 30);
                root.preferDivider(target, 20);
                paint(root, 30, 30);
                assertEquals(20, root.effectiveDivider(target));
                paint(root, 8, 8);
                assertEquals(6, root.effectiveDivider(target));
                root.focus("pane");
                root.handle(new Input(horizontal ? Key.RIGHT : Key.DOWN));
                paint(root, 8, 8);
                assertEquals(20, root.preferredDivider(target));
                assertEquals(2, events.size());
                paint(root, 30, 30);
                assertEquals(20, root.effectiveDivider(target));
                root.handle(new Input(horizontal ? Key.LEFT : Key.UP));
                paint(root, 30, 30);
                assertEquals(19, root.preferredDivider(target));
                root.click(horizontal ? 19 : 0, horizontal ? 0 : 19);
                root.handle(new Input(Key.DRAG, horizontal ? 15 : 0, horizontal ? 0 : 15));
                root.handle(new Input(Key.RELEASE, horizontal ? 15 : 0, horizontal ? 0 : 15));
                paint(root, 30, 30);
                assertEquals(15, root.preferredDivider(target));
                assertThrows(IllegalArgumentException.class, () -> root.preferDivider(target, 65536));
                assertThrows(IllegalArgumentException.class, () -> root.dividerTarget("tabs"));
                Root.Window other = root.open(tree(horizontal), "first", new Rect(0, 0, 20, 20), false);
                assertThrows(IllegalArgumentException.class, () -> root.preferredDivider(target));
                Observation.Target expired = root.dividerTarget("pane");
                other.close();
                assertThrows(IllegalArgumentException.class, () -> root.effectiveDivider(expired));
            }
        }
    }

    @Test
    void roundTripMatchesLiveWindowsAndKeepsUnlistedState() throws IOException {
        Path path = directory.resolve("state");
        try (Root root = root(); Resources resources = new Resources("test")) {
            WorkspaceLayout layout = layout(root);
            assertEquals(List.of("missing"), layout.restore());
            Root.Window left = layout.open("left").title("Tool");
            root.select("tabs", 1);
            root.preferDivider(root.dividerTarget("pane"), 18);
            layout.open("right").title("Tool").zoom();
            root.preferDivider(root.dividerTarget("pane"), 7);
            left.raise();
            assertEquals(Outcome.SUCCEEDED, finish(resources, layout.save(resources)));
            byte[] original = Files.readAllBytes(path);
            assertEquals(Outcome.SUCCEEDED, finish(resources, layout.save(resources)));
            assertArrayEquals(original, Files.readAllBytes(path));
        }
        try (Root root = root()) {
            WorkspaceLayout layout = layout(root);
            Root.Window existing = layout.open("right");
            Root.Window extra = root.open(tree(false), "first", new Rect(0, 0, 20, 10), false);
            assertEquals(List.of(), layout.restore());
            assertEquals(4, root.windows());
            assertTrue(extra.open());
            assertSame(existing, layout.open("right"));
            Root.Window left = layout.open("left");
            assertSame(left, root.activeWindow().orElseThrow());
            paint(root, 12, 7);
            assertEquals("second", root.selectedTab("tabs").id());
            assertEquals(18, root.preferredDivider(root.dividerTarget("pane")));
            assertTrue(root.effectiveDivider(root.dividerTarget("pane")) < 18);
            paint(root, 80, 24);
            assertEquals(18, root.effectiveDivider(root.dividerTarget("pane")));
            assertEquals(left.bounds(), left.effectiveBounds());
            assertTrue(existing.zoomed());
            existing.raise();
            assertEquals(7, root.preferredDivider(root.dividerTarget("pane")));
        }
    }

    @Test
    void invalidFilesNeverInvokeFactoriesOrAllowReplacement() throws IOException {
        Path path = directory.resolve("state");
        for (String file : List.of("workspace 2 demo -\n", "workspace 1 other -\n",
                "workspace 1 demo -\nleft 0 0 0 1 0 - - - -1\n", "x".repeat(8193))) {
            Files.writeString(path, file);
            try (Root root = root(); Resources resources = new Resources("test")) {
                WorkspaceLayout layout = layout(root);
                assertEquals(List.of("invalid"), layout.restore());
                assertEquals(1, root.windows());
                assertThrows(IllegalStateException.class, () -> layout.save(resources));
            }
        }
    }

    @Test
    void unavailableEntriesDoNotSuppressLaterValidWindows() throws IOException {
        Files.writeString(directory.resolve("state"), "workspace 1 demo right\n"
                + "retired 0 0 20 10 0 - - - -1\n"
                + "fail 0 0 20 10 0 - - - -1\n"
                + "left 0 0 20 10 0 tabs renamed pane 3\n"
                + "right 1 1 21 11 0 tabs second pane 4\n");
        try (Root root = root()) {
            WorkspaceLayout layout = layout(root);
            layout.register("fail", () -> { throw new IllegalStateException(); }, null,
                    new Rect(0, 0, 10, 5), null, null);
            assertThrows(IllegalArgumentException.class, () -> layout.register("left", () -> tree(true),
                    null, new Rect(0, 0, 10, 5), null, null));
            layout.open("left").raise();
            root.enabled("first", false);
            assertEquals(List.of("retired: unavailable", "fail: creation failed", "left: tab unavailable"),
                    layout.restore());
            assertEquals(3, root.windows());
            assertEquals("second", root.selectedTab("tabs").id());
        }
    }

    @Test
    void partialCoverRepaintsOnlyExposedContent() {
        try (Root root = root()) {
            String[] label = {"AAAAAAAAAAAAAAAAAAAA"};
            Root.Window back = root.open(Node.rows("back", Node.leaf("text", Controls.text(() -> label[0])),
                    Node.leaf("editor", Controls.input("Edit"))), "editor",
                    new Rect(0, 0, 24, 6), false).managed(true);
            Root.Window front = root.open(Node.leaf("text", Controls.input("FRONT")), "text",
                    new Rect(12, 0, 16, 6), false).managed(true);
            Frame first = paint(root, 40, 10);
            label[0] = "BBBBBBBBBBBBBBBBBBBB";
            root.invalidate();
            Frame changed = paint(root, 40, 10);
            List<String> rows = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                rows.add(changed.row(i));
            }
            assertTrue(rows.stream().anyMatch(row -> row.contains("BBBB")), rows.toString());
            assertTrue(rows.stream().anyMatch(row -> row.contains("FRONT")), rows.toString());
            for (int i = 0; i < 6; i++) {
                assertEquals(first.row(i).substring(12), changed.row(i).substring(12));
            }
            assertTrue(back.exposed() < back.bounds().width() * back.bounds().height());
            assertSame(front, root.activeWindow().orElseThrow());
        }
    }

    @Test
    void guardedWriteRejectsConflictAndUnknownRetry() throws IOException {
        Path path = directory.resolve("state");
        try (Root root = root(); Resources resources = new Resources("test")) {
            WorkspaceLayout layout = layout(root);
            layout.restore();
            Files.writeString(path, "external");
            assertEquals(Outcome.FAILED, finish(resources, layout.save(resources)));
            assertEquals("external", Files.readString(path));
        }
        Files.delete(path);
        try (Root root = root(); Resources resources = new Resources("test")) {
            LocalDocumentStore store = new LocalDocumentStore(directory) {
                @Override
                void afterPublish(Path target) throws IOException {
                    throw new IOException("Acknowledgement lost");
                }
            };
            WorkspaceLayout layout = new WorkspaceLayout(root, path, "demo", true, store);
            layout.restore();
            Resources.Mutation mutation = layout.save(resources);
            assertEquals(Outcome.UNKNOWN, finish(resources, mutation));
            assertThrows(IllegalStateException.class, () -> layout.save(resources));
            assertEquals("workspace 1 demo -\n", Files.readString(path));
            long deadline = System.nanoTime() + 5_000_000_000L;
            while (!mutation.canReconcile()) {
                assertTrue(System.nanoTime() < deadline);
                resources.advance();
                Thread.yield();
            }
            resources.reconcile(mutation, Outcome.SUCCEEDED);
            assertEquals(Outcome.SUCCEEDED, mutation.outcome());
        }
    }

    @Test
    void retirementCancelsPendingWriteAndRejectsLateCalls() {
        try (Root root = root(); Resources resources = new Resources("test")) {
            WorkspaceLayout layout = layout(root);
            layout.open("left");
            Resources.Mutation mutation = layout.save(resources);
            root.close();
            assertTrue(List.of(Outcome.UNKNOWN, Outcome.CANCELLED_BEFORE_DISPATCH).contains(mutation.outcome()));
            assertThrows(IllegalStateException.class, () -> layout.save(resources));
            assertThrows(IllegalStateException.class, () -> layout.open("left"));
        }
    }

    @Test
    void disabledPageFallsBackAndAppearanceSurvives() throws IOException {
        Files.writeString(directory.resolve("state"), "workspace 1 demo left\n"
                + "left 0 0 20 10 0 tabs second pane 5\n");
        try (Application app = Application.desktop()) {
            app.workspace(Application.Workspace.DARK);
            Root root = app.root();
            WorkspaceLayout layout = layout(root);
            layout.open("left");
            root.enabled("second", false);
            assertEquals(List.of("left: tab unavailable"), layout.restore());
            paint(root, 80, 24);
            assertEquals("first", root.selectedTab("tabs").id());
            assertEquals(Application.Workspace.DARK, app.workspace());
        }
    }

    @Test
    void guardedAdmissionAndNoClobber() throws IOException {
        Path path = directory.resolve("state");
        try (Root root = root(); Resources resources = new Resources("test")) {
            WorkspaceLayout layout = layout(root);
            layout.open("left");
            WorkspaceLayout other = new WorkspaceLayout(root, path, "demo", false);
            Resources.Mutation write = layout.save(resources);
            assertEquals(Outcome.BUSY, other.save(resources).outcome());
            assertEquals(Outcome.SUCCEEDED, finish(resources, write));
            assertEquals(Outcome.FAILED, finish(resources, other.save(resources)));
            assertTrue(Files.readString(path).contains("left"));
        }
    }

    @Test
    void refusesLinksAndExcessRegistrations() throws IOException {
        Path file = directory.resolve("other");
        Files.writeString(file, "external");
        Files.createSymbolicLink(directory.resolve("state"), file);
        try (Root root = root()) {
            WorkspaceLayout layout = layout(root);
            for (int i = 0; i < 13; i++) {
                layout.register("tool" + i, () -> tree(true), "first", new Rect(0, 0, 20, 10), null, null);
            }
            assertThrows(IllegalArgumentException.class, () -> layout.register("extra", () -> tree(true),
                    "first", new Rect(0, 0, 20, 10), null, null));
            assertEquals(List.of("inaccessible"), layout.restore());
            assertEquals("external", Files.readString(file));
        }
    }

    @Test
    void fittedGestureUsesVisibleOriginAndPreservesNoOp() {
        try (Root root = root()) {
            root.glyphs(GlyphSet.MODERN);
            Rect preferred = new Rect(60, 2, 20, 10);
            Root.Window window = root.open(tree(true), "first", preferred, false).managed(true).title("Tool");
            paint(root, 40, 16);
            root.handle(new Input(Key.MNEMONIC, "m"));
            root.handle(new Input(Key.RIGHT));
            assertEquals(preferred, window.bounds());
            root.handle(new Input(Key.LEFT));
            assertEquals(new Rect(19, 2, 20, 10), window.bounds());
            root.handle(new Input(Key.ENTER));
            paint(root, 40, 16);
            root.click(38, 11);
            root.handle(new Input(Key.DRAG, 36, 11));
            root.handle(new Input(Key.RELEASE, 36, 11));
            assertEquals(18, window.bounds().width());
        }
    }

    @Test
    void geometryListenerCanSupersedeRestoreBeforeZoom() throws IOException {
        Files.writeString(directory.resolve("state"), "workspace 1 demo left\n"
                + "left 0 0 20 10 1 tabs second pane 5\n");
        try (Root root = root()) {
            WorkspaceLayout layout = layout(root);
            Root.Window left = layout.open("left");
            Root.Window right = layout.open("right");
            left.addGeometryListener(change -> right.raise());
            assertEquals(List.of("left: changed", "active unavailable"), layout.restore());
            assertFalse(left.zoomed());
            assertSame(right, root.activeWindow().orElseThrow());
        }
    }

    @Test
    void dirtyDocumentAndPopupSurviveArrangementAndSave() throws IOException {
        try (Root root = root(); Resources resources = new Resources("test")) {
            DocumentEditor editor = new DocumentEditor();
            WorkspaceLayout layout = layout(root);
            layout.register("editor", () -> Node.leaf("document", editor), "document",
                    new Rect(2, 2, 30, 12), null, null);
            Root.Window document = layout.open("editor");
            assertTrue(editor.insert("Private draft"));
            paint(root, 80, 24);
            root.context("document", Controls.menu("Actions", List.of(new Controls.Group("Tools",
                    List.of(new Command("tile", "Tile", () -> true, root::tile))))));
            root.popup();
            assertThrows(IllegalStateException.class, root::cascade);
            assertThrows(IllegalStateException.class, () -> layout.save(resources));
            root.handle(new Input(Key.ESCAPE));
            paint(root, 80, 24);
            assertTrue(root.tile());
            Resources.Mutation write = layout.save(resources);
            assertTrue(root.cascade());
            assertEquals(Outcome.SUCCEEDED, finish(resources, write));
            assertTrue(editor.dirty());
            assertEquals("Private draft", editor.text());
            assertSame(document, root.activeWindow().orElseThrow());
            String saved = Files.readString(directory.resolve("state"));
            assertFalse(saved.contains("Private draft"));
            assertTrue(saved.contains("editor 0 0 80 24"));
        }
    }

    @Test
    void cancellationDoesNotAuthorizeAutomaticRetry() {
        try (Root root = root(); Resources resources = new Resources("test")) {
            WorkspaceLayout layout = layout(root);
            layout.open("right");
            Resources.Mutation mutation = layout.save(resources);
            mutation.cancel();
            Outcome outcome = finish(resources, mutation);
            assertTrue(List.of(Outcome.UNKNOWN, Outcome.CANCELLED_BEFORE_DISPATCH,
                    Outcome.CONFIRMED_CANCELLED, Outcome.SUCCEEDED).contains(outcome));
            if (outcome == Outcome.UNKNOWN) {
                assertThrows(IllegalStateException.class, () -> layout.save(resources));
            }
        }
    }
}
