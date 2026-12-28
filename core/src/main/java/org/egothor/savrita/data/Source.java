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

import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.function.LongSupplier;

/**
 * Supplies bounded data or performs an operation outside the UI thread.
 * Queries and returned values must be immutable and bounded
 * by the adapter. A synchronous exception means no local work remains outstanding.
 *
 * @param <Q> query or stable operation key
 * @param <T> immutable result
 */
@FunctionalInterface
public interface Source<Q, T> {
    /**
     * Starts a request on a worker thread. Observe the context deadline and cancellation
     * signal while local work is outstanding. Report expected failures with {@link Failure}.
     *
     * @param query captured request
     * @param context request identity, deadline and cooperative cancellation
     * @return a non-null pair of result and termination stages
     * @throws Exception for synchronous startup failure
     */
    Work<T> load(Q query, Context context) throws Exception;

    /**
     * Separates the visible result from actual local work termination. The
     * termination stage must complete only after local work has stopped.
     * Cancellation of either stage is never evidence of termination.
     *
     * @param result result or failure, possibly a cancellable wrapper
     * @param termination authoritative local termination signal
     * @param <T> immutable result type
     */
    record Work<T>(CompletionStage<T> result, CompletionStage<?> termination) {
        /**
         * Requires both signals.
         *
         * @param result result stage
         * @param termination local termination stage
         * @throws NullPointerException if either signal is absent
         */
        public Work {
            Objects.requireNonNull(result);
            Objects.requireNonNull(termination);
        }

        /**
         * Uses one stage when ordinary completion proves local termination.
         *
         * @param stage authoritative stage, never a cancellation wrapper
         * @param <T> value type
         * @return a work handle using the same stage for both signals
         * @throws NullPointerException for a missing stage
         */
        public static <T> Work<T> direct(CompletionStage<T> stage) {
            return new Work<>(stage, stage);
        }
    }

    /**
     * Exposes the identity, authorization scope and cooperative cancellation state of one dispatch.
     * A worker may inspect the context from any thread. Its remaining time includes queueing.
     */
    final class Context {
        private final long id;
        private final long generation;
        private final String scope;
        private final long deadline;
        private final LongSupplier clock;
        volatile boolean cancelled;

        Context(long id, long generation, String scope, long deadline, LongSupplier clock) {
            this.id = id;
            this.generation = generation;
            this.scope = scope;
            this.deadline = deadline;
            this.clock = clock;
        }

        /**
         * Identifies the request.
         *
         * @return request identity within the controller
         */
        public long id() {
            return id;
        }

        /**
         * Identifies the resource generation.
         *
         * @return resource generation captured at admission
         */
        public long generation() {
            return generation;
        }

        /**
         * Identifies the authorization context.
         *
         * @return captured authorization scope, for adapter use only
         */
        public String scope() {
            return scope;
        }

        /**
         * Reports time left before the deadline.
         *
         * @return remaining monotonic nanoseconds including queue wait, floored at zero
         */
        public long remainingNanos() {
            return Math.max(0, deadline - clock.getAsLong());
        }

        /**
         * Checks cancellation and expiry.
         *
         * @return whether the owner has abandoned this request or the deadline elapsed
         */
        public boolean cancelled() {
            return cancelled || remainingNanos() == 0;
        }
    }

    /**
     * Reports an adapter failure using a category safe for presentation.
     * The controller exposes only the category through {@link Resources.Snapshot#problem()}.
     */
    final class Failure extends Exception {
        private static final long serialVersionUID = 1L;

        /**
         * Records the adapter failure category for the controller.
         * Only this category is copied into the presentation snapshot.
         */
        final Resources.Problem problem;

        /**
         * Supplies a safe category without a remote message or body.
         *
         * @param problem normalized category
         * @throws NullPointerException if the category is null
         */
        public Failure(Resources.Problem problem) {
            this.problem = Objects.requireNonNull(problem);
        }

        /**
         * Preserves the underlying failure for diagnostics while exposing only the
         * normalized category in resource snapshots.
         *
         * @param problem normalized category
         * @param cause underlying failure
         * @throws NullPointerException if either argument is null
         */
        public Failure(Resources.Problem problem, Throwable cause) {
            super(null, Objects.requireNonNull(cause));
            this.problem = Objects.requireNonNull(problem);
        }
    }
}
