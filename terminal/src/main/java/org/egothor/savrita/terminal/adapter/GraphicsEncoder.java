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

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Base64;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Raster;
import static java.nio.charset.StandardCharsets.US_ASCII;

/**
 * Prepares complete static image operations for the adapter. The caller must
 * establish capability, safe geometry, private Sixel registers and cleanup
 * before writing. The operations leave normal attributes and the cursor at
 * the placement origin. No terminal modes are changed.
 */
final class GraphicsEncoder {
    private static final int LIMIT = 2 * 1024 * 1024;
    private static final int OSC_LIMIT = 1024 * 1024;
    private static final int KITTY_CHUNK = 4096;
    private static final String ST = "\033\\";
    private static final String CONTINUATION = "\033_Gm=";
    private static final int[] LEVELS = {0, 33, 67, 100};

    private GraphicsEncoder() {}

    /**
     * Encodes a single placement without touching the transport.
     *
     * @param protocol qualified native protocol
     * @param raster opaque snapshot with a prepared PNG for iTerm2
     * @param box absolute whole-cell bounds in the active screen
     * @param id positive session-owned image identifier
     * @return owned operation bytes, or null for empty, unsupported or oversized output
     * @throws IllegalArgumentException if the identifier is nonpositive
     */
    static byte[] encode(Raster.Protocol protocol, Raster raster, Rect box, int id) {
        if (id <= 0) {
            throw new IllegalArgumentException("Invalid image identifier");
        }
        if (box.width() == 0 || box.height() == 0) {
            return null;
        }
        String position = "\033[0m\033[" + (box.y() + 1) + ";" + (box.x() + 1) + "H";
        return switch (protocol) {
            case KITTY -> kitty(raster, box, id, position);
            case SIXEL -> sixel(raster, position);
            case ITERM2 -> inline(raster, box, position);
        };
    }

    /**
     * Deletes the placement and image data for one owned Kitty image.
     *
     * @param id positive session-owned image identifier
     * @return owned command bytes
     * @throws IllegalArgumentException if the identifier is nonpositive
     */
    static byte[] delete(int id) {
        if (id <= 0) {
            throw new IllegalArgumentException("Invalid image identifier");
        }
        return ("\033_Ga=d,d=I,i=" + id + ",q=1" + ST).getBytes(US_ASCII);
    }

