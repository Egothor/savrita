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
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.LocalDocumentStore.Opened;
import org.egothor.savrita.ui.LocalDocumentStore.Selection;
import org.egothor.savrita.ui.LocalDocumentStore.Write;
import org.egothor.savrita.ui.Observation.Cause;

/**
 * Coordinates a single plain-text editor, its local target and modal decisions.
 * Supply a trusted local directory with stable ancestors and no hostile namespace
 * mutation. Bind the editor to the same application and run with these resources.
 * The application owns the exit policy and the action that closes a document.
 */
public final class DocumentFiles implements AutoCloseable {
    /**
     * The requested selection policy. Neither mode performs document I/O.
     */
    public enum Mode {
        /**
         * Require an existing readable regular file.
         */
        OPEN,
        /**
         * Permit creation or request explicit confirmation of an existing destination.
         */
        SAVE_AS
    }

    /**
     * Identifies an operation, including the enclosing destructive continuation.
     */
    public enum Operation {
        /**
         * No operation has started.
         */
        NONE,
        /**
         * Select a target without loading or storing the document.
         */
        CHOOSE,
        /**
         * Adopt an existing document.
         */
        OPEN,
        /**
         * Store to the existing bound target or choose an initial destination.
         */
        SAVE,
        /**
         * Choose a destination and adopt it only after publication.
         */
        SAVE_AS,
        /**
         * Adopt an untitled document.
         */
        NEW,
        /**
         * Run the application's close callback.
         */
        CLOSE,
        /**
         * Complete a deferred exit policy.
         */
        EXIT
    }

    /**
     * Local operation state. A failed selection can be corrected in its original dialog.
     */
    public enum Phase {
        /**
         * Initial state before any request.
         */
        IDLE,
        /**
         * Waiting for a dirty-document decision.
         */
        DECIDE,
        /**
         * Browsing a directory or editing a name.
         */
        PICK,
        /**
         * Checking a selection on a worker.
         */
        CHECK,
        /**
         * Waiting for affirmative overwrite consent.
         */
        OVERWRITE,
        /**
         * Overwrite was declined and the chooser remains open.
         */
        DECLINED,
        /**
         * Selection accepted without reading or writing document bytes.
         */
        SELECTED,
        /**
         * Waiting for the new content.
         */
        READING,
        /**
         * Waiting for a bounded snapshot to be published.
         */
        WRITING,
        /**
         * Cancellation requested on an already dispatched write.
         */
        CANCELLING,
        /**
         * The operation completed with an authoritative result.
         */
        COMMITTED,
        /**
         * A safe rejection or an I/O failure occurred.
         */
        FAILED,
        /**
         * The expected target is no longer current.
         */
        CONFLICT,
        /**
         * A published snapshot belongs to a superseded editor identity.
         */
        STALE,
        /**
         * The operation was abandoned without publication.
         */
        CANCELLED,
        /**
         * A dispatched write has an unresolved outcome.
         */
        UNKNOWN,
        /**
         * The controller is retired.
         */
        CLOSED
    }

    /**
     * Bounded, path-free operation metadata. The revision is the captured
     * request or write revision, including during later edits.
     *
     * @param operation current or most recent operation
     * @param phase current disposition
     * @param sequence monotonically increasing request identity
     * @param revision captured editor revision
     * @param binding generation of the adopted target
     * @param bound true if there is an accessible target
     * @param cleanupFailed true if the owned staging file could not be removed
     * @param listing adopted listing status or idle outside the chooser
     * @param listingGeneration current listing request or zero outside the chooser
     * @param nameRevision count of filename changes in this chooser
     * @param validName whether the name passes local syntax and suffix checks
     */
    public record State(Operation operation, Phase phase, long sequence, long revision,
                        long binding, boolean bound, boolean cleanupFailed, FilePicker.Status listing,
                        long listingGeneration, long nameRevision, boolean validName) {}

    /**
     * Immutable owner-thread transition. Document bytes, path, filename and
     * diagnostics remain outside this channel.
     *
     * @param source owning controller
     * @param target editor attachment or null while standalone
     * @param before prior state
     * @param after committed state
     * @param cause origin of the transition
     */
    public record Change(DocumentFiles source, Observation.Target target, State before, State after, Cause cause) {}

