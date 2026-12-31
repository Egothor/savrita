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

package org.egothor.savrita.terminal.adapter;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Raster;
import org.junit.jupiter.api.Test;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.egothor.savrita.render.Raster.Protocol.*;
import static org.junit.jupiter.api.Assertions.*;

class GraphicsEncoderTest {
    private static final Rect BOX = new Rect(3, 5, 8, 2);
    private static final String POSITION = "\033[0m\033[6;4H";
    private static final String ST = "\033\\";

    @Test
    void kittyDirectTransferPreservesRgbAcrossExactAndPartialChunks() {
        for (int height : new int[]{1, 2, 3}) {
            int width = height == 3 ? 1000 : 1024;
            int[] pixels = new Random(41).ints(width * height, 0, 0x1000000).toArray();
            Raster raster = new Raster(width, height, pixels, null);
            String wire = new String(GraphicsEncoder.encode(KITTY, raster, BOX, 101), US_ASCII);
            assertTrue(wire.startsWith(POSITION));
            assertTrue(wire.endsWith(ST + POSITION));
            String[] chunks = wire.substring(POSITION.length(), wire.length() - POSITION.length())
                    .split(Pattern.quote(ST));
            ByteArrayOutputStream decoded = new ByteArrayOutputStream();
            for (int i = 0; i < chunks.length; i++) {
                String[] packet = chunks[i].split(";", 2);
                String flags = i == 0 ? "\033_Ga=T,f=24,t=d,i=101,p=1,q=1,s=" + width
                        + ",v=" + height + ",c=8,r=2,C=1,m=" : "\033_Gm=";
                boolean last = i == chunks.length - 1;
                assertEquals(flags + (last ? "0" : "1"), packet[0]);
                assertTrue(packet[1].length() <= 4096);
                if (!last) {
                    assertEquals(4096, packet[1].length());
                }
                decoded.writeBytes(Base64.getDecoder().decode(packet[1]));
            }
            byte[] data = decoded.toByteArray();
            assertEquals(3 * pixels.length, data.length);
            for (int i = 0; i < pixels.length; i++) {
                int rgb = Byte.toUnsignedInt(data[i * 3]) << 16
                        | Byte.toUnsignedInt(data[i * 3 + 1]) << 8 | Byte.toUnsignedInt(data[i * 3 + 2]);
                assertEquals(pixels[i], rgb);
            }
        }
    }

    @Test
    void kittyDeletionAddressesOnlyOneOwnedImageAndFreesData() {
        assertEquals("\033_Ga=d,d=I,i=101,q=1" + ST, new String(GraphicsEncoder.delete(101), US_ASCII));
        assertThrows(IllegalArgumentException.class, () -> GraphicsEncoder.delete(0));
        Raster raster = new Raster(1, 1, new int[1], null);
        assertThrows(IllegalArgumentException.class, () -> GraphicsEncoder.encode(KITTY, raster, BOX, -1));
        assertNull(GraphicsEncoder.encode(KITTY, raster, new Rect(0, 0, 0, 1), 1));
    }

    @Test
    void kittyAccountsForAllPacketHeadersBeforeAllocation() {
        Raster fits = new Raster(1024, 509, new int[1024 * 509], null);
        assertTrue(GraphicsEncoder.encode(KITTY, fits, BOX, 1).length <= 2 * 1024 * 1024);
        Raster excess = new Raster(1024, 511, new int[1024 * 511], null);
        assertNull(GraphicsEncoder.encode(KITTY, excess, BOX, 1));
    }

