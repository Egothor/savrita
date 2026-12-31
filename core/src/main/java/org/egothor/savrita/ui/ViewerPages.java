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

package org.egothor.savrita.ui;

import java.io.BufferedReader;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import java.util.regex.Matcher;
import org.egothor.savrita.render.Cells;

/**
 * Bounded, single-pass page construction shared by immutable text, indexed lines
 * and a local UTF-8 stream. A cursor never retains a discarded line.
 */
final class ViewerPages {
    static final int ROWS = 64;
    static final int UNITS = 4096;
    static final int LOCAL = 1_048_576;
    static final long UNKNOWN = -1;
    static final int SEARCH_LIMIT = 4096;

    record Line(String text, boolean complete) {}
    record Version(Object key, long size, FileTime modified) {}
    record Request(long start, long offset, long target, long origin, int column,
                   String query, boolean backwards, boolean tail, Version expected) {}
    record Page(long first, List<Line> lines, long offset, long total, long bytes,
                long visits, int hit, boolean limited, Version version) {
        long end() {
            return first + lines.size();
        }
    }

    private final String text;
    private final LongFunction<String> source;
    private final long total;
    private final Path root;
    private final Path file;

    ViewerPages(String value) {
        text = Objects.requireNonNull(value);
        if (text.length() > LOCAL || text.indexOf(0) >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            throw new IllegalArgumentException("Invalid or oversized local text");
        }
        source = null;
        total = UNKNOWN;
        root = null;
        file = null;
    }

    ViewerPages(long count, LongFunction<String> lines) {
        if (count < 0) {
            throw new IllegalArgumentException("Negative line count");
        }
        text = null;
        source = Objects.requireNonNull(lines);
        total = count;
        root = null;
        file = null;
    }

    ViewerPages(Path directory, Path path) {
        text = null;
        source = null;
        total = UNKNOWN;
        root = directory.toAbsolutePath().normalize();
        file = path.toAbsolutePath().normalize();
        if (!file.startsWith(root) || root.equals(file) || !file.getFileSystem().equals(Path.of(".").getFileSystem())) {
            throw new IllegalArgumentException("File outside local root");
        }
    }

    long total() {
        return total;
    }

    boolean indexed() {
        return source != null;
    }

