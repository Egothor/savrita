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

package org.egothor.savrita.data;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.egothor.savrita.data.SpillableObjectStore.Codec;
import org.egothor.savrita.data.SpillableObjectStore.Limits;
import org.egothor.savrita.data.SpillableRecordStore.SortLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SpillableRecordStoreTest {
    private record Row(long ordinal, int rank) {}

    private static final Codec<Row> CODEC = new Codec<>() {
        @Override
        public byte[] encode(Row row) {
            return ByteBuffer.allocate(12).putLong(row.ordinal()).putInt(row.rank()).array();
        }

        @Override
        public Row decode(byte[] bytes) {
            ByteBuffer input = ByteBuffer.wrap(bytes);
            return new Row(input.getLong(), input.getInt());
        }
    };
    private static final Comparator<Row> ORDER = Comparator.comparingInt(Row::rank);
    private static final Limits LIMITS = new Limits(8 * 1024 * 1024, 1024, 2, 32, 32768, 32,
            128L * 1024 * 1024, 8, 12);

    @TempDir Path temp;

    private SpillableObjectStore create() throws IOException {
        return new SpillableObjectStore(temp, LIMITS, () -> false);
    }

    @Test
    void boundedPagesAndIndependentSnapshots() throws IOException {
        try (SpillableObjectStore store = create();
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            assertEquals(0, rows.size());
            assertEquals(List.of(), rows.page(0, 1));
            assertThrows(IllegalStateException.class, () -> rows.source(value -> null));
            assertThrows(IllegalStateException.class, () -> rows.sorted(ORDER, () -> false, ignored -> {}));
            assertThrows(IllegalStateException.class, rows::sortStats);
            assertEquals(0, rows.append(new Row(0, 1)));
            List<Row> first = rows.page(0, 16);
            assertEquals(1, rows.append(new Row(1, 2)));
            assertEquals(List.of(new Row(0, 1)), first);
            assertThrows(UnsupportedOperationException.class, () -> first.clear());
            rows.seal();
            rows.seal();
            assertEquals(new Row(1, 2), rows.get(1));
            assertEquals(List.of(new Row(1, 2)), rows.page(1, 256));
            assertEquals(List.of(), rows.page(2, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> rows.get(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> rows.get(2));
            assertThrows(IndexOutOfBoundsException.class, () -> rows.page(3, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> rows.page(-1, 1));
            assertThrows(IllegalArgumentException.class, () -> rows.page(0, 0));
            assertThrows(IllegalArgumentException.class, () -> rows.page(0, 257));
            assertThrows(IllegalStateException.class, () -> rows.append(new Row(2, 1)));
            verifySource(rows);
        }
        empty();
    }

    private static void verifySource(SpillableRecordStore<Row> rows) {
        PageSource source = rows.source(row -> new PageSource.Entry(Long.toString(row.ordinal()),
                List.of(Integer.toString(row.rank()))));
        assertTrue(source.capabilities().indexed());
        assertTrue(source.capabilities().consistent());
        assertTrue(source.capabilities().knownTotal());
        try (Resources owner = new Resources("fixture");
             Resources.PageLease lease = owner.page(source, new PageSource.Request("", null, 1, null, 16))) {
            long deadline = System.nanoTime() + 2_000_000_000L;
            while (lease.snapshot().state() == Resources.State.LOADING) {
                owner.advance();
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            assertEquals(Resources.State.READY, lease.snapshot().state());
            assertEquals(2, lease.snapshot().value().total().orElseThrow());
            assertEquals(List.of(new PageSource.Entry("1", List.of("2"))), lease.snapshot().value().entries());
        }
    }

    @Test
    void stableAscendingDescendingAndFilteredPasses() throws IOException {
        try (SpillableObjectStore store = create();
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            List<Row> input = new ArrayList<>();
            for (int i = 0; i < 17; i++) {
                Row row = new Row(i, i % 3);
                rows.append(row);
                input.add(row);
            }
            rows.seal();
            AtomicLong progress = new AtomicLong();
            try (SpillableRecordStore<Row> ordered = rows.sorted(value -> true, ORDER, new SortLimits(2, 2),
                    () -> false, progress::set);
                 SpillableRecordStore<Row> reversed = rows.sorted(ORDER.reversed(), () -> false, ignored -> {});
                 SpillableRecordStore<Row> selected = rows.sorted(value -> value.rank() == 1, ORDER,
                         () -> false, ignored -> {})) {
                assertEquals(input.stream().sorted(ORDER).toList(), ordered.page(0, 17));
                assertEquals(input.stream().sorted(ORDER.reversed()).toList(), reversed.page(0, 17));
                assertEquals(input.stream().filter(value -> value.rank() == 1).toList(), selected.page(0, 17));
                assertEquals(9, ordered.sortStats().runs());
                assertEquals(4, ordered.sortStats().passes());
                assertEquals(85, ordered.sortStats().processed());
                assertEquals(85, progress.get());
                assertEquals(2040, ordered.sortStats().bytes());
                assertEquals(0, reversed.sortStats().passes());
                assertEquals(input, rows.page(0, 17));
            }
            assertThrows(IllegalArgumentException.class, () -> new SortLimits(0, 2));
            assertThrows(IllegalArgumentException.class, () -> new SortLimits(1, 1));
            assertThrows(IllegalArgumentException.class, () -> new SortLimits(1, 65));
            try (SpillableRecordStore<Row> single = rows.sorted(value -> true, ORDER, new SortLimits(9, 2),
                    () -> false, ignored -> {})) {
                assertEquals(1, single.sortStats().passes());
                assertEquals(input.stream().sorted(ORDER).toList(), single.page(0, 17));
            }
        }
        empty();
    }

    @Test
    void externalSortUsesPrivateFilesForRunsAndOutput() throws IOException {
        Limits limits = new Limits(1 << 20, 128, 0, 0, 64, 60, 1 << 20, 4, 8);
        AtomicBoolean intermediate = new AtomicBoolean();
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            for (int i = 0; i < 600; i++) {
                rows.append(new Row(i, 600 - i));
            }
            rows.seal();
            try (SpillableRecordStore<Row> sorted = rows.sorted(value -> true, ORDER,
                    new SortLimits(128, 2), () -> false, ignored -> {
                try (Stream<Path> paths = Files.walk(temp)) {
                    List<Path> entries = paths.filter(path -> !path.equals(temp)).toList();
                    assertTrue(entries.size() >= 5);
                    if (entries.size() == 7) {
                        intermediate.set(true);
                    }
                    for (Path path : entries) {
                        assertEquals(PosixFilePermissions.fromString(Files.isDirectory(path) ? "rwx------" : "rw-------"),
                                Files.getPosixFilePermissions(path));
                    }
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            })) {
                assertTrue(intermediate.get());
                assertEquals(3, sorted.sortStats().passes());
                assertEquals(new Row(599, 1), sorted.get(0));
                assertEquals(new Row(0, 600), sorted.get(599));
            }
        }
        empty();
    }

    @Test
    void cancellationAndComparisonFailurePreserveOnlyTheSource() throws IOException {
        try (SpillableObjectStore store = create();
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            for (int i = 0; i < 2048; i++) {
                rows.append(new Row(i, i % 5));
            }
            rows.seal();
            long disk = store.stats().diskBytes();
            AtomicLong progress = new AtomicLong();
            assertThrows(CancellationException.class, () -> rows.sorted(ORDER,
                    () -> progress.get() >= 2048, progress::set));
            assertEquals(disk, store.stats().diskBytes());
            assertThrows(IllegalArgumentException.class, () -> rows.sorted((a, b) -> {
                throw new IllegalArgumentException("Invalid comparison");
            }, () -> false, ignored -> {}));
            assertEquals(disk, store.stats().diskBytes());
            assertEquals(new Row(2047, 2), rows.get(2047));
        }
        empty();
    }

    @Test
    void quotaFailureAndCancelledMergeReleaseIntermediateObjects() throws IOException {
        Limits limits = new Limits(2 << 20, 128, 1, 8, 4096, 32, 4L << 20, 4, 3);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            for (int i = 0; i < 2048; i++) {
                rows.append(new Row(i, i % 16));
            }
            rows.seal();
            long disk = store.stats().diskBytes();
            assertThrows(SpillableObjectStore.QuotaExceeded.class,
                    () -> rows.sorted(value -> true, ORDER, new SortLimits(128, 4), () -> false, ignored -> {}));
            assertEquals(1, store.stats().objects());
            assertEquals(0, store.stats().streams());
            assertEquals(disk, store.stats().diskBytes());
            AtomicLong progress = new AtomicLong();
            assertThrows(CancellationException.class,
                    () -> rows.sorted(value -> true, ORDER, new SortLimits(128, 2),
                            () -> progress.get() >= 3072, progress::set));
            assertEquals(3072, progress.get());
            assertEquals(1, store.stats().objects());
            assertEquals(0, store.stats().streams());
            assertEquals(disk, store.stats().diskBytes());
            assertEquals(new Row(2047, 15), rows.get(2047));
        }
        empty();
    }

    @Test
    void emptyAndFilteredResultsRemainIndependentOfSourceClosure() throws IOException {
        try (SpillableObjectStore store = create()) {
            SpillableRecordStore<Row> sorted;
            try (SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
                rows.append(new Row(0, -2));
                rows.seal();
                try (SpillableRecordStore<Row> empty = rows.sorted(value -> false, ORDER, () -> false, ignored -> {})) {
                    assertEquals(0, empty.size());
                    assertEquals(0, empty.sortStats().runs());
                    assertEquals(0, empty.sortStats().passes());
                    assertEquals(List.of(), empty.page(0, 1));
                }
                sorted = rows.sorted(ORDER, () -> false, ignored -> {});
            }
            try (sorted) {
                assertEquals(List.of(new Row(0, -2)), sorted.page(0, 1));
            }
            assertThrows(IllegalStateException.class, () -> sorted.get(0));
            assertThrows(IllegalStateException.class, () -> sorted.page(0, 1));
            assertThrows(IllegalStateException.class, sorted::seal);
            assertEquals(0, store.stats().objects());
        }
        empty();
    }

    @Test
    void millionRecordsPreserveEveryOrdinalWithinTheSharedBudget() throws IOException {
        int count = 1_000_000;
        int ranks = 100;
        long started = System.nanoTime();
        try (SpillableObjectStore store = create();
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            for (int i = 0; i < count; i++) {
                rows.append(new Row(i, i % ranks));
            }
            rows.seal();
            assertTrue(store.stats().diskBytes() > 0);
            long before = store.stats().reads();
            assertEquals(new Row(count - 1, 99), rows.page(count - 1, 16).getFirst());
            assertTrue(store.stats().reads() - before <= 2);
            long sortStarted = System.nanoTime();
            AtomicLong progress = new AtomicLong();
            try (SpillableRecordStore<Row> ordered = rows.sorted(value -> true, ORDER, new SortLimits(4096, 8),
                    () -> false, progress::set)) {
                long sortedAt = System.nanoTime();
                assertEquals(count, ordered.size());
                assertTrue(ordered.sortStats().passes() > 1);
                assertEquals(ordered.sortStats().processed(), progress.get());
                long offset = 0;
                while (offset < count) {
                    for (Row row : ordered.page(offset, 256)) {
                        int rank = (int) (offset / (count / ranks));
                        long ordinal = offset % (count / ranks) * ranks + rank;
                        assertEquals(rank, row.rank());
                        assertEquals(ordinal, row.ordinal());
                        offset++;
                    }
                }
                assertEquals(count, offset);
                assertTrue(store.stats().peakMemoryBytes() <= LIMITS.memoryBytes());
                assertTrue(store.stats().peakDiskBytes() <= LIMITS.diskBytes());
                assertTrue(store.stats().compressedBytes() > 0);
                assertTrue(store.stats().rawBytes() > 0);
                System.out.printf(Locale.ROOT,
                        "records=%d ingestNs=%d sortNs=%d verifyNs=%d recordsPerSecond=%.1f passes=%d "
                        + "processedBytes=%d rawBytes=%d compressedBytes=%d compression=%.3f "
                        + "peakMemoryBytes=%d peakDiskBytes=%d reads=%d%n",
                        count, sortStarted - started, sortedAt - sortStarted, System.nanoTime() - sortedAt,
                        count * 1_000_000_000.0 / (sortedAt - sortStarted), ordered.sortStats().passes(),
                        ordered.sortStats().bytes(), store.stats().rawBytes(), store.stats().compressedBytes(),
                        (double) store.stats().rawBytes() / store.stats().compressedBytes(),
                        store.stats().peakMemoryBytes(), store.stats().peakDiskBytes(), store.stats().reads());
            }
        }
        empty();
    }

    private void empty() throws IOException {
        try (Stream<Path> files = Files.list(temp)) {
            assertEquals(0, files.count());
        }
    }
}

