/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */
package org.egothor.savrita.example;

import demo.Handover;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.terminal.Screen.Profile;
import org.egothor.savrita.ui.*;

/**
 * Exports composed frames and cell geometry for the documentation rasterizer. The fixtures use a fixed
 * clock for repeatable output.
 */
final class DocumentationFrames {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-29T09:30:00Z"), ZoneOffset.UTC);
    private static final Path OUTPUT = Path.of("build/doc-frames");
    private static final Profile RGB = new Profile(100, 25, false, Palette.RGB, true);
    private static final Theme DARK = Theme.modernDark();
    private static final Theme RETRO = new Theme(Presentation.STATES + Presentation.FOCUS + Presentation.RETRO
            + " split { separation: none } .window { border-style: line } .dialog { border-style: line }");

    private static void write(String name, String svg, String fixture, Rect crop) throws IOException {
        Path file = OUTPUT.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(Path.of(file + ".svg"), svg);
        Files.writeString(Path.of(file + ".txt"), fixture + "\n" + crop.x() + " " + crop.y()
                + " " + crop.width() + " " + crop.height() + "\n");
    }

    private static void save(Automation ui, String name) throws IOException {
        write(name, ui.screenshot(), "Automation", new Rect(0, 0, 0, 0));
    }

    private static Node line(String id, View view, int height) {
        return Node.leaf(id, view).size(height, height, 0);
    }

    private static Automation panel(Node node, String focus, int width, int height) {
        Root root = new Root(node, focus, 1, 1, DARK);
        root.glyphs(GlyphSet.MODERN);
        return new Automation(new Profile(width, height, false, Palette.RGB, true), root);
    }

    private static void key(Automation ui, Key key) {
        ui.send(new Input(key));
    }

    /**
     * Creates fresh frames for capture. The fixed animation phase is independent of the time taken to
     * render the previous frame.
     */
    private static final class Bench implements AutoCloseable {
        private final Resources data = new Resources("docs");
        private final Workbench app;
        private final Root root;
        private final String mode;
        private final Profile profile;
        private final Rect screen;

        Bench(String mode, Profile profile, GlyphSet glyphs) {
            this.mode = mode;
            this.profile = profile;
            screen = new Rect(0, 0, profile.columns(), profile.rows());
            app = new Workbench(data, null, mode.equals("limited"), !mode.equals("legacy"), CLOCK);
            root = app.root();
            root.glyphs(glyphs);
            paint();
            if (mode.equals("retro") || mode.equals("limited")) {
                app.applyTheme(Workbench.CATALOGUE.entry(mode));
            } else if (mode.equals("light")) {
                app.applyTheme(Workbench.CATALOGUE.entry("modernLight"));
            }
        }

        private Frame paint() {
            long deadline = System.nanoTime() + 5_000_000_000L;
            for (;;) {
                if (data.advance()) {
                    root.invalidate();
                }
                root.updateProfile(profile);
                root.update(screen, profile.palette());
                Frame frame = new Frame(profile);
                root.paint(frame, screen);
                var metrics = data.metrics();
                if (metrics.active() + metrics.pending() + metrics.posts() == 0) {
                    return frame;
                }
                if (System.nanoTime() > deadline) {
                    throw new IllegalStateException("Workbench did not settle");
                }
            }
        }

        private void save(String name, Rect crop, String state) throws IOException {
            Frame frame = paint();
            write(name, FrameExport.svg(frame), "Workbench " + mode + " " + profile + " " + state
                    + " focus=" + root.focused(), crop);
        }

        private void save(String name) throws IOException {
            save(name, screen, name);
        }

        private void key(Key key) {
            root.handle(new Input(key));
            paint();
        }

        private void focus(String id) {
            root.focus(id);
            paint();
        }

        private void scroll(int row) {
            root.scroll("gallery", row);
            paint();
        }

        private Map<String, Integer> headings(Rect window) {
            var rows = new java.util.HashMap<String, Integer>();
            int previous = -1;
            for (int offset = 0; ; offset += window.height() - 3) {
                scroll(offset);
                int start = root.offset("gallery");
                if (previous == start) {
                    return rows;
                }
                previous = start;
                Frame frame = paint();
                for (int y = 1; y < window.height() - 1; y++) {
                    String heading = frame.row(window.y() + y).substring(window.x() + 1,
                            window.x() + window.width() - 2).strip();
                    rows.putIfAbsent(heading, start + y - 1);
                }
            }
        }

