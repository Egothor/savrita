/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.graphics;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.FutureTask;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ImageViewTest {
    @Test
    void displaysDecodedPngAndJpegThroughOwnerTicketsWithoutRereadingSources() throws Exception {
        BufferedImage source = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                source.setRGB(x, y, 0x808080);
            }
        }
        try (ImageView view = new ImageView(null, "pending"); Root root = DrawingCanvasTest.root(view)) {
            for (String format : new String[]{"PNG", "JPEG"}) {
                ImageView.Update ticket = view.ticket();
                byte[] encoded = encode(source, format);
                FutureTask<BufferedImage> decode = new FutureTask<>(() ->
                        Images.decode(new ByteArrayInputStream(encoded)));
                Thread.ofVirtual().start(decode).join();
                BufferedImage decoded = decode.get();
                assertTrue(ticket.apply(decoded));
                decoded.setRGB(0, 0, 0xff0000);
                Frame frame = DrawingCanvasTest.paint(root, 2, 2);
                assertEquals(0x808080, frame.ink(0, 0).foreground());
                assertEquals(0x808080, frame.ink(1, 0).background());
                long conversions = Images.usage().conversions();
                assertEquals(frame.ink(0, 0), DrawingCanvasTest.paint(root, 2, 2).ink(0, 0));
                assertEquals(conversions, Images.usage().conversions());
                assertFalse(ticket.apply(source));
                view.clear();
                assertEquals("pe", DrawingCanvasTest.paint(root, 2, 2).row(0));
            }
        }
    }

    private static byte[] encode(BufferedImage source, String format) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            assertTrue(ImageIO.write(source, format, output));
        }
        return bytes.toByteArray();
    }

    @Test
    void releasesSourceAndRejectsLateCompletionOnReplacement() {
        long initial = Images.usage().bytes();
        BufferedImage source = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ImageView view = new ImageView(source, "source");
        try (Root root = DrawingCanvasTest.root(view)) {
            DrawingCanvasTest.paint(root, 2, 2);
            assertTrue(Images.usage().bytes() > initial + 16);
            assertFalse(view.focusable());
            root.handle(new Screen.Input(Screen.Key.CLICK, 0, 0));
            assertEquals("field", root.focused());
            ImageView.Update cleared = view.ticket();
            view.clear();
            assertFalse(cleared.apply(source));
            assertEquals(initial, Images.usage().bytes());
            assertTrue(view.set(source));
            DrawingCanvasTest.paint(root, 2, 2);
            ImageView.Update retired = view.ticket();
            root.replace("graphic", Node.leaf("graphic", canvas -> {}));
            assertFalse(retired.apply(source));
            assertThrows(IllegalStateException.class, () -> view.set(source));
            assertEquals(initial, Images.usage().bytes());
        }
    }

    @Test
    void limitsAndSanitizesAlternativesAndRejectsDimensionsBeforeCopying() {
        assertThrows(IllegalArgumentException.class, () -> new ImageView(null, "x".repeat(257)));
        BufferedImage oversized = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB) {
            @Override
            public int getWidth() {
                return 4096;
            }

            @Override
            public int getHeight() {
                return 4096;
            }

            @Override
            public int[] getRGB(int x, int y, int width, int height, int[] pixels, int offset, int stride) {
                throw new AssertionError("Rejected source must never be copied");
            }
        };
        try (ImageView view = new ImageView(null, "a\u009bb\u202ec\u2028d\r\ne")) {
            assertEquals("a b c d  e", view.alternative());
            assertFalse(view.set(oversized));
            try (Root root = DrawingCanvasTest.root(view)) {
                assertEquals("a", DrawingCanvasTest.paint(root, 1, 2).row(0));
                assertEquals("a b c d  e", DrawingCanvasTest.paint(root, 10, 2).row(0));
            }
        }
    }

    @Test
    void isolatesSourceAndCompositesOntoBackground() {
        BufferedImage source = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, 0xffff0000);
        source.setRGB(1, 0, 0x8000ff00);
        source.setRGB(0, 1, 0xff0000ff);
        ImageView view = new ImageView(source, "alt\033[31m");
        source.setRGB(0, 0, 0xff000000);
        try (Root root = DrawingCanvasTest.root(view)) {
            Frame frame = DrawingCanvasTest.paint(root, 2, 2);
            assertEquals(0xff0000, frame.ink(0, 0).foreground());
            assertEquals(0x0000ff, frame.ink(0, 0).background());
            assertEquals(0x008000, frame.ink(1, 0).foreground());
            assertEquals(0, frame.ink(1, 0).background());
            assertTrue(view.set(source));
            assertEquals(0, DrawingCanvasTest.paint(root, 2, 2).ink(0, 0).foreground());
            view.clear();
            assertEquals("alt [31m", view.alternative());
            assertTrue(DrawingCanvasTest.paint(root, 10, 2).row(0).startsWith("alt [31m"));
        }
    }

    @Test
    void fitsAndCropsAroundCenter() {
        BufferedImage source = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 2; y++) {
            source.setRGB(0, y, 0xff0000);
            source.setRGB(1, y, 0x00ff00);
            source.setRGB(2, y, 0x0000ff);
            source.setRGB(3, y, 0xffffff);
        }
        ImageView view = new ImageView(source, "bands");
        try (Root root = DrawingCanvasTest.root(view)) {
            Frame contain = DrawingCanvasTest.paint(root, 8, 2);
            assertEquals(0, contain.ink(0, 0).foreground());
            assertEquals(0xff0000, contain.ink(2, 0).foreground());
            assertEquals(0xffffff, contain.ink(5, 0).background());
            assertEquals(0, contain.ink(7, 0).background());
            view.fit(ImageView.Fit.COVER);
            Frame crop = DrawingCanvasTest.paint(root, 2, 2);
            assertEquals(0x00ff00, crop.ink(0, 0).foreground());
            assertEquals(0x0000ff, crop.ink(1, 0).foreground());
            view.fit(ImageView.Fit.STRETCH);
            Frame stretch = DrawingCanvasTest.paint(root, 4, 4);
            for (int y = 0; y < 3; y++) {
                assertEquals(0xff0000, stretch.ink(0, y).foreground());
                assertEquals(0x00ff00, stretch.ink(1, y).background());
                assertEquals(0x0000ff, stretch.ink(2, y).foreground());
                assertEquals(0xffffff, stretch.ink(3, y).background());
            }
        }
    }

    @Test
    void rejectsLateUpdatesAndExcessiveSources() {
        long initial = Images.usage().bytes();
        BufferedImage pixel = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        ImageView.Update retired;
        try (ImageView view = new ImageView(null, "pending")) {
            ImageView.Update stale = view.ticket();
            ImageView.Update current = view.ticket();
            assertFalse(stale.apply(pixel));
            assertTrue(current.apply(pixel));
            assertFalse(current.apply(pixel));
            assertEquals(initial + 4, Images.usage().bytes());
            assertFalse(view.set(new BufferedImage(4097, 1, BufferedImage.TYPE_INT_RGB)));
            assertEquals(initial, Images.usage().bytes());
            retired = view.ticket();
        }
        assertFalse(retired.apply(pixel));
        assertEquals(initial, Images.usage().bytes());
    }
}
