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
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.DocumentFiles.Mode;
import org.egothor.savrita.ui.DocumentFiles.Phase;
import org.egothor.savrita.ui.LocalDocumentStore.Selection;

/**
 * Composes the existing picker with an ordinary filename field and one
 * worker-side validation request. Opaque keys never encode path components.
 */
final class DocumentChooser implements AutoCloseable {
    private static final String HOME = "home";
    private final DocumentFiles owner;
    private final Root root;
    private final Resources resources;
    private final LocalDocumentStore store;
    private final Path directory;
    private final String extension;
    final Mode mode;
    final Consumer<Optional<DocumentFiles.Target>> result;
    private final Controls.Field name;
    private final Controls.Field filter;
    private final Map<String, Path> folders = new ConcurrentHashMap<>();
    private final Resources.Read<Long, Validation> checking;
    private FilePicker picker;
    private Root.Window window;
    private Root.Window confirmation;
    private Observation.Subscription dismissal;
    private volatile Listing listing;
    private long request;
    private long nameRevision;
    private FileDirectory validatedCapture;
    private String status;
    private volatile boolean closed;
    private boolean pending;
    private boolean posted;
    private String submitted;

    private record Listing(long generation, Path path) {}

    private record Validation(Selection target, boolean matched) {}

    DocumentChooser(DocumentFiles owner, Root root, Resources resources, LocalDocumentStore store,
                    Path directory, String extension, Mode mode, Consumer<Optional<DocumentFiles.Target>> result) {
        this.owner = owner;
        this.root = root;
        name = Controls.input(root.messages().text("files.file"));
        filter = Controls.input(root.messages().text("files.filter"));
        status = root.messages().text("files.choose");
        this.resources = resources;
        this.store = store;
        this.directory = directory;
        this.extension = extension;
        this.mode = mode;
        this.result = result;
        folders.put(HOME, directory);
        checking = resources.resource();
    }

    void show() {
        picker = FilePicker.documents(resources, HOME, this::list, owner.listingOptions(), entry -> {
            Path path = folders.get(picker.state().directory());
            folders.put(entry.key(), path.resolve(entry.name()));
        }, entry -> {
            name.value(entry.name());
            validate();
        });
        picker.observeListing(owner::listingEvent);
        picker.observe(change -> {
            if (!owner.current(this)) {
                return;
            }
            owner.pickerEvent(change);
            if (change.kind() == FilePicker.Kind.REQUESTED) {
                synchronized (folders) {
                    if (listing != null && listing.generation() < change.after().generation()) {
                        listing = null;
                    }
                }
                cancelCheck();
                status = root.messages().text("files.loading");
                owner.pickerPhase(Phase.PICK, change.cause());
            } else if (change.kind() == FilePicker.Kind.SORT || change.kind() == FilePicker.Kind.FILTER) {
                cancelCheck();
                owner.pickerPhase(Phase.PICK, change.cause());
            } else if (change.kind() == FilePicker.Kind.FAILED && change.after().status() != FilePicker.Status.QUOTA) {
                cancelCheck();
                if (confirmation == null) {
                    owner.pickerPhase(Phase.PICK, change.cause());
                } else {
                    dismissInvalidConfirmation();
                }
                root.invalidate();
            } else if (change.kind() == FilePicker.Kind.RESOLVED || change.kind() == FilePicker.Kind.PROGRESS
                    || change.after().status() == FilePicker.Status.QUOTA) {
                if (!pending) {
                    status = validName() ? root.messages().text("files.ready") : root.messages().text("files.choose");
                }
                owner.pickerPhase(owner.state().phase(), change.cause());
                root.invalidate();
            }
        });
        name.textChanges().observeText(change -> {
            if (!change.current().equals(change.previous()) && owner.current(this) && phaseEditable()) {
                nameRevision++;
                if (pending && change.current().equals(submitted)) {
                    owner.pickerPhase(owner.state().phase(), change.cause());
                    return;
                }
                cancelCheck();
                status = valid(change.current()) ? root.messages().text("files.ready") : root.messages().format("files.valid", extension);
                owner.pickerPhase(Phase.PICK, change.cause());
                root.invalidate();
            }
        });
        filter.textChanges().observeText(change -> {
            if (owner.current(this) && phaseEditable()) {
                picker.filter(change.current());
            }
        });
        String title = mode == Mode.OPEN ? root.messages().text("files.open") : root.messages().text("files.saveAs");
        Command accept = new Command("select", title, () -> !pending && ready(), this::validate);
        Command cancel = new Command("cancel", root.messages().text("files.cancel"), () -> !closed, () -> owner.selected(this, null));
        Node content = Node.rows("chooseFile",
                Node.columns("location",
                        Node.leaf("directory", Controls.text(this::caption, true)),
                        Node.leaf("filter", filter)).size(1, 1, 0),
                Node.leaf("files", picker),
                Node.leaf("name", name).size(1, 1, 0),
                Node.leaf("status", Controls.text(this::message, true)).size(1, 1, 0),
                Node.leaf("actions", Controls.bar(List.of(accept, cancel))).size(1, 1, 0))
                .style("split", "dialog")
                .onInput(input -> input.key() == org.egothor.savrita.terminal.Screen.Key.ENTER
                        && "name".equals(root.focused()) && accept.invoke());
        window = root.open(content, "name", new Rect(1, 1, 60, 14), true).title(title);
        Observation.ScopeId scope = root.activeScope();
        dismissal = root.observeWindows(change -> {
            if (!closed && change.scope().equals(scope) && change.kind() == Observation.WindowKind.CLOSED) {
                owner.withCause(change.cause(), () -> owner.selected(this, null));
            }
        });
    }