        private void gallery() throws IOException {
            app.widgets();
            paint();
            Rect window = root.activeWindow().orElseThrow().bounds();
            Map<String, Integer> rows = headings(window);
            var anchors = List.of("Button", "TextField", "Radio buttons", "Select", "Slider",
                    "TextTable", "FilePicker", "Virtual table", "Virtual tree", "Horizontal scroll",
                    "Horizontal scroll", "Spinner", "Separator");
            int[] names = {0, 16, 30, 44, 52, 66, 76, 92, 100, 118, 120, 136, 150};
            int[] shifts = {0, -1, 0, -2, 0, -2, -2, -1, 1, 0, 2, 0, 0};
            for (int i = 0; i < names.length; i++) {
                String heading = anchors.get(i);
                int target = rows.entrySet().stream().filter(e -> e.getKey().startsWith(heading))
                        .mapToInt(Map.Entry::getValue).min().orElseThrow(() -> new IllegalStateException(heading));
                scroll(target + shifts[i]);
                save(mode + "-" + names[i], window, heading + " offset=" + root.offset("gallery"));
            }
            if (!mode.equals("ascii")) {
                parts(rows, window);
            }
        }

        private void parts(Map<String, Integer> rows, Rect window) throws IOException {
            var sections = List.of("Button", "Label / Value", "Action bar", "CheckBox", "Toggle",
                    "TextField", "Password", "Multiline text", "Radio buttons", "Multiple selection",
                    "Combo box", "Editable combo", "Select", "Number spinner", "Slider", "Progress",
                    "DatePicker", "TextTable", "Tree / ScrollBar", "FilePicker", "Status",
                    "Virtual list", "Virtual table", "Virtual tree", "Tabs / TextChart", "Hourly load (%)",
                    "Horizontal scroll", "Paragraph", "SyntaxHighlighter", "ErrorDisplay", "Spinner",
                    "WaveText", "Logo", "Separator", "Status bar", "Menu", "Partial selection", "Read only",
                    "Disabled", "Activity", "Last known state", "Volume (%)", "Activity indicators");
            var names = List.of("button", "value", "actions", "check", "toggle", "input", "password",
                    "memo", "radio", "list", "combo", "editable", "select", "number", "slider", "progress",
                    "calendar", "table", "tree", "file", "selection", "virtualList", "virtualTable",
                    "virtualTree", "charts", "spark", "horizontal", "paragraph", "syntax", "error",
                    "spinner", "wave", "logo", "separator", "statusbar", "menu", "mixed", "summary", "disabled", "busy", "stale", "formats", "indicators");
            int[] heights = {2, 1, 2, 1, 1, 1, 1, 5, 3, 3, 1, 1, 1, 1, 1, 1, 8, 4, 3,
                    3, 1, 4, 4, 4, 10, 1, 2, 2, 2, 3, 1, 1, 5, 1, 1, 1, 1, 1, 1, 1, 1, 5, 5};
            var variants = Set.of("input", "password", "memo", "check", "radio", "list", "editable",
                    "slider", "calendar", "table", "tree", "virtualTable", "file", "paragraph", "charts");
            for (int i = 0; i < names.size(); i++) {
                String id = names.get(i);
                if (!mode.equals("dark") && !variants.contains(id)) {
                    continue;
                }
                String title = sections.get(i);
                int start = rows.entrySet().stream().filter(e -> e.getKey().startsWith(title))
                        .mapToInt(Map.Entry::getValue).min().orElseThrow(() -> new IllegalStateException(title));
                scroll(start);
                Rect crop = new Rect(window.x() + 1, window.y() + 2 + start - root.offset("gallery"),
                        window.width() - 3, heights[i]);
                if (!mode.equals("dark")) {
                    save("parts/" + id + "-" + mode, crop, title + " offset=" + root.offset("gallery"));
                    continue;
                }
                if (!id.equals("actions")) {
                    save("parts/" + id, crop, title + " offset=" + root.offset("gallery"));
                }
                if (id.equals("horizontal")) {
                    root.scroll("horizontal", 36);
                    save("parts/horizontal-shift", crop, "Horizontal offset 36");
                    root.scroll("horizontal", 0);
                }
                if (id.equals("charts")) {
                    focus("charts");
                    scroll(start);
                    for (int tab = 0; tab < 6; tab++) {
                        root.select("charts", tab);
                        String state = root.selectedTab("charts").id();
                        save("chart-" + tab, window, state);
                        save("parts/chart-" + tab, crop, state);
                        if (tab == 2 || tab == 3) {
                            save("parts/braille-" + state.toLowerCase(java.util.Locale.ROOT), window, state);
                        }
                    }
                }
            }
            if (!mode.equals("dark")) {
                return;
            }
            focus("actions");
            scroll(0);
            root.handle(new Input(Key.TEXT, " "));
            paint();
            save("parts/actions-help-count", window, "Count activated once");
            key(Key.RIGHT);
            save("parts/actions-help-reset", window, "Reset highlighted");
        }

