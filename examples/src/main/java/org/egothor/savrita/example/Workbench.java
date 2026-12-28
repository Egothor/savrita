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
import java.util.Map;
import java.util.Set;
import org.egothor.savrita.data.PageSource.Entry;
import org.egothor.savrita.data.Resources.Outcome;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DatePicker;
import org.egothor.savrita.ui.ErrorDisplay;
import org.egothor.savrita.ui.FilePicker;
import org.egothor.savrita.ui.LineGauge;
import org.egothor.savrita.ui.Logo;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Paragraph;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.ScrollBar;
import org.egothor.savrita.ui.Shortcuts;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.ui.View;
import org.egothor.savrita.annotation.Shared;
import org.egothor.savrita.annotation.Watch;
import org.egothor.savrita.annotation.Every;
import conflux.shared.SharedContext;
import conflux.shared.Snapshot;
import org.egothor.savrita.ui.Spinner;
import org.egothor.savrita.ui.SyntaxHighlighter;
import org.egothor.savrita.ui.TextChart;
import org.egothor.savrita.ui.TextTable;
import org.egothor.savrita.ui.Tree;
import org.egothor.savrita.ui.Virtual;
import org.egothor.savrita.ui.WaveText;

/**
 * Coordinates a shared record selection across the table, list and tree views.
 *
 * The workbench assembles the views and commands for one session. The session closes
 * the resource controller and the launcher closes the optional HTTP fixture.
 */
final class Workbench {
    static final List<String> THEMES = List.of("Dark", "Light", "Limited", "Retro");
    private final Resources data;
    private final Fixture fixture;
    private final Resources.Read<String, String> probe;
    private final Virtual.Selection selection;
    private final Virtual table;
    private final Virtual list;
    private final Virtual tree;
    private final List<Virtual> collections;
    private final Controls.Menu menu;
    @Shared
    static final conflux.Key<Settings.Saved> PREFERENCES = conflux.Key.of("preferences", Settings.Saved.class);
    private final SharedContext shared;
    private final StatusClock clock;
    private final ActionSet actions = WorkbenchActions.create(this);
    private final Command settingsAction = actions.command("settings");
    private final Command inspectorAction = actions.command("inspector");
    private final Command switchAction = actions.command("switch");
    private final Command contextAction = actions.command("context");
    private final Command saveAction = actions.command("save");
    private final Shortcuts shortcuts = actions.shortcuts();
    private final String mode;
    private final Root root;
    private Resources.Mutation action;
    private String actionKey;
    private String notice = "";
    private boolean restored;
    private int skin;
    private boolean wordWrap;
    private boolean lineNumbers = true;
    private String query = "all";
    private Root.Window settings;
    private Root.Window inspector;
    private Settings.Saved preferences;
    private boolean remoteWrite;
    private WidgetGallery gallery;
    private ReportOptions report = new ReportOptions("Daily", true, 25, "records",
            ReportOptions.Format.TEXT, Set.of(ReportOptions.Column.QUEUE), "");

    @Watch(key = "PREFERENCES", targets = {"inspector"})
    void preferencesChanged(Settings.Saved next) {
        preferences = next;
    }

    @Action(id = "context", label = "Context", key = FunctionKey.F9, menu = "Display", order = 4)
    void context() {
        root.popup();
    }

    Workbench(Resources data, Loopback http, boolean limited) {
        this(data, http, limited, SharedContext.create(error -> {
            throw new IllegalStateException("Update failed", error);
        }));
    }

