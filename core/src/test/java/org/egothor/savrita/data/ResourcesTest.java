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
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import static org.egothor.savrita.data.Resources.State.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class ResourcesTest {
    private final AtomicLong time = new AtomicLong();
    private final Resources data = new Resources("alice", time::get, 10, 20);
    private final Resources.Read<String, String> read = data.resource();

    @Test
    void reservedCleanupRunsOnceOffOwnerEvenOnScopeChange() throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch released = new CountDownLatch(8);
        Thread owner = Thread.currentThread();
        AtomicBoolean onOwner = new AtomicBoolean();
        try {
            for (int i = 0; i < 8; i++) {
                assertNotNull(data.releaseOnRetirement(() -> {
                    if (Thread.currentThread() == owner) {
                        onOwner.set(true);
                    }
                    try {
                        gate.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    released.countDown();
                }));
            }
            assertNull(data.releaseOnRetirement(() -> fail("Exceeded cleanup budget")));
            data.scope("bob");
            assertNull(data.releaseOnRetirement(() -> fail("Unfinished release admitted")));
            data.close();
            gate.countDown();
            assertTrue(released.await(2, TimeUnit.SECONDS));
            assertFalse(onOwner.get());
        } finally {
            gate.countDown();
        }
    }

    @Test
    void explicitReadDeadlineDoesNotChangeOtherReads() {
        read.load("slow", (key, context) -> Source.Work.direct(new CompletableFuture<>()),
                Duration.ofNanos(50));
        time.set(10);
        data.advance();
        assertEquals(Resources.State.LOADING, read.snapshot().state());
        time.set(50);
        data.advance();
        assertEquals(Resources.Problem.TIMEOUT, read.snapshot().problem());
        assertThrows(IllegalArgumentException.class, () -> read.load("invalid", null, Duration.ZERO));
        assertThrows(IllegalArgumentException.class,
                () -> read.load("invalid", null, Duration.ofHours(2)));
    }

    /**
     * A discarded post is notified exactly once and never executes.
     * The test observes disposal independently of callback execution.
     */
    @Test
    void discardedPostsAreNotDeliveredAcrossScopes() {
        AtomicInteger drops = new AtomicInteger();
        Resources.QueuedUpdate update = new Resources.QueuedUpdate() {
            @Override
            public void run() {
                fail("Stale post");
            }

            @Override
            public void discarded() {
                drops.incrementAndGet();
            }
        };
        assertTrue(data.post(update));
        data.scope("bob");
        assertEquals(1, drops.get());
        assertTrue(data.post(update));
        data.close();
        assertEquals(2, drops.get());
        data.close();
        assertEquals(2, drops.get());
        // A producer retains ownership of a rejected update.
        assertFalse(data.post(update));
        update.discarded();
        assertEquals(3, drops.get());
    }

    /**
     * A queued callback is immediately runnable and completed work wakes the owner.
     * The test checks wake-up behavior without waiting for a polling interval.
     */
    @Test
    void nextWaitTracksPostsAndOutstandingDeadlines() throws Exception {
        CountDownLatch wake = new CountDownLatch(1);
        data.wakeup(wake::countDown);
        assertFalse(data.closed());
        assertEquals(Long.MAX_VALUE, data.nextWaitNanos());
        assertTrue(data.post(() -> {}));
        assertEquals(0, data.nextWaitNanos());
        assertTrue(data.advance());
        assertTrue(wake.await(1, TimeUnit.SECONDS));
        assertEquals(Long.MAX_VALUE, data.nextWaitNanos());
        CompletableFuture<String> result = new CompletableFuture<>();
        CountDownLatch started = new CountDownLatch(1);
        data.wakeup(started::countDown);
        AtomicBoolean virtual = new AtomicBoolean();
        data.<String, String>resource().load("q", (key, context) -> {
            virtual.set(Thread.currentThread().isVirtual());
            return Source.Work.direct(result);
        });
        assertTrue(started.await(1, TimeUnit.SECONDS));
        assertTrue(virtual.get());
        assertEquals(10, data.nextWaitNanos());
        time.addAndGet(4);
        assertEquals(6, data.nextWaitNanos());
        CountDownLatch complete = new CountDownLatch(1);
        data.wakeup(complete::countDown);
        result.complete("ready");
        assertTrue(complete.await(1, TimeUnit.SECONDS));
        assertEquals(0, data.nextWaitNanos());
        assertTrue(data.advance());
        assertEquals(Long.MAX_VALUE, data.nextWaitNanos());
    }

    @Test
    void revisionDistinguishesPostsFromDataChanges() {
        long initial = data.revision();
        assertTrue(data.post(() -> {}));
        assertTrue(data.advance());
        assertEquals(initial, data.revision());
        read.bind("q", "value");
        assertTrue(data.revision() > initial);
    }

    @Test
    void sharedPageBudgetAndScope() {
        PageSource source = new PageSource() {
            @Override
            public Capabilities capabilities() {
                return new Capabilities(true, true, false, false, false, true);
            }

            @Override
            public Work<Page> load(Request request, Context context) {
                PageSource.Entry entry = new Entry("k" + request.offset(), List.of("row"));
                return Work.direct(CompletableFuture.completedFuture(new Page(
                        List.of(entry), OptionalLong.of(8), null, null)));
            }
        };
        PageSource.Request first = new PageSource.Request("", null, 0, null, 1);
        try (Resources.PageLease lease = data.page(source, first);
             Resources.PageLease shared = data.page(source, first)) {
            for (int i = 1; i < 6; i++) {
                data.page(source, new PageSource.Request("", null, i, null, 1));
            }
            assertEquals(6, data.pageMetrics().charged());
            assertNull(data.page(source, new PageSource.Request("", null, 6, null, 1)));
            assertThrows(IllegalArgumentException.class,
                    () -> data.page(source, new PageSource.Request("", null, 0, "x", 1)));
            while (data.metrics().active() + data.metrics().pending() > 0) {
                data.advance();
            }
            assertEquals(6, data.pageMetrics().admitted());
            assertEquals(0, lease.index("k0"));
            assertEquals(-1, lease.index("absent"));
            assertFalse(lease.reload());
            assertThrows(IllegalStateException.class, () -> lease.select("absent", "save"));
            long capacity = data.capacity();
            lease.close();
            assertEquals(capacity, data.capacity());
            assertEquals(READY, shared.snapshot().state());
            long epoch = data.epoch();
            data.scope("bob");
            assertTrue(data.epoch() > epoch);
            assertTrue(data.capacity() > capacity);
            assertFalse(data.denied());
            assertEquals(0, data.pageMetrics().charged());
            assertNull(shared.snapshot().value());
            assertFalse(shared.reload());
        }
        data.close();
        assertThrows(IllegalStateException.class, () -> data.page(source, first));
    }
    @AfterEach
    void finish() {
        data.close();
    }

    private static final class Pending implements Source<String, String> {
        final CompletableFuture<String> result = new CompletableFuture<>();
        final CompletableFuture<Void> stopped = new CompletableFuture<>();
        final CountDownLatch started = new CountDownLatch(1);
        volatile Context context;

        @Override
        public Work<String> load(String query, Context request) {
            context = request;
            started.countDown();
            return new Work<>(result, stopped);
        }

        void await() throws InterruptedException {
            assertTrue(started.await(2, TimeUnit.SECONDS));
        }

        void complete(String value) {
            result.complete(value);
            stopped.complete(null);
        }
    }

    private void until(BooleanSupplier condition) {
        while (!condition.getAsBoolean()) {
            assertFalse(Thread.currentThread().isInterrupted(), "No progress");
            data.advance();
            Thread.yield();
        }
    }

    @Test
    void staticAndRemoteValuesSharePresentationAndRetention() throws Exception {
        assertEquals(IDLE, read.snapshot().state());
        read.bind("a", "");
        assertEquals(READY, read.snapshot().state());
        assertEquals("", read.snapshot().value());
        assertEquals(0, data.metrics().active());
        Pending first = new Pending();
        read.load("a", first);
        assertEquals(LOADING, read.snapshot().state());
        assertTrue(read.snapshot().stale());
        first.await();
        first.complete("ready");
        until(() -> read.snapshot().state() == READY);
        assertEquals("ready", read.snapshot().value());
        assertFalse(read.snapshot().stale());
        Pending second = new Pending();
        read.load("a", second);
        second.await();
        second.result.completeExceptionally(new IllegalArgumentException("token=secret\033"));
        second.stopped.complete(null);
        until(() -> read.snapshot().state() == FAILED);
        assertEquals(Resources.Problem.INTERNAL, read.snapshot().problem());
        assertTrue(read.snapshot().stale());
        assertEquals("ready", read.snapshot().value());
        assertFalse(read.snapshot().toString().contains("secret"));
        read.load("b", new Pending());
        assertNull(read.snapshot().value());
        read.cancel();
        assertEquals(CANCELLED, read.snapshot().state());
        assertNull(read.snapshot().value());
        assertThrows(NullPointerException.class, () -> read.bind("a", null));
    }

    @Test
    void lateResultsAndCancellationCannotReopenGenerations() throws Exception {
        Pending first = new Pending();
        Pending second = new Pending();
        read.load("q", first);
        first.await();
        read.load("q", second);
        second.await();
        assertTrue(first.context.cancelled());
        assertNotEquals(first.context.id(), second.context.id());
        assertNotEquals(first.context.generation(), second.context.generation());
        assertEquals(10, second.context.remainingNanos());
        second.complete("second");
        until(() -> read.snapshot().state() == READY);
        first.complete("obsolete");
        until(() -> data.metrics().active() == 0);
        assertEquals("second", read.snapshot().value());
        Pending third = new Pending();
        read.load("q", third);
        third.await();
        third.complete("racing");
        read.cancel();
        read.cancel();
        data.advance();
        assertEquals(CANCELLED, read.snapshot().state());
        assertEquals("second", read.snapshot().value());
        assertEquals(3, data.metrics().transitions());
        assertEquals(0, data.metrics().timers());
    }

    @Test
    void deadlineIncludesWaitingAndWinsAtEquality() throws Exception {
        Pending one = new Pending();
        Pending two = new Pending();
        Pending queued = new Pending();
        read.load("a", one);
        data.<String, String>resource().load("b", two);
        Resources.Read<String, String> waiting = data.<String, String>resource();
        waiting.load("c", queued);
        one.await();
        two.await();
        time.set(10);
        one.complete("at deadline");
        until(() -> data.metrics().active() == 1);
        assertEquals(Resources.Problem.TIMEOUT, waiting.snapshot().problem());
        assertEquals(Resources.Problem.TIMEOUT, read.snapshot().problem());
        assertEquals(1, queued.started.getCount());
        assertEquals(0, data.metrics().timers());
        assertTrue(two.context.cancelled());
        assertEquals(0, two.context.remainingNanos());
        assertEquals(1, data.metrics().active());
        two.complete("late");
        until(() -> data.metrics().active() == 0);
        assertEquals(3, data.metrics().transitions());
    }

    @Test
    void confirmedTerminationReleasesSlotAfterDeadlineEvenWithoutResult() throws Exception {
        Pending source = new Pending();
        read.load("q", source);
        source.await();
        source.stopped.complete(null);
        time.set(10);
        until(() -> data.metrics().active() == 0);
        assertEquals(Resources.Problem.TIMEOUT, read.snapshot().problem());
        assertEquals(0, data.metrics().active());
        source.result.complete("late");
        data.advance();
        assertEquals(1, data.metrics().transitions());
    }

    @Test
    void cancelledWrapperRetainsCapacityUntilIndependentTermination() throws Exception {
        Pending source = new Pending();
        read.load("a", source);
        source.await();
        source.result.cancel(false);
        until(() -> read.snapshot().state() == FAILED);
        assertEquals(1, data.metrics().active());
        source.stopped.complete(null);
        until(() -> data.metrics().active() == 0);
        data.advance();
        assertEquals(1, data.metrics().transitions());
        read.load("b", (q, ctx) -> { throw new IllegalStateException("private"); });
        until(() -> data.metrics().active() == 0);
        assertEquals(Resources.Problem.INTERNAL, read.snapshot().problem());
        read.load("b", (q, ctx) -> Source.Work.direct(CompletableFuture.completedFuture(null)));
        until(() -> data.metrics().active() == 0);
        assertEquals(Resources.Problem.INVALID_RESPONSE, read.snapshot().problem());
    }

    @Test
    void saturationBoundsAllQueuesAndCloseDoesNotWaitForStuckWork() throws Exception {
        CountDownLatch entered = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        Set<Thread> workers = ConcurrentHashMap.newKeySet();
        Source<String, String> stuck = (q, ctx) -> {
            workers.add(Thread.currentThread());
            entered.countDown();
            release.await();
            return Source.Work.direct(CompletableFuture.completedFuture(q));
        };
        try {
            read.load("first", stuck);
            for (int i = 0; i < 6; i++) {
                Resources.Read<String, String> slot = data.<String, String>resource();
                slot.load("q", stuck);
                if (i == 5) {
                    assertEquals(Resources.Problem.BUSY, slot.snapshot().problem());
                }
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertEquals(2, workers.size());
            assertTrue(workers.stream().allMatch(Thread::isVirtual));
            Thread owner = Thread.currentThread();
            AtomicReference<Thread> seen = new AtomicReference<Thread>();
            for (int i = 0; i < 16; i++) {
                assertTrue(data.post(() -> seen.set(Thread.currentThread())));
            }
            assertFalse(data.post(() -> fail("queue full")));
            Resources.Metrics peak = data.metrics();
            assertEquals(2, peak.active());
            assertEquals(4, peak.pending());
            assertEquals(6, peak.timers());
            assertEquals(16, peak.posts());
            System.out.println("Saturation " + peak);
            time.set(10);
            data.advance();
            assertSame(owner, seen.get());
            assertEquals(15, data.metrics().posts());
            assertEquals(0, data.metrics().timers());
            assertEquals(2, data.metrics().active());
            assertEquals(2, workers.size());
            data.close();
            assertTrue(data.closed());
            assertFalse(data.post(() -> {}));
            assertEquals(0, data.metrics().posts());
            assertEquals(2, data.metrics().active());
            assertEquals(0, data.metrics().pending());
            assertThrows(IllegalStateException.class, () -> data.resource());
        } finally {
            release.countDown();
        }
    }

    @Test
    void supersededGenerationCannotAuthorizeMutationsOrReconciliation() {
        read.bind("q", "private");
        long generation = read.generation();
        Resources.Target target = read.select("key", "save");
        Resources.Mutation action = data.mutate(target, false, (key, context) ->
                Source.Work.direct(CompletableFuture.completedFuture(Resources.Outcome.SUCCEEDED)));
        until(() -> data.metrics().active() == 0);
        assertEquals(Resources.Outcome.SUCCEEDED, action.outcome());
        assertTrue(data.unresolved().isEmpty());
        assertThrows(IllegalStateException.class, () -> data.reconcile(action, Resources.Outcome.SUCCEEDED));
        read.bind("q", "replacement");
        assertTrue(read.generation() > generation);
        assertThrows(IllegalStateException.class, () -> data.mutate(target, false, (key, context) -> null));
    }

    @Test
    void scopeAndDenialInvalidateAllAffectedValuesAndTargets() throws Exception {
        read.bind("q", "private");
        Resources.Target target = read.select("key", "save");
        Resources.Read<String, String> other = data.<String, String>resource();
        Pending late = new Pending();
        other.load("q", late);
        late.await();
        data.scope("bob");
        assertEquals(IDLE, read.snapshot().state());
        assertNull(read.snapshot().value());
        assertNull(other.snapshot().value());
        late.complete("alice");
        until(() -> data.metrics().active() == 0);
        assertEquals(IDLE, other.snapshot().state());
        assertThrows(IllegalStateException.class, () -> data.mutate(target, false, (q, ctx) -> null));
        read.bind("q", "bob");
        Resources.Target selected = read.select("key", "save");
        other.load("q", (q, ctx) -> { throw new Source.Failure(Resources.Problem.FORBIDDEN); });
        until(() -> other.snapshot().state() == FAILED);
        assertNull(read.snapshot().value());
        assertEquals(Resources.Problem.FORBIDDEN, other.snapshot().problem());
        assertThrows(IllegalStateException.class, () -> data.mutate(selected, true, (q, ctx) -> null));
        assertThrows(IllegalStateException.class, () -> read.bind("q", "secret"));
        data.scope("alice");
        read.bind("q", "fresh");
        read.dispose();
        assertNull(read.snapshot().value());
        assertThrows(IllegalStateException.class, () -> read.bind("q", "later"));
    }
}
