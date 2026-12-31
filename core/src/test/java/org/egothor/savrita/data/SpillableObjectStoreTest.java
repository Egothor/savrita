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
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import org.egothor.savrita.data.SpillableObjectStore.Blob;
import org.egothor.savrita.data.SpillableObjectStore.Codec;
import org.egothor.savrita.data.SpillableObjectStore.Handle;
import org.egothor.savrita.data.SpillableObjectStore.Limits;
import org.egothor.savrita.data.SpillableObjectStore.QuotaExceeded;
import org.egothor.savrita.data.SpillableObjectStore.Reader;
import org.egothor.savrita.data.SpillableObjectStore.State;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SpillableObjectStoreTest {
    private static final Codec<String> TEXT = new Codec<>() {
        @Override
        public byte[] encode(String text) {
            return text.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public String decode(byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
    };
    private static final Limits LIMITS = new Limits(1 << 20, 128, 2, 8, 64, 60, 1 << 20, 8, 8);

    @TempDir Path temp;

    private SpillableObjectStore create() throws IOException {
        return new SpillableObjectStore(temp, LIMITS, () -> false);
    }

    private Path file(String suffix) throws IOException {
        try (Stream<Path> files = Files.walk(temp)) {
            return files.filter(path -> path.getFileName().toString().endsWith(suffix)).findFirst().orElseThrow();
        }
    }

    private void empty() throws IOException {
        try (Stream<Path> paths = Files.list(temp)) {
            assertEquals(0, paths.count());
        }
    }

    @Test
    void spillCreatesPrivateFilesBeforeWritingAnyBlocks() throws IOException {
        Limits limits = new Limits(1 << 20, 128, 0, 8, 64, 60, 1 << 20, 1, 1);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             Handle<String> object = store.create(TEXT)) {
            assertTrue(object.spilled());
            Path data = file(".gz");
            Path index = file(".index");
            assertEquals(PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(data.getParent()));
            for (Path path : List.of(data, index)) {
                assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(path));
                assertEquals(0, Files.size(path));
            }
            object.add("private");
            object.seal();
            assertEquals("private", object.get(0));
            assertTrue(Files.size(data) > 0);
            assertTrue(Files.size(index) > 0);
        }
        empty();
    }

    @Test
    void unsupportedStorageFailsBeforeWritingAndRamOnlyNeedsNoProvider() throws IOException {
        try (FileSystem zip = FileSystems.newFileSystem(temp.resolve("unsafe.zip"), Map.of("create", "true"))) {
            Path root = zip.getPath("/");
            assertThrows(IOException.class, () -> SpillableObjectStore.requirePrivateDirectory(root));
            assertThrows(IllegalArgumentException.class, () -> new SpillableObjectStore(root, LIMITS, () -> false));
            Limits limits = new Limits(1 << 20, 128, 1, 8, 64, 60, 0, 1, 1);
            try (SpillableObjectStore store = new SpillableObjectStore(root, limits, () -> false);
                 Handle<String> object = store.create(TEXT)) {
                object.add("resident");
                assertThrows(QuotaExceeded.class, () -> object.add("b".repeat(60) + "c"));
                assertEquals("resident", object.get(0));
            }
            try (Stream<Path> paths = Files.list(root)) {
                assertEquals(0, paths.count());
            }
        }
        Path link = Files.createSymbolicLink(temp.resolve("link"), temp);
        Limits limits = new Limits(1 << 20, 128, 0, 8, 64, 60, 1 << 20, 1, 1);
        try (SpillableObjectStore store = new SpillableObjectStore(link, limits, () -> false)) {
            int baseline = store.stats().memoryBytes();
            assertThrows(IOException.class, () -> store.create(TEXT));
            assertEquals(baseline, store.stats().memoryBytes());
            assertEquals(0, store.stats().objects());
            assertEquals(0, store.stats().streams());
        }
    }

    @Test
    void abandonedResidentWriterAndWorkspaceRestoreAdmission() throws IOException {
        Limits limits = new Limits(1 << 20, 256, 1, 8, 64, 60, 0, 1, 1);
        try (SpillableObjectStore store = new SpillableObjectStore(null, limits, () -> false)) {
            int baseline = store.stats().memoryBytes();
            Handle<String> object = store.create(TEXT);
            object.add("a".repeat(60));
            object.add("tail");
            assertEquals("a".repeat(60), object.get(0));
            SpillableObjectStore.Reservation workspace = store.reserve(512);
            assertThrows(QuotaExceeded.class, () -> store.create(TEXT));
            assertTrue(object.owner.refersTo(object));
            assertTrue(object.owner.enqueue());
            assertTrue(workspace.owner.enqueue());
            try (Handle<String> replacement = store.create(TEXT)) {
                assertEquals(baseline + 512, store.stats().memoryBytes());
                assertEquals(1, store.stats().streams());
                assertEquals(1, store.stats().objects());
                assertEquals(State.DELETED, object.state());
                assertThrows(IllegalStateException.class, () -> object.get(0));
                object.close();
                workspace.close();
                replacement.add("new");
            }
            assertEquals(baseline, store.stats().memoryBytes());
            assertEquals(0, store.stats().streams());
            assertEquals(0, store.stats().objects());
        }
        empty();
    }

    @Test
    void orphanedDiskWriterDefersRemovalForReaderAndReturnsDiskQuota() throws Exception {
        Limits limits = new Limits(1 << 20, 0, 0, 0, 64, 60, 200, 2, 2);
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            int baseline = store.stats().memoryBytes();
            Handle<String> writer = store.create(TEXT);
            writer.add("protected");
            writer.seal();
            Path data = file(".gz");
            Path index = file(".index");
            long disk = store.stats().diskBytes();
            try (Reader<String> reader = writer.open(); Handle<String> next = store.create(TEXT)) {
                Future<String> active = workers.submit(() -> {
                    ready.countDown();
                    assertTrue(resume.await(5, TimeUnit.SECONDS));
                    return reader.get(0);
                });
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                assertTrue(writer.owner.enqueue());
                assertThrows(QuotaExceeded.class, () -> next.add("b".repeat(30)));
                assertEquals(State.DELETING, writer.state());
                assertEquals(disk, store.stats().diskBytes());
                assertTrue(Files.exists(data));
                assertTrue(Files.exists(index));
                resume.countDown();
                assertEquals("protected", active.get(5, TimeUnit.SECONDS));
                reader.close();
                assertEquals(State.DELETED, writer.state());
                assertFalse(Files.exists(data));
                assertFalse(Files.exists(index));
                assertEquals(0, store.stats().diskBytes());
                next.add("b".repeat(30));
                next.seal();
                assertEquals("b".repeat(30), next.get(0));
            }
            assertEquals(baseline, store.stats().memoryBytes());
        }
        empty();
    }

    @Test
    void activeWorkerWriterKeepsItsLeaseDuringOrphanAdmission() throws Exception {
        Limits limits = new Limits(1 << 20, 128, 1, 8, 64, 60, 1 << 20, 2, 2);
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
             Handle<String> writer = store.create(TEXT)) {
            writer.add("before");
            Handle<String> orphan = store.create(TEXT);
            orphan.add("abandoned");
            orphan.seal();
            Path data = file(".gz");
            Future<String> active = workers.submit(() -> {
                ready.countDown();
                assertTrue(resume.await(5, TimeUnit.SECONDS));
                writer.add("after");
                writer.seal();
                return writer.get(1);
            });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            assertTrue(orphan.owner.enqueue());
            try (Handle<String> next = store.create(TEXT)) {
                assertEquals(State.DELETED, orphan.state());
                assertFalse(Files.exists(data));
                assertEquals(State.APPENDING, writer.state());
                assertEquals(2, store.stats().streams());
                assertEquals(0, next.size());
                resume.countDown();
                assertEquals("after", active.get(5, TimeUnit.SECONDS));
                assertEquals("before", writer.get(0));
                assertEquals(1, store.stats().streams());
            }
        } finally {
            resume.countDown();
        }
        empty();
    }

    @Test
    void abandonedByteInputReleasesReaderAndWorkspaceTogether() throws IOException {
        try (SpillableObjectStore store = create(); Blob blob = store.createBlob()) {
            blob.output().write(7);
            blob.output().close();
            int baseline = store.stats().memoryBytes();
            try (SpillableObjectStore.BlobInput input = (SpillableObjectStore.BlobInput) blob.open()) {
                assertEquals(7, input.read());
                assertTrue(input.snapshot.owner.enqueue());
                assertTrue(input.charge.owner.enqueue());
                try (Handle<String> next = store.create(TEXT)) {
                    assertEquals(baseline + 512, store.stats().memoryBytes());
                    assertEquals(1, store.stats().streams());
                    assertThrows(IOException.class, input::read);
                    assertEquals(0, next.size());
                }
            }
            assertEquals(baseline, store.stats().memoryBytes());
        }
        empty();
    }

    @Test
    void abandonedSnapshotReleasesReaderCacheAndPendingDiskTail() throws IOException {
        Limits limits = new Limits(1 << 20, 0, 0, 0, 64, 60, 200, 1, 2);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false)) {
            int baseline = store.stats().memoryBytes();
            Handle<String> writer = store.create(TEXT);
            writer.add("pending");
            Reader<String> reader = writer.open();
            assertEquals("pending", reader.get(0));
            assertTrue(writer.owner.enqueue());
            assertTrue(reader.owner.enqueue());
            try (Handle<String> next = store.create(TEXT)) {
                assertEquals(baseline + 512, store.stats().memoryBytes());
                assertEquals(1, store.stats().streams());
                assertEquals(1, store.stats().objects());
                assertThrows(IllegalStateException.class, () -> reader.get(0));
                next.add("pending");
                next.seal();
                assertEquals("pending", next.get(0));
                reader.close();
                writer.close();
            }
            assertEquals(baseline, store.stats().memoryBytes());
            assertEquals(0, store.stats().diskBytes());
        }
        empty();
    }

    @Test
    void explicitCloseAndQueuedRetirementRaceOnlyReleaseOnce() throws Exception {
        Limits limits = new Limits(1 << 20, 0, 0, 0, 64, 60, 200, 2, 2);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor()) {
            int baseline = store.stats().memoryBytes();
            Handle<String> writer = store.create(TEXT);
            writer.add("old");
            writer.seal();
            Path data = file(".gz");
            Path index = file(".index");
            assertTrue(writer.owner.enqueue());
            CountDownLatch start = new CountDownLatch(1);
            Future<?> explicit = workers.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                writer.close();
                return null;
            });
            Future<?> automatic = workers.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try (Handle<String> other = store.create(TEXT)) {
                    other.add("fresh");
                    assertEquals("fresh", other.get(0));
                }
                return null;
            });
            start.countDown();
            explicit.get(5, TimeUnit.SECONDS);
            automatic.get(5, TimeUnit.SECONDS);
            assertEquals(State.DELETED, writer.state());
            assertEquals(baseline, store.stats().memoryBytes());
            assertEquals(0, store.stats().objects());
            assertEquals(0, store.stats().streams());
            assertEquals(0, store.stats().diskBytes());
            assertFalse(Files.exists(data));
            assertFalse(Files.exists(index));
        }
        empty();
    }

    @Test
    void failedOrphanRemovalStaysChargedUntilRetried() throws IOException {
        Limits limits = new Limits(1 << 20, 0, 0, 0, 64, 60, 200, 1, 1);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false)) {
            Handle<String> writer = store.create(TEXT);
            writer.add("logged");
            writer.seal();
            Path index = file(".index");
            Files.delete(index);
            Path sentinel = Files.createFile(Files.createDirectory(index).resolve("unrelated"));
            long disk = store.stats().diskBytes();
            assertTrue(writer.owner.enqueue());
            assertThrows(IOException.class, () -> store.create(TEXT));
            assertEquals(State.DELETING, writer.state());
            assertEquals(1, store.stats().objects());
            assertEquals(disk, store.stats().diskBytes());
            assertTrue(Files.exists(sentinel));
            Files.delete(sentinel);
            Files.delete(index);
            try (Handle<String> next = store.create(TEXT)) {
                assertEquals(State.DELETED, writer.state());
                assertEquals(0, store.stats().diskBytes());
                assertEquals(0, next.size());
            }
        }
        empty();
    }

    @Test
    void ramOnlyObjectRetainsThePrefixUntilItsLastReaderCloses() throws IOException {
        Limits limits = new Limits(1 << 20, 128, 1, 2, 64, 60, 0, 4, 4);
        try (SpillableObjectStore store = new SpillableObjectStore(null, limits, () -> false);
             Handle<String> object = store.create(TEXT)) {
            assertEquals(State.APPENDING, object.state());
            assertEquals(0, object.add("tab\t\n界"));
            assertEquals(1, object.add(""));
            assertThrows(QuotaExceeded.class, () -> object.add("third"));
            assertEquals(2, object.size());
            assertFalse(object.spilled());
            assertEquals(0, store.stats().diskBytes());
            assertThrows(QuotaExceeded.class, () -> store.create(TEXT));
            object.seal();
            object.seal();
            assertEquals(State.SEALED, object.state());
            assertThrows(IllegalStateException.class, () -> object.add("late"));
            try (Reader<String> reader = object.open()) {
                object.close();
                assertEquals(State.DELETING, object.state());
                assertEquals("tab\t\n界", reader.next());
                assertEquals("", reader.next());
                assertThrows(IllegalStateException.class, reader::next);
                assertThrows(IllegalStateException.class, () -> object.get(0));
            }
            assertEquals(State.DELETED, object.state());
            assertEquals(0, store.stats().objects());
            assertEquals(0, store.stats().streams());
            assertTrue(store.stats().peakMemoryBytes() <= limits.memoryBytes());
            empty();
        }
    }

    @Test
    void migrationCopiesCompressedBlocksWithoutInflationOrRecompression() throws IOException {
        try (SpillableObjectStore store = create(); Handle<String> object = store.create(TEXT)) {
            object.add("a".repeat(60));
            object.add("b".repeat(60));
            try (Reader<String> prefix = object.open()) {
                SpillableObjectStore.Stats before = store.stats();
                assertEquals(2, before.blocks());
                assertEquals(0, before.reads());
                assertFalse(object.spilled());
                object.add("c");
                assertTrue(object.spilled());
                assertEquals(before.blocks(), store.stats().blocks());
                assertEquals(before.compressedBytes(), store.stats().compressedBytes());
                assertEquals(before.reads(), store.stats().reads());
                assertEquals(before.compressedBytes() + 64, store.stats().diskBytes());
                assertEquals(2, prefix.size());
                assertThrows(IndexOutOfBoundsException.class, () -> prefix.get(2));
                assertEquals("b".repeat(60), prefix.get(1));
                assertEquals("a".repeat(60), prefix.get(0));
                assertEquals("c", object.get(2));
                object.seal();
                assertEquals(3, store.stats().blocks());
                assertEquals(3 * 32, Files.size(file(".index")));
                assertEquals(store.stats().compressedBytes(), Files.size(file(".gz")));
                try (GZIPInputStream stream = new GZIPInputStream(Files.newInputStream(file(".gz")))) {
                    assertEquals(133, stream.readAllBytes().length);
                }
                object.close();
                assertEquals(State.DELETING, object.state());
                assertEquals("b".repeat(60), prefix.get(1));
                assertTrue(Files.exists(file(".gz")));
            }
            assertEquals(0, store.stats().diskBytes());
            assertEquals(State.DELETED, object.state());
        }
        empty();
    }

    @Test
    void aggregateReservationSpillsAnExistingObjectAndPreservesAccounting() throws IOException {
        try (SpillableObjectStore store = create(); Handle<String> object = store.create(TEXT)) {
            object.add("resident");
            object.seal();
            int charge = store.stats().memoryBytes();
            assertFalse(object.spilled());
            try (SpillableObjectStore.Reservation _ = store.reserve(LIMITS.memoryBytes() - charge)) {
                assertTrue(object.spilled());
                assertEquals(1, store.stats().blocks());
                assertEquals(0, store.stats().reads());
                assertTrue(store.stats().memoryBytes() <= LIMITS.memoryBytes());
                assertEquals("resident", object.get(0));
                assertThrows(QuotaExceeded.class, () -> store.reserve(1024));
            }
            assertTrue(store.stats().memoryBytes() < charge);
            assertTrue(store.stats().peakMemoryBytes() <= LIMITS.memoryBytes());
        }
        empty();
    }

    @Test
    void objectAndStreamBudgetsApplyAcrossAllHandles() throws IOException {
        Limits limits = new Limits(1 << 20, 1024, 1, 128, 64, 60, 1 << 20, 2, 2);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             Handle<String> first = store.create(TEXT); Handle<String> second = store.create(TEXT)) {
            assertFalse(first.spilled());
            assertTrue(second.spilled());
            first.add("first");
            second.add("second");
            assertThrows(QuotaExceeded.class, first::open);
            second.seal();
            assertThrows(QuotaExceeded.class, () -> store.create(TEXT));
            try (Reader<String> reader = second.open()) {
                assertEquals("second", reader.get(0));
                assertEquals(2, store.stats().streams());
            }
            first.seal();
            assertEquals(0, store.stats().streams());
            assertEquals("first", first.get(0));
            assertEquals("second", second.get(0));
        }
        empty();
    }

    @Test
    void boundedDirectAccessInflatesOnlyRequestedBlocks() throws IOException {
        try (SpillableObjectStore store = create(); Handle<String> object = store.create(TEXT)) {
            for (int i = 0; i < 2048; i++) {
                assertEquals(i, object.add("row-" + i));
            }
            object.seal();
            assertTrue(object.spilled());
            assertEquals(0, store.stats().reads());
            try (Reader<String> reader = object.open()) {
                assertEquals("row-2047", reader.get(2047));
                assertEquals(1, store.stats().reads());
                assertEquals("row-2046", reader.get(2046));
                assertEquals(1, store.stats().reads());
                assertEquals("row-0", reader.next());
                assertEquals("row-1", reader.next());
                assertEquals(2, store.stats().reads());
                assertThrows(IndexOutOfBoundsException.class, () -> reader.get(Long.MAX_VALUE));
                assertEquals("row-1024", reader.get(1024));
                assertEquals(3, store.stats().reads());
            }
            assertTrue(store.stats().peakMemoryBytes() <= LIMITS.memoryBytes());
            assertTrue(store.stats().peakDiskBytes() <= LIMITS.diskBytes());
        }
        empty();
    }

    @Test
    void cancellationAndUnwritableDirectoryDoNotPublishANewRecord() throws IOException {
        AtomicBoolean cancelled = new AtomicBoolean();
        try (SpillableObjectStore store = new SpillableObjectStore(temp, LIMITS, cancelled::get);
             Handle<String> object = store.create(TEXT)) {
            object.add("a".repeat(60));
            object.add("b".repeat(60));
            object.add("c");
            cancelled.set(true);
            assertThrows(IOException.class, () -> object.add("d"));
            assertThrows(IOException.class, object::open);
            assertEquals(3, object.size());
        }
        empty();
        Path file = Files.createFile(temp.resolve("not-a-directory"));
        try (SpillableObjectStore store = new SpillableObjectStore(file, LIMITS, () -> false);
             Handle<String> object = store.create(TEXT)) {
            object.add("a".repeat(60));
            object.add("b".repeat(60));
            assertThrows(IOException.class, () -> object.add("c"));
            assertEquals(2, object.size());
            assertFalse(object.spilled());
            assertEquals("a".repeat(60), object.get(0));
            assertEquals("b".repeat(60), object.get(1));
        }
        assertTrue(Files.isRegularFile(file));
    }

    @Test
    void diskAndRecordQuotaKeepPreviouslyAdmittedRecordsReadable() throws IOException {
        Limits limits = new Limits(1 << 20, 0, 1, 0, 64, 60, 200, 8, 8);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             Handle<String> object = store.create(TEXT)) {
            object.add("first");
            assertThrows(QuotaExceeded.class, () -> object.add("x".repeat(60)));
            assertThrows(QuotaExceeded.class, () -> object.add("x".repeat(61)));
            assertEquals(1, object.size());
            try (Reader<String> snapshot = object.open()) {
                assertEquals("first", snapshot.next());
            }
            object.seal();
            assertEquals("first", object.get(0));
            assertTrue(store.stats().peakDiskBytes() <= 200);
        }
        empty();
    }

    @Test
    void diskFailureRetainsReaderOwnedPrefixAndCleansOnlyOwnedFiles() throws IOException {
        try (SpillableObjectStore store = create(); Handle<String> object = store.create(TEXT)) {
            object.add("a".repeat(60));
            object.add("b".repeat(60));
            object.add("c".repeat(60));
            try (Reader<String> reader = object.open()) {
                Path data = file(".gz");
                Path extra = Files.createFile(temp.resolve("keep"));
                Files.delete(data);
                Files.createDirectory(data);
                assertThrows(IOException.class, object::seal);
                assertEquals(State.FAILED, object.state());
                assertEquals("c".repeat(60), reader.get(2));
                assertTrue(Files.exists(extra));
            }
            assertEquals(State.DELETED, object.state());
            assertTrue(Files.exists(temp.resolve("keep")));
        }
    }

    @Test
    void streamRoundTripAndSnapshotsKeepIndependentBytePrefixes() throws IOException {
        try (SpillableObjectStore store = create(); Blob blob = store.createBlob(); OutputStream stream = blob.output()) {
            byte[] bytes = new byte[200];
            new Random(19).nextBytes(bytes);
            stream.write(bytes, 0, 180);
            try (InputStream first = blob.open()) {
                stream.write(bytes, 180, 20);
                stream.write(255);
                stream.close();
                assertEquals(State.SEALED, blob.state());
                assertEquals(201, blob.size());
                assertArrayEquals(Arrays.copyOf(bytes, 180), first.readAllBytes());
                try (InputStream second = blob.open()) {
                    assertArrayEquals(bytes, second.readNBytes(200));
                    assertEquals(255, second.read());
                    assertEquals(-1, second.read());
                }
            }
        }
        empty();
    }

    @Test
    void concurrentReaderRetainsTheOriginalPrefixThroughDiskMigration() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        try (SpillableObjectStore store = create(); Handle<String> object = store.create(TEXT)) {
            object.add("a".repeat(60));
            object.add("b".repeat(60));
            try (Reader<String> reader = object.open()) {
                Thread worker = Thread.ofVirtual().start(() -> {
                    try {
                        assertEquals("a".repeat(60), reader.next());
                        ready.countDown();
                        assertTrue(release.await(5, TimeUnit.SECONDS));
                        assertEquals("b".repeat(60), reader.next());
                        assertEquals(2, reader.size());
                    } catch (Throwable problem) {
                        failure.set(problem);
                    }
                });
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                object.add("later");
                object.seal();
                object.close();
                assertEquals(State.DELETING, object.state());
                release.countDown();
                worker.join();
                assertNull(failure.get());
            }
            assertEquals(State.DELETED, object.state());
        } finally {
            release.countDown();
        }
        empty();
    }

    @Test
    void recordThresholdAndSharedPendingDiskChargesPreventOvercommit() throws IOException {
        Limits limits = new Limits(1 << 20, 512, 2, 1, 64, 60, 300, 4, 4);
        try (SpillableObjectStore store = new SpillableObjectStore(temp, limits, () -> false);
             Handle<String> first = store.create(TEXT); Handle<String> second = store.create(TEXT)) {
            first.add("one");
            first.add("two");
            assertTrue(first.spilled());
            second.add("one");
            assertThrows(QuotaExceeded.class, () -> second.add("two"));
            assertEquals(1, second.size());
            assertEquals("one", second.get(0));
            first.seal();
            assertEquals("two", first.get(1));
            second.add("two");
            second.seal();
            assertEquals("two", second.get(1));
            assertTrue(store.stats().peakDiskBytes() <= limits.diskBytes());
        }
        empty();
    }

    @Test
    void closureReclaimsAllChargesAndRevokesOutstandingStreams() throws IOException {
        try (SpillableObjectStore store = create(); Blob blob = store.createBlob()) {
            blob.output().write("abc".getBytes(StandardCharsets.UTF_8));
            try (InputStream reader = blob.open(); SpillableObjectStore.Reservation _ = store.reserve(512)) {
                assertEquals('a', reader.read());
                assertTrue(store.stats().memoryBytes() > 0);
                store.close();
                assertEquals(0, store.stats().memoryBytes());
                assertEquals(0, store.stats().streams());
                assertEquals(0, store.stats().objects());
                assertThrows(IllegalStateException.class, reader::read);
                assertThrows(IllegalStateException.class, () -> blob.output().write(2));
                assertThrows(IllegalStateException.class, store::createBlob);
            }
        }
        empty();
    }

    @Test
    void invalidLimitsAndPathsCannotAllocateTemporaryStorage() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> new Limits(0, 0, 0, 0, 64, 60, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Limits(1 << 20, 0, 0, 0, 64, 61, 0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new SpillableObjectStore(null, LIMITS, () -> false));
        assertThrows(IllegalArgumentException.class, () -> new SpillableObjectStore(Path.of("relative"),
                LIMITS, () -> false));
        try (SpillableObjectStore store = create()) {
            assertEquals(LIMITS, store.limits());
            assertThrows(IllegalArgumentException.class, () -> store.reserve(0));
            assertThrows(QuotaExceeded.class, () -> store.reserve(Integer.MAX_VALUE));
            assertTrue(Limits.defaults().memoryBytes() > 0);
        }
        empty();
    }
}