    Workbench(Resources data, Loopback http, boolean limited, SharedContext shared) {
        this.data = data;
        this.shared = shared;
        clock = new StatusClock(shared);
        fixture = new Fixture(http);
        mode = http == null ? "Local" : "HTTP";
        skin = limited ? 2 : 0;
        probe = data.resource();
        selection = new Virtual.Selection(data);
        table = new Virtual(data, new Records(Records.Kind.TABLE, http), query, selection,
                Virtual.Mode.TABLE, 12, 14, 8);
        list = new Virtual(data, new Records(Records.Kind.LIST, http), query, selection, Virtual.Mode.LIST);
        tree = new Virtual(data, new Records(Records.Kind.TREE, http), query, selection, Virtual.Mode.TREE);
        collections = List.of(table, list, tree);
        if (shared.snapshot(PREFERENCES).value().isEmpty()) {
            shared.publish(PREFERENCES, Settings.Saved.defaults(http != null));
        }
        List<Controls.Group> groups = commands();
        menu = Controls.menu("Menu", groups).shortcuts(Map.of("end", "End")).withShortcuts(shortcuts).belowHeading();
        themeMenu(menu);
        Node navigation = Node.columns("navigation", Node.leaf("menu", menu).size(7, 7, 0),
                heading("browse", groups.get(0)), heading("query", groups.get(1)),
                heading("probeMenu", groups.get(2)), heading("actionsMenu", groups.get(3)),
                heading("display", groups.get(4))).style("split", "menubar").size(1, 1, 0);
        Set<String> required = Set.of("menu", "quit");
        Node panes = Node.columns("panes",
                Node.leaf("table", table).style("surface", "main").size(34, 34, 2),
                Node.leaf("list", list).style("surface", "info").size(24, 24, 1),
                Node.leaf("tree", tree).style("surface", "side").size(24, 24, 1))
                .variants(new Node.Variant(new Layout.Variant(90, 4, required), 0, 1, 2),
                        new Node.Variant(new Layout.Variant(36, 4, required), -1));
        Node header = Node.rows("headerArea",
                line("header", Controls.text(() -> mode + " " + THEMES.get(skin) + " Ctrl-G menu Ctrl-Q"
                        + "    Savrita   /   Data explorer")).style("surface", "header"),
                navigation,
                line("inspector", Controls.text(this::inspector)),
                line("probe", Controls.text(this::probeStatus)).style("surface", "status"),
                line("action", Controls.text(this::status)).style("surface", "notice")).size(5, 5, 0);
        Node footer = Node.columns("footer", Node.leaf("shortcuts", actions.statusBar()),
                        Node.leaf("clock", clock).size(9, 9, 0).style("surface", "clock"))
                        .style("split", "footer").size(1, 1, 0);
        Node screen = Node.dock("workbench", Map.of(Node.Dock.TOP, header,
                Node.Dock.CENTER, panes, Node.Dock.BOTTOM, footer));
        root = new Root(screen, "table", 36, 9, theme());
        root.zoomInsets(5, 0, 1, 0);
        WorkbenchLive.attach(this, root, data, shared);
        root.bind(Key.ESCAPE, command("menu", "Menu", () -> root.openMenu("menu")));
        shortcuts.bind(root);
        root.context("workbench", Controls.menu("Selection", List.of(groups.get(1), groups.get(3),
                new Controls.Group("Display", List.of(settingsAction, inspectorAction, switchAction))))
                .withShortcuts(shortcuts));
        root.focus("table");
    }

    private Node heading(String id, Controls.Group group) {
        Controls.Menu menu = Controls.menu(group.label(), List.of(group));
        if (id.equals("display")) {
            themeMenu(menu);
        }
        if (id.equals("browse")) {
            menu.shortcuts(Map.of("end", "End"));
        }
        int cells = group.label().length() + 3;
        return Node.leaf(id, menu.withShortcuts(shortcuts).belowHeading()).size(cells, cells, 0);
    }

    @Action(id = "switch", label = "Switch", key = FunctionKey.F4, menu = "Display", order = 3)
    void switchView() {
        if (root.windows() > 1) {
            root.cycleWindows();
        } else {
            root.focus(switch (root.focused()) {
                case null -> "table";
                case "table" -> "list";
                case "list" -> "tree";
                default -> "table";
            });
        }
    }

    Root root() {
        return root;
    }

    private static Node line(String id, View view) {
        return Node.leaf(id, view).size(1, 1, 0);
    }

    private Theme theme() {
        String style = switch (skin) {
            case 0 -> Presentation.WORKBENCH;
            case 3 -> Presentation.RETRO;
            default -> Presentation.SKINS.get(skin);
        };
        return new Theme(Presentation.STATES + style
                + " .window { border-style: line } .dialog { border-style: line }"
                + " #charts:focus { background-color: transparent; reverse: false; font-weight: normal }"
                + " #horizontal:focus { background-color: transparent; reverse: false; underline: true }"
                + " split { separation: none } .panes { separation: auto } .menubar { separation: none }"
                + " #General { separation: adaptive } #accessPage { separation: adaptive }"
                + " #confirmation { separation: adaptive } #message { separation: adaptive }");
    }

