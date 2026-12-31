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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Owns temporary, append-only objects with independently compressed blocks.
 * Operations serialize on the store. Run them on a worker and close the store
 * when the owning operation ends. The directory must be trusted and stable.
 * Disk spilling requires verified owner-only POSIX access at creation.
 * Explicit close releases resources deterministically. Before admission and
 * writes, the store also reclaims queued abandoned owners on a best-effort
 * basis. No reclamation deadline is guaranteed.
 * The store never shares objects across instances or reopens old files.
 * Compression does not provide confidentiality or secure erasure.
 */
public final class SpillableObjectStore implements AutoCloseable {
    private static final Set<PosixFilePermission> DIRECTORY_MODE =
            PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE_MODE =
            PosixFilePermissions.fromString("rw-------");
    private static final int OVERHEAD = 512 * 1024;
    private static final int OBJECT = 512;
    private static final int READER = 256;
    private static final int BLOCK = 128;
    private static final int INDEX = 32;
    private static final int MAX_BLOCK = 16 * 1024 * 1024;

    /**
     * Configures a single shared budget for all handles, readers and reservations.
     * Byte counts charge payloads and conservative workspace allowances.
     *
     * @param memoryBytes total charged RAM in bytes
     * @param objectBytes per-object resident threshold in framed logical bytes
     * @param residentObjects maximum number of objects with resident storage
     * @param residentRecords per-object record threshold before spilling
     * @param blockBytes maximum uncompressed block size, including framing
     * @param recordBytes maximum encoded record size without its four-byte length
     * @param diskBytes maximum temporary data and index bytes, zero for RAM only
     * @param objects maximum number of live or reader-retained objects
     * @param streams maximum combined open writers and readers
     */
    public record Limits(int memoryBytes, int objectBytes, int residentObjects, int residentRecords,
                         int blockBytes, int recordBytes, long diskBytes, int objects, int streams) {
        /**
         * Validates finite bounds and reserves room for compression workspace.
         *
         * @param memoryBytes total charged RAM in bytes
         * @param objectBytes per-object logical threshold
         * @param residentObjects maximum resident objects
         * @param residentRecords record threshold per object
         * @param blockBytes block size from 64 through 16 MiB
         * @param recordBytes positive record limit at most block size minus four
         * @param diskBytes temporary quota including indexes
         * @param objects maximum number of objects
         * @param streams maximum number of streams
         * @throws IllegalArgumentException for inconsistent or insufficient bounds
         */
        public Limits {
            if (blockBytes < 64 || blockBytes > MAX_BLOCK || recordBytes < 1 || recordBytes > blockBytes - 4
                    || memoryBytes < OVERHEAD + 4L * blockBytes + recordBytes || objectBytes < 0
                    || residentObjects < 0 || residentRecords < 0 || diskBytes < 0 || objects < 1 || streams < 1) {
                throw new IllegalArgumentException("Invalid temporary storage limits");
            }
        }

        /**
         * Supplies a moderate local configuration for records of up to 32 KiB.
         * Applications should lower the disk limit for smaller storage grants.
         *
         * @return limits with 16 MiB RAM and 1 GiB temporary disk
         */
        public static Limits defaults() {
            return new Limits(16 << 20, 2 << 20, 8, 4096, 65536, 32768, 1L << 30, 32, 16);
        }
    }

    /**
     * Converts a single value without Java serialization. The codec must bound
     * its own allocation and decoded expansion. The store copies encoded bytes
     * before returning from an append and supplies fresh bytes to the decoder.
     *
     * @param <T> logical record type
     */
    public interface Codec<T> {
        /**
         * Encodes a record. The result must fit the configured record limit.
         *
         * @param value non-null logical value
         * @return encoded record bytes
         * @throws IOException if encoding fails
         */
        byte[] encode(T value) throws IOException;

        /**
         * Decodes one complete record without changing the store.
         *
         * @param bytes caller-owned record image
         * @return decoded non-null value
         * @throws IOException if the image cannot be decoded
         */
        T decode(byte[] bytes) throws IOException;
    }

    /**
     * Reports object lifetime separately from its storage medium.
     */
    public enum State {
        /**
         * Appends and reader snapshots are allowed.
         */
        APPENDING,
        /**
         * Only reads are allowed.
         */
        SEALED,
        /**
         * A failed write precludes further use.
         */
        FAILED,
        /**
         * Deletion is waiting for outstanding readers.
         */
        DELETING,
        /**
         * The object has been released.
         */
        DELETED
    }

    /**
     * Signals an admission limit, including the RAM-only policy.
     */
    public static final class QuotaExceeded extends IOException {
        private static final long serialVersionUID = 1L;

        private QuotaExceeded(String message) {
            super(message);
        }
    }