    FilePicker.State listing() {
        return picker.state();
    }

    long nameRevision() {
        return nameRevision;
    }

    boolean validName() {
        return valid(name.value());
    }

    private void cancelCheck() {
        validatedCapture = null;
        checking.cancel();
        pending = false;
        posted = false;
    }

    private boolean phaseEditable() {
        return confirmation == null && !closed;
    }

    private boolean ready() {
        return switch (picker.state().status()) {
            case LOADING, PARTIAL, SORTING, QUOTA, READY, EMPTY -> true;
            default -> false;
        };
    }

    private String caption() {
        String key = picker.state().directory();
        Path path = key == null ? null : folders.get(key);
        if (path == null) {
            return root.messages().text("files.directory");
        }
        return directory.equals(path) ? root.messages().text("files.documents") : root.messages().text("files.documents") + "/" + directory.relativize(path);
    }

    private String message() {
        return switch (picker.state().status()) {
            case READY, EMPTY, LOADING, PARTIAL, SORTING, QUOTA -> status;
            case TOO_MANY -> root.messages().text("files.tooMany");
            case BUSY -> root.messages().text("files.busy");
            case TIMEOUT -> root.messages().text("files.timeout");
            default -> root.messages().text("files.unavailable");
        };
    }

    private boolean valid(String text) {
        return LocalDocumentStore.validName(text) && text.endsWith(extension);
    }