    private void themeMenu(Controls.Menu menu) {
        List<Command> choices = new java.util.ArrayList<>();
        for (String name : THEMES) {
            choices.add(command("theme-" + name, name, () -> {
                skin = THEMES.indexOf(name);
                root.theme(theme());
            }));
        }
        menu.separatorBefore("calendar").separatorBefore("widgets");
        menu.submenu("theme", List.of(new Controls.Group("Theme", choices)))
                .radioGroup(choices.stream().map(Command::id).toList(), () -> "theme-" + THEMES.get(skin));
        menu.submenu("editor-options", List.of(new Controls.Group("Editor", List.of(
                        command("wrap", "Word wrap", () -> wordWrap = !wordWrap),
                        command("numbers", "Line numbers", () -> lineNumbers = !lineNumbers)))))
                .check("wrap", () -> wordWrap).check("numbers", () -> lineNumbers);
    }

    private static Command command(String id, String label, Runnable run) {
        return new Command(id, label, () -> true, run);
    }

    private Command available(String id, String label, Runnable run) {
        return new Command(id, label, () -> !data.denied(), run);
    }

    private List<Controls.Group> commands() {
        return List.of(
                new Controls.Group("Browse", List.of(
                        available("table", "Table", () -> root.focus("table")),
                        available("list", "Cursor list", () -> root.focus("list")),
                        available("tree", "Tree", () -> root.focus("tree")),
                        new Command("tree-next", "Tree next", tree::canNext, tree::next),
                        new Command("tree-prev", "Tree previous", tree::canPrevious, tree::previous),
                        new Command("end", "Table end", table::canEnd, () -> {
                            root.focus("table");
                            table.end();
                        }),
                        new Command("seek", "Table jump", table::canSeek, this::jump),
                        command("details", "Inspector and help", this::details))),
                new Controls.Group("Query", List.of(
                        available("all", "All", () -> query("all")),
                        available("even", "Even", () -> query("even")),
                        available("reverse", "Reverse", () -> query("reverse")),
                        available("empty", "Empty", () -> query("empty")),
                        available("refresh", "Refresh pages", () -> collections.forEach(Virtual::refresh)))),
                new Controls.Group("Probe", List.of(
                        available("read", "Read", () -> read("ok")),
                        available("blank", "Empty result", () -> read("empty")),
                        available("offline", "Unavailable", () -> read("failure")),
                        available("slow", "Timeout", () -> read("timeout")),
                        new Command("cancel", "Cancel", () -> probe.snapshot().state() == Resources.State.LOADING,
                                probe::cancel),
                        new Command("diagnostic", "Error details", () -> !data.denied()
                                && probe.snapshot().problem() != null, this::diagnostic),
                        new Command("retry", "Retry", () -> !data.denied() && probe.snapshot().problem() != null,
                                () -> read("ok")),
                        new Command("deny", "Deny access", this::canChangeScope, () -> read("denied")),
                        new Command("restore", "New scope", data::denied, this::restore))),
                new Controls.Group("Action", List.of(
                        saveAction,
                        new Command("resolve", "Resolve", this::canResolve, this::resolve))),
                new Controls.Group("Display", List.of(command("theme", "Theme", () -> {}),
                        settingsAction, inspectorAction, switchAction, contextAction,
                        command("calendar", "Calendar", this::calendar),
                        command("grid", "Editable grid", this::grid),
                        available("files", "Choose file", this::files),
                        command("charts", "Text charts", this::charts),
                        command("outline", "Report outline", this::outline),
                        command("source", "Form source", this::source),
                        command("pages", "Report pages", this::reportPages),
                        command("reportOptions", "Report options", this::reportOptions),
                        command("widgets", "Widget gallery", this::widgets),
                        command("about", "About", this::about),
                        command("editor-options", "Editor options", () -> {}),
                        command("guide", "Keyboard guide", this::guide))));
    }

