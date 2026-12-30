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
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.Observation.Cause;
import org.egothor.savrita.ui.ViewerPages.Page;
import org.egothor.savrita.ui.ViewerPages.Request;
import org.egothor.savrita.ui.ViewerPages.Version;

/**
 * Read-only plain text and log view with one bounded page. File requests
 * run through the supplied session resources. A page is adopted during
 * update, never during paint or observer registration.
 */
public final class DocumentViewer extends DocumentSurface {
    /**
     * Read disposition. A partial page contains at least one limited preview.
     */
    public enum Read {
        /**
         * A request is outstanding.
         */
        PENDING,
        /**
         * Complete resident lines are available.
         */
        READY,
        /**
         * The source has no logical lines.
         */
        EMPTY,
        /**
         * At least one line exceeds the preview limit.
         */
        PARTIAL,
        /**
         * The source or authorization changed.
         */
        STALE,
        /**
         * The requested position is outside the known source.
         */
        UNAVAILABLE,
        /**
         * The read failed.
         */
        FAILED,
        /**
         * The request was cancelled.
         */
        CANCELLED,
        /**
         * The view has released its source.
         */
        CLOSED
    }

    /**
     * Disposition of the most recent literal search.
     */
    public enum Search {
        /**
         * No search is active.
         */
        NONE,
        /**
         * The traversal has started.
         */
        PENDING,
        /**
         * A complete logical match was selected.
         */
        MATCH,
        /**
         * The requested interval was exhausted.
         */
        MISS,
        /**
         * The request exceeds a supported search boundary.
         */
        UNSUPPORTED,
        /**
         * The request was cancelled.
         */
        CANCELLED,
        /**
         * The source failed or became stale.
         */
        FAILED
    }

    /**
     * Explicit log mode. Manual navigation pauses active following.
     */
    public enum Follow {
        /**
         * Ordinary reading.
         */
        OFF,
        /**
         * Explicit tail refresh.
         */
        ON,
        /**
         * Manual navigation has suspended tail refresh.
         */
        PAUSED
    }

    /**
     * Identifies the operation behind a viewer transition.
     */
    public enum Kind {
        /**
         * Normal page demand or seek.
         */
        READ,
        /**
         * Literal search and result navigation.
         */
        SEARCH,
        /**
         * Follow, pause, resume or disable.
         */
        FOLLOW,
        /**
         * Explicit refresh of the current view.
         */
        REFRESH,
        /**
         * File size increased without evidence of replacement.
         */
        GROWTH,
        /**
         * File size decreased.
         */
        TRUNCATED,
        /**
         * File identity or modification changed.
         */
        REPLACED,
        /**
         * Explicit traversal progress.
         */
        PROGRESS,
        /**
         * The source or its authorization was retired.
         */
        STALE
    }

    /**
     * Bounded source state. The total is unknown until a stream reaches its end.
     *
     * @param read read disposition
     * @param search search disposition
     * @param follow follow mode
     * @param generation current source generation
     * @param first zero-based first resident line
     * @param lines number of resident lines
     * @param total known logical count or minus one
     * @param progress completed visits within the current traversal
     * @param bytes bytes read by the most recently completed request
     * @param visits logical lines visited by that request
     * @param requests cumulative page and traversal demand
     * @param retained resident page payload in UTF-16 units
     */
    public record State(Read read, Search search, Follow follow, long generation, long first,
                        int lines, long total, long progress, long bytes, long visits,
                        long requests, int retained) {}

    /**
     * Immutable viewer transition with no source content or path.
     *
     * @param source owning view
     * @param target attachment identity, null before attachment
     * @param kind operation
     * @param cause origin of the transition
     * @param before previous source state
     * @param after committed source state
     */
    public record Change(DocumentViewer source, Observation.Target target, Kind kind,
                         Cause cause, State before, State after) {}