    /**
     * A single-use selection with its inspected version and applicable consent.
     * Only the issuing controller can use it in the original authorization scope.
     */
    public static final class Target {
        private final DocumentFiles owner;
        private final Mode mode;
        private final long sequence;
        private final Selection selection;

        private Target(DocumentFiles owner, Mode mode, Selection selection) {
            this.owner = owner;
            this.mode = mode;
            this.sequence = owner.sequence;
            this.selection = selection;
        }

        /**
         * Returns the selected local path while the original grant remains valid.
         * This explicit query does not touch the filesystem.
         *
         * @return selected absolute path
         * @throws IllegalStateException if the authorization has expired
         */
        public Path path() {
            owner.check();
            return selection.path();
        }
    }

    private final Root root;
    private final DocumentEditor editor;
    private final Resources resources;
    private final LocalDocumentStore store;
    private final long epoch;
    private final Path directory;
    private final String extension;
    private FilePicker.Options options = FilePicker.Options.defaults();
    private final String guard = UUID.randomUUID().toString();
    private final ControlEvents events;
    private Delivery.Signal<Change> changes;
    private Delivery.Signal<PickerChange> pickerChanges;
    private Delivery.Signal<ListingChange> listingChanges;
    private State state = new State(Operation.NONE, Phase.IDLE, 0, 0, 0, false, false,
            FilePicker.Status.IDLE, 0, 0, false);
    private long sequence;
    private long revision;
    private long identity;
    private long binding;
    private Selection bound;
    private Selection opening;
    private Resources.Read<Long, Opened> reading;
    private Resources.Mutation mutation;
    private Resources.Read<Long, LocalDocumentStore.Verification> verification;
    private boolean verificationConflict;
    private Write writing;
    private DocumentChooser chooser;
    private Root.Window decision;
    private Observation.Subscription dismissal;
    private Runnable continuation;
    private Runnable abort;
    private Operation pending;
    private Operation operation = Operation.NONE;
    private boolean closed;
    private boolean cleanupFailed;
    private java.util.function.Predicate<byte[]> admission;

    /**
     * Adds a startup format check for ordinary load and save images.
     * The predicate borrows the bounded bytes on the owner thread and must
     * neither mutate nor retain them. Rejection leaves editor and binding intact.
     *
     * @param check prompt, side-effect-free format validator
     * @throws IllegalStateException if an operation has already started
     * @throws NullPointerException for a null validator
     */
    public void admit(java.util.function.Predicate<byte[]> check) {
        check();
        if (sequence != 0 || admission != null) {
            throw new IllegalStateException("File admission already configured");
        }
        admission = Objects.requireNonNull(check);
    }

    /**
     * Creates a controller without accessing the filesystem.
     * The grant is fixed for this controller's entire lifetime.
     *
     * @param application application hosting the editor and dialogs
     * @param resources session resource owner
     * @param editor ordinary document editor
     * @param directory trusted, absolute local directory
     */
    public DocumentFiles(Application application, Resources resources, DocumentEditor editor, Path directory) {
        this(application, resources, editor, directory, "");
    }

    /**
     * Creates a controller with a literal, case-sensitive filename suffix.
     * No extension is appended. Directories remain available for navigation.
     *
     * @param application application hosting the editor and dialogs
     * @param resources session resource owner
     * @param editor ordinary document editor
     * @param directory trusted, absolute local directory
     * @param extension empty or a suffix such as {@code .txt}
     * @throws IllegalArgumentException for an invalid grant or suffix
     * @throws IllegalStateException if the editor is closed or already bound
     */
    public DocumentFiles(Application application, Resources resources, DocumentEditor editor, Path directory,
                         String extension) {
        this(application.root(), resources, editor, directory, extension, new LocalDocumentStore(directory));
    }

    /**
     * Installs document workflows on a root without an application wrapper.
     * The owner supplies exit handling and advances the same session resources.
     *
     * @param root root hosting the editor and modal dialogs
     * @param resources session resource owner
     * @param editor ordinary document editor
     * @param directory trusted, absolute local directory
     */
    public DocumentFiles(Root root, Resources resources, DocumentEditor editor, Path directory) {
        this(root, resources, editor, directory, "", new LocalDocumentStore(directory));
    }