    /**
     * Captures actual compressed and logical work plus conservative budget charges.
     * Byte counters for blocks are cumulative and exclude migrations.
     *
     * @param memoryBytes current charged bytes of RAM
     * @param diskBytes currently owned data and index bytes
     * @param peakMemoryBytes highest simultaneous RAM charge
     * @param peakDiskBytes highest simultaneous disk charge
     * @param blocks blocks compressed since construction
     * @param compressedBytes cumulative GZIP payload bytes
     * @param rawBytes cumulative uncompressed framed bytes
     * @param reads number of blocks inflated
     * @param objects currently owned objects
     * @param streams open writer and reader count
     */
    public record Stats(int memoryBytes, long diskBytes, int peakMemoryBytes, long peakDiskBytes,
                        long blocks, long compressedBytes, long rawBytes, long reads, int objects, int streams) {}

    private final Limits limits;
    private final Path directory;
    private final BooleanSupplier cancelled;
    private final ReferenceQueue<Object> abandoned = new ReferenceQueue<>();
    private final Set<Storage> handles = new LinkedHashSet<>();
    private final Set<Snapshot> readers = new LinkedHashSet<>();
    private final Set<Charge> reservations = new LinkedHashSet<>();
    private final Set<Storage> retries = new LinkedHashSet<>();
    private Cursor direct;
    private byte[] packed;
    private int memory;
    private int peakMemory;
    private int resident;
    private int streams;
    private long disk;
    private long reservedDisk;
    private long peakDisk;
    private long blocks;
    private long compressed;
    private long raw;
    private long reads;
    private long next;
    private Path temporary;
    private boolean closed;

    /**
     * Creates a store without touching the filesystem. The first spill creates
     * an owned private directory beneath the supplied local root.
     *
     * @param directory trusted absolute, normalized, local directory or null for RAM only
     * @param limits finite shared budget
     * @param cancelled cooperative cancellation predicate checked by workers
     * @throws IOException if cancellation has already been requested
     * @throws IllegalArgumentException for an invalid path or a missing disk root when disk use is enabled
     * @throws NullPointerException if limits or the cancellation predicate is null
     */
    public SpillableObjectStore(Path directory, Limits limits, BooleanSupplier cancelled) throws IOException {
        this.limits = Objects.requireNonNull(limits);
        this.cancelled = Objects.requireNonNull(cancelled);
        this.directory = directory;
        if (limits.diskBytes > 0 && (directory == null || !directory.isAbsolute()
                || !directory.equals(directory.normalize())
                || directory.getFileSystem() != FileSystems.getDefault())) {
            throw new IllegalArgumentException("Expected a trusted local directory");
        }
        check();
        memory = peakMemory = OVERHEAD + 4 * limits.blockBytes + limits.recordBytes;
        packed = new byte[limits.blockBytes + limits.blockBytes / 8 + 128];
        direct = new Cursor(limits.blockBytes);
    }

    /**
     * Returns the configured limits without touching any object.
     *
     * @return immutable limits
     */
    public Limits limits() {
        return limits;
    }

    /**
     * Samples the current and cumulative accounting totals.
     *
     * @return immutable budget and work counters
     */
    public synchronized Stats stats() {
        return new Stats(memory, disk, peakMemory, peakDisk, blocks, compressed, raw, reads, handles.size(), streams);
    }

    private void check() throws IOException {
        if (closed) {
            throw new IllegalStateException("Store closed");
        }
        if (cancelled.getAsBoolean()) {
            throw new IOException("Storage cancelled");
        }
    }

    // The registries own only bounded cleanup metadata. In particular, a
    // caller's codec may capture its handle and must stay outside the registries.
    private abstract class Lease extends WeakReference<Object> {
        Lease(Object owner) {
            super(owner, abandoned);
        }

        abstract void retire() throws IOException;
    }

    private void admit() throws IOException {
        check();
        if (!retries.isEmpty()) {
            for (Storage pending : new ArrayList<>(retries)) {
                pending.retire();
            }
        }
        // Only registered leases can enter this queue. The store monitor also
        // serializes explicit close, so a late notification is harmless.
        Lease lease;
        while ((lease = (Lease) abandoned.poll()) != null) {
            lease.retire();
        }
    }

    private void space(int bytes, Storage protectedObject) throws IOException {
        while (bytes > limits.memoryBytes - memory) {
            Storage candidate = null;
            for (Storage object : handles) {
                if (object != protectedObject && !object.spilled && object.state != State.FAILED
                        && !object.resident.isEmpty()) {
                    candidate = object;
                    break;
                }
            }
            if (candidate == null) {
                throw new QuotaExceeded("RAM quota");
            }
            candidate.spill();
        }
        memory += bytes;
        peakMemory = Math.max(peakMemory, memory);
    }

    private void stream() throws QuotaExceeded {
        if (streams == limits.streams) {
            throw new QuotaExceeded("Open stream quota");
        }
    }

    /**
     * Reserves temporary caller workspace under the same RAM budget. Closing
     * releases the charge. The caller owns and bounds any associated allocation.
     *
     * @param bytes positive workspace charge
     * @return scoped reservation
     * @throws IOException for cancellation, exhaustion or a failed migration
     * @throws IllegalArgumentException for a nonpositive charge
     * @throws IllegalStateException if the store is closed
     */
    public synchronized Reservation reserve(int bytes) throws IOException {
        admit();
        if (bytes < 1) {
            throw new IllegalArgumentException("Positive reservation required");
        }
        if (bytes > limits.memoryBytes - BLOCK) {
            throw new QuotaExceeded("Reservation exceeds memory limit");
        }
        space(bytes + BLOCK, null);
        Reservation reservation = new Reservation(bytes + BLOCK);
        reservations.add(reservation.owner);
        return reservation;
    }