    private ViewerPages pages;
    private final Resources resources;
    private final Resources.Read<Request, Page> read;
    private final long epoch;
    private Delivery.Signal<Change> changes;
    private Read status = Read.PENDING;
    private Search search = Search.NONE;
    private Follow follow = Follow.OFF;
    private long generation = 1;
    private long requests;
    private long progress;
    private long bytes;
    private long visits;
    private long total;
    private int retained;
    private Page page;
    private Version version;
    private Request pending;
    private Kind operation;

    /**
     * Creates a synchronous viewer for immutable text of at most 1 Mi UTF-16 units.
     * LF and CRLF delimit logical lines. An initial BOM is omitted from display.
     *
     * @param text local plain text
     */
    public DocumentViewer(String text) {
        this(new ViewerPages(text), null);
    }

    /**
     * Sets the optional line-local presentation strategy. The default is plain.
     * A change of identity requests repaint without changing navigation,
     * source data or observer state. Closed views ignore the request.
     *
     * @param highlighter prompt, pure UI callback for complete visible logical
     *        lines before wrapping and tab expansion, or null for plain text.
     *        Invalid results and runtime failures leave the line plain.
     * @throws IllegalStateException for a call outside the owner thread
     */
    public void highlight(SyntaxHighlighter highlighter) {
        setHighlighter(highlighter);
    }

    /**
     * Creates a synchronous indexed viewer. The supplier must return one immutable
     * logical line per index, without line delimiters, and must never block.
     * Each supplied line is limited to 16,384 UTF-16 units.
     *
     * @param total number of logical lines
     * @param source bounded local line supplier
     */
    public DocumentViewer(long total, LongFunction<String> source) {
        this(new ViewerPages(total, source), null);
    }

    /**
     * Opens a local file under its own parent directory. The caller grants
     * access to that directory. File access is deferred to the resource worker.
     *
     * @param resources session resource controller
     * @param file local UTF-8 file
     */
    public DocumentViewer(Resources resources, Path file) {
        this(resources, file.toAbsolutePath().normalize().getParent(), file);
    }

    /**
     * Opens a local regular file in a trusted directory. Worker validation
     * rejects symlinks. The directory must be protected from hostile renames.
     *
     * @param resources session resource controller
     * @param root authorized directory
     * @param file local UTF-8 file under the root
     */
    public DocumentViewer(Resources resources, Path root, Path file) {
        this(new ViewerPages(root, file), Objects.requireNonNull(resources));
    }

    private DocumentViewer(ViewerPages source, Resources owner) {
        pages = source;
        resources = owner;
        read = owner == null ? null : owner.resource();
        epoch = owner == null ? 0 : owner.epoch();
        total = pages.total();
        request(new Request(0, 0, 0, 0, 0, null, false, false, null), Kind.READ);
    }

