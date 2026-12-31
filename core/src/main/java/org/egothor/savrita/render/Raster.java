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

import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Immutable opaque row-major pixels for a single presentation generation.
 * Identity distinguishes updates without inspecting unchanged pixel data.
 */
public final class Raster {
    /**
     * Static image transports, in automatic preference order.
     */
    public enum Protocol {
        /**
         * Direct Kitty transfer with an owned placement.
         */
        KITTY,
        /**
         * Inline PNG on a verified OSC 1337 profile.
         */
        ITERM2,
        /**
         * Private-palette DEC graphics.
         */
        SIXEL
    }

    /**
     * Cell sampling geometry for one presentation.
     *
     * @param width horizontal pixels per cell
     * @param height vertical pixels per cell
     * @param png whether a normalized PNG derivative is needed
     */
    public record Metrics(int width, int height, boolean png) {
        /**
         * Limits cell geometry to usable positive dimensions.
         *
         * @param width horizontal pixels per cell
         * @param height vertical pixels per cell
         * @param png whether to prepare a PNG
         * @throws IllegalArgumentException for either axis outside 1 through 256
         */
        public Metrics {
            if (width < 1 || width > 256 || height < 1 || height > 256) {
                throw new IllegalArgumentException("Invalid cell geometry");
            }
        }
    }

    private final int width;
    private final int height;
    private final int[] pixels;
    private final byte[] png;
    private CellsSnapshot cells;

    /**
     * Copies a bounded normalized raster. A trusted graphics producer may supply
     * its own freshly encoded RGB derivative. Only the standard header, image data
     * and end chunks are accepted. Each filtered scanline must match the copied
     * pixels. Original external files must never be supplied.
     *
     * @param width positive pixel width, at most 2048
     * @param height positive pixel height, at most 2048
     * @param rgb exactly width times height opaque 24-bit values, at most 1,048,576
     * @param png matching noninterlaced RGB8 derivative up to 1.5 MiB, or null
     * @throws IllegalArgumentException for invalid dimensions, pixels, PNG framing or sample mismatch
     * @throws NullPointerException for null pixels
     */
    public Raster(int width, int height, int[] rgb, byte[] png) {
        if (width < 1 || height < 1 || width > 2048 || height > 2048
                || (long) width * height > 1_048_576 || rgb.length != width * height
                || png != null && png.length > 1_572_864) {
            throw new IllegalArgumentException("Invalid raster size");
        }
        this.width = width;
        this.height = height;
        pixels = rgb.clone();
        for (int pixel : pixels) {
            if (pixel >>> 24 != 0) {
                throw new IllegalArgumentException("Expected opaque RGB");
            }
        }
        this.png = png == null ? null : png.clone();
        if (this.png != null && !matchesPng()) {
            throw new IllegalArgumentException("Invalid RGB derivative");
        }
    }

    // A verifier for the normalized RGB8 subset only. Compare the filtered
    // bytes against the authoritative pixels, without decoding another image.
    private boolean matchesPng() {
        try (Inflater inflater = new Inflater()) {
            return matchesChunks(ByteBuffer.wrap(png), inflater);
        } catch (DataFormatException malformed) {
            return false;
        }
    }