    DocumentFiles(Root root, Resources resources, DocumentEditor editor, Path directory,
                  String extension, LocalDocumentStore store) {
        this.root = Objects.requireNonNull(root);
        this.resources = Objects.requireNonNull(resources);
        this.editor = Objects.requireNonNull(editor);
        this.directory = Objects.requireNonNull(directory);
        this.extension = Objects.requireNonNull(extension);
        this.store = store;
        if (!directory.isAbsolute() || !directory.equals(directory.normalize())
                || directory.getFileSystem() != FileSystems.getDefault() || directory.toString().length() > 4096
                || !extension.isEmpty() && (!extension.startsWith(".") || !LocalDocumentStore.validName(extension))) {
            throw new IllegalArgumentException("Invalid directory or suffix");
        }
        epoch = resources.epoch();
        events = editor.events;
        check();
        if (editor.files != null) {
            throw new IllegalStateException("File controller already installed");
        }
        editor.files = this;
    }

    /**
     * Configures capture storage and deadlines for subsequent chooser requests.
     * This policy cannot change while a chooser is open.
     *
     * @param options finite directory policy
     * @throws IllegalStateException if retired or a chooser is open
     */
    public void listingOptions(FilePicker.Options options) {
        check();
        if (chooser != null) {
            throw new IllegalStateException("Chooser open");
        }
        this.options = Objects.requireNonNull(options);
    }

    FilePicker.Options listingOptions() {
        return options;
    }

    boolean authorized() {
        return !closed && !editor.closed() && !resources.closed() && !resources.denied()
                && resources.epoch() == epoch;
    }

    private void check() {
        events.delivery().check();
        if (!authorized()) {
            throw new IllegalStateException("Document grant unavailable");
        }
    }