    /**
     * Observes committed read, search and follow transitions without replay.
     * Navigation and layout are available through the inherited surface channel.
     *
     * @param listener owner-thread consumer
     * @return scoped removal handle
     */
    public Observation.Subscription observeViewer(Consumer<Change> listener) {
        if (!live()) {
            throw new IllegalStateException("Viewer retired");
        }
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    boolean live() {
        events.delivery().check();
        return !closed() && (resources == null || !resources.closed() && resources.epoch() == epoch && !resources.denied());
    }

    /**
     * Reads source metadata without issuing a request.
     *
     * @return current or retired source state
     */
    public State state() {
        if (!live()) {
            return new State(closed() ? Read.CLOSED : Read.STALE, Search.NONE, Follow.OFF,
                    generation, 0, 0, -1, 0, 0, 0, requests, 0);
        }
        return snapshot();
    }

    private State snapshot() {
        return new State(status, search, follow, generation, firstLine(), page == null ? 0 : page.lines().size(),
                total, progress, bytes, visits, requests, retained);
    }

    private State before() {
        return changes != null && changes.active() ? snapshot() : null;
    }

    private void emit(Kind kind, State previous) {
        if (previous != null) {
            changes.emit(new Change(this, events.target(), kind, events.cause(), previous, snapshot()),
                    () -> kind == Kind.STALE || live());
        }
        String result = switch (kind) {
            case SEARCH -> search.name();
            case FOLLOW -> follow.name();
            default -> status.name();
        };
        notifyChange(kind.name(), result, generation, progress);
    }

    @Override boolean exposed() {
        return live();
    }

    @Override long generation() {
        return generation;
    }

    @Override int lines() {
        return page == null ? 1 : page.lines().size();
    }

    @Override String line(int index) {
        return page == null ? "" : page.lines().get(index).text();
    }

    @Override long firstLine() {
        return page == null ? 0 : page.first();
    }

    @Override boolean canSelectAll() {
        return page != null && super.canSelectAll();
    }

    @Override boolean complete(int index) {
        return live() && page != null && page.lines().get(index).complete();
    }

    @Override String encoding() {
        return "UTF-8 LF/CRLF";
    }

    @Override String status() {
        if (!live()) {
            return events.messages.text("viewer.STALE");
        }
        String mode = follow == Follow.OFF ? "" : " " + events.messages.text("viewer." + follow.name());
        String result = search == Search.NONE ? "" : " " + events.messages.text("viewer." + search.name());
        String count = total < 0 ? "?" : Long.toString(total);
        return events.messages.text("viewer." + status.name()) + " /" + count + mode + result + (pending == null ? "" : " " + progress);
    }

    private void clearPage() {
        page = null;
        row = 0;
        column = 0;
        top = 0;
        left = 0;
        anchorRow = 0;
        anchorColumn = 0;
        retained = 0;
    }

    private void request(Request next, Kind kind) {
        State previous = before();
        pending = next;
        operation = kind;
        status = Read.PENDING;
        search = kind == Kind.SEARCH ? Search.PENDING : Search.NONE;
        progress = 0;
        requests++;
        emit(kind, previous);
        if (read == null) {
            try {
                adopt(pages.read(next, () -> false, ignored -> {}));
            } catch (IOException | RuntimeException failure) {
                failed();
            }
            return;
        }
        ViewerPages source = pages;
        long token = requests;
        read.load(next, (query, context) -> {
            try {
                Page result = source.read(query, context::cancelled,
                        count -> resources.post(() -> report(token, count)));
                return Source.Work.direct(CompletableFuture.completedFuture(result));
            } catch (IOException | SecurityException failure) {
                throw new Source.Failure(Resources.Problem.INVALID_RESPONSE, failure);
            }
        });
        changed();
    }

    private void report(long token, long count) {
        if (live() && requests == token && pending != null) {
            Cause prior = events.begin(Cause.BINDING);
            try {
                State previous = before();
                progress = count;
                emit(Kind.PROGRESS, previous);
                changed();
            } finally {
                events.end(prior);
            }
        }
    }

    private void failed() {
        State previous = before();
        pending = null;
        status = Read.FAILED;
        search = operation == Kind.SEARCH ? Search.FAILED : Search.NONE;
        clearPage();
        generation++;
        total = -1;
        follow = follow == Follow.ON ? Follow.PAUSED : follow;
        emit(operation, previous);
        changed();
    }

    private Kind difference(Version next) {
        if (version == null || version.equals(next)) {
            return operation;
        }
        if (!Objects.equals(version.key(), next.key())) {
            return Kind.REPLACED;
        }
        if (next.size() < version.size()) {
            return Kind.TRUNCATED;
        }
        return next.size() > version.size() ? Kind.GROWTH : Kind.REPLACED;
    }

    private void adopt(Page result) {
        State previous = before();
        Request request = pending;
        pending = null;
        Kind kind = difference(result.version());
        if (kind != operation || result.first() < 0) {
            generation++;
            clearPage();
            total = -1;
        }
        version = result.version();
        progress = result.visits();
        visits = result.visits();
        bytes = result.bytes();
        if (result.first() < 0) {
            status = Read.STALE;
            search = operation == Kind.SEARCH ? Search.FAILED : Search.NONE;
            follow = follow == Follow.ON ? Follow.PAUSED : follow;
        } else if (operation == Kind.SEARCH && (result.hit() < 0 || result.limited())) {
            search = result.limited() ? Search.UNSUPPORTED : Search.MISS;
            status = pageStatus();
            if (result.total() >= 0) {
                total = result.total();
            }
        } else if (result.lines().isEmpty() && result.total() > 0) {
            status = page == null ? Read.STALE : Read.UNAVAILABLE;
            total = result.total();
        } else {
            clearPage();
            if (!result.lines().isEmpty()) {
                page = result;
                retained = page.lines().stream().mapToInt(line -> line.text().length()).sum();
                if (request.tail()) {
                    row = lines() - 1;
                    column = line(row).length();
                } else if (request.query() != null) {
                    search = Search.MATCH;
                    column = result.hit() + request.query().length();
                    anchorColumn = result.hit();
                } else {
                    row = Math.toIntExact(request.origin() - result.first());
                    if (request.column() < 0) {
                        column = line(row).length();
                    }
                }
                anchorRow = row;
                if (search != Search.MATCH) {
                    anchorColumn = column;
                }
            }
            if (result.total() >= 0 || kind != operation) {
                total = result.total();
            }
            status = pageStatus();
        }
        changed();
        emit(kind, previous);
        if (kind != operation) {
            emit(operation, previous);
        }
    }

    private Read pageStatus() {
        if (page == null) {
            return Read.EMPTY;
        }
        return page.lines().stream().allMatch(ViewerPages.Line::complete) ? Read.READY : Read.PARTIAL;
    }

    /**
     * Adopts the latest visible generation and reconciles the viewport.
     * Retired work cannot restore content after a scope change.
     *
     * @param box clipped cell allocation
     */
    @Override public void update(Rect box) {
        if (!closed()) {
            Cause prior = events.begin(Cause.BINDING);
            try {
                if (!live() && pages != null) {
                    State previous = before();
                    dispose();
                    status = Read.STALE;
                    generation++;
                    emit(Kind.STALE, previous);
                } else if (pending != null && read != null) {
                    Resources.Snapshot<Page> snapshot = read.snapshot();
                    switch (snapshot.state()) {
                        case READY -> adopt(snapshot.value());
                        case FAILED, IDLE -> failed();
                        case CANCELLED -> cancelled(true);
                        case LOADING -> {
                            // Wait for owner-side resource admission.
                        }
                    }
                }
            } finally {
                events.end(prior);
            }
        }
        super.update(box);
    }

    private void cancelled(boolean pause) {
        State previous = before();
        pending = null;
        status = Read.CANCELLED;
        search = operation == Kind.SEARCH ? Search.CANCELLED : Search.NONE;
        if (pause && follow == Follow.ON) {
            follow = Follow.PAUSED;
        }
        emit(operation, previous);
        changed();
    }

    /**
     * Cancels pending work without changing the resident page. An already
     * committed result is left intact.
     */
    public void cancel() {
        if (live() && pending != null) {
            Cause prior = events.begin(Cause.PROGRAMMATIC);
            try {
                read.cancel();
                cancelled(true);
            } finally {
                events.end(prior);
            }
        }
    }

    @Override void navigated() {
        if (pending != null && read != null) {
            cancel();
        }
        if (follow == Follow.ON) {
            State previous = before();
            follow = Follow.PAUSED;
            emit(Kind.FOLLOW, previous);
        }
    }

    @Override void acrossLine(int direction) {
        movePage(direction, true);
    }

    @Override void moved(int direction) {
        movePage(direction, false);
    }

    private void movePage(int direction, boolean horizontal) {
        if (page != null && live()) {
            long target = direction < 0 ? page.first() - 1 : page.end();
            if (target >= 0 && (total < 0 || target < total)) {
                seek(target, direction < 0, horizontal && direction < 0);
            }
        }
    }

    private void seek(long line, boolean previous, boolean end) {
        long target = previous ? Math.max(0, line - ViewerPages.ROWS + 1) : line;
        boolean forward = page != null && page.offset() >= 0 && target >= page.end();
        long start = pages.indexed() ? target : forward ? page.end() : 0;
        long offset = forward ? page.offset() : 0;
        request(new Request(start, offset, target, line, end ? -1 : 0, null, false, false, version), Kind.READ);
    }

    /**
     * Moves to an absolute logical line. A stream may require a cancellable
     * traversal to reach an uncached position.
     *
     * @param line zero-based logical line
     */
    @Override public void jump(long line) {
        if (!live()) {
            return;
        }
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            navigated();
            if (line < 0 || total >= 0 && line >= total) {
                State previous = before();
                status = Read.UNAVAILABLE;
                emit(Kind.READ, previous);
                changed();
            } else if (page != null && line >= page.first() && line < page.end()) {
                if (status == Read.UNAVAILABLE) {
                    State previous = before();
                    status = pageStatus();
                    emit(Kind.READ, previous);
                }
                int index = Math.toIntExact(line - page.first());
                select(index, 0, index, 0);
            } else {
                seek(line, false, false);
            }
        } finally {
            events.end(prior);
        }
    }