        private void selectGlyphs(int index) {
            root.openSystemMenu("system");
            key(Key.DOWN);
            key(Key.RIGHT);
            key(Key.END);
            key(Key.UP);
            key(Key.RIGHT);
            for (int i = 0; i < index; i++) {
                key(Key.DOWN);
            }
            key(Key.ENTER);
        }

        private void preview(String suffix) throws IOException {
            new ReferenceForm(root).open();
            paint();
            root.handle(new Input(Key.TEXT, "Alex Morgan"));
            key(Key.NEXT);
            key(Key.DOWN);
            save("parts/reference-preview-" + suffix);
            key(Key.ENTER);
            save("parts/reference-commit-" + suffix);
            root.activeWindow().orElseThrow().close();
        }

        private void parentDirectory() throws IOException {
            root.openMenu("display");
            for (int i = 0; i < 7; i++) {
                key(Key.DOWN);
            }
            key(Key.ENTER);
            key(Key.ENTER);
            key(Key.HOME);
            Rect bounds = root.activeWindow().orElseThrow().bounds();
            if (!paint().row(bounds.y() + 2).contains("..")) {
                throw new IllegalStateException("Expected parent row in Archive");
            }
            save("parts/file-parent", bounds, "Reports / Archive, parent highlighted");
        }

        private void reference() throws IOException {
            root.openSystemMenu("system");
            save("parts/system");
            key(Key.DOWN);
            key(Key.ENTER);
            save("parts/system-appearance");
            key(Key.ESCAPE);
            key(Key.ESCAPE);
            new ReferenceForm(root).open();
            paint();
            root.handle(new Input(Key.TEXT, "Alex Morgan"));
            key(Key.NEXT);
            save("parts/reference-disabled");
            key(Key.DOWN);
            save("parts/reference-preview");
            key(Key.ENTER);
            save("parts/reference-commit");
            root.handle(FunctionKey.F8.input());
            save("parts/reference-validation");
            focus("address");
            root.handle(new Input(Key.TEXT, "Grove Road"));
            key(Key.NEXT);
            key(Key.END);
            root.handle(new Input(Key.TEXT, " West"));
            root.handle(FunctionKey.F8.input());
            save("parts/reference");
            root.activeWindow().orElseThrow().close();
            root.openMenu("display");
            key(Key.END);
            for (int i = 0; i < 5; i++) {
                key(Key.UP);
            }
            key(Key.ENTER);
            focus("name");
            save("parts/reference-generated");
            root.activeWindow().orElseThrow().place(new Rect(4, 3, 50, 16));
            root.handle(FunctionKey.F3.input());
            save("parts/reference-windows");
            root.message(new Rect(38, 9, 42, 6), "Report ready", false);
            save("parts/reference-modal");
            root.dismiss();
            root.activeWindow().orElseThrow().close();
            root.activeWindow().orElseThrow().close();
            app.settings();
            paint();
            root.select("tabs", 2);
            save("parts/reference-access");
        }

