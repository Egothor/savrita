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

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.data.SpillableObjectStore;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Observation.Cause;

/**
 * Browses application-supplied directory listings using an owner-thread {@link Resources} controller.
 * Activating a directory requests its listing. Activating a file passes its
 * opaque key and display name to the application callback. The picker retains
 * the last successfully accepted identity within the original authorization scope.
 */
public class FilePicker implements View {
    /**
     * One entry in a directory listing.
     *
     * @param name nonblank display name of at most 128 UTF-16 units
     * @param key nonblank application-owned identity of at most 128 UTF-16 units
     * @param directory true to navigate on activation
     */
    public record Entry(String name, String key, boolean directory) {
        /**
         * Creates an entry with a display caption and an opaque application key.
         *
         * @param name nonblank display name of at most 128 UTF-16 units
         * @param key nonblank application key of at most 128 UTF-16 units
         * @param directory true to browse the entry instead of selecting a file
         * @throws IllegalArgumentException for a blank or overlong name or key
         * @throws NullPointerException for a null name or key
         */
        public Entry {
            Controls.caption(name);
            Controls.caption(key);
        }
    }

    /**
     * Describes the listing last adopted on the owner thread. A visible stale result cannot be activated
     * while a new generation is pending.
     */
    public enum Status {
        /**
         * No accessible listing. There is no current directory result to activate.
         */
        IDLE,
        /**
         * Waiting for the current request. The current generation has yet to supply its result.
         */
        LOADING,
        /**
         * A nonempty listing is available. Navigation and file activation use the adopted entries.
         */
        READY,
        /**
         * A successful listing contains no entries. An authorized parent can still be available for
         * navigation.
         */
        EMPTY,
        /**
         * A prior result is visible but cannot be activated. The previous generation cannot supply a
         * selection.
         */
        STALE,
        /**
         * The directory service failed. The failure belongs to the current request.
         */
        FAILED,
        /**
         * Retained for compatibility with the earlier fixed-size listing policy.
         */
        TOO_MANY,
        /**
         * The read was cancelled. The cancelled read cannot supply a new selection.
         */
        CANCELLED,
        /**
         * The current generation has usable entries and is still enumerating.
         */
        PARTIAL,
        /**
         * Enumeration exceeded the resource deadline.
         */
        TIMEOUT,
        /**
         * The resource controller could not admit the request or its notification.
         */
        BUSY,
        /**
         * The provider or directory is unavailable.
         */
        UNAVAILABLE,
        /**
         * A captured directory is being filtered or sorted.
         */
        SORTING,
        /**
         * Storage ran out. Known targets remain individually selectable.
         */
        QUOTA
    }

    /**
     * Distinguishes request admission, listing changes and the outcome of file acceptance. Navigation to
     * the parent directory is a request rather than a file selection.
     */
    public enum Kind {
        /**
         * A directory request was admitted. The requested directory may differ from the last adopted
         * directory.
         */
        REQUESTED,
        /**
         * The current directory resolved successfully, including an empty listing. The current generation
         * supplied the listing.
         */
        RESOLVED,
        /**
         * The current request failed or exceeded the entry limit. The failure belongs to the current
         * request.
         */
        FAILED,
        /**
         * The listing status changed. The status describes the resulting lifecycle state.
         */
        LISTING,
        /**
         * The active entry identity changed. Navigation alone does not accept a file.
         */
        HIGHLIGHT,
        /**
         * The file callback returned successfully. The notification follows the application callback.
         */
        SELECTED,
        /**
         * The file callback threw and its exception propagated. The attempted selection did not complete
         * successfully.
         */
        ACCEPT_FAILED,
        /**
         * A nonempty batch was adopted for the current generation.
         */
        PROGRESS,
        /**
         * A pending directory was superseded by navigation or refresh.
         */
        SUPERSEDED,
        /**
         * A new ordering was selected.
         */
        SORT,
        /**
         * The filename filter changed.
         */
        FILTER,
        /**
         * The list or detailed view changed.
         */
        PRESENTATION,
        /**
         * The owner adopted a requested page.
         */
        PAGE
    }

    /**
     * Bounded picker state. Keys are opaque application identities, never derived filesystem paths.
     *
     * @param directory directory key or null outside the original scope
     * @param generation listing request generation
     * @param status last adopted listing state
     * @param highlighted active entry key or null
     * @param committed last accepted file key or null
     * @param committedDirectory directory of the accepted file or null
     */
    public record State(String directory, long generation, Status status, String highlighted,
                        String committed, String committedDirectory) {}

    /**
     * One owner-thread transition, without display names, listing data or failure messages.
     *
     * @param source owning picker
     * @param target node attachment or null when standalone
     * @param kind semantic milestone
     * @param before prior state
     * @param after resulting state
     * @param cause origin
     */
    public record Change(FilePicker source, Observation.Target target, Kind kind,
                         State before, State after, Cause cause) {}

    /**
     * Enumerates a single directory on the resource worker. Publish each
     * discovered entry once on that worker before returning. Use unique,
     * stable opaque keys and check cancellation between blocking operations.
     */
    @FunctionalInterface
    public interface DirectorySource {
        /**
         * Supplies entries in discovery order. Returning normally completes
         * the listing. The consumer is valid only for this invocation.
         *
         * @param directory current opaque directory identity
         * @param context resource deadline and cancellation token
         * @param publish bounded entry sink
         * @throws Exception for provider failure
         */
        void enumerate(String directory, Source.Context context, Consumer<Entry> publish) throws Exception;
    }

    private record Directory(String key, String caption) {}

