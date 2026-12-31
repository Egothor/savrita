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
import java.util.OptionalLong;
import org.egothor.savrita.data.SpillableObjectStore.Reservation;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.concurrent.CompletableFuture;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import org.egothor.savrita.data.SpillableObjectStore.Codec;
import org.egothor.savrita.data.SpillableObjectStore.Handle;
import org.egothor.savrita.data.SpillableObjectStore.Reader;

/**
 * Builds a bounded sequence of records and reads it by ordinal during append or after sealing.
 * Use this synchronous store on a worker. The caller owns the store and any
 * independently sorted results. Values and codec operations must be bounded.
 *
 * @param <T> immutable record type
 */
public final class SpillableRecordStore<T> implements AutoCloseable {
    private final SpillableObjectStore store;
    private final Codec<T> codec;
    private final Handle<T> records;
    private SortStats sortStats;
    private boolean sealed;
    private boolean closed;

    /**
     * Creates an empty store in a caller-authorized directory.
     *
     * @param store shared temporary storage and resource budgets
     * @param codec bounded, lossless record codec
     * @throws IOException if the store cannot be created
     * @throws NullPointerException for a null store or codec
     * @throws IllegalStateException if the backing store is closed
     */
    public SpillableRecordStore(SpillableObjectStore store, Codec<T> codec) throws IOException {
        this.store = Objects.requireNonNull(store);
        this.codec = Objects.requireNonNull(codec);
        records = store.create(codec);
    }

    /**
     * Adds one record in encounter order.
     *
     * @param value record to encode
     * @return zero-based ordinal
     * @throws IOException if encoding or storage fails
     * @throws IllegalStateException if sealed or closed
     */
    public synchronized long append(T value) throws IOException {
        if (sealed || closed) {
            throw new IllegalStateException("Record store is not writable");
        }
        return records.add(value);
    }

    /**
     * Completes the sequence and enables independent positional reads.
     *
     * @throws IOException if storage cannot be sealed
     * @throws IllegalStateException if closed
     */
    public synchronized void seal() throws IOException {
        if (closed) {
            throw new IllegalStateException("Record store closed");
        }
        if (!sealed) {
            records.seal();
            sealed = true;
        }
    }

    /**
     * Reports the number of admitted records.
     *
     * @return current record count
     */
    public synchronized long size() {
        return records.size();
    }

    private void readable() {
        if (closed) {
            throw new IllegalStateException("Record store is not readable");
        }
    }

    /**
     * Decodes the record at the given ordinal.
     *
     * @param index zero-based ordinal
     * @return decoded record
     * @throws IOException if reading or decoding fails
     * @throws IllegalStateException if closed
     * @throws IndexOutOfBoundsException if outside the sequence
     */
    public synchronized T get(long index) throws IOException {
        readable();
        Objects.checkIndex(index, size());
        return records.get(index);
    }

