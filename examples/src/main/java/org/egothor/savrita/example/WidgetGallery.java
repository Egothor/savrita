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

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.CheckBox;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DatePicker;
import org.egothor.savrita.ui.ErrorDisplay;
import org.egothor.savrita.ui.FilePicker;
import org.egothor.savrita.ui.BooleanValue;
import org.egothor.savrita.ui.GaugeFormat;
import org.egothor.savrita.ui.LineGauge;
import org.egothor.savrita.ui.Logo;
import org.egothor.savrita.ui.StatusBar;
import org.egothor.savrita.ui.TriStateCheck;
import org.egothor.savrita.ui.TriStateChanges;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Paragraph;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.ScrollBar;
import org.egothor.savrita.ui.Select;
import org.egothor.savrita.ui.Spinner;
import org.egothor.savrita.ui.SyntaxHighlighter;
import org.egothor.savrita.ui.TextChart;
import org.egothor.savrita.ui.TextField;
import org.egothor.savrita.ui.TextTable;
import org.egothor.savrita.ui.Toggle;
import org.egothor.savrita.ui.Tree;
import org.egothor.savrita.ui.View;
import org.egothor.savrita.ui.Virtual;
import org.egothor.savrita.ui.WaveText;

/**
 * Live, independently editable examples, grouped by the public widget names.
 * Each section groups the control with the presentation that reflects its current value.
 */
final class WidgetGallery {
    final Root.Window window;
    private String feedback = "";
    private int count;
    private String chosen = "No file selected";

