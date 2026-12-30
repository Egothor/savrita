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

import java.time.Duration;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;
import org.egothor.savrita.data.Source.Context;
import org.egothor.savrita.data.Source.Work;

/**
 * Coordinates session reads, page leases and mutations on the creating UI thread.
 *
 * <p>Only {@link #post(Runnable)} and {@link #closed()} are safe to call from other threads.
 * A source runs on a worker. Each call to {@link #advance()} processes available completions
 * and expired requests, then runs at most one posted update. A cancelled request can still
 * occupy capacity until the source signals local termination.
 *
 * <p>Close the controller on its owner thread when the session ends. Closing invalidates
 * selections and releases subscriptions without waiting for outstanding adapters.
 */
public final class Resources implements AutoCloseable {
    private static final java.util.logging.Logger LOG = java.util.logging.Logger.getLogger(Resources.class.getName());
    private static final int ACTIVE = 2;
    private static final int PENDING = 4;
    private static final int READS = 8;
    private static final int GUARDS = 4;
    private static final int POSTS = 16;

    /**
     * Describes the status of a read as presented to the UI.
     * An empty collection is a successful result in state {@link #READY}.
     */
    public enum State {
        /**
         * The resource has no current query or retained result.
         * This is the initial state and the state after a scope change clears the read.
         */
        IDLE,
        /**
         * The read is queued or running.
         * A previous value for the same query remains visible and is marked stale.
         */
        LOADING,
        /**
         * The resource holds the result of a successful read or direct binding.
         * An empty domain value is valid in this state.
         */
        READY,
        /**
         * The read failed with a category available from {@link Snapshot#problem()}.
         * A retained value for the same query is stale.
         */
        FAILED,
        /**
         * The owner cancelled the read.
         * A prior value for the same query may remain visible until the next binding.
         */
        CANCELLED
    }

    /**
     * Classifies failures for presentation by the UI.
     * Only the category is exposed, keeping exception messages and remote bodies private.
     */
    public enum Problem {
        /**
         * The request reached its deadline.
         * Time spent waiting for a worker counts toward the deadline.
         */
        TIMEOUT,
        /**
         * The source could not reach the service or the service was unavailable.
         * Use this category for transport failures that leave the service result unavailable.
         */
        UNAVAILABLE,
        /**
         * The service requires authentication.
         * The controller clears retained data and denies further reads in the current scope.
         */
        UNAUTHORIZED,
        /**
         * The service refused access to the requested data or operation.
         * The controller invalidates the current scope and clears retained data.
         */
        FORBIDDEN,
        /**
         * The service rejected the request as invalid.
         * The adapter may use this category when a query violates the service contract.
         */
        INVALID_REQUEST,
        /**
         * The service returned an absent or malformed result.
         * An inconsistent page or a null result can produce this category.
         */
        INVALID_RESPONSE,
        /**
         * An unexpected adapter failure prevented completion.
         * The controller reports this category when it cannot classify an exception.
         */
        INTERNAL,
        /**
         * The controller could not admit the request.
         * Both the active dispatch slots and the pending queue were full.
         */
        BUSY,
        /**
         * The request was cancelled logically.
         * Local work may still occupy a dispatch slot until its termination signal arrives.
         */
        CANCELLED
    }

    /**
     * Describes the progress or outcome of an operation on a selected key.
     * An ambiguous outcome requires explicit reconciliation before a retry.
     */
    public enum Outcome {
        /**
         * The controller admitted the operation and queued it for dispatch.
         * Cancelling it now prevents the source from receiving the operation.
         */
        QUEUED,
        /**
         * The controller dispatched the operation to a worker.
         * A cancellation after dispatch can leave the result unknown.
         */
        RUNNING,
        /**
         * The source or application confirmed that the operation succeeded.
         * The controller can release the guard for this operation.
         */
        SUCCEEDED,
        /**
         * The source or application confirmed that the operation failed.
         * Use this outcome only when the failure is authoritative.
         */
        FAILED,
        /**
         * The operation was cancelled while still queued.
         * The source never received the operation.
         */
        CANCELLED_BEFORE_DISPATCH,
        /**
         * The service confirmed cancellation of an operation.
         * This outcome requires authoritative confirmation after dispatch.
         */
        CONFIRMED_CANCELLED,
        /**
         * The dispatched operation may have taken effect.
         * Reconcile its outcome before retrying the same operation on the same key.
         */
        UNKNOWN,
        /**
         * The controller refused a duplicate operation or exhausted its capacity.
         * The refused operation did not start.
         */
        BUSY
    }

    /**
     * Captures the value and status of a read at one point in the owner event loop.
     *
     * @param state current state
     * @param value current or retained value, null when absent
     * @param problem safe failure category, null outside FAILED
     * @param lastSuccessNanos monotonic success stamp, meaningful when value is present
     * @param <T> immutable value type
     */
    public record Snapshot<T>(State state, T value, Problem problem, long lastSuccessNanos) {
        /**
         * Identifies a retained value that predates the current read.
         *
         * @return true when a value is present and the state is other than READY
         */
        public boolean stale() {
            return value != null && state != State.READY;
        }
    }