    private void widgets() {
        if (gallery != null && gallery.window.open()) {
            gallery.window.raise();
            return;
        }
        try {
            gallery = new WidgetGallery(root, data, chartTabs());
        } catch (IllegalArgumentException | IllegalStateException unavailable) {
            notice = "Close another window before opening Widget gallery";
        }
    }

    private void outline() {
        Tree tree = new Tree(List.of(
                new Tree.Item("imports", "Imports", List.of(
                        new Tree.Item("daily", "Daily imports", List.of(
                                new Tree.Item("queued", "Queued", List.of()),
                                new Tree.Item("complete", "Complete", List.of()))),
                        new Tree.Item("failed", "Failed imports", List.of()))),
                new Tree.Item("exports", "Exports", List.of(
                        new Tree.Item("reports", "Reports", List.of()),
                        new Tree.Item("archive", "Archive", List.of())))));
        tree.expand(true);
        Node content = Node.columns("outlineRows", Node.leaf("outlineTree", tree),
                Node.leaf("outlineBar", new ScrollBar(ScrollBar.Axis.VERTICAL, tree)).size(1, 1, 0));
        root.open(Node.rows("outline", content,
                line("outlineHelp", new Paragraph("Right expands   Left returns   Ctrl-G closes")
                        .align(Paragraph.Alignment.CENTER))).style("split", "window"),
                "outlineTree", new Rect(10, 4, 48, 9), false).frame(Surface.Border.ROUNDED).title("Report outline");
    }

    private void source() {
        Paragraph code = new Paragraph("""
                /**
                 * Edits the workspace name and notification preference.
                 * The name must pass validation before saving.
                 */
                // The public composition API reads this region ID.
                @Region(id = "settings")
                public final class Preferences {
                    /**
                     * Edits the required workspace name.
                     * The stripped value must contain 1 to 32 UTF-16 units.
                     */
                    @Part(order = 0, cells = 2)
                    public final TextField workspace =
                            new TextField("Workspace");

                    /**
                     * Enables notifications after a successful save.
                     * The initial setting is enabled.
                     */
                    @Part(order = 1, cells = 1)
                    public final Toggle notify =
                            new Toggle("Notifications", true);

                    private final InputForm rules = new InputForm()
                            .field("workspace", workspace,
                                    InputForm.required(32));

                    private boolean valid(Root root) {
                        return rules.validate(root);
                    }
                }
                """.stripTrailing()).highlight(SyntaxHighlighter.javaLines());
        Node content = Node.columns("sourcePage", Node.leaf("code", code).style("surface", "source"),
                Node.leaf("sourceBar", new ScrollBar(ScrollBar.Axis.VERTICAL, code)).size(1, 1, 0));
        root.open(Node.rows("sourceWindow", content,
                line("sourceHelp", Controls.label("Page Up / Down scroll   Ctrl-G closes"))).style("split", "window"),
                "code", new Rect(8, 3, 66, 14), false).frame(Surface.Border.ROUNDED).title("Form source");
    }

    private void reportOptions() {
        ReportOptionsForm.open(root, report, saved -> {
            report = saved;
            notice = "Report: " + saved.name() + "  " + saved.format();
        });
    }

    private void reportPages() {
        Node pages = Node.canvas("reportPages", Node.Overflow.PAGES,
                line("summary", Controls.text(() -> "Current report: " + report.name())),
                line("record", Controls.value("Record", this::inspector)),
                line("filter", Controls.value("Filter", () -> query)),
                line("source", Controls.value("Source", () -> mode)),
                line("readState", Controls.text(this::probeStatus)),
                line("status", Controls.text(this::status)),
                line("activity", Controls.label("Request counters")),
                line("active", Controls.value("Active", () -> Integer.toString(data.metrics().active()))),
                line("pending", Controls.value("Pending", () -> Integer.toString(data.metrics().pending()))),
                line("timers", Controls.value("Deadlines", () -> Integer.toString(data.metrics().timers()))),
                line("updates", Controls.value("Transitions", () -> Long.toString(data.metrics().transitions()))),
                line("guards", Controls.value("Guards", () -> Integer.toString(data.metrics().guards()))));
        root.open(Node.rows("report", pages,
                line("pageHelp", Controls.label("Page Up / Down   Ctrl-G closes"))).style("split", "window"),
                "reportPages", new Rect(10, 4, 50, 10), false).title("Report pages");
    }