        private void menus() throws IOException {
            root.openMenu("display");
            key(Key.ENTER);
            key(Key.DOWN);
            save("parts/menu-theme-radio");
            key(Key.ESCAPE);
            key(Key.ESCAPE);
            root.openMenu("display");
            key(Key.END);
            key(Key.UP);
            key(Key.UP);
            key(Key.ENTER);
            save("parts/menu-editor-checks");
            key(Key.ENTER);
            root.openMenu("display");
            key(Key.END);
            key(Key.UP);
            key(Key.UP);
            key(Key.ENTER);
            save("parts/menu-editor-both");
        }

        @Override public void close() {
            try (data) {
                root.close();
            }
        }
    }

    private static void charts() throws IOException {
        int[] first = {10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50};
        int[] second = {20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5};
        for (var kind : TextChart.Kind.values()) {
            var chart = new TextChart(kind, kind == TextChart.Kind.GAUGE ? new int[]{70}
                    : kind == TextChart.Kind.BARS ? new int[]{20, 40, 65, 95} : first);
            if (kind == TextChart.Kind.DUAL || kind == TextChart.Kind.MIRROR) {
                chart.second(second);
            }
            if (kind == TextChart.Kind.LINE || kind == TextChart.Kind.SCATTER) {
                chart.axes("08:00", "19:00").braille(true);
            }
            var root = new Root(Node.rows("panel", Node.leaf("chart", chart),
                    line("close", Controls.button(new Command("close", "Close", () -> true, () -> {})), 1)),
                    "close", 8, 2, DARK);
            root.glyphs(GlyphSet.MODERN);
            try (var ui = new Automation(new Profile(42, 10, true, Palette.RGB), root)) {
                write("parts/ascii-" + kind, ui.screenshot(), "ASCII RGB " + kind, new Rect(0, 0, 42, 9));
                ui.resize(16, 6);
                write("parts/compact-" + kind, ui.screenshot(), "ASCII RGB " + kind, new Rect(0, 0, 16, 5));
            }
        }
        var slider = Controls.slider("Load", 0, 100, 70);
        Node content = Node.rows("panel", line("input", slider, 1),
                line("progress", Controls.progress(slider::value), 1),
                line("stored", new TextChart(TextChart.Kind.GAUGE, 70), 1),
                line("live", new LineGauge(slider::value), 1));
        try (var ui = panel(content, "input", 42, 4)) {
            save(ui, "parts/gauge-first");
            key(ui, Key.END);
            save(ui, "parts/gauge-last");
        }
    }

    private static void activity() throws IOException {
        var spinner = new Spinner("Loading", () -> true, "Ready");
        var wave = new WaveText("Savrita", () -> true);
        wave.intervalMillis(160);
        var root = new Root(Node.rows("activity", line("spinner", spinner, 1), line("gap", Controls.text(() -> ""), 1),
                line("wave", wave, 1), line("close", Controls.input("Close"), 1)), "close", 1, 1, DARK);
        root.glyphs(GlyphSet.MODERN);
        var profile = new Profile(14, 4, false, Palette.RGB);
        var screen = new Rect(0, 0, 14, 4);
        try (root) {
            root.updateProfile(profile);
            for (int frame = 0; frame < 20; frame++) {
                root.update(screen, Palette.RGB);
                var output = new Frame(profile);
                root.paint(output, screen);
                write("motion/%02d".formatted(frame), FrameExport.svg(output), "Manual " + frame * 100 + " ms",
                        new Rect(0, 0, 14, 3));
                spinner.advance();
                if ((frame + 1) * 100 / 160 > frame * 100 / 160) {
                    wave.advance();
                }
            }
        }
    }