    @Test
    void sixelReconstructsAllPixelsIncludingPartialBandAndTrailingColumns() {
        int width = 32;
        int height = 13;
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, 0x336699);
        pixels[width - 1] = 0xff0000;
        pixels[width] = 0xff0000;
        pixels[width * 6] = 0x00ff00;
        pixels[width * 12 + 4] = 0x0000ff;
        int[] edges = {42, 43, 127, 128, 212, 213};
        for (int i = 0; i < edges.length; i++) {
            pixels[width * 7 + i] = edges[i] << 16;
        }
        Raster raster = new Raster(width, height, pixels, null);
        String wire = new String(GraphicsEncoder.encode(SIXEL, raster, BOX, 1), US_ASCII);
        String start = POSITION + "\033P0;1;0q\"1;1;32;13";
        assertTrue(wire.startsWith(start));
        assertTrue(wire.endsWith(ST + POSITION));
        assertTrue(wire.contains("!"));
        int[] rendered = decodeSixel(wire.substring(start.length(), wire.length() - ST.length() - POSITION.length()),
                width, height);
        for (int i = 0; i < pixels.length; i++) {
            for (int shift = 0; shift <= 16; shift += 8) {
                int source = pixels[i] >>> shift & 255;
                int actual = rendered[i] >>> shift & 255;
                assertTrue(Math.abs(source - actual) <= 43);
            }
        }
        assertEquals(0xff0000, rendered[width - 1]);
        assertEquals(0x00ff00, rendered[width * 6]);
        assertEquals(0x0000ff, rendered[width * 12 + 4]);
        assertEquals(0, rendered[width * 7]);
        assertEquals(0xff0000, rendered[width * 7 + 5]);
    }

    // Interpret the wire independently and reject holes, overlapping samples and stray rows.
    private static int[] decodeSixel(String data, int width, int height) {
        int[] colors = new int[64];
        Arrays.fill(colors, -1);
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, -1);
        Matcher token = Pattern.compile("#(\\d+)(?:;2;(\\d+);(\\d+);(\\d+))?|"
                + "(?:!(\\d+))?([?-~])|[$-]").matcher(data);
        int offset = 0;
        int color = -1;
        int x = 0;
        int y = 0;
        while (token.find()) {
            assertEquals(offset, token.start());
            offset = token.end();
            if (token.group(1) != null) {
                color = Integer.parseInt(token.group(1));
                if (token.group(2) != null) {
                    int rgb = 0;
                    for (int i = 2; i <= 4; i++) {
                        int percent = Integer.parseInt(token.group(i));
                        assertTrue(percent <= 100);
                        rgb = rgb << 8 | Math.round(percent * 2.55f);
                    }
                    colors[color] = rgb;
                }
            } else if (token.group(6) != null) {
                int mask = token.group(6).charAt(0) - 63;
                int count = token.group(5) == null ? 1 : Integer.parseInt(token.group(5));
                assertTrue(colors[color] >= 0);
                for (int i = 0; i < count; i++) {
                    assertTrue(x < width);
                    for (int bit = 0; bit < 6; bit++) {
                        if ((mask & 1 << bit) != 0) {
                            assertTrue(y + bit < height);
                            int index = (y + bit) * width + x;
                            assertEquals(-1, pixels[index]);
                            pixels[index] = colors[color];
                        }
                    }
                    x++;
                }
            } else {
                x = 0;
                if ("-".equals(token.group())) {
                    y += 6;
                }
            }
        }
        assertEquals(data.length(), offset);
        for (int pixel : pixels) {
            assertTrue(pixel >= 0);
        }
        return pixels;
    }

    @Test
    void sixelRejectsOversizedMultiPlaneOutput() {
        int[] pixels = new Random(11).ints(2048 * 512, 0, 0x1000000).toArray();
        assertNull(GraphicsEncoder.encode(SIXEL, new Raster(2048, 512, pixels, null), BOX, 1));
    }

    @Test
    void inlineImageContainsOnlyTheNormalizedPngWithExplicitCellSize() throws IOException {
        int[] pixels = {0x032ac7, 0xff0000, 0xffffff, 0};
        Raster raster = png(2, 2, pixels);
        String wire = new String(GraphicsEncoder.encode(ITERM2, raster, BOX, 1), US_ASCII);
        String prefix = POSITION + "\033]1337;File=inline=1;size=" + raster.png().length
                + ";width=8;height=2;preserveAspectRatio=0:";
        assertTrue(wire.startsWith(prefix));
        assertTrue(wire.endsWith(ST + POSITION));
        byte[] bytes = Base64.getDecoder().decode(wire.substring(prefix.length(), wire.length()
                - ST.length() - POSITION.length()));
        BufferedImage image = ImageIO.read(new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes)));
        assertEquals(2, image.getWidth());
        assertEquals(2, image.getHeight());
        for (int i = 0; i < pixels.length; i++) {
            assertEquals(pixels[i], image.getRGB(i % 2, i / 2) & 0xffffff);
        }
    }

    @Test
    void inlineImageRejectsAbsentPngAndOversizedOsc() throws IOException {
        assertNull(GraphicsEncoder.encode(ITERM2, new Raster(1, 1, new int[1], null), BOX, 1));
        int[] pixels = new Random(31).ints(512 * 512, 0, 0x1000000).toArray();
        Raster raster = png(512, 512, pixels);
        assertTrue(raster.png().length > 768 * 1024);
        assertNull(GraphicsEncoder.encode(ITERM2, raster, BOX, 1));
    }

    private static Raster png(int width, int height, int[] pixels) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            assertTrue(ImageIO.write(image, "png", output));
        }
        return new Raster(width, height, pixels, bytes.toByteArray());
    }
}
