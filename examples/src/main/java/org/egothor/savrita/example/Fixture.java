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

package org.egothor.savrita.example;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.data.Resources.Problem;
import org.egothor.savrita.data.Source;

/**
 * Domain adapter for scalar probes and the single outstanding fixture write.
 * The adapter keeps a separate receipt for each destination until a caller confirms the write.
 */
final class Fixture {
    private final Loopback http;
    private final AtomicReference<String> receipt = new AtomicReference<>();
    private final AtomicReference<String> remoteReceipt = new AtomicReference<>();

    Fixture(Loopback http) {
        this.http = http;
    }

    /**
     * Creates a read operation that leaves the selected record intact on failure.
     *
     * @param route fixture response to request, such as {@code ok}, {@code empty} or {@code timeout}
     * @return a source that reads the local fixture or the configured loopback server
     */
    Source<String, String> probe(String route) {
        if (http != null) {
            return (query, context) -> http.load(route, context);
        }
        return (query, context) -> {
            String result = switch (route) {
                case "ok" -> "Local OK";
                case "empty" -> "";
                case "failure" -> throw new Source.Failure(Problem.UNAVAILABLE);
                case "denied" -> throw new Source.Failure(Problem.FORBIDDEN);
                case "timeout" -> {
                    new CountDownLatch(1).await(context.remainingNanos(), TimeUnit.NANOSECONDS);
                    throw new Source.Failure(Problem.TIMEOUT);
                }
                default -> throw new Source.Failure(Problem.INVALID_REQUEST);
            };
            return Source.Work.direct(CompletableFuture.completedFuture(result));
        };
    }

    /**
     * Creates a write operation that records a receipt but reports an unknown outcome.
     *
     * @param remote whether to use the remote destination, simulated locally without a server
     * @return a source whose successful writes yield {@link Outcome#UNKNOWN} pending confirmation
     */
    Source<String, Outcome> save(boolean remote) {
        return (key, context) -> {
            if (remote && http != null) {
                http.request("/mark/" + key, context);
            } else {
                (remote ? remoteReceipt : receipt).set(key);
            }
            return Source.Work.direct(CompletableFuture.completedFuture(Outcome.UNKNOWN));
        };
    }

    /**
     * Consumes the outstanding receipt for the original destination.
     *
     * @param key record key submitted for the write
     * @param remote whether the write targeted remote storage
     * @return true if the consumed receipt matches the key
     */
    boolean confirm(String key, boolean remote) {
        if (remote && http != null) {
            return http.confirm(key);
        }
        return key.equals((remote ? remoteReceipt : receipt).getAndSet(null));
    }
}
