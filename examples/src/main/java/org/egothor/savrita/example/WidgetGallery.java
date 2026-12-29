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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.CheckBox;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DatePicker;
import org.egothor.savrita.ui.ErrorDisplay;
import org.egothor.savrita.ui.FilePicker;
import org.egothor.savrita.ui.Logo;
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
    private int count;
    private String chosen = "No file selected";

    WidgetGallery(Root root, Resources data, Node charts) {
        Command increment = new Command("increment", "Count", () -> true, () -> count++);
        Command reset = new Command("reset", "Reset", () -> count > 0, () -> count = 0);
        List<String> options = List.of("Daily", "Weekly", "Monthly");
        TextField input = new TextField("Name");
        input.value("Operations");
        TextField password = new TextField("Token", TextField.Kind.PASSWORD);
        password.value("demo");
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
        FilePicker picker = new FilePicker(data, "Reports", (key, context) ->
                Source.Work.direct(CompletableFuture.completedFuture(List.of(
                        new FilePicker.Entry("Daily.csv", "Daily.csv", false),
                        new FilePicker.Entry("Weekly.csv", "Weekly.csv", false)))),
                file -> chosen = file.name());
        WaveText wave = new WaveText("Savrita", () -> true);
        wave.intervalMillis(160);
        Controls.ActionBar actions = Controls.actionBar(List.of(increment, reset));
        String[] help = {"Count adds one click."};
        actions.addSelectionListener(change -> help[0] = change.current()
                .map(item -> item == increment ? "Count adds one click." : "Reset clears the counter.")
                .orElse("No action available."));
        Node samples = Node.scroll("gallery", false,
                sample("button", "Button", 2, new Button(increment)),
                sample("value", "Label / Value", 1, Controls.value("Clicks", () -> Integer.toString(count))),
                Node.rows("actionsSection",
                        Node.leaf("actionsHeading", Controls.text(() -> "Action bar   " + help[0])).size(1, 1, 0),
                        Node.leaf("actions", actions).size(2, 2, 0)).size(4, 4, 0),
                sample("check", "CheckBox", 1, new CheckBox("Include archived", true)),
                sample("toggle", "Toggle", 1, new Toggle("Notifications", true)),
                sample("input", "TextField", 1, input),
                sample("password", "Password", 1, password),
                sample("memo", "Multiline text", 5, memo),
                sample("radio", "Radio buttons", 3, Controls.radio("Period", options)),
                sample("list", "Multiple selection", 3, choices),
                sample("combo", "Combo box", 1, Controls.combo("Period", options, false)),
                sample("editable", "Editable combo", 1, Controls.combo("Period", options, true)),
                sample("select", "Select", 1, new Select("Period", options)),
                sample("number", "Number spinner", 1, Controls.spinner("Retries", 0, 10, 2)),
                sample("slider", "Slider", 1, slider),
                sample("progress", "Progress", 1, Controls.progress(slider::value)),
                sample("calendar", "DatePicker", 8, new DatePicker(LocalDate.now())),
                sample("table", "TextTable", 4, table),
                section("tree", "Tree / ScrollBar", 3, Node.columns("treeRows", Node.leaf("tree", tree),
                        Node.leaf("treeTrack", new ScrollBar(ScrollBar.Axis.VERTICAL, tree)).size(1, 1, 0))),
                sample("file", "FilePicker", 3, picker),
                sample("selection", "Status", 1, Controls.status(() -> chosen)),
                sample("virtualList", "Virtual list", 4, new Virtual(data,
                        new Records(Records.Kind.LIST, null), "all", selection, Virtual.Mode.LIST)),
                sample("virtualTable", "Virtual table", 4, new Virtual(data,
                        new Records(Records.Kind.TABLE, null), "all", selection, Virtual.Mode.TABLE, 12, 14, 8)),
                sample("virtualTree", "Virtual tree", 4, new Virtual(data,
                        new Records(Records.Kind.TREE, null), "all", selection, Virtual.Mode.TREE)),
                section("charts", "Tabs / TextChart / LineGauge", 8, charts),
                sample("spark", "Sparkline", 1, new TextChart(TextChart.Kind.SPARKLINE, 10, 30, 60, 90, 50, 20)),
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
                sample("statusbar", "Status bar", 1, Controls.statusBar(Map.of(reset, "Reset"))),
                sample("menu", "Menu", 1, Controls.menu("Actions", List.of(
                        new Controls.Group("Counter", List.of(increment, reset))))));
        try {
            window = root.open(samples.wheelStep(3).style("split", "window"), "button", new Rect(6, 5, 58, 18), false);
        } catch (IllegalArgumentException | IllegalStateException rejected) {
            picker.close();
            throw rejected;
        }
        window.title("Widget gallery").footer("Tab  Space  Page Up / Down  Ctrl-G close");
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
