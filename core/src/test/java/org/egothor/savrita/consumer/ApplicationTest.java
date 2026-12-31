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

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApplicationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    private static Frame paint(Root root) {
        root.updateProfile(PROFILE);
        root.update(new Rect(0, 0, 80, 24), PROFILE.palette());
        Frame frame = new Frame(PROFILE);
        root.paint(frame, new Rect(0, 0, 80, 24));
        return frame;
    }

    private static void keys(Root root, Key... keys) {
        for (Key key : keys) {
            root.handle(new Input(key));
            paint(root);
        }
    }

    @Test void eventsRouteOneCommandAndCanvasHasNoShell() throws IOException {
        AtomicInteger count = new AtomicInteger();
        Command action = new Command("count", "Count", () -> true, count::incrementAndGet);
        try (Terminal screen = new Terminal(new Input(Key.ESCAPE), new Input(Key.ENTER), new Input(Key.QUIT));
                Application app = Application.events(Node.leaf("input", Controls.input("Name")), "input",
                List.of(new Controls.Group("Actions", List.of(action))))) {
            app.run(screen);
            assertEquals(1, count.get());
            assertTrue(screen.closed);
        }
        try (Application app = Application.canvas(Node.leaf("custom", canvas -> canvas.text(0, "Only content")), "custom")) {
            Frame frame = paint(app.root());
            assertEquals("Only content", frame.row(0).strip());
            assertTrue(frame.row(23).isBlank());
            assertEquals("custom", app.root().focused());
        }
    }

    @Test void dialogResultsFollowRemovalAndGuideTheNextStep() {
        List<Observation.DialogResult> results = new ArrayList<Observation.DialogResult>();
        try (Application app = Application.dialogs()) {
            Root root = app.root();
            app.ask("Start?", first -> {
                results.add(first);
                assertFalse(root.activeScope().modal());
                if (first == Observation.DialogResult.CONFIRMED) {
                    app.ask("Continue?", results::add);
                }
            });
            paint(root);
            keys(root, Key.ENTER);
            assertEquals(2, root.windows());
            keys(root, Key.RIGHT);
            root.handle(new Input(Key.TEXT, " "));
            assertEquals(List.of(Observation.DialogResult.CONFIRMED, Observation.DialogResult.CANCELLED), results);
            Root.Window modal = app.ask("Dismiss?", results::add);
            modal.close();
            assertEquals(Observation.DialogResult.DISMISSED, results.getLast());
            assertEquals(3, results.size());
            assertEquals(1, root.windows());
        }
    }

    @Test void desktopDefaultsAndIndependentOverridesUseTheSameCommandRoute() {
        AtomicInteger count = new AtomicInteger();
        ThemeCatalogue catalogue = ThemeCatalogue.builtIns().with(new ThemeCatalogue.Entry("studio", "Studio",
                () -> new Theme(":root { color: white }")));
        try (Application app = Application.desktop("Tracker", "2.0", List.of(), catalogue)) {
            Root root = app.root();
            Frame frame = paint(root);
            assertTrue(frame.row(0).startsWith(" ❖ "));
            assertTrue(frame.row(9).contains(GlyphSet.MODERN.glyph(GlyphSet.Role.WORKSPACE_LIGHT, PROFILE)));
            assertTrue(frame.row(23).contains("Exit"));
            root.openSystemMenu("system");
            keys(root, Key.ENTER);
            assertTrue(paint(root).row(4).contains("Tracker 2.0"), paint(root).row(4));
            keys(root, Key.ESCAPE);
            app.onSystem("about", a -> count.incrementAndGet());
            root.openSystemMenu("system");
            keys(root, Key.ENTER);
            assertEquals(1, count.get());
            assertFalse(root.activeScope().modal());
            root.openSystemMenu("system");
            keys(root, Key.DOWN, Key.RIGHT, Key.END, Key.ENTER);
            assertSame(GlyphSet.MODERN, root.glyphs());
            assertTrue(paint(root).row(23).contains("Studio"));
            root.openSystemMenu("system");
            keys(root, Key.DOWN, Key.DOWN, Key.RIGHT, Key.DOWN, Key.ENTER);
            assertSame(GlyphSet.BASIC, root.glyphs());
            assertTrue(paint(root).row(23).contains("Studio"));
            assertThrows(IllegalArgumentException.class, () -> app.onSystem("unknown", a -> {}));
        }
    }

    @Test void defaultDesktopCreatesAWindowAndCanConfirmExitWithoutReentry() {
        AtomicInteger count = new AtomicInteger();
        try (Application app = Application.desktop()) {
            Root root = app.root();
            paint(root);
            keys(root, Key.ESCAPE, Key.ENTER);
            assertEquals(2, root.windows());
            assertEquals("text", root.focused());
            app.onExit(request -> {
                count.incrementAndGet();
                app.ask("Leave?", result -> {
                    if (result == Observation.DialogResult.CONFIRMED) {
                        request.complete();
                    } else {
                        request.cancel();
                    }
                });
            });
            root.handle(new Input(Key.FUNCTION, "F2"));
            app.exit();
            assertEquals(1, count.get());
            assertTrue(root.activeScope().modal());
            paint(root);
            keys(root, Key.ESCAPE);
            assertFalse(root.activeScope().modal());
            app.exit();
            paint(root);
            keys(root, Key.ENTER);
            app.exit();
            assertEquals(2, count.get());
            assertEquals(2, root.windows());
        }
    }

    @Test void exitCanBeCancelledOrCompletedOnceOnTheOwner() {
        List<Application.ExitRequest> requests = new ArrayList<Application.ExitRequest>();
        try (Application app = Application.desktop()) {
            app.onExit(requests::add);
            app.exit();
            app.exit();
            assertEquals(1, requests.size());
            assertTrue(requests.getFirst().cancel());
            app.exit();
            assertFalse(requests.getFirst().complete());
            assertTrue(requests.getLast().complete());
            assertFalse(requests.getLast().complete());
            app.exit();
            assertEquals(2, requests.size());
        }
    }

    @Test void deferredExitReturnsThroughTheTimedSessionAndClosesBothOwners() throws IOException {
        AtomicInteger count = new AtomicInteger();
        try (Terminal screen = new Terminal(new Input(Key.MNEMONIC, "y"), new Input(Key.END), new Input(Key.ENTER));
                Application app = Application.desktop(); Resources resources = new Resources("fixture")) {
            app.onExit(request -> {
                count.incrementAndGet();
                assertTrue(resources.post(request::complete));
            });
            app.run(screen, resources);
            assertEquals(1, count.get());
            assertTrue(screen.closed);
            assertTrue(resources.closed());
            assertThrows(IllegalStateException.class, app.root()::invalidate);
        }
    }

    @Test void sequentialTextPromptsDistinguishEmptyInputFromCancellation() throws IOException {
        List<java.util.Optional<String>> answers = new ArrayList<java.util.Optional<String>>();
        try (Application app = Application.dialogs();
             Terminal screen = new Terminal(new Input(Key.TEXT, "Team"), new Input(Key.ENTER),
                     new Input(Key.ENTER), new Input(Key.ESCAPE))) {
            app.prompt("Name", first -> {
                answers.add(first);
                app.prompt("Code", second -> {
                    answers.add(second);
                    app.prompt("Comment", last -> {
                        answers.add(last);
                        app.exit();
                    });
                });
            });
            app.run(screen);
            assertEquals(List.of(java.util.Optional.of("Team"), java.util.Optional.of(""),
                    java.util.Optional.empty()), answers);
            assertTrue(screen.closed);
        }
    }

    @Test void systemHeadingAndQuitUseTheSamePolicyDuringARealSession() throws IOException {
        AtomicInteger count = new AtomicInteger();
        Command action = new Command("count", "Count", () -> true, () -> {});
        try (Terminal screen = new Terminal(new Input(Key.MNEMONIC, "y"), new Input(Key.END), new Input(Key.ENTER),
                new Input(Key.QUIT), new Input(Key.QUIT), new Input(Key.MNEMONIC, "s"));
             Application app = Application.events(Node.leaf("input", Controls.input("Name")), "input",
                     List.of(new Controls.Group("Actions", List.of(action))), ApplicationTest.class,
                     ThemeCatalogue.builtIns());
             Resources data = new Resources("fixture")) {
            app.onExit(request -> {
                if (count.incrementAndGet() == 1) {
                    request.cancel();
                } else {
                    assertTrue(data.post(request::complete));
                }
            });
            app.run(screen, data);
            assertEquals(2, count.get());
            assertTrue(screen.closed);
            assertTrue(data.closed());
        }
    }

    @Test void modalBlocksUserQuitButEndOfInputClosesWithoutWaitingForPolicy() throws IOException {
        AtomicInteger count = new AtomicInteger();
        try (Terminal screen = new Terminal(new Input(Key.QUIT), new Input(Key.ESCAPE),
                new Input(Key.QUIT), new Input(Key.QUIT));
             Application app = Application.dialogs()) {
            app.ask("Review?", answer -> {});
            app.onExit(request -> count.incrementAndGet());
            screen.eof = true;
            app.run(screen);
            assertEquals(1, count.get());
            assertTrue(screen.closed);
        }
    }

    @Test void confidentialSessionTransfersAndErasesEachEvent() throws IOException {
        Controls.Field field = Controls.password("Token");
        List<char[]> observed = new ArrayList<char[]>();
        field.secretChanges().observeSecret(event -> observed.add(field.copySecret()));
        try (Terminal screen = new Terminal(new Input(Key.TEXT), new Input(Key.QUIT));
             Application app = Application.canvas(Node.leaf("token", field), "token")) {
            char[] original = {'a', 'b'};
            screen.units.set(original);
            app.run(screen);
            assertArrayEquals(new char[]{'a', 'b'}, observed.getFirst());
            java.util.Arrays.fill(observed.getFirst(), '\0');
            assertArrayEquals(new char[2], original);
            assertEquals(0, field.copySecret().length);
            assertTrue(screen.closed);
        }
    }

    @Test void ownerUpdateCannotRedirectASecretToAnotherField() throws IOException {
        Controls.Field first = Controls.password("First");
        Controls.Field second = Controls.password("Second");
        AtomicInteger changes = new AtomicInteger();
        first.secretChanges().observeSecret(event -> changes.incrementAndGet());
        second.secretChanges().observeSecret(event -> changes.incrementAndGet());
        Node content = Node.rows("form", Node.leaf("first", first), Node.leaf("second", second));
        try (Terminal screen = new Terminal(new Input(Key.TEXT), new Input(Key.QUIT));
             Application app = Application.canvas(content, "first");
             Resources data = new Resources("fixture")) {
            char[] original = {'x'};
            screen.units.set(original);
            assertTrue(data.post(() -> app.root().focus("second")));
            app.run(screen, data);
            assertEquals(0, changes.get());
            assertArrayEquals(new char[1], original);
        }
    }

    @Test void applicationOverridesKeepMenuAndStatusInSync() {
        try (Application app = Application.desktop(ApplicationTest.class)) {
            Root root = app.root();
            paint(root);
            root.openSystemMenu("system");
            keys(root, Key.ENTER);
            assertTrue(paint(root).row(4).contains("Application Development"));
            keys(root, Key.ESCAPE);
            app.onSystem("theme-modernDark", a -> a.selectTheme("modernLight"));
            root.openSystemMenu("system");
            keys(root, Key.DOWN, Key.RIGHT, Key.ENTER);
            assertEquals("Modern Light", root.theme().name());
            assertTrue(paint(root).row(23).contains("Modern Light"));
            app.onSystem("glyph-modern", a -> a.root().glyphs(GlyphSet.EXTENDED));
            root.openSystemMenu("system");
            keys(root, Key.DOWN, Key.DOWN, Key.RIGHT, Key.ENTER);
            assertSame(GlyphSet.EXTENDED, root.glyphs());
            assertTrue(paint(root).row(23).contains("Modern Light"));
        }
    }

    private static final class Terminal implements Screen.Timed, Screen.Confidential {
        private final ArrayDeque<Input> input;
        private boolean closed;
        private boolean eof;
        private final java.util.concurrent.atomic.AtomicReference<char[]> units = new java.util.concurrent.atomic.AtomicReference<>();
        private boolean confidential;

        @Override public boolean endOfInput() { return eof && input.isEmpty(); }
        @Override public void confidential(boolean enabled) { confidential = enabled; }
        @Override public char[] takeSecret() {
            char[] result = units.getAndSet(null);
            if (result != null) {
                assertTrue(confidential);
            }
            return result;
        }

        Terminal(Input... events) {
            input = new ArrayDeque<>(List.of(events));
        }

        @Override public Profile profile() { return PROFILE; }
        @Override public Input read() { return input.removeFirst(); }
        @Override public Input poll(int timeoutMillis) { return input.pollFirst(); }
        @Override public void write(Frame.Run run) {}
        @Override public void flush() {}
        @Override public void close() { closed = true; }
    }
}
