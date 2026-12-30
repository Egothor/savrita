/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;

class SuggestionsQualificationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(48, 12, false, Palette.RGB, true);

    private static Controls.Choice field(Resources resources, Source<String, List<String>> provider) {
        Controls.Choice choice = Controls.combo("Query", List.of("Initial"), true);
        choice.value("");
        return choice.suggest(resources, provider);
    }

    private static Automation driver(Application app, Resources resources) {
        return new Automation(PROFILE, resources, app.root(), Automation.Capture.INTERNAL);
    }

    private static void send(Automation ui, Screen.Key key) {
        ui.send(new Screen.Input(key));
    }

    @Test
    void pointerAcceptsExactlyOneCandidateAndRetiresOnBlur() {
        try (Resources resources = new Resources("pointer")) {
            Controls.Choice choice = field(resources, (query, context) ->
                    Source.Work.direct(CompletableFuture.completedFuture(List.of("Alpha", "Alpine"))));
            Node tree = Node.rows("tree", Node.leaf("query", choice).size(1, 1, 0),
                    Node.leaf("other", Controls.input("Other")));
            try (Application app = Application.canvas(tree, "query"); Automation ui = driver(app, resources)) {
                List<Observation.ChoiceChange> events = new ArrayList<>();
                app.root().own(choice.observeSelection(events::add));
                ui.send(new Screen.Input(Screen.Key.TEXT, "Al"));
                assertTrue(ui.settle(2000));
                send(ui, Screen.Key.ENTER);
                assertTrue(choice.opened());
                assertEquals("Al", choice.value());
                ui.send(new Screen.Input(Screen.Key.CLICK, 14, 3));
                ui.send(new Screen.Input(Screen.Key.RELEASE, 14, 3));
                assertEquals("Alpine", choice.value());
                assertFalse(choice.opened());
                assertEquals(1, events.stream().filter(e -> e.kind() == Observation.ChoiceKind.COMMITTED).count());
                send(ui, Screen.Key.NEXT);
                assertEquals("other", app.root().focused());
                assertEquals(1, choice.rows());
                assertThrows(IllegalStateException.class, () -> choice.select(0));
                assertEquals("Alpine", choice.value());
            }
        }
    }

    @Test
    void queryAndCandidateBoundsAllowExactly4096Units() {
        List<String> maximum = IntStream.range(0, 32).mapToObj(i -> "a".repeat(126) + "%02d".formatted(i)).toList();
        assertEquals(4096, maximum.stream().mapToInt(String::length).sum());
        AtomicInteger requests = new AtomicInteger();
        try (Resources resources = new Resources("bounds")) {
            Controls.Choice choice = field(resources, (query, context) -> {
                requests.incrementAndGet();
                List<String> result = switch (query) {
                    case "count" -> {
                        List<String> excess = new ArrayList<>(maximum);
                        excess.add("x");
                        yield excess;
                    }
                    case "length" -> List.of("a".repeat(129));
                    case "total" -> {
                        List<String> excess = new ArrayList<>(maximum);
                        excess.set(0, maximum.getFirst() + "x");
                        yield excess;
                    }
                    default -> maximum;
                };
                return Source.Work.direct(CompletableFuture.completedFuture(result));
            });
            try (Application app = Application.canvas(Node.leaf("query", choice), "query");
                 Automation ui = driver(app, resources)) {
                ui.send(new Screen.Input(Screen.Key.TEXT, "x".repeat(128)));
                assertTrue(ui.settle(2000));
                assertEquals(32, choice.rows());
                ui.send(new Screen.Input(Screen.Key.TEXT, "x"));
                assertEquals(128, choice.value().length());
                assertEquals(1, requests.get());
                send(ui, Screen.Key.ENTER);
                send(ui, Screen.Key.END);
                assertEquals(maximum.getLast(), choice.highlight());
                send(ui, Screen.Key.ENTER);
                assertEquals(maximum.getLast(), choice.value());
                for (String query : List.of("count", "length", "total")) {
                    choice.value(query);
                    assertTrue(ui.settle(2000));
                    assertEquals(1, choice.rows());
                    assertThrows(IllegalStateException.class, () -> choice.select(0));
                    assertEquals(query, choice.value());
                }
                assertEquals(4, requests.get());
            }
        }
    }

    @Test
    void cancelledWorkerRemainsChargedUntilItsTerminationSignal() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(2);
        CompletableFuture<Void> retirement = new CompletableFuture<>();
        CompletableFuture<List<String>> stale = new CompletableFuture<>();
        AtomicInteger calls = new AtomicInteger();
        try (Resources resources = new Resources("budget")) {
            Source<String, List<String>> provider = (query, context) -> {
                calls.incrementAndGet();
                started.countDown();
                return new Source.Work<>(stale, retirement);
            };
            Controls.Choice choice = field(resources, provider);
            try (Application app = Application.canvas(Node.leaf("query", choice), "query");
                 Automation ui = driver(app, resources)) {
                ui.send(new Screen.Input(Screen.Key.TEXT, "a"));
                Resources.Read<String, List<String>> second = resources.resource();
                second.load("b", provider);
                assertTrue(started.await(2, TimeUnit.SECONDS));
                send(ui, Screen.Key.ESCAPE);
                List<Resources.Read<String, List<String>>> queue = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    Resources.Read<String, List<String>> read = resources.resource();
                    read.load("q" + i, provider);
                    queue.add(read);
                }
                Resources.Metrics charged = resources.metrics();
                assertEquals(2, charged.active());
                assertEquals(4, charged.pending());
                ui.send(new Screen.Input(Screen.Key.TEXT, "b"));
                ui.tick();
                assertEquals(2, calls.get());
                assertEquals(4, resources.metrics().pending());
                assertThrows(IllegalStateException.class, () -> choice.select(0));
                Resources.Read<String, List<String>> seventh = resources.resource();
                Resources.Read<String, List<String>> eighth = resources.resource();
                assertThrows(IllegalStateException.class, resources::resource);
                stale.complete(List.of("Obsolete"));
                ui.tick();
                assertEquals(2, resources.metrics().active());
                assertEquals("ab", choice.value());
                queue.forEach(Resources.Read::dispose);
                second.dispose();
                seventh.dispose();
                eighth.dispose();
                retirement.complete(null);
                assertTrue(ui.settle(2000));
                assertEquals(0, resources.metrics().active());
                assertEquals(0, resources.metrics().pending());
                System.out.println("Charged " + charged + ", eight scalar reads, retired " + resources.metrics());
            } finally {
                stale.complete(List.of());
                retirement.complete(null);
            }
        }
    }
}
