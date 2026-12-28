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

import static org.junit.jupiter.api.Assertions.*;

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.annotation.BindField;
import org.egothor.savrita.annotation.BindForm;
import org.egothor.savrita.annotation.Validate;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.Compose;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;

class ComposeTest {
    /**
     * Separates localized tab captions from the field
     * IDs used by focus traversal.
     */
    @Region(id = "tabs", layout = Compose.Layout.TABS)
    public static final class NamedPages {
        /**
         * Uses a Czech caption while retaining
         * the ID {@code overview}.
         */
        @Part(order = 0, tabCaption = "Přehled")
        public final View overview = Controls.input("Title");
        /**
         * Uses a wide glyph to exercise tab
         * measurement and focus by ID.
         */
        @Part(order = 1, tabCaption = "中")
        public final View details = Controls.input("Details");
    }

    @Test
    void annotatedTabCaptionsAreIndependentOfPageIds() throws NoSuchFieldException {
        Part part = NamedPages.class.getField("details").getAnnotation(Part.class);
        assertEquals("中", part.tabCaption());
        Rect box = new Rect(0, 0, 30, 4);
        try (Root root = new Root(Compose.build(new NamedPages()), "tabs", 1, 1, new Theme(""))) {
            Frame frame = new Frame(new Screen.Profile(30, 4, false));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("Přehled"));
            assertTrue(frame.row(0).contains("中·"));
            root.handle(new Screen.Input(Screen.Key.RIGHT));
            root.update(box, frame.profile().palette());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals("details", root.focused());
        }
    }

    /**
     * Docks a heading above a nested grid to compare
     * annotated and programmatic geometry.
     */
    @Region(id = "dashboard", layout = Compose.Layout.DOCK)
    public static final class Dashboard {
        /**
         * Reserves one row at the top of
         * the dashboard.
         */
        @Part(order = 0, dock = Node.Dock.TOP, cells = 1)
        public final View heading = Controls.label("Header");
        /**
         * Occupies the center of the dock
         * below the heading.
         */
        @Part(order = 1)
        public final Tiles tiles = new Tiles();
    }

    /**
     * Places two fields in adjacent columns
     * separated by a two-cell gap.
     */
    @Region(id = "tiles", layout = Compose.Layout.GRID, columns = 2, horizontalGap = 2, verticalGap = 1)
    public static final class Tiles {
        /**
         * Occupies the left grid cell.
         * The fixture isolates this declaration for the composition test.
         */
        @Part(order = 0) public final View first = Controls.input("A");
        /**
         * Occupies the right grid
         * cell.
         */
        @Part(order = 1) public final View second = Controls.input("B");
    }

    @Test
    void annotatedGridAndDockUseTheSameGeometryAsProgrammaticNodes() throws NoSuchFieldException {
        Region region = Tiles.class.getAnnotation(Region.class);
        assertEquals(2, region.columns());
        assertEquals(2, region.horizontalGap());
        assertEquals(1, region.verticalGap());
        assertEquals(Node.Dock.TOP, Dashboard.class.getField("heading").getAnnotation(Part.class).dock());
        Rect box = new Rect(0, 0, 24, 4);
        try (Root root = new Root(Compose.build(new Dashboard()), "first", 1, 1, new Theme(""))) {
            Frame frame = new Frame(new Screen.Profile(24, 4, true));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("Header"));
            assertTrue(frame.row(1).contains("A:"));
            assertTrue(frame.row(1).contains("B:"));
            root.click(15, 1);
            assertEquals("second", root.focused());
        }
    }

    /**
     * Provides one-row fields for testing page
     * navigation in a two-row viewport.
     */
    @Region(id = "pages", layout = Compose.Layout.CANVAS, overflow = Node.Overflow.PAGES)
    public static final class Pages {
        /**
         * Receives initial focus on the first page.
         * The field provides the focus target for the default-command test.
         */
        @Part(order = 0, cells = 1) public final View first = Controls.input("A");
        /**
         * Becomes visible after a single
         * page-down event.
         */
        @Part(order = 1, cells = 1) public final View second = Controls.input("B");
        /**
         * Completes the three-page
         * sequence.
         */
        @Part(order = 2, cells = 1) public final View third = Controls.input("C");
    }

    @Test
    void annotatedCanvasSupportsPaging() {
        assertEquals(Node.Overflow.PAGES, Pages.class.getAnnotation(Region.class).overflow());
        Rect box = new Rect(0, 0, 24, 2);
        try (Root root = new Root(Compose.build(new Pages()), "first", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            root.handle(new Screen.Input(Screen.Key.PAGE_DOWN));
            root.update(box, org.egothor.savrita.render.Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(24, 2, true));
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("B:"));
            assertTrue(frame.row(1).contains("2/3"));
        }
    }

    /**
     * Combines a nested region and a supplied node with an action
     * that reads the current field value.
     */
    @Region(id = "settings")
    public static final class Settings {
        private String saved;

        /**
         * Copies the display name only when the field
         * contains nonblank text.
         */
        @Part(order = 3, cells = 1)
        public final View save = Controls.button(new Command("apply", "Apply",
                () -> !this.account.name.value().isBlank(), () -> saved = this.account.name.value()));

        /**
         * Shows the current display name
         * without committing it.
         */
        @Part(order = 2, cells = 1)
        public final Node preview = Node.leaf("preview", Controls.text(() -> this.account.name.value()));

        /**
         * Groups the display name and
         * alert preference.
         */
        @Part(order = 1, label = "Account")
        public final Account account = new Account();

        /**
         * Occupies the first row despite
         * being declared last.
         */
        @Part(order = 0, cells = 1)
        public final View title = Controls.label("Preferences");
    }

    /**
     * Separates keyboard traversal order from the
     * horizontal layout order.
     */
    @Region(id = "account", horizontal = true)
    public static final class Account {
        /**
         * Receives focus first although it follows the
         * alert control in the layout.
         */
        @Part(order = 1, id = "name", tab = 0)
        public final Controls.Field name = Controls.input("Display name");

        /**
         * Appears first in the layout and follows
         * the name in tab order.
         */
        @Part(order = 0, tab = 1)
        public final Controls.Check alerts = Controls.checkbox("Alerts", false);
    }

    private static Node direct(Settings settings) {
        Account account = settings.account;
        return Node.rows("settings",
                Node.leaf("title", settings.title).size(1, 1, 0),
                Node.group("account-group", "Account", Node.columns("account",
                        Node.leaf("alerts", account.alerts).tabOrder(1),
                        Node.leaf("name", account.name).tabOrder(0))),
                settings.preview.size(1, 1, 0),
                Node.leaf("save", settings.save).size(1, 1, 0));
    }

    private static String exercise(Settings settings, Node tree) {
        Screen.Profile profile = new Screen.Profile(64, 7, true);
        Rect box = new Rect(0, 0, 64, 7);
        try (Root root = new Root(tree, "name", 20, 4, new Theme("split { separation: none }"))) {
            root.update(box, profile.palette());
            root.handle(new Screen.Input(Screen.Key.TEXT, "Ada"));
            root.update(box, profile.palette());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals("alerts", root.focused());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertTrue(settings.account.alerts.checked());
            assertEquals("Ada", settings.account.name.value());
            root.handle(new Screen.Input(Screen.Key.NEXT));
            assertEquals("save", root.focused());
            root.handle(new Screen.Input(Screen.Key.ENTER));
            assertEquals("Ada", settings.saved);
            Frame frame = new Frame(profile);
            root.update(box, profile.palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("Preferences"));
            assertTrue(frame.row(5).contains("Ada"));
            StringBuilder output = new StringBuilder();
            for (int row = 0; row < 7; row++) {
                output.append(frame.row(row));
            }
            return output.toString();
        }
    }

    @Test void typedSettingsUseTheSameCompositionAndRouting() {
        Settings explicit = new Settings();
        String expected = exercise(explicit, direct(explicit));
        for (int i = 0; i < 2; i++) {
            Settings declared = new Settings();
            assertEquals(expected, exercise(declared, Compose.build(declared)));
        }
    }

    @Test void explicitMetadataIncludesLayoutAndOrder() throws NoSuchFieldException {
        Region region = Account.class.getAnnotation(Region.class);
        assertEquals("account", region.id());
        assertTrue(region.horizontal());
        Part part = Account.class.getField("name").getAnnotation(Part.class);
        assertEquals(1, part.order());
        assertEquals("name", part.id());
        assertEquals(0, part.tab());
        assertEquals(0, part.cells());
        assertEquals("", part.label());
    }

    /**
     * Introduces a recursive region that
     * composition must reject.
     */
    @Region(id = "cycle")
    public static final class Cycle {
        /**
         * References the enclosing instance
         * to close the cycle.
         */
        @Part(order = 0) public final Cycle child = this;
    }

    /**
     * Declares two parts with the
     * same layout order.
     */
    @Region(id = "duplicate")
    public static final class Duplicate {
        /**
         * Establishes the occupied
         * order zero.
         */
        @Part(order = 0) public final View first = Controls.label("One");
        /**
         * Repeats order zero with a
         * distinct field ID.
         */
        @Part(order = 0) public final View second = Controls.label("Two");
    }

    /**
     * Supplies an unsupported part type to exercise
     * declaration validation.
     */
    @Region(id = "invalid")
    public static final class Invalid {
        /**
         * Carries a plain string where composition
         * requires a view, node or region.
         */
        @Part(order = 0) public final String text;

        Invalid(String text) {
            this.text = text;
        }
    }

    /**
     * Tests rejection of a private part even when the
     * containing region is public.
     */
    @Region(id = "hidden")
    public static final class Hidden {
        @Part(order = 0) private final View field = Controls.input("Name");
    }

    /**
     * Uses a null part to test validation
     * before ownership transfer.
     */
    @Region(id = "nulls")
    public static final class Missing {
        /**
         * Remains uninitialized when
         * composition starts.
         */
        @Part(order = 0) public View field;
    }

    /**
     * Reuses the region ID as a
     * child ID.
     */
    @Region(id = "collision")
    public static final class Collision {
        /**
         * Inherits the conflicting ID from
         * the field name.
         */
        @Part(order = 0) public final View collision = Controls.label("Wrong ID");
    }

    /**
     * Tests rejection of a static control shared
     * across region instances.
     */
    @Region(id = "staticField")
    public static final class StaticField {
        private StaticField() {}

        /**
         * Supplies a class-level control instead
         * of an instance part.
         */
        @Part(order = 0) public static final View field = Controls.label("Static");
    }

    /**
     * Declares distinct positions with the
     * same explicit node ID.
     */
    @Region(id = "ambiguous")
    public static final class Ambiguous {
        /**
         * Claims the shared ID at
         * order zero.
         */
        @Part(order = 0, id = "shared") public final View first = Controls.label("One");
        /**
         * Duplicates the first part’s
         * ID at order one.
         */
        @Part(order = 1, id = "shared") public final View second = Controls.label("Two");
    }

    /**
     * Combines a region and a leaf view in one type to
     * test ambiguous ownership.
     */
    @Region(id = "mixed")
    public static final class Mixed implements View {
        /**
         * Supplies a child to an object that also
         * implements the leaf contract.
         */
        @Part(order = 0) public final View field = Controls.input("Name");
        @Override public void paint(Canvas canvas) {}
    }

    /**
     * Tests that a rejected sibling leaves the supplied node
     * available for another tree.
     */
    @Region(id = "partial")
    public static final class Partial {
        /**
         * Provides the reusable node that precedes
         * the invalid sibling.
         */
        @Part(order = 0, cells = 1) public final Node field = Node.leaf("name", Controls.input("Name"));
        /**
         * Remains null to force
         * validation failure.
         */
        @Part(order = 1) public View other;
    }

    @Test void invalidSiblingLeavesSuppliedNodeUntouched() {
        Partial partial = new Partial();
        assertThrows(IllegalArgumentException.class, () -> Compose.build(partial));
        Node tree = Node.rows("app", partial.field, Node.leaf("end", Controls.label("End")).size(1, 1, 0));
        try (Root root = new Root(tree, "name", 1, 1, new Theme("split { separation: none }"))) {
            Rect box = new Rect(0, 0, 30, 5);
            Frame frame = new Frame(new Screen.Profile(30, 5, true));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(4).contains("End"));
        }
    }

    /**
     * Requests horizontal placement for tabs, a combination
     * rejected during composition.
     */
    @Region(id = "invalidLayout", layout = Compose.Layout.TABS, horizontal = true)
    public static final class InvalidLayout {
        /**
         * Provides a valid child so the layout
         * is the only error.
         */
        @Part(order = 0) public final View input = Controls.input("Value");
    }

    /**
     * Supplies an invalid style token on an
     * otherwise valid field.
     */
    @Region(id = "invalidStyle")
    public static final class InvalidStyle {
        /**
         * Contains a punctuation character in its
         * declared style name.
         */
        @Part(order = 0, style = "bad!style") public final View input = Controls.input("Value");
    }

    @Test void rejectsInvalidDeclarationsBeforeTransfer() {
        assertThrows(IllegalArgumentException.class, () -> Compose.build(new InvalidLayout()));
        assertThrows(IllegalArgumentException.class, () -> Compose.build(new InvalidStyle()));
        for (Object invalid : new Object[]{new Cycle(), new Duplicate(), new Invalid("plain"), new Hidden(),
                new Missing(), new Collision(), new StaticField(), new Ambiguous(), new Mixed(), new Object()}) {
            assertThrows(IllegalArgumentException.class, () -> Compose.build(invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> Compose.build(null));
    }

    /**
     * Uses a named grid with a spanning first row and
     * an empty lower-left cell.
     */
    @Region(id = "named", layout = Compose.Layout.GRID, areas = {"first first", ". second"})
    public static final class Named {
        /**
         * Spans both columns of the
         * first row.
         */
        @Part(order = 0) public final View first = Controls.input("A");
        /**
         * Occupies the lower-right
         * cell.
         */
        @Part(order = 1) public final View second = Controls.input("B");
    }

    @Test
    void annotationsPlaceNamedAreasByFieldId() {
        assertArrayEquals(new String[]{"first first", ". second"}, Named.class.getAnnotation(Region.class).areas());
        assertEquals(0, Tiles.class.getAnnotation(Region.class).areas().length);
        Rect box = new Rect(0, 0, 24, 4);
        try (Root root = new Root(Compose.build(new Named()), "first", 1, 1, new Theme(""))) {
            Frame frame = new Frame(new Screen.Profile(24, 4, true));
            root.update(box, frame.profile().palette());
            root.paint(frame, box);
            assertTrue(frame.row(0).contains("A:"));
            assertTrue(frame.row(2).substring(12).contains("B:"));
            root.click(20, 0);
            assertEquals("first", root.focused());
            root.click(15, 2);
            assertEquals("second", root.focused());
        }
    }

    /**
     * Distinguishes a bound model value from a temporary input
     * that still requires validation.
     */
    @BindForm(model = Sample.Value.class)
    @Region(id = "sample")
    public static final class Sample {
        record Value(String name) {}
        /**
         * Binds the stripped name and requires 1
         * to 32 UTF-16 units.
         */
        @Part(order = 0) @BindField(trim = true) @Validate(required = 32)
        public final Controls.Field name = Controls.input("Name");
        /**
         * Accepts an optional token matching {@code AA-####}
         * without storing it in the model.
         */
        @Part(order = 1) @Validate(template = "AA-####", optional = true)
        public final Controls.Field token = Controls.input("Token");
    }

    @Test
    void bindingMetadataDistinguishesModelValuesAndTemporaryInputs() throws NoSuchFieldException {
        assertEquals(Sample.Value.class, Sample.class.getAnnotation(BindForm.class).model());
        java.lang.reflect.Field name = Sample.class.getField("name");
        BindField binding = name.getAnnotation(BindField.class);
        assertEquals("", binding.value());
        assertTrue(binding.trim());
        Validate required = name.getAnnotation(Validate.class);
        assertEquals(32, required.required());
        assertEquals("", required.template());
        assertFalse(required.optional());
        java.lang.reflect.Field token = Sample.class.getField("token");
        assertNull(token.getAnnotation(BindField.class));
        Validate optional = token.getAnnotation(Validate.class);
        assertEquals(0, optional.required());
        assertEquals("AA-####", optional.template());
        assertTrue(optional.optional());
    }
}
