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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.data.Source.Context;

/**
 * Worker-side storage for a trusted local directory. Absolute namespace
 * operations require a stable directory hierarchy throughout each operation.
 */
class LocalDocumentStore {
    private static final int LIMIT = 4 * 1024 * 1024;
    private static final String TEMP_PREFIX = ".savrita-";
    private final Path root;

    static LocalDocumentStore authorized(Path path) {
        if (path.getFileSystem() != FileSystems.getDefault() || !path.isAbsolute()
                || !path.equals(path.normalize()) || path.getParent() == null
                || path.toString().length() > 4096 || !validName(path.getFileName().toString())) {
            throw new IllegalArgumentException("Invalid settings target");
        }
        return new LocalDocumentStore(path.getParent());
    }

    LocalDocumentStore(Path root) {
        this.root = root;
    }

    record Version(Object key, FileTime modified, long size, Set<PosixFilePermission> mode) {}

    record Selection(Path path, Version version) {}

    // Provider-specific opaque keys cannot generally be serialized. Accept a
    // stable scalar or the JDK Unix device/inode pair. Always keep the original
    // provider key for the subsequent open, save and publication checks.
    private static String identity(Object key) throws IOException {
        if (key instanceof String || key instanceof UUID || key instanceof Long
                || key.getClass().getName().equals("sun.nio.fs.UnixFileKey")) {
            String id = key.getClass().getName() + ":" + key;
            if (id.length() <= 512) {
                return id;
            }
        }
        throw new IOException("Unsupported file identity");
    }

    private static int permissions(Version version) {
        int mask = 0;
        for (PosixFilePermission value : version.mode()) {
            mask |= 1 << value.ordinal();
        }
        return mask;
    }

    static FileDirectory.Item capture(FilePicker.Entry entry, BasicFileAttributes attributes, Selection file)
            throws IOException {
        FilePicker.Metadata metadata = new FilePicker.Metadata(entry, file == null ? null : file.version().size(),
                attributes.lastModifiedTime().toInstant());
        return new FileDirectory.Item(metadata, file == null ? "" : identity(file.version().key()),
                file == null ? 0 : permissions(file.version()));
    }

    /**
     * A direct target still needs a supported identity even without a captured version.
     */
    static boolean matches(FileDirectory.Item item, Selection current) throws IOException {
        Version version = current.version();
        if (version == null) {
            return item == null;
        }
        String key = identity(version.key());
        return item == null || !item.entry().directory() && item.identity().equals(key)
                && item.metadata().size() == version.size()
                && item.metadata().modified().equals(version.modified().toInstant())
                && item.permissions() == permissions(version);
    }