    /**
     * Registers an owner-thread listener without replay. Closing the registration
     * removes it. Detaching the editor or closing this controller retires the channel.
     *
     * @param listener receives bounded committed changes
     * @return scoped removal handle
     */
    public Observation.Subscription observe(Consumer<Change> listener) {
        check();
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    /**
     * Reports the chooser's directory and entry milestones using only its
     * session-local opaque identifiers. The picker itself stays private.
     *
     * @param source document controller
     * @param target editor attachment
     * @param kind picker milestone
     * @param before previous listing metadata
     * @param after committed listing metadata
     * @param cause original picker input or adoption cause
     */
    public record PickerChange(DocumentFiles source, Observation.Target target, FilePicker.Kind kind,
                               FilePicker.State before, FilePicker.State after, Cause cause) {}

    /**
     * Observes the private picker's listing and selection while this controller
     * is live. Registration neither replays a listing nor starts a read.
     *
     * @param listener owner-thread consumer
     * @return scoped removal handle
     * @throws IllegalStateException if the controller is retired or unauthorized
     */
    public Observation.Subscription observePicker(Consumer<PickerChange> listener) {
        check();
        if (pickerChanges == null) {
            pickerChanges = events.signal();
        }
        return pickerChanges.subscribe(listener);
    }

    /**
     * Redacted private chooser progress and view settings.
     *
     * @param source document controller
     * @param target editor attachment
     * @param kind listing operation
     * @param before prior metadata
     * @param after committed metadata
     * @param cause original cause
     */
    public record ListingChange(DocumentFiles source, Observation.Target target, FilePicker.Kind kind,
                                FilePicker.Listing before, FilePicker.Listing after, Cause cause) {}

    /**
     * Observes the private chooser's count, filter, sort, pages and presentation.
     *
     * @param listener owner-thread consumer without replay
     * @return scoped removal handle
     * @throws IllegalStateException if retired or unauthorized
     */
    public Observation.Subscription observeListing(Consumer<ListingChange> listener) {
        check();
        if (listingChanges == null) {
            listingChanges = events.signal();
        }
        return listingChanges.subscribe(listener);
    }

    void listingEvent(FilePicker.ListingChange change) {
        if (listingChanges != null && listingChanges.active()) {
            listingChanges.emit(new ListingChange(this, events.target(), change.kind(), change.before(),
                    change.after(), change.cause()), this::authorized);
        }
    }

    void pickerEvent(FilePicker.Change change) {
        if (pickerChanges != null && pickerChanges.active()) {
            pickerChanges.emit(new PickerChange(this, events.target(), change.kind(),
                    change.before(), change.after(), change.cause()), this::authorized);
        }
    }

    /**
     * Reports the latest committed phase without advancing work.
     *
     * @return path-free state
     */
    public State state() {
        events.delivery().check();
        return state;
    }

    /**
     * Returns the current adopted destination without filesystem access.
     * The grant must still be valid.
     *
     * @return absolute path or empty for an untitled document
     */
    public Optional<Path> path() {
        check();
        return Optional.ofNullable(bound).map(Selection::path);
    }

    private void transition(Phase phase) {
        State before = state;
        FilePicker.State listing = chooser == null ? null : chooser.listing();
        state = new State(operation, phase, sequence, revision, binding, bound != null, cleanupFailed,
                listing == null ? FilePicker.Status.IDLE : listing.status(),
                listing == null ? 0 : listing.generation(), chooser == null ? 0 : chooser.nameRevision(),
                chooser != null && chooser.validName());
        if (changes != null && changes.active() && !state.equals(before)) {
            changes.emit(new Change(this, events.target(), before, state, events.cause()));
        }
    }

    private boolean blocked() {
        return chooser != null && chooser.blocked()
                || decision != null && decision.open() && root.activeWindow().orElse(null) != decision;
    }

    private void checkDismissal() {
        if (blocked()) {
            throw new IllegalStateException("Document dialog blocked by a higher modal");
        }
    }

    /**
     * Checks whether a dialog, read, write or deferred continuation still
     * occupies the controller. A committed save can precede its continuation.
     *
     * @return true while another file request would be refused
     */
    public boolean busy() {
        events.delivery().check();
        return chooser != null || decision != null || reading != null || writing != null || continuation != null;
    }

    private void begin(Operation operation) {
        check();
        if (busy()) {
            throw new IllegalStateException("Document operation outstanding");
        }
        sequence++;
        revision = editor.revision();
        identity = editor.identity();
        cleanupFailed = false;
        this.operation = operation;
    }

    private void action(Runnable operation) {
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            operation.run();
        } finally {
            owner.end(prior);
        }
    }

    /**
     * Opens the chooser without reading or writing the chosen file.
     * A successful selection remains usable until the next request.
     *
     * @param mode read or destination policy
     * @param result receives the selection or an empty result on cancellation
     */
    public void choose(Mode mode, Consumer<Optional<Target>> result) {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(result);
        action(() -> {
            begin(Operation.CHOOSE);
            pick(mode, result);
        });
    }

    private void pick(Mode mode, Consumer<Optional<Target>> result) {
        try {
            chooser = new DocumentChooser(this, root, resources, store, directory, extension, mode, result);
            chooser.show();
            transition(Phase.PICK);
        } catch (IllegalStateException unavailable) {
            if (chooser != null) {
                chooser.close();
                chooser = null;
            }
            transition(Phase.FAILED);
            result.accept(Optional.empty());
        }
    }

    void pickerPhase(Phase phase, Cause cause) {
        Cause prior = events.begin(cause);
        try {
            transition(phase);
        } finally {
            events.end(prior);
        }
    }

    void pickerPhase(Phase phase) {
        transition(phase);
    }

    void confirmSelection(Runnable confirm) {
        withCause(Cause.BINDING, confirm);
    }

    void withCause(Cause cause, Runnable action) {
        Cause prior = events.begin(cause);
        try {
            action.run();
        } finally {
            events.end(prior);
        }
    }

    boolean current(DocumentChooser source) {
        return source == chooser && authorized();
    }

    void selected(DocumentChooser source, Selection selection) {
        if (source != chooser) {
            return;
        }
        source.close();
        chooser = null;
        if (selection == null || !authorized()) {
            transition(Phase.CANCELLED);
            source.result.accept(Optional.empty());
        } else {
            transition(Phase.SELECTED);
            source.result.accept(Optional.of(new Target(this, source.mode, selection)));
        }
    }

