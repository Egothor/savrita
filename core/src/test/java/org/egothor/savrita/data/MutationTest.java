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

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.egothor.savrita.data.Resources.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class MutationTest {
    private final AtomicLong time = new AtomicLong();
    private final Resources data = new Resources("alice", time::get, 10, 20);
    private final Resources.Read<String, String> read = data.resource();

    @AfterEach
    void finish() {
        data.close();
    }

    private Resources.Target select(String key) {
        read.bind("q", "record");
        return read.select(key, "save");
    }

    private void drain() {
        while (data.metrics().active() != 0) {
            data.advance();
            Thread.yield();
        }
    }

    @Test
    void dispatchedBusyIsAmbiguousAndRetainsGuard() {
        Resources.Target target = select("key");
        Resources.Mutation action = data.mutate(target, false, (key, ctx) -> {
            throw new Source.Failure(Resources.Problem.BUSY);
        });
        drain();
        assertEquals(UNKNOWN, action.outcome());
        assertEquals(BUSY, data.mutate(target, false, (key, ctx) -> null).outcome());
    }

    @Test
    void matchingScopeCannotTransferSelectionAcrossSessions() {
        try (Resources other = new Resources("alice")) {
            Resources.Target target = select("key");
            assertThrows(IllegalStateException.class, () -> other.mutate(target, false, (key, ctx) -> null));
        }
    }

    @Test
    void authoritativeResultsAreDistinctAndTargetsAreCaptured() {
        for (Resources.Outcome outcome : new Resources.Outcome[]{SUCCEEDED, FAILED, CONFIRMED_CANCELLED}) {
            Resources.Target target = select("A");
            Resources.Mutation op = data.mutate(target, false, (key, ctx) -> {
                assertEquals("A", key);
                assertEquals("alice", ctx.scope());
                return Source.Work.direct(CompletableFuture.completedFuture(outcome));
            });
            assertEquals(RUNNING, op.outcome());
            assertEquals(BUSY, data.mutate(target, false, (k, ctx) -> null).outcome());
            select("B");
            drain();
            assertEquals(outcome, op.outcome());
            assertEquals(0, data.metrics().guards());
            assertThrows(IllegalStateException.class, () -> data.mutate(target, false, (k, ctx) -> null));
        }
    }

    @Test
    void timeoutAfterSideEffectGuardsUntilExplicitReconciliation() throws Exception {
        AtomicInteger mutations = new AtomicInteger();
        CompletableFuture<Resources.Outcome> result = new CompletableFuture<Resources.Outcome>();
        CountDownLatch dispatched = new CountDownLatch(1);
        Resources.Target target = select("A");
        Resources.Mutation op = data.mutate(target, false, (key, ctx) -> {
            mutations.incrementAndGet();
            dispatched.countDown();
            return Source.Work.direct(result);
        });
        assertTrue(dispatched.await(2, TimeUnit.SECONDS));
        time.set(20);
        data.advance();
        assertEquals(UNKNOWN, op.outcome());
        assertEquals(1, data.metrics().active());
        assertEquals(BUSY, data.mutate(target, false, (q, ctx) -> null).outcome());
        assertThrows(IllegalStateException.class, () -> data.reconcile(op, SUCCEEDED));
        result.complete(SUCCEEDED);
        drain();
        assertEquals(UNKNOWN, op.outcome());
        assertEquals(1, mutations.get());
        assertEquals(1, data.unresolved().size());
        data.scope("bob");
        assertTrue(data.unresolved().isEmpty());
        data.scope("alice");
        assertEquals(BUSY, data.mutate(select("A"), false, (q, ctx) -> null).outcome());
        data.reconcile(op, SUCCEEDED);
        assertEquals(SUCCEEDED, op.outcome());
        assertTrue(data.unresolved().isEmpty());
    }

    @Test
    void unresolvedRecordsAreBoundedAndQueuedCancellationIsDefinite() {
        CompletableFuture<Resources.Outcome> first = new CompletableFuture<Resources.Outcome>();
        CompletableFuture<Resources.Outcome> second = new CompletableFuture<Resources.Outcome>();
        Resources.Mutation running = data.mutate(select("one"), false, (k, ctx) -> Source.Work.direct(first));
        data.mutate(select("two"), false, (k, ctx) -> Source.Work.direct(second));
        Resources.Mutation queued = data.mutate(select("three"), false, (k, ctx) -> { throw new AssertionError(); });
        assertEquals(QUEUED, queued.outcome());
        queued.cancel();
        assertEquals(CANCELLED_BEFORE_DISPATCH, queued.outcome());
        running.cancel();
        assertEquals(UNKNOWN, running.outcome());
        first.complete(SUCCEEDED);
        second.completeExceptionally(new IllegalArgumentException("secret"));
        drain();
        for (String id : new String[]{"three", "four"}) {
            data.mutate(select(id), false, (k, ctx) -> { throw new IllegalStateException(); });
            drain();
        }
        assertEquals(4, data.unresolved().size());
        assertEquals(BUSY, data.mutate(select("five"), false, (k, ctx) -> null).outcome());
        assertEquals(BUSY, data.mutate(select("one"), false, (k, ctx) -> null).outcome());
        System.out.println("Guard saturation " + data.metrics());
    }

    @Test
    void staleActionNeedsExplicitPolicyAndDenialClearsSelection() {
        select("key");
        read.load("q", (k, ctx) -> Source.Work.direct(new CompletableFuture<>()));
        Resources.Target stale = read.select("key", "save");
        assertThrows(IllegalStateException.class, () -> data.mutate(stale, false, (q, ctx) -> null));
        Resources.Mutation op = data.mutate(stale, true, (q, ctx) -> Source.Work.direct(
                CompletableFuture.failedFuture(new Source.Failure(Resources.Problem.UNAUTHORIZED))));
        while (op.outcome() == RUNNING) {
            data.advance();
            Thread.yield();
        }
        assertEquals(FAILED, op.outcome());
        assertNull(read.snapshot().value());
        assertThrows(IllegalStateException.class, () -> data.mutate(stale, true, (q, ctx) -> null));
    }
}
