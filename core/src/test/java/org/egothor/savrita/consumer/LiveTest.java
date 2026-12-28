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

package org.egothor.savrita.consumer;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LiveTest {
    /**
     * Discarding an old-scope post must allow the next notification through.
     * The next post must be eligible even when the previous delivery was discarded.
     */
    @Test
    void discardedUpdateDoesNotBlockTheNextDelivery() throws Exception {
        java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<String>> listener =
                new java.util.concurrent.atomic.AtomicReference<>();
        List<String> values = new java.util.ArrayList<>();
        try (Resources data = new Resources("old");
             Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""))) {
            Live.attach(root, data).<String>watch(receive -> {
                listener.set(receive);
                return () -> {};
            }, values::add, "field");
            Thread.ofVirtual().start(() -> listener.get().accept("old")).join();
            assertEquals(1, data.metrics().posts());
            data.scope("new");
            assertEquals(0, data.metrics().posts());
            Thread.ofVirtual().start(() -> listener.get().accept("new")).join();
            data.advance();
            assertEquals(List.of("new"), values);
        }
    }

    /**
     * A service may retain a listener or a queued update after explicit cleanup.
     * Callbacks after disposal must leave the view unchanged.
     */
    @Test
    void managedListenerAndQueuedCallbacksStopAtClose() throws Exception {
        AtomicInteger releases = new AtomicInteger();
        AtomicInteger calls = new AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<java.util.function.Consumer<String>> listener =
                new java.util.concurrent.atomic.AtomicReference<>();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""))) {
            Live live = Live.attach(root, data);
            live.<String>watchManaged(receive -> {
                listener.set(receive);
                return releases::incrementAndGet;
            }, value -> calls.incrementAndGet(), org.egothor.savrita.annotation.UpdateKind.CONTENT, "field");
            listener.get().accept("first");
            assertEquals(1, calls.get());
            Thread worker = Thread.ofVirtual().start(() -> listener.get().accept("queued"));
            worker.join();
            assertEquals(1, data.metrics().posts());
            live.close();
            live.close();
            assertEquals(1, releases.get());
            listener.get().accept("late");
            data.advance();
            assertEquals(1, calls.get());
            assertEquals(0, data.metrics().posts());
        }
    }

    /**
     * Explicit cleanup still reports failures from a detached handle.
     * The detached cleanup path must still expose the original failure.
     */
    @Test
    void managedCleanupReportsTheOriginalFailureOnce() {
        AtomicInteger releases = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""))) {
            Live live = Live.attach(root, data);
            live.watchManaged(receive -> () -> {
                releases.incrementAndGet();
                throw new IllegalStateException("Release failed");
            }, value -> {}, org.egothor.savrita.annotation.UpdateKind.CONTENT, "field");
            IllegalStateException failure = assertThrows(IllegalStateException.class, live::close);
            assertEquals("Release failed", failure.getCause().getMessage());
            live.close();
            assertEquals(1, releases.get());
        }
    }

    /**
     * A self-invalidating timer does not require a separate target list.
     * The timer requests its own redraw on the owner thread.
     */
    @Test
    void targetlessTimerAndScopedUpdatesUseTheOwningTree() throws Exception {
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.rows("panel", Node.leaf("one", Controls.input("A")),
                     Node.leaf("two", Controls.input("B"))), "one", 1, 1, new Theme(""))) {
            Live live = Live.attach(root, data);
            org.egothor.savrita.layout.Rect box = new org.egothor.savrita.layout.Rect(0, 0, 40, 10);
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            live.<Boolean>watch(receive -> {
                receive.accept(true);
                return () -> {};
            }, value -> {}, org.egothor.savrita.annotation.UpdateKind.ELIGIBILITY, "two");
            assertTrue(root.invalidated());
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            live.<Boolean>watch(receive -> {
                receive.accept(true);
                return () -> {};
            }, value -> {}, org.egothor.savrita.annotation.UpdateKind.LAYOUT, "one");
            assertTrue(root.invalidated());
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            java.util.concurrent.CountDownLatch posted = new java.util.concurrent.CountDownLatch(1);
            data.wakeup(posted::countDown);
            live.every(10, () -> root.invalidate("two", new org.egothor.savrita.layout.Rect(0, 0, 1, 1)));
            assertTrue(posted.await(2, java.util.concurrent.TimeUnit.SECONDS));
            data.advance();
            assertTrue(root.invalidated());
        }
    }

    /**
     * Both groups share one virtual producer and callbacks stay on the owner.
     * The test checks the delivery thread for each group.
     */
    @Test
    void periodicGroupsUseOneWorkerAndClosingOneKeepsTheOtherRunning() throws Exception {
        Thread owner = Thread.currentThread();
        java.util.concurrent.atomic.AtomicReference<Thread> producer = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean multiple = new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.CountDownLatch posted = new java.util.concurrent.CountDownLatch(2);
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""))) {
            data.wakeup(() -> {
                Thread thread = Thread.currentThread();
                producer.compareAndSet(null, thread);
                if (producer.get() != thread) {
                    multiple.set(true);
                }
                posted.countDown();
            });
            Live a = Live.attach(root, data);
            Live b = Live.attach(root, data);
            assertNull(producer.get());
            a.every(10, first::incrementAndGet, "field");
            b.every(10, () -> {
                assertSame(owner, Thread.currentThread());
                second.incrementAndGet();
            }, "field");
            assertTrue(posted.await(2, java.util.concurrent.TimeUnit.SECONDS));
            assertTrue(producer.get().isVirtual());
            assertFalse(multiple.get());
            java.util.concurrent.CountDownLatch next = new java.util.concurrent.CountDownLatch(1);
            data.wakeup(next::countDown);
            data.advance();
            data.advance();
            assertEquals(1, first.get());
            assertEquals(1, second.get());
            a.close();
            assertTrue(next.await(2, java.util.concurrent.TimeUnit.SECONDS));
            data.advance();
            data.advance();
            assertEquals(1, first.get());
            assertTrue(second.get() > 1);
            b.close();
            root.close();
            producer.get().join(2000);
            assertFalse(producer.get().isAlive());
        }
    }

    /**
     * A synchronous registration must reserve its slot before calling a producer.
     * An immediate producer notification can arrive before registration returns.
     */
    @Test
    void nestedRegistrationCannotExceedTheGroupBudget() {
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""))) {
            Live live = Live.attach(root, data);
            for (int i = 0; i < 255; i++) {
                live.watch(receive -> () -> {}, value -> {}, "field");
            }
            live.watch(receive -> {
                assertThrows(IllegalStateException.class, () -> live.every(100, () -> {}, "field"));
                return () -> {};
            }, value -> {}, "field");
            assertThrows(IllegalStateException.class, () -> live.every(100, () -> {}, "field"));
            data.close();
            assertTrue(data.closed());
        }
    }

    @Test
    void groupsReleaseCapacityAndCloseSynchronousRegistrations() {
        AtomicInteger releases = new AtomicInteger();
        try (Resources data = new Resources("fixture");
             Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""))) {
            for (int i = 0; i < 40; i++) {
                Live.attach(root, data).close();
            }
            Live live = Live.attach(root, data);
            assertThrows(IllegalArgumentException.class, () -> live.every(0, () -> {}, "field"));
            assertThrows(IllegalArgumentException.class, () -> live.every(1000, () -> {}, "missing"));
            live.every(86400000, () -> {}, "field");
            assertThrows(IllegalStateException.class, () -> live.<String>watch(receive -> {
                receive.accept("Initial");
                return releases::incrementAndGet;
            }, value -> live.close(), "field"));
            assertEquals(1, releases.get());
            live.close();
            assertThrows(IllegalStateException.class, () -> live.every(1, () -> {}, "field"));
        }
    }

    @Test
    void failedCleanupDoesNotSkipOtherGroups() {
        AtomicInteger releases = new AtomicInteger();
        try (Resources data = new Resources("fixture")) {
            Root root = new Root(Node.leaf("field", Controls.input("Field")), "field", 1, 1, new Theme(""));
            Live.attach(root, data).watch(receive -> releases::incrementAndGet, value -> {}, "field");
            Live.attach(root, data).watch(receive -> () -> {
                throw new IllegalStateException("Failure");
            }, value -> {}, "field");
            assertThrows(IllegalStateException.class, root::close);
            assertEquals(1, releases.get());
            root.close();
        }
    }
}
