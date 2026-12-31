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

package org.egothor.savrita.terminal;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Profile;
import org.egothor.savrita.ui.Form;
import org.egothor.savrita.ui.Session;
import org.junit.jupiter.api.Test;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

class SessionTest {
    @Test
    void localRootRunsWithoutController() throws IOException {
        org.egothor.savrita.ui.Controls.Field field = org.egothor.savrita.ui.Controls.input("Name");
        org.egothor.savrita.ui.Root root = new org.egothor.savrita.ui.Root(org.egothor.savrita.ui.Node.leaf("name", field),
                "name", 1, 1, new org.egothor.savrita.style.Theme("surface { padding: 0 }"));
        screen.events.add(new Input(TEXT, "Ada"));
        screen.events.add(new Input(QUIT));
        Session.run(screen, root);
        assertEquals("Ada", field.value());
        assertTrue(screen.closed);
        assertThrows(IllegalStateException.class, root::invalidate);
    }

    @Test
    void releaseInWrapGuardCancelsPressedButton() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        org.egothor.savrita.ui.Button button = new org.egothor.savrita.ui.Button(
                new org.egothor.savrita.ui.Command("run", "Run", () -> true, calls::incrementAndGet));
        org.egothor.savrita.ui.Root root = new org.egothor.savrita.ui.Root(
                org.egothor.savrita.ui.Node.leaf("run", button), "run", 1, 1,
                new org.egothor.savrita.style.Theme(".button:pressed { reverse: true }"));
        screen.size = new Profile(20, 4, true, org.egothor.savrita.render.Palette.MONO, true);
        screen.events.add(new Input(CLICK, 2, 0));
        screen.events.add(new Input(RELEASE, 20, 0));
        screen.events.add(new Input(CLICK, 2, 0));
        screen.events.add(new Input(DRAG, 20, 0));
        screen.events.add(new Input(RELEASE, 20, 0));
        screen.events.add(new Input(QUIT));
        Session.run(screen, root);
        assertEquals(0, calls.get());
        assertTrue(screen.runs.stream().anyMatch(run -> run.text().contains("<> Run  >")));
        assertTrue(screen.runs.getLast().text().contains("[> Run  ]"));
    }

    private final Headless screen = new Headless(20, 4);
    private final Form form = new Form("Name", "Save", name -> "Saved " + name);

    /**
     * A redraw requested during paint cannot be stranded by an indefinite wait.
     * The test checks that pending presentation takes priority over an idle wait.
     */
    @Test
    void pendingRedrawTakesPriorityOverIdleWait() throws IOException {
        class Events extends Headless implements Screen.Wakeable {
            int waits;

            Events() {
                super(20, 4);
            }

            @Override public void wake() {}

            @Override public Input await(long nanos) {
                if (waits++ == 0) {
                    assertEquals(0, nanos);
                    return null;
                }
                assertEquals(Long.MAX_VALUE, nanos);
                return new Input(QUIT);
            }
        }
        AtomicInteger paints = new AtomicInteger();
        Session.View view = new Session.View() {
            @Override public boolean invalidated() {
                return paints.get() == 1;
            }

            @Override public void paint(Frame frame, Rect box) {
                paints.incrementAndGet();
            }

            @Override public void handle(Input input) {}
        };
        Session.run(new Events(), view);
        assertEquals(2, paints.get());
    }

    /**
     * The owner blocks indefinitely when idle and receives posted work without polling.
     * A worker posts an update after the owner has entered the wait.
     */
    @Test
    void wakeableSessionSleepsUntilPostedWorkOrInput() throws Exception {
        @SuppressWarnings("PMD.CloseResource") // Session.run closes the transferred resource.
        Resources data = new Resources("local");
        CountDownLatch waiting = new CountDownLatch(1);
        CountDownLatch woken = new CountDownLatch(1);
        AtomicInteger updates = new AtomicInteger();
        class Events extends Headless implements Screen.Wakeable {
            int waits;

            Events() {
                super(20, 4);
            }

            @Override public void wake() {
                woken.countDown();
            }

            @Override public Input await(long nanos) throws IOException {
                assertEquals(Long.MAX_VALUE, nanos);
                if (waits++ == 0) {
                    waiting.countDown();
                    try {
                        assertTrue(woken.await(2, TimeUnit.SECONDS));
                    } catch (InterruptedException interrupted) {
                        throw new IOException(interrupted);
                    }
                    return null;
                }
                return new Input(QUIT);
            }

            @Override public Input poll(int timeoutMillis) {
                throw new AssertionError("Unexpected polling");
            }
        }
        Events events = new Events();
        Thread worker = Thread.ofVirtual().start(() -> {
            try {
                if (waiting.await(2, TimeUnit.SECONDS)) {
                    data.post(updates::incrementAndGet);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        Session.run(events, data, new org.egothor.savrita.ui.Root(
                org.egothor.savrita.ui.Node.leaf("base", org.egothor.savrita.ui.Controls.input("Name")),
                "base", 1, 1, new org.egothor.savrita.style.Theme("")));
        worker.join();
        assertEquals(1, updates.get());
        assertEquals(2, events.waits);
        assertTrue(events.closed);
    }

    @Test
    void saturatedSessionStillDeliversInputAndQuit() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger updates = new AtomicInteger();
        AtomicInteger keys = new AtomicInteger();
        Thread owner = Thread.currentThread();
        try (Resources resources = new Resources("local")) {
            for (int i = 0; i < 6; i++) {
                resources.<String, String>resource().load("q", (q, ctx) -> {
                    assertNotSame(owner, Thread.currentThread());
                    started.countDown();
                    release.await();
                    return Source.Work.direct(CompletableFuture.completedFuture(q));
                });
            }
            try {
                assertTrue(started.await(2, TimeUnit.SECONDS));
                for (int i = 0; i < 16; i++) {
                    assertTrue(resources.post(updates::incrementAndGet));
                }
                screen.events.add(new Input(TEXT, "A"));
                screen.events.add(new Input(NEXT));
                screen.events.add(new Input(ENTER));
                screen.events.add(new Input(QUIT));
                Session.View view = new Session.View() {
                    @Override
                    public void update(Rect box, org.egothor.savrita.render.Palette palette) {
                        assertSame(owner, Thread.currentThread());
                        assertEquals(20, box.width());
                    }

                    @Override
                    public void paint(Frame frame, Rect box) {
                        assertSame(owner, Thread.currentThread());
                        form.paint(frame, box);
                    }

                    @Override
                    public void handle(Input input) {
                        assertSame(owner, Thread.currentThread());
                        keys.incrementAndGet();
                        form.handle(input);
                    }
                };
                assertTrue(view.fits(new Rect(0, 0, 20, 4)));
                assertFalse(view.invalidated());
                view.update(new Rect(0, 0, 20, 4), screen.profile().palette());
                assertFalse(view.fits(new Rect(0, 0, 19, 4)));
                Session.run(screen, resources, view);
                assertEquals(3, keys.get());
                assertEquals(4, updates.get());
                assertEquals(2, resources.metrics().active());
                assertEquals(0, resources.metrics().pending());
                assertTrue(screen.closed);
                StringBuilder status = new StringBuilder(" ".repeat(20));
                for (Frame.Run run : screen.runs) {
                    if (run.y() == 3) {
                        status.replace(run.x(), run.x() + run.text().length(), run.text());
                    }
                }
                assertEquals("Saved A", status.toString().stripTrailing());
            } finally {
                release.countDown();
            }
        }
    }

    @Test
    void postedLocalChangeAndDataRevisionShareOnePresentation() throws IOException {
        @SuppressWarnings("PMD.CloseResource") // Session.run closes the transferred resource.
        Resources data = new Resources("local");
        Resources.Read<String, String> read = data.resource();
        read.bind("q", "Before");
        AtomicInteger calls = new AtomicInteger();
        org.egothor.savrita.ui.Node tree = org.egothor.savrita.ui.Node.rows("tree",
                org.egothor.savrita.ui.Node.leaf("input", org.egothor.savrita.ui.Controls.input("Name")).size(1, 1, 0),
                org.egothor.savrita.ui.Node.leaf("status", org.egothor.savrita.ui.Controls.text(() -> {
                    calls.incrementAndGet();
                    return read.snapshot().value();
                })));
        org.egothor.savrita.ui.Root root = new org.egothor.savrita.ui.Root(tree, "input", 1, 1,
                new org.egothor.savrita.style.Theme("split { separation: none }"));
        data.post(() -> {
            root.invalidate("input", new Rect(0, 0, 1, 1));
            read.bind("q", "After");
        });
        @SuppressWarnings("PMD.CloseResource") // Session.run closes the transferred resource.
        Headless timed = new Headless(20, 4) {
            private boolean first = true;

            @Override public Input poll(int timeoutMillis) {
                if (first) {
                    first = false;
                    return null;
                }
                return new Input(QUIT);
            }
        };
        Session.run(timed, data, root);
        assertEquals(2, calls.get());
        StringBuilder status = new StringBuilder(" ".repeat(20));
        for (Frame.Run run : timed.runs) {
            if (run.y() == 1) {
                status.replace(run.x(), run.x() + run.text().length(), run.text());
            }
        }
        assertEquals("After", status.toString().stripTrailing());
    }

    @Test
    void initialMatrixAndQuit() throws IOException {
        screen.events.add(new Input(QUIT));
        Session.run(screen, form);
        assertEquals(6, screen.runs.size());
        assertEquals("Savrita  Ctrl-Q quit", screen.runs.get(0).text());
        assertEquals(">Name:  ", screen.runs.get(1).text());
        assertEquals(" ", screen.runs.get(2).text());
        assertEquals(" ".repeat(11), screen.runs.get(3).text());
        assertEquals(" [Save]             ", screen.runs.get(4).text());
        assertEquals("Ready               ", screen.runs.get(5).text());
        assertTrue(screen.runs.get(1).reverse());
        assertFalse(screen.runs.get(2).reverse());
        assertTrue(screen.runs.get(3).reverse());
        assertTrue(screen.closed);
    }

    @Test
    void resizeInvalidatesEvenWhenDimensionsMatch() throws IOException {
        screen.events.add(new Input(RESIZE));
        Session.run(screen, form);
        assertEquals(12, screen.runs.size());
        assertEquals(2, screen.flushes);
        assertTrue(screen.closed);
    }

    /**
     * Diagnostic records identify the failing phase and carry the original exception.
     * The test verifies that failure output does not disclose the input payload.
     */
    @Test
    void failureLogsPhaseAndOriginalExceptionWithoutInputPayload() {
        java.util.logging.Logger logger = java.util.logging.Logger.getLogger(Session.class.getName());
        java.util.List<java.util.logging.LogRecord> events = new java.util.ArrayList<>();
        java.util.logging.Handler handler = new java.util.logging.Handler() {
            @Override public void publish(java.util.logging.LogRecord record) {
                events.add(record);
            }

            @Override public void flush() {}
            @Override public void close() {}
        };
        logger.addHandler(handler);
        try {
            screen.events.add(new Input(TEXT, "private input"));
            screen.events.add(new Input(NEXT));
            screen.events.add(new Input(ENTER));
            IllegalStateException failure = assertThrows(IllegalStateException.class, () ->
                    Session.run(screen, new Form("Name", "Save", value -> {
                        throw new IllegalStateException("callback failed");
                    })));
            assertTrue(screen.closed);
            assertTrue(events.stream().anyMatch(event -> event.getThrown() == failure
                    && event.getLevel() == java.util.logging.Level.SEVERE
                    && event.getMessage().contains("handle ENTER")));
            assertTrue(events.stream().noneMatch(event -> event.getMessage().contains("private input")));
        } finally {
            logger.removeHandler(handler);
        }
    }

    @Test
    void outputAndCallbackFailuresReleaseLease() {
        screen.failFlush = true;
        assertThrows(IOException.class, () -> Session.run(screen, form));
        assertTrue(screen.closed);
        @SuppressWarnings("PMD.CloseResource") // Session.run closes the transferred resource.
        Headless other = new Headless(20, 4);
        other.events.add(new Input(NEXT));
        other.events.add(new Input(ENTER));
        assertThrows(IllegalStateException.class, () -> Session.run(other, new Form("Name", "Save", value -> {
            throw new IllegalStateException("callback failed");
        })));
        assertTrue(other.closed);
    }

    @Test
    void tinyScreenStillQuits() throws IOException {
        screen.size = new Profile(1, 1, true);
        screen.events.add(new Input(ENTER));
        screen.events.add(new Input(QUIT));
        Session.run(screen, form);
        assertEquals("Q", screen.runs.getFirst().text());
        assertEquals(1, screen.flushes);
        assertTrue(screen.closed);
    }
}
