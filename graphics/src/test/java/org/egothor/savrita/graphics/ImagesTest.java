/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.graphics;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ImagesTest {
    @Test
    void decodesOnlyBoundedCompleteImages() throws IOException {
        BufferedImage source = new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB);
        source.setRGB(1, 1, 0x123456);
        for (String format : new String[]{"PNG", "JPEG"}) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(data)) {
                assertTrue(ImageIO.write(source, format, stream));
            }
            byte[] encoded = data.toByteArray();
            BufferedImage decoded = Images.decode(new ByteArrayInputStream(encoded));
            assertEquals(3, decoded.getWidth());
            assertEquals(2, decoded.getHeight());
            if ("PNG".equals(format)) {
                assertEquals(source.getRGB(1, 1), decoded.getRGB(1, 1));
            }
            byte[] truncated = Arrays.copyOf(encoded, encoded.length - 1);
            assertThrows(IOException.class, () -> Images.decode(new ByteArrayInputStream(truncated)));
        }
        assertThrows(IOException.class, () -> Images.decode(new ByteArrayInputStream(new byte[8])));
        assertThrows(IOException.class, () -> Images.decode(new ByteArrayInputStream(new byte[(16 << 20) + 1])));
        byte[] oversized = Images.png(new BufferedImage(4097, 1, BufferedImage.TYPE_INT_RGB));
        assertThrows(IOException.class, () -> Images.decode(new ByteArrayInputStream(oversized)));
    }

    @Test
    void rejectsConcurrentDecodeAndLateCompletionAfterReplacement() throws Exception {
        byte[] bytes = Images.png(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB));
        java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch resume = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.FutureTask<BufferedImage> task = new java.util.concurrent.FutureTask<>(() ->
                Images.decode(new ByteArrayInputStream(bytes) {
                    @Override public int readNBytes(byte[] target, int offset, int length) {
                        started.countDown();
                        try {
                            if (!resume.await(3, java.util.concurrent.TimeUnit.SECONDS)) {
                                throw new IllegalStateException("Decode fixture timeout");
                            }
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                        return super.readNBytes(target, offset, length);
                    }
                }));
        try (ImageView view = new ImageView(null, "pending")) {
            ImageView.Update ticket = view.ticket();
            Thread worker = Thread.ofVirtual().start(task);
            try {
                assertTrue(started.await(3, java.util.concurrent.TimeUnit.SECONDS));
                assertEquals(16 << 20, Budget.total());
                try (ImageView large = new ImageView(new BufferedImage(2048, 1536, BufferedImage.TYPE_INT_RGB),
                        "quota")) {
                    assertEquals(2048, large.width());
                    assertEquals(28 << 20, Budget.total());
                    assertEquals(28 << 20, Budget.peak());
                    assertFalse(view.set(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB)));
                }
                assertThrows(IOException.class, () -> Images.decode(new ByteArrayInputStream(bytes)));
                assertTrue(view.set(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB)));
            } finally {
                resume.countDown();
                worker.join();
            }
            assertEquals(4, Budget.total());
            assertFalse(ticket.apply(task.get()));
            assertEquals(2, Images.decode(new ByteArrayInputStream(bytes)).getWidth());
        }
    }

    @Test
    void accountsForCombinedSourcesBeforeCopying() {
        long initial = Images.usage().bytes();
        BufferedImage source = new BufferedImage(2048, 2048, BufferedImage.TYPE_INT_RGB);
        try (ImageView first = new ImageView(source, "first");
             ImageView second = new ImageView(null, "second")) {
            assertEquals(initial + (16 << 20), Images.usage().bytes());
            assertFalse(second.set(source));
            assertThrows(IOException.class, () -> Images.decode(new ByteArrayInputStream(new byte[8])));
            assertEquals(initial + (16 << 20), Budget.total());
            assertTrue(Images.usage().highWater() <= (28 << 20));
            first.clear();
            assertTrue(second.set(source));
        }
        assertEquals(initial, Images.usage().bytes());
    }
}