    /**
     * Searches complete logical lines without wraparound. A query crossing a
     * newline or a partial preview is unsupported. Indexed sources limit a
     * synchronous traversal to 4096 candidate lines.
     *
     * @param query literal of one to 256 UTF-16 units
     * @param backwards search before the current selection
     * @return true when the request was admitted
     */
    @Override public boolean search(String query, boolean backwards) {
        if (!live()) {
            return false;
        }
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            navigated();
            if (query == null || query.isEmpty() || query.length() > 256 || query.indexOf('\n') >= 0
                    || query.indexOf('\r') >= 0 || page == null) {
                State previous = before();
                search = Search.UNSUPPORTED;
                emit(Kind.SEARCH, previous);
                changed();
                return false;
            }
            boolean anchor = backwards == (compare(anchorRow, anchorColumn, row, column) < 0);
            long origin = firstLine() + (anchor ? anchorRow : row);
            int position = anchor ? anchorColumn : column;
            long target = backwards ? 0 : origin;
            if (backwards && pages.indexed()) {
                target = Math.max(0, origin - ViewerPages.SEARCH_LIMIT + 1);
            }
            long start = pages.indexed() ? target : 0;
            request(new Request(start, 0, target, origin, position, query, backwards, false, version),
                    Kind.SEARCH);
            return true;
        } finally {
            events.end(prior);
        }
    }

    /**
     * Enables or resumes tail mode, or disables it. Tail mode uses explicit
     * refresh requests and never starts a polling loop.
     *
     * @param enabled true to go to the tail
     */
    public void follow(boolean enabled) {
        if (!live() || enabled && follow == Follow.ON || !enabled && follow == Follow.OFF) {
            return;
        }
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            cancel();
            State previous = before();
            follow = enabled ? Follow.ON : Follow.OFF;
            emit(Kind.FOLLOW, previous);
            if (enabled) {
                refresh();
            } else {
                changed();
            }
        } finally {
            events.end(prior);
        }
    }

    /**
     * Rechecks source identity and size. Following requests the current tail.
     * A paused or ordinary view requests its current first line again.
     */
    public void refresh() {
        if (!live()) {
            return;
        }
        Cause prior = events.begin(Cause.PROGRAMMATIC);
        try {
            boolean tail = follow == Follow.ON;
            if (pending != null) {
                // Superseding a tail read does not pause the follower.
                read.cancel();
                cancelled(false);
            }
            long target = tail ? 0 : firstLine();
            if (tail && pages.indexed()) {
                target = Math.max(0, total - ViewerPages.ROWS);
            }
            long start = pages.indexed() ? target : 0;
            request(new Request(start, 0, target, target, 0, null, false, tail, null), Kind.REFRESH);
        } finally {
            events.end(prior);
        }
    }

    @Override void dispose() {
        if (read != null) {
            read.dispose();
        }
        pages = null;
        pending = null;
        version = null;
        clearPage();
        status = Read.CLOSED;
        follow = Follow.OFF;
        search = Search.NONE;
        total = -1;
    }
}
