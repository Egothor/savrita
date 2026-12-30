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

import conflux.Key;
import conflux.shared.SharedContext;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.*;
import org.egothor.savrita.annotation.*;
import org.egothor.savrita.annotation.Form;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@MenuGroup(id = "edit", label = "Edit", order = 0)
class LiveBindingsTest {
    @Test
    void sharedAndWatchDeclarationsRetainTheirTargets() throws NoSuchFieldException, NoSuchMethodException {
        assertEquals("TITLE", getClass().getDeclaredField("caption").getAnnotation(Bind.class).key());
        Watch watch = getClass().getDeclaredMethod("changed", String.class).getAnnotation(Watch.class);
        assertEquals("TITLE", watch.key());
        assertArrayEquals(new String[]{"subject"}, watch.targets());
    }

    @Shared static final Key<String> TITLE = Key.of("title", String.class);
    @Shared static final Key<Boolean> ACTIVE = Key.of("active", Boolean.class);
    @Shared static final Key<Integer> COUNT = Key.of("count", Integer.class);
    @Bind(key = "ACTIVE") final CheckBox active = new CheckBox("Active", false);
    @Bind(key = "COUNT") final Controls.NumberField count = Controls.spinner("Count", 0, 100, 0);
    @Bind(key = "TITLE") final TextField caption = new TextField("Title");
    private String latest;
    private int calls;
    private int actions;

    @Watch(key = "TITLE", targets = {"subject"})
    void changed(String value) {
        latest = value;
        calls++;
    }

    @Action(id = "save", label = "Save", key = FunctionKey.F8, enabledBy = "ready",
            place = {@Place(group = "edit", order = 0), @Place(surface = Place.Surface.STATUS, order = 0)})
    void save() {
        actions++;
    }

    boolean ready() {
        return latest != null;
    }

    private static final Rect BOX = new Rect(0, 0, 80, 24);

    private static Frame paint(Root root) {
        root.update(BOX, Palette.MONO);
        Frame frame = new Frame(new Screen.Profile(80, 24, true));
        root.paint(frame, BOX);
        return frame;
    }