    private void about() {
        Node about = Node.grid("about", new String[]{
                "logo logo caption", "logo logo runtime", "logo logo .", "close close close"
        }, 1, 0, Node.leaf("logo", new Logo("Savrita")).style("surface", "logo"),
                line("caption", Controls.label("Data explorer")),
                line("runtime", Controls.label("Java 25")),
                line("close", Controls.button(command("close", "Close", root::dismiss))));
        root.open(about.style("split", "dialog"), "close", new Rect(8, 3, 51, 10), true)
                .frame(Surface.Border.ROUNDED).title("About");
    }

    private void guide() {
        Paragraph help = new Paragraph("""
                %s opens the workspace settings. %s opens a live inspector. %s switches between views and windows.
                Drag the title to move or the lower right corner to resize. Alt-Z or the square toggles zoom. Click the cross to close.
                %s opens the context menu. Select a record with Enter before saving it with %s.
                In Notes, use the wheel or Page Up and Page Down to scroll. Drag the bottom track for long lines.
                Ctrl-G closes the active window or opens the main menu. Ctrl-Q exits the application.
                """.formatted(shortcuts.label(settingsAction), shortcuts.label(inspectorAction),
                shortcuts.label(switchAction), shortcuts.label(contextAction), shortcuts.label(saveAction)).stripTrailing());
        ScrollBar bar = new ScrollBar(ScrollBar.Axis.VERTICAL, help);
        Node reading = Node.columns("reading", Node.leaf("text", help),
                Node.leaf("position", bar).size(1, 1, 0));
        root.open(Node.rows("guide", reading,
                line("close", Controls.button(command("close", "Close", root::dismiss))))
                .style("split", "dialog"), "close", new Rect(6, 3, 54, 12), true).frame(Surface.Border.ROUNDED).title("Keyboard guide");
    }

    private void calendar() {
        DatePicker date = new DatePicker(java.time.LocalDate.now());
        date.marked(Set.of(date.value().withDayOfMonth(1), date.value().withDayOfMonth(15),
                date.value().withDayOfMonth(date.value().lengthOfMonth())));
        Command apply = new Command("select", "Select", () -> true, () -> {
            notice = "Report date: " + date.value();
            root.dismiss();
        });
        root.open(Node.rows("calendar", Node.leaf("days", date).size(8, 8, 0),
                line("legend", Controls.label("* Report day   + Selected report")),
                line("buttons", Controls.bar(List.of(apply, command("cancel", "Cancel", root::dismiss)))))
                .style("split", "dialog"), "days", new Rect(8, 3, 36, 12), true).frame(Surface.Border.DOUBLE).title("Report date");
    }

    private void grid() {
        TextTable grid = new TextTable(List.of("Queue", "Owner", "Priority"), List.of(
                List.of("Imports", "Operations", "High"), List.of("Exports", "Support", "Normal"),
                List.of("Reviews", "Quality", "Low")));
        grid.widths(12, 13, 10);
        grid.readOnly(2, true);
        root.open(Node.rows("grid", line("help", Controls.label("Space + arrows or drag marks cells   Enter edits   = read-only")),
                Node.splitPane("splitter", true, Node.leaf("cells", grid),
                        Node.leaf("summary", gridSummary(grid))))
                .style("split", "window"), "cells",
                new Rect(6, 4, 72, 9), false).title("Queue assignments");
    }

    private static View gridSummary(TextTable grid) {
        return new View() {
            @Override public boolean focusable() {
                return false;
            }

            @Override public void paint(Canvas canvas) {
                List<List<String>> selected = grid.selection();
                if (selected.isEmpty()) {
                    canvas.text(0, "First: " + grid.firstValue());
                    return;
                }
                Rect panel = new Rect(0, 0, canvas.box().width(), canvas.box().height());
                Canvas summary = canvas.clear(panel, "status", "");
                summary.text(0, "Marked: " + selected.size() + " x " + selected.getFirst().size());
                summary.text(1, "First: " + selected.getFirst().getFirst());
            }
        };
    }

