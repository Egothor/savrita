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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.HostClipboard.Outcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class HostClipboardTest {
    private static final Rect BOX = new Rect(0, 0, 80, 20);
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 20, false, Palette.RGB);

    private static Root root(View view) {
        return new Root(Node.leaf("text", view), "text", 1, 1, Theme.modernDark());
    }

    private static Frame paint(Root root) {
        root.updateProfile(PROFILE);
        root.update(BOX, PROFILE.palette());
        Frame frame = new Frame(PROFILE);
        root.paint(frame, BOX);
        return frame;
    }

    private static void press(Root root, Key key) {
        root.handle(new Screen.Input(key));
    }

    private static void settle(Resources data, Root root, BooleanSupplier done) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!done.getAsBoolean()) {
            data.advance();
            root.update(BOX, PROFILE.palette());
            if (System.nanoTime() >= deadline) {
                fail("Host transfer did not settle");
            }
            Thread.yield();
        }
    }

    // Stop before root.update so the owner action is ready, but unsent.
    private static void prepared(Resources data) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (data.metrics().active() > 0) {
            data.advance();
            assertTrue(System.nanoTime() < deadline);
            Thread.yield();
        }
    }

    private static DocumentEditor selected(String text) {
        DocumentEditor editor = new DocumentEditor();
        assertTrue(editor.insert(text));
        editor.selectAllText();
        return editor;
    }

    @Test
    void shortcutsRequireAuthorizationAndRespectTheConfiguredGesture() {
        DocumentEditor editor = selected("text");
        try (Resources data = new Resources("fixture"); Root root = root(editor)) {
            paint(root);
            press(root, Key.HOST_COPY);
            assertFalse(root.exitRequested());
            AtomicInteger calls = new AtomicInteger();
            HostClipboard.Provider provider = (text, context) -> {
                calls.incrementAndGet();
                return () -> Outcome.UNAVAILABLE;
            };
            assertThrows(IllegalArgumentException.class, () -> root.hostClipboard(data, provider, Key.COPY));
            HostClipboard host = root.hostClipboard(data, provider, Key.HOST_COPY_ALT);
            assertEquals("Ctrl+Alt+Y", host.shortcut());
            assertThrows(IllegalStateException.class, () -> root.hostClipboard(data, provider, Key.HOST_COPY));
            assertThrows(IllegalArgumentException.class, () -> root.bind(Key.HOST_COPY, host.command()));
            assertThrows(IllegalArgumentException.class, () -> root.bind(Key.HOST_COPY_ALT, host.command()));
            press(root, Key.HOST_COPY);
            assertEquals(0, calls.get());
            assertTrue(host.command().enabled());
            press(root, Key.HOST_COPY_ALT);
            settle(data, root, () -> host.outcome() == Outcome.UNAVAILABLE);
            assertEquals(1, calls.get());
            assertTrue(editor.dirty());
            assertEquals("text", editor.text());
        }
    }

    @Test
    void menuAndShortcutShareTheCommandWithoutChangingFocusOrTheLocalClipboard() {
        AtomicReference<Root> owner = new AtomicReference<Root>();
        Controls.Menu menu = new SystemMenu(owner::get).menu(List.of(new Command("exit", "Exit", () -> true,
                () -> fail("Unrelated command"))));
        DocumentEditor editor = selected("original");
        Node tree = Node.rows("tree", Node.leaf("system", menu).size(1, 1, 0), Node.leaf("text", editor));
        try (Resources data = new Resources("fixture"); Root root = new Root(tree, "text", 1, 1, Theme.modernDark())) {
            owner.set(root);
            root.glyphs(GlyphSet.MODERN);
            paint(root);
            assertTrue(root.clipboard().copy().invoke());
            assertTrue(editor.insert("  e\u0301\n界🙂\n"));
            editor.selectAllText();
            String snapshot = editor.text();
            DocumentEditor.State before = editor.state();
            DocumentSurface.State selection = editor.navigation();
            List<String> submissions = new ArrayList<String>();
            List<Observation.Activation> calls = new ArrayList<Observation.Activation>();
            List<HostClipboard.Change> events = new ArrayList<HostClipboard.Change>();
            HostClipboard host = root.hostClipboard(data, (text, context) -> () -> {
                submissions.add(text);
                return Outcome.SUBMITTED;
            }, Key.HOST_COPY);
            assertEquals("Ctrl+Alt+C", host.shortcut());
            root.observeCommands(calls::add);
            host.observe(events::add);
            root.openSystemMenu("system");
            press(root, Key.END);
            Frame frame = paint(root);
            assertTrue(frame.row(3).contains("Copy to system clipboard"), frame.row(3));
            assertTrue(frame.row(3).contains("Ctrl+Alt+C"), frame.row(3));
            assertSame(host.command(), menu.highlighted().orElseThrow());
            press(root, Key.ENTER);
            settle(data, root, () -> host.outcome() == Outcome.SUBMITTED);
            assertEquals("text", root.focused());
            press(root, Key.HOST_COPY);
            settle(data, root, () -> host.outcome() == Outcome.SUBMITTED);
            assertEquals(List.of(snapshot, snapshot), submissions);
            assertEquals(List.of(Observation.Surface.MENU, Observation.Surface.SHORTCUT),
                    calls.stream().map(Observation.Activation::surface).toList());
            assertTrue(calls.stream().allMatch(call -> call.commandId().equals(host.command().id())));
            assertEquals(before, editor.state());
            assertEquals(selection, editor.navigation());
            assertEquals(List.of(Outcome.QUEUED, Outcome.RUNNING, Outcome.SUBMITTED,
                    Outcome.QUEUED, Outcome.RUNNING, Outcome.SUBMITTED),
                    events.stream().map(HostClipboard.Change::after).toList());
            assertFalse(events.toString().contains(snapshot));
            assertTrue(root.clipboard().paste().invoke());
            assertEquals("original", editor.text());
        }
    }

    @Test
    void menuRejectsChangedSelectionAndModelessPopupKeepsItsOriginalOwner() {
        AtomicReference<Root> owner = new AtomicReference<Root>();
        Controls.Menu menu = new SystemMenu(owner::get).menu(List.of(new Command("exit", "Exit", () -> false, () -> {})));
        DocumentEditor editor = selected("first choice");
        Node tree = Node.rows("tree", Node.leaf("system", menu).size(1, 1, 0),
                Node.leaf("base", selected("base")));
        try (Resources data = new Resources("fixture"); Root root = new Root(tree, "base", 1, 1, Theme.modernDark())) {
            owner.set(root);
            List<String> calls = new ArrayList<String>();
            HostClipboard host = root.hostClipboard(data, (text, context) -> () -> {
                calls.add(text);
                return Outcome.TRANSMITTED;
            }, Key.HOST_COPY);
            root.open(Node.leaf("document", editor), "document", new Rect(1, 1, 32, 6), false);
            paint(root);
            root.openSystemMenu("system");
            press(root, Key.END);
            paint(root);
            editor.select(0, 0, 0, 5);
            assertFalse(host.command().enabled());
            press(root, Key.ENTER);
            assertTrue(calls.isEmpty());
            press(root, Key.ESCAPE);
            paint(root);
            root.openSystemMenu("system");
            press(root, Key.END);
            paint(root);
            press(root, Key.ENTER);
            settle(data, root, () -> host.outcome() == Outcome.TRANSMITTED);
            assertEquals(List.of("first"), calls);
            assertEquals("document", root.focused());
            assertEquals(2, root.windows());
        }
    }

    @Test
    void modalRoutingUsesOnlyTheTopScopeAndNeverFallsBackToInternalText() {
        DocumentEditor editor = selected("base");
        try (Resources data = new Resources("fixture"); Root root = root(editor)) {
            paint(root);
            assertTrue(root.clipboard().copy().invoke());
            List<String> calls = new ArrayList<String>();
            HostClipboard host = root.hostClipboard(data, (text, context) -> () -> {
                calls.add(text);
                return Outcome.SUBMITTED;
            }, Key.HOST_COPY);
            DocumentEditor first = selected("first");
            root.open(Node.leaf("lower", first), "lower", new Rect(1, 1, 32, 7), true);
            paint(root);
            press(root, Key.HOST_COPY);
            settle(data, root, () -> host.outcome() == Outcome.SUBMITTED);
            assertEquals("lower", root.focused());
            DocumentEditor second = new DocumentEditor();
            Root.Window top = root.open(Node.leaf("upper", second), "upper", new Rect(2, 2, 30, 6), true);
            paint(root);
            press(root, Key.HOST_COPY);
            assertEquals(Outcome.NO_SELECTION, host.request());
            assertEquals(List.of("first"), calls);
            assertTrue(second.insert("second"));
            second.selectAllText();
            press(root, Key.HOST_COPY);
            settle(data, root, () -> host.outcome() == Outcome.SUBMITTED);
            assertEquals(List.of("first", "second"), calls);
            assertSame(top, root.activeWindow().orElseThrow());
            assertTrue(root.activeScope().modal());
            assertEquals("upper", root.focused());
            top.close();
            paint(root);
            assertEquals("lower", root.focused());
            press(root, Key.HOST_COPY);
            settle(data, root, () -> host.outcome() == Outcome.SUBMITTED);
            assertEquals(List.of("first", "second", "first"), calls);
            assertEquals("base", editor.text());
        }
    }

    @Test
    void confidentialControlsAndExpiredGrantsCannotExport(@TempDir Path directory) {
        Controls.Field password = Controls.password("Password");
        DocumentEditor editor = selected("private");
        try (Resources data = new Resources("fixture"); Root root = root(editor);
             DocumentFiles files = new DocumentFiles(root, data, editor, directory)) {
            paint(root);
            AtomicInteger calls = new AtomicInteger();
            HostClipboard host = root.hostClipboard(data, (text, context) -> {
                calls.incrementAndGet();
                return () -> Outcome.SUBMITTED;
            }, Key.HOST_COPY);
            root.open(Node.leaf("password", password), "password", new Rect(1, 1, 28, 5), true);
            paint(root);
            password.setSecret(new char[]{'x', 'y'});
            press(root, Key.HOST_COPY);
            assertEquals(Outcome.FORBIDDEN, host.request());
            assertEquals(0, calls.get());
            root.dismiss();
            paint(root);
            files.close();
            assertEquals(Outcome.FORBIDDEN, host.request());
            assertEquals(0, calls.get());
            data.scope("new");
            assertEquals(Outcome.FORBIDDEN, host.request());
            assertEquals(0, calls.get());
        }
    }

    @Test
    void workerCancellationAndObserverReentryNeverDuplicateTheTransfer() throws InterruptedException {
        DocumentEditor editor = selected("one");
        try (Resources data = new Resources("fixture"); Root root = root(editor)) {
            paint(root);
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch allow = new CountDownLatch(1);
            AtomicInteger sent = new AtomicInteger();
            HostClipboard host = root.hostClipboard(data, (text, context) -> {
                entered.countDown();
                try {
                    allow.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
                return () -> {
                    sent.incrementAndGet();
                    return Outcome.TRANSMITTED;
                };
            }, Key.HOST_COPY);
            List<Outcome> nested = new ArrayList<Outcome>();
            host.observe(event -> nested.add(host.request()));
            try {
                assertEquals(Outcome.QUEUED, host.request());
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                press(root, Key.HOST_COPY);
                assertEquals(Outcome.BUSY, host.request());
                host.cancel();
                assertEquals(Outcome.UNKNOWN, host.outcome());
                assertEquals(Outcome.BUSY, host.request());
                assertEquals(List.of(Outcome.BUSY, Outcome.BUSY), nested);
            } finally {
                allow.countDown();
            }
            settle(data, root, () -> data.metrics().active() == 0);
            assertEquals(0, sent.get());
            assertEquals(Outcome.UNKNOWN, host.outcome());
            assertTrue(host.command().enabled());
        }
    }

    @Test
    void retiringAModalBeforeOwnerTransmissionDropsThePreparedAction() {
        DocumentEditor editor = selected("base");
        try (Resources data = new Resources("fixture"); Root root = root(editor)) {
            paint(root);
            AtomicInteger sent = new AtomicInteger();
            HostClipboard host = root.hostClipboard(data, (text, context) -> () -> {
                sent.incrementAndGet();
                return Outcome.TRANSMITTED;
            }, Key.HOST_COPY);
            Root.Window top = root.open(Node.leaf("modal", selected("dialog")), "modal", new Rect(1, 1, 20, 5), true);
            paint(root);
            press(root, Key.HOST_COPY);
            prepared(data);
            top.close();
            paint(root);
            assertEquals(Outcome.UNKNOWN, host.outcome());
            assertEquals(0, sent.get());
            assertEquals("text", root.focused());
        }
    }

    @Test
    void deferredActionRechecksSameScopeFocusSelectionAndVisibility() {
        DocumentEditor editor = selected("initial");
        Node tree = Node.rows("tree", Node.leaf("text", editor), Node.leaf("second", selected("other")));
        try (Resources data = new Resources("fixture"); Root root = new Root(tree, "text", 1, 1, Theme.modernDark())) {
            paint(root);
            AtomicInteger sent = new AtomicInteger();
            HostClipboard host = root.hostClipboard(data, (text, context) -> () -> {
                sent.incrementAndGet();
                return Outcome.TRANSMITTED;
            }, Key.HOST_COPY);
            press(root, Key.HOST_COPY);
            prepared(data);
            root.focus("second");
            paint(root);
            assertEquals(Outcome.UNKNOWN, host.outcome());
            settle(data, root, () -> data.metrics().active() == 0);
            root.focus("text");
            paint(root);
            press(root, Key.HOST_COPY);
            prepared(data);
            editor.select(0, 0, 0, 2);
            paint(root);
            assertEquals(Outcome.UNKNOWN, host.outcome());
            settle(data, root, () -> data.metrics().active() == 0);
            press(root, Key.HOST_COPY);
            prepared(data);
            root.visible("text", false);
            paint(root);
            assertEquals(Outcome.UNKNOWN, host.outcome());
            assertEquals(0, sent.get());
        }
    }

    @Test
    void explicitProviderRefusalsRemainDistinctFromAmbiguousSideEffects() {
        for (Outcome expected : List.of(Outcome.BUSY, Outcome.DISABLED, Outcome.UNAVAILABLE, Outcome.FAILED)) {
            try (Resources data = new Resources("fixture"); Root root = root(selected("sample"))) {
                paint(root);
                HostClipboard.Provider provider = (text, context) -> () -> expected;
                HostClipboard host = root.hostClipboard(data, provider::prepare, Key.HOST_COPY);
                press(root, Key.HOST_COPY);
                settle(data, root, () -> host.outcome() == expected);
                assertFalse(root.clipboard().available().occupied());
                assertTrue(host.command().enabled());
            }
        }
    }

    @Test
    void queuedCancellationPreventsDispatchAndReleasesCapacity() {
        DocumentEditor editor = selected("waiting");
        try (Resources data = new Resources("fixture"); Root root = root(editor)) {
            paint(root);
            CompletableFuture<String> gate = new CompletableFuture<String>();
            for (int i = 0; i < 2; i++) {
                data.<String, String>resource().load("hold", (key, context) ->
                        Source.Work.direct(gate));
            }
            AtomicInteger calls = new AtomicInteger();
            HostClipboard host = root.hostClipboard(data, (text, context) -> {
                calls.incrementAndGet();
                return () -> Outcome.SUBMITTED;
            }, Key.HOST_COPY);
            try {
                assertEquals(Outcome.QUEUED, host.request());
                assertEquals(1, data.metrics().pending());
                host.cancel();
                assertEquals(Outcome.CANCELLED_BEFORE_DISPATCH, host.outcome());
                assertEquals(0, data.metrics().pending());
                assertEquals(0, calls.get());
            } finally {
                gate.complete("released");
            }
            settle(data, root, () -> data.metrics().active() == 0);
            assertEquals(0, calls.get());
            assertTrue(host.command().enabled());
        }
    }

    @Test
    void fullSystemMenuCannotPartiallyInstallAnExportCommand() {
        AtomicReference<Root> owner = new AtomicReference<Root>();
        List<Command> entries = IntStream.range(0, 64)
                .mapToObj(index -> new Command("cmd" + index, "Action", () -> false, () -> {})).toList();
        Controls.Menu menu = new SystemMenu(owner::get).menu(entries);
        Node tree = Node.rows("tree", Node.leaf("system", menu), Node.leaf("text", selected("text")));
        try (Resources data = new Resources("fixture"); Root root = new Root(tree, "text", 1, 1, Theme.modernDark())) {
            owner.set(root);
            paint(root);
            HostClipboard.Provider provider = (text, context) -> () -> Outcome.SUBMITTED;
            assertThrows(IllegalArgumentException.class, () -> root.hostClipboard(data, provider, Key.HOST_COPY));
            press(root, Key.HOST_COPY);
            assertEquals(0, data.metrics().active());
            root.openSystemMenu("system");
            press(root, Key.END);
            assertSame(entries.getLast(), menu.highlighted().orElseThrow());
            assertThrows(IllegalStateException.class, () -> root.hostClipboard(data, provider, Key.HOST_COPY));
        }
    }

    @Test
    void exactCapacityIsAdmittedAndOversizeIsRejectedWhole() {
        DocumentEditor editor = new DocumentEditor();
        try (Resources data = new Resources("fixture"); Root root = root(editor)) {
            AtomicInteger received = new AtomicInteger();
            HostClipboard host = root.hostClipboard(data, (text, context) -> () -> {
                received.set(text.length());
                return Outcome.SUBMITTED;
            }, Key.HOST_COPY);
            String exact = ("x".repeat(8191) + "\n").repeat(8);
            assertTrue(editor.insert(exact));
            editor.selectAllText();
            paint(root);
            press(root, Key.HOST_COPY);
            settle(data, root, () -> host.outcome() == Outcome.SUBMITTED);
            assertEquals(TextClipboard.LIMIT, received.get());
            assertTrue(editor.insert(exact + "x"));
            editor.selectAllText();
            assertEquals(Outcome.REJECTED, host.request());
            assertEquals(0, data.metrics().active());
            assertEquals(exact + "x", editor.text());
            assertFalse(root.clipboard().available().occupied());
        }
    }
}