    @Test
    void subscriptionsCoalesceOnOwnerAndStopWithTheirWindow() throws Exception {
        try (Resources data = new Resources("fixture"); SharedContext shared = SharedContext.create(error -> {
            throw new AssertionError(error);
        }); Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            shared.publish(TITLE, "Initial");
            shared.publish(ACTIVE, true);
            shared.publish(COUNT, 42);
            Root.Window window = root.open(Node.rows("panel", Node.leaf("caption", caption),
                    Node.leaf("active", active), Node.leaf("count", count),
                    Node.leaf("subject", Controls.text(() -> latest))), "caption", new Rect(1, 1, 40, 6), false);
            Live live = LiveBindingsTestLive.attach(this, root, data, shared);
            assertTrue(active.checked());
            assertEquals(42, count.value());
            shared.remove(ACTIVE);
            assertFalse(active.checked());
            assertEquals("Initial", caption.value());
            ArrayList<Observation.TextChange> changes = new ArrayList<>();
            caption.textChanges().observeText(changes::add);
            assertEquals("Initial", latest);
            assertEquals(1, calls);
            paint(root);
            root.focusBase("base");
            paint(root);
            for (int i = 0; i < 16; i++) {
                assertTrue(data.post(() -> {}));
            }
            Thread worker = Thread.startVirtualThread(() -> {
                shared.publish(TITLE, "Pending");
                shared.publish(TITLE, "Latest");
            });
            worker.join();
            assertEquals("Initial", latest);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!"Latest".equals(latest) || !"Latest".equals(caption.value())) {
                assertTrue(System.nanoTime() < deadline);
                data.advance();
                Thread.sleep(2);
            }
            assertEquals(2, calls);
            assertEquals("base", root.focused());
            shared.remove(TITLE);
            assertEquals(Observation.Cause.BINDING, changes.getFirst().cause());
            assertNull(latest);
            assertEquals("", caption.value());
            window.close();
            shared.publish(TITLE, "Closed");
            assertEquals(3, calls);
            live.close();
            assertThrows(IllegalStateException.class, () -> live.every(100, () -> {}, "subject"));
        }
    }

    @Test
    void registrySharesAvailabilityAndCommandIdentity() {
        ActionSet actions = LiveBindingsTestActions.create(this);
        assertSame(actions.command("save"), actions.group("edit").getFirst());
        assertEquals("F8", actions.shortcuts().label(actions.command("save")));
        assertTrue(actions.handle(FunctionKey.F8.input()));
        assertEquals(0, this.actions);
        latest = "Ready";
        assertTrue(actions.handle(FunctionKey.F8.input()));
        assertEquals(1, this.actions);
        assertThrows(IllegalArgumentException.class, () -> actions.command("missing"));
        assertTrue(actions.group("missing").isEmpty());
        assertFalse(actions.handle(new Screen.Input(Screen.Key.ENTER)));
    }

    /**
     * A generated window owns a local gesture, a subscription and a targetless timer.
     * The title subscription controls focus eligibility while a ten-millisecond timer counts ticks.
     */
    @MenuGroup(id = "commands", label = "Commands", order = 0, resource = "count.menu")
    @Label("sample.title")
    @Window(title = "Live sample", width = 32, height = 12, focus = "name")
    @Region(id = "sample", style = "window")
    public static final class Sample {
        @Shared static final Key<String> TITLE = Key.of("sample-title", String.class);
        /**
         * A control whose focus depends on the latest title.
         * Removing the shared title disables the field.
         */
        @Part(order = 0)
        public final TextField name = new TextField("Name");
        /**
         * Fallback when the first field is disabled.
         * The second field stays eligible when the shared title disappears.
         */
        @Part(order = 1)
        public final TextField fallback = new TextField("Fallback");
        int calls;
        int ticks;

        @Label("count.label")
        @Action(id = "count", label = "Count", key = FunctionKey.F9, place = {
                @Place(group = "commands", order = 0), @Place(surface = Place.Surface.BUTTON, order = 0),
                @Place(surface = Place.Surface.STATUS, order = 0)})
        void count() {
            calls++;
        }

        @Watch(key = "TITLE", targets = "name", update = UpdateKind.ELIGIBILITY)
        void changed(String value) {
            name.enabled(value != null);
        }

        @Every(milliseconds = 10)
        void tick() {
            ticks++;
        }
    }

    /**
     * A window remains owned even when its caller does not retain the handle.
     * Publishing after root closure must leave the disabled field unchanged.
     */
    @Test
    void rootCloseReleasesAWindowWithoutAnExternalHandle() {
        try (Resources data = new Resources("fixture"); SharedContext shared = SharedContext.create(error -> {
            throw new AssertionError(error);
        })) {
            Sample sample = new Sample();
            shared.publish(Sample.TITLE, "Initial");
            try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
                SampleWindow.open(root, sample, data, shared);
                paint(root);
                assertEquals(2, root.windows());
                shared.remove(Sample.TITLE);
                assertFalse(sample.name.focusable());
            }
            shared.publish(Sample.TITLE, "After close");
            assertFalse(sample.name.focusable());
            data.advance();
            assertEquals(0, sample.ticks);
        }
    }

    @Test
    void generatedWindowsIsolateActionsAndLiveRegistrations() throws Exception {
        try (Resources data = new Resources("fixture"); SharedContext shared = SharedContext.create(error -> {
            throw new AssertionError(error);
        }); Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(".window { border-style: line }"))) {
            shared.publish(Sample.TITLE, "Initial");
            Sample first = new Sample();
            Sample second = new Sample();
            Root.Window a = SampleWindow.open(root, first, data, shared);
            UiOptions ui = new UiOptions(java.util.Map.of("sample.title", "Ukazka", "count.label", "Pocet",
                    "count.menu", "Prikazy"), java.util.Map.of("count", FunctionKey.F2));
            Root.Window b = SampleWindow.open(root, second, data, shared, ui);
            Frame frame = paint(root);
            assertTrue(java.util.stream.IntStream.range(0, 24).anyMatch(y -> frame.row(y).contains("Ukazka")));
            assertTrue(java.util.stream.IntStream.range(0, 24).anyMatch(y -> frame.row(y).contains("Pocet")),
                    () -> java.util.stream.IntStream.range(0, 24).mapToObj(frame::row).toList().toString());
            ActionSet actions = SampleActions.create(second, ui);
            assertSame(actions.command("count"), actions.group("commands").getFirst());
            assertEquals("F2", actions.shortcuts().label(actions.command("count")));
            root.handle(FunctionKey.F9.input());
            assertEquals(0, second.calls);
            root.handle(FunctionKey.F2.input());
            assertEquals(0, first.calls);
            assertEquals(1, second.calls);
            b.close();
            paint(root);
            root.handle(FunctionKey.F9.input());
            assertEquals(1, first.calls);
            assertEquals(1, second.calls);
            shared.remove(Sample.TITLE);
            paint(root);
            assertEquals("fallback", root.focused());
            assertTrue(second.name.focusable());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (first.ticks == 0) {
                assertTrue(System.nanoTime() < deadline);
                data.advance();
                Thread.sleep(2);
            }
            assertEquals(0, second.ticks);
            a.close();
            shared.publish(Sample.TITLE, "Closed");
            assertFalse(first.name.focusable());
            assertEquals(1, root.windows());
        }
    }

    /**
     * Tests typed dependencies, including a forward reference and reordered captions.
     * The item precedes the fields that determine its availability and options.
     *
     * @param item choice whose available values depend on the name
     * @param active whether editing is enabled
     * @param name input that determines the available options
     */
    @Label("choices.title")
    @Form(title = "Typed choices")
    record Choices(@EnabledBy(value = "editable", inputs = {"active", "name"})
                   @Label("item.label") @Choice(source = "options", inputs = {"name"}) String item,
                   boolean active, String name) {
        static boolean editable(boolean active, String name) {
            return active && !name.isBlank();
        }

        static java.util.List<String> options(String name) {
            return switch (name) {
                case "B" -> java.util.List.of("second", "first");
                case "C" -> java.util.List.of("first");
                default -> java.util.List.of("third", "first", "second");
            };
        }
    }

    @Test
    void removedChoiceBlocksSaveUntilReplaced() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(".window { border-style: line }"))) {
            AtomicReference<Choices> result = new AtomicReference<>();
            UiOptions ui = new UiOptions(java.util.Map.of("choices.title", "Volby", "item.label", "Polozka"),
                    java.util.Map.of("save", FunctionKey.F2));
            ChoicesForm.open(root, new Choices("second", true, "A"), result::set, java.util.Map.of(), ui);
            Frame frame = paint(root);
            assertTrue(java.util.stream.IntStream.range(0, 24).anyMatch(y -> frame.row(y).contains("Volby")));
            assertTrue(java.util.stream.IntStream.range(0, 24).anyMatch(y -> frame.row(y).contains("Polozka")));
            root.focus("name");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.BACKSPACE));
            root.handle(new Screen.Input(Screen.Key.TEXT, "C"));
            paint(root);
            root.handle(FunctionKey.F2.input());
            Frame invalid = paint(root);
            assertTrue(java.util.stream.IntStream.range(0, 24)
                    .anyMatch(y -> invalid.row(y).contains("Select an available option")));
            assertNull(result.get());
            root.handle(new Screen.Input(Screen.Key.TEXT, " "));
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            paint(root);
            root.handle(FunctionKey.F2.input());
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(new Choices("first", true, "C"), result.get());
        }
    }

    @Test
    void typedChoicesUseDraftValuesAndPreserveSelectionByCaption() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            AtomicReference<Choices> result = new AtomicReference<>();
            Draft<Choices> draft = ChoicesForm.open(root, new Choices("second", true, "A"), result::set);
            paint(root);
            root.focus("item");
            root.focus("name");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.BACKSPACE));
            paint(root);
            assertThrows(IllegalArgumentException.class, () -> root.focus("item"));
            root.handle(new Screen.Input(Screen.Key.TEXT, "B"));
            paint(root);
            root.focus("item");
            draft.save();
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(new Choices("second", true, "B"), result.get());
        }
    }

    @Form(title = "Conditional")
    record Conditional(boolean enabled, @EnabledBy("enabled") @Input(required = true) String name) {}

    @Test
    void disabledFieldRestoresLastValidValueAndLocalSaveBeatsGlobalShortcut() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            AtomicReference<Conditional> result = new AtomicReference<>();
            new Shortcuts(java.util.Map.of(FunctionKey.F2, new Command("global", "Global", () -> true,
                    () -> fail("Global shortcut")))).bind(root);
            UiOptions ui = new UiOptions(java.util.Map.of(), java.util.Map.of("save", FunctionKey.F2));
            ConditionalForm.open(root, new Conditional(true, "A"), result::set, java.util.Map.of(), ui);
            paint(root);
            root.focus("name");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.TEXT, "B"));
            paint(root);
            root.handle(new Screen.Input(Screen.Key.BACKSPACE));
            root.handle(new Screen.Input(Screen.Key.BACKSPACE));
            paint(root);
            root.focus("enabled");
            root.handle(new Screen.Input(Screen.Key.TEXT, " "));
            paint(root);
            root.handle(FunctionKey.F2.input());
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(new Conditional(false, "AB"), result.get());
        }
    }

    @Form(title = "Chain")
    record Chain(@Page("First") @Label(page = "first") @Choice(source = "items", inputs = {"middle"}) String item,
                 @Page("First") @Choice(source = "items", inputs = {"name"}) String middle,
                 @Page("Second") @Label(page = "second") @Input(trim = true) String name) {
        static java.util.List<String> items(String value) {
            return value.equals("A") ? java.util.List.of("A", "B") : java.util.List.of("B");
        }
    }

    @Test
    void dependentChoicesAndTranslatedTabsKeepTheirIdentity() {
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1, new Theme(""))) {
            UiOptions ui = new UiOptions(java.util.Map.of("first", "Same", "second", "Same"), java.util.Map.of());
            Draft<Chain> draft = ChainForm.open(root, new Chain("A", "A", " A "), value -> fail(),
                    java.util.Map.of(), ui);
            Frame frame = paint(root);
            assertTrue(java.util.stream.IntStream.range(0, 24).anyMatch(y -> frame.row(y).indexOf("Same") >= 0
                    && frame.row(y).indexOf("Same") != frame.row(y).lastIndexOf("Same")));
            root.focus("name");
            root.handle(new Screen.Input(Screen.Key.END));
            root.handle(new Screen.Input(Screen.Key.BACKSPACE));
            root.handle(new Screen.Input(Screen.Key.BACKSPACE));
            root.handle(new Screen.Input(Screen.Key.TEXT, "B"));
            draft.save();
            assertEquals("middle", root.focused());
            paint(root);
            root.handle(new Screen.Input(Screen.Key.TEXT, " "));
            paint(root);
            root.handle(new Screen.Input(Screen.Key.ENTER));
            draft.save();
            assertEquals("item", root.focused());
        }
    }

    @Test
    void recordFormValidatesConfirmsAndCancels() {
        ReportOptions model = new ReportOptions("Daily", true, 0, "records", ReportOptions.Format.CSV,
                Set.of(ReportOptions.Column.OWNER), "Memo");
        AtomicReference<ReportOptions> value = new AtomicReference<>();
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")), "base", 1, 1,
                new Theme(".window { border-style: line } split { separation: none }"))) {
            Draft<ReportOptions> draft = ReportOptionsForm.open(root, model, value::set);
            paint(root);
            draft.save();
            assertEquals("rows", root.focused());
            assertNull(value.get());
            root.handle(new Screen.Input(Screen.Key.UP));
            paint(root);
            root.handle(FunctionKey.F8.input());
            paint(root);
            assertEquals(3, root.windows());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals(1, root.windows());
            assertEquals(1, value.get().rows());
            assertEquals(model.columns(), value.get().columns());
            assertEquals(model.format(), value.get().format());
            assertEquals(model.notes(), value.get().notes());
            assertThrows(IllegalStateException.class, draft::save);
            Draft<ReportOptions> canceled = ReportOptionsForm.open(root, model, value::set);
            canceled.cancel();
            assertEquals(1, value.get().rows());
            assertEquals(1, root.windows());
        }
    }
}