    /**
     * Returns an independent immutable page. The final page can be short.
     *
     * @param offset zero-based ordinal, including the end
     * @param limit maximum records to return
     * @return decoded records in storage order
     * @throws IOException if reading or decoding fails
     * @throws IllegalArgumentException if the limit is outside the supported range
     * @throws IndexOutOfBoundsException if the offset is outside the sequence
     * @throws IllegalStateException if closed
     */
    public synchronized List<T> page(long offset, int limit) throws IOException {
        readable();
        if (offset < 0 || offset > size()) {
            throw new IndexOutOfBoundsException("Invalid page start");
        }
        if (limit < 1 || limit > 256) {
            throw new IllegalArgumentException("Invalid page size");
        }
        int count = (int) Math.min(limit, size() - offset);
        if (count == 0) {
            return List.of();
        }
        try (Reservation _ = reserve(count); Reader<T> reader = records.open()) {
            List<T> page = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                page.add(reader.get(offset + i));
            }
            return List.copyOf(page);
        }
    }

    /**
     * Configures stable initial runs and bounded merge groups. Each group
     * needs one open reader per run and one output writer.
     *
     * @param runRecords maximum decoded records retained in a run
     * @param fanIn maximum number of input runs merged at once
     */
    public record SortLimits(int runRecords, int fanIn) {
        /**
         * Sets finite sorting bounds.
         *
         * @param runRecords maximum run size from 1 through 65536
         * @param fanIn merge width from 2 through 64
         * @throws IllegalArgumentException for an unsupported bound
         */
        public SortLimits {
            if (runRecords < 1 || runRecords > 65536 || fanIn < 2 || fanIn > 64) {
                throw new IllegalArgumentException("Invalid sorting limits");
            }
        }
    }

    /**
     * Reports sorting work for a completed independent result. Bytes count
     * the logical encoded records processed, including repeated merge passes.
     *
     * @param input source records inspected
     * @param output records retained by the predicate
     * @param runs initial sorted runs
     * @param passes merge passes after initial run generation
     * @param processed records inspected and merged across all passes
     * @param bytes logical bytes read and written across all passes
     */
    public record SortStats(long input, long output, long runs, int passes, long processed, long bytes) {}

    /**
     * Returns the completed operation's counters.
     *
     * @return sorting counters
     * @throws IllegalStateException for an ordinary unsorted store
     */
    public synchronized SortStats sortStats() {
        if (sortStats == null) {
            throw new IllegalStateException("No completed sort");
        }
        return sortStats;
    }

    /**
     * Sorts the complete sealed source into a separate sealed result.
     *
     * @param order typed comparison, stable for equal values
     * @param cancelled cooperative cancellation check
     * @param progress cumulative records inspected or merged
     * @return independently owned result
     * @throws IOException for storage, encoding or quota failure
     * @throws IllegalStateException if the source is unsealed or closed
     * @throws CancellationException if cancelled
     */
    public SpillableRecordStore<T> sorted(Comparator<? super T> order, BooleanSupplier cancelled,
                                          LongConsumer progress) throws IOException {
        return sorted(value -> true, order, cancelled, progress);
    }

    /**
     * Filters and sorts a sealed source. The predicate runs once per input.
     *
     * @param filter selects records for the result
     * @param order typed comparison, stable for equal values
     * @param cancelled cooperative cancellation check
     * @param progress cumulative records inspected or merged
     * @return independently owned result
     * @throws IOException for storage, encoding or quota failure
     * @throws IllegalStateException if the source is unsealed or closed
     * @throws CancellationException if cancelled
     */
    public SpillableRecordStore<T> sorted(Predicate<? super T> filter, Comparator<? super T> order,
                                          BooleanSupplier cancelled, LongConsumer progress) throws IOException {
        SpillableObjectStore.Limits budget = store.limits();
        int run = (int) Math.clamp(budget.memoryBytes() / (4L * valueCharge()), 1L, 4096L);
        int fanIn = Math.clamp(budget.streams() - 1, 2, 8);
        return sorted(filter, order, new SortLimits(run, fanIn), cancelled, progress);
    }

    // The codec must fit the declared expansion, including its decoded fields.
    private long valueCharge() {
        return 128L + 4L * store.limits().recordBytes();
    }

    private Reservation reserve(int count) throws IOException {
        long charge = Math.addExact(1024, Math.multiplyExact(count, valueCharge()));
        if (charge > Integer.MAX_VALUE) {
            throw new IOException("Record workspace exceeds maximum reservation");
        }
        return store.reserve((int) charge);
    }

    /**
     * Builds stable sorted runs and merges consecutive groups until one
     * remains. The original source stays available throughout the operation.
     * The caller must close the returned result. The progress callback runs
     * on the calling thread and must not mutate the source.
     *
     * @param filter selects records for the result
     * @param order typed comparison, stable for equal values
     * @param limits memory and merge width bounds
     * @param cancelled cooperative cancellation check
     * @param progress cumulative records inspected or merged
     * @return independently owned sealed result
     * @throws IOException for storage, encoding or quota failure
     * @throws IllegalStateException if the source is unsealed or closed
     * @throws CancellationException if cancelled
     */
    public SpillableRecordStore<T> sorted(Predicate<? super T> filter, Comparator<? super T> order,
                                          SortLimits limits, BooleanSupplier cancelled,
                                          LongConsumer progress) throws IOException {
        Objects.requireNonNull(filter);
        Objects.requireNonNull(order);
        Objects.requireNonNull(limits);
        Objects.requireNonNull(cancelled);
        Objects.requireNonNull(progress);
        synchronized (this) {
            readable();
            if (!sealed) {
                throw new IllegalStateException("Seal before sorting");
            }
        }
        return new Sorter(filter, order, limits, cancelled, progress).sort();
    }

    private final class Sorter {
        private final Predicate<? super T> filter;
        private final Comparator<? super T> order;
        private final SortLimits limits;
        private final BooleanSupplier cancelled;
        private final LongConsumer progress;
        private long processed;
        private long bytes;
        private int passes;

        Sorter(Predicate<? super T> filter, Comparator<? super T> order, SortLimits limits,
               BooleanSupplier cancelled, LongConsumer progress) {
            this.filter = filter;
            this.order = order;
            this.limits = limits;
            this.cancelled = cancelled;
            this.progress = progress;
        }

        private void check() {
            if (cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
        }

        private void visit(T value, boolean retained) throws IOException {
            int length = codec.encode(value).length;
            bytes = Math.addExact(bytes, retained ? 2L * length : length);
            processed = Math.incrementExact(processed);
            if ((processed & 1023) == 0) {
                progress.accept(processed);
            }
        }

        private SpillableRecordStore<T> sort() throws IOException {
            check();
            long input = size();
            long width = limits.runRecords();
            long runs;
            SpillableRecordStore<T> result = new SpillableRecordStore<>(store, codec);
            try {
                generate(result);
                long count = result.size();
                runs = Math.ceilDiv(count, width);
                while (width < count) {
                    check();
                    SpillableRecordStore<T> next = new SpillableRecordStore<>(store, codec);
                    try {
                        merge(result, next, width);
                        result.close();
                    } catch (IOException | RuntimeException | Error failure) {
                        closeAfterFailure(next, failure);
                        throw failure;
                    }
                    result = next;
                    passes++;
                    width = width > count / limits.fanIn() ? count : width * limits.fanIn();
                }
                check();
                progress.accept(processed);
                result.sortStats = new SortStats(input, count, runs, passes, processed, bytes);
                return result;
            } catch (IOException | RuntimeException | Error failure) {
                closeAfterFailure(result, failure);
                throw failure;
            }
        }

        private void generate(SpillableRecordStore<T> result) throws IOException {
            int capacity = (int) Math.min(size(), limits.runRecords());
            try (Reservation _ = reserve(capacity); Reader<T> reader = records.open()) {
                List<T> run = new ArrayList<>(capacity);
                for (long index = 0; index < reader.size(); index++) {
                    check();
                    T value = reader.get(index);
                    boolean retained = filter.test(value);
                    visit(value, retained);
                    if (retained) {
                        run.add(value);
                        if (run.size() == capacity) {
                            flush(run, result);
                        }
                    }
                }
                flush(run, result);
                result.seal();
            }
        }

        private void flush(List<T> run, SpillableRecordStore<T> result) throws IOException {
            run.sort(order);
            for (T value : run) {
                check();
                result.append(value);
            }
            run.clear();
        }

        private final class Cursor implements AutoCloseable {
            private final Reader<T> reader;
            private final long end;
            private final int lane;
            private long index;
            private T value;

            Cursor(SpillableRecordStore<T> source, long start, long end, int lane) throws IOException {
                reader = source.records.open();
                index = start;
                this.end = end;
                this.lane = lane;
            }

            boolean advance() throws IOException {
                if (index == end) {
                    value = null;
                    return false;
                }
                value = reader.get(index++);
                return true;
            }

            @Override
            public void close() throws IOException {
                reader.close();
            }
        }

        // A pass stores consecutive runs in one object. Run boundaries follow
        // from the width, so even millions of runs require no run directory.
        private void merge(SpillableRecordStore<T> source, SpillableRecordStore<T> result,
                           long width) throws IOException {
            try (Reservation _ = reserve(limits.fanIn())) {
                long count = source.size();
                long first = 0;
                while (first < count) {
                    first = group(source, result, first, width, count);
                }
                result.seal();
            }
        }

        private long group(SpillableRecordStore<T> source, SpillableRecordStore<T> result,
                           long first, long width, long count) throws IOException {
            PriorityQueue<Cursor> queue = new PriorityQueue<>((left, right) -> {
                int comparison = order.compare(left.value, right.value);
                return comparison != 0 ? comparison : Integer.compare(left.lane, right.lane);
            });
            List<Cursor> cursors = new ArrayList<>(limits.fanIn());
            long start = first;
            try {
                while (start < count && cursors.size() < limits.fanIn()) {
                    check();
                    long end = start + Math.min(width, count - start);
                    Cursor cursor = new Cursor(source, start, end, cursors.size());
                    cursors.add(cursor);
                    cursor.advance();
                    queue.add(cursor);
                    start = end;
                }
                while (!queue.isEmpty()) {
                    check();
                    Cursor cursor = queue.remove();
                    visit(cursor.value, true);
                    result.append(cursor.value);
                    if (cursor.advance()) {
                        queue.add(cursor);
                    }
                }
            } catch (IOException | RuntimeException | Error failure) {
                for (Cursor cursor : cursors) {
                    closeAfterFailure(cursor, failure);
                }
                throw failure;
            }
            IOException failure = null;
            for (Cursor cursor : cursors) {
                try {
                    cursor.close();
                } catch (IOException error) {
                    if (failure == null) {
                        failure = error;
                    } else {
                        failure.addSuppressed(error);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
            return start;
        }
    }

    private static void closeAfterFailure(AutoCloseable resource, Throwable failure) {
        try {
            resource.close();
        } catch (Exception cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    /**
     * Adapts a sealed snapshot to indexed virtual collections. The mapper
     * must return a stable unique key and bounded presentation cells. Use
     * a new adapter for a new filtered or sorted snapshot. Keep the store
     * open until all page leases have been released.
     *
     * @param mapper projects one immutable record to a display row
     * @return indexed source with a known total and no in-place filtering
     * @throws IllegalStateException if unsealed or closed
     * @throws NullPointerException for a null mapper
     */
    public synchronized PageSource source(Function<? super T, PageSource.Entry> mapper) {
        readable();
        if (!sealed) {
            throw new IllegalStateException("Seal before exposing pages");
        }
        Objects.requireNonNull(mapper);
        return new PageSource() {
            @Override
            public Capabilities capabilities() {
                return new Capabilities(true, true, false, false, false, true);
            }

            @Override
            public Work<Page> load(Request request, Context context) throws Failure {
                if (request.parent() != null || request.cursor() != null || request.offset() > size()) {
                    throw new Failure(Resources.Problem.INVALID_RESPONSE);
                }
                try (Reservation _ = reserve(request.limit()); Reader<T> reader = records.open()) {
                    List<Entry> entries = new ArrayList<>(request.limit());
                    int count = (int) Math.min(request.limit(), reader.size() - request.offset());
                    for (int i = 0; i < count; i++) {
                        if (context.cancelled()) {
                            throw new CancellationException();
                        }
                        entries.add(mapper.apply(reader.get(request.offset() + i)));
                    }
                    Page result = new Page(entries, OptionalLong.of(reader.size()), null, null);
                    return Work.direct(CompletableFuture.completedFuture(result));
                } catch (IOException failure) {
                    throw new Failure(Resources.Problem.UNAVAILABLE, failure);
                }
            }
        };
    }

    /**
     * Releases the owned object and its resources. Other records and sorted
     * results in the same store keep their independent lifetimes.
     *
     * @throws IOException if cleanup fails
     */
    @Override
    public synchronized void close() throws IOException {
        if (!closed) {
            closed = true;
            records.close();
        }
    }
}

