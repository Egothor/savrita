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

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.CheckBox;
import org.egothor.savrita.ui.ChoiceField;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.Secret;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.annotation.BindField;
import org.egothor.savrita.annotation.BindForm;
import org.egothor.savrita.annotation.Validate;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.Compose;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.InputForm;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Select;
import org.egothor.savrita.ui.TextField;
import org.egothor.savrita.ui.Toggle;
import org.egothor.savrita.ui.View;

/**
 * Edits a session's preferences in a draft bound to a saved record.
 *
 * The generated bindings populate the controls and collect a new record after validation.
 * Saving requests confirmation before applying the draft. The temporary token stays local
 * to the dialog and is excluded from the saved preferences.
 */
@BindForm(model = Settings.Saved.class)
@MenuGroup(id = "draft", label = "Draft", order = 0, context = true)
@Region(id = "settings", style = "window")
@Window(title = "Settings", x = 4, y = 3, width = 54, height = 20, minWidth = 32, minHeight = 12, focus = "workspace",
        footer = "Tab  Space select  Enter save  Ctrl-G cancel")
public final class Settings {
    private static final List<String> FILTERS = List.of("all", "even", "reverse");
    private final Root root;
    private final Runnable cancel;
    private final Consumer<Saved> apply;

    /**
     * Displays the workspace preference heading above the editor.
     * The label occupies the first row above the workspace editor.
     */
    @Part(order = 0, cells = 1)
    public final View title = Controls.label("Workspace preferences");

    /**
     * Edits the required workspace name, limited to 32 UTF-16 units after stripping whitespace.
     * The generated binding stores the stripped value in the saved record.
     */
    @BindField(trim = true)
    @Validate(required = 32)
    @Part(order = 1, cells = 2, style = "editable")
    public final TextField workspace = new TextField("Workspace");

    /**
     * Groups the general, alert and access settings in tab order.
     * The draft retains each page while the user switches tabs.
     */
    @Part(order = 2)
    public final Pages pages = new Pages();

    private final InputForm validation = SettingsBindings.validation(this);

    /**
     * Tab strip with three independent pages.
     * Each tab owns its own controls and retains their state when another tab is selected.
     */
    @Region(id = "tabs", layout = Compose.Layout.TABS, style = "tabs")
    public static final class Pages {
        /**
         * Creates independent controls for the three tabs of one settings draft.
         * The general page precedes the alerts and access pages.
         */
        public Pages() {}
        /**
         * Contains the filter, team, row spacing and notes controls.
         * The general page scrolls vertically when its allocation is too small.
         */
        @Part(order = 0) public final General general = new General();
        /**
         * Groups alert selection with the initial explorer view and retry options.
         * The lists precede a wrapping panel of numeric and storage controls.
         */
        @Part(order = 1) public final Alerts alerts = new Alerts();
        /**
         * Displays the session access policy alongside token and theme controls.
         * The access tab contains the only temporary token field in the draft.
         */
        @Part(order = 2, tabCaption = "Access") public final Access access = new Access();
    }

    /**
     * Scrollable general preferences.
     * The page combines a filter, a team selector, notifications, row spacing and notes.
     */
    @Region(id = "General", layout = Compose.Layout.SCROLL)
    public static final class General {
        /**
         * Creates a scrollable page with independent workspace controls.
         * Each instance starts with save notifications enabled.
         */
        public General() {}
        /**
         * Selects the record filter from all records, even records or reversed order.
         * The binding stores the selected filter text in the saved record.
         */
        @BindField
        @Part(order = 0, cells = 1, style = "editable")
        public final ChoiceField filter = new ChoiceField("Filter", FILTERS, ChoiceField.Kind.COMBO, 1);
        /**
         * Suggests Operations and Support while accepting a custom team name.
         * The editable choice accepts one value at a time.
         */
        @BindField
        @Part(order = 1, cells = 1, style = "editable")
        public final ChoiceField team = new ChoiceField("Team", List.of("Operations", "Support"),
                ChoiceField.Kind.EDITABLE, 1);
        /**
         * Enables save notifications by default and binds the choice to the saved preference.
         * The toggle supplies the saved notification flag.
         */
        @BindField("notifyEnabled")
        @Part(order = 2, cells = 1) public final Toggle notify = new Toggle("Notifications", true);
        /**
         * Selects either compact or comfortable row spacing.
         * The saved value is the index of the selected radio option.
         */
        @BindField
        @Part(order = 3, label = "Row spacing")
        public final ChoiceField density = new ChoiceField("Rows", List.of("Compact", "Comfortable"),
                ChoiceField.Kind.RADIO, 1);
        /**
         * Separates the row-spacing options from the notes editor.
         * The separator uses a single row and has no model binding.
         */
        @Part(order = 4, cells = 1) public final View separator = Controls.separator();
        /**
         * Edits multiline session notes in a five-row viewport with horizontal and vertical scrolling.
         * The draft stores the entered notes as a string.
         */
        @BindField
        @Part(order = 5, cells = 5, style = "editable")
        public final TextField notes = new TextField("Notes", TextField.Kind.MULTILINE);
    }