    private static byte[] kitty(Raster raster, Rect box, int id, String position) {
        String first = "\033_Ga=T,f=24,t=d,i=" + id + ",p=1,q=1,s=" + raster.width()
                + ",v=" + raster.height() + ",c=" + box.width() + ",r=" + box.height() + ",C=1,m=";
        long pixels = (long) raster.width() * raster.height();
        long payload = pixels * 4;
        long chunks = Math.ceilDiv(payload, KITTY_CHUNK);
        long total = 2L * position.length() + first.length() + (chunks - 1) * CONTINUATION.length()
                + chunks * (2 + ST.length()) + payload;
        if (total > LIMIT) {
            return null;
        }
        byte[] rgb = new byte[Math.toIntExact(pixels * 3)];
        int index = 0;
        for (int y = 0; y < raster.height(); y++) {
            for (int x = 0; x < raster.width(); x++) {
                int pixel = raster.pixel(x, y);
                rgb[index++] = (byte) (pixel >>> 16);
                rgb[index++] = (byte) (pixel >>> 8);
                rgb[index++] = (byte) pixel;
            }
        }
        byte[] encoded = Base64.getEncoder().encode(rgb);
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.toIntExact(total));
        out.writeBytes(position.getBytes(US_ASCII));
        for (int start = 0; start < encoded.length; start += KITTY_CHUNK) {
            int length = Math.min(KITTY_CHUNK, encoded.length - start);
            out.writeBytes((start == 0 ? first : CONTINUATION).getBytes(US_ASCII));
            out.write(start + length == encoded.length ? '0' : '1');
            out.write(';');
            out.write(encoded, start, length);
            out.writeBytes(ST.getBytes(US_ASCII));
        }
        out.writeBytes(position.getBytes(US_ASCII));
        return out.toByteArray();
    }

    private static byte[] inline(Raster raster, Rect box, String position) {
        byte[] png = raster.png();
        if (png == null || png.length == 0) {
            return null;
        }
        String start = position + "\033]1337;File=inline=1;size=" + png.length
                + ";width=" + box.width() + ";height=" + box.height() + ";preserveAspectRatio=0:";
        long total = start.length() + 4L * Math.ceilDiv(png.length, 3) + ST.length() + position.length();
        if (total > OSC_LIMIT) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.toIntExact(total));
        out.writeBytes(start.getBytes(US_ASCII));
        out.writeBytes(Base64.getEncoder().encode(png));
        out.writeBytes((ST + position).getBytes(US_ASCII));
        return out.toByteArray();
    }

    /**
     * Transposes six scanlines into one bit mask per column and private color.
     * Each plane is bounded by the raster width because run compression only
     * shortens the output. Reserve the terminator and cursor repair before
     * appending any plane. A partial final band leaves its unused bits clear.
     */
    private static byte[] sixel(Raster raster, String position) {
        StringBuilder header = new StringBuilder(position).append("\033P0;1;0q\"1;1;")
                .append(raster.width()).append(';').append(raster.height());
        for (int color = 0; color < 64; color++) {
            header.append('#').append(color).append(";2;").append(LEVELS[color >>> 4])
                    .append(';').append(LEVELS[color >>> 2 & 3]).append(';').append(LEVELS[color & 3]);
        }
        // One fixed allocation avoids growth copies while preparing a large frame.
        ByteArrayOutputStream out = new ByteArrayOutputStream(LIMIT);
        out.writeBytes(header.toString().getBytes(US_ASCII));
        byte[][] masks = new byte[64][raster.width()];
        int[] ends = new int[64];
        StringBuilder plane = new StringBuilder(raster.width() + 4);
        for (int top = 0; top < raster.height(); top += 6) {
            int bottom = Math.min(top + 6, raster.height());
            for (int y = top; y < bottom; y++) {
                for (int x = 0; x < raster.width(); x++) {
                    int color = register(raster.pixel(x, y));
                    masks[color][x] |= 1 << (y - top);
                    ends[color] = Math.max(ends[color], x + 1);
                }
            }
            char separator = '-';
            for (int color = 0; color < masks.length; color++) {
                if (ends[color] == 0) {
                    continue;
                }
                plane.setLength(0);
                if (top != 0 || separator == '$') {
                    plane.append(separator);
                }
                plane.append('#').append(color);
                runs(plane, masks[color], ends[color]);
                if ((long) out.size() + plane.length() + ST.length() + position.length() > LIMIT) {
                    return null;
                }
                out.writeBytes(plane.toString().getBytes(US_ASCII));
                Arrays.fill(masks[color], (byte) 0);
                ends[color] = 0;
                separator = '$';
            }
        }
        out.writeBytes((ST + position).getBytes(US_ASCII));
        return out.toByteArray();
    }

    private static int register(int pixel) {
        int red = ((pixel >>> 16) + 42) / 85;
        int green = ((pixel >>> 8 & 255) + 42) / 85;
        int blue = ((pixel & 255) + 42) / 85;
        return red * 16 + green * 4 + blue;
    }

    private static void runs(StringBuilder plane, byte[] masks, int end) {
        int start = 0;
        while (start < end) {
            int next = start + 1;
            while (next < end && masks[next] == masks[start]) {
                next++;
            }
            char symbol = (char) ('?' + masks[start]);
            int count = next - start;
            if (count >= 4) {
                plane.append('!').append(count).append(symbol);
            } else {
                plane.repeat(symbol, count);
            }
            start = next;
        }
    }
}