    private void files() {
        FilePicker picker = new FilePicker(data, "Reports", (key, context) -> {
            List<FilePicker.Entry> entries = key.equals("Reports")
                    ? List.of(new FilePicker.Entry("Archive", "Archive", true),
                            new FilePicker.Entry("Daily.csv", "Daily.csv", false))
                    : List.of(new FilePicker.Entry("Previous.csv", "Previous.csv", false));
            return org.egothor.savrita.data.Source.Work.direct(
                    java.util.concurrent.CompletableFuture.completedFuture(entries));
        }, file -> {
            notice = "Selected report: " + file.name();
            root.dismiss();
        });
        root.open(Node.rows("reports", Node.leaf("files", picker),
                line("help", Controls.label("Enter opens   Backspace up   Ctrl-G cancel")))
                .style("split", "dialog"), "files", new Rect(5, 3, 46, 10), true).title("Choose report");
    }

    private static Node chartTabs() {
        int[] values = {10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50};
        int[] exports = {20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5};
        TextChart trend = new TextChart(TextChart.Kind.DUAL, values);
        trend.second(exports);
        TextChart mirror = new TextChart(TextChart.Kind.MIRROR, values);
        mirror.second(exports);
        return Node.tabs("charts",
                Node.rows("Trend", line("caption", Controls.label("Import and export rates")),
                        Node.leaf("trend", trend).size(2, 2, 0),
                        line("gauge", new TextChart(TextChart.Kind.GAUGE, 70)),
                        line("lineGauge", new LineGauge(() -> 70))),
                Node.leaf("Bars", new TextChart(TextChart.Kind.BARS, 20, 40, 65, 95)),
                Node.leaf("Line", new TextChart(TextChart.Kind.LINE, values).axes("08:00", "19:00")),
                Node.leaf("Scatter", new TextChart(TextChart.Kind.SCATTER, values).axes("08:00", "19:00")),
                Node.rows("Columns", line("columnTitle", Controls.label("Import rates")),
                        Node.leaf("columns", new TextChart(TextChart.Kind.COLUMNS, values))),
                Node.rows("Mirror", line("mirrorTitle", Controls.label("Imports above / exports below")),
                        Node.leaf("mirror", mirror)));
    }

    private void charts() {
        root.open(Node.rows("metrics", chartTabs(), line("help", Controls.label("Arrows change chart   Ctrl-G close")))
                .style("split", "window"), "charts", new Rect(6, 4, 60, 12), false).frame(Surface.Border.THICK).title("Report samples");
    }

    private void query(String next) {
        if (!Records.included(next, selection.key())) {
            selection.clear();
        }
        query = next;
        for (Virtual collection : collections) {
            collection.query(query);
        }
    }

    private void read(String route) {
        // The failure routes exercise the same probe identity, including stale retention.
        probe.load(route.equals("empty") ? "empty" : "probe", fixture.probe(route));
    }

    private void diagnostic() {
        Resources.Snapshot<String> snapshot = probe.snapshot();
        Resources.Metrics metrics = data.metrics();
        String summary = switch (snapshot.problem()) {
            case TIMEOUT -> "The service did not respond before the deadline.";
            case UNAVAILABLE -> "The requested service is unavailable.";
            case CANCELLED -> "The request was cancelled.";
            default -> "The request could not be completed.";
        };
        String report = """
                Operation: Read probe
                Source: %s
                Result: %s
                Category: %s
                Retained result: %s
                Active requests: %d
                Queued requests: %d
                Deadlines: %d
                Completed transitions: %d
                Use Probe / Retry to request fresh data.
                """.formatted(mode, snapshot.state(), snapshot.problem(), snapshot.stale() ? "stale" : "none",
                metrics.active(), metrics.pending(), metrics.timers(), metrics.transitions()).stripTrailing();
        root.error(new Rect(8, 4, 54, 11), snapshot.problem().name(), new ErrorDisplay(summary, report));
    }

    private boolean canChangeScope() {
        return !data.denied() && (action == null || switch (action.outcome()) {
            case UNKNOWN, QUEUED, RUNNING -> false;
            default -> true;
        });
    }

    private void restore() {
        restored = !restored;
        data.scope(restored ? "restored" : "fixture");
        action = null;
        actionKey = null;
        notice = "";
        query("all");
        root.focus("table");
    }