    /**
     * Bounded event and initial view preferences.
     * The first row group contains the selection lists and the remaining space holds the options panel.
     */
    @Region(id = "Alerts", layout = Compose.Layout.CANVAS)
    public static final class Alerts {
        /**
         * Creates the alert selection grid and the responsive options panel.
         * The two groups share the canvas of the alerts tab.
         */
        public Alerts() {}
        /**
         * Event and initial-view lists in a two-column grid.
         * The grid occupies four rows at the top of the alerts page.
         */
        @Part(order = 0, cells = 4) public final AlertLists lists = new AlertLists();
        /**
         * Arranges the threshold, retry count and storage option in a wrapping layout.
         * The panel wraps controls when the available width shrinks.
         */
        @Part(order = 1) public final AlertOptions options = new AlertOptions();
    }

    /**
     * Side-by-side alert and startup choices.
     * The lists use two grid columns with a two-cell gap.
     */
    @Region(id = "alertLists", layout = Compose.Layout.GRID, columns = 2, horizontalGap = 2)
    public static final class AlertLists {
        /**
         * Creates separate lists for event types and the initial explorer view.
         * The event list permits three selections and the view list permits one.
         */
        public AlertLists() {}
        /**
         * Stores the selected event categories for errors, timeouts and changes.
         * The binding records a set of zero-based option indices.
         */
        @BindField
        @Part(order = 0)
        public final ChoiceField alerts = new ChoiceField("Alerts", List.of("Errors", "Timeouts", "Changes"),
                ChoiceField.Kind.LIST, 3);
        /**
         * Selects at most one initial view from Table, List and Tree.
         * The binding records the selected index.
         */
        @BindField
        @Part(order = 1, label = "Initial view", style = "initialView")
        public final ChoiceField source = new ChoiceField("Source", List.of("Table", "List", "Tree"),
                ChoiceField.Kind.LIST, 1);
    }

    /**
     * Alert preferences wrap when the settings window is narrowed.
     * The flow layout allocates the threshold, retry count and storage option in that order.
     */
    @Region(id = "alertOptions", layout = Compose.Layout.FLOW, horizontalGap = 2)
    public static final class AlertOptions {
        /**
         * Creates the alert controls with a threshold of 50, two retries and local storage.
         * The slider and spinner have independent bounds.
         */
        public AlertOptions() {}
        /**
         * Sets the notification threshold from 0 to 100, initially 50.
         * The slider commits its integer position with the draft.
         */
        @BindField
        @Part(order = 0, cells = 28) public final Controls.NumberField threshold = Controls.slider("Threshold", 0, 100, 50);
        /**
         * Sets the number of retries from 0 to 10, initially two.
         * The spinner stores its current integer value in the saved record.
         */
        @BindField
        @Part(order = 1, cells = 18) public final Controls.NumberField retries = Controls.spinner("Retries", 0, 10, 2);
        /**
         * Use the remote fixture for record saves.
         * The checkbox starts unchecked before the bindings load the active preferences.
         */
        @BindField
        @Part(order = 2, cells = 20) public final CheckBox remoteStorage = new CheckBox("Remote storage", false);
    }