    /**
     * One row with optional typed filesystem metadata.
     *
     * @param entry stable opaque entry
     * @param size bytes for a file or null
     * @param modified last modification instant or null
     */
    public record Metadata(Entry entry, Long size, Instant modified) {
        /**
         * Creates metadata without deriving directory sizes.
         *
         * @param entry stable opaque entry
         * @param size bytes for a file or null for unknown or directory
         * @param modified last modification instant or null for unknown
         * @throws IllegalArgumentException for negative sizes or a directory size
         */
        public Metadata {
            Objects.requireNonNull(entry);
            if (size != null && (size < 0 || entry.directory())) {
                throw new IllegalArgumentException("Invalid size");
            }
        }
    }

    /**
     * Synchronous worker-side directory adapter with typed metadata.
     */
    @FunctionalInterface
    public interface MetadataSource {
        /**
         * Publishes each entry once with a unique, stable opaque key.
         *
         * @param directory current directory key
         * @param context deadline and cancellation token
         * @param publish worker-local sink, valid only during this call
         * @throws Exception for provider failure
         */
        void enumerate(String directory, Source.Context context, Consumer<Metadata> publish) throws Exception;
    }

    /**
     * The sort attribute.
     */
    public enum Column {
        /**
         * Compare display names.
         */
        NAME,
        /**
         * Compare byte counts.
         */
        SIZE,
        /**
         * Compare instants.
         */
        MODIFIED
    }

    /**
     * The single-column or adaptive table presentation.
     */
    public enum Presentation {
        /**
         * Show names in a single column.
         */
        LIST,
        /**
         * Show a sortable table with space-dependent metadata columns.
         */
        DETAILS
    }

    /**
     * A finite listing policy. The temporary root is a caller-trusted local
     * directory. Null selects the JVM temporary directory for spill-enabled
     * policies. A zero disk quota selects RAM-only storage.
     *
     * @param temporaryDirectory trusted local parent or null
     * @param limits shared capture, run and result budget
     * @param deadline per enumeration, sort or page request, or null for the session read deadline
     */
    public record Options(Path temporaryDirectory, SpillableObjectStore.Limits limits, Duration deadline) {
        /**
         * Checks the supported provisional viewport and deadline bounds.
         *
         * @param temporaryDirectory temporary root or null
         * @param limits storage limits with 1–256 resident records
         * @param deadline positive duration up to one hour or null
         * @throws IllegalArgumentException for invalid limits or deadline
         */
        public Options {
            if (limits.residentRecords() < 1 || limits.residentRecords() > 256
                    || deadline != null && (deadline.isNegative() || deadline.isZero()
                    || deadline.compareTo(Duration.ofHours(1)) > 0)) {
                throw new IllegalArgumentException("Invalid directory policy");
            }
        }

        /**
         * Uses a 256-record provisional window, 16 MiB storage RAM and 1 GiB disk.
         *
         * @return finite policy for ordinary directories
         */
        public static Options defaults() {
            return new Options(null, new SpillableObjectStore.Limits(16 << 20, 2 << 20, 8, 256,
                    65536, 4096, 1L << 30, 32, 16), null);
        }

        int residentRecords() {
            return limits.residentRecords();
        }
    }

    record Order(Column column, boolean descending, String filter) {}

    /**
     * Redacted directory view, independent of the selected target.
     *
     * @param generation current request
     * @param presentation current layout
     * @param column requested ordering
     * @param descending descending order
     * @param filtered whether a filename filter is set
     * @param found discovered entry count
     * @param visible current result count, excluding the parent
     * @param sorted bounded progress counter
     * @param pages requested storage pages
     * @param status listing disposition
     */
    public record Listing(long generation, Presentation presentation, Column column, boolean descending,
                          boolean filtered, int found, int visible, int sorted, int pages, Status status) {}

    /**
     * A bounded semantic transition, with no names or filter text.
     *
     * @param source owning picker
     * @param target attachment or null
     * @param kind operation
     * @param before prior metadata
     * @param after committed metadata
     * @param cause origin of the operation
     */
    public record ListingChange(FilePicker source, Observation.Target target, Kind kind,
                                Listing before, Listing after, Cause cause) {}

    final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Change> changes;
    private final Resources.Read<String, List<Entry>> listing;
    private final Source<String, List<Entry>> source;
    private final Consumer<Entry> accept;
    private final FileDirectory.Provider progressive;
    private final Options options;
    private final ArrayList<FileDirectory.Item> visible = new ArrayList<>();
    private final ArrayList<FileDirectory.Item> provisional = new ArrayList<>();
    private Resources.Read<Integer, FileDirectory.Page> paging;
    private Delivery.Signal<ListingChange> details;
    private Order order = new Order(Column.NAME, false, "");
    private Presentation presentation = Presentation.LIST;
    private int width;
    private int offset;
    private int total;
    private int found;
    private int sorted;
    private int pageReads;
    private int requested = -2;
    private int pageRows;
    private Status pageFailure;
    private boolean sorting;
    private Consumer<Entry> enterDirectory = entry -> {};
    private final Spinner spinner = new Spinner("Loading", () -> loading() || requested != -2, "Ready");
    private FileDirectory batch;
    private Runnable redraw = () -> {};
    private final java.util.ArrayDeque<Directory> parents = new java.util.ArrayDeque<>();
    private Directory directory;
    private Status status = Status.IDLE;
    private Messages messages = UiOptions.DEFAULT.messages();
    private String defaultCaption;

    void messages(Messages messages) {
        this.messages = messages;
        if (defaultCaption != null && directory != null && parents.isEmpty()) {
            directory = new Directory(directory.key(), messages.text(defaultCaption));
        }
    }
    private String committed;
    private String committedDirectory;
    private boolean closed;
    private int index;
    private int top;
    private int rows;
    private final long epoch;
    private final Resources resources;