    /**
     * Requests Open, including the dirty-document decision and target selection.
     * Adoption waits for a successful, lossless read.
     */
    public void open() {
        destructive(Operation.OPEN, () -> pick(Mode.OPEN, target -> target.ifPresent(t -> read(t.selection))), null);
    }

    /**
     * Opens a previously accepted read selection. The grant, version and
     * dirty-document decision are checked before adoption.
     *
     * @param target current Open selection
     */
    public void open(Target target) {
        verify(target, Mode.OPEN);
        destructive(Operation.OPEN, () -> read(target.selection), null);
    }

    /**
     * Saves to the current unchanged destination or asks for a filename.
     * Later edits remain independent of the captured snapshot.
     */
    public void save() {
        action(() -> {
            begin(Operation.SAVE);
            saveCurrent();
        });
    }

    private void saveCurrent() {
        if (bound == null) {
            selectDestination();
        } else {
            write(bound);
        }
    }

    private void selectDestination() {
        pick(Mode.SAVE_AS, target -> {
            if (target.isPresent()) {
                write(target.get().selection);
            } else {
                abandon();
            }
        });
    }

    /**
     * Always requests a destination. An existing file requires explicit
     * confirmation before a write is admitted.
     */
    public void saveAs() {
        action(() -> {
            begin(Operation.SAVE_AS);
            selectDestination();
        });
    }

    /**
     * Saves to an already accepted destination, using its original version
     * and overwrite consent. A stale target cannot be reused.
     *
     * @param target current Save As selection
     */
    public void saveAs(Target target) {
        verify(target, Mode.SAVE_AS);
        action(() -> {
            begin(Operation.SAVE_AS);
            write(target.selection);
        });
    }

    private void verify(Target target, Mode mode) {
        check();
        if (target.owner != this || target.sequence != sequence || target.mode != mode) {
            throw new IllegalArgumentException("Obsolete selection");
        }
    }

    /**
     * Requests a fresh untitled document. A dirty editor requires a decision
     * before its content and history are reset.
     */
    public void newDocument() {
        destructive(Operation.NEW, () -> {
            editor.reset();
            transition(Phase.COMMITTED);
        }, null);
    }

    /**
     * Requests a close. The application decides how to remove the editor.
     * The callback runs only after a safe decision. An outstanding request blocks dismissal.
     *
     * @param closeAction application-owned close continuation
     */
    public void closeDocument(Runnable closeAction) {
        Objects.requireNonNull(closeAction);
        if (busy()) {
            return;
        }
        destructive(Operation.CLOSE, () -> {
            transition(Phase.COMMITTED);
            closeAction.run();
        }, null);
    }

    /**
     * Handles a deferred application exit. Install with
     * {@code application.onExit(files::exit)} for a single document.
     *
     * @param request the application's current exit decision
     */
    public void exit(Application.ExitRequest request) {
        Objects.requireNonNull(request);
        if (!authorized() || busy()) {
            request.cancel();
            return;
        }
        destructive(Operation.EXIT, () -> {
            transition(Phase.COMMITTED);
            request.complete();
        }, request::cancel);
    }

    private void destructive(Operation operation, Runnable next, Runnable cancelled) {
        action(() -> {
            begin(operation);
            if (!editor.dirty()) {
                next.run();
                return;
            }
            pending = operation;
            continuation = next;
            abort = cancelled;
            ask();
        });
    }

    private void ask() {
        Command save = new Command("save", root.messages().text("files.save"), () -> !closed, () -> decide(true));
        Command discard = new Command("discard", root.messages().text("files.discard"), () -> !closed, () -> decide(false));
        Command cancel = new Command("cancel", root.messages().text("files.cancel"), () -> !closed, this::cancel);
        Node content = Node.rows("dirty",
                Node.leaf("question", Controls.label(root.messages().text("files.question"))).size(1, 1, 0),
                Node.leaf("actions", Controls.bar(List.of(save, discard, cancel)))).style("split", "dialog");
        try {
            decision = root.open(content, "actions", new Rect(1, 1, 44, 6), true).title(root.messages().text("files.unsaved"));
            Observation.ScopeId scope = root.activeScope();
            dismissal = root.observeWindows(event -> {
                if (event.scope().equals(scope) && event.kind() == Observation.WindowKind.CLOSED && decision != null) {
                    withCause(event.cause(), () -> {
                        clearDecision();
                        transition(Phase.CANCELLED);
                        abandon();
                    });
                }
            });
            transition(Phase.DECIDE);
        } catch (IllegalStateException unavailable) {
            transition(Phase.FAILED);
            abandon();
        }
    }