    /**
     * The worker publishes each eligible entry after retaining its version.
     */
    private void list(String key, Source.Context context, Consumer<FileDirectory.Item> publish) throws Source.Failure {
        try {
            Path path;
            Listing current;
            synchronized (folders) {
                if (closed || context.cancelled() || listing != null && listing.generation() >= context.generation()) {
                    return;
                }
                path = folders.get(key);
                if (path == null) {
                    throw new IOException("Unknown directory");
                }
                folders.values().removeIf(folder -> !path.startsWith(folder));
                current = new Listing(context.generation(), path);
                listing = current;
            }
            store.directory(path);
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(path)) {
                for (Path child : stream) {
                    if (context.cancelled() || closed) {
                        return;
                    }
                    String text = child.getFileName().toString();
                    if (!LocalDocumentStore.validName(text)) {
                        continue;
                    }
                    BasicFileAttributes attributes = Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    boolean folder = attributes.isDirectory();
                    if (!folder && (!attributes.isRegularFile() || !text.endsWith(extension))) {
                        continue;
                    }
                    String id = UUID.randomUUID().toString();
                    FilePicker.Entry entry = new FilePicker.Entry(text, id, folder);
                    Selection version;
                    try {
                        version = folder ? null : store.listed(child, attributes);
                    } catch (java.nio.file.AccessDeniedException inaccessible) {
                        continue;
                    }
                    if (closed || context.cancelled() || listing != current) {
                        return;
                    }
                    publish.accept(LocalDocumentStore.capture(entry, attributes, version));
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException | SecurityException
                | UnsupportedOperationException failure) {
            throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
        }
    }

    private void validate() {
        if (!owner.current(this) || pending || !ready()) {
            return;
        }
        String text = name.value();
        if (!valid(text)) {
            status = root.messages().format("files.invalid", extension);
            owner.pickerPhase(Phase.FAILED);
            root.invalidate();
            return;
        }
        FilePicker.State state = picker.state();
        Listing current = listing;
        Path parent = folders.get(state.directory());
        if (parent == null || current != null && !current.path().equals(parent)) {
            status = root.messages().text("files.changed");
            owner.pickerPhase(Phase.CONFLICT);
            return;
        }
        Path path = parent.resolve(text);
        FileDirectory.Item expected = picker.known(text);
        FileDirectory capture = picker.capture();
        validatedCapture = capture;
        submitted = text;
        pending = true;
        posted = false;
        status = root.messages().text("files.checking");
        checking.load(++request, (id, context) -> {
            try {
                // Only an already captured version binds the choice. A missing row says
                // nothing about the filesystem, so inspect the exact leaf independently.
                FileDirectory.Item listed = expected == null ? capture.find(text, context) : expected;
                Selection target = store.inspect(path, mode == Mode.SAVE_AS);
                return Source.Work.direct(CompletableFuture.completedFuture(
                        new Validation(target, LocalDocumentStore.matches(listed, target))));
            } catch (IOException | SecurityException | UnsupportedOperationException failure) {
                throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
            }
        });
        owner.pickerPhase(Phase.CHECK);
        root.invalidate();
    }

    // Relocating the highlighted page advances the worker generation within the
    // same capture. Navigation replaces the capture. Filter and sort changes
    // invalidate it for selection through cancelCheck even when they reuse it.
    private boolean currentSelection() {
        return validatedCapture != null && validatedCapture == picker.capture() && ready() && picker.admissible();
    }

    void update() {
        if (!owner.current(this) || blocked()) {
            return;
        }
        if (confirmation != null && !picker.admissible()) {
            dismissInvalidConfirmation();
            return;
        }
        if (!pending || posted) {
            return;
        }
        Resources.Snapshot<Validation> result = checking.snapshot();
        if (result.state() == Resources.State.LOADING) {
            return;
        }
        pending = false;
        if (result.state() != Resources.State.READY) {
            status = root.messages().text("files.denied");
            owner.pickerPhase(Phase.FAILED);
        } else if (!currentSelection() || !result.value().matched()) {
            status = root.messages().text("files.conflict");
            owner.pickerPhase(Phase.CONFLICT);
        } else if (!postConfirmation(result.value().target())) {
            status = root.messages().text("files.retry");
            owner.pickerPhase(Phase.FAILED);
        } else {
            pending = true;
            posted = true;
        }
    }

    // A window cannot be removed while Root is laying out its window list.
    private void dismissInvalidConfirmation() {
        if (!posted && !blocked()) {
            posted = resources.post(() -> {
                posted = false;
                if (owner.current(this) && confirmation != null && !blocked() && !picker.admissible()) {
                    confirmation.close();
                    confirmation = null;
                    owner.pickerPhase(Phase.PICK);
                    root.invalidate();
                }
            });
            if (!posted) {
                root.invalidate();
            }
        }
    }

    private boolean postConfirmation(Selection selection) {
        long captured = request;
        return resources.post(() -> {
            if (request == captured && owner.current(this)) {
                if (blocked()) {
                    posted = false;
                    return;
                }
                owner.confirmSelection(() -> confirm(selection));
            }
        });
    }

    private void confirm(Selection target) {
        if (!owner.current(this) || !pending) {
            return;
        }
        if (!currentSelection()
                || !name.value().equals(target.path().getFileName().toString())) {
            cancelCheck();
            owner.pickerPhase(Phase.PICK);
            root.invalidate();
            return;
        }
        pending = false;
        if (mode == Mode.OPEN || target.version() == null) {
            owner.selected(this, target);
            return;
        }
        try {
            confirmation = root.confirmResult(new Rect(3, 3, 44, 6), root.messages().text("files.replace"), answer -> {
                confirmation = null;
                if (owner.current(this)) {
                    if (!currentSelection()) {
                        status = root.messages().text("files.changed");
                        owner.pickerPhase(Phase.PICK);
                    } else if (answer == Observation.DialogResult.CONFIRMED) {
                        owner.selected(this, target);
                    } else {
                        status = root.messages().text("files.declined");
                        owner.pickerPhase(Phase.DECLINED);
                    }
                }
            });
            owner.pickerPhase(Phase.OVERWRITE);
        } catch (IllegalStateException unavailable) {
            status = root.messages().text("files.confirmation");
            owner.pickerPhase(Phase.FAILED);
        }
    }

    boolean blocked() {
        Root.Window active = confirmation != null && confirmation.open() ? confirmation : window;
        return active != null && active.open() && root.activeWindow().orElse(null) != active;
    }

    @Override public void close() {
        closed = true;
        if (dismissal != null) {
            dismissal.close();
        }
        if (confirmation != null && confirmation.open()) {
            confirmation.close();
        }
        if (window != null && window.open()) {
            window.close();
        } else if (window == null && picker != null) {
            picker.close();
        }
        checking.dispose();
        synchronized (folders) {
            folders.clear();
            listing = null;
        }
    }
}