    /**
     * Opens a bounded listing. The source supplies immutable lists of up to 256 entries.
     *
     * @param resources session controller
     * @param root nonblank directory key of at most 128 UTF-16 units
     * @param source worker-side listing adapter
     * @param accept invoked on the UI thread for a selected file
     * @throws IllegalArgumentException for a blank or overlong directory key
     * @throws NullPointerException for a null controller, directory key, source or callback
     */
    public FilePicker(Resources resources, String root, Source<String, List<Entry>> source, Consumer<Entry> accept) {
        this(resources, root, "Home", source, accept);
        defaultCaption = "picker.home";
    }

    /**
     * Opens a listing with a public caption distinct from the opaque directory key.
     *
     * @param resources session controller
     * @param root application-owned directory identity
     * @param caption nonblank display name of at most 128 UTF-16 units
     * @param source worker-side listing adapter
     * @param accept UI-thread callback for files only
     * @throws IllegalArgumentException for an invalid identity or caption
     * @throws NullPointerException for a null argument
     */
    public FilePicker(Resources resources, String root, String caption, Source<String, List<Entry>> source,
                      Consumer<Entry> accept) {
        this(resources, root, caption, Objects.requireNonNull(source), null, Options.defaults(), accept);
    }

    /**
     * Opens a streamed directory. The first 256 discoveries can appear while
     * enumeration continues. Larger results spill and use indexed pages.
     *
     * @param resources session controller
     * @param root opaque directory identity
     * @param caption display name
     * @param source synchronous worker-side enumeration
     * @param accept owner-thread file callback
     * @return picker with an initial read in progress
     */
    public static FilePicker progressive(Resources resources, String root, String caption,
                                         DirectorySource source, Consumer<Entry> accept) {
        Objects.requireNonNull(source);
        return browse(resources, root, caption, (key, context, publish) ->
                source.enumerate(key, context, entry -> publish.accept(new Metadata(entry, null, null))),
                Options.defaults(), accept);
    }

    /**
     * Opens a streamed directory with typed metadata and an explicit storage policy.
     *
     * @param resources session controller
     * @param root opaque directory key
     * @param caption display name
     * @param source worker-side enumeration
     * @param options finite capture and sorting policy
     * @param accept owner-thread file callback
     * @return picker with an initial read in progress
     */
    public static FilePicker browse(Resources resources, String root, String caption, MetadataSource source,
                                    Options options, Consumer<Entry> accept) {
        Objects.requireNonNull(source);
        return new FilePicker(resources, root, caption, null, (key, context, publish) ->
                source.enumerate(key, context, item -> publish.accept(new FileDirectory.Item(item, "", 0))),
                options, accept);
    }

    static FilePicker documents(Resources resources, String root, FileDirectory.Provider source, Options options,
                                Consumer<Entry> enter, Consumer<Entry> accept) {
        FilePicker picker = new FilePicker(resources, root, "Documents", null, source, options, accept);
        picker.enterDirectory = enter;
        picker.defaultCaption = "files.documents";
        return picker;
    }

    private FilePicker(Resources resources, String root, String caption, Source<String, List<Entry>> source,
                       FileDirectory.Provider progressive, Options options, Consumer<Entry> accept) {
        this.resources = resources;
        this.source = source;
        this.progressive = progressive;
        this.options = Objects.requireNonNull(options);
        this.accept = Objects.requireNonNull(accept);
        directory = new Directory(Controls.caption(root), Controls.caption(caption));
        epoch = resources.epoch();
        listing = resources.resource();
        load(directory);
    }

    /**
     * Returns the number of entries adopted for the current directory,
     * excluding the synthetic parent. A pending listing has no known total.
     *
     * @return adopted entry count
     */
    public int discovered() {
        return current() ? batch == null ? entries().size() : found : 0;
    }

    /**
     * Returns the adopted bounded listing metadata without fetching a page.
     *
     * @return current counts and presentation
     */
    public Listing listing() {
        boolean live = current();
        return new Listing(listing.generation(), presentation, order.column(), order.descending(),
                !order.filter().isEmpty(), discovered(), live ? size() : 0, live ? sorted : 0,
                live ? pageReads : 0, live ? status : Status.IDLE);
    }

    /**
     * Subscribes to listing, ordering, filtering, presentation and page transitions.
     *
     * @param listener owner-thread observer without replay
     * @return scoped removal handle
     * @throws IllegalStateException if closed or called off the owner thread
     */
    public Observation.Subscription observeListing(Consumer<ListingChange> listener) {
        if (closed) {
            throw new IllegalStateException("File picker closed");
        }
        if (details == null) {
            details = events.signal();
        }
        return details.subscribe(listener);
    }

    private Listing priorListing() {
        return details != null && details.active() ? listing() : null;
    }

    private void changed(Listing before, Kind kind) {
        if (before != null && current()) {
            Listing after = listing();
            details.emit(new ListingChange(this, events.target(), kind, before, after, events.cause()),
                    () -> current() && listing.generation() == after.generation());
        }
    }

    /**
     * Switches layout without reloading or changing selection.
     *
     * @param value list or details
     */
    public void presentation(Presentation value) {
        Objects.requireNonNull(value);
        changePresentation(value, Cause.PROGRAMMATIC);
    }