    private Entry selected() {
        for (Virtual view : collections) {
            Entry entry = view.selected();
            if (entry != null) {
                return entry;
            }
        }
        return null;
    }

    private String inspector() {
        return inspector(preferences);
    }

    private String inspector(Settings.Saved saved) {
        if (data.denied()) {
            return "Access denied - menu: New scope";
        }
        Entry entry = selected();
        String key = selection.key();
        String item = key == null ? "No selection" : entry == null ? "Unresolved " + key
                : "* " + key + " " + entry.cells().get(1);
        return item + "  " + query + "   " + saved.workspace();
    }

    private String probeStatus() {
        return data.denied() ? "FORBIDDEN" : "Probe " + Presentation.display(probe.snapshot())
                + "   Updates " + data.metrics().transitions();
    }

    private String status() {
        if (data.denied()) {
            return "";
        }
        if (!notice.isEmpty()) {
            return notice;
        }
        return action == null ? "Arrows move  Enter select  Tab focus"
                : "Save " + action.outcome() + " " + actionKey;
    }

    @Action(id = "settings", label = "Settings", key = FunctionKey.F2, menu = "Display", order = 1)
    void settings() {
        if (settings != null && settings.open()) {
            settings.raise();
            return;
        }
        Snapshot<Settings.Saved> initial = shared.snapshot(PREFERENCES);
        Settings form = new Settings(initial.value().orElseThrow(), skin,
                saved -> saveSettings(initial.revision(), saved), () -> settings.close(), root);
        settings = SettingsWindow.open(root, form);
    }

    private void saveSettings(long revision, Settings.Saved saved) {
        if (!shared.publishIfRevision(PREFERENCES, revision, saved)) {
            root.message(new Rect(10, 6, 48, 6), "Settings changed. Reopen to load the latest values.", true);
            return;
        }
        settings.close();
        if (skin != saved.skin()) {
            skin = saved.skin();
            root.theme(theme());
        }
        notice = saved.notifyEnabled() ? "Settings saved: " + saved.workspace() : "";
        query(saved.filter());
        root.focusBase(List.of("table", "list", "tree").get(saved.source()));
        read("ok");
    }

    @Every(milliseconds = 1000, targets = {"clock"})
    void tickClock() {
        clock.tick();
    }

    @Region(id = "details", style = "window")
    @Window(title = "Live inspector", x = 24, y = 5, width = 48, height = 11, minWidth = 32, minHeight = 10, focus = "commands",
            bar = "commands", footer = "F9 Context   Ctrl-G Back")
    /**
     * The inspector owns its controls and window-local commands.
     * Each inspector tracks its own command state and observes the shared selection.
     */
    public final class InspectorState {
        /**
         * Animates the inspector heading while a read is active.
         * The heading follows the workbench read predicate.
         */
        @Part(order = 0, cells = 1)
        public final View title = new WaveText("Current record and data activity", Workbench.this::reading);
        /**
         * Displays the selected record with the current workspace preferences.
         * The subject changes when the shared preferences change.
         */
        @Part(order = 1, cells = 1)
        public final View subject = Controls.value("Record", this::subject);
        /**
         * Shows the latest result of the fixture probe.
         * The text is supplied by the workbench probe status on each presentation.
         */
        @Part(order = 2, cells = 1, style = "status")
        public final View remote = Controls.text(Workbench.this::probeStatus);
        /**
         * Displays the most recent workbench status message.
         * The status text reflects the current selection and workbench notice.
         */
        @Part(order = 3, cells = 1)
        public final View state = Controls.text(Workbench.this::status);
        /**
         * Shows zero while requests are active and 100 when the active count is zero.
         * Queued requests and posted callbacks do not contribute to this count.
         */
        @Part(order = 4, cells = 1)
        public final View activity = Controls.progress(() -> data.metrics().active() == 0 ? 100 : 0);
        /**
         * Displays a spinner during reads and a ready label when they finish.
         * The spinner and the heading use the same activity predicate.
         */
        @Part(order = 5, cells = 1)
        public final View pending = new Spinner("Reading pages", Workbench.this::reading, "Ready");