    WidgetGallery(Root root, Resources data, Node charts, boolean modern, Clock time) {
        Command increment = new Command("increment", "Count", () -> true, () -> count++);
        Command reset = new Command("reset", "Reset", () -> count > 0, () -> count = 0);
        List<String> options = List.of("Daily", "Weekly", "Monthly");
        TextField input = new TextField("Name");
        input.value("Operations");
        TextField password = new TextField("Token", TextField.Kind.PASSWORD);
        password.setSecret(new char[]{'d', 'e', 'm', 'o'});
        TextField memo = new TextField("Notes", TextField.Kind.MULTILINE);
        memo.value("First line\nSecond line\nThird line\nFourth line\nLast line");
        Controls.Choice choices = Controls.list("Reports", options, 3);
        choices.selected(java.util.Set.of(0, 2));
        Controls.NumberField slider = Controls.slider("Volume", 0, 100, 65);
        Tree tree = new Tree(List.of(new Tree.Item("reports", "Reports", List.of(
                new Tree.Item("daily", "Daily", List.of()), new Tree.Item("weekly", "Weekly", List.of()),
                new Tree.Item("monthly", "Monthly", List.of()), new Tree.Item("archive", "Archive", List.of())))));
        tree.expand(true);
        TextTable table = new TextTable(List.of("Queue", "Owner"), List.of(
                List.of("Imports", "Operations"), List.of("Exports", "Support")));
        table.widths(16, 16);
        Virtual.Selection selection = new Virtual.Selection(data);
        long fileScope = data.epoch();
        FilePicker picker = FilePicker.progressive(data, "Reports", "Reports", (key, context, publish) -> {
            publish.accept(new FilePicker.Entry("Daily.csv", "Daily.csv", false));
            publish.accept(new FilePicker.Entry("Weekly.csv", "Weekly.csv", false));
        }, file -> chosen = file.name());
        String[] fileHelp = {"Loading reports"};
        picker.observe(change -> {
            if (change.kind() == FilePicker.Kind.LISTING) {
                fileHelp[0] = switch (change.after().status()) {
                    case READY -> "Enter selects a report";
                    case LOADING -> "Loading reports";
                    case PARTIAL -> "Enter selects a discovered report";
                    case EMPTY -> "No reports";
                    default -> "Reports unavailable";
                };
            }
        });
        WaveText wave = new WaveText("Savrita", () -> true);
        wave.intervalMillis(160);
        Controls.ActionBar actions = Controls.actionBar(List.of(increment, reset));
        String[] help = {"Count adds one click."};
        actions.addSelectionListener(change -> help[0] = change.current()
                .map(item -> item == increment ? "Count adds one click." : "Reset clears the counter.")
                .orElse("No action available."));
        CheckBox archive = new CheckBox("Include archived", true);
        Toggle notifications = new Toggle("Notifications", true);
        Controls.NumberField retries = Controls.spinner("Retries", 0, 10, 2);
        if (modern) {
            observe(archive, "Archive");
            observe(notifications, "Notifications");
            retries.observeInt(change -> feedback = "Retries " + change.current());
            slider.observeInt(change -> feedback = "Volume " + change.current() + "%");
            password.secretChanges().observeSecret(change -> feedback = "Token changed");
            actions.addSelectionListener(change -> feedback = help[0]);
        }
        DatePicker calendar = new DatePicker(LocalDate.now(time));
        calendar.today(calendar.value());
        Button countButton = new Button(increment);
        if (modern) {
            countButton.appearance(Button.Variant.PRIMARY, Button.Chrome.BRACKET);
        }
        ArrayList<Node> sections = new ArrayList<>(List.of(
                sample("button", "Button", 2, countButton),
                sample("value", "Label / Value", 1, Controls.value("Clicks", () -> Integer.toString(count))),
                Node.rows("actionsSection",
                        Node.leaf("actionsHeading", Controls.text(() -> "Action bar   " + help[0])).size(1, 1, 0),
                        Node.leaf("actions", actions).size(2, 2, 0)).size(4, 4, 0),
                sample("check", "CheckBox", 1, archive),
                sample("toggle", "Toggle", 1, notifications),
                sample("input", "TextField", 1, input),
                sample("password", "Password", 1, password),
                sample("memo", "Multiline text", 5, memo),
                sample("radio", "Radio buttons", 3, Controls.radio("Period", options)),
                sample("list", "Multiple selection", 3, choices),
                sample("combo", "Combo box", 1, Controls.combo("Period", options, false)),
                sample("editable", "Editable combo", 1, Controls.combo("Period", options, true)),
                sample("select", "Select", 1, new Select("Period", options)),
                sample("number", "Number spinner", 1, retries),
                sample("slider", "Slider", 1, slider),
                sample("progress", "Progress", 1, Controls.progress(slider::value)),
                sample("calendar", "DatePicker", 8, calendar),
                sample("table", "TextTable", 4, table),
                section("tree", "Tree / ScrollBar", 3, Node.columns("treeRows", Node.leaf("tree", tree),
                        Node.leaf("treeTrack", new ScrollBar(ScrollBar.Axis.VERTICAL, tree.scrollModel())).size(1, 1, 0))),
                Node.rows("fileSection",
                        Node.leaf("fileHeading", Controls.text(() -> "FilePicker   " + fileHelp[0])).size(1, 1, 0),
                        Node.leaf("file", picker).size(3, 3, 0)).size(5, 5, 0),
                sample("selection", "Status", 1, Controls.status(() -> data.epoch() == fileScope
                        ? chosen : "No file selected")),
                sample("virtualList", "Virtual list", 4, new Virtual(data,
                        new Records(Records.Kind.LIST, null), "all", selection, Virtual.Mode.LIST)),
                sample("virtualTable", "Virtual table", 4, new Virtual(data,
                        new Records(Records.Kind.TABLE, null), "all", selection, Virtual.Mode.TABLE, 12, 14, 8)),
                sample("virtualTree", "Virtual tree", 4, new Virtual(data,
                        new Records(Records.Kind.TREE, null), "all", selection, Virtual.Mode.TREE)),
                section("charts", "Tabs / TextChart / LineGauge", modern ? 10 : 8, charts),
                sample("spark", modern ? "Hourly load (%)   08-13   0-100" : "Sparkline", 1, new TextChart(TextChart.Kind.SPARKLINE, 10, 30, 60, 90, 50, 20)),
                section("horizontal", "Horizontal scroll", 2, Node.scroll("horizontal", true,
                        Node.leaf("wide", Controls.label("A long line of text can extend beyond the window. "
                                + "Drag the thumb to reveal the rest of the line.")).size(120, 120, 0))),
                sample("paragraph", "Paragraph", 2, new Paragraph("A paragraph wraps to the available width. "
                        + "Resize the window to see the text reflow.")),
                section("syntax", "SyntaxHighlighter", 2, Node.leaf("syntax",
                        new Paragraph("int count = 3; // retries\nreturn \"Count: \" + count;")
                                .highlight(SyntaxHighlighter.javaLines())).style("surface", "source")),
                sample("error", "ErrorDisplay", 3, new ErrorDisplay("Import failed", "The file is unavailable.")),
                sample("spinner", "Spinner", 1, new Spinner("Loading", () -> true, "Ready")),
                sample("wave", "WaveText", 1, wave),
                sample("logo", "Logo", 5, new Logo("Savrita")),
                sample("separator", "Separator", 1, Controls.separator()),
                sample("statusbar", "Status bar", 1, Controls.statusBar(new StatusBar.Layout(
                        List.of(new StatusBar.Action(FunctionKey.F8, reset)), List.of()))),
                Node.group("menuSection", "Menu", Node.menuBar("galleryBar",
                        Node.leaf("counterMenu", Controls.menu("Actions", List.of(
                                new Controls.Group("Counter", List.of(increment, reset))))),
                        Node.leaf("resetMenu", Controls.menu("Reset", List.of(
                                new Controls.Group("Counter", List.of(reset))))))).size(3, 3, 0)));
        if (modern) {
            sections.add(extraSamples(slider));
        }
        Node samples = Node.scroll("gallery", false, sections.toArray(Node[]::new));
        try {
            window = root.open(samples.wheelStep(3).style("split", "window"), "button", new Rect(6, 5, modern ? 64 : 58, 18), false);
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            picker.close();
            throw rejected;
        }
        if (modern) {
            StatusBar.Text hint = new StatusBar.Text("galleryHelp", () -> feedback.isEmpty()
                    ? "Tab moves   Space activates   Page Down scrolls" : feedback);
            window.statusBar(new StatusBar.Layout(List.of(hint),
                    List.of(new StatusBar.Action(FunctionKey.F8, reset))));
        }
        window.onDismiss(window::close);
        window.title("Widget gallery").footer("Tab  Space  Page Up / Down  Esc close");
    }