    final class Charge extends Lease {
        private final int bytes;

        private Charge(Reservation reservation, int bytes) {
            super(reservation);
            this.bytes = bytes;
        }

        @Override
        void retire() {
            if (reservations.remove(this)) {
                clear();
                memory -= bytes;
            }
        }
    }

    /**
     * Owns one temporary memory charge until explicitly released.
     */
    public final class Reservation implements AutoCloseable {
        final Charge owner;

        private Reservation(int bytes) {
            owner = new Charge(this, bytes);
        }

        /**
         * Releases the caller's charge at most once.
         */
        @Override
        public void close() {
            synchronized (SpillableObjectStore.this) {
                owner.retire();
            }
        }
    }

    /**
     * Creates an opaque object and opens its writer. An object starts on disk
     * if the resident object allowance is already occupied.
     *
     * @param codec bounded record codec
     * @param <T> logical record type
     * @return independent object identity and writer
     * @throws IOException if admission, cancellation or temporary storage fails
     * @throws IllegalStateException if the store is closed
     * @throws NullPointerException for a null codec
     */
    public synchronized <T> Handle<T> create(Codec<T> codec) throws IOException {
        admit();
        Objects.requireNonNull(codec);
        stream();
        if (handles.size() == limits.objects) {
            throw new QuotaExceeded("Object quota");
        }
        long id = Math.incrementExact(next);
        space(OBJECT, null);
        Handle<T> handle = new Handle<>(id, codec);
        Storage object = handle.owner;
        try {
            if (resident == limits.residentObjects) {
                object.spill();
            } else {
                resident++;
            }
        } catch (IOException failure) {
            if (object.data == null && object.index == null) {
                memory -= OBJECT;
            } else {
                // A failed rollback still owns files and must remain charged.
                object.state = State.DELETING;
                object.resident = null;
                object.clear();
                handles.add(object);
                retries.add(object);
            }
            throw failure;
        }
        next = id;
        streams++;
        handles.add(object);
        return handle;
    }

    private record Block(long first, long offset, int count, int length, int compressed, byte[] payload) {}

    private static final class Cursor {
        private final byte[] bytes;
        private Object object;
        private long first;
        private int count;
        private int length;
        private int offset;
        private long next;

        Cursor(int size) {
            bytes = new byte[size];
        }

        boolean contains(Object owner, long ordinal) {
            return object == owner && ordinal >= first && ordinal - first < count;
        }

        void reset() {
            object = null;
            count = 0;
        }
    }

    private static final class Sink extends OutputStream {
        private final byte[] buffer;
        private int length;

        Sink(byte[] buffer) {
            this.buffer = buffer;
        }

        @Override
        public void write(int value) throws IOException {
            if (length == buffer.length) {
                throw new IOException("Compressed block exceeds workspace");
            }
            buffer[length++] = (byte) value;
        }

        @Override
        public void write(byte[] value, int offset, int count) throws IOException {
            if (count > buffer.length - length) {
                throw new IOException("Compressed block exceeds workspace");
            }
            System.arraycopy(value, offset, buffer, length, count);
            length += count;
        }
    }

    private int compress(byte[] bytes, int length) throws IOException {
        Sink sink = new Sink(packed);
        try (GZIPOutputStream gzip = new GZIPOutputStream(sink)) {
            gzip.write(bytes, 0, length);
        }
        blocks = Math.incrementExact(blocks);
        compressed = Math.addExact(compressed, sink.length);
        raw = Math.addExact(raw, length);
        return sink.length;
    }

