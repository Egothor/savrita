/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.graphics;

import java.awt.Color;
import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Raster;
import org.egothor.savrita.render.RasterScreen;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DrawingCanvasTest {
    static Root root(View view) {
        Node tree = Node.rows("tree", Node.leaf("graphic", view).size(1, 1, 1),
                Node.leaf("field", canvas -> {}).size(1, 1, 0));
        Root root = new Root(tree, "field", 1, 1,
                new Theme(":root { background-color: #000000 } split { separation: none }"));
        root.glyphs(GlyphSet.EXTENDED);
        return root;
    }

    static Frame paint(Root root, int width, int height) {
        Screen.Profile profile = new Screen.Profile(width, height, false, Palette.RGB, true);
        root.updateProfile(profile);
        Frame frame = new Frame(profile);
        root.paint(frame, new Rect(0, 0, width, height));
        return frame;
    }

    @Test
    void transformsAndClipsInLogicalCoordinatesAndRepaintsForThemeChanges() {
        List<DrawingCanvas.Context> contexts = new ArrayList<>();
        DrawingCanvas view = new DrawingCanvas(2, 2, (graphics, context) -> {
            contexts.add(context);
            assertEquals(new AffineTransform(2, 0, 0, 2, 2, 0), graphics.getTransform());
            assertEquals(new Rectangle(0, 0, 2, 2), graphics.getClipBounds());
            graphics.setColor(Color.RED);
            graphics.fillRect(-10, -10, 22, 22);
        });
        try (Root root = root(view)) {
            assertTrue(contexts.isEmpty());
            Frame first = paint(root, 8, 3);
            assertEquals(List.of(new DrawingCanvas.Context(2, 2, new Rect(0, 0, 8, 2), 0)), contexts);
            assertEquals(0, first.ink(1, 0).foreground());
            assertEquals(0xff0000, first.ink(2, 0).foreground());
            assertEquals(0xff0000, first.ink(5, 1).background());
            assertEquals(0, first.ink(6, 1).background());
            root.theme(new Theme(":root { background-color: #123456 } split { separation: none }"));
            Frame themed = paint(root, 8, 3);
            assertEquals(0x123456, contexts.getLast().background());
            assertEquals(0x123456, themed.ink(1, 0).foreground());
            assertEquals(0x123456, themed.ink(7, 1).background());
            paint(root, 8, 3);
            assertEquals(2, contexts.size());
        }
    }

    @Test
    void excludesEmptyClippedAndRetiredAllocationsFromPointerDispatch() {
        long initial = Images.usage().bytes();
        List<Rect> visits = new ArrayList<>();
        DrawingCanvas view = new DrawingCanvas(4, 2, (graphics, context) -> {
            visits.add(context.viewport());
            graphics.setColor(Color.GREEN);
            graphics.fillRect(0, 0, 4, 2);
        });
        List<Double> points = new ArrayList<>();
        view.onPoint((x, y) -> {
            points.add(x);
            points.add(y);
        });
        Node scroll = Node.scroll("scroll", false, Node.leaf("graphic", view).size(4, 4, 0),
                Node.leaf("field", canvas -> {}).size(4, 4, 0));
        Theme theme = new Theme(":root { background-color: #000000 } split { separation: none }");
        try (Root root = new Root(scroll, "field", 1, 1, theme)) {
            root.glyphs(GlyphSet.EXTENDED);
            paint(root, 5, 3);
            root.scroll("scroll", 0);
            Frame clipped = paint(root, 5, 3);
            assertEquals(new Rect(0, 0, 4, 3), visits.getLast());
            assertEquals(0x00ff00, clipped.ink(0, 1).foreground());
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertFalse(view.hit(1, 4));
            assertTrue(points.isEmpty());
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 1));
            assertEquals(List.of(0.5, 1.0), points);
            root.scroll("scroll", 4);
            paint(root, 5, 3);
            assertEquals(initial, Images.usage().bytes());
            assertFalse(view.hit(1, 0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 1));
            assertEquals(2, points.size());
            root.scroll("scroll", 0);
            paint(root, 5, 3);
            root.replace("graphic", Node.leaf("graphic", canvas -> {}));
            paint(root, 5, 3);
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 1));
            assertEquals(2, points.size());
            assertThrows(IllegalStateException.class, () -> view.hit(1, 0));
        }
        assertEquals(initial, Images.usage().bytes());
    }

    @Test
    void waitsForFirstVisibleAllocationAndReleasesRemovedGenerations() {
        long initial = Images.usage().bytes();
        AtomicInteger calls = new AtomicInteger();
        DrawingCanvas view = new DrawingCanvas(1, 2, (graphics, context) -> calls.incrementAndGet());
        try (Root root = root(view)) {
            root.visible("graphic", false);
            paint(root, 1, 2);
            assertEquals(0, calls.get());
            assertEquals(initial, Images.usage().bytes());
            root.visible("graphic", true);
            root.update(new Rect(0, 0, 0, 0), Palette.RGB);
            assertEquals(0, calls.get());
            assertFalse(view.hit(0, 0));
            paint(root, 1, 2);
            assertEquals(1, calls.get());
            assertTrue(Images.usage().bytes() > initial);
            root.visible("graphic", false);
            paint(root, 1, 2);
            assertEquals(initial, Images.usage().bytes());
            view.invalidate();
            paint(root, 1, 2);
            assertEquals(1, calls.get());
            root.visible("graphic", true);
            paint(root, 1, 2);
            assertEquals(2, calls.get());
        }
        assertEquals(initial, Images.usage().bytes());
    }

    @Test
    void acceptsOneCellAndRejectsLetterboxAndStalePointsBeforeTheNextPaint() {
        AtomicInteger calls = new AtomicInteger();
        List<Double> points = new ArrayList<>();
        DrawingCanvas view = new DrawingCanvas(1, 2, (graphics, context) -> {
            calls.incrementAndGet();
            graphics.setColor(Color.RED);
            graphics.fillRect(0, 0, 1, 1);
        });
        view.onPoint((x, y) -> {
            points.add(x);
            points.add(y);
        });
        try (Root root = root(view)) {
            Frame tiny = paint(root, 1, 2);
            assertEquals("▀", tiny.row(0));
            assertEquals(0xff0000, tiny.ink(0, 0).foreground());
            assertEquals(0, tiny.ink(0, 0).background());
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertEquals(List.of(0.5, 1.0), points);
            paint(root, 3, 2);
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 2, 0));
            assertEquals(2, points.size());
            view.replace((graphics, context) -> calls.incrementAndGet());
            root.handle(new Screen.Input(Screen.Key.CLICK, 1, 0));
            assertEquals(2, points.size());
            paint(root, 3, 2);
            root.handle(new Screen.Input(Screen.Key.CLICK, 1, 0));
            assertEquals(List.of(0.5, 1.0, 0.5, 1.0), points);
            assertEquals(3, calls.get());
        }
    }

    @Test
    void keepsLogicalCoordinatesAcrossMetricAndProfileChanges() throws IOException {
        List<AffineTransform> transforms = new ArrayList<>();
        List<Double> points = new ArrayList<>();
        DrawingCanvas view = new DrawingCanvas(4, 4, (graphics, context) -> {
            transforms.add(graphics.getTransform());
            graphics.setColor(Color.RED);
            graphics.fillRect(0, 0, 4, 4);
        });
        view.onPoint((x, y) -> {
            points.add(x);
            points.add(y);
        });
        try (Root root = root(view); SamplingScreen screen = new SamplingScreen()) {
            Renderer renderer = new Renderer(screen);
            screen.metrics = new Raster.Metrics(10, 20, false);
            screen.present(root, renderer);
            assertEquals(new AffineTransform(10, 0, 0, 10, 0, 0), transforms.getLast());
            assertEquals(new Rect(0, 0, 4, 2), screen.placements.getFirst().box());
            assertEquals(40, screen.placements.getFirst().raster().width());
            assertEquals(40, screen.placements.getFirst().raster().height());
            root.handle(new Screen.Input(Screen.Key.CLICK, 1, 0));
            screen.present(root, renderer);
            assertEquals(1, transforms.size());
            screen.metrics = new Raster.Metrics(10, 10, false);
            screen.present(root, renderer);
            assertEquals(new AffineTransform(5, 0, 0, 5, 10, 0), transforms.getLast());
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 1, 0));
            assertEquals(List.of(1.5, 1.0, 1.0, 1.0), points);
            screen.profile = new Screen.Profile(4, 3, true, Palette.RGB, true);
            Frame fallback = screen.present(root, renderer);
            assertTrue(screen.placements.isEmpty());
            assertEquals(new AffineTransform(), transforms.getLast());
            assertEquals("::::", fallback.row(0));
            root.handle(new Screen.Input(Screen.Key.CLICK, 1, 0));
            assertEquals(List.of(1.5, 1.0, 1.0, 1.0, 1.5, 1.0), points);
            assertEquals(3, transforms.size());
        }
    }

    @Test
    void clipsFitsAndRetiresOnlyOnRelevantChanges() {
        long initial = Images.usage().bytes();
        AtomicInteger calls = new AtomicInteger();
        DrawingCanvas view = new DrawingCanvas(2, 2, (graphics, context) -> {
            calls.incrementAndGet();
            graphics.setColor(Color.RED);
            graphics.fillRect(-10, -10, 20, 20);
            graphics.setColor(Color.BLUE);
            graphics.fillRect(0, 1, 2, 1);
        });
        try (Root root = root(view)) {
            Frame frame = paint(root, 4, 2);
            assertEquals(0, frame.ink(0, 0).foreground());
            assertEquals(0xff0000, frame.ink(1, 0).foreground());
            assertEquals(0x0000ff, frame.ink(1, 0).background());
            assertEquals(0, frame.ink(3, 0).foreground());
            paint(root, 4, 2);
            assertEquals(1, calls.get());
            view.invalidate();
            view.invalidate();
            paint(root, 4, 2);
            assertEquals(2, calls.get());
            paint(root, 1, 2);
            assertEquals(3, calls.get());
            root.visible("graphic", false);
            paint(root, 1, 2);
            assertEquals(3, calls.get());
            assertEquals(initial, Images.usage().bytes());
            root.visible("graphic", true);
            paint(root, 1, 2);
            assertEquals(4, calls.get());
            root.replace("graphic", Node.leaf("graphic", canvas -> {}));
            assertThrows(IllegalStateException.class, view::invalidate);
        }
        assertEquals(initial, Images.usage().bytes());
    }

    @Test
    void failedPainterDoesNotRetryUntilReplacement() {
        AtomicInteger calls = new AtomicInteger();
        DrawingCanvas.Painter painter = (graphics, context) -> {
            calls.incrementAndGet();
            throw new IllegalStateException("private data");
        };
        assertThrows(IllegalArgumentException.class, () -> new DrawingCanvas(0, 1, painter));
        DrawingCanvas view = new DrawingCanvas(1, 1, painter);
        try (Root root = root(view)) {
            assertTrue(paint(root, 6, 3).row(0).startsWith("[!]"));
            paint(root, 6, 3);
            assertEquals(1, calls.get());
            assertFalse(view.hit(0, 0));
            view.replace((graphics, context) -> {
                assertThrows(IllegalStateException.class, view::invalidate);
                painter.paint(graphics, context);
            });
            paint(root, 6, 3);
            assertEquals(2, calls.get());
            assertThrows(NullPointerException.class, () -> view.replace(null));
            view.replace((graphics, context) -> {
                graphics.setColor(Color.GREEN);
                graphics.fillRect(0, 0, 1, 1);
            });
            assertEquals(0x00ff00, paint(root, 6, 3).ink(2, 0).foreground());
            assertEquals(2, calls.get());
        }
    }

    @Test
    void routesClicksOnlyToLiveContent() {
        DrawingCanvas view = new DrawingCanvas(4, 4, (graphics, context) -> {});
        List<Double> points = new ArrayList<>();
        view.onPoint((x, y) -> {
            points.add(x);
            points.add(y);
        });
        Screen.Profile profile = new Screen.Profile(8, 3, false, Palette.RGB, true);
        try (Root root = root(view); Automation ui = new Automation(profile, root)) {
            ui.send(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertTrue(points.isEmpty());
            ui.send(new Screen.Input(Screen.Key.CLICK, 2, 0));
            assertEquals(List.of(0.5, 1.0), points);
            assertEquals("field", root.focused());
            view.invalidate();
            assertFalse(view.hit(0, 2));
            ui.tick();
            root.enabled("graphic", false);
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.CLICK, 2, 0));
            assertEquals(2, points.size());
            view.onPoint(null);
        }
    }

    @Test
    void mapsOppositeEdgesAndExcludesCoveredCells() {
        DrawingCanvas view = new DrawingCanvas(20, 14, (graphics, context) -> {});
        List<Double> points = new ArrayList<>();
        view.onPoint((x, y) -> {
            points.add(x);
            points.add(y);
        });
        try (Root root = root(view)) {
            paint(root, 20, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 19, 6));
            assertEquals(List.of(19.5, 13.0), points);
            Root.Window window = root.open(Node.leaf("window", canvas -> {}), "window",
                    new Rect(3, 1, 12, 5), false);
            paint(root, 20, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 5, 2));
            assertEquals(2, points.size());
            window.close();
            paint(root, 20, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertEquals(List.of(19.5, 13.0, 0.5, 1.0), points);
        }
    }

    @Test
    void modalScopeBlocksClickAndKeyboardEquivalentUsesNormalDispatch() {
        AtomicInteger actions = new AtomicInteger();
        DrawingCanvas view = new DrawingCanvas(20, 14, (graphics, context) -> {});
        view.onPoint((x, y) -> actions.incrementAndGet());
        try (Root root = root(view)) {
            root.mnemonic('p', new Command("mark", "Mark", () -> true, actions::incrementAndGet));
            paint(root, 20, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertEquals(1, actions.get());
            Root.Window dialog = root.open(Node.leaf("dialog", canvas -> {}), "dialog", new Rect(3, 1, 12, 5), true);
            paint(root, 20, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertEquals(1, actions.get());
            dialog.close();
            paint(root, 20, 8);
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertEquals(2, actions.get());
            root.handle(new Screen.Input(Screen.Key.MNEMONIC, "p"));
            assertEquals(3, actions.get());
        }
    }

    @Test
    void reconcilesNativeExposureAcrossWindowsMenusAndScrolling() throws IOException {
        DrawingCanvas view = new DrawingCanvas(20, 14, (graphics, context) -> {
            graphics.setColor(Color.GREEN);
            graphics.fillRect(0, 0, 20, 14);
        });
        try (Root root = root(view); SamplingScreen screen = new SamplingScreen()) {
            screen.profile = new Screen.Profile(20, 8, false, Palette.RGB, true);
            screen.metrics = new Raster.Metrics(1, 2, false);
            Renderer renderer = new Renderer(screen);
            Frame initial = screen.present(root, renderer);
            assertEquals(1, screen.placements.size());
            assertEquals(0x00ff00, initial.ink(0, 0).foreground());
            Root.Window window = root.open(Node.leaf("window", canvas -> {}), "window",
                    new Rect(3, 1, 12, 5), false);
            Frame partial = screen.present(root, renderer);
            assertTrue(screen.placements.isEmpty());
            assertEquals(initial.ink(0, 0), partial.ink(0, 0));
            assertNotEquals(initial.ink(5, 2), partial.ink(5, 2));
            window.close();
            assertEquals(initial.row(2), screen.present(root, renderer).row(2));
            assertEquals(1, screen.placements.size());
            Root.Window dialog = root.open(Node.leaf("dialog", canvas -> {}), "dialog",
                    new Rect(0, 0, 20, 8), true);
            screen.present(root, renderer);
            assertTrue(screen.placements.isEmpty());
            dialog.close();
            screen.present(root, renderer);
            assertEquals(1, screen.placements.size());
            Command action = new Command("mark", "Mark", () -> true, view::invalidate);
            root.context("tree", Controls.menu("Actions", List.of(new Controls.Group("Plot", List.of(action)))));
            root.popup();
            screen.present(root, renderer);
            assertTrue(screen.placements.isEmpty());
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            screen.present(root, renderer);
            assertEquals(1, screen.placements.size());
            root.visible("graphic", false);
            screen.present(root, renderer);
            assertTrue(screen.placements.isEmpty());
        }
        Node scroll = Node.scroll("scroll", false,
                Node.leaf("graphic", new DrawingCanvas(4, 4, (graphics, context) -> {})).size(4, 4, 0),
                Node.leaf("field", canvas -> {}).size(4, 4, 0));
        try (Root root = new Root(scroll, "field", 1, 1, new Theme("split { separation: none }"));
             SamplingScreen screen = new SamplingScreen()) {
            root.glyphs(GlyphSet.EXTENDED);
            screen.profile = new Screen.Profile(5, 4, false, Palette.RGB, true);
            screen.metrics = new Raster.Metrics(1, 2, false);
            Renderer renderer = new Renderer(screen);
            screen.present(root, renderer);
            root.scroll("scroll", 0);
            screen.present(root, renderer);
            assertEquals(1, screen.placements.size());
            root.scroll("scroll", 1);
            screen.present(root, renderer);
            assertTrue(screen.placements.isEmpty());
            root.scroll("scroll", 0);
            screen.present(root, renderer);
            assertEquals(1, screen.placements.size());
        }
    }

    @Test
    void emptyAndClearedImagesDoNotRequestGraphicsMetrics() throws IOException {
        ImageView view = new ImageView(null, "none");
        try (Root root = root(view); SamplingScreen screen = new SamplingScreen()) {
            Renderer renderer = new Renderer(screen);
            screen.metrics = new Raster.Metrics(1, 2, false);
            assertEquals("none", screen.present(root, renderer).row(0));
            assertEquals(0, screen.requests);
            assertTrue(view.set(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB)));
            screen.present(root, renderer);
            assertTrue(screen.requests > 0);
            int before = screen.requests;
            view.clear();
            assertEquals("none", screen.present(root, renderer).row(0));
            assertEquals(before, screen.requests);
            assertTrue(screen.placements.isEmpty());
        }
    }

    private static final class SamplingScreen implements RasterScreen {
        private Profile profile = new Profile(4, 3, false, Palette.RGB, true);
        private Raster.Metrics metrics;
        private int requests;
        private List<Placement> placements = List.of();

        Frame present(Root root, Renderer renderer) throws IOException {
            root.updateProfile(profile);
            Frame frame = renderer.nextFrame(profile);
            root.paint(frame, new Rect(0, 0, profile.columns(), profile.rows()));
            renderer.present(frame);
            return frame;
        }

        @Override
        public Profile profile() {
            return profile;
        }

        @Override
        public Raster.Metrics metrics() {
            requests++;
            return metrics;
        }

        @Override
        public List<Rect> reconcile(List<Placement> proposed) {
            placements = List.copyOf(proposed);
            return List.of();
        }

        @Override
        public boolean place() {
            return false;
        }

        @Override
        public boolean refresh() {
            return false;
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
    }
}