    void focusChanged() {
        feedback = "";
    }

    private void observe(BooleanValue flag, String label) {
        flag.observeBoolean(change -> feedback = label + (change.current() ? " on" : " off"));
    }

    private static Node extraSamples(Controls.NumberField slider) {
        TextField summary = new TextField("Report");
        summary.value("Daily imports");
        summary.readOnly(true);
        TextField disabled = new TextField("Destination");
        disabled.enabled(false);
        TriStateCheck mixed = new TriStateCheck("All queues", TriStateChanges.State.MIXED);
        ArrayList<Node> gauges = new ArrayList<Node>();
        for (GaugeFormat.Style style : GaugeFormat.Style.values()) {
            GaugeFormat format = new GaugeFormat(style.name() + " %3d%% %s", style);
            gauges.add(Node.leaf("gauge" + style, new LineGauge(slider::value, format)).size(1, 1, 0));
        }
        ArrayList<Node> indicators = new ArrayList<Node>();
        for (Spinner.Style style : Spinner.Style.values()) {
            Spinner spinner = Spinner.styled(style.name(), () -> true, "Ready", style);
            indicators.add(Node.leaf("spinner" + style, spinner).size(1, 1, 0));
        }
        return Node.rows("extra",
                sample("mixed", "Partial selection", 1, mixed),
                sample("summary", "Read only", 1, summary),
                sample("disabled", "Disabled", 1, disabled),
                sample("busy", "Activity", 1, Controls.busy("Checking files")),
                sample("stale", "Last known state", 1, Controls.status(Controls.Status.STALE, () -> "Queue capacity")),
                section("formats", "Volume (%)", gauges.size(), Node.rows("gaugeStyles", gauges.toArray(Node[]::new))),
                section("indicators", "Activity indicators", indicators.size(),
                        Node.rows("spinnerStyles", indicators.toArray(Node[]::new))))
                .size(29, 29, 0);
    }

    private static Node sample(String id, String title, int height, View view) {
        return section(id, title, height, Node.leaf(id, view));
    }

    private static Node section(String id, String title, int height, Node body) {
        Node heading = Node.leaf(id + "Heading", Controls.label(title)).size(1, 1, 0);
        // Fixed children leave the final row empty in the inherited window surface.
        return Node.rows(id + "Section", heading, body.size(height, height, 0)).size(height + 2, height + 2, 0);
    }
}