        @Action(id = "read", label = "Read", menu = "Inspector", button = true, context = true)
        void readProbe() {
            read("ok");
        }

        @Action(id = "refresh", label = "Refresh", order = 1, button = true)
        void refresh() {
            collections.forEach(Virtual::refresh);
        }

        @Action(id = "close", label = "Close", menu = "Inspector", order = 2,
                button = true, context = true, cancel = true)
        void close() {
            inspector.close();
        }

        @Shared static final conflux.Key<Settings.Saved> PREFERENCES = Workbench.PREFERENCES;
        private Settings.Saved current;

        @Watch(key = "PREFERENCES", targets = {"subject"})
        void changed(Settings.Saved value) {
            current = value;
        }

        String subject() {
            return inspector(current);
        }
    }

    private boolean reading() {
        return data.metrics().active() != 0;
    }

    @Action(id = "inspector", label = "Inspector", key = FunctionKey.F3, menu = "Display", order = 2)
    void inspectorWindow() {
        if (inspector != null && inspector.open()) {
            inspector.raise();
            return;
        }
        InspectorState state = new InspectorState();
        inspector = InspectorStateWindow.open(root, state, data, shared);
    }

    private void details() {
        Command close = command("close", "Back", root::dismiss);
        root.show(Node.rows("details",
                line("title", Controls.label("Inspector    Ctrl-G back")),
                line("subject", Controls.value("Record", this::inspector)),
                line("value", Controls.text(() -> {
                    Entry entry = selected();
                    return entry == null ? "" : String.join(" ", entry.cells());
                })),
                line("remote", Controls.text(this::probeStatus)),
                line("state", Controls.text(this::status)),
                line("help1", Controls.label("Up/Down move  Enter select")),
                line("help2", Controls.label("Left/Right page or collapse/expand")),
                line("help3", Controls.label("Backspace retry  Tab focus")),
                line("close", Controls.button(close))));
    }

    private void jump() {
        Controls.Field input = Controls.input("Table offset");
        Command go = new Command("go", "Jump", () -> input.value().matches("[0-9]{1,8}"), () -> {
            root.dismiss();
            root.focus("table");
            notice = table.seek(Long.parseLong(input.value())) ? "" : "Offset unavailable";
        });
        root.show(Node.rows("jump",
                line("offset", input),
                line("go", Controls.button(go)),
                line("cancel", Controls.button(command("cancel", "Cancel", root::dismiss)))));
    }

    boolean canSave() {
        return canChangeScope() && probe.snapshot().state() != Resources.State.LOADING
                && collections.stream().anyMatch(Virtual::canTarget);
    }

    @Action(id = "save", label = "Save selected", key = FunctionKey.F10, menu = "Action", order = 1, enabledBy = "canSave")
    void confirm() {
        for (Virtual view : collections) {
            if (view.canTarget()) {
                Resources.Target target = view.target("save");
                if (target != null) {
                    String key = selection.key();
                    Command save = new Command("yes", "Save", this::canSave, () -> save(target, key));
                    root.show(Node.rows("confirmation",
                            line("question", Controls.text(() -> data.denied() ? "Access denied"
                                    : "Save " + key + (preferences.remoteStorage() ? " to remote demo store?" : "?"))),
                            line("yes", Controls.button(save)),
                            line("no", Controls.button(command("no", "Cancel", root::dismiss)))));
                    return;
                }
            }
        }
        notice = "Selection unavailable";
    }

    private void save(Resources.Target target, String key) {
        root.dismiss();
        try {
            boolean remote = preferences.remoteStorage();
            action = data.mutate(target, false, fixture.save(remote));
            remoteWrite = remote;
            actionKey = key;
            notice = "";
        } catch (IllegalStateException unavailable) {
            notice = "Selection expired";
        }
    }

    private boolean canResolve() {
        return action != null && action.outcome() == Outcome.UNKNOWN && !data.denied()
                && data.metrics().active() == 0;
    }

    private void resolve() {
        if (fixture.confirm(actionKey, remoteWrite)) {
            data.reconcile(action, Outcome.SUCCEEDED);
            notice = "Saved " + actionKey;
        } else {
            notice = "Save UNKNOWN - no receipt";
        }
    }
}