    private void changePresentation(Presentation value, Cause cause) {
        if (current() && value != presentation) {
            Cause prior = events.begin(cause);
            try {
                Listing before = priorListing();
                presentation = value;
                changed(before, Kind.PRESENTATION);
                redraw.run();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Sorts the captured directory, retaining directories before files.
     *
     * @param column typed sort attribute
     * @param descending true for descending order
     */
    public void sort(Column column, boolean descending) {
        reorder(new Order(Objects.requireNonNull(column), descending, order.filter()), Kind.SORT, Cause.PROGRAMMATIC);
    }

    /**
     * Selects a literal, case-sensitive filename substring or a suffix
     * beginning with an asterisk. Directories remain available.
     *
     * @param value empty to clear, otherwise up to 128 UTF-16 units
     * @throws IllegalArgumentException for an overlong filter
     */
    public void filter(String value) {
        if (value.length() > 128) {
            throw new IllegalArgumentException("Filter too long");
        }
        reorder(new Order(order.column(), order.descending(), value), Kind.FILTER, Cause.PROGRAMMATIC);
    }

    boolean admissible() {
        if (!current() || !loading() && !usable() && status != Status.EMPTY) {
            return false;
        }
        Resources.State state = listing.snapshot().state();
        return state == Resources.State.READY
                || state == Resources.State.LOADING && loading();
    }

    boolean listed(String name) {
        return usable() && visible.stream().anyMatch(item -> !item.entry().directory()
                && item.entry().name().equals(name));
    }

    FileDirectory.Item known(String name) {
        for (FileDirectory.Item item : visible) {
            if (item.entry().name().equals(name)) {
                return item;
            }
        }
        return null;
    }

    FileDirectory capture() {
        return batch;
    }

    private boolean loading() {
        return current() && (status == Status.LOADING || status == Status.PARTIAL || status == Status.SORTING);
    }

    private boolean usable() {
        return status == Status.READY || status == Status.PARTIAL || status == Status.QUOTA
                || status == Status.SORTING && !visible.isEmpty();
    }

    Spinner spinner() {
        return spinner;
    }

    @Override public void attach(Invalidation changes) {
        View.super.attach(changes);
        spinner.attach(changes);
        redraw = changes;
        if (batch != null) {
            batch.attach(changes);
        }
    }

    /**
     * Requests a new generation of the current directory. The old listing
     * cannot supply a new selection while its replacement is pending.
     */
    public void refresh() {
        if (current() && !resources.denied()) {
            Cause prior = events.begin(Cause.PROGRAMMATIC);
            try {
                load(directory);
                redraw.run();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Cancels pending enumeration and disables its partial entries.
     * An already settled listing is left intact.
     */
    public void cancel() {
        if (requested != -2 && !loading()) {
            cancelPage();
            redraw.run();
            return;
        }
        if (loading()) {
            Cause prior = events.begin(Cause.PROGRAMMATIC);
            try {
                cancelPage();
                listing.cancel();
                if (batch != null && listing.snapshot().state() == Resources.State.READY) {
                    State before = before();
                    Listing previous = priorListing();
                    batch.retire();
                    status = Status.CANCELLED;
                    transition(before, null);
                    changed(previous, Kind.LISTING);
                } else {
                    adopt();
                }
                redraw.run();
            } finally {
                events.end(prior);
            }
        }
    }

    /**
     * Observes requests, outcomes, highlights and file acceptance on the UI thread.
     * There is no replay. Duplicate registrations are idempotent and detach or close retires them.
     *
     * @param listener non-consuming observer
     * @return scoped registration
     * @throws IllegalStateException if closed or called outside the owner thread
     * @throws NullPointerException if the listener is null
     */
    public Observation.Subscription observe(Consumer<Change> listener) {
        if (closed) {
            throw new IllegalStateException("File picker closed");
        }
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    /**
     * Observes the allocated listing rows after adoption or scrolling.
     * The directory header is excluded. No read is requested by this subscription.
     *
     * @param listener owner-thread observer without replay
     * @return scoped removal handle
     * @throws IllegalStateException if closed or called outside the owner thread
     */
    public Observation.Subscription observeViewport(Consumer<Observation.ListViewportChange> listener) {
        if (closed) {
            throw new IllegalStateException("File picker closed");
        }
        return events.observeViewport(listener, current() ? top : 0, rows, current() ? count() : 0);
    }

    /**
     * Returns the last adopted state without loading entries or invoking the acceptance callback.
     *
     * @return current metadata, with identities cleared after scope loss or closure
     * @throws IllegalStateException outside the owner thread
     */
    public State state() {
        if (!current()) {
            return new State(null, listing.generation(), Status.IDLE, null, null, null);
        }
        String highlight = usable() && index >= 0 && available(index) ? at(index).key() : null;
        return new State(directory.key(), listing.generation(), status, highlight, committed, committedDirectory);
    }

    private boolean current() {
        return !closed && !resources.closed() && resources.epoch() == epoch && !resources.denied();
    }

    private State before() {
        return changes != null && changes.active() ? state() : null;
    }

    private void emit(Kind kind, State before, State after) {
        boolean adoption = kind == Kind.PROGRESS || before.status() != after.status() && after.status() != Status.LOADING;
        changes.emit(new Change(this, events.target(), kind, before, after, events.cause()),
                () -> current() && (!adoption || listing.generation() == after.generation()));
    }

    private void transition(State before, Kind milestone) {
        if (before == null || !current()) {
            return;
        }
        State after = state();
        if (milestone != null) {
            emit(milestone, before, after);
        }
        if (before.status() != after.status()) {
            emit(Kind.LISTING, before, after);
        }
        if (!Objects.equals(before.highlighted(), after.highlighted())) {
            emit(Kind.HIGHLIGHT, before, after);
        }
    }

    private void load(Directory next) {
        State before = before();
        Listing prior = priorListing();
        if (loading() && before != null) {
            emit(Kind.SUPERSEDED, before, before);
        }
        if (batch != null) {
            batch.retire();
            batch = null;
        }
        cancelPage();
        visible.clear();
        provisional.clear();
        pageFailure = null;
        offset = total = found = sorted = pageReads = 0;
        sorting = false;
        directory = next;
        index = first();
        top = 0;
        status = Status.LOADING;
        if (progressive == null) {
            listing.load(next.key(), source);
        } else {
            startCapture(progressive);
        }
        transition(before, Kind.REQUESTED);
        changed(prior, Kind.REQUESTED);
    }

    private void startCapture(FileDirectory.Provider source) {
        FileDirectory capture = new FileDirectory(resources, options, redraw, request(false));
        batch = capture;
        String key = directory.key();
        start((ignored, context) -> capture.capture(source, key, context));
    }

    private void start(Source<String, List<Entry>> task) {
        // A distinct query clears any retained legacy list before capture.
        String query = listing.generation() % 2 == 0 ? "" : "\u0001";
        load(listing, query, task);
    }

    private <Q, T> void load(Resources.Read<Q, T> read, Q query, Source<Q, T> task) {
        if (options.deadline() == null) {
            read.load(query, task);
        } else {
            read.load(query, task, options.deadline());
        }
    }

    private FileDirectory.Request request(boolean keep) {
        String key = keep && index >= 0 && available(index) ? at(index).key() : null;
        int anchor = top + first();
        String firstKey = keep && anchor >= 0 && available(anchor) ? at(anchor).key() : null;
        return new FileDirectory.Request(order, key, firstKey, Math.max(0, index - anchor), rows);
    }

    private void reorder(Order next, Kind kind, Cause cause) {
        if (!current() || next.equals(order)) {
            return;
        }
        Cause prior = events.begin(cause);
        try {
            Listing previous = priorListing();
            State before = before();
            order = next;
            cancelPage();
            if (batch == null && status == Status.READY) {
                captureList(entries());
                status = Status.LOADING;
            } else if (batch != null) {
                batch.request(request(true));
                if (batch.complete() || status == Status.QUOTA) {
                    if (loading() && before != null) {
                        emit(Kind.SUPERSEDED, before, before);
                    }
                    sortCaptured();
                } else if (status == Status.PARTIAL) {
                    preview();
                }
            }
            transition(before, kind);
            changed(previous, kind);
            redraw.run();
        } finally {
            events.end(prior);
        }
    }

    private void captureList(List<Entry> data) {
        startCapture((key, context, publish) -> {
            for (Entry entry : data) {
                publish.accept(new FileDirectory.Item(new Metadata(entry, null, null), "", 0));
            }
        });
    }

    private void sortCaptured() {
        FileDirectory capture = batch;
        pageFailure = null;
        sorting = true;
        sorted = 0;
        status = Status.SORTING;
        start((key, context) -> capture.arrange(context));
    }

    private Status status(Resources.Snapshot<List<Entry>> snapshot) {
        if (pageFailure != null) {
            return pageFailure;
        }
        if (batch != null) {
            if (status == Status.CANCELLED) {
                return Status.CANCELLED;
            }
            return switch (snapshot.state()) {
                case LOADING -> sorting ? Status.SORTING : found == 0 ? Status.LOADING : Status.PARTIAL;
                case READY -> batch.exhausted() ? Status.QUOTA : total == 0 ? Status.EMPTY : Status.READY;
                case FAILED -> switch (snapshot.problem()) {
                    case TIMEOUT -> Status.TIMEOUT;
                    case BUSY -> Status.BUSY;
                    case UNAVAILABLE -> Status.UNAVAILABLE;
                    default -> Status.FAILED;
                };
                case CANCELLED -> Status.CANCELLED;
                case IDLE -> Status.IDLE;
            };
        }
        if (snapshot.stale() && snapshot.state() != Resources.State.LOADING) {
            return Status.STALE;
        }
        return switch (snapshot.state()) {
            case LOADING -> Status.LOADING;
            case FAILED -> Status.FAILED;
            case CANCELLED -> Status.CANCELLED;
            case IDLE -> Status.IDLE;
            case READY -> snapshot.value().isEmpty() ? Status.EMPTY : Status.READY;
        };
    }

    private void adopt() {
        Resources.Snapshot<List<Entry>> snapshot = listing.snapshot();
        if (batch == null && snapshot.state() == Resources.State.READY
                && (snapshot.value().size() > options.residentRecords() || !order.filter().isEmpty()
                    || order.column() != Column.NAME || order.descending())) {
            captureList(snapshot.value());
            return;
        }
        State priorState = before();
        Listing priorDetails = priorListing();
        if (batch != null && loading() && (snapshot.state() == Resources.State.LOADING
                || snapshot.state() == Resources.State.READY)) {
            progress(batch.progress());
            priorState = before();
            priorDetails = priorListing();
            if (snapshot.state() == Resources.State.READY) {
                cancelPage();
                if (!batch.matchesOrder()) {
                    sortCaptured();
                    return;
                }
                if (!batch.matchesRequest()) {
                    FileDirectory capture = batch;
                    start((key, context) -> capture.relocate(context));
                    return;
                }
                install(batch.result());
            }
        }
        Status next = status(snapshot);
        if (next != status) {
            State before = priorState;
            Listing previous = priorDetails;
            status = next;
            if (batch == null) {
                index = next == Status.READY ? 0 : first();
            } else if (!loading() && next != Status.READY && next != Status.EMPTY && next != Status.QUOTA) {
                batch.retire();
            }
            Kind milestone = switch (next) {
                case READY, EMPTY -> Kind.RESOLVED;
                case QUOTA, FAILED, TOO_MANY, TIMEOUT, BUSY, UNAVAILABLE -> Kind.FAILED;
                case STALE -> snapshot.state() == Resources.State.FAILED ? Kind.FAILED : null;
                default -> null;
            };
            transition(before, milestone);
            changed(previous, milestone == null ? Kind.LISTING : milestone);
        }
        adoptPage();
    }

    private void progress(FileDirectory.Progress progress) {
        if (found == progress.found() && sorted == progress.sorted() && sorting == progress.sorting()) {
            return;
        }
        State before = before();
        Listing previous = priorListing();
        found = progress.found();
        sorted = progress.sorted();
        if (!progress.prefix().isEmpty()) {
            provisional.addAll(progress.prefix());
            preview();
        }
        if (order.filter().isEmpty() && !progress.sorting()) {
            total = found;
        }
        if (found > 0 && !sorting && status == Status.LOADING) {
            status = Status.PARTIAL;
        }
        sorting = progress.sorting();
        transition(before, Kind.PROGRESS);
        changed(previous, Kind.PROGRESS);
    }

    private void preview() {
        String key = index >= 0 && available(index) ? at(index).key() : null;
        visible.clear();
        offset = 0;
        index = first();
        for (FileDirectory.Item item : provisional) {
            if (FileDirectory.matches(item, order)) {
                if (item.entry().key().equals(key)) {
                    index = visible.size();
                }
                visible.add(item);
            }
        }
        total = visible.size();
        if (index < 0 && total > 0) {
            index = 0;
        }
    }

    private void install(FileDirectory.Page page) {
        visible.clear();
        visible.addAll(page.items());
        offset = page.start();
        total = page.count();
        pageReads = batch.pages();
        index = total == 0 ? first() : page.selected();
        top = page.top();
        sorting = false;
    }

    private void cancelPage() {
        if (paging != null) {
            paging.cancel();
        }
        requested = -2;
    }

    private void page(int next, int firstRow) {
        if (paging == null) {
            try {
                paging = resources.resource();
            } catch (IllegalStateException busy) {
                pageFailure = Status.BUSY;
                redraw.run();
                return;
            }
        }
        requested = next;
        pageRows = rows;
        FileDirectory capture = batch;
        int height = rows;
        load(paging, next, (key, context) -> capture.fetch(key, firstRow, height, context));
        redraw.run();
    }

    private void adoptPage() {
        if (requested == -2) {
            return;
        }
        Resources.Snapshot<FileDirectory.Page> snapshot = paging.snapshot();
        if (snapshot.state() == Resources.State.LOADING) {
            return;
        }
        State before = before();
        Listing previous = priorListing();
        requested = -2;
        if (snapshot.state() == Resources.State.READY) {
            install(snapshot.value());
            if (status == Status.PARTIAL) {
                total = found;
                batch.request(request(true));
            }
            transition(before, Kind.PAGE);
            changed(previous, Kind.PAGE);
        } else {
            pageFailure = snapshot.problem() == Resources.Problem.TIMEOUT ? Status.TIMEOUT
                    : snapshot.problem() == Resources.Problem.BUSY ? Status.BUSY : Status.UNAVAILABLE;
            status = pageFailure;
            transition(before, Kind.FAILED);
            changed(previous, Kind.FAILED);
        }
    }

    private int first() {
        return parents.isEmpty() ? 0 : -1;
    }

    private int count() {
        return size() - first();
    }

    private int size() {
        return batch == null ? entries().size() : total;
    }

    private boolean pageable() {
        return batch != null && (status == Status.READY || status == Status.PARTIAL
                && order.filter().isEmpty() && !batch.complete());
    }

    long inflatedBlocks() {
        return batch == null ? 0 : batch.reads();
    }

    private boolean available(int position) {
        return batch == null ? position < entries().size()
                : position >= offset && position - offset < visible.size();
    }

    private Entry at(int position) {
        return batch == null ? entries().get(position) : visible.get(position - offset).entry();
    }

    private List<Entry> entries() {
        List<Entry> data = listing.snapshot().value();
        return data == null ? List.of() : data;
    }

    /**
     * Fits the current listing to the viewport and clears navigation after a scope change.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(Rect box) {
        width = box.width();
        rows = Math.min(192, Math.max(0, box.height() - headerRows()));
        if (!current()) {
            if (batch != null) {
                batch.retire();
            }
            visible.clear();
            provisional.clear();
            cancelPage();
            parents.clear();
            directory = null;
            committed = null;
            committedDirectory = null;
            status = Status.IDLE;
            index = 0;
            top = 0;
            return;
        }
        if (loading() || requested != -2 || status != status(listing.snapshot())) {
            Cause prior = events.begin(Cause.BINDING);
            try {
                adopt();
            } finally {
                events.end(prior);
            }
        }
        // The clipped allocation may contain only the directory header.
        int position = index - first();
        top = rows == 0 ? position : Math.clamp(top, Math.max(0, position - rows + 1), position);
        int start = Math.max(0, top + first());
        int end = Math.min(size(), top + first() + rows);
        if (pageable() && end > start && index >= 0
                && (!available(start) || !available(end - 1)) && (requested == -2 || pageRows != rows)) {
            page(requested == -2 ? index : requested, start);
        }
        if (events.observingViewport() && current()) {
            long generation = listing.generation();
            events.viewport(top, rows, count(), () -> current() && generation == listing.generation());
        }
    }

    /**
     * Draws the directory status and exposed entries from the current snapshot.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override public void paint(Canvas canvas) {
        if (!current()) {
            canvas.text(0, (canvas.legacy() ? "  " : "- ") + messages.text("picker.IDLE"));
            return;
        }
        int count = discovered();
        String label = switch (status) {
            case READY, EMPTY -> messages.format("picker.count", count);
            case TOO_MANY -> progressive == null ? messages.text("picker.limit")
                    : messages.format("picker.limited", count);
            case LOADING, PARTIAL -> messages.format("picker.partial", count);
            case SORTING -> messages.format("picker.sorting", count);
            case QUOTA -> messages.format("picker.quota", count);
            case FAILED, TIMEOUT, BUSY, UNAVAILABLE, CANCELLED -> progressive == null
                    ? messages.text("picker." + status.name())
                    : messages.format("picker.status", count, messages.text("picker." + status.name()));
            default -> messages.text("picker." + status.name());
        };
        if (status == Status.READY && !order.filter().isEmpty()) {
            label = messages.format("picker.filtered", size(), count);
        }
        String activity = loading() || requested != -2 ? spinner.glyph(canvas) + " " : "";
        if (canvas.legacy()) {
            canvas.text(0, activity + (directory == null ? "" : directory.key()) + "  " + label);
        } else {
            header(canvas, activity, label);
        }
        if (headerRows() == 2) {
            headings(canvas);
        }
        for (int i = 0; i < rows && top + i < count(); i++) {
            int lineNumber = i + headerRows();
            if (!canvas.visible(lineNumber, 0, canvas.box().width())) {
                continue;
            }
            int sourceIndex = top + i + first();
            boolean active = sourceIndex == index && (sourceIndex < 0 || usable());
            if (sourceIndex < 0) {
                parentRow(canvas, lineNumber, active);
                continue;
            }
            if (!available(sourceIndex)) {
                continue;
            }
            Entry entry = at(sourceIndex);
            if (canvas.legacy()) {
                View.Canvas line = canvas.strip(lineNumber, 0, canvas.box().width(), "record", active ? "focus" : "");
                line.text(0, (!usable() ? "-" : active ? ">" : " ") + (entry.directory() ? "/ " : "  ") + displayName(entry));
            } else {
                entry(canvas, lineNumber, entry, active, sourceIndex);
            }
        }
    }

    private int headerRows() {
        return presentation == Presentation.DETAILS ? 2 : 1;
    }

    private int sizeColumn() {
        return width >= 64 ? 20 : width >= 32 ? 12 : 0;
    }

    private int dateColumn() {
        return width >= 55 ? 21 : 0;
    }

    private int nameColumn() {
        return width - sizeColumn() - dateColumn();
    }

    private Columns columns() {
        return new Columns(3).header(0, messages.text("picker.name")).header(1, messages.text("picker.size")).header(2, messages.text("picker.modified"))
                .right(1, true).sort(order.column().ordinal(),
                    order.descending() ? Columns.Direction.DESCENDING : Columns.Direction.ASCENDING);
    }

    private void headings(Canvas canvas) {
        View.Canvas line = canvas.strip(1, 0, width, "header", "");
        Columns columns = columns();
        columns.draw(line, 0, nameColumn(), 0, columns.caption(0), true);
        columns.draw(line, nameColumn(), sizeColumn(), 1, columns.caption(1), true);
        columns.draw(line, width - dateColumn() + 1, dateColumn() - 1, 2, columns.caption(2), true);
    }

    private void metadata(Canvas line, int index) {
        Metadata item = batch == null ? null : visible.get(index - offset).metadata();
        Columns columns = columns();
        String size = item == null || item.size() == null ? "?" : Long.toString(item.size());
        String modified = item == null || item.modified() == null ? "?"
                : java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                        .withZone(java.time.ZoneOffset.UTC).format(item.modified());
        if (size.length() > sizeColumn()) {
            size = line.ascii() ? "..." : "…";
        }
        columns.draw(line, nameColumn(), sizeColumn(), 1, size, false);
        columns.draw(line, width - dateColumn() + 1, dateColumn() - 1, 2, modified, false);
    }

    private static String displayName(Entry item) {
        return item.name().replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
    }

    private void parentRow(Canvas canvas, int row, boolean active) {
        boolean disabled = canvas.disabled() || resources.denied();
        String state = disabled ? "disabled" : active && canvas.focused() ? "focus" : "";
        String role = canvas.legacy() ? "record" : canvas.monochrome() ? "optionPreview monoFocus" : "optionPreview";
        View.Canvas line = canvas.strip(row, 0, canvas.box().width(), role, state);
        String mark = disabled ? "-" : active && canvas.focused() ? canvas.glyph(Role.FOCUS) : " ";
        line.text(0, mark + " " + canvas.glyph(Role.PARENT) + " ..  " + messages.text("picker.parent"));
    }

    private void header(Canvas canvas, String activity, String label) {
        boolean disabled = canvas.disabled() || status == Status.IDLE;
        StringBuilder text = new StringBuilder(disabled ? "- " : activity);
        text.append(directory.caption()).append("  ").append(status == Status.EMPTY ? messages.text("suggestion.empty") : label);
        if (!parents.isEmpty()) {
            text.append("  ");
            for (Directory parent : parents) {
                text.append(parent.caption()).append(" ").append(canvas.glyph(Role.NEXT)).append(" ");
            }
            text.append(directory.caption());
        }
        canvas.strip(0, 0, canvas.box().width(), "header", disabled ? "disabled" : "").text(0, text.toString());
    }

    private void entry(Canvas canvas, int row, Entry item, boolean active, int sourceIndex) {
        boolean disabled = canvas.disabled() || !usable();
        boolean selected = !item.directory() && item.key().equals(committed) && directory.key().equals(committedDirectory);
        boolean focused = active && canvas.focused();
        String state = disabled ? "disabled" : selected ? focused ? "focus selected" : "selected" : focused ? "focus" : "";
        String role = active && !selected && !disabled ? "optionPreview" : "option";
        if (canvas.monochrome()) {
            role += " monoFocus";
        }
        View.Canvas line = canvas.strip(row, 0, canvas.box().width(), role, state);
        String mark = disabled ? "-" : focused ? canvas.glyph(Role.FOCUS) : " ";
        String selection = selected ? canvas.glyph(Role.COMMITTED) : active ? canvas.glyph(Role.PREVIEW) : " ";
        String type = canvas.glyph(item.directory() ? Role.DIRECTORY : Role.FILE);
        String text = mark + selection + " " + type + " " + displayName(item);
        if (presentation == Presentation.DETAILS) {
            line.text(0, 0, nameColumn(), text);
            metadata(line, sourceIndex);
        } else {
            line.text(0, text);
        }
    }

    /**
     * Navigates the listing, opens a directory or passes a selected file to the callback.
     *
     * @param input focused keyboard or text event
     * @return true if the event was handled
     */
    @Override public boolean handle(Input input) {
        if (!input.standard()) {
            return false;
        }
        if (!current() || resources.denied()) {
            return false;
        }
        // A successful acceptance can dismiss this dialog and detach the picker.
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.KEYBOARD);
        try {
            if (input.key() == Key.ENTER && requested != -2) {
                return false;
            }
            adopt();
            if (input.key() == Key.TEXT && shortcut(input.text())) {
                return true;
            }
            if (!parents.isEmpty() && (input.key() == Key.BACKSPACE
                    || input.key() == Key.ENTER && index < 0 && status != Status.LOADING)) {
                return ascend();
            }
            if (!usable() || !admissible()) {
                return false;
            }
            int size = size();
            int next = switch (input.key()) {
                case UP -> Math.max(first(), index - 1);
                case DOWN -> Math.min(size - 1, index + 1);
                case PAGE_UP -> Math.max(first(), index - rows);
                case PAGE_DOWN -> Math.min(size - 1, index + rows);
                case HOME -> first();
                case END -> size - 1;
                default -> -2;
            };
            if (next >= first()) {
                if (next >= 0 && !available(next)) {
                    if (pageable()) {
                        page(next, Math.max(0, next - rows + 1));
                        return true;
                    }
                    return false;
                }
                cancelPage();
                top = Math.min(top, Math.max(0, count() - rows));
                highlight(next);
                return true;
            }
            return input.key() == Key.ENTER && index >= 0 && available(index) && activate();
        } finally {
            owner.end(prior);
        }
    }

    private boolean shortcut(String text) {
        if (text.equals("d")) {
            changePresentation(presentation == Presentation.LIST ? Presentation.DETAILS : Presentation.LIST, Cause.KEYBOARD);
            return true;
        }
        Column column = switch (text) {
            case "n" -> Column.NAME;
            case "s" -> Column.SIZE;
            case "m" -> Column.MODIFIED;
            default -> null;
        };
        if (column == null) {
            return false;
        }
        toggle(column, Cause.KEYBOARD);
        return true;
    }

    private void toggle(Column column, Cause cause) {
        reorder(new Order(column, order.column() == column && !order.descending(), order.filter()), Kind.SORT, cause);
    }

    private boolean ascend() {
        load(parents.removeLast());
        return true;
    }

    private void highlight(int next) {
        if (index != next) {
            State before = before();
            index = next;
            if (batch != null && loading()) {
                batch.request(request(true));
            }
            transition(before, null);
        }
    }

    private boolean activate() {
        if (batch != null && loading()) {
            batch.request(request(true));
        }
        Entry item = at(index);
        if (item.directory()) {
            if (parents.size() >= 16) {
                return false;
            }
            enterDirectory.accept(item);
            parents.addLast(directory);
            load(new Directory(item.key(), item.name()));
            return true;
        }
        String parent = directory.key();
        try {
            accept.accept(item);
        } catch (RuntimeException failure) {
            State failed = before();
            if (failed != null && current()) {
                emit(Kind.ACCEPT_FAILED, failed, failed);
            }
            throw failure;
        }
        if (current()) {
            State before = before();
            committed = item.key();
            committedDirectory = parent;
            if (before != null) {
                emit(Kind.SELECTED, before, state());
            }
        }
        return true;
    }

    /**
     * Activates an entry in the visible listing below the status header.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the entry was activated
     */
    @Override public boolean hit(int row, int column) {
        if (current() && row == 1 && headerRows() == 2 && column >= 0 && column < width) {
            toggle(column < nameColumn() ? Column.NAME : column < width - dateColumn()
                    ? Column.SIZE : Column.MODIFIED, Cause.POINTER);
            return true;
        }
        if (!current() || resources.denied() || row < headerRows() || row >= rows + headerRows() || row - headerRows() >= count() - top) {
            return false;
        }
        // A successful acceptance can dismiss this dialog and detach the picker.
        Delivery owner = events.delivery();
        Cause prior = events.begin(Cause.POINTER);
        try {
            int target = top + row - headerRows() + first();
            if (target >= 0 && !available(target)) {
                return false;
            }
            Entry clicked = target < 0 ? null : at(target);
            adopt();
            if (target < 0) {
                highlight(target);
                return ascend();
            }
            if (!usable() || !admissible()) {
                return false;
            }
            int position = target;
            if (!available(position) || !at(position).equals(clicked)) {
                position = -1;
                for (int i = 0; i < visible.size(); i++) {
                    if (visible.get(i).entry().equals(clicked)) {
                        position = offset + i;
                        break;
                    }
                }
            }
            if (position < 0) {
                return false;
            }
            highlight(position);
            return activate();
        } finally {
            owner.end(prior);
        }
    }

    /**
     * Disposes the listing resource owned by this chooser.
     * The chooser gives up its current resource handle.
     */
    @Override public void close() {
        listing.dispose();
        closed = true;
        if (batch != null) {
            batch.retire();
        }
        visible.clear();
        provisional.clear();
        if (paging != null) {
            paging.dispose();
        }
        spinner.close();
        redraw = () -> {};
        parents.clear();
        directory = null;
        committed = null;
        committedDirectory = null;
        events.detach();
    }
}