    private void inflate(Cursor cursor, Block block, Object owner) throws IOException {
        cursor.reset();
        byte[] input = block.payload == null ? packed : block.payload;
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(input, 0, block.compressed))) {
            if (gzip.readNBytes(cursor.bytes, 0, block.length) != block.length || gzip.read() != -1) {
                throw new IOException("Invalid compressed block");
            }
        }
        reads = Math.incrementExact(reads);
        cursor.object = owner;
        cursor.first = block.first;
        cursor.count = block.count;
        cursor.length = block.length;
        cursor.next = block.first;
        cursor.offset = 0;
    }

    // No equivalent atomic owner-only policy is implemented for other views.
    static void requirePrivateDirectory(Path root) throws IOException {
        if (!Files.getFileStore(root).supportsFileAttributeView(PosixFileAttributeView.class)) {
            throw new IOException("Owner-only temporary storage unavailable");
        }
    }

    private static void verifyPrivate(Path path, boolean directory) throws IOException {
        PosixFileAttributes attributes = Files.readAttributes(path, PosixFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        if (!(directory ? attributes.isDirectory() : attributes.isRegularFile())
                || !attributes.permissions().equals(directory ? DIRECTORY_MODE : FILE_MODE)) {
            throw new IOException("Unsafe temporary storage permissions");
        }
    }

    private Path temporary() throws IOException {
        if (limits.diskBytes == 0) {
            throw new QuotaExceeded("RAM-only policy");
        }
        try {
            if (temporary == null) {
                Path component = directory.getRoot();
                for (Path name : directory) {
                    component = component.resolve(name);
                    if (!Files.isDirectory(component, LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Temporary directory unavailable");
                    }
                }
                requirePrivateDirectory(directory);
                temporary = Files.createTempDirectory(directory, "savrita-",
                        PosixFilePermissions.asFileAttribute(DIRECTORY_MODE));
            }
            verifyPrivate(temporary, true);
            return temporary;
        } catch (UnsupportedOperationException | SecurityException failure) {
            throw new IOException("Owner-only temporary storage unavailable", failure);
        }
    }

    private static void write(FileChannel file, ByteBuffer bytes, long offset) throws IOException {
        while (bytes.hasRemaining()) {
            int amount = file.write(bytes, offset);
            if (amount <= 0) {
                throw new IOException("Temporary write stalled");
            }
            offset = Math.addExact(offset, amount);
        }
    }

    private static void read(FileChannel file, ByteBuffer bytes, long offset) throws IOException {
        while (bytes.hasRemaining()) {
            int amount = file.read(bytes, offset);
            if (amount <= 0) {
                throw new IOException("Truncated temporary storage");
            }
            offset = Math.addExact(offset, amount);
        }
    }

    /**
     * Opaque object identity with a single append stream. The writer may
     * coexist with bounded prefix snapshots, including during migration.
     *
     * @param <T> logical record type
     */
    public final class Handle<T> implements AutoCloseable {
        final Storage owner;
        private final Codec<T> codec;

        private Handle(long id, Codec<T> codec) {
            owner = new Storage(this, id);
            this.codec = codec;
        }

        /**
         * Returns the current lifecycle without reading the data.
         *
         * @return object state
         */
        public State state() {
            synchronized (SpillableObjectStore.this) {
                return owner.state;
            }
        }

        /**
         * Reports the number of admitted records including the active tail.
         *
         * @return current record count
         */
        public long size() {
            synchronized (SpillableObjectStore.this) {
                return owner.size;
            }
        }

        /**
         * Reports whether this object has migrated to disk. A migrated
         * object never moves back to resident storage.
         *
         * @return true for a disk-backed object
         */
        public boolean spilled() {
            synchronized (SpillableObjectStore.this) {
                return owner.spilled;
            }
        }

        private void writing() throws IOException {
            owner.writing();
        }

        /**
         * Appends one independently framed record. A rejected record does
         * not increment the count. The caller retains its original value.
         *
         * @param value value to encode
         * @return zero-based ordinal assigned to this value
         * @throws IOException for codec, quota, cancellation or storage failure
         * @throws IllegalStateException if the writer is no longer available
         */
        public long add(T value) throws IOException {
            synchronized (SpillableObjectStore.this) {
                try {
                    admit();
                    return owner.add(codec, value);
                } finally {
                    Reference.reachabilityFence(this);
                }
            }
        }

        /**
         * Ends appends after sealing the final partial block. A second seal
         * has no effect. Existing snapshots remain valid.
         *
         * @throws IOException for cancellation or failure to store the final block
         * @throws IllegalStateException if the store is closed or the object is unavailable
         */
        public void seal() throws IOException {
            synchronized (SpillableObjectStore.this) {
                try {
                    admit();
                    owner.seal();
                } finally {
                    Reference.reachabilityFence(this);
                }
            }
        }

        /**
         * Reads one logical ordinal, including a record in the current tail.
         * The operation inflates at most one block on a cache miss.
         *
         * @param ordinal zero-based position
         * @return decoded value
         * @throws IOException for cancellation, storage or codec failure
         * @throws IndexOutOfBoundsException for an invalid position
         * @throws IllegalStateException if the store is closed or the object is unavailable
         */
        public T get(long ordinal) throws IOException {
            synchronized (SpillableObjectStore.this) {
                try {
                    owner.usable();
                    return owner.value(codec, ordinal, owner.size, direct);
                } finally {
                    Reference.reachabilityFence(this);
                }
            }
        }

        /**
         * Opens an immutable prefix snapshot. A resident tail is sealed.
         * A disk-backed tail is copied once, so a reader can still inspect
         * the prefix when another block cannot be admitted to disk.
         *
         * @return bounded reader owning one raw block cache
         * @throws IOException if admission or sealing fails
         * @throws IllegalStateException if the store is closed or the object is unavailable
         */
        public Reader<T> open() throws IOException {
            synchronized (SpillableObjectStore.this) {
                try {
                    admit();
                    owner.usable();
                    stream();
                    if (owner.count != 0 && !owner.spilled) {
                        owner.flushBlock();
                    }
                    space(READER + limits.blockBytes + owner.length, null);
                    Reader<T> snapshot = new Reader<>(owner, codec);
                    readers.add(snapshot.owner);
                    owner.owners++;
                    streams++;
                    return snapshot;
                } finally {
                    Reference.reachabilityFence(this);
                }
            }
        }

        /**
         * Deletes this object. Existing snapshots retain the immutable
         * prefix and its disk ownership until the last reader closes.
         *
         * @throws IOException if temporary files cannot be removed
         */
        @Override
        public void close() throws IOException {
            synchronized (SpillableObjectStore.this) {
                owner.retire();
            }
        }
    }

    // Only storage and accounting metadata survive an abandoned handle.
    final class Storage extends Lease {
        private final long id;
        private ArrayList<Block> resident = new ArrayList<>();
        private byte[] tail;
        private long size;
        private long logical;
        private long blockCount;
        private long written;
        private long diskBlocks;
        private long chargedDisk;
        private long reservedTail;
        private int length;
        private int count;
        private int owners;
        private boolean spilled;
        private Path data;
        private Path index;
        private State state = State.APPENDING;

        private Storage(Handle<?> handle, long id) {
            super(handle);
            this.id = id;
        }

        private void usable() throws IOException {
            check();
            if (state != State.APPENDING && state != State.SEALED) {
                throw new IllegalStateException("Object unavailable");
            }
        }

        private void writing() throws IOException {
            usable();
            if (state != State.APPENDING) {
                throw new IllegalStateException("Object sealed");
            }
        }

        private <T> long add(Codec<T> codec, T value) throws IOException {
            writing();
            byte[] bytes = Objects.requireNonNull(codec.encode(Objects.requireNonNull(value)));
            if (bytes.length > limits.recordBytes) {
                throw new QuotaExceeded("Record size");
            }
            int frame = bytes.length + Integer.BYTES;
            long total = Math.addExact(logical, frame);
            long nextSize = Math.incrementExact(size);
            if (!spilled && (nextSize > limits.residentRecords || total > limits.objectBytes)) {
                spill();
            }
            if (frame > limits.blockBytes - length) {
                flushBlock();
            }
            if (spilled) {
                reserveTail(length + frame);
            }
            if (tail == null) {
                try {
                    space(limits.blockBytes, null);
                    tail = new byte[limits.blockBytes];
                } catch (IOException failure) {
                    reserveTail(0);
                    throw failure;
                }
            }
            ByteBuffer.wrap(tail, length, frame).putInt(bytes.length).put(bytes);
            length += frame;
            count++;
            logical = total;
            size = nextSize;
            return size - 1;
        }

        private void flushBlock() throws IOException {
            if (count == 0) {
                return;
            }
            int encoded = compress(tail, length);
            Block block = new Block(size - count, written, count, length, encoded, null);
            if (!spilled && encoded + BLOCK > limits.memoryBytes - memory) {
                spill();
            }
            if (spilled) {
                reserveTail(0);
                appendBlock(block, packed);
            } else {
                space(encoded + BLOCK, this);
                resident.add(new Block(block.first, 0, count, length, encoded,
                        Arrays.copyOf(packed, encoded)));
            }
            blockCount = Math.incrementExact(blockCount);
            memory -= limits.blockBytes;
            tail = null;
            length = 0;
            count = 0;
        }

        private void spill() throws IOException {
            if (spilled) {
                return;
            }
            if (data != null || index != null) {
                removeFiles();
            }
            Path root = temporary();
            long required = 0;
            for (Block block : resident) {
                required = Math.addExact(required, block.compressed + INDEX);
            }
            diskSpace(Math.addExact(required, bound(length)));
            try {
                createFiles(root);
                for (Block block : resident) {
                    check();
                    appendBlock(block, block.payload);
                }
            } catch (IOException failure) {
                // A failed migration leaves the original resident prefix intact.
                try {
                    removeFiles();
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
            for (Block block : resident) {
                memory -= BLOCK + block.compressed;
            }
            resident = null;
            spilled = true;
            reserveTail(length);
            if (handles.contains(this)) {
                SpillableObjectStore.this.resident--;
            }
        }

        private void createFiles(Path root) throws IOException {
            try {
                data = Files.createTempFile(root, id + "-", ".gz", PosixFilePermissions.asFileAttribute(FILE_MODE));
                verifyPrivate(data, false);
                index = Files.createTempFile(root, id + "-", ".index", PosixFilePermissions.asFileAttribute(FILE_MODE));
                verifyPrivate(index, false);
            } catch (UnsupportedOperationException | SecurityException failure) {
                throw new IOException("Owner-only temporary storage unavailable", failure);
            }
        }

        private long bound(int pending) {
            return pending == 0 ? 0 : pending + pending / 8 + 128L + INDEX;
        }

        private void reserveTail(int pending) throws QuotaExceeded {
            long charged = bound(pending);
            long additional = charged - reservedTail;
            diskSpace(additional);
            reservedDisk += additional;
            reservedTail = charged;
        }

        private void diskSpace(long bytes) throws QuotaExceeded {
            if (bytes > limits.diskBytes - disk - reservedDisk) {
                throw new QuotaExceeded("Temporary disk quota");
            }
        }

        private void appendBlock(Block block, byte[] payload) throws IOException {
            int bytes = INDEX + block.compressed;
            diskSpace(bytes);
            long offset = Math.multiplyExact(diskBlocks, INDEX);
            ByteBuffer metadata = ByteBuffer.allocate(INDEX);
            metadata.putLong(block.first).putLong(written).putInt(block.count)
                    .putInt(block.length).putInt(block.compressed).putInt(0).flip();
            disk += bytes;
            chargedDisk += bytes;
            peakDisk = Math.max(peakDisk, disk);
            try {
                append(data, ByteBuffer.wrap(payload, 0, block.compressed), written);
                append(index, metadata, offset);
            } catch (IOException failure) {
                if (spilled) {
                    fail(failure);
                }
                throw failure;
            }
            written = Math.addExact(written, block.compressed);
            diskBlocks = Math.incrementExact(diskBlocks);
        }

        private void append(Path path, ByteBuffer bytes, long offset) throws IOException {
            try (FileChannel file = FileChannel.open(path, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                write(file, bytes, offset);
            }
        }

        private void fail(IOException failure) {
            if (state == State.APPENDING) {
                streams--;
            }
            state = State.FAILED;
            if (owners != 0) {
                return;
            }
            try {
                removeFiles();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
        }

        private void seal() throws IOException {
            usable();
            if (state == State.APPENDING) {
                flushBlock();
                state = State.SEALED;
                streams--;
            }
        }

        private <T> T value(Codec<T> codec, long ordinal, long limit, Cursor cursor) throws IOException {
            Objects.checkIndex(ordinal, limit);
            if (ordinal >= size - count) {
                return decode(codec, tail, 0, size - count, ordinal, null);
            }
            if (!cursor.contains(this, ordinal)) {
                Block block = locate(ordinal);
                if (block.payload == null) {
                    try (FileChannel file = FileChannel.open(data, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                        read(file, ByteBuffer.wrap(packed, 0, block.compressed), block.offset);
                    }
                }
                inflate(cursor, block, this);
            }
            if (ordinal < cursor.next) {
                cursor.next = cursor.first;
                cursor.offset = 0;
            }
            return decode(codec, cursor.bytes, cursor.offset, cursor.next, ordinal, cursor);
        }

        private <T> T decode(Codec<T> codec, byte[] bytes, int start, long first, long ordinal,
                             Cursor cursor) throws IOException {
            int limit = bytes == tail ? length : bytes.length;
            if (cursor != null) {
                limit = cursor.length;
            }
            ByteBuffer buffer = ByteBuffer.wrap(bytes, start, limit - start);
            for (long position = first; position <= ordinal; position++) {
                if (buffer.remaining() < Integer.BYTES) {
                    throw new IOException("Truncated record");
                }
                int bytesCount = buffer.getInt();
                if (bytesCount < 0 || bytesCount > limits.recordBytes || bytesCount > buffer.remaining()) {
                    throw new IOException("Invalid record size");
                }
                if (position == ordinal) {
                    byte[] copy = new byte[bytesCount];
                    buffer.get(copy);
                    if (cursor != null) {
                        cursor.offset = buffer.position();
                        cursor.next = Math.incrementExact(ordinal);
                    }
                    return Objects.requireNonNull(codec.decode(copy));
                }
                buffer.position(buffer.position() + bytesCount);
            }
            throw new IOException("Missing record");
        }

        private Block locate(long ordinal) throws IOException {
            if (!spilled) {
                return search(ordinal, null);
            }
            try (FileChannel file = FileChannel.open(index, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                return search(ordinal, file);
            }
        }

        private Block search(long ordinal, FileChannel file) throws IOException {
            long low = 0;
            long high = blockCount;
            while (low < high) {
                long middle = low + (high - low) / 2;
                Block block = file == null ? resident.get(Math.toIntExact(middle)) : descriptor(file, middle);
                if (ordinal < block.first) {
                    high = middle;
                } else if (ordinal - block.first >= block.count) {
                    low = middle + 1;
                } else {
                    return block;
                }
            }
            throw new IOException("Missing block");
        }

        private Block descriptor(FileChannel file, long ordinal) throws IOException {
            ByteBuffer bytes = ByteBuffer.allocate(INDEX);
            read(file, bytes, Math.multiplyExact(ordinal, INDEX));
            bytes.flip();
            long first = bytes.getLong();
            long offset = bytes.getLong();
            int records = bytes.getInt();
            int blockLength = bytes.getInt();
            int encoded = bytes.getInt();
            if (first < 0 || offset < 0 || records <= 0 || records > limits.blockBytes / Integer.BYTES
                    || blockLength < records * Integer.BYTES || blockLength > limits.blockBytes
                    || encoded <= 0 || encoded > packed.length || encoded > written - offset) {
                throw new IOException("Invalid block index");
            }
            return new Block(first, offset, records, blockLength, encoded, null);
        }

        private void removeFiles() throws IOException {
            if (data != null || index != null) {
                reserveTail(0);
                if (data != null) {
                    Files.deleteIfExists(data);
                    data = null;
                }
                if (index != null) {
                    Files.deleteIfExists(index);
                    index = null;
                }
                disk -= chargedDisk;
                chargedDisk = 0;
                written = 0;
                diskBlocks = 0;
            }
        }

        private void release() throws IOException {
            state = State.DELETING;
            try {
                removeFiles();
            } catch (IOException failure) {
                retries.add(this);
                throw failure;
            }
            retries.remove(this);
            if (tail != null) {
                memory -= limits.blockBytes;
                tail = null;
            }
            if (resident != null) {
                for (Block block : resident) {
                    memory -= block.compressed + BLOCK;
                }
                resident = null;
                SpillableObjectStore.this.resident--;
            }
            if (direct.object == this) {
                direct.reset();
            }
            handles.remove(this);
            clear();
            memory -= OBJECT;
            state = State.DELETED;
        }

        @Override
        void retire() throws IOException {
            if (state == State.DELETED) {
                return;
            }
            if (state == State.APPENDING) {
                streams--;
            }
            state = State.DELETING;
            if (tail != null) {
                memory -= limits.blockBytes;
                tail = null;
                length = 0;
                count = 0;
                reserveTail(0);
            }
            if (owners == 0) {
                release();
            }
        }
    }

    /**
     * Owns an immutable prefix and a bounded block cache. Reads on different
     * snapshots can interleave with appends and migration.
     *
     * @param <T> logical record type
     */
    public final class Reader<T> implements AutoCloseable {
        final Snapshot owner;
        private final Codec<T> codec;
        private final long size;
        private long nextOrdinal;

        private Reader(Storage object, Codec<T> codec) {
            this.codec = codec;
            size = object.size;
            owner = new Snapshot(this, object);
        }

        /**
         * Reports the fixed length captured when the reader opened.
         *
         * @return prefix record count
         */
        public long size() {
            return size;
        }

        /**
         * Reads an ordinal without advancing sequential iteration.
         *
         * @param ordinal zero-based position within the snapshot
         * @return decoded value
         * @throws IOException for cancellation, decoding or storage failure
         * @throws IndexOutOfBoundsException outside the captured prefix
         * @throws IllegalStateException if this reader is closed
         */
        public T get(long ordinal) throws IOException {
            synchronized (SpillableObjectStore.this) {
                try {
                    check();
                    if (owner.cache == null) {
                        throw new IllegalStateException("Reader unavailable");
                    }
                    Objects.checkIndex(ordinal, size);
                    if (ordinal >= owner.firstTail) {
                        return owner.object.decode(codec, owner.last, 0, owner.firstTail, ordinal, null);
                    }
                    return owner.object.value(codec, ordinal, size, owner.cache);
                } finally {
                    Reference.reachabilityFence(this);
                }
            }
        }

        /**
         * Advances the sequential position after a successful read.
         *
         * @return next decoded value
         * @throws IOException for cancellation, decoding or storage failure
         * @throws IllegalStateException at the end of the snapshot or after closure
         */
        public T next() throws IOException {
            synchronized (SpillableObjectStore.this) {
                if (nextOrdinal == size) {
                    throw new IllegalStateException("End of snapshot");
                }
                T value = get(nextOrdinal);
                nextOrdinal++;
                return value;
            }
        }

        /**
         * Releases this cache and its ownership of the prefix. Closing the
         * last reader completes any deferred object deletion.
         *
         * @throws IOException if a deferred deletion fails
         */
        @Override
        public void close() throws IOException {
            synchronized (SpillableObjectStore.this) {
                owner.retire();
            }
        }
    }

    // A snapshot pins its storage, but cannot keep the reader or its codec alive.
    final class Snapshot extends Lease {
        private final Storage object;
        private final long firstTail;
        private Cursor cache;
        private byte[] last;
        private byte[] streamBytes;

        private Snapshot(Reader<?> reader, Storage object) {
            super(reader);
            this.object = object;
            cache = new Cursor(limits.blockBytes);
            firstTail = object.size - object.count;
            if (object.count != 0) {
                last = Arrays.copyOf(object.tail, object.length);
            }
        }

        @Override
        void retire() throws IOException {
            if (readers.remove(this)) {
                clear();
                cache = null;
                memory -= READER + limits.blockBytes + (last == null ? 0 : last.length);
                last = null;
                streamBytes = null;
                streams--;
                object.owners--;
                if (object.owners == 0 && (object.state == State.DELETING || object.state == State.FAILED)) {
                    object.release();
                }
            }
        }
    }

    private static final Codec<byte[]> BYTES = new Codec<>() {
        @Override
        public byte[] encode(byte[] value) {
            return value;
        }

        @Override
        public byte[] decode(byte[] bytes) {
            return bytes;
        }
    };

    /**
     * Creates a byte stream object with the same shared object and stream
     * budgets. Consecutive writes form a single sequence of bytes.
     *
     * @return temporary object with one output stream
     * @throws IOException if admission or storage fails
     * @throws IllegalStateException if the store is closed
     */
    public Blob createBlob() throws IOException {
        return new Blob(create(BYTES));
    }

    /**
     * Owns a byte-oriented object and its single append stream.
     */
    public final class Blob implements AutoCloseable {
        private final Handle<byte[]> object;
        private long length;
        private final OutputStream output = new OutputStream() {
            @Override
            public void write(int value) throws IOException {
                write(new byte[]{(byte) value}, 0, 1);
            }

            @Override
            public void write(byte[] bytes, int start, int count) throws IOException {
                Objects.checkFromIndexSize(start, count, bytes.length);
                synchronized (SpillableObjectStore.this) {
                    object.writing();
                    while (count > 0) {
                        int n = Math.min(count, limits.recordBytes);
                        long total = Math.addExact(length, n);
                        object.add(Arrays.copyOfRange(bytes, start, start + n));
                        length = total;
                        start += n;
                        count -= n;
                    }
                }
            }

            @Override
            public void close() throws IOException {
                object.seal();
            }
        };

        private Blob(Handle<byte[]> object) {
            this.object = object;
        }

        /**
         * Returns the same writer on every call. Closing the writer seals
         * the object. A failed bulk write may have admitted earlier chunks.
         *
         * @return append stream
         */
        public OutputStream output() {
            return output;
        }

        /**
         * Reports the total accepted byte count.
         *
         * @return logical bytes excluding record framing
         */
        public long size() {
            synchronized (SpillableObjectStore.this) {
                return length;
            }
        }

        /**
         * Returns the current object lifecycle.
         *
         * @return state of the underlying object
         */
        public State state() {
            return object.state();
        }

        /**
         * Opens an immutable snapshot of the accepted byte prefix.
         * Closing the input stream releases its snapshot.
         *
         * @return independent input stream
         * @throws IOException if reader admission fails
         * @throws IllegalStateException if the store is closed or the object is unavailable
         */
        public InputStream open() throws IOException {
            synchronized (SpillableObjectStore.this) {
                Reader<byte[]> snapshot = object.open();
                try {
                    Reservation charge = reserve(limits.recordBytes);
                    return new BlobInput(snapshot, charge);
                } catch (IOException failure) {
                    snapshot.close();
                    throw failure;
                }
            }
        }

        /**
         * Deletes this object, deferring release while input snapshots exist.
         *
         * @throws IOException if the owned files cannot be removed
         */
        @Override
        public void close() throws IOException {
            object.close();
        }
    }

    // A byte input owns a reader and a charge independently of the writer.
    final class BlobInput extends InputStream {
        final Reader<byte[]> snapshot;
        final Reservation charge;
        private int offset;
        private long remaining;

        private BlobInput(Reader<byte[]> snapshot, Reservation charge) {
            this.snapshot = snapshot;
            this.charge = charge;
            remaining = snapshot.size;
        }

        @Override
        public int read() throws IOException {
            synchronized (SpillableObjectStore.this) {
                if (!availableChunk()) {
                    return -1;
                }
                return Byte.toUnsignedInt(snapshot.owner.streamBytes[offset++]);
            }
        }

        private boolean availableChunk() throws IOException {
            check();
            if (snapshot.owner.cache == null) {
                throw new IOException("Stream closed");
            }
            if (snapshot.owner.streamBytes == null || offset == snapshot.owner.streamBytes.length) {
                if (remaining == 0) {
                    return false;
                }
                snapshot.owner.streamBytes = snapshot.next();
                remaining--;
                offset = 0;
            }
            return true;
        }

        @Override
        public int read(byte[] destination, int start, int count) throws IOException {
            Objects.checkFromIndexSize(start, count, destination.length);
            synchronized (SpillableObjectStore.this) {
                int total = 0;
                while (total < count && availableChunk()) {
                    int n = Math.min(count - total, snapshot.owner.streamBytes.length - offset);
                    System.arraycopy(snapshot.owner.streamBytes, offset, destination, start + total, n);
                    total += n;
                    offset += n;
                }
                return total == 0 && count != 0 ? -1 : total;
            }
        }

        @Override
        public void close() throws IOException {
            synchronized (SpillableObjectStore.this) {
                charge.close();
                snapshot.close();
            }
        }
    }

    /**
     * Revokes all readers and writers and removes the private temporary
     * directory. This operation is idempotent and can retry failed cleanup.
     *
     * @throws IOException if an owned path cannot be removed
     */
    @Override
    public synchronized void close() throws IOException {
        closed = true;
        IOException failure = null;
        for (Snapshot reader : new ArrayList<>(readers)) {
            try {
                reader.retire();
            } catch (IOException problem) {
                failure = combine(failure, problem);
            }
        }
        for (Storage object : new ArrayList<>(handles)) {
            try {
                object.retire();
            } catch (IOException problem) {
                failure = combine(failure, problem);
            }
        }
        for (Charge reservation : new ArrayList<>(reservations)) {
            reservation.retire();
        }
        if (temporary != null && handles.isEmpty()) {
            try {
                Files.deleteIfExists(temporary);
                temporary = null;
            } catch (IOException problem) {
                failure = combine(failure, problem);
            }
        }
        if (failure != null) {
            throw failure;
        }
        direct = null;
        packed = null;
        memory = 0;
    }

    private static IOException combine(IOException previous, IOException additional) {
        if (previous == null) {
            return additional;
        }
        previous.addSuppressed(additional);
        return previous;
    }
}
