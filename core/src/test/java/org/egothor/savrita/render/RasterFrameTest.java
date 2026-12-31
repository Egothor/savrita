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

package org.egothor.savrita.render;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RasterFrameTest {
    private static final Rect BOX = new Rect(0, 0, 1, 1);
    private static final Raster RED = new Raster(1, 2, new int[]{0xff0000, 0x0000ff}, null);

    private static Frame draw(Palette palette, GlyphSet glyphs, Raster image) {
        Frame frame = new Frame(new Screen.Profile(1, 1, false, palette));
        frame.glyphs(glyphs);
        frame.raster(BOX, image, 0, true);
        return frame;
    }

    @Test
    void quantizesAndSamplesWithoutTextContrastSubstitution() {
        for (Palette palette : List.of(Palette.RGB, Palette.ANSI16, Palette.ANSI256)) {
            Frame frame = draw(palette, GlyphSet.EXTENDED, RED);
            assertEquals("▀", frame.row(0));
            assertEquals(new Ink(palette.map(0xff0000), palette.map(0x0000ff), 0), frame.ink(0, 0));
        }
        for (GlyphSet glyphs : List.of(GlyphSet.BASIC, GlyphSet.LEGACY, GlyphSet.ASCII)) {
            assertEquals(".", draw(Palette.RGB, glyphs, RED).row(0));
        }
        int[] pixels = {0xffffff, 0, 0, 0xffffff, 0, 0, 0xffffff, 0xffffff};
        Frame frame = draw(Palette.MONO, GlyphSet.EXTENDED, new Raster(2, 4, pixels, null));
        assertEquals(Character.toString(0x2800 + 1 + 16 + 64 + 128), frame.row(0));
        assertEquals(" ", draw(Palette.MONO, GlyphSet.EXTENDED,
                new Raster(1, 1, new int[]{0x3f3f3f}, null)).row(0));
    }

    @Test
    void samplesOriginalCoordinatesAtEdgesAndUsesExactPaletteEntries() {
        Raster colors = new Raster(2, 2, new int[]{0xff0000, 0x00ff00, 0x0000ff, 0xffffff}, null);
        for (Palette palette : List.of(Palette.RGB, Palette.ANSI16, Palette.ANSI256)) {
            Frame frame = new Frame(new Screen.Profile(3, 2, false, palette));
            frame.glyphs(GlyphSet.EXTENDED);
            frame.raster(new Rect(2, 1, 2, 1), colors, 0, true);
            assertEquals("  ▀", frame.row(1));
            int blue = palette == Palette.ANSI16 ? 0x0000ee : 0x0000ff;
            assertEquals(new Ink(0xff0000, blue, 0), frame.ink(2, 1));
            frame.raster(new Rect(0, 0, 0, 1), colors, 0, true);
            frame.raster(new Rect(0, 0, 1, 0), colors, 0, true);
            assertEquals("   ", frame.row(0));
        }
        Frame ascii = new Frame(new Screen.Profile(10, 1, true, Palette.RGB));
        ascii.glyphs(GlyphSet.EXTENDED);
        int[] ramp = new int[10];
        for (int i = 0; i < ramp.length; i++) {
            ramp[i] = (i * 25 + 12) * 0x010101;
        }
        ascii.raster(new Rect(0, 0, 10, 1), new Raster(10, 1, ramp, null), 0, true);
        assertEquals(" .:-=+*#%@", ascii.row(0));
        for (int i = 0; i < 8; i++) {
            int[] samples = new int[8];
            samples[i] = 0x404040;
            Frame mono = draw(Palette.MONO, GlyphSet.EXTENDED, new Raster(2, 4, samples, null));
            int[] bits = {1, 8, 2, 16, 4, 32, 64, 128};
            assertEquals(0x2800 + bits[i], mono.row(0).charAt(0));
        }
    }

    @Test
    void copiesPixelsAndRejectsBadDimensionsOrMetadata() {
        int[] pixels = {0xff0000};
        Raster image = new Raster(1, 1, pixels, null);
        pixels[0] = 0;
        assertEquals(0xff0000, image.pixel(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Raster(2048, 2048, pixels, null));
        assertThrows(IllegalArgumentException.class, () -> new Raster(Integer.MAX_VALUE, 2, pixels, null));
        assertThrows(IllegalArgumentException.class, () -> new Raster(1, 1, pixels, new byte[64]));
        assertThrows(IllegalArgumentException.class, () -> new Raster(1, 1, new int[]{-1}, null));
        assertThrows(IllegalArgumentException.class, () -> new Raster.Metrics(0, 1, false));
    }

    @Test
    void rejectsWellFramedPngWithInconsistentOrExcessSamples() throws IOException {
        byte[] raw = {0, (byte) 255, 0, 0, 0, 0, 0, (byte) 255};
        byte[] data = deflate(raw);
        byte[] png = png(data);
        Raster image = new Raster(1, 2, new int[]{0xff0000, 0x0000ff}, png);
        assertEquals(draw(Palette.RGB, GlyphSet.EXTENDED, RED).ink(0, 0),
                draw(Palette.RGB, GlyphSet.EXTENDED, image).ink(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Raster(1, 2, new int[]{0, 0}, png));
        png[0] = 0;
        assertEquals(0x89, Byte.toUnsignedInt(image.png()[0]));
        byte[] invalid = raw.clone();
        invalid[4] = 5;
        for (byte[] compressed : List.of(deflate(invalid), deflate(Arrays.copyOf(raw, 7)),
                deflate(Arrays.copyOf(raw, 1 << 20)), Arrays.copyOf(data, data.length - 1),
                Arrays.copyOf(data, data.length + 1), new byte[]{1, 2, 3})) {
            byte[] derivative = png(compressed);
            assertThrows(IllegalArgumentException.class,
                    () -> new Raster(1, 2, new int[]{0xff0000, 0x0000ff}, derivative));
        }
        assertThrows(IllegalArgumentException.class,
                () -> new Raster(1, 2, new int[2], new byte[1_572_865]));
    }

    private static byte[] deflate(byte[] samples) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream stream = new DeflaterOutputStream(bytes)) {
            stream.write(samples);
        }
        return bytes.toByteArray();
    }

    // Split the zlib stream across chunks, including inside the header and checksum.
    private static byte[] png(byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream stream = new DataOutputStream(bytes)) {
            stream.writeLong(0x89504e470d0a1a0aL);
            chunk(stream, 0x49484452, ByteBuffer.allocate(13).putInt(1).putInt(2).putInt(0x08020000).array());
            for (byte part : data) {
                chunk(stream, 0x49444154, new byte[]{part});
            }
            chunk(stream, 0x49454e44, new byte[0]);
        }
        return bytes.toByteArray();
    }

    private static void chunk(DataOutputStream stream, int type, byte[] payload) throws IOException {
        stream.writeInt(payload.length);
        byte[] bytes = ByteBuffer.allocate(4 + payload.length).putInt(type).put(payload).array();
        CRC32 crc = new CRC32();
        crc.update(bytes);
        stream.write(bytes);
        stream.writeInt((int) crc.getValue());
    }

    @Test
    void restoresUnchangedPlacementsAndRepairsEqualCellsAfterRetirement() throws IOException {
        try (Recording screen = new Recording()) {
            Renderer renderer = new Renderer(screen);
            Frame frame = next(renderer, screen);
            frame.raster(BOX, RED, 0, true);
            renderer.present(frame);
            assertEquals(List.of("diff", "diff", "diff", "place", "flush"), screen.events);
            screen.events.clear();
            frame = next(renderer, screen);
            assertTrue(frame.restore());
            renderer.present(frame);
            assertTrue(screen.events.isEmpty());
            frame = next(renderer, screen);
            assertTrue(frame.restore());
            frame.text(new Rect(2, 0, 1, 1), 0, "X", false);
            renderer.present(frame);
            assertEquals(List.of("diff", "flush"), screen.events);
            screen.events.clear();
            frame = next(renderer, screen);
            frame.restore();
            frame.suppressNative();
            renderer.present(frame);
            assertEquals(List.of("retire", "diff", "flush"), screen.events);
        }
    }

    @Test
    void excludesClippedOverlappingAndCoveredImages() throws IOException {
        try (Recording screen = new Recording()) {
            Renderer renderer = new Renderer(screen);
            Frame frame = next(renderer, screen);
            Rect area = new Rect(0, 0, 4, 2);
            Visibility mask = Visibility.compose(area, List.of(area, BOX)).getFirst();
            frame.clipped(mask, () -> frame.raster(BOX, RED, 0, true));
            frame.raster(new Rect(1, 0, 1, 1), RED, 0, true);
            frame.raster(new Rect(1, 0, 1, 1), RED, 0, true);
            frame.raster(new Rect(2, 0, 1, 1), RED, 0, true);
            frame.text(new Rect(2, 0, 1, 1), 0, "X", false);
            renderer.present(frame);
            assertFalse(screen.events.contains("place"));
            assertEquals(" ▀X ", frame.row(0));
        }
    }

    @Test
    void refusesNativeReplacementWhenLocalDamageLeavesOldSamples() throws IOException {
        Rect area = new Rect(0, 0, 4, 2);
        Rect both = new Rect(0, 0, 2, 1);
        Visibility layer = Visibility.compose(area, List.of(area)).getFirst();
        Raster old = new Raster(2, 2, new int[]{0xff0000, 0xff0000, 0xff0000, 0xff0000}, null);
        Raster replacement = new Raster(2, 2, new int[]{0, 0, 0, 0}, null);
        try (Recording screen = new Recording()) {
            Renderer renderer = new Renderer(screen);
            Frame first = next(renderer, screen);
            first.raster(both, old, 0, true);
            renderer.present(first);
            Frame unchanged = next(renderer, screen);
            assertTrue(unchanged.restore());
            unchanged.clippedDamage(layer, BOX, () -> unchanged.raster(both, old, 0, true));
            renderer.present(unchanged);
            assertEquals(1, screen.resident.size());
            Frame partial = next(renderer, screen);
            assertTrue(partial.restore());
            partial.clippedDamage(layer, BOX, () -> partial.raster(both, replacement, 0, true));
            renderer.present(partial);
            assertTrue(screen.resident.isEmpty());
            assertEquals(0, partial.ink(0, 0).foreground());
            assertEquals(0xff0000, partial.ink(1, 0).foreground());
            Frame full = next(renderer, screen);
            full.raster(both, replacement, 0, true);
            renderer.present(full);
            assertSame(replacement, screen.resident.getFirst().raster());
            assertEquals(0, full.ink(1, 0).foreground());
        }
    }

    @Test
    void failedPresentationDoesNotCommitOrRestoreAnUncertainFrame() throws IOException {
        for (String phase : List.of("retire", "diff", "place", "flush")) {
            try (Recording screen = new Recording()) {
                Renderer renderer = new Renderer(screen);
                Frame first = next(renderer, screen);
                first.raster(BOX, RED, 0, true);
                renderer.present(first);
                screen.failure = phase;
                Frame moved = next(renderer, screen);
                moved.raster(new Rect(1, 0, 1, 1), RED, 0, true);
                assertThrows(IOException.class, () -> renderer.present(moved));
                assertEquals(BOX, screen.resident.getFirst().box());
                assertFalse(next(renderer, screen).restore());
            }
        }
    }

    private static Frame next(Renderer renderer, Recording screen) {
        Frame frame = renderer.nextFrame(screen.profile());
        frame.glyphs(GlyphSet.EXTENDED);
        return frame;
    }

    private static final class Recording implements RasterScreen {
        private final List<String> events = new ArrayList<>();
        private List<Placement> resident = List.of();
        private List<Placement> pending;
        private String failure;

        @Override public Profile profile() {
            return new Profile(4, 2, false, Palette.RGB);
        }

        @Override public Input read() {
            return new Input(Key.QUIT);
        }

        private void record(String event) throws IOException {
            events.add(event);
            if (event.equals(failure)) {
                throw new IOException("Synthetic write failure");
            }
        }

        @Override public void write(Frame.Run run) throws IOException {
            record("diff");
        }

        @Override public void flush() throws IOException {
            record("flush");
            resident = pending;
        }

        @Override public void close() {}

        @Override public Raster.Metrics metrics() {
            return new Raster.Metrics(1, 2, false);
        }

        @Override public boolean refresh() {
            return false;
        }

        @Override public List<Rect> reconcile(List<Placement> proposed) throws IOException {
            pending = proposed;
            if (!resident.isEmpty() && !proposed.contains(resident.getFirst())) {
                record("retire");
                return List.of(resident.getFirst().box());
            }
            return List.of();
        }

        @Override public boolean place() throws IOException {
            if (!resident.containsAll(pending)) {
                record("place");
                return true;
            }
            return false;
        }
    }
}