    private void clearDecision() {
        Root.Window window = decision;
        decision = null;
        dismissal.close();
        dismissal = null;
        window.close();
    }

    private void decide(boolean save) {
        clearDecision();
        if (!authorized() || editor.revision() != revision) {
            transition(Phase.CANCELLED);
            abandon();
        } else if (save) {
            operation = Operation.SAVE;
            saveCurrent();
        } else {
            proceed();
        }
    }

    private void abortContinuation(Phase outcome) {
        operation = pending;
        transition(outcome);
        abandon();
    }

    // A continuation can open or remove a window. Run it outside Root's
    // layout traversal, and check the same revision again on the owner.
    private void resumeAfterSave() {
        long captured = sequence;
        long savedRevision = editor.revision();
        if (!resources.post(() -> {
            if (sequence == captured && continuation != null && !closed) {
                confirmSelection(() -> {
                    if (authorized() && savedRevision == editor.revision() && !editor.dirty()
                            && !root.activeScope().modal()) {
                        proceed();
                    } else {
                        abortContinuation(Phase.CANCELLED);
                    }
                });
            }
        })) {
            abortContinuation(Phase.FAILED);
        }
    }

    private void proceed() {
        Runnable next = continuation;
        continuation = null;
        abort = null;
        operation = pending;
        revision = editor.revision();
        identity = editor.identity();
        pending = null;
        next.run();
    }

    private void abandon() {
        continuation = null;
        pending = null;
        Runnable cancel = abort;
        abort = null;
        if (cancel != null) {
            cancel.run();
        }
    }

    void resetBinding() {
        if (bound != null) {
            bind(null);
            transition(state.phase());
        }
    }

    private void bind(Selection selection) {
        bound = selection;
        binding++;
    }

    private void read(Selection target) {
        if (!authorized() || editor.revision() != revision) {
            transition(Phase.CANCELLED);
            return;
        }
        try {
            reading = resources.resource();
            opening = target;
            reading.load(sequence, (id, context) -> {
                try {
                    return Source.Work.direct(CompletableFuture.completedFuture(store.read(target, context)));
                } catch (IOException | SecurityException | UnsupportedOperationException failure) {
                    throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
                }
            });
            transition(Phase.READING);
        } catch (IllegalStateException unavailable) {
            disposeRead();
            transition(Phase.FAILED);
        }
    }

    private void disposeRead() {
        if (reading != null) {
            reading.dispose();
            reading = null;
        }
        opening = null;
    }

    private void adoptRead() {
        Resources.Snapshot<Opened> result = reading.snapshot();
        if (result.state() == Resources.State.LOADING) {
            return;
        }
        Selection target = opening;
        disposeRead();
        if (editor.revision() != revision || result.state() == Resources.State.CANCELLED) {
            transition(Phase.CANCELLED);
        } else if (result.state() != Resources.State.READY) {
            transition(Phase.FAILED);
        } else if (result.value().conflict()) {
            transition(Phase.CONFLICT);
        } else if ((admission == null || admission.test(result.value().bytes()))
                && editor.load(result.value().bytes())) {
            bind(target);
            transition(Phase.COMMITTED);
        } else {
            transition(Phase.FAILED);
        }
    }

    private void write(Selection target) {
        if (!authorized() || editor.identity() != identity) {
            transition(Phase.CANCELLED);
            abandon();
            return;
        }
        revision = editor.revision();
        identity = editor.identity();
        byte[] image = editor.snapshot();
        if (admission != null && !admission.test(image)) {
            transition(Phase.FAILED);
            abandon();
            return;
        }
        Write task = new Write(target, image);
        try {
            tryWrite(task);
            writing = task;
            transition(Phase.WRITING);
        } catch (IllegalStateException unavailable) {
            transition(Phase.FAILED);
            abandon();
        }
    }

