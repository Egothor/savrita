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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.data.SpillableObjectStore;
import org.egothor.savrita.data.SpillableRecordStore;
import org.egothor.savrita.ui.FilePicker.Entry;
import org.egothor.savrita.ui.FilePicker.Metadata;
import org.egothor.savrita.ui.FilePicker.Order;
import org.egothor.savrita.ui.FilePicker.Options;

/**
 * One captured directory. All store operations belong to the resource workers.
 * The owner receives only bounded snapshots and coalesced counters.
 */
final class FileDirectory {
    record Item(Metadata metadata, String identity, int permissions) {
        Entry entry() {
            return metadata.entry();
        }
    }

    @FunctionalInterface
    interface Provider {
        void enumerate(String key, Source.Context context, Consumer<Item> publish) throws Exception;
    }

    record Request(Order order, String selected, String anchor, int distance, int rows) {}

    record Page(int start, int count, int selected, int top, List<Item> items) {}

    record Progress(int found, int sorted, boolean sorting, List<Item> prefix) {}

    private static final SpillableObjectStore.Codec<Item> CODEC = new SpillableObjectStore.Codec<>() {
        @Override
        public byte[] encode(Item item) throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(bytes)) {
                Entry entry = item.entry();
                out.writeUTF(entry.name());
                out.writeUTF(entry.key());
                out.writeBoolean(entry.directory());
                Metadata metadata = item.metadata();
                out.writeLong(metadata.size() == null ? -1 : metadata.size());
                out.writeBoolean(metadata.modified() != null);
                if (metadata.modified() != null) {
                    out.writeLong(metadata.modified().getEpochSecond());
                    out.writeInt(metadata.modified().getNano());
                }
                out.writeUTF(item.identity());
                out.writeInt(item.permissions());
            }
            return bytes.toByteArray();
        }

        @Override
        public Item decode(byte[] bytes) throws IOException {
            try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
                Entry entry = new Entry(in.readUTF(), in.readUTF(), in.readBoolean());
                long size = in.readLong();
                Instant modified = in.readBoolean() ? Instant.ofEpochSecond(in.readLong(), in.readInt()) : null;
                return new Item(new Metadata(entry, size < 0 ? null : size, modified), in.readUTF(), in.readInt());
            }
        }
    };

    private final Resources resources;
    private final Options options;
    private final Object work = new Object();
    private final Resources.Release release;
    private final ArrayList<Item> prefix = new ArrayList<>();
    private Runnable redraw;
    private boolean posted;
    private volatile boolean retired;
    private volatile boolean exhausted;
    private final List<Item> retained = new ArrayList<>();
    private volatile boolean complete;
    private boolean sorting;
    private int found;
    private int sorted;
    private SpillableObjectStore store;
    private SpillableRecordStore<Item> raw;
    private SpillableRecordStore<Item> ordered;
    private volatile Page result;
    private volatile Request request;
    private volatile Request adopted;
    private int pages;
    private volatile long reads;

    FileDirectory(Resources resources, Options options, Runnable redraw, Request request) {
        this.resources = resources;
        this.options = options;
        this.redraw = redraw;
        this.request = request;
        release = resources.releaseOnRetirement(this::dispose);
    }

    synchronized void attach(Runnable callback) {
        if (!retired) {
            redraw = callback;
        }
    }

    synchronized void retire() {
        retired = true;
        prefix.clear();
        redraw = null;
        if (release != null) {
            release.close();
        }
    }

    private void dispose() {
        retired = true;
        synchronized (work) {
            if (store != null) {
                try {
                    store.close();
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
        }
    }

    private synchronized void wake() {
        if (!posted && !retired) {
            posted = resources.post(() -> {
                Runnable callback;
                synchronized (this) {
                    posted = false;
                    callback = redraw;
                }
                if (callback != null) {
                    callback.run();
                }
            });
            if (!posted) {
                throw new Busy();
            }
        }
    }

    private static final class Busy extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    synchronized Progress progress() {
        Progress progress = new Progress(found, sorted, sorting, List.copyOf(prefix));
        prefix.clear();
        return progress;
    }

    boolean complete() {
        return complete;
    }

    boolean exhausted() {
        return exhausted;
    }

    Page result() {
        return result;
    }

    long reads() {
        return reads;
    }

    int pages() {
        return pages;
    }

    boolean matchesOrder() {
        return adopted != null && request.order().equals(adopted.order());
    }

    boolean matchesRequest() {
        return request.equals(adopted);
    }

    Source.Work<List<Entry>> relocate(Source.Context context) throws Source.Failure {
        synchronized (work) {
            check(context);
            Request chosen = request;
            try {
                result = ordered == null ? locate(result.items(), chosen) : locate(ordered, chosen, context);
                adopted = chosen;
                return marker();
            } catch (IOException failure) {
                return storageFailure(failure);
            }
        }
    }

    void request(Request value) {
        request = value;
    }

    private void check(Source.Context context) {
        if (retired || context.cancelled()) {
            throw new CancellationException();
        }
    }

    private void offer(Item item, Source.Context context) {
        check(context);
        try {
            synchronized (work) {
                check(context);
                raw.append(item);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        synchronized (this) {
            check(context);
            wake();
            found = Math.incrementExact(found);
            if (found <= options.residentRecords()) {
                prefix.add(item);
                retained.add(item);
            }
        }
    }

    Source.Work<List<Entry>> capture(Provider provider, String key, Source.Context context) throws Exception {
        if (release == null) {
            throw new Source.Failure(Resources.Problem.BUSY);
        }
        try {
            synchronized (work) {
                check(context);
                Path directory = options.temporaryDirectory();
                if (directory == null && options.limits().diskBytes() != 0) {
                    directory = Path.of(System.getProperty("java.io.tmpdir"));
                }
                store = new SpillableObjectStore(directory, options.limits(), () -> retired);
                raw = new SpillableRecordStore<>(store, CODEC);
            }
            provider.enumerate(key, context, item -> offer(item, context));
            synchronized (work) {
                check(context);
                raw.seal();
                complete = true;
            }
            return arrange(context);
        } catch (Busy busy) {
            throw new Source.Failure(Resources.Problem.BUSY, busy);
        } catch (UncheckedIOException failure) {
            return storageFailure(failure.getCause());
        } catch (IOException failure) {
            return storageFailure(failure);
        } catch (UnsupportedOperationException | SecurityException failure) {
            throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
        }
    }

    private Source.Work<List<Entry>> storageFailure(IOException failure) throws Source.Failure {
        if (failure instanceof SpillableObjectStore.QuotaExceeded) {
            exhausted = true;
            return incomplete();
        }
        throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
    }

    // A failed migration can leave an appendable, readable prefix.
    // The fallback never infers absence and never resumes the failed write.
    private Source.Work<List<Entry>> incomplete() {
        synchronized (work) {
            Request chosen = request;
            ArrayList<Item> rows = new ArrayList<>(retained);
            rows.removeIf(item -> !matches(item, chosen.order()));
            rows.sort(comparator(chosen.order()));
            result = locate(rows, chosen);
            adopted = chosen;
            return marker();
        }
    }

    private static Source.Work<List<Entry>> marker() {
        return Source.Work.direct(CompletableFuture.completedFuture(List.of()));
    }

    Source.Work<List<Entry>> arrange(Source.Context context) throws Source.Failure {
        synchronized (work) {
            check(context);
            if (exhausted) {
                return incomplete();
            }
            try {
                synchronized (this) {
                    sorting = true;
                    sorted = 0;
                    wake();
                }
                Request chosen = request;
                if (ordered != null && ordered != raw) {
                    ordered.close();
                    ordered = null;
                }
                Order order = chosen.order();
                if (raw.size() <= options.residentRecords()) {
                    ArrayList<Item> small = new ArrayList<>(retained);
                    small.removeIf(item -> !matches(item, order));
                    small.sort(comparator(order));
                    result = locate(small, chosen);
                } else {
                    ordered = raw.sorted(item -> matches(item, order), comparator(order),
                            () -> retired || context.cancelled(), count -> {
                                synchronized (this) {
                                    sorted = Math.toIntExact(Math.min(count, found));
                                    wake();
                                }
                            });
                    result = locate(ordered, chosen, context);
                }
                check(context);
                adopted = chosen;
                return marker();
            } catch (Busy busy) {
                throw new Source.Failure(Resources.Problem.BUSY, busy);
            } catch (IOException failure) {
                return storageFailure(failure);
            }
        }
    }

    static boolean matches(Item item, Order order) {
        String filter = order.filter();
        return item.entry().directory() || (filter.startsWith("*")
                ? item.entry().name().endsWith(filter.substring(1)) : item.entry().name().contains(filter));
    }

    private static Comparator<Item> comparator(Order order) {
        Comparator<Item> key = switch (order.column()) {
            case NAME -> Comparator.comparing(item -> item.entry().name());
            case SIZE -> Comparator.comparing(item -> item.metadata().size(),
                    Comparator.<Long>nullsLast(order.descending() ? Comparator.reverseOrder() : Comparator.naturalOrder()));
            case MODIFIED -> Comparator.comparing(item -> item.metadata().modified(),
                    Comparator.<Instant>nullsLast(order.descending() ? Comparator.reverseOrder() : Comparator.naturalOrder()));
        };
        if (order.column() == FilePicker.Column.NAME && order.descending()) {
            key = key.reversed();
        }
        return Comparator.comparing((Item item) -> item.entry().directory()).reversed()
                .thenComparing(key).thenComparing(item -> item.entry().name()).thenComparing(item -> item.entry().key());
    }

    private static Page locate(List<Item> items, Request chosen) {
        int selected = 0;
        int anchor = -1;
        for (int i = 0; i < items.size(); i++) {
            String key = items.get(i).entry().key();
            if (key.equals(chosen.selected())) {
                selected = i;
            }
            if (key.equals(chosen.anchor())) {
                anchor = i;
            }
        }
        return new Page(0, items.size(), selected, Math.max(0, anchor), List.copyOf(items));
    }

    private Page locate(SpillableRecordStore<Item> records, Request chosen, Source.Context context) throws IOException {
        int selected = -1;
        int anchor = -1;
        int total = Math.toIntExact(records.size());
        int at = 0;
        while (at < total && (chosen.selected() != null || chosen.anchor() != null)) {
            check(context);
            List<Item> part = records.page(at, 128);
            for (Item item : part) {
                String key = item.entry().key();
                if (key.equals(chosen.selected())) {
                    selected = at;
                }
                if (key.equals(chosen.anchor())) {
                    anchor = at;
                }
                at++;
            }
            if (anchor >= 0 && (chosen.selected() == null || chosen.selected().equals(chosen.anchor())
                    || selected >= 0)) {
                break;
            }
        }
        selected = Math.max(0, selected);
        int top = anchor < 0 ? Math.max(0, selected - chosen.distance()) : anchor;
        return page(records, selected, top, chosen.rows());
    }

    private Page page(SpillableRecordStore<Item> records, int selected, int top, int rows) throws IOException {
        int count = Math.toIntExact(records.size());
        int first = Math.max(0, Math.min(top, selected) - 32);
        first = Math.max(first, selected - Math.max(0, rows - 1) - 32);
        int size = Math.min(256, Math.max(64, rows + 64));
        pages++;
        List<Item> slice = records.page(first, size);
        reads = store.stats().reads();
        return new Page(first, count, selected, top, slice);
    }

    Source.Work<Page> fetch(int selected, int top, int rows, Source.Context context) throws Source.Failure {
        synchronized (work) {
            check(context);
            try {
                Page result = page(ordered == null ? raw : ordered, selected, top, rows);
                return Source.Work.direct(CompletableFuture.completedFuture(result));
            } catch (IOException failure) {
                throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
            }
        }
    }

    Item find(String name, Source.Context context) throws IOException {
        synchronized (work) {
            check(context);
            // Direct validation may start before the enumeration worker initializes its store.
            if (raw == null) {
                return null;
            }
            long offset = 0;
            while (offset < raw.size()) {
                check(context);
                List<Item> part = raw.page(offset, 128);
                for (Item item : part) {
                    if (item.entry().name().equals(name)) {
                        return item;
                    }
                }
                offset += part.size();
            }
            return null;
        }
    }
}
