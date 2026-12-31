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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.egothor.savrita.ui.Observation.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ObservationTest {
    private static final Rect BOX = new Rect(0, 0, 48, 12);
    private static final Rect WINDOW = new Rect(3, 2, 32, 6);
    private static final Theme THEME = new Theme("split { separation: none } .window { border-style: line }");

    private static Root root() {
        return new Root(Node.rows("tree", Node.leaf("one", Controls.input("A")),
                Node.leaf("two", Controls.input("B"))), "one", 1, 1, THEME);
    }

    private static Frame paint(Root root) {
        root.update(BOX, Palette.MONO);
        Frame frame = new Frame(new Screen.Profile(48, 12, false));
        root.paint(frame, BOX);
        return frame;
    }

    @Test
    void scopedSnapshotsAreOrderedAndFailuresDoNotReplayOrCancel() {
        try (Root root = root()) {
            paint(root);
            List<String> order = new ArrayList<>();
            Consumer<FocusChange> second = e -> order.add("second:" + e.current().id());
            Consumer<FocusChange> late = e -> order.add("late:" + e.current().id());
            Subscription[] remove = new Subscription[1];
            root.observeFocus(e -> {
                order.add("first:" + e.current().id());
                if (e.current().id().equals("two")) {
                    remove[0].close();
                    root.observeFocus(late);
                    root.focus("one");
                    throw new IllegalStateException("private diagnostic");
                }
            });
            remove[0] = root.observeFocus(second);
            root.observeFocus(second);
            root.focus("one");
            assertTrue(order.isEmpty());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals(List.of("first:two", "second:two", "first:one", "late:one"), order);
            assertEquals("one", root.focused());
            remove[0].close();
            assertThrows(NullPointerException.class, () -> root.observeFocus(null));
        }
    }

    @Test
    void branchingFeedbackIsRejectedBeforeCommitAndFanOutIsUnrestricted() {
        try (Root root = root()) {
            AtomicInteger fanout = new AtomicInteger();
            for (int i = 0; i < 300; i++) {
                root.observeFocus(event -> fanout.incrementAndGet());
            }
            AtomicInteger committed = new AtomicInteger();
            AtomicInteger rejected = new AtomicInteger();
            AtomicInteger events = new AtomicInteger();
            AtomicInteger stack = new AtomicInteger();
            AtomicInteger maximum = new AtomicInteger();
            Subscription feedback = root.observeFocus(event -> {
                maximum.accumulateAndGet(stack.incrementAndGet(), Math::max);
                events.incrementAndGet();
                for (int i = 0; i < 2; i++) {
                    String next = root.focused().equals("one") ? "two" : "one";
                    try {
                        root.focus(next);
                        committed.incrementAndGet();
                    } catch (IllegalStateException limit) {
                        rejected.incrementAndGet();
                        assertNotEquals(next, root.focused());
                        break;
                    }
                }
                stack.decrementAndGet();
            });
            root.focus("two");
            assertEquals(1, maximum.get());
            assertEquals(128, committed.get());
            assertEquals(committed.get() + 1, events.get());
            assertEquals(events.get() * 300, fanout.get());
            assertTrue(rejected.get() > 0);
            feedback.close();
            root.focus("one");
            assertEquals((events.get() + 1) * 300, fanout.get());
        }
    }

    @Test
    void lifetimeAndOwnerChecksPreventStaleDelivery() throws InterruptedException {
        AtomicInteger calls = new AtomicInteger();
        try (Root root = root()) {
            Observation.Subscription subscription = root.observeFocus(event -> calls.incrementAndGet());
            AtomicInteger errors = new AtomicInteger();
            Thread thread = Thread.ofPlatform().start(() -> {
                try {
                    subscription.close();
                } catch (IllegalStateException failure) {
                    errors.incrementAndGet();
                }
            });
            thread.join();
            assertEquals(1, errors.get());
            root.focus("two");
            assertEquals(1, calls.get());
            subscription.close();
            root.focus("one");
            assertEquals(1, calls.get());
        }
    }

    @Test
    void qualifiedFocusAndVisibilityTrackReplacementAndNestedDialogs() {
        try (Root root = root()) {
            paint(root);
            List<NodeChange> states = new ArrayList<>();
            List<FocusChange> focus = new ArrayList<>();
            List<ScopeChange> scopes = new ArrayList<>();
            List<WindowChange> windows = new ArrayList<>();
            List<DialogOutcome> dialogs = new ArrayList<>();
            root.observeFocus(focus::add);
            root.observeNodes(states::add);
            root.observeScope(scopes::add);
            root.observeWindows(windows::add);
            root.observeDialogs(dialogs::add);
            Target original = root.focusTarget();
            root.replace("one", Node.leaf("one", new TextField("Replacement")));
            assertNotEquals(original, root.focusTarget());
            assertEquals(1, focus.size());
            root.enabled("one", false);
            paint(root);
            assertTrue(states.stream().anyMatch(e -> e.target().id().equals("one") && !e.current().enabled()));
            assertEquals("two", root.focused());
            int count = states.size();
            paint(root);
            assertEquals(count, states.size());
            root.visible("one", false);
            paint(root);
            assertTrue(states.stream().anyMatch(e -> e.target().id().equals("one") && !e.current().visible()));
            Root.Window floating = root.open(Node.leaf("two", new TextField("Other")).style("surface", "window"),
                    "two", WINDOW, false).title("Inspector");
            paint(root);
            assertNotEquals(original.scope(), root.activeScope());
            floating.zoom();
            floating.unzoom();
            assertTrue(windows.stream().anyMatch(e -> e.kind() == WindowKind.ZOOMED));
            assertTrue(windows.stream().anyMatch(e -> e.kind() == WindowKind.RESTORED));
            AtomicInteger confirmed = new AtomicInteger();
            root.confirm(WINDOW, "Save?", confirmed::incrementAndGet);
            root.message(WINDOW, "Nested", false);
            paint(root);
            assertThrows(IllegalStateException.class, floating::close);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, confirmed.get());
            assertEquals(List.of(DialogResult.CONFIRMED, DialogResult.CONFIRMED),
                    dialogs.stream().map(DialogOutcome::result).toList());
            assertEquals("two", root.focused());
            assertEquals(floating, root.activeWindow().orElseThrow());
            floating.close();
            assertEquals(original.scope(), root.activeScope());
            assertEquals(6, scopes.size());
            assertEquals(WindowKind.CLOSED, windows.getLast().kind());
        }
    }

    @Test
    void actualInvocationOutcomesAndLegacyOrderingSurviveFailureAndDenial() {
        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean allowed = new AtomicBoolean(true);
        Command command = new Command("save", "Save", allowed::get, () -> {
            if (calls.incrementAndGet() == 2) {
                throw new IllegalArgumentException("private");
            }
        });
        Controls.ActionBar bar = Controls.actionBar(List.of(command));
        Button button = new Button(command);
        ArrayList<Observation.Activation> outcomes = new ArrayList<Activation>();
        ArrayList<Observation.Activation> local = new ArrayList<Activation>();
        ArrayList<Button.Kind> legacy = new ArrayList<>();
        button.addListener(e -> legacy.add(e.kind()));
        bar.observeActivation(local::add);
        try (Root root = new Root(Node.rows("tree", Node.leaf("button", button), Node.leaf("bar", bar)),
                "button", 1, 1, THEME)) {
            root.observeCommands(outcomes::add);
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertThrows(IllegalArgumentException.class, () -> root.handle(new Screen.Input(Screen.Key.ENTER)));
            assertEquals(List.of(Button.Kind.PRESSED, Button.Kind.RELEASED_WITH_ACTION,
                    Button.Kind.PRESSED, Button.Kind.RELEASED_WITHOUT_ACTION), legacy);
            root.focus("bar");
            paint(root);
            allowed.set(false);
            // Disabled bars cannot receive routed input. A direct attempt rechecks the command.
            bar.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(List.of(Result.COMPLETED, Result.FAILED, Result.DENIED),
                    outcomes.stream().map(Activation::result).toList());
            assertEquals(1, local.size());
            assertEquals(outcomes.getLast(), local.getFirst());
            assertEquals(2, calls.get());
            root.replace("bar", Node.leaf("bar", new TextField("Other")));
            allowed.set(true);
            bar.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, local.size());
            assertEquals(3, outcomes.size());
        }
    }

    @Test
    void menuSamplesMarksOnceAndReportsPreviewDismissalAndActionSeparately() {
        AtomicBoolean checked = new AtomicBoolean();
        AtomicInteger reads = new AtomicInteger();
        AtomicInteger calls = new AtomicInteger();
        Command action = new Command("toggle", "Toggle", () -> true, calls::incrementAndGet);
        Controls.Menu parent = Controls.menu("Main", List.of(new Controls.Group("A", List.of(
                new Command("more", "More", () -> true, () -> {})))));
        Controls.Menu child = parent.submenu("more", List.of(new Controls.Group("B", List.of(action))));
        child.check("toggle", () -> {
            reads.incrementAndGet();
            return checked.get();
        });
        ArrayList<Observation.ItemChange> changes = new ArrayList<ItemChange>();
        ArrayList<Observation.MenuChange> interactions = new ArrayList<MenuChange>();
        parent.observeItems(changes::add);
        parent.observeInteractions(interactions::add);
        try (Root root = new Root(Node.leaf("menu", parent), "menu", 1, 1, THEME)) {
            paint(root);
            root.openMenu("menu");
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            paint(root);
            assertEquals(1, reads.get());
            assertTrue(changes.isEmpty());
            checked.set(true);
            paint(root);
            assertEquals(2, reads.get());
            assertEquals(1, changes.size());
            assertEquals(Controls.Menu.CheckState.CHECKED, changes.getFirst().current().check());
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals(Dismissal.ESCAPE, interactions.getLast().dismissal());
            assertEquals(0, calls.get());
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, calls.get());
            assertEquals(Controls.Menu.Kind.ACTIVATED, interactions.getLast().kind());
            assertEquals(1, interactions.getLast().level());
        }
    }

    @Test
    void oldRemovalHandleCannotRemoveANewRegistration() {
        try (Root root = root()) {
            AtomicInteger count = new AtomicInteger();
            Consumer<FocusChange> listener = event -> count.incrementAndGet();
            Observation.Subscription old = root.observeFocus(listener);
            old.close();
            root.observeFocus(listener);
            old.close();
            root.focus("two");
            assertEquals(1, count.get());
        }
    }

    @Test
    void retainedDialogCommandCannotDismissAnUnrelatedScope() {
        try (Root root = root()) {
            AtomicInteger calls = new AtomicInteger();
            Root.Window dialog = root.confirm(WINDOW, "Save?", calls::incrementAndGet);
            Command retained = dialog.actionBar("actions").selected().orElseThrow();
            Root.Window nested = root.message(WINDOW, "Nested", false);
            paint(root);
            assertFalse(retained.invoke());
            nested.close();
            assertEquals("actions", root.focused());
            dialog.close();
            root.message(WINDOW, "Other", false);
            assertFalse(retained.invoke());
            assertEquals(0, calls.get());
            assertEquals(2, root.windows());
            root.dismiss();
            assertEquals("one", root.focused());
        }
    }

    @Test
    void popupSubscriptionsSurviveDismissalAndRetireWithTheBar() {
        AtomicInteger count = new AtomicInteger();
        Command action = new Command("a", "Act", () -> true, count::incrementAndGet);
        Controls.Menu menu = Controls.menu("Actions", List.of(new Controls.Group("A", List.of(action))));
        StatusBar status = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Popup("menu",
                FunctionKey.F2, menu, () -> true)), List.of()));
        ArrayList<Observation.MenuChange> events = new ArrayList<MenuChange>();
        menu.observeInteractions(events::add);
        Node tree = Node.rows("tree", Node.leaf("input", new TextField("Field")),
                Node.leaf("status", status).size(1, 1, 0));
        try (Root root = new Root(tree, "input", 1, 1, THEME)) {
            ArrayList<Observation.Activation> outcomes = new ArrayList<Activation>();
            root.observeCommands(outcomes::add);
            paint(root);
            root.handle(FunctionKey.F2.input());
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ESCAPE));
            paint(root);
            assertEquals(2, events.size());
            root.handle(FunctionKey.F2.input());
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(5, events.size());
            assertEquals(1, outcomes.size());
            root.handle(FunctionKey.F2.input());
            paint(root);
            root.replace("status", Node.leaf("status", Controls.label("Replacement")));
            assertFalse(menu.opened());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, count.get());
            int before = events.size();
            menu.open();
            menu.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(before, events.size());
            assertEquals(1, outcomes.size());
        }
    }

    @Test
    void legacyMenuFailureStillPropagatesAfterACommittedTypedSnapshot() {
        Command command = new Command("first", "First", () -> true, () -> {});
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("A", List.of(command))));
        ArrayList<Observation.MenuChange> events = new ArrayList<MenuChange>();
        menu.observeInteractions(events::add);
        menu.addMenuListener(event -> {
            throw new IllegalStateException("legacy");
        });
        assertThrows(IllegalStateException.class, menu::open);
        assertTrue(menu.opened());
        assertEquals(1, events.size());
        assertEquals("first", events.getFirst().current());
    }

    @Test
    void reentrantMenuAdmissionDoesNotLeavePartialFocus() {
        Command command = new Command("first", "First", () -> true, () -> {});
        Controls.Menu menu = Controls.menu("Menu", List.of(new Controls.Group("A", List.of(command))));
        Node tree = Node.rows("tree", Node.leaf("one", new TextField("One")), Node.leaf("two", new TextField("Two")),
                Node.leaf("menu", menu));
        try (Root root = new Root(tree, "one", 1, 1, THEME)) {
            AtomicInteger consumed = new AtomicInteger();
            root.observeFocus(event -> {
                if (consumed.getAndIncrement() == 0) {
                    for (int i = 0; i < 127; i++) {
                        root.focus("two");
                    }
                    root.openMenu("menu");
                    assertThrows(IllegalStateException.class, () -> root.focus("one"));
                }
            });
            root.focus("two");
            assertTrue(menu.opened());
            assertEquals("menu", root.focused());
            assertEquals(2, consumed.get());
        }
    }

    @Test
    void tabEventsCarryQualifiedStripAndCause() {
        Observation.Target strip = new Target(new ScopeId(this, 1, false), "tabs", 2);
        TabChange change = new TabSelection(strip, null, strip, Cause.LAYOUT);
        assertEquals(strip, change.strip());
        assertEquals(Cause.LAYOUT, change.cause());
        assertEquals(ValidationCode.REJECTED, new Validation(strip, false, true, Cause.KEYBOARD).code());
    }
}