    private void tryWrite(Write task) {
        Resources.Read<Long, Boolean> selection = resources.resource();
        try {
            selection.bind(sequence, Boolean.TRUE);
            Resources.Target target = selection.select(guard, "documentSave");
            mutation = resources.mutate(target, false, (key, context) ->
                Source.Work.direct(CompletableFuture.completedFuture(store.write(task, context))));
        } finally {
            selection.dispose();
        }
    }

    private void adoptWrite() {
        Resources.Outcome outcome = mutation.outcome();
        if (outcome == Resources.Outcome.QUEUED || outcome == Resources.Outcome.RUNNING) {
            return;
        }
        cleanupFailed = writing.cleanupFailed;
        if (outcome == Resources.Outcome.UNKNOWN) {
            if (state.phase() == Phase.UNKNOWN) {
                // A worker can report cleanup failure after the deadline.
                transition(Phase.UNKNOWN);
                return;
            }
            transition(Phase.UNKNOWN);
            abandon();
            return;
        }
        Write task = writing;
        writing = null;
        mutation = null;
        if (outcome == Resources.Outcome.SUCCEEDED && (editor.identity() != identity || !authorized())) {
            transition(Phase.STALE);
            abandon();
        } else if (outcome == Resources.Outcome.SUCCEEDED) {
            editor.saved(task.bytes);
            bind(task.committed);
            transition(Phase.COMMITTED);
            if (continuation != null) {
                if (editor.dirty()) {
                    abandon();
                } else {
                    resumeAfterSave();
                }
            }
        } else {
            transition(switch (outcome) {
                case CONFIRMED_CANCELLED, CANCELLED_BEFORE_DISPATCH -> Phase.CANCELLED;
                default -> task.conflict ? Phase.CONFLICT : Phase.FAILED;
            });
            abandon();
        }
    }

    /**
     * Requests a bounded, off-owner verification of an unresolved local save.
     * The grant, original destination and immutable save image are reused.
     * A matching published file is adopted, an unchanged destination leaves
     * the draft unsaved and a conflict retains the guard for explicit resolution.
     * An unreadable destination stays unresolved. No write is retried.
     *
     * @throws IllegalStateException if the controller is unavailable, the worker
     *         has not retired, a check is active or no unresolved save exists
     */
    public void verifyWrite() {
        action(() -> {
            check();
            if (writing == null || verification != null || !mutation.canReconcile()) {
                throw new IllegalStateException("Cannot verify this save");
            }
            Write captured = writing;
            verification = resources.resource();
            verification.load(sequence, (id, context) -> {
                try {
                    return Source.Work.direct(CompletableFuture.completedFuture(store.verify(captured, context)));
                } catch (IOException | SecurityException | UnsupportedOperationException failure) {
                    throw new Source.Failure(Resources.Problem.UNAVAILABLE, failure);
                }
            });
            transition(Phase.CHECK);
        });
    }

    private void adoptVerification() {
        Resources.Snapshot<LocalDocumentStore.Verification> result = verification.snapshot();
        if (result.state() == Resources.State.LOADING) {
            return;
        }
        verification.dispose();
        verification = null;
        if (result.state() != Resources.State.READY) {
            transition(Phase.UNKNOWN);
        } else if (result.value() == LocalDocumentStore.Verification.CONFLICT) {
            verificationConflict = true;
            transition(Phase.CONFLICT);
        } else {
            verificationConflict = false;
            resolveWrite(result.value() == LocalDocumentStore.Verification.COMMITTED);
        }
    }

    /**
     * Whether an unresolved publication conflicts with the observed file.
     * Acknowledging a conflict through {@link #reconcile(boolean)} with
     * false preserves the draft and never adopts the conflicting target.
     *
     * @return true while the conflict still requires an owner decision
     */
    public boolean verificationConflict() {
        events.delivery().check();
        return verificationConflict;
    }