    private boolean matchesChunks(ByteBuffer data, Inflater inflater) throws DataFormatException {
        if (data.remaining() < 45 || data.getLong() != 0x89504e470d0a1a0aL) {
            return false;
        }
        byte[] line = new byte[1 + 3 * width];
        int row = 0;
        int offset = 0;
        CRC32 crc = new CRC32();
        while (data.remaining() >= 12) {
            int length = data.getInt();
            if (length < 0 || length > data.remaining() - 8) {
                return false;
            }
            int start = data.position();
            int type = data.getInt();
            if (start == 12) {
                if (type != 0x49484452 || length != 13 || data.getInt() != width
                        || data.getInt() != height || data.getInt() != 0x08020000 || data.get() != 0) {
                    return false;
                }
            } else if (type != 0x49444154 && (type != 0x49454e44 || length != 0)) {
                return false;
            }
            crc.reset();
            crc.update(png, start, length + 4);
            data.position(start + length + 4);
            if ((int) crc.getValue() != data.getInt()) {
                return false;
            }
            if (type == 0x49454e44) {
                return !data.hasRemaining() && inflater.finished() && row == height && offset == 0;
            }
            if (type == 0x49444154 && length != 0) {
                inflater.setInput(png, start + 4, length);
                while (!inflater.finished()) {
                    int count = inflater.inflate(line, offset, line.length - offset);
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.finished()) {
                            break;
                        }
                        return false;
                    }
                    offset += count;
                    if (row == height && offset != 0) {
                        return false;
                    }
                    if (offset == line.length) {
                        if (!matchesLine(line, row++)) {
                            return false;
                        }
                        offset = 0;
                    }
                }
                if (inflater.getRemaining() != 0) {
                    return false;
                }
            }
        }
        return false;
    }

    private boolean matchesLine(byte[] line, int row) {
        int filter = Byte.toUnsignedInt(line[0]);
        if (filter > 4) {
            return false;
        }
        for (int x = 0; x < width; x++) {
            int index = row * width + x;
            for (int channel = 0; channel < 3; channel++) {
                int shift = 16 - 8 * channel;
                int value = pixels[index] >>> shift & 255;
                int left = x == 0 ? 0 : pixels[index - 1] >>> shift & 255;
                int above = row == 0 ? 0 : pixels[index - width] >>> shift & 255;
                int corner = row == 0 || x == 0 ? 0 : pixels[index - width - 1] >>> shift & 255;
                int predictor = switch (filter) {
                    case 0 -> 0;
                    case 1 -> left;
                    case 2 -> above;
                    case 3 -> (left + above) / 2;
                    default -> paeth(left, above, corner);
                };
                if (line[1 + x * 3 + channel] != (byte) (value - predictor)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int paeth(int left, int above, int corner) {
        int a = Math.abs(above - corner);
        int b = Math.abs(left - corner);
        int c = Math.abs(left + above - 2 * corner);
        if (a <= b && a <= c) {
            return left;
        }
        return b <= c ? above : corner;
    }

    // The single latest derivative is shared by repeated draws of this generation.
    // A packed cell holds a 16-bit glyph and two 24-bit colors.
    private record CellsSnapshot(int columns, int rows, Palette palette, boolean graphic,
                                 int backdrop, long[] samples) {}

    synchronized long[] samples(int columns, int rows, Palette palette, boolean graphic, int backdrop) {
        if (columns <= 0 || rows <= 0 || (long) columns * rows > 65_536) {
            throw new IllegalArgumentException("Invalid cell allocation");
        }
        if (cells == null || cells.columns != columns || cells.rows != rows
                || cells.palette != palette || cells.graphic != graphic || cells.backdrop != backdrop) {
            long[] samples = new long[columns * rows];
            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < columns; x++) {
                    samples[y * columns + x] = sample(columns, rows, x, y, palette, graphic, backdrop);
                }
            }
            cells = new CellsSnapshot(columns, rows, palette, graphic, backdrop, samples);
        }
        return cells.samples;
    }

    private static int center(int cell, int sub, int count, int cells, int pixels) {
        return (int) (((2L * cell * count + 2 * sub + 1) * pixels) / (2L * count * cells));
    }

    private static int luminance(int rgb) {
        return (299 * (rgb >> 16) + 587 * (rgb >> 8 & 255) + 114 * (rgb & 255)) / 1000;
    }

    private long sample(int columns, int rows, int x, int y, Palette palette, boolean graphic, int backdrop) {
        int px = center(x, 0, 1, columns, width);
        if (graphic && palette != Palette.MONO && palette != Palette.UNKNOWN) {
            int top = pixel(px, center(y, 0, 2, rows, height));
            int bottom = pixel(px, center(y, 1, 2, rows, height));
            return (long) palette.map(top) << 40 | (long) palette.map(bottom) << 16 | '▀';
        }
        if (graphic && palette == Palette.MONO) {
            int bits = 0;
            for (int dy = 0; dy < 4; dy++) {
                int sy = center(y, dy, 4, rows, height);
                for (int dx = 0; dx < 2; dx++) {
                    int sx = center(x, dx, 2, columns, width);
                    if (Math.abs(luminance(pixel(sx, sy)) - luminance(backdrop)) >= 64) {
                        bits |= 1 << (dy == 3 ? 6 + dx : dy + 3 * dx);
                    }
                }
            }
            return bits == 0 ? ' ' : 0x2800 + bits;
        }
        int py = center(y, 0, 1, rows, height);
        String ramp = " .:-=+*#%@";
        return ramp.charAt(luminance(pixel(px, py)) * ramp.length() / 256);
    }

    /**
     * Returns the horizontal extent.
     *
     * @return pixels per row
     */
    public int width() {
        return width;
    }

    /**
     * Returns the vertical extent.
     *
     * @return row count
     */
    public int height() {
        return height;
    }

    /**
     * Reads a normalized sample.
     *
     * @param x zero-based column
     * @param y zero-based row
     * @return opaque 24-bit RGB
     * @throws IndexOutOfBoundsException for coordinates outside the image
     */
    public int pixel(int x, int y) {
        return pixels[Objects.checkIndex(y, height) * width + Objects.checkIndex(x, width)];
    }

    /**
     * Obtains the optional transport derivative.
     *
     * @return a fresh copy or null if unavailable
     */
    public byte[] png() {
        return png == null ? null : png.clone();
    }
}
