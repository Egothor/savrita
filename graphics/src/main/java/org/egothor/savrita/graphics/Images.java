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

package org.egothor.savrita.graphics;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.CRC32;
import javax.imageio.IIOImage;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.spi.IIORegistry;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.spi.ImageWriterSpi;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Provides explicit off-owner decoding and owner-thread graphics measurements.
 * Decoding uses only the JDK's PNG and JPEG providers with in-memory streams.
 */
public final class Images {
    private static final int MAX_INPUT = 16 << 20;
    private static final int MAX_AXIS = 4096;
    private static final int MAX_PIXELS = 8_000_000;
    private static final AtomicBoolean DECODING = new AtomicBoolean();
    static final int PNG_LIMIT = 1536 << 10;

    private Images() {}

    /**
     * Describes graphics reservations on the calling thread, including views
     * awaiting attachment. Counts exclude caller images, JDK implementation
     * internals, frame snapshots, terminal transport and other threads.
     *
     * @param bytes current reservations in bytes
     * @param highWater maximum concurrent reservations since first use in bytes
     * @param conversions successful raster preparations since first use
     */
    public record Usage(long bytes, long highWater, long conversions) {}

    /**
     * Reads the current owner's graphics counters without painting.
     *
     * @return snapshot of the calling thread's aggregate reservations and conversions
     */
    public static Usage usage() {
        return Budget.current().usage();
    }

    static boolean accepts(int width, int height) {
        return width > 0 && height > 0 && width <= MAX_AXIS && height <= MAX_AXIS
                && (long) width * height <= MAX_PIXELS;
    }

    /**
     * Reads one authorized PNG or JPEG stream outside the UI owner.
     * The caller closes the stream and owns the returned mutable image.
     * Input is limited to 16 MiB, each axis to 4096 pixels and the decoded
     * area to eight million pixels. A single decoder reserves the full input
     * allowance from the shared widget budget before reading the stream.
     * These limits bound admitted data, not JDK decoder CPU or heap usage.
     *
     * @param source caller-owned input stream, consumed through EOF or the first excess byte
     * @return decoded first image, ready for an explicit owner-thread update
     * @throws IOException for busy decoder, exhausted budget or invalid, oversized or unsupported input
     * @throws NullPointerException if the stream is null
     */
    public static BufferedImage decode(InputStream source) throws IOException {
        Objects.requireNonNull(source);
        if (!DECODING.compareAndSet(false, true)) {
            throw new IOException("Image decoder busy");
        }
        Budget budget = Budget.current();
        if (!budget.reserve(MAX_INPUT)) {
            DECODING.set(false);
            throw new IOException("Image decode budget exhausted");
        }
        try {
            byte[] data = new byte[MAX_INPUT];
            int length = source.readNBytes(data, 0, MAX_INPUT);
            if (length < 8 || length == MAX_INPUT && source.read() != -1) {
                throw new IOException("Invalid encoded image size");
            }
            boolean png = data[0] == (byte) 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G';
            if (png) {
                checkPng(data, length);
            } else if (data[0] != (byte) 0xff || data[1] != (byte) 0xd8
                    || data[length - 2] != (byte) 0xff || data[length - 1] != (byte) 0xd9) {
                throw new IOException("Expected complete PNG or JPEG");
            }
            return read(data, length, png ? "PNG" : "JPEG");
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid image", invalid);
        } finally {
            budget.release(MAX_INPUT);
            DECODING.set(false);
        }
    }

    // ImageIO can ignore corrupt ancillary chunks. Check framing and CRCs
    // without interpreting any image data or trusting chunk lengths.
    private static void checkPng(byte[] data, int size) throws IOException {
        ByteBuffer input = ByteBuffer.wrap(data, 0, size);
        input.position(8);
        CRC32 crc = new CRC32();
        while (input.remaining() >= 12) {
            int length = input.getInt();
            if (length < 0 || length > input.remaining() - 8) {
                break;
            }
            int position = input.position();
            int type = input.getInt();
            crc.reset();
            crc.update(data, position, length + 4);
            input.position(position + 4 + length);
            if ((int) crc.getValue() != input.getInt()) {
                break;
            }
            if (type == 0x49454e44 && length == 0 && !input.hasRemaining()) {
                return;
            }
        }
        throw new IOException("Corrupt PNG chunks");
    }

    private static BufferedImage read(byte[] data, int length, String format) throws IOException {
        Iterator<ImageReaderSpi> readers = IIORegistry.getDefaultInstance()
                .getServiceProviders(ImageReaderSpi.class, false);
        while (readers.hasNext()) {
            ImageReaderSpi provider = readers.next();
            if (provider.getClass().getModule() == ImageReader.class.getModule()
                    && Arrays.asList(provider.getFormatNames()).contains(format)) {
                return read(data, length, provider.createReaderInstance());
            }
        }
        throw new IOException("Missing JDK image reader");
    }

    private static BufferedImage read(byte[] data, int length, ImageReader reader) throws IOException {
        try (MemoryCacheImageInputStream stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data, 0, length))) {
            AtomicBoolean warning = new AtomicBoolean();
            reader.addIIOReadWarningListener((source, message) -> warning.set(true));
            reader.setInput(stream, true, true);
            if (!accepts(reader.getWidth(0), reader.getHeight(0))) {
                throw new IOException("Image dimensions exceed limits");
            }
            BufferedImage image = reader.read(0);
            if (warning.get() || image == null) {
                throw new IOException("Incomplete image");
            }
            return image;
        } finally {
            reader.dispose();
        }
    }

    static byte[] png(BufferedImage image) {
        Iterator<ImageWriterSpi> writers = IIORegistry.getDefaultInstance()
                .getServiceProviders(ImageWriterSpi.class, false);
        while (writers.hasNext()) {
            ImageWriterSpi provider = writers.next();
            if (provider.getClass().getModule() == ImageWriter.class.getModule()
                    && Arrays.asList(provider.getFormatNames()).contains("PNG")) {
                try {
                    return write(image, provider.createWriterInstance());
                } catch (IOException failure) {
                    return null;
                }
            }
        }
        return null;
    }

    private static byte[] write(BufferedImage image, ImageWriter writer) throws IOException {
        BoundedOutput result = new BoundedOutput();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(result)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), writer.getDefaultWriteParam());
        } finally {
            writer.dispose();
        }
        return result.bytes();
    }

    private static final class BoundedOutput extends OutputStream {
        private final byte[] data = new byte[PNG_LIMIT];
        private int size;

        @Override
        public void write(int value) throws IOException {
            if (size == data.length) {
                throw new IOException("PNG limit exceeded");
            }
            data[size++] = (byte) value;
        }

        @Override
        public void write(byte[] buffer, int offset, int length) throws IOException {
            if (length > data.length - size) {
                throw new IOException("PNG limit exceeded");
            }
            System.arraycopy(buffer, offset, data, size, length);
            size += length;
        }

        byte[] bytes() {
            return Arrays.copyOf(data, size);
        }
    }
}