    static boolean validName(String name) {
        return !name.isBlank() && name.length() <= 128 && !name.equals(".") && !name.equals("..")
                && !name.startsWith(TEMP_PREFIX) && !name.contains("/") && !name.contains("\\")
                && name.codePoints().noneMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.SURROGATE || Character.getType(c) == Character.FORMAT);
    }

    /**
     * Reject links throughout the grant and require an existing directory.
     */
    void directory(Path path) throws IOException {
        if (!path.startsWith(root) || !path.equals(path.normalize()) || path.toString().length() > 4096) {
            throw new IOException("Outside grant");
        }
        Path component = path.getRoot();
        for (Path name : path) {
            component = component.resolve(name);
            if (!Files.isDirectory(component, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Invalid directory");
            }
        }
        if (!Files.isReadable(path) || !Files.isExecutable(path)) {
            throw new IOException("Inaccessible directory");
        }
    }

    /**
     * Identify the current regular file or a genuinely absent leaf.
     */
    Selection inspect(Path path, boolean writing) throws IOException {
        directory(path.getParent());
        if (!validName(path.getFileName().toString()) || path.toString().length() > 4096
                || writing && !Files.isWritable(path.getParent())) {
            throw new IOException("Invalid destination");
        }
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            if (writing) {
                return new Selection(path, null);
            }
            throw absent;
        }
        return version(path, attributes, writing);
    }

    // The enclosing DirectoryStream already verified the full parent chain.
    // Reuse the no-follow attributes collected while classifying the child.
    Selection listed(Path path, BasicFileAttributes attributes) throws IOException {
        if (!validName(path.getFileName().toString()) || path.toString().length() > 4096) {
            throw new IOException("Invalid entry");
        }
        return version(path, attributes, false);
    }

    private static Selection version(Path path, BasicFileAttributes attributes, boolean writing) throws IOException {
        if (!Files.isReadable(path)) {
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
                throw new NoSuchFileException("Missing file");
            }
            throw new java.nio.file.AccessDeniedException("Unavailable file");
        }
        if (!attributes.isRegularFile() || attributes.fileKey() == null || writing && !Files.isWritable(path)) {
            throw new IOException("Unsupported target");
        }
        PosixFileAttributeView posix = Files.getFileAttributeView(path, PosixFileAttributeView.class,
                LinkOption.NOFOLLOW_LINKS);
        if (writing && posix == null) {
            throw new IOException("Unavailable permissions");
        }
        Set<PosixFilePermission> mode = posix == null ? Set.of() : Set.copyOf(posix.readAttributes().permissions());
        return new Selection(path, new Version(attributes.fileKey(), attributes.lastModifiedTime(),
                attributes.size(), mode));
    }

    record Opened(byte[] bytes, boolean conflict) {}

    Opened read(Selection target, Context context) throws IOException {
        return read(target, context, LIMIT);
    }

    // Preference startup has no worker context and uses a smaller allocation ceiling.
    Opened readStartup(Selection target, int limit) throws IOException {
        return read(target, null, limit);
    }

    private Opened read(Selection target, Context context, int limit) throws IOException {
        Path path = target.path();
        if (!inspect(path, false).equals(target)) {
            return new Opened(null, true);
        }
        long size = target.version().size();
        if (size > limit) {
            throw new IOException("Excessive file size");
        }
        ByteBuffer data = ByteBuffer.allocate(Math.toIntExact(size));
        try (DirectoryStream<Path> dir = Files.newDirectoryStream(path.getParent());
             SeekableByteChannel file = channel(dir, path, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
            while (data.hasRemaining()) {
                if (context != null && context.cancelled() || file.read(data) <= 0) {
                    throw new IOException("Read interrupted");
                }
            }
        }
        return inspect(path, false).equals(target) ? new Opened(data.array(), false) : new Opened(null, true);
    }

    private static SeekableByteChannel channel(DirectoryStream<Path> dir, Path path,
                                                Set<java.nio.file.OpenOption> options) throws IOException {
        if (dir instanceof SecureDirectoryStream<Path> secure) {
            return secure.newByteChannel(path.getFileName(), options,
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        }
        return Files.newByteChannel(path, options,
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
    }

    /**
     * A write retains only its selected version and one immutable snapshot.
     * The owner reads the worker's disposition only after resource completion.
     */
    static final class Write {
        final Selection target;
        final byte[] bytes;
        final AtomicBoolean cancelled = new AtomicBoolean();
        volatile Selection committed;
        private Object publishedKey;
        volatile boolean conflict;
        volatile boolean cleanupFailed;

        Write(Selection target, byte[] bytes) {
            this.target = target;
            this.bytes = bytes;
        }
    }

    Outcome write(Write task, Context context) {
        Path path = task.target.path();
        Path temp = path.resolveSibling(TEMP_PREFIX + UUID.randomUUID());
        boolean staged = false;
        boolean publishing = false;
        try (DirectoryStream<Path> dir = Files.newDirectoryStream(checkedParent(path))) {
            if (!inspect(path, true).equals(task.target)) {
                task.conflict = true;
                return Outcome.FAILED;
            }
            try (SeekableByteChannel file = channel(dir, temp, Set.of(StandardOpenOption.WRITE,
                    StandardOpenOption.CREATE_NEW, LinkOption.NOFOLLOW_LINKS))) {
                staged = true;
                ByteBuffer data = ByteBuffer.wrap(task.bytes);
                while (data.hasRemaining()) {
                    if (cancelled(task, context)) {
                        return Outcome.CONFIRMED_CANCELLED;
                    }
                    if (file.write(data) <= 0) {
                        return Outcome.FAILED;
                    }
                }
            }
            boolean replace = task.target.version() != null;
            if (replace) {
                Files.setPosixFilePermissions(temp, task.target.version().mode());
            }
            beforePublish(temp, path);
            if (!inspect(path, true).equals(task.target)) {
                task.conflict = true;
                return Outcome.FAILED;
            }
            if (cancelled(task, context)) {
                return Outcome.CONFIRMED_CANCELLED;
            }
            task.publishedKey = Files.readAttributes(temp, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS).fileKey();
            publishing = true;
            try {
                publish(temp, path, replace);
            } catch (FileAlreadyExistsException collision) {
                task.conflict = true;
                return Outcome.FAILED;
            } catch (AtomicMoveNotSupportedException | UnsupportedOperationException unsupported) {
                return Outcome.FAILED;
            }
            staged = !replace;
            if (verify(task, context) != Verification.COMMITTED) {
                return Outcome.UNKNOWN;
            }
            afterPublish(path);
            return Outcome.SUCCEEDED;
        } catch (IOException | SecurityException | UnsupportedOperationException failure) {
            return publishing ? Outcome.UNKNOWN : Outcome.FAILED;
        } finally {
            if (staged) {
                cleanup(temp, task);
            }
        }
    }

    enum Verification {
        COMMITTED, UNCHANGED, CONFLICT
    }

    // Only the staged file identity and an exact byte match can prove a
    // publication whose acknowledgement was lost. Equal text alone is ambiguous.
    Verification verify(Write task, Context context) throws IOException {
        Selection current = inspect(task.target.path(), true);
        if (current.equals(task.target) && task.committed == null) {
            return Verification.UNCHANGED;
        }
        if (current.version() == null || !current.version().key().equals(task.publishedKey)
                || task.committed != null && !current.equals(task.committed)
                || current.version().size() != task.bytes.length) {
            return Verification.CONFLICT;
        }
        Opened result = read(current, context);
        if (result.conflict() || !java.util.Arrays.equals(result.bytes(), task.bytes)) {
            return Verification.CONFLICT;
        }
        task.committed = current;
        return Verification.COMMITTED;
    }

    private Path checkedParent(Path path) throws IOException {
        directory(path.getParent());
        return path.getParent();
    }

    private static boolean cancelled(Write task, Context context) {
        return task.cancelled.get() || context.cancelled() || context.remainingNanos() == 0;
    }

    private static void cleanup(Path temp, Write task) {
        try {
            Files.deleteIfExists(temp);
        } catch (IOException | SecurityException failure) {
            task.cleanupFailed = true;
        }
    }

    /**
     * Test seam for deterministic pre-publication failures and collisions.
     */
    void beforePublish(Path temp, Path target) throws IOException {}

    /**
     * Test seam for ambiguous outcomes after publication.
     */
    void afterPublish(Path target) throws IOException {}

    /**
     * Require an atomic replace or a no-clobber hard link with no fallback.
     */
    void publish(Path temp, Path target, boolean replace) throws IOException {
        if (replace) {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } else {
            Files.createLink(target, temp);
        }
    }
}