    /**
     * Read-only access details and temporary masked input.
     * The token is excluded from the saved model and the theme is applied after confirmation.
     */
    @Region(id = "accessPage")
    public static final class Access {
        /**
         * Creates the access display, masked token editor, theme selector and policy panel.
         * The draft initializer supplies the read-only account text.
         */
        public Access() {}
        /**
         * Displays the read-only session access label after the draft is loaded.
         * The settings dialog sets the value to Session only.
         */
        @Part(order = 0, cells = 1) public final TextField account = new TextField("Access");
        /**
         * Accepts an optional masked token matching the template {@code AA-####} for this dialog only.
         * The binding excludes this field from the saved record.
         */
        @Secret
        @Validate(template = "AA-####", optional = true)
        @Part(order = 1, cells = 1, style = "editable")
        public final TextField token = new TextField("Token AA-####", TextField.Kind.PASSWORD);
        /**
         * Selects the workbench theme to apply after confirmation.
         * The binding stores the selected index as the skin preference.
         */
        @BindField("skin")
        @Part(order = 2, cells = 1) public final Select appearance = new Select("Theme", Workbench.SETTINGS_THEMES);
        /**
         * Explains the lifetime of the token and session preferences.
         * The panel scrolls horizontally when the notices exceed its allocation.
         */
        @Part(order = 3) public final Policy policy = new Policy();
    }

    /**
     * Horizontal policy panel.
     * The first notice describes token disposal and the second describes session preferences.
     */
    @Region(id = "policy", layout = Compose.Layout.SCROLL, horizontal = true)
    public static final class Policy {
        /**
         * Creates a horizontal strip with separate notices for the token and preferences.
         * Each notice has a fixed cell allocation.
         */
        public Policy() {}
        /**
         * Explains that closing the settings dialog discards the local token.
         * The notice occupies 58 cells in the horizontal policy panel.
         */
        @Part(order = 0, cells = 58)
        public final View hint = Controls.label("The token is discarded when Settings closes.");
        /**
         * Explains that settings apply only to the current session.
         * The notice occupies 45 cells after the token notice.
         */
        @Part(order = 1, cells = 45)
        public final View hint2 = Controls.label("  Preferences apply to this session only.");
    }

    /**
     * Captures the preferences that survive confirmation of the settings draft.
     *
     * @param workspace trimmed workspace name
     * @param filter record filter identifier
     * @param team selected or entered team name
     * @param density zero-based row spacing selection
     * @param alerts selected event indices
     * @param source zero-based initial view selection
     * @param retries retry count from 0 to 10
     * @param threshold notification threshold from 0 to 100
     * @param notifyEnabled whether to show save notifications
     * @param remoteStorage whether to use the remote fixture
     * @param skin zero-based index in the workbench theme list
     * @param notes multiline session notes
     */
    record Saved(String workspace, String filter, String team, int density, Set<Integer> alerts,
                 int source, int retries, int threshold, boolean notifyEnabled, boolean remoteStorage, int skin, String notes) {
        static Saved defaults(boolean remoteStorage) {
            return new Saved("Explorer", "all", "Operations", 0, Set.of(), 0, 2, 50, true, remoteStorage, 0, "Review failed imports.\nNotify the support team.\nCheck batch.\nCheck the source before retrying an incomplete import.\nDone.");
        }
    }

    /**
     * Loads the saved preferences into an independent draft for one workbench window.
     *
     * @param saved current session preferences
     * @param skin active theme index, overriding the stored index
     * @param apply callback receiving the validated record after confirmation
     * @param cancel callback invoked when the user cancels the draft
     * @param root owning view tree for validation and confirmation
     */
    Settings(Saved saved, int skin, Consumer<Saved> apply, Runnable cancel, Root root) {
        this.root = root;
        this.apply = apply;
        SettingsBindings.load(this, saved);
        validation.markClean();
        pages.access.appearance.select(skin);
        pages.access.account.value("Session only");
        pages.access.account.readOnly(true);
        this.cancel = cancel;
    }

    @Action(id = "cancel", label = "Cancel", cancel = true, place = {
            @Place(group = "draft", order = 1), @Place(surface = Place.Surface.BUTTON, order = 1)})
    void cancel() {
        cancel.run();
    }

    @Action(id = "save", label = "Save", key = FunctionKey.F8, place = {
            @Place(group = "draft", order = 0), @Place(surface = Place.Surface.BUTTON, order = 0, primary = true)})
    void save() {
        if (!validation.validate(root)) {
            return;
        }
        Saved saved = SettingsBindings.read(this);
        root.confirm(new Rect(10, 6, 40, 6), "Apply settings for " + saved.workspace() + "?", () -> apply.accept(saved));
    }
}
