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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation.Subscription;
import org.egothor.savrita.ui.Observation.WindowKind;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.StatusBar;
import org.egothor.savrita.ui.Subscriptions;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StatusBarTest {
    private static Root root(StatusBar bar) {
        return new Root(Node.rows("desktop", Node.leaf("input", Controls.input("Name")),
                Node.leaf("status", bar).size(1, 1, 0)), "input", 1, 1, new Theme("split { separation: none }"));
    }

    private static Frame paint(Root root, int width) {
        Rect box = new Rect(0, 0, width, 8);
        root.update(box, Palette.RGB);
        Frame frame = new Frame(new Screen.Profile(width, 8, false, Palette.RGB));
        root.paint(frame, box);
        return frame;
    }

    @Test
    void rootAndStatusMayShareAnActionButCannotAssignDifferentActions() {
        Command help = new Command("help", "Help", () -> true, () -> {});
        Command other = new Command("other", "Other", () -> true, () -> {});
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, help)),
                List.of()));
        try (Root root = root(bar)) {
            assertThrows(IllegalArgumentException.class, () -> root.bind(FunctionKey.F1.input(), other));
            root.bind(FunctionKey.F1.input(), help);
            assertThrows(IllegalArgumentException.class, () -> bar.layout(
                    new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, other)), List.of())));
            assertTrue(paint(root, 60).row(7).contains("F1 Help"));
        }
    }

    @Test
    void rejectsDuplicateShortcutsAcrossGroupsWithoutReorderingItems() {
        StatusBar.Action save = new StatusBar.Action(FunctionKey.F2, new Command("save", "Save", () -> true, () -> {}));
        StatusBar.Action help = new StatusBar.Action(FunctionKey.F1, new Command("help", "Help", () -> true, () -> {}));
        StatusBar.Action duplicate = new StatusBar.Action(FunctionKey.F2, help.command());
        assertThrows(IllegalArgumentException.class, () -> new StatusBar.Layout(List.of(save), List.of(duplicate)));
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(save), List.of(help)));
        List<String> ids = new ArrayList<>();
        bar.addItemListener(event -> ids.add(event.id()));
        bar.update(new Rect(0, 0, 32, 1));
        assertEquals(List.of("save", "help"), ids);
    }

    @Test
    void removingAnItemListenerStopsLaterNotificationsOnly() {
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Text("clock", () -> "Now")), List.of()));
        List<StatusBar.Event> events = new ArrayList<>();
        java.util.function.Consumer<StatusBar.Event> listener = events::add;
        Rect box = new Rect(0, 0, 32, 1);
        bar.removeItemListener(listener);
        bar.addItemListener(listener);
        bar.update(box);
        bar.removeItemListener(listener);
        bar.removeItemListener(listener);
        bar.layout(new StatusBar.Layout(List.of(), List.of()));
        bar.update(box);
        assertEquals(List.of(StatusBar.Kind.ADDED), events.stream().map(StatusBar.Event::kind).toList());
    }

    @Test
    void keyboardAndMouseUseTheSameCommandAndReportOnlyActualChanges() {
        AtomicInteger calls = new AtomicInteger();
        Command command = new Command("save", "Save", () -> calls.get() < 2, calls::incrementAndGet);
        String[] clock = new String[]{"10:10:00"};
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F2, command)),
                List.of(new StatusBar.Text("clock", () -> clock[0]))));
        List<StatusBar.Event> events = new ArrayList<>();
        bar.addItemListener(events::add);
        List<StatusBar.LineChange> lines = new ArrayList<>();
        bar.addLineListener(lines::add);
        try (Root root = root(bar)) {
            Frame first = paint(root, 32);
            assertEquals(1, first.ink(1, 7).attributes() & 1);
            assertEquals(0, first.ink(5, 7).attributes() & 1);
            String row = first.row(7);
            assertTrue(row.startsWith(" F2 Save"));
            assertTrue(row.endsWith(clock[0]));
            paint(root, 32);
            assertEquals(2, events.size());
            root.handle(FunctionKey.F2.input());
            root.click(6, 7);
            Frame disabled = paint(root, 32);
            assertEquals(disabled.ink(1, 7), disabled.ink(5, 7));
            root.handle(FunctionKey.F2.input());
            root.click(2, 7);
            assertEquals(2, calls.get());
            assertEquals(2, events.stream().filter(e -> e.kind() == StatusBar.Kind.ACTIVATED).count());
            assertFalse(events.getLast().current().orElseThrow().enabled());
            clock[0] = "10:10:01";
            assertTrue(paint(root, 12).row(7).endsWith(clock[0]));
            assertEquals("clock", events.getLast().id());
            assertEquals("10:10:00", events.getLast().previous().orElseThrow().text());
            assertEquals(1, lines.size());
            assertEquals("input", root.focused());
        }
    }

    @Test
    void dialogOverridesTheLineAndItsShortcutsUntilDismissal() {
        AtomicInteger help = new AtomicInteger();
        AtomicInteger save = new AtomicInteger();
        StatusBar.Layout normal = new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F2,
                new Command("save", "Save", () -> true, save::incrementAndGet))), List.of());
        StatusBar.Layout context = new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1,
                new Command("help", "Help", () -> true, help::incrementAndGet)),
                new StatusBar.Text("hint", () -> "| Enter a name")), List.of());
        StatusBar bar = new StatusBar(normal);
        List<StatusBar.LineChange> lines = new ArrayList<>();
        java.util.function.Consumer<StatusBar.LineChange> listener = lines::add;
        bar.addLineListener(listener);
        bar.addLineListener(listener);
        try (Root root = root(bar)) {
            paint(root, 40);
            root.open(Node.leaf("name", Controls.input("Name")), "name", new Rect(2, 1, 20, 4), true)
                    .statusBar(context);
            assertTrue(paint(root, 40).row(7).contains("F1 Help | Enter a name"));
            root.handle(FunctionKey.F2.input());
            root.handle(FunctionKey.F1.input());
            root.click(4, 7);
            assertEquals(2, help.get());
            assertEquals(0, save.get());
            assertEquals("name", root.focused());
            root.dismiss();
            assertTrue(paint(root, 40).row(7).startsWith(" F2 Save"));
            root.handle(FunctionKey.F2.input());
            assertEquals(1, save.get());
            assertEquals(List.of(StatusBar.Mode.NORMAL, StatusBar.Mode.CONTEXTUAL, StatusBar.Mode.NORMAL),
                    lines.stream().map(change -> change.current().mode()).toList());
            assertTrue(lines.getFirst().previous().isEmpty());
            assertEquals(context, lines.getLast().previous().orElseThrow().layout());
            bar.removeLineListener(listener);
            bar.layout(context);
            paint(root, 40);
            assertEquals(3, lines.size());
        }
    }

    @Test
    void menuDoesNotCaptureInputWhenOnlyTheBarFits() {
        Controls.Menu menu = Controls.menu("File", List.of(new Controls.Group("File",
                List.of(new Command("open", "Open", () -> true, () -> {})))));
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(
                new StatusBar.Popup("file", FunctionKey.F8, menu, () -> true)), List.of()));
        try (Root root = root(bar)) {
            root.update(new Rect(0, 0, 40, 1), Palette.RGB);
            root.handle(FunctionKey.F8.input());
            assertFalse(menu.opened());
            paint(root, 40);
            root.handle(FunctionKey.F8.input());
            assertTrue(menu.opened());
            root.update(new Rect(0, 0, 40, 1), Palette.RGB);
            assertFalse(menu.opened());
        }
    }

    @Test
    void shortcutAndClickOpenTheMenuAboveTheBarWithoutMovingFocus() {
        AtomicInteger calls = new AtomicInteger();
        Controls.Menu menu = Controls.menu("File", List.of(new Controls.Group("File",
                List.of(new Command("open", "Open", () -> true, calls::incrementAndGet))))).bordered(true);
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(),
                List.of(new StatusBar.Popup("file", FunctionKey.F8, menu, () -> true))));
        List<StatusBar.Event> events = new ArrayList<>();
        bar.addItemListener(events::add);
        try (Root root = root(bar)) {
            paint(root, 40);
            root.handle(FunctionKey.F8.input());
            Frame frame = paint(root, 40);
            assertTrue(frame.row(5).contains("Open"));
            assertTrue(frame.row(7).contains("F8 File"));
            assertEquals(StatusBar.Kind.MENU_OPENED, events.getLast().kind());
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals(StatusBar.Kind.MENU_CLOSED, events.getLast().kind());
            paint(root, 40);
            root.click(36, 7);
            assertTrue(paint(root, 40).row(5).contains("Open"));
            root.click(12, 5);
            assertEquals(1, calls.get());
            assertEquals(StatusBar.Kind.MENU_CLOSED, events.getLast().kind());
            assertEquals("input", root.focused());
        }
    }

    private static StatusBar.Layout text(String id) {
        return new StatusBar.Layout(List.of(new StatusBar.Text(id, () -> id)), List.of());
    }

    private static Node windowContent(StatusBar bar) {
        return Node.rows("window", Node.leaf("name", Controls.input("Name")),
                Node.leaf("line", bar).size(1, 1, 0));
    }

    @Test
    void replacementRetiresOnlyTheRegistrationsOnThatWindowOccurrence() {
        StatusBar bar = new StatusBar(text("first"));
        List<String> manual = new ArrayList<>();
        List<String> managed = new ArrayList<>();
        bar.addItemListener(event -> manual.add(event.id()));
        try (Root root = root(new StatusBar(text("base")))) {
            Root.Window window = root.open(windowContent(bar), "name", new Rect(1, 1, 24, 6), false);
            Subscription prior = root.own(bar, () -> bar.observeItem(event -> managed.add("old:" + event.id())));
            paint(root, 40);
            root.replace("line", Node.leaf("line", new StatusBar(text("other"))));
            bar.layout(text("second"));
            bar.update(new Rect(0, 0, 24, 1));
            root.replace("line", Node.leaf("line", bar));
            root.own(bar, () -> bar.observeItem(event -> managed.add("new:" + event.id())));
            prior.close();
            bar.layout(text("third"));
            paint(root, 40);
            window.close();
            bar.layout(text("fourth"));
            bar.update(new Rect(0, 0, 24, 1));
            assertEquals(List.of("old:first", "new:second", "new:third"), managed);
            assertEquals(List.of("first", "first", "second", "second", "third", "third", "fourth"), manual);
        }
    }

    @Test
    void closingDuringDeliveryKeepsTheCurrentSnapshotAndDiscardsQueuedWork() {
        StatusBar bar = new StatusBar(text("first"));
        List<String> order = new ArrayList<>();
        try (Root root = root(bar)) {
            Subscription[] second = new Subscription[1];
            root.own(bar, () -> bar.observeLine(change -> {
                order.add("first");
                second[0].close();
                bar.layout(text("next"));
                root.update(new Rect(0, 0, 32, 8), Palette.RGB);
                root.replace("status", Node.leaf("status", new StatusBar(text("replacement"))));
            }));
            second[0] = root.own(bar, () -> bar.observeLine(change -> order.add("second")));
            root.own(bar, () -> bar.observeItem(event -> order.add(event.id())));
            paint(root, 32);
            assertEquals(List.of("first", "second"), order);
        }
    }

    @Test
    void independentLineSubscriptionsAreOrderedAndFailuresAreIsolated() {
        StatusBar bar = new StatusBar(text("first"));
        List<StatusBar.LineChange> events = new ArrayList<>();
        try (Root root = root(bar);
             Subscription manual = bar.observeLine(events::add)) {
            paint(root, 32);
            root.own(bar, () -> bar.observeLine(change -> {
                throw new IllegalStateException("private diagnostic");
            }));
            Subscription managed = root.own(bar, () -> bar.observeLine(events::add));
            assertNotSame(manual, managed);
            assertEquals(1, events.size());
            bar.layout(text("second"));
            paint(root, 32);
            assertEquals(3, events.size());
            assertEquals(events.get(1), events.get(2));
            managed.close();
            managed.close();
            bar.layout(text("third"));
            paint(root, 32);
            assertEquals(4, events.size());
        }
    }

    @Test
    void rejectsUnattachedViewsAndRollsBackARegistrationThatReplacesItsSource() {
        StatusBar bar = new StatusBar(text("first"));
        AtomicInteger calls = new AtomicInteger();
        try (Root root = root(bar)) {
            StatusBar missing = new StatusBar(text("missing"));
            assertThrows(IllegalArgumentException.class, () -> root.own(missing, () -> {
                calls.incrementAndGet();
                return missing.observeLine(change -> calls.incrementAndGet());
            }));
            assertThrows(IllegalArgumentException.class, () -> root.own(bar, () -> {
                root.replace("status", Node.leaf("status", missing));
                return bar.observeLine(change -> calls.incrementAndGet());
            }));
            bar.update(new Rect(0, 0, 24, 1));
            assertEquals(0, calls.get());
        }
    }

    @Test
    void sessionDisposalClosesEveryRegistrationOnceInReverseOrderEvenAfterFailure() {
        StatusBar bar = new StatusBar(text("first"));
        List<String> closed = new ArrayList<>();
        try (Root root = root(bar)) {
            Subscription first = root.own(() -> closed.add("model"));
            Subscription second = root.own(bar, () -> () -> {
                closed.add("view");
                throw new IllegalStateException("failed cleanup");
            });
            root.own(bar, () -> bar.observeItem(event -> closed.add("stale")));
            assertThrows(IllegalStateException.class, root::close);
            root.close();
            first.close();
            second.close();
            bar.update(new Rect(0, 0, 24, 1));
            assertEquals(List.of("view", "model"), closed);
        }
    }

    @Test
    void closingWindowDuringRootDeliveryRetiresItsCallbacksForLaterQueuedEvents() {
        StatusBar bar = new StatusBar(text("base"));
        List<String> order = new ArrayList<>();
        try (Root root = root(bar)) {
            Root.Window window = root.open(windowContent(new StatusBar(text("window"))), "name",
                    new Rect(1, 1, 24, 6), false);
            root.observeWindows(event -> {
                order.add("manual:" + event.kind());
                if (event.kind() == WindowKind.ZOOMED) {
                    window.unzoom();
                    window.close();
                }
            });
            Subscriptions listeners = new Subscriptions();
            listeners.add(root.observeWindows(event -> order.add("window:" + event.kind())));
            window.own(listeners);
            window.zoom();
            assertEquals(List.of("manual:ZOOMED", "window:ZOOMED", "manual:RESTORED",
                    "manual:DEACTIVATED", "manual:CLOSED"), order);
        }
    }

    @Test
    void legacyStatusFailuresStillPropagateAfterTheTypedSnapshot() {
        StatusBar bar = new StatusBar(text("first"));
        List<StatusBar.LineChange> lines = new ArrayList<>();
        bar.addLineListener(event -> {
            throw new IllegalStateException("legacy listener");
        });
        try (Root root = root(bar);
             Subscription listener = bar.observeLine(lines::add)) {
            assertNotNull(listener);
            assertThrows(IllegalStateException.class, () -> paint(root, 32));
            assertEquals(1, lines.size());
            assertEquals("first", lines.getFirst().current().layout().left().getFirst().id());
        }
    }
}