    /**
     * Reconciles an unresolved operation after local termination. The caller
     * must independently establish the result. A committed result also needs
     * a recorded post-publication identity. No abandoned continuation resumes.
     *
     * @param committed authoritative result for the captured snapshot
     * @throws IllegalStateException for an ineligible or unfinished operation
     */
    public void reconcile(boolean committed) {
        action(() -> {
            check();
            if (verification != null || writing == null
                    || state.phase() != Phase.UNKNOWN && !verificationConflict
                    || committed && (verificationConflict || writing.committed == null)) {
                throw new IllegalStateException("Cannot reconcile this save");
            }
            resolveWrite(committed);
        });
    }

    private void resolveWrite(boolean committed) {
        resources.reconcile(mutation, committed ? Resources.Outcome.SUCCEEDED : Resources.Outcome.FAILED);
        if (verificationConflict) {
            writing.conflict = true;
            verificationConflict = false;
        }
        adoptWrite();
    }

    /**
     * Cancels a pending read or dialog, or requests cooperative cancellation
     * before publication. A committed write still reports its actual outcome.
     *
     * @throws IllegalStateException if another modal blocks the document dialog
     */
    public void cancel() {
        action(() -> {
            checkDismissal();
            if (continuation != null && writing == null && decision == null && chooser == null) {
                abortContinuation(Phase.CANCELLED);
            } else if (decision != null) {
                clearDecision();
                transition(Phase.CANCELLED);
                abandon();
            } else if (chooser != null) {
                selected(chooser, null);
            } else if (reading != null) {
                disposeRead();
                transition(Phase.CANCELLED);
            } else if (verification != null) {
                verification.dispose();
                verification = null;
                transition(verificationConflict ? Phase.CONFLICT : Phase.UNKNOWN);
            } else if (writing != null && state.phase() != Phase.UNKNOWN && !verificationConflict) {
                abandon();
                writing.cancelled.set(true);
                if (mutation.outcome() == Resources.Outcome.QUEUED) {
                    mutation.cancel();
                }
                transition(Phase.CANCELLING);
            }
        });
    }

    /**
     * Adopts completed work on the owner thread. The attached editor calls
     * this during update. Standalone callers can call it after advancing
     * resources. This method never waits for a worker.
     */
    public void update() {
        if (closed || chooser == null && reading == null && writing == null && authorized()) {
            return;
        }
        Delivery owner = events.delivery();
        Cause prior = owner.begin(Cause.BINDING);
        try {
            if (!authorized()) {
                if (!blocked()) {
                    retire();
                }
            } else if (chooser != null) {
                chooser.update();
            } else if (reading != null) {
                adoptRead();
            } else if (verification != null) {
                adoptVerification();
            } else if (writing != null && !verificationConflict) {
                adoptWrite();
            }
        } finally {
            owner.end(prior);
        }
    }

    private void retire() {
        if (verification != null) {
            verification.dispose();
            verification = null;
        }
        verificationConflict = false;
        if (writing != null) {
            // A completed result can arrive between resource advancement and
            // the next layout. Retirement never resumes a destructive action.
            if (editor.closed()) {
                abort = null;
            }
            abandon();
            writing.cancelled.set(true);
            mutation.cancel();
            adoptWrite();
        }
        closed = true;
        disposeRead();
        writing = null;
        mutation = null;
        if (chooser != null) {
            chooser.close();
            chooser = null;
        }
        if (decision != null) {
            clearDecision();
        }
        if (abort != null && !editor.closed()) {
            abort.run();
        }
        abort = null;
        continuation = null;
        pending = null;
        bound = null;
        // Retirement leaves the editor visible. Its prior grant must not
        // become an implicit authorization to export the surviving text.
        editor.exportRetired = true;
        editor.files = null;
        transition(Phase.CLOSED);
        if (pickerChanges != null) {
            pickerChanges.retire();
        }
        if (changes != null) {
            changes.release();
        }
    }

    /**
     * Releases the controller and retires its observations. This does not save
     * the editor. A dispatched write may still have an ambiguous outcome.
     *
     * @throws IllegalStateException if another modal blocks the document dialog
     */
    @Override public void close() {
        if (!closed) {
            checkDismissal();
            action(this::retire);
        }
    }
}