    /**
     * Current session accounting. Each active dispatch owns exactly one completion slot.
     *
     * @param active dispatched work including abandoned local work
     * @param pending queued requests
     * @param timers live logical deadlines
     * @param posts queued external updates
     * @param guards active and unresolved mutations
     * @param transitions cumulative terminal presentation transitions of admitted requests
     */
    public record Metrics(int active, int pending, int timers, int posts, int guards, long transitions) {}

    private final Thread owner = Thread.currentThread();
    private volatile Runnable wakeup = () -> {};
    private final LongSupplier clock;
    private final long readTimeout;
    private final long actionTimeout;
    // Admission in dispatch() bounds live jobs independently of the executor.
    private final ExecutorService workers = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("savrita-data-", 0).factory());
    private final List<Read<?, ?>> reads = new ArrayList<>();
    private final List<Release> releases = new ArrayList<>();
    private final ArrayDeque<Release> retiring = new ArrayDeque<>();
    private boolean releasing;
    private final List<PageSlot> pages = new ArrayList<>();
    private long epoch;
    private long capacity;
    private long admittedPages;
    private long validatedEntries;
    private long comparisons;
    private final ArrayDeque<Job<?>> pending = new ArrayDeque<>();
    private final List<Job<?>> active = new ArrayList<>();
    private final ArrayBlockingQueue<Runnable> posts = new ArrayBlockingQueue<>(POSTS);
    private final HashMap<Guard, Mutation> guards = new HashMap<>();
    private String scope;
    private boolean denied;
    private volatile boolean closed;
    private Metrics finalMetrics;
    private long nextId;
    private long pageGeneration;
    private long transitions;
    private long revision;

    /**
     * Creates an owner-bound controller with independent 3 s read and 5 s action limits.
     *
     * @param scope trusted immutable authorization identity, 1–128 UTF-16 units
     * @throws IllegalArgumentException for an invalid identity
     * @throws NullPointerException if the authorization scope is null
     */
    public Resources(String scope) {
        this(scope, System::nanoTime, Duration.ofSeconds(3).toNanos(), Duration.ofSeconds(5).toNanos());
    }

    Resources(String scope, LongSupplier clock, long readTimeout, long actionTimeout) {
        this.scope = identity(scope);
        this.clock = clock;
        this.readTimeout = readTimeout;
        this.actionTimeout = actionTimeout;
        if (readTimeout <= 0 || actionTimeout <= 0) {
            throw new IllegalArgumentException("Invalid deadline");
        }
    }

    private static String identity(String text) {
        if (text.isEmpty() || text.length() > 128) {
            throw new IllegalArgumentException("Invalid identity");
        }
        return text;
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("UI thread required");
        }
    }

    private void requireOpen() {
        checkOwner();
        if (closed) {
            throw new IllegalStateException("Session closed");
        }
    }

    private void requireAccess() {
        requireOpen();
        if (denied) {
            throw new IllegalStateException("Access denied");
        }
    }

    /**
     * Allocates one of eight scalar resources.
     *
     * @param <Q> immutable query type
     * @param <T> immutable value type
     * @return an idle read that occupies one scalar slot until disposed or the controller closes
     * @throws IllegalStateException if closed, all eight scalar slots are occupied or called off the owner thread
     */
    public <Q, T> Read<Q, T> resource() {
        requireOpen();
        if (reads.size() - pages.size() == READS) {
            throw new IllegalStateException("Resource limit");
        }
        Read<Q, T> read = new Read<Q, T>();
        reads.add(read);
        return read;
    }

    /**
     * Changes the authorization identity, clearing data and selections and abandoning
     * pending work. A denied identity needs an explicit new authorization identity.
     *
     * @param identity trusted new scope
     * @throws IllegalArgumentException for an invalid identity
     * @throws IllegalStateException if closed or called off the owner thread
     * @throws NullPointerException if the new identity is null
     */
    public void scope(String identity) {
        requireOpen();
        if (!scope.equals(identity(identity))) {
            invalidate();
            scope = identity;
            denied = false;
        }
    }

    /**
     * Reserves a worker cleanup for a temporary resource owned by this scope.
     * Closing the handle, changing scope or ending the session submits the
     * cleanup once. At most eight reservations, including unfinished cleanups,
     * share one serial drain on the existing worker executor.
     *
     * @param action worker-side release operation
     * @return owner-thread handle or null if cleanup admission is exhausted
     * @throws IllegalStateException if access is unavailable or the caller is not the owner
     */
    public Release releaseOnRetirement(Runnable action) {
        requireAccess();
        synchronized (retiring) {
            if (releases.size() == READS) {
                return null;
            }
            Release release = new Release(Objects.requireNonNull(action));
            releases.add(release);
            return release;
        }
    }

    /**
     * Single-use worker cleanup reservation.
     */
    public final class Release implements AutoCloseable {
        private final Runnable action;
        private boolean queued;

        private Release(Runnable action) {
            this.action = action;
        }

        /**
         * Enqueues cleanup without waiting for any worker or filesystem operation.
         */
        @Override public void close() {
            checkOwner();
            synchronized (retiring) {
                if (!queued) {
                    queued = true;
                    retiring.addLast(this);
                    if (!releasing) {
                        releasing = true;
                        workers.execute(Resources.this::drainReleases);
                    }
                }
            }
        }
    }

    private void drainReleases() {
        for (;;) {
            Release next;
            synchronized (retiring) {
                next = retiring.pollFirst();
                if (next == null) {
                    releasing = false;
                    return;
                }
            }
            try {
                next.action.run();
            } catch (RuntimeException failure) {
                LOG.warning(() -> "Resource release failed: " + failure.getClass().getName());
            } finally {
                synchronized (retiring) {
                    releases.remove(next);
                }
            }
        }
    }

    private void invalidate() {
        synchronized (retiring) {
            for (Release release : releases) {
                release.close();
            }
        }
        epoch++;
        capacity++;
        for (Read<?, ?> read : reads) {
            read.clear();
        }
        for (PageSlot page : pages) {
            reads.remove(page.read);
        }
        pages.clear();
        for (Mutation mutation : List.copyOf(guards.values())) {
            if (mutation.guard.scope.equals(scope)) {
                mutation.cancel();
            }
        }
        List<Runnable> discarded = new ArrayList<>();
        synchronized (posts) {
            posts.drainTo(discarded);
        }
        for (Runnable update : discarded) {
            if (update instanceof QueuedUpdate queued) {
                queued.discarded();
            }
        }
        revision++;
    }

    /**
     * A queued update with a cancellation notification on the owner thread.
     * Implementations must release their pending state without invoking application code.
     */
    public interface QueuedUpdate extends Runnable {
        /**
         * Releases pending state when a scope change or close discards the queued update.
         * The controller invokes this callback on the owner thread instead of {@link #run()}.
         */
        void discarded();
    }

    /**
     * Checks whether the controller has stopped accepting work.
     * This method may be called from any thread.
     *
     * @return true after the controller starts closing
     */
    public boolean closed() {
        return closed;
    }

    /**
     * Offers a short, nonblocking owner-thread update. External callers must
     * revalidate their target at execution and never capture unbounded payloads.
     *
     * @param update callback to run on the UI loop
     * @return true if queued, or false if the controller is closed or all 16 slots are occupied
     * @throws NullPointerException if the controller is open and the update is null
     */
    public boolean post(Runnable update) {
        synchronized (posts) {
            if (closed || !posts.offer(update)) {
                return false;
            }
        }
        wakeup.run();
        return true;
    }

    /**
     * Installs a nonblocking, thread-safe wakeup signal for the owner event loop.
     * The signal must return normally and may run on a worker or posting thread.
     *
     * @param signal notification callback
     * @throws IllegalStateException when closed or called off the owner
     * @throws NullPointerException for a null signal
     */
    public void wakeup(Runnable signal) {
        requireOpen();
        wakeup = Objects.requireNonNull(signal);
    }

    /**
     * Finds the earliest live deadline or immediate queued work.
     *
     * @return nanoseconds until the next turn, or Long.MAX_VALUE when idle
     * @throws IllegalStateException when closed or called off the owner
     */
    public long nextWaitNanos() {
        requireOpen();
        if (!posts.isEmpty()) {
            return 0;
        }
        long wait = Long.MAX_VALUE;
        for (Job<?> job : active) {
            if (job.finished) {
                if (job.returned && job.terminated) {
                    return 0;
                }
            } else {
                if (job.response != null) {
                    return 0;
                }
                wait = Math.min(wait, job.context.remainingNanos());
            }
        }
        for (Job<?> job : pending) {
            wait = Math.min(wait, job.context.remainingNanos());
        }
        return wait;
    }

    /**
     * Reports controller activity.
     *
     * @return current counts, including capacity still charged to abandoned work,
     *         or the final snapshot captured on close
     * @throws IllegalStateException if called outside the owner thread
     */
    public Metrics metrics() {
        checkOwner();
        if (finalMetrics != null) {
            return finalMetrics;
        }
        int timers = pending.size();
        for (Job<?> job : active) {
            if (!job.finished) {
                timers++;
            }
        }
        return new Metrics(active.size(), pending.size(), timers, posts.size(), guards.size(), transitions);
    }

    /**
     * Distinguishes data transitions from posted local drawing requests.
     *
     * @return current data revision on the owner thread
     * @throws IllegalStateException if called outside the owner thread
     */
    public long revision() {
        checkOwner();
        return revision;
    }

    /**
     * Processes deadlines, completions and one external update on the owner.
     *
     * @return true when the view needs repainting
     * @throws IllegalStateException when closed or called off the owner
     */
    public boolean advance() {
        requireOpen();
        long before = revision;
        for (Job<?> job : List.copyOf(active)) {
            job.accept();
            if (job.returned && job.terminated && job.finished) {
                active.remove(job);
                if (job.page != null) {
                    capacity++;
                    revision++;
                }
            }
        }
        for (Job<?> job : List.copyOf(pending)) {
            if (job.context.remainingNanos() == 0) {
                job.finish(null, Problem.TIMEOUT);
            }
        }
        dispatch();
        Runnable update = posts.poll();
        if (update != null) {
            update.run();
        }
        return update != null || revision != before;
    }

    private void dispatch() {
        while (!closed && active.size() < ACTIVE && !pending.isEmpty()) {
            Job<?> job = pending.removeFirst();
            if (job.context.remainingNanos() == 0) {
                job.finish(null, Problem.TIMEOUT);
            } else {
                active.add(job);
                job.started.run();
                workers.execute(job);
            }
        }
    }

    private <Q, T> Job<T> submit(Q query, Source<Q, T> source, long generation, long timeout,
                                  Runnable started, BiConsumer<T, Problem> callback) {
        if (active.size() == ACTIVE && pending.size() == PENDING) {
            callback.accept(null, Problem.BUSY);
            return null;
        }
        Source.Context context = new Context(++nextId, generation, scope, clock.getAsLong() + timeout, clock);
        Job<T> job = new Job<T>(context, () -> source.load(query, context), started, callback);
        pending.addLast(job);
        dispatch();
        return job;
    }

    private record Response<T>(T value, Throwable error) {}

    /**
     * Holds the completion signals for one charged slot.
     * Only the owner thread updates the logical state and controller lists.
     */
    private final class Job<T> implements Runnable {
        private PageSlot page;
        private final Context context;
        private final java.util.concurrent.Callable<Work<T>> invoke;
        private final Runnable started;
        private final BiConsumer<T, Problem> callback;
        private volatile Response<T> response;
        private volatile boolean terminated;
        private volatile boolean returned;
        private boolean finished;

        Job(Context context, java.util.concurrent.Callable<Work<T>> invoke,
            Runnable started, BiConsumer<T, Problem> callback) {
            this.context = context;
            this.invoke = invoke;
            this.started = started;
            this.callback = callback;
        }

        @Override
        public void run() {
            try {
                if (context.cancelled()) {
                    response = new Response<>(null, new CancellationException());
                    terminated = true;
                    return;
                }
                Work<T> work;
                try {
                    work = Objects.requireNonNull(invoke.call());
                } catch (Throwable failure) {
                    response = new Response<>(null, failure);
                    terminated = true;
                    return;
                }
                // A retained future must not keep an abandoned job alive.
                WeakReference<Job<T>> reference = new WeakReference<>(this);
                work.result().whenComplete((value, error) -> {
                    Job<T> job = reference.get();
                    if (job != null) {
                        job.completeResult(value, error);
                    }
                });
                work.termination().whenComplete((ignored, error) -> {
                    Job<T> job = reference.get();
                    if (job != null) {
                        job.completeTermination(error);
                    }
                });
            } finally {
                returned = true;
                wakeup.run();
            }
        }

        private void completeResult(T value, Throwable error) {
            response = new Response<>(value, unwrap(error));
            wakeup.run();
        }

        private void completeTermination(Throwable error) {
            if (!(unwrap(error) instanceof CancellationException)) {
                terminated = true;
                wakeup.run();
            }
        }

        void accept() {
            Response<T> result = response;
            if (result != null && result.error instanceof Error fatal) {
                throw fatal;
            }
            if (finished) {
                return;
            }
            if (context.remainingNanos() == 0) {
                finish(null, Problem.TIMEOUT);
            } else if (result != null) {
                if (result.error instanceof Source.Failure failure) {
                    finish(null, failure.problem);
                } else if (result.error != null) {
                    // Provider messages may contain request credentials or remote bodies.
                    LOG.warning(() -> "Unexpected resource provider failure " + result.error.getClass().getName()
                            + " at " + java.util.Arrays.toString(result.error.getStackTrace()));
                    finish(null, Problem.INTERNAL);
                } else {
                    finish(result.value, result.value == null ? Problem.INVALID_RESPONSE : null);
                }
            }
        }

        void finish(T value, Problem problem) {
            if (!finished) {
                finished = true;
                context.cancelled = problem == Problem.CANCELLED || problem == Problem.TIMEOUT;
                pending.remove(this);
                transitions++;
                revision++;
                callback.accept(value, problem);
            }
        }
    }

    private static Throwable unwrap(Throwable failure) {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException)
                && failure.getCause() != null) {
            failure = failure.getCause();
        }
        return failure;
    }

    private boolean accessFailure(Problem problem) {
        if (problem == Problem.UNAUTHORIZED || problem == Problem.FORBIDDEN) {
            denied = true;
            invalidate();
            return true;
        }
        return false;
    }

    /**
     * One scalar resource with a selected target in its current generation.
     *
     * @param <Q> immutable query type
     * @param <T> immutable value type
     */
    public final class Read<Q, T> {
        private Snapshot<T> snapshot = new Snapshot<>(State.IDLE, null, null, 0);
        private Q query;
        private long generation;
        private Job<T> current;
        private Target selected;
        private PageSlot page;

        private Read() {}

        private void live() {
            requireAccess();
            if (!reads.contains(this)) {
                throw new IllegalStateException("Disposed resource");
            }
        }

        /**
         * Reads the latest presentation state.
         *
         * @return the current snapshot, cleared on disposal or scope change
         * @throws IllegalStateException if called outside the owner thread
         */
        public Snapshot<T> snapshot() {
            checkOwner();
            return snapshot;
        }

        /**
         * Identifies the current read generation, including superseding requests.
         *
         * @return generation of the resource, matching the context supplied to its source
         * @throws IllegalStateException for a call outside the owner thread
         */
        public long generation() {
            checkOwner();
            return generation;
        }

        private void clear() {
            abandon();
            if (page != null) {
                page.keys = java.util.Map.of();
            }
            query = null;
            snapshot = new Snapshot<>(State.IDLE, null, null, 0);
        }

        private void abandon() {
            if (current != null) {
                current.finish(null, Problem.CANCELLED);
            }
            selected = null;
            generation++;
        }

        /**
         * Rebinds directly without a worker, queue slot or future.
         *
         * @param query immutable query
         * @param value non-null immutable value, including domain-defined empty values
         * @throws IllegalStateException for a disposed, closed or denied resource or a call off the owner thread
         * @throws NullPointerException for absent parameters
         */
        public void bind(Q query, T value) {
            live();
            Objects.requireNonNull(query);
            Objects.requireNonNull(value);
            abandon();
            this.query = query;
            ready(value);
        }

        private void ready(T value) {
            snapshot = new Snapshot<>(State.READY, value, null, clock.getAsLong());
            revision++;
        }

        /**
         * Supersedes any previous request. Only an equal query retains a prior value.
         *
         * @param query immutable query
         * @param source bounded worker-side adapter
         * @throws IllegalStateException for a disposed, closed or denied resource or a call off the owner thread
         * @throws NullPointerException for absent parameters
         */
        public void load(Q query, Source<Q, T> source) {
            loadFor(query, source, readTimeout);
        }

        /**
         * Starts a read with an explicit finite deadline without changing
         * admission capacity or other reads' deadlines.
         *
         * @param query immutable query
         * @param source bounded worker-side adapter
         * @param timeout positive duration of at most one hour
         * @throws IllegalArgumentException if the duration is outside that interval
         * @throws IllegalStateException if the read is unavailable or the caller is not the owner
         */
        public void load(Q query, Source<Q, T> source, Duration timeout) {
            if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofHours(1)) > 0) {
                throw new IllegalArgumentException("Invalid read deadline");
            }
            loadFor(query, source, timeout.toNanos());
        }

        private void loadFor(Q query, Source<Q, T> source, long deadline) {
            live();
            Objects.requireNonNull(query);
            Objects.requireNonNull(source);
            abandon();
            boolean retain = query.equals(this.query);
            this.query = query;
            snapshot = new Snapshot<>(State.LOADING, retain ? snapshot.value : null, null,
                    retain ? snapshot.lastSuccessNanos : 0);
            if (page != null) {
                page.generation = ++pageGeneration;
            }
            revision++;
            long expected = generation;
            current = submit(query, source, expected, deadline, () -> {}, (value, problem) -> {
                if (generation != expected) {
                    return;
                }
                current = null;
                if (problem == null && page != null && !page.validate((PageSource.Page) value)) {
                    problem = Problem.INVALID_RESPONSE;
                }
                if (problem == null) {
                    ready(value);
                } else if (problem == Problem.CANCELLED) {
                    snapshot = new Snapshot<>(State.CANCELLED, snapshot.value, null, snapshot.lastSuccessNanos);
                } else {
                    accessFailure(problem);
                    snapshot = new Snapshot<>(State.FAILED, snapshot.value, problem, snapshot.lastSuccessNanos);
                }
            });
            if (current != null) {
                current.page = page;
            }
        }

        /**
         * Abandons a pending read, retaining its same-query value if present.
         *
         * @throws IllegalStateException if called outside the owner thread
         */
        public void cancel() {
            checkOwner();
            if (current != null) {
                current.finish(null, Problem.CANCELLED);
            }
        }

        /**
         * Invalidates the generation and frees the scalar slot, without releasing unfinished work.
         *
         * @throws IllegalStateException if called outside the owner thread
         */
        public void dispose() {
            checkOwner();
            if (reads.remove(this)) {
                clear();
                revision++;
            }
        }

        /**
         * Selects an immutable operation target from the visible value. Rebinding or
         * choosing a different target invalidates the previous selection.
         *
         * @param key stable domain key, 1–128 UTF-16 units
         * @param operation stable action ID, 1–128 UTF-16 units
         * @return selection valid only for this resource and generation
         * @throws IllegalStateException if the resource is disposed, closed, denied or has no
         *         visible value, or if called outside the owner thread
         * @throws IllegalArgumentException for invalid identifiers
         * @throws NullPointerException if the key or operation ID is null
         */
        public Target select(String key, String operation) {
            live();
            if (snapshot.value == null) {
                throw new IllegalStateException("No selection available");
            }
            selected = new Target(this, new Guard(scope, identity(operation), identity(key)));
            return selected;
        }
    }

    /**
     * Checks access to the current scope.
     *
     * @return whether the current identity has lost access
     * @throws IllegalStateException if called outside the owner thread
     */
    public boolean denied() {
        checkOwner();
        return denied;
    }

    /**
     * Identifies the current authorization scope.
     *
     * @return identity generation, incremented on scope change, denial and close
     * @throws IllegalStateException if called outside the owner thread
     */
    public long epoch() {
        checkOwner();
        return epoch;
    }

    /**
     * Tracks releases of page capacity.
     *
     * @return release generation for retrying blocked viewport demand
     * @throws IllegalStateException if called outside the owner thread
     */
    public long capacity() {
        checkOwner();
        return capacity;
    }

    /**
     * Page budget accounting. Slots include pending, ready and failed reads.
     * Extra charges cover abandoned jobs and refreshes retaining a previous value.
     *
     * @param charged total reservations including extra charges
     * @param retained pages with a value
     * @param entries retained row count
     * @param stale retained stale pages
     * @param active running page jobs including abandoned work
     * @param pending queued page jobs
     * @param admitted cumulative successful page admissions
     * @param validated cumulative row checks
     * @param comparisons cross-page duplicate checks
     */
    public record PageMetrics(int charged, int retained, int entries, int stale, int active,
                              int pending, long admitted, long validated, long comparisons) {}

    /**
     * Reports page storage and work.
     *
     * @return current counts and cumulative validation work on the owner thread
     * @throws IllegalStateException if called outside the owner thread
     */
    public PageMetrics pageMetrics() {
        checkOwner();
        int retained = 0;
        int entries = 0;
        int stale = 0;
        int running = 0;
        int queued = 0;
        int charged = pages.size();
        for (PageSlot slot : pages) {
            Snapshot<PageSource.Page> snapshot = slot.read.snapshot;
            if (snapshot.value != null) {
                retained++;
                entries += snapshot.value.entries().size();
                if (snapshot.stale()) {
                    stale++;
                }
            }
        }
        for (Job<?> job : active) {
            if (job.page != null) {
                running++;
                if (!pages.contains(job.page) || job.page.read.snapshot.value != null
                        && (!job.finished || job.response == null
                        || job.response.value != job.page.read.snapshot.value)) {
                    charged++;
                }
            }
        }
        for (Job<?> job : pending) {
            if (job.page != null) {
                queued++;
                if (job.page.read.snapshot.value != null) {
                    charged++;
                }
            }
        }
        return new PageMetrics(charged, retained, entries, stale, running, queued,
                admittedPages, validatedEntries, comparisons);
    }

    /**
     * Acquires a shared page by source identity and exact request. Six reservations
     * cover all collections, including refresh buffers and abandoned work.
     *
     * @param source bounded adapter with stable capabilities
     * @param request immutable page demand
     * @return a lease the caller must close, or null if capacity or unfinished work blocks admission
     * @throws IllegalStateException if closed, denied or called off the owner thread
     * @throws IllegalArgumentException on unsupported position
     * @throws NullPointerException if the source or request is null
     */
    public PageLease page(PageSource source, PageSource.Request request) {
        requireAccess();
        PageSource.Capabilities caps = source.capabilities();
        if (caps.indexed() ? request.cursor() != null : request.offset() != 0) {
            throw new IllegalArgumentException("Unsupported position");
        }
        for (PageSlot slot : pages) {
            if (slot.matches(source, request)) {
                return new PageLease(slot);
            }
        }
        if (pageMetrics().charged >= 6 || outstanding(source, request)) {
            return null;
        }
        PageSlot slot = new PageSlot(source, request);
        pages.add(slot);
        reads.add(slot.read);
        slot.read.load(request, source);
        return new PageLease(slot);
    }

    private boolean outstanding(PageSource source, PageSource.Request request) {
        for (Job<?> job : active) {
            if (job.page != null && job.page.matches(source, request)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Represents one subscription to a shared page on the owner thread.
     * Close the lease to release demand. The last subscriber releases the page.
     */
    public final class PageLease implements AutoCloseable {
        private PageSlot slot;

        private PageLease(PageSlot slot) {
            this.slot = slot;
            slot.users++;
        }

        /**
         * Looks up a key using the index built during admission.
         *
         * @param key domain identity
         * @return the zero-based index within this page, or -1 if the key or page is unavailable
         * @throws IllegalStateException if called outside the owner thread
         */
        public int index(String key) {
            checkOwner();
            return slot == null || slot.read.snapshot.value == null ? -1 : slot.keys.getOrDefault(key, -1);
        }

        /**
         * Reads the latest page presentation state.
         *
         * @return current page or cleared snapshot after identity invalidation
         * @throws IllegalStateException on a closed lease or a call from outside the owner thread
         */
        public Snapshot<PageSource.Page> snapshot() {
            if (slot == null) {
                throw new IllegalStateException("Closed page lease");
            }
            return slot.read.snapshot();
        }

        /**
         * Distinguishes requests even after releasing and reacquiring the same page.
         *
         * @return session-local page request identity, shared by leases of this page
         * @throws IllegalStateException for a closed lease or a call outside the owner thread
         */
        public long generation() {
            checkOwner();
            if (slot == null) {
                throw new IllegalStateException("Closed page lease");
            }
            return slot.generation;
        }

        /**
         * Starts a refresh or retry if the previous job has terminated and capacity permits.
         *
         * @return whether the reload was started
         * @throws IllegalStateException if called outside the owner thread
         */
        public boolean reload() {
            return reload(false);
        }

        /**
         * Explicitly reloads a page. An opt-in replacement may discard its old
         * value when the session cannot reserve a second payload for refresh.
         *
         * @param replaceOnFull allow discarding this page at the budget ceiling
         * @return true if started, false if unavailable, already running or blocked
         * @throws IllegalStateException if called outside the owner thread
         */
        public boolean reload(boolean replaceOnFull) {
            checkOwner();
            if (slot == null || !pages.contains(slot) || slot.read.current != null
                    || outstanding(slot.source, slot.request) || active.size() == ACTIVE && pending.size() == PENDING) {
                return false;
            }
            if (slot.read.snapshot.value != null && pageMetrics().charged >= 6) {
                if (!replaceOnFull) {
                    return false;
                }
                slot.read.clear();
            }
            slot.read.load(slot.request, slot.source);
            return true;
        }

        /**
         * Captures a target from the current page.
         *
         * @param key visible domain identity
         * @param operation operation identity
         * @return guarded target
         * @throws IllegalStateException if the key is unavailable or the caller is off the owner thread
         * @throws IllegalArgumentException if the operation ID is empty or exceeds 128 UTF-16 units
         * @throws NullPointerException if the operation ID is null for an available key
         */
        public Target select(String key, String operation) {
            checkOwner();
            if (index(key) < 0) {
                throw new IllegalStateException("Unavailable page key");
            }
            return slot.read.select(key, operation);
        }

        /**
         * Releases this subscription, abandoning work when the last user leaves.
         *
         * @throws IllegalStateException if called outside the owner thread
         */
        @Override public void close() {
            checkOwner();
            if (slot != null && --slot.users == 0 && pages.remove(slot)) {
                slot.read.dispose();
                capacity++;
            }
            slot = null;
        }
    }

    private final class PageSlot {
        final PageSource source;
        final PageSource.Request request;
        final Read<PageSource.Request, PageSource.Page> read = new Read<>();
        long generation;
        int users;
        java.util.Map<String, Integer> keys = java.util.Map.of();

        PageSlot(PageSource source, PageSource.Request request) {
            this.source = source;
            this.request = request;
            read.page = this;
        }

        boolean matches(PageSource candidate, PageSource.Request demand) {
            return source == candidate && request.equals(demand);
        }

        boolean validate(PageSource.Page page) {
            PageSource.Capabilities caps = source.capabilities();
            int size = page.entries().size();
            long total = page.total().orElse(-1);
            if (size > request.limit() || caps.knownTotal() && page.total().isEmpty()
                    || page.total().isPresent() && total < size) {
                return false;
            }
            if (caps.indexed()) {
                if (page.next() != null || page.previous() != null
                        || total >= 0 && (request.offset() > total
                        || size != Math.min(request.limit(), total - request.offset()))) {
                    return false;
                }
            } else if (page.previous() != null && (!caps.previous() || request.cursor() == null)
                    || page.next() != null && (size == 0 || total == size)
                    || request.cursor() == null && page.next() == null && total >= 0 && total != size
                    || request.cursor() != null && (request.cursor().equals(page.next())
                    || request.cursor().equals(page.previous()))
                    || page.next() != null && page.next().equals(page.previous())) {
                return false;
            }
            ArrayList<PageSlot> peers = new ArrayList<>();
            if (caps.consistent()) {
                for (PageSlot other : pages) {
                    if (other != this && other.source == source && other.read.snapshot.value != null
                            && other.request.query().equals(request.query())
                            && Objects.equals(other.request.parent(), request.parent())) {
                        if (!page.total().equals(other.read.snapshot.value.total())) {
                            return false;
                        }
                        peers.add(other);
                    }
                }
            }
            HashMap<String, Integer> found = new HashMap<>();
            for (PageSource.Entry entry : page.entries()) {
                validatedEntries++;
                if (found.put(entry.key(), found.size()) != null) {
                    return false;
                }
                for (PageSlot other : peers) {
                    comparisons++;
                    Integer index = other.keys.get(entry.key());
                    if (!caps.indexed()) {
                        if (index != null) {
                            return false;
                        }
                        continue;
                    }
                    long relative = request.offset() + found.size() - 1 - other.request.offset();
                    List<PageSource.Entry> rows = other.read.snapshot.value.entries();
                    if (index != null && index != relative || relative >= 0 && relative < rows.size()
                            && index == null) {
                        return false;
                    }
                }
            }
            keys = found;
            admittedPages++;
            return true;
        }
    }
    private record Guard(String scope, String operation, String key) {}

    /**
     * Identifies a selected key for a guarded operation.
     * The selection is valid only for the resource, scope and generation that produced it.
     */
    public final class Target {
        private final Read<?, ?> read;
        private final Guard guard;
        private final long generation;

        private Target(Read<?, ?> read, Guard guard) {
            this.read = read;
            this.guard = guard;
            generation = read.generation;
        }
    }

    /**
     * Tracks an admitted or refused operation on the selected key.
     * The owner may inspect the outcome after the view or session closes.
     */
    public final class Mutation {
        private final Guard guard;
        private Outcome outcome;
        private Job<Outcome> job;

        private Mutation(Guard guard, Outcome outcome) {
            this.guard = guard;
            this.outcome = outcome;
        }

        /**
         * Reports the mutation state.
         *
         * @return current outcome, including an explicit refusal or unresolved result
         * @throws IllegalStateException if called outside the owner thread
         */
        public Outcome outcome() {
            checkOwner();
            return outcome;
        }

        /**
         * Checks whether this unresolved mutation can be reconciled in its
         * current authorization scope. No background work is advanced.
         *
         * @return true only after authoritative worker retirement
         * @throws IllegalStateException for a closed, denied or wrong-thread controller
         */
        public boolean canReconcile() {
            requireAccess();
            return outcome == Outcome.UNKNOWN && guards.get(guard) == this
                    && scope.equals(guard.scope) && !active.contains(job);
        }

        /**
         * Abandons a queued action or marks a dispatched one unknown.
         *
         * @throws IllegalStateException if called outside the owner thread
         */
        public void cancel() {
            checkOwner();
            if (job != null) {
                job.finish(null, Problem.CANCELLED);
            }
        }

        private void complete(Outcome result, Problem failure) {
            if (outcome == Outcome.QUEUED) {
                outcome = failure == Problem.BUSY ? Outcome.BUSY : Outcome.CANCELLED_BEFORE_DISPATCH;
            } else if (accessFailure(failure)) {
                outcome = Outcome.FAILED;
            } else if (failure == null && (result == Outcome.SUCCEEDED || result == Outcome.FAILED
                    || result == Outcome.CONFIRMED_CANCELLED)) {
                outcome = result;
            } else {
                outcome = Outcome.UNKNOWN;
            }
            if (outcome != Outcome.UNKNOWN) {
                guards.remove(guard);
                job = null;
            }
        }
    }

    /**
     * Rechecks the selected target and admits one guarded action. A dispatched
     * exception, deadline or cancellation is ambiguous unless the adapter supplies
     * an authoritative outcome. No retry is performed.
     *
     * @param target captured selection
     * @param allowStale explicit application permission for retained data
     * @param source operation receiving the original domain key
     * @return an action handle, with outcome BUSY if the operation duplicates a guarded
     *         action or all four guards are occupied
     * @throws IllegalStateException for obsolete, denied or disallowed stale selections,
     *         a closed controller or a call from outside the owner thread
     * @throws NullPointerException if the target or source is null
     */
    public Mutation mutate(Target target, boolean allowStale, Source<String, Outcome> source) {
        requireAccess();
        Objects.requireNonNull(source);
        if (!reads.contains(target.read) || target.read.selected != target || target.read.generation != target.generation
                || !scope.equals(target.guard.scope) || (!allowStale && target.read.snapshot.stale())) {
            throw new IllegalStateException("Selection unavailable");
        }
        Guard guard = target.guard;
        if (guards.size() == GUARDS || guards.containsKey(guard)) {
            return new Mutation(guard, Outcome.BUSY);
        }
        Mutation action = new Mutation(guard, Outcome.QUEUED);
        guards.put(guard, action);
        action.job = submit(guard.key, source, target.generation, actionTimeout,
                () -> action.outcome = Outcome.RUNNING, action::complete);
        return action;
    }

    /**
     * Lists pending reconciliation work.
     *
     * @return an unmodifiable list of unresolved handles for the current identity
     * @throws IllegalStateException if called outside the owner thread
     */
    public List<Mutation> unresolved() {
        checkOwner();
        return guards.values().stream().filter(m -> m.guard.scope.equals(scope)
                && m.outcome == Outcome.UNKNOWN).toList();
    }

    /**
     * Records an application-confirmed outcome once local work has ended.
     *
     * @param action unresolved handle in the current scope
     * @param result authoritative success, failure or confirmed cancellation
     * @throws IllegalStateException for an ineligible handle, unfinished local work, a closed
     *         or denied controller, or a call from outside the owner thread
     * @throws IllegalArgumentException for a non-authoritative result
     * @throws NullPointerException if the action is null and the result is authoritative
     */
    public void reconcile(Mutation action, Outcome result) {
        requireAccess();
        if (result != Outcome.SUCCEEDED && result != Outcome.FAILED && result != Outcome.CONFIRMED_CANCELLED) {
            throw new IllegalArgumentException("Authoritative result required");
        }
        if (!action.canReconcile() || guards.get(action.guard) != action) {
            throw new IllegalStateException("Cannot reconcile this action");
        }
        action.complete(result, null);
        revision++;
    }

    /**
     * Stops admission, clears subscriptions and abandons work without waiting for adapters.
     *
     * @throws IllegalStateException if called outside the owner thread
     */
    @Override
    public void close() {
        checkOwner();
        synchronized (posts) {
            if (closed) {
                return;
            }
            closed = true;
            wakeup = () -> {};
        }
        invalidate();
        reads.clear();
        // Keep accounting without retaining callbacks, payloads or source objects.
        finalMetrics = metrics();
        pending.clear();
        active.clear();
        guards.clear();
        workers.shutdown();
    }
}