    private Version version() throws IOException {
        for (Path part = file; part != null; part = part.getParent()) {
            if (Files.isSymbolicLink(part)) {
                throw new IOException("Symbolic link");
            }
        }
        BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile() || !Files.isReadable(file)) {
            throw new IOException("Unavailable file");
        }
        return new Version(attrs.fileKey(), attrs.size(), attrs.lastModifiedTime());
    }

    Page read(Request request, BooleanSupplier cancelled, LongConsumer progress) throws IOException {
        if (file == null) {
            if (source != null) {
                return scan(request, new Cursor(null, request, cancelled), null, progress);
            }
            try (StringReader reader = new StringReader(text)) {
                reader.skip(request.offset());
                return scan(request, new Cursor(reader, request, cancelled), null, progress);
            }
        }
        Version before = version();
        if (request.expected() != null && !before.equals(request.expected())) {
            return stale(before);
        }
        try (SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            channel.position(request.offset());
            try (Counter input = new Counter(Channels.newInputStream(channel));
                 BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()))) {
                Page result = scan(request, new Cursor(reader, request, cancelled), before, progress);
                if (!version().equals(before)) {
                    return stale(before);
                }
                return new Page(result.first(), result.lines(), result.offset(), result.total(), input.bytes,
                        result.visits(), result.hit(), result.limited(), before);
            }
        }
    }

    private static Page stale(Version version) {
        return new Page(UNKNOWN, List.of(), 0, UNKNOWN, 0, 0, -1, false, version);
    }

    private static final class Counter extends FilterInputStream {
        long bytes;

        Counter(InputStream stream) {
            super(stream);
        }

        @Override
        public int read(byte[] buffer, int start, int length) throws IOException {
            int count = super.read(buffer, start, length);
            if (count > 0) {
                bytes += count;
            }
            return count;
        }
    }

    private static Line preview(String value, boolean overflow) {
        if (!overflow && value.length() <= UNITS) {
            return new Line(value, true);
        }
        // The last cluster may continue beyond the retained prefix.
        Matcher matcher = Cells.clusters(value.substring(0, Math.min(value.length(), UNITS + 2)));
        int end = 0;
        while (matcher.find() && matcher.end() <= UNITS) {
            if (matcher.end() == UNITS && value.length() > UNITS + 1
                    && Character.isHighSurrogate(value.charAt(UNITS))) {
                break;
            }
            end = matcher.end();
        }
        return new Line(value.substring(0, end), false);
    }

    private final class Cursor {
        private final Reader reader;
        private final BooleanSupplier cancelled;
        private long offset;
        private long index;
        private boolean done;
        private boolean stopped;
        private int units;

        Cursor(Reader reader, Request request, BooleanSupplier cancelled) {
            this.reader = reader;
            this.cancelled = cancelled;
            offset = request.offset();
            index = request.start();
        }

        private int unit() throws IOException {
            if ((units++ & 4095) == 0 && cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            int value = reader.read();
            if (value >= 0) {
                if (text != null) {
                    offset++;
                } else if (value < 128) {
                    offset++;
                } else if (value < 2048) {
                    offset += 2;
                } else if (Character.isHighSurrogate((char) value)) {
                    offset += 4;
                } else if (!Character.isLowSurrogate((char) value)) {
                    offset += 3;
                }
            }
            return value;
        }

        private Line next(boolean bounded) throws IOException {
            if (cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            if (source != null) {
                if (index >= total) {
                    return null;
                }
                String value = Objects.requireNonNull(source.apply(index));
                if (value.length() > 16_384 || value.indexOf(0) >= 0
                        || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
                        || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
                    throw new IOException("Invalid line");
                }
                index++;
                return preview(value, false);
            }
            if (done) {
                return null;
            }
            StringBuilder value = new StringBuilder();
            boolean overflow = false;
            boolean first = offset == 0;
            int character = unit();
            if (first && character == 0xfeff) {
                character = unit();
            }
            while (character >= 0 && character != '\n') {
                if (character == '\r') {
                    if (unit() != '\n') {
                        throw new IOException("Lone carriage return");
                    }
                    break;
                }
                if (character == 0) {
                    throw new IOException("NUL");
                }
                if (value.length() <= UNITS + 1) {
                    value.append((char) character);
                } else if (bounded) {
                    stopped = true;
                    break;
                } else {
                    overflow = true;
                }
                character = unit();
            }
            done = character < 0;
            if (done && first && value.isEmpty()) {
                return null;
            }
            index++;
            return preview(value.toString(), overflow);
        }
    }

    private static int match(Line line, Request request, long index) {
        String value = line.text();
        String query = request.query();
        int start = index == request.origin() ? request.column() : request.backwards() ? value.length() : 0;
        int position = request.backwards() ? value.lastIndexOf(query, start - query.length())
                : value.indexOf(query, start);
        if (position < 0) {
            return -1;
        }
        BitSet boundaries = new BitSet(value.length() + 1);
        boundaries.set(0);
        Matcher clusters = Cells.clusters(value);
        while (clusters.find()) {
            boundaries.set(clusters.end());
        }
        while (position >= 0) {
            if (boundaries.get(position) && boundaries.get(position + query.length())) {
                return position;
            }
            position = request.backwards() ? value.lastIndexOf(query, position - 1) : value.indexOf(query, position + 1);
        }
        return -1;
    }

    private Page scan(Request request, Cursor cursor, Version version, LongConsumer progress) throws IOException {
        ArrayDeque<Line> lines = new ArrayDeque<Line>();
        long first = request.target();
        long next = cursor.offset;
        long visits = 0;
        int hit = -1;
        boolean limited = false;
        long count = total;
        while (lines.size() < ROWS || request.tail()) {
            if (request.backwards() && cursor.index > request.origin()) {
                break;
            }
            if (source != null && request.query() != null && visits == SEARCH_LIMIT && hit < 0) {
                limited = true;
                break;
            }
            long index = cursor.index;
            Line line = cursor.next(index >= request.target() && !request.tail());
            if (line == null) {
                count = index;
                break;
            }
            visits++;
            if ((visits & 8191) == 0) {
                progress.accept(visits);
            }
            if (cursor.done) {
                count = cursor.index;
            }
            if (index < request.target()) {
                continue;
            }
            if (request.query() != null && (hit < 0 || request.backwards())) {
                if (!line.complete()) {
                    limited = true;
                    break;
                }
                int position = match(line, request, index);
                if (position < 0) {
                    continue;
                }
                first = index;
                hit = position;
                lines.clear();
            }
            if (lines.size() == ROWS) {
                lines.removeFirst();
                first++;
            }
            lines.addLast(line);
            next = cursor.offset;
            if (cursor.done) {
                break;
            }
            if (cursor.stopped) {
                next = UNKNOWN;
                break;
            }
        }
        if (request.backwards() && request.start() > 0 && hit < 0) {
            limited = true;
        }
        return new Page(first, List.copyOf(lines), next, count, 0, visits, hit, limited, version);
    }
}
