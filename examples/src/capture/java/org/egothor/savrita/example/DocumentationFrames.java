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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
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
                Resources.Metrics metrics = data.metrics();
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
            Map<String, Integer> rows = new java.util.HashMap<String, Integer>();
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

        // The provider may discover a different first entry on each run.
        // Set the cursor explicitly for the settled dialog examples.
        private void firstEntry() {
            paint();
            focus("files");
            key(Key.HOME);
            focus("name");
        }

        private void documents() throws IOException {
            Path directory = Documents.fixture();
            try {
                app.documentDirectory(directory);
                Documents docs = app.documents();
                paint();
                String prefix = "documents/" + mode + "-";
                save(prefix + "follow");
                if (mode.equals("dark")) {
                    root.activeWindow().orElseThrow().place(new Rect(2, 2, 42, 12));
                    save(prefix + "narrow", new Rect(2, 2, 42, 12), "Narrow document window");
                    root.activeWindow().orElseThrow().place(new Rect(2, 2, 84, 18));
                    paint();
                }
                docs.log.jump(0);
                docs.log.search("ready", false);
                docs.editor.select(1, 10, 1, 11);
                docs.editor.insert("5");
                docs.editor.select(0, 10, 0, 17);
                save(prefix + "selection");
                docs.files.closeDocument(() -> {});
                save(prefix + "dirty");
                key(Key.ESCAPE);
                docs.editor.undo();
                docs.files.open();
                firstEntry();
                save(prefix + "open");
                key(Key.ESCAPE);
                docs.files.saveAs();
                firstEntry();
                root.handle(new Input(Key.TEXT, "settings.txt"));
                save(prefix + "save-as");
                key(Key.ENTER);
                if (docs.files.state().phase() != DocumentFiles.Phase.OVERWRITE) {
                    throw new IllegalStateException("Expected overwrite confirmation");
                }
                save(prefix + "overwrite");
                key(Key.ESCAPE);
                key(Key.ESCAPE);
                docs.files.saveAs();
                firstEntry();
                root.handle(new Input(Key.TEXT, "../outside"));
                key(Key.ENTER);
                save(prefix + "invalid");
                key(Key.ESCAPE);
                docs.editor.select(0, 0, 0, 0);
                docs.editor.insert("Day\tCount\tTotal\nMon\t12\t780\n");
                docs.editor.presentation(new DocumentSurface.Presentation(32, true, List.of(
                        new DocumentSurface.TabStop(9, DocumentSurface.Alignment.LEFT),
                        new DocumentSurface.TabStop(17, DocumentSurface.Alignment.CENTER),
                        new DocumentSurface.TabStop(27, DocumentSurface.Alignment.RIGHT)), true));
                focus("documentEditor");
                save(prefix + "ruler");
                structured(docs, prefix);
            } finally {
                Documents.clean(directory);
            }
        }

        private void structured(Documents docs, String prefix) throws IOException {
            RichText report = RichText.builder()
                    .heading(1, "Morning shift")
                    .paragraph("Bay 3 received six packages.")
                    .paragraph("See: ")
                    .link("Counting rules", "count").build();
            RichTextViewer viewer = new RichTextViewer(report);
            root.open(Node.leaf("report", viewer).style("surface", "main"), "report",
                    new Rect(10, 4, 60, 10), false).title("Report");
            paint();
            viewer.focusLink(1);
            save(prefix + "rich");
            key(Key.ESCAPE);
            String source = """
                    # Daily reports
                    **Ready** for review. Check *today's* totals.
                    - Export the `daily.csv` file.
                    - Review the [report log](log).
                    > Keep an archive copy.
                    ---
                    | Report | Count |
                    | --- | --- |
                    | Sales | 42 |
                    | Returns | 5 |
                    """;
            if (!docs.editor.load(source.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                throw new IllegalStateException("Expected valid editor input");
            }
            paint();
            root.handle(FunctionKey.F8.input());
            save(prefix + "preview");
            if (mode.equals("dark")) {
                root.activeWindow().orElseThrow().place(new Rect(12, 4, 22, 16));
                save(prefix + "narrow-preview");
            }
            key(Key.ESCAPE);
            root.handle(FunctionKey.F1.input());
            save(prefix + "help");
            root.handle(new Input(Key.TEXT, "/"));
            root.handle(new Input(Key.TEXT, "report"));
            key(Key.ENTER);
            save(prefix + "results");
            root.handle(new Input(Key.TEXT, "["));
            paint();
            root.handle(new Input(Key.TEXT, "n"));
            paint();
            key(Key.ENTER);
            save(prefix + "history");
        }

        private void gallery() throws IOException {
            app.widgets();
            paint();
            Rect window = root.activeWindow().orElseThrow().bounds();
            Map<String, Integer> rows = headings(window);
            List<String> anchors = List.of("Button", "TextField", "Radio buttons", "Select", "Slider",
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
            List<String> sections = List.of("Button", "Label / Value", "Action bar", "CheckBox", "Toggle",
                    "TextField", "Password", "Multiline text", "Radio buttons", "Multiple selection",
                    "Combo box", "Editable combo", "Select", "Number spinner", "Slider", "Progress",
                    "DatePicker", "TextTable", "Tree / ScrollBar", "FilePicker", "Status",
                    "Virtual list", "Virtual table", "Virtual tree", "Tabs / TextChart", "Hourly load (%)",
                    "Horizontal scroll", "Paragraph", "SyntaxHighlighter", "ErrorDisplay", "Spinner",
                    "WaveText", "Logo", "Separator", "Status bar", "Menu", "Partial selection", "Read only",
                    "Disabled", "Activity", "Last known state", "Volume (%)", "Activity indicators");
            List<String> names = List.of("button", "value", "actions", "check", "toggle", "input", "password",
                    "memo", "radio", "list", "combo", "editable", "select", "number", "slider", "progress",
                    "calendar", "table", "tree", "file", "selection", "virtualList", "virtualTable",
                    "virtualTree", "charts", "spark", "horizontal", "paragraph", "syntax", "error",
                    "spinner", "wave", "logo", "separator", "statusbar", "menu", "mixed", "summary", "disabled", "busy", "stale", "formats", "indicators");
            int[] heights = {2, 1, 2, 1, 1, 1, 1, 5, 3, 3, 1, 1, 1, 1, 1, 1, 8, 4, 3,
                    3, 1, 4, 4, 4, 10, 1, 2, 2, 2, 3, 1, 1, 5, 1, 1, 1, 1, 1, 1, 1, 1, 5, 5};
            Set<String> variants = Set.of("input", "password", "memo", "check", "radio", "list", "editable",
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

        private void hostClipboard() throws IOException {
            // The menu preview uses an in-memory provider and never invokes an external helper.
            app.hostClipboard((text, context) -> () -> HostClipboard.Outcome.UNAVAILABLE,
                    Key.HOST_COPY);
            root.open(Node.leaf("sample", Controls.input("Title")), "sample",
                    new Rect(50, 5, 38, 6), false).title("Report");
            paint();
            root.handle(new Input(Key.TEXT, "Daily report"));
            root.clipboard().selectAll().invoke();
            root.openSystemMenu("system");
            key(Key.END);
            save("parts/host-clipboard-" + mode, new Rect(0, 1, 42, 12), "System clipboard command");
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
            for (int i = 0; i < 6; i++) {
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

    /**

     * Capture the same directory before, during and after a controlled listing.

     */
    private static void directories(String mode) throws IOException {
        boolean ascii = mode.equals("ascii");
        Profile profile = new Profile(68, 7, ascii, ascii ? Palette.MONO : Palette.RGB, true);
        Theme theme = switch (mode) {
            case "retro" -> RETRO;
            case "light", "ascii" -> Theme.modernLight();
            default -> DARK;
        };
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch first = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        Resources resources = new Resources("directory");
        FilePicker picker = FilePicker.browse(resources, "archive", "Reports", (key, context, publish) -> {
            start.await();
            publish.accept(new FilePicker.Metadata(new FilePicker.Entry("Daily.csv", "daily", false),
                    1200L, CLOCK.instant()));
            first.countDown();
            finish.await();
            publish.accept(new FilePicker.Metadata(new FilePicker.Entry("Archive", "old", true), null, null));
            publish.accept(new FilePicker.Metadata(new FilePicker.Entry("Weekly.csv", "weekly", false),
                    8200L, CLOCK.instant().minusSeconds(86400)));
        }, FilePicker.Options.defaults(), entry -> {});
        Root root = new Root(Node.leaf("files", picker), "files", 20, 4, theme);
        root.glyphs(ascii ? GlyphSet.ASCII : GlyphSet.MODERN);
        String prefix = "directory/" + mode + "-";
        String fixture = "Workbench " + mode + " " + profile;
        Rect crop = new Rect(0, 0, 0, 0);
        try (Automation ui = new Automation(profile, resources, root, Automation.Capture.INTERNAL)) {
            write(prefix + "loading", ui.screenshot(), fixture, crop);
            start.countDown();
            if (!first.await(2, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new IOException("No first directory entry");
            }
            ui.tick();
            if (picker.state().status() != FilePicker.Status.PARTIAL) {
                throw new IOException("Missing partial listing");
            }
            write(prefix + "partial", ui.screenshot(), fixture, crop);
            finish.countDown();
            if (!ui.settle(2000) || picker.state().status() != FilePicker.Status.READY) {
                throw new IOException("Directory did not settle");
            }
            key(ui, Key.HOME);
            key(ui, Key.DOWN);
            write(prefix + "ready", ui.screenshot(), fixture, crop);
            ui.send(new Input(Key.TEXT, "d"));
            write(prefix + "details", ui.screenshot(), fixture, crop);
            // Hold the existing two worker slots until the pending sort is captured.
            CompletableFuture<String> gate = new CompletableFuture<String>();
            for (int i = 0; i < 2; i++) {
                Resources.Read<Integer, String> busy = resources.resource();
                busy.load(i, (key, context) -> org.egothor.savrita.data.Source.Work.direct(gate));
            }
            ui.send(new Input(Key.TEXT, "s"));
            if (picker.state().status() != FilePicker.Status.SORTING) {
                throw new IOException("Missing pending sort");
            }
            write(prefix + "sorting", ui.screenshot(), fixture, crop);
            gate.complete("released");
            if (!ui.settle(2000)) {
                throw new IOException("Sort did not settle");
            }
            ui.send(new Input(Key.TEXT, "s"));
            if (!ui.settle(2000)) {
                throw new IOException("Descending sort did not settle");
            }
            key(ui, Key.HOME);
            key(ui, Key.DOWN);
            write(prefix + "sorted", ui.screenshot(), fixture, crop);
            ui.resize(24, 7);
            write(prefix + "narrow", ui.screenshot(), fixture, crop);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(interrupted);
        } finally {
            start.countDown();
            finish.countDown();
        }
    }

    private static void charts() throws IOException {
        int[] first = {10, 30, 45, 80, 60, 35, 40, 55, 85, 100, 70, 50};
        int[] second = {20, 45, 30, 15, 25, 55, 65, 50, 30, 15, 10, 5};
        for (TextChart.Kind kind : TextChart.Kind.values()) {
            TextChart chart = new TextChart(kind, kind == TextChart.Kind.GAUGE ? new int[]{70}
                    : kind == TextChart.Kind.BARS ? new int[]{20, 40, 65, 95} : first);
            if (kind == TextChart.Kind.DUAL || kind == TextChart.Kind.MIRROR) {
                chart.second(second);
            }
            if (kind == TextChart.Kind.LINE || kind == TextChart.Kind.SCATTER) {
                chart.axes("08:00", "19:00").braille(true);
            }
            Root root = new Root(Node.rows("panel", Node.leaf("chart", chart),
                    line("close", Controls.button(new Command("close", "Close", () -> true, () -> {})), 1)),
                    "close", 8, 2, DARK);
            root.glyphs(GlyphSet.MODERN);
            try (Automation ui = new Automation(new Profile(42, 10, true, Palette.RGB), root)) {
                write("parts/ascii-" + kind, ui.screenshot(), "ASCII RGB " + kind, new Rect(0, 0, 42, 9));
                ui.resize(16, 6);
                write("parts/compact-" + kind, ui.screenshot(), "ASCII RGB " + kind, new Rect(0, 0, 16, 5));
            }
        }
        Controls.NumberField slider = Controls.slider("Load", 0, 100, 70);
        Node content = Node.rows("panel", line("input", slider, 1),
                line("progress", Controls.progress(slider::value), 1),
                line("stored", new TextChart(TextChart.Kind.GAUGE, 70), 1),
                line("live", new LineGauge(slider::value), 1));
        try (Automation ui = panel(content, "input", 42, 4)) {
            save(ui, "parts/gauge-first");
            key(ui, Key.END);
            save(ui, "parts/gauge-last");
        }
    }

    private static void activity() throws IOException {
        Spinner spinner = new Spinner("Loading", () -> true, "Ready");
        WaveText wave = new WaveText("Savrita", () -> true);
        wave.intervalMillis(160);
        Root root = new Root(Node.rows("activity", line("spinner", spinner, 1), line("gap", Controls.text(() -> ""), 1),
                line("wave", wave, 1), line("close", Controls.input("Close"), 1)), "close", 1, 1, DARK);
        root.glyphs(GlyphSet.MODERN);
        Profile profile = new Profile(14, 4, false, Palette.RGB);
        Rect screen = new Rect(0, 0, 14, 4);
        try (root) {
            root.updateProfile(profile);
            for (int frame = 0; frame < 20; frame++) {
                root.update(screen, Palette.RGB);
                Frame output = new Frame(profile);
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
            Controls.Choice choice = Controls.combo("Period", List.of("Daily", "Weekly", "Monthly"), editable);
            try (Automation ui = panel(Node.leaf("choice", choice), "choice", 36, 6)) {
                key(ui, Key.DOWN);
                save(ui, "parts/" + name + "-preview");
                key(ui, Key.ENTER);
                save(ui, "parts/" + name + "-committed");
            }
        }
        try (Automation ui = panel(Node.leaf("error", new ErrorDisplay("Import failed", "The file is unavailable.")),
                "error", 44, 4)) {
            key(ui, Key.ENTER);
            save(ui, "parts/error-details");
        }
        Node tabs = Node.tabs("reports", Node.leaf("daily", Controls.input("Daily total")).tabCaption("Daily"),
                Node.leaf("weekly", Controls.input("Weekly total")).tabCaption("Weekly"));
        try (Automation ui = panel(tabs, "reports", 36, 3)) {
            save(ui, "parts/tabs-first");
            key(ui, Key.RIGHT);
            key(ui, Key.NEXT);
            save(ui, "parts/tabs-second");
        }
        int[] count = {0};
        Controls.Menu menu = Controls.menu("Actions", List.of(new Controls.Group("Counter", List.of(
                new Command("increment", "Count", () -> true, () -> count[0]++),
                new Command("reset", "Reset", () -> count[0] > 0, () -> count[0] = 0)))));
        try (Automation ui = panel(Node.leaf("actions", menu), "actions", 36, 6)) {
            key(ui, Key.ENTER);
            save(ui, "parts/open-menu");
            key(ui, Key.ENTER);
            key(ui, Key.ENTER);
            key(ui, Key.DOWN);
            save(ui, "parts/enabled-menu");
        }
        try (Automation ui = panel(Node.rows("panel", line("label", Controls.label("Import queue"), 1),
                line("text", Controls.text(() -> "860 pending jobs"), 1),
                line("input", Controls.input("Team"), 2)), "input", 32, 4)) {
            write("parts/label", ui.screenshot(), "Import queue", new Rect(0, 0, 32, 1));
            write("parts/text", ui.screenshot(), "Pending jobs", new Rect(0, 1, 32, 1));
        }
        Node[] routes = new Node[12];
        for (int i = 0; i < routes.length; i++) {
            routes[i] = line("row" + i, Controls.label("Route R" + (10 + i)), 1);
        }
        Root root = new Root(Node.scroll("routes", false, routes), "routes", 16, 4, DARK);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(22, 5, false, Palette.RGB), root)) {
            root.scroll("routes", 3);
            ui.tick();
            save(ui, "parts/vertical");
        }
    }

    private static Command command(String name, boolean enabled) {
        return new Command(name.toLowerCase(java.util.Locale.ROOT), name, () -> enabled, () -> {});
    }

    private static void menus(boolean retro) throws IOException {
        Controls.Menu menu = Controls.menu("File", List.of(new Controls.Group("File", List.of(command("Open", true),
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
        Root root = new Root(Node.rows("panel", line("file", menu, 1), Node.leaf("report", Controls.input("Report")),
                line("help", Controls.text(() -> help[0]), 1)), "file", 1, 1, retro ? RETRO : DARK);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(72, 12, false, Palette.RGB), root)) {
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
        Controls.Menu file = Controls.menu("File", List.of(new Controls.Group("File", List.of(command("Open", true),
                command("Close", false))))).showGroups(false).bordered(true);
        StatusBar.Text clock = new StatusBar.Text("clock", () -> "09:30:00");
        StatusBar bar = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F2, command("Save", true)),
                new StatusBar.Popup("file", FunctionKey.F8, file, () -> true)), List.of(clock)));
        Root root = new Root(Node.rows("screen", Node.leaf("input", Controls.input("Report")),
                line("status", bar, 1).style("surface", "footer")), "input", 1, 1, DARK);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(52, 9, false, Palette.RGB), root)) {
            ui.send(FunctionKey.F8.input());
            save(ui, "parts/status-menu");
            key(ui, Key.ESCAPE);
            StatusBar.Layout context = new StatusBar.Layout(List.of(new StatusBar.Action(FunctionKey.F1, command("Help", true)),
                    new StatusBar.Text("hint", () -> "| Enter a report name")), List.of(clock));
            root.open(Node.rows("dialog", Node.leaf("name", Controls.input("Name"))).style("split", "dialog"),
                    "name", new Rect(3, 1, 38, 4), true).title("New report").statusBar(context);
            ui.tick();
            save(ui, "parts/status-help");
        }
    }

    private static void windows(boolean retro) throws IOException {
        Root root = new Root(Node.leaf("query", Controls.input("Query")), "query", 50, 15, retro ? RETRO : DARK);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(60, 16, false, Palette.RGB, true), root)) {
            Command close = command("Close", true);
            Root.Window inspector = root.open(Node.rows("details", Node.leaf("note", Controls.input("Note")),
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
        Root root = new Root(Node.leaf("query", Controls.input("Query")), "query", 1, 1, retro ? RETRO : DARK);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(52, 9, false, Palette.RGB, true), root)) {
            Command save = command("Save", true);
            View bar = Controls.bar(List.of(save, command("Cancel", true), command("Apply", false)));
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
            for (Controls.Orientation orientation : Controls.Orientation.values()) {
                Command save = command("Save", true);
                View bar = Controls.bar(List.of(save, command("Reset", false), command("Cancel", true)), orientation);
                Node form = Node.rows("form", line("team", Controls.input("Team"), 2),
                        line("period", Controls.combo("Period", List.of("Daily", "Weekly"), false), 1));
                boolean vertical = orientation == Controls.Orientation.VERTICAL;
                Node content = vertical ? Node.columns("panel", form, line("actions", bar, 14))
                        : Node.rows("panel", form, line("actions", bar, 2));
                Root app = new Root(Node.leaf("base", Controls.input("Query")), "base", 1, 1, DARK);
                app.glyphs(GlyphSet.MODERN);
                try (Automation ui = new Automation(new Profile(54, 9, false, Palette.RGB), app)) {
                    app.open(content.style("split", "window"), "team", new Rect(0, 0, 54, 9), false)
                            .title("Report").defaultButton(save);
                    ui.tick();
                    save(ui, vertical ? "parts/actions-vertical" : "parts/actions");
                }
            }
        }
    }

    private static void settings() throws IOException {
        TextField field = new TextField("Team");
        field.value("Operations");
        CheckBox check = new CheckBox("Include archived", false);
        Toggle toggle = new Toggle("Notifications", true);
        Controls.Choice list = Controls.list("Period", List.of("Daily", "Weekly", "Monthly"), 3);
        Controls.NumberField slider = Controls.slider("Volume", 0, 100, 30);
        Theme theme = new Theme("""
                :root { background-color: #122541; color: #e1edf9 }
                split { separation: none }
                .panel { padding: 1; border-style: line; border-color: #6695ad }
                .input:focus { background-color: #0c828d; color: white }
                :focus { reverse: true }
                :disabled { dim: true }
                """);
        Root root = new Root(Node.rows("panel", line("input", field, 2), line("check", check, 1),
                line("toggle", toggle, 1), line("period", list, 3), line("volume", slider, 1),
                line("meter", Controls.progress(slider::value), 1)).style("split", "panel"), "input", 30, 10, theme);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(58, 14, false, Palette.RGB), root)) {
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
        TextTable table = new TextTable(List.of("Queue", "Owner"), List.of(
                List.of("Imports", "Operations"), List.of("Exports", "Support")));
        table.widths(16, 16);
        Paragraph text = new Paragraph("All jobs completed.");
        Root second = new Root(Node.rows("panel", line("table", table, 4), line("text", text, 2))
                .style("split", "panel"), "table", 30, 6, theme);
        second.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(58, 10, false, Palette.RGB), second)) {
            save(ui, "table-initial");
            table.widths(8, 24);
            text.align(Paragraph.Alignment.CENTER);
            second.invalidate();
            ui.tick();
            save(ui, "table-changed");
        }
    }

    private static void automation() throws IOException {
        Profile profile = new Profile(60, 16, false, Palette.RGB, true);
        Input review = new Input(Key.MNEMONIC, "s");
        try (Automation ui = new Automation(profile, new Handover().view())) {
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
        try (Automation ui = new Automation(new Profile(46, 13, false, Palette.RGB), new Handover().view())) {
            ui.send(new Input(Key.TEXT, "Operations"));
            ui.send(review);
            save(ui, "handover");
            key(ui, Key.ENTER);
            save(ui, "accepted");
        }
        Resources resources = new Resources("docs");
        Resources.Read<String, String> read = resources.resource();
        Root root = new Root(Node.rows("screen", Node.leaf("state", Controls.text(() -> read.snapshot().state().name())),
                Node.leaf("editor", Controls.input("Team"))), "editor", 20, 4, DARK);
        root.glyphs(GlyphSet.MODERN);
        try (Automation ui = new Automation(new Profile(48, 6, false, Palette.RGB), resources, root, Automation.Capture.INTERNAL)) {
            resources.post(() -> read.bind("probe", "Local OK"));
            save(ui, "automation/posted");
            ui.tick();
            save(ui, "automation/tick");
            CompletableFuture<String> result = new CompletableFuture<String>();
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
     * @param args optional documents or host-clipboard selector for scoped workbench recapture
     * @throws IOException if a frame or its metadata cannot be written
     */
    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("annotations")) {
            annotations();
            return;
        }
        if (args.length == 1 && args[0].equals("host-clipboard")) {
            hostProfiles();
            return;
        }
        if (args.length == 1 && args[0].equals("documents")) {
            for (String mode : List.of("dark", "light", "retro", "ascii")) {
                documentProfile(mode);
            }
            return;
        }
        hostProfiles();
        annotations();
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
            Profile profile = new Profile(100, 25, mode.equals("ascii"), Palette.RGB, true);
            GlyphSet glyphs = mode.equals("ascii") ? GlyphSet.ASCII : GlyphSet.MODERN;
            try (Bench bench = new Bench(mode, profile, glyphs)) {
                bench.save("workbench-" + mode);
                if (mode.equals("light") || mode.equals("ascii")) {
                    bench.preview(mode);
                }
                bench.gallery();
            }
        }
        for (String mode : List.of("dark", "light", "retro", "ascii")) {
            directories(mode);
            documentProfile(mode);
        }
        Profile tall = new Profile(100, 32, false, Palette.RGB, true);
        try (Bench bench = new Bench("dark", tall, GlyphSet.MODERN)) {
            for (String id : List.of("list", "tree")) {
                bench.root.click(bench.paint().row(6).indexOf("R0", id.equals("list") ? 40 : 75), 6);
                bench.save("parts/panel-" + id, new Rect(43, 5, 57, 26), "Local records R0–R15");
            }
        }
        try (Bench bench = new Bench("retro", RGB, GlyphSet.MODERN)) {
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
        try (Bench bench = new Bench("dark", RGB, GlyphSet.MODERN)) {
            bench.reference();
        }
        try (Bench bench = new Bench("dark", RGB, GlyphSet.MODERN)) {
            bench.parentDirectory();
        }
        try (Bench bench = new Bench("dark", RGB, GlyphSet.MODERN)) {
            bench.menus();
        }
        for (String mode : List.of("legacy", "limited", "ansi16", "ansi256", "mono", "narrow")) {
            Palette palette = switch (mode) {
                case "ansi16" -> Palette.ANSI16;
                case "ansi256" -> Palette.ANSI256;
                case "mono" -> Palette.MONO;
                default -> Palette.RGB;
            };
            GlyphSet glyphs = mode.equals("legacy") ? GlyphSet.LEGACY : GlyphSet.MODERN;
            Profile profile = mode.equals("narrow") ? new Profile(40, 12, false, palette, true)
                    : new Profile(100, 25, false, palette, true);
            try (Bench bench = new Bench(mode, profile, glyphs)) {
                bench.save("parts/" + mode);
                if (palette != Palette.RGB) {
                    bench.preview(mode);
                }
            }
        }
        for (String glyphs : List.of("basic", "extended", "custom")) {
            try (Bench bench = new Bench(glyphs, RGB, GlyphSet.MODERN)) {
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

    private static void annotations() throws IOException {
        for (String mode : List.of("dark", "light", "retro", "ascii")) {
            boolean ascii = mode.equals("ascii");
            Profile profile = new Profile(64, 16, ascii, ascii ? Palette.MONO : Palette.RGB, true);
            try (Application app = CounterDesktopApplication.create(new CounterDesktop())) {
                if (mode.equals("light")) {
                    app.selectTheme("modernLight");
                } else if (mode.equals("retro")) {
                    app.root().theme(RETRO);
                }
                if (ascii) {
                    app.root().glyphs(GlyphSet.ASCII);
                }
                try (Automation ui = new Automation(profile, app.root())) {
                    ui.send(FunctionKey.F8.input());
                    ui.send(FunctionKey.F8.input());
                    ui.send(new Input(Key.ESCAPE));
                    String fixture = "CounterDesktop " + mode + " ascii=" + ascii
                            + " palette=" + profile.palette() + " mouse=true";
                    write("annotations/counter-" + mode, ui.screenshot(), fixture, new Rect(0, 0, 64, 16));
                    ui.send(new Input(Key.ESCAPE));
                    app.root().open(Node.leaf("note", Controls.input("Note")), "note",
                            new Rect(30, 5, 28, 7), false).title("Note");
                    ui.tick();
                    write("annotations/workspace-" + mode, ui.screenshot(), fixture, new Rect(0, 0, 64, 16));
                    if (mode.equals("dark")) {
                        app.root().openSystemMenu("system");
                        ui.tick();
                        for (int i = 0; i < 3; i++) {
                            ui.send(new Input(Key.DOWN));
                        }
                        ui.send(new Input(Key.RIGHT));
                        write("annotations/workspace-menu", ui.screenshot(), fixture, new Rect(0, 0, 64, 16));
                        ui.send(new Input(Key.ESCAPE));
                        ui.send(new Input(Key.ESCAPE));
                        app.workspace(Application.Workspace.MEDIUM);
                        ui.tick();
                        write("annotations/workspace-medium", ui.screenshot(), fixture, new Rect(0, 0, 64, 16));
                        app.workspace(Application.Workspace.SOLID);
                        ui.tick();
                        write("annotations/workspace-solid", ui.screenshot(), fixture, new Rect(0, 0, 64, 16));
                    }
                }
            }
        }
        ReportDesk owner = new ReportDesk();
        try (Application app = ReportDeskApplication.create(owner);
             Automation ui = new Automation(new Profile(80, 24, false, Palette.RGB, true), app.root())) {
            ui.send(FunctionKey.F8.input());
            owner.current().control("limited", Controls.Check.class).checked(true);
            ui.tick();
            save(ui, "annotations/report");
            ui.resize(48, 16);
            save(ui, "annotations/report-narrow");
            owner.current().window().close();
            ui.tick();
            save(ui, "annotations/report-listener");
        }
    }

    private static void hostProfiles() throws IOException {
        for (String mode : List.of("dark", "light", "retro", "ascii")) {
            boolean ascii = mode.equals("ascii");
            Profile profile = new Profile(100, 25, ascii, ascii ? Palette.MONO : Palette.RGB, true);
            try (Bench bench = new Bench(mode, profile, ascii ? GlyphSet.ASCII : GlyphSet.MODERN)) {
                bench.hostClipboard();
            }
        }
    }

    private static void documentProfile(String mode) throws IOException {
        boolean ascii = mode.equals("ascii");
        Profile profile = new Profile(100, 25, ascii, ascii ? Palette.MONO : Palette.RGB, true);
        try (Bench bench = new Bench(mode, profile, ascii ? GlyphSet.ASCII : GlyphSet.MODERN)) {
            bench.documents();
        }
    }
}