    private static void controls() throws IOException {
        for (boolean editable : List.of(false, true)) {
            String name = editable ? "editable" : "combo";
            var choice = Controls.combo("Period", List.of("Daily", "Weekly", "Monthly"), editable);
            try (var ui = panel(Node.leaf("choice", choice), "choice", 36, 6)) {
                key(ui, Key.DOWN);
                save(ui, "parts/" + name + "-preview");
                key(ui, Key.ENTER);
                save(ui, "parts/" + name + "-committed");
            }
        }
        try (var ui = panel(Node.leaf("error", new ErrorDisplay("Import failed", "The file is unavailable.")),
                "error", 44, 4)) {
            key(ui, Key.ENTER);
            save(ui, "parts/error-details");
        }
        var tabs = Node.tabs("reports", Node.leaf("daily", Controls.input("Daily total")).tabCaption("Daily"),
                Node.leaf("weekly", Controls.input("Weekly total")).tabCaption("Weekly"));
        try (var ui = panel(tabs, "reports", 36, 3)) {
            save(ui, "parts/tabs-first");
            key(ui, Key.RIGHT);
            key(ui, Key.NEXT);
            save(ui, "parts/tabs-second");
        }
        int[] count = {0};
        var menu = Controls.menu("Actions", List.of(new Controls.Group("Counter", List.of(
                new Command("increment", "Count", () -> true, () -> count[0]++),
                new Command("reset", "Reset", () -> count[0] > 0, () -> count[0] = 0)))));
        try (var ui = panel(Node.leaf("actions", menu), "actions", 36, 6)) {
            key(ui, Key.ENTER);
            save(ui, "parts/open-menu");
            key(ui, Key.ENTER);
            key(ui, Key.ENTER);
            key(ui, Key.DOWN);
            save(ui, "parts/enabled-menu");
        }
        try (var ui = panel(Node.rows("panel", line("label", Controls.label("Import queue"), 1),
                line("text", Controls.text(() -> "860 pending jobs"), 1),
                line("input", Controls.input("Team"), 2)), "input", 32, 4)) {
            write("parts/label", ui.screenshot(), "Import queue", new Rect(0, 0, 32, 1));
            write("parts/text", ui.screenshot(), "Pending jobs", new Rect(0, 1, 32, 1));
        }
        var routes = new Node[12];
        for (int i = 0; i < routes.length; i++) {
            routes[i] = line("row" + i, Controls.label("Route R" + (10 + i)), 1);
        }
        var root = new Root(Node.scroll("routes", false, routes), "routes", 16, 4, DARK);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(22, 5, false, Palette.RGB), root)) {
            root.scroll("routes", 3);
            ui.tick();
            save(ui, "parts/vertical");
        }
    }

    private static Command command(String name, boolean enabled) {
        return new Command(name.toLowerCase(java.util.Locale.ROOT), name, () -> enabled, () -> {});
    }

    private static void menus(boolean retro) throws IOException {
        var menu = Controls.menu("File", List.of(new Controls.Group("File", List.of(command("Open", true),
                command("Edit", false), command("Export", true), command("Exit", true)))))
                .belowHeading().showGroups(false).bordered(true).separatorBefore("exit")
                .shortcuts(Map.of("open", "F2", "edit", "Ctrl-A", "exit", "Alt-X"));
        menu.submenu("export", List.of(new Controls.Group("Format", List.of(command("CSV", true),
                command("Plain text", true)))));
        String[] help = {"Open a report."};
        menu.addItemListener(event -> {
            if (event.kind() == Controls.Menu.Kind.HIGHLIGHTED) {
                help[0] = switch (event.command().id()) {
                    case "csv" -> "Export rows as CSV.";
                    case "export" -> "Choose an export format.";
                    default -> "Open a report.";
                };
            }
        });
        var root = new Root(Node.rows("panel", line("file", menu, 1), Node.leaf("report", Controls.input("Report")),
                line("help", Controls.text(() -> help[0]), 1)), "file", 1, 1, retro ? RETRO : DARK);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(72, 12, false, Palette.RGB), root)) {
            key(ui, Key.ENTER);
            if (!retro) {
                save(ui, "parts/menu-open");
            }
            key(ui, Key.DOWN);
            key(ui, Key.DOWN);
            key(ui, Key.RIGHT);
            save(ui, retro ? "parts/menu-retro" : "parts/menu-export");
        }
    }

    private static void status() throws IOException {
        var file = Controls.menu("File", List.of(new Controls.Group("File", List.of(command("Open", true),
                command("Close", false))))).showGroups(false).bordered(true);
        var clock = new StatusBar.Text("clock", () -> "09:30:00");
        var bar = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F2, command("Save", true)),
                new StatusBar.Popup("file", FunctionKey.F8, file, () -> true)), List.of(clock)));
        var root = new Root(Node.rows("screen", Node.leaf("input", Controls.input("Report")),
                line("status", bar, 1).style("surface", "footer")), "input", 1, 1, DARK);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(52, 9, false, Palette.RGB), root)) {
            ui.send(FunctionKey.F8.input());
            save(ui, "parts/status-menu");
            key(ui, Key.ESCAPE);
            var context = new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, command("Help", true)),
                    new StatusBar.Text("hint", () -> "| Enter a report name")), List.of(clock));
            root.open(Node.rows("dialog", Node.leaf("name", Controls.input("Name"))).style("split", "dialog"),
                    "name", new Rect(3, 1, 38, 4), true).title("New report").statusBar(context);
            ui.tick();
            save(ui, "parts/status-help");
        }
    }

    private static void windows(boolean retro) throws IOException {
        var root = new Root(Node.leaf("query", Controls.input("Query")), "query", 50, 15, retro ? RETRO : DARK);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(60, 16, false, Palette.RGB, true), root)) {
            var close = command("Close", true);
            var inspector = root.open(Node.rows("details", Node.leaf("note", Controls.input("Note")),
                    line("button", Controls.button(close), 2)).style("split", "window"),
                    "note", new Rect(4, 3, 40, 8), false).title("Inspector")
                    .frame(retro ? Surface.Border.THICK : Surface.Border.PLAIN).footer("F7 Close").defaultButton(close);
            ui.tick();
            ui.send(new Input(Key.TEXT, "Check queue capacity"));
            save(ui, retro ? "parts/window-retro" : "parts/window-dark");
            if (!retro) {
                save(ui, "parts/window");
                root.confirm(new Rect(17, 7, 40, 6), "Close the inspector?", inspector::close);
                ui.tick();
                save(ui, "parts/window-modal");
            }
        }
    }

    private static void buttons(boolean retro) throws IOException {
        var root = new Root(Node.leaf("query", Controls.input("Query")), "query", 1, 1, retro ? RETRO : DARK);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(52, 9, false, Palette.RGB, true), root)) {
            var save = command("Save", true);
            var bar = Controls.bar(List.of(save, command("Cancel", true), command("Apply", false)));
            root.open(Node.rows("report", line("name", Controls.input("Report"), 2), line("actions", bar, 2))
                    .style("split", "window"), "actions", new Rect(2, 1, 48, 7), false)
                    .title("Report").defaultButton(save);
            ui.tick();
            String name = retro ? "parts/button-retro" : "parts/button-dark";
            save(ui, name);
            ui.send(new Input(Key.CLICK, 7, 4));
            save(ui, name + "-pressed");
            ui.send(new Input(Key.RELEASE, 0, 0));
        }
        if (!retro) {
            for (var orientation : Controls.Orientation.values()) {
                var save = command("Save", true);
                var bar = Controls.bar(List.of(save, command("Reset", false), command("Cancel", true)), orientation);
                Node form = Node.rows("form", line("team", Controls.input("Team"), 2),
                        line("period", Controls.combo("Period", List.of("Daily", "Weekly"), false), 1));
                boolean vertical = orientation == Controls.Orientation.VERTICAL;
                Node content = vertical ? Node.columns("panel", form, line("actions", bar, 14))
                        : Node.rows("panel", form, line("actions", bar, 2));
                var app = new Root(Node.leaf("base", Controls.input("Query")), "base", 1, 1, DARK);
                app.glyphs(GlyphSet.MODERN);
                try (var ui = new Automation(new Profile(54, 9, false, Palette.RGB), app)) {
                    app.open(content.style("split", "window"), "team", new Rect(0, 0, 54, 9), false)
                            .title("Report").defaultButton(save);
                    ui.tick();
                    save(ui, vertical ? "parts/actions-vertical" : "parts/actions");
                }
            }
        }
    }

    private static void settings() throws IOException {
        var field = new TextField("Team");
        field.value("Operations");
        var check = new CheckBox("Include archived", false);
        var toggle = new Toggle("Notifications", true);
        var list = Controls.list("Period", List.of("Daily", "Weekly", "Monthly"), 3);
        var slider = Controls.slider("Volume", 0, 100, 30);
        var theme = new Theme("""
                :root { background-color: #122541; color: #e1edf9 }
                split { separation: none }
                .panel { padding: 1; border-style: line; border-color: #6695ad }
                .input:focus { background-color: #0c828d; color: white }
                :focus { reverse: true }
                :disabled { dim: true }
                """);
        var root = new Root(Node.rows("panel", line("input", field, 2), line("check", check, 1),
                line("toggle", toggle, 1), line("period", list, 3), line("volume", slider, 1),
                line("meter", Controls.progress(slider::value), 1)).style("split", "panel"), "input", 30, 10, theme);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(58, 14, false, Palette.RGB), root)) {
            save(ui, "settings-initial");
            field.readOnly(true);
            check.checked(true);
            toggle.checked(false);
            list.selected(Set.of(0, 2));
            slider.value(85);
            root.focus("volume");
            ui.tick();
            save(ui, "settings-changed");
            field.readOnly(false);
            field.value("");
            new InputForm().field("input", field, InputForm.required(24)).validate(root);
            toggle.enabled(false);
            ui.tick();
            save(ui, "settings-validation");
        }
        var table = new TextTable(List.of("Queue", "Owner"), List.of(
                List.of("Imports", "Operations"), List.of("Exports", "Support")));
        table.widths(16, 16);
        var text = new Paragraph("All jobs completed.");
        var second = new Root(Node.rows("panel", line("table", table, 4), line("text", text, 2))
                .style("split", "panel"), "table", 30, 6, theme);
        second.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(58, 10, false, Palette.RGB), second)) {
            save(ui, "table-initial");
            table.widths(8, 24);
            text.align(Paragraph.Alignment.CENTER);
            second.invalidate();
            ui.tick();
            save(ui, "table-changed");
        }
    }

    private static void automation() throws IOException {
        var profile = new Profile(60, 16, false, Palette.RGB, true);
        var review = new Input(Key.MNEMONIC, "s");
        try (var ui = new Automation(profile, new Handover().view())) {
            save(ui, "automation/initial");
            ui.send(review);
            save(ui, "automation/validation");
            ui.send(new Input(Key.TEXT, "Operations"));
            save(ui, "automation/text");
            key(ui, Key.NEXT);
            save(ui, "automation/focus");
            ui.send(new Input(Key.CLICK, 4, 4));
            save(ui, "automation/click");
            ui.send(new Input(Key.RELEASE, 4, 4));
            save(ui, "automation/release");
            key(ui, Key.ESCAPE);
            save(ui, "automation/cancel");
            ui.send(review);
            save(ui, "automation/confirm");
            key(ui, Key.ENTER);
            save(ui, "automation/accepted");
            ui.resize(72, 18);
            save(ui, "automation/resized");
        }
        try (var ui = new Automation(new Profile(46, 13, false, Palette.RGB), new Handover().view())) {
            ui.send(new Input(Key.TEXT, "Operations"));
            ui.send(review);
            save(ui, "handover");
            key(ui, Key.ENTER);
            save(ui, "accepted");
        }
        var resources = new Resources("docs");
        Resources.Read<String, String> read = resources.resource();
        var root = new Root(Node.rows("screen", Node.leaf("state", Controls.text(() -> read.snapshot().state().name())),
                Node.leaf("editor", Controls.input("Team"))), "editor", 20, 4, DARK);
        root.glyphs(GlyphSet.MODERN);
        try (var ui = new Automation(new Profile(48, 6, false, Palette.RGB), resources, root, Automation.Capture.INTERNAL)) {
            resources.post(() -> read.bind("probe", "Local OK"));
            save(ui, "automation/posted");
            ui.tick();
            save(ui, "automation/tick");
            var result = new java.util.concurrent.CompletableFuture<String>();
            resources.post(() -> read.load("next", (key, ctx) -> org.egothor.savrita.data.Source.Work.direct(result)));
            ui.tick();
            save(ui, "automation/loading");
            result.complete("Local OK");
            if (!ui.settle(2000)) {
                throw new IllegalStateException("Read did not settle");
            }
            save(ui, "automation/settle");
        }
    }

    /**
     * Renders the documentation fixtures into the prepared build directory.
     *
     * @param args unused command-line arguments
     * @throws IOException if a frame or its metadata cannot be written
     */
    public static void main(String[] args) throws IOException {
        automation();
        settings();
        controls();
        status();
        charts();
        activity();
        for (boolean retro : List.of(false, true)) {
            menus(retro);
            windows(retro);
            buttons(retro);
        }
        for (String mode : List.of("dark", "light", "retro", "ascii")) {
            var profile = new Profile(100, 25, mode.equals("ascii"), Palette.RGB, true);
            var glyphs = mode.equals("ascii") ? GlyphSet.ASCII : GlyphSet.MODERN;
            try (var bench = new Bench(mode, profile, glyphs)) {
                bench.save("workbench-" + mode);
                if (mode.equals("light") || mode.equals("ascii")) {
                    bench.preview(mode);
                }
                bench.gallery();
            }
        }
        var tall = new Profile(100, 32, false, Palette.RGB, true);
        try (var bench = new Bench("dark", tall, GlyphSet.MODERN)) {
            for (String id : List.of("list", "tree")) {
                bench.root.click(bench.paint().row(6).indexOf("R0", id.equals("list") ? 40 : 75), 6);
                bench.save("parts/panel-" + id, new Rect(43, 5, 57, 26), "Local records R0–R15");
            }
        }
        try (var bench = new Bench("retro", RGB, GlyphSet.MODERN)) {
            bench.app.settings();
            bench.paint();
            Rect settings = bench.root.activeWindow().orElseThrow().bounds();
            bench.save("parts/settings-retro", settings, "Settings");
            bench.root.select("tabs", 2);
            bench.save("parts/access-initial-retro", settings, "Access policy at start");
            Frame access = bench.paint();
            int track = java.util.stream.IntStream.range(settings.y(), settings.y() + settings.height())
                    .filter(row -> access.row(row).contains("━")).findFirst().orElseThrow();
            bench.root.handle(new Input(Key.CLICK, 14, track));
            bench.root.handle(new Input(Key.DRAG, 48, track));
            bench.root.handle(new Input(Key.RELEASE, 48, track));
            if (bench.root.offset("policy") == 0) {
                throw new IllegalStateException("Policy did not scroll");
            }
            bench.save("parts/access-scrolled-retro", settings, "Access policy after drag");
            bench.root.confirm(new Rect(20, 6, 48, 7), "Save settings?", () -> {});
            bench.save("parts/confirm-retro", new Rect(20, 6, 48, 7), "Confirm");
        }
        try (var bench = new Bench("dark", RGB, GlyphSet.MODERN)) {
            bench.reference();
        }
        try (var bench = new Bench("dark", RGB, GlyphSet.MODERN)) {
            bench.parentDirectory();
        }
        try (var bench = new Bench("dark", RGB, GlyphSet.MODERN)) {
            bench.menus();
        }
        for (String mode : List.of("legacy", "limited", "ansi16", "ansi256", "mono", "narrow")) {
            Palette palette = switch (mode) {
                case "ansi16" -> Palette.ANSI16;
                case "ansi256" -> Palette.ANSI256;
                case "mono" -> Palette.MONO;
                default -> Palette.RGB;
            };
            var glyphs = mode.equals("legacy") ? GlyphSet.LEGACY : GlyphSet.MODERN;
            var profile = mode.equals("narrow") ? new Profile(40, 12, false, palette, true)
                    : new Profile(100, 25, false, palette, true);
            try (var bench = new Bench(mode, profile, glyphs)) {
                bench.save("parts/" + mode);
                if (palette != Palette.RGB) {
                    bench.preview(mode);
                }
            }
        }
        for (String glyphs : List.of("basic", "extended", "custom")) {
            try (var bench = new Bench(glyphs, RGB, GlyphSet.MODERN)) {
                bench.selectGlyphs(List.of("modern", "basic", "extended", "custom").indexOf(glyphs));
                bench.preview(glyphs);
                bench.app.charts();
                bench.paint();
                bench.root.select("charts", 2);
                bench.save("parts/line-" + glyphs);
                bench.root.select("charts", 3);
                bench.save("parts/scatter-" + glyphs);
            }
        }
    }
}
