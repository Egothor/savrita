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

package org.egothor.savrita.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Visibility;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class P5Test {
    private static Frame paint(View view, GlyphSet glyphs, int width, int height) {
        try (Root root = new Root(Node.rows("panel", Node.leaf("sample", view).size(height, height, 0),
                Node.leaf("field", Controls.input("A"))), "field", 1, 1, Theme.modernDark())) {
            root.glyphs(glyphs);
            Screen.Profile profile = new Screen.Profile(width, height + 1, glyphs == GlyphSet.ASCII, Palette.RGB);
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, width, height + 1));
            return frame;
        }
    }

    @Test
    void allMasksAreIndependentOfInsertionOrder() {
        Braille grid = new Braille();
        int[] columns = {0, 0, 0, 1, 1, 1, 0, 1};
        int[] rows = {0, 1, 2, 0, 1, 2, 3, 3};
        for (int mask = 0; mask < 256; mask++) {
            grid.reset(1, 1);
            for (int bit = 7; bit >= 0; bit--) {
                if ((mask & (1 << bit)) != 0) {
                    grid.point(columns[bit], rows[bit]);
                    grid.point(columns[bit], rows[bit]);
                }
            }
            assertEquals(0x2800 + mask, grid.glyph(0, 0).charAt(0));
        }
    }

    @Test
    void segmentsClipBeforeSamplingAndUnionAtCrossings() {
        Braille grid = new Braille();
        grid.reset(2, 1);
        grid.segment(Integer.MIN_VALUE, 0, Integer.MAX_VALUE, 0);
        assertEquals("⠉", grid.glyph(0, 0));
        assertEquals("⠉", grid.glyph(1, 0));
        grid.segment(0, -100, 0, 100);
        assertEquals("⡏", grid.glyph(0, 0));
        grid.reset(2, 1);
        grid.segment(0, 0, 3, 3);
        grid.segment(3, 0, 0, 3);
        assertEquals(0x2800 + 1 + 16 + 32 + 64, grid.glyph(0, 0).charAt(0));
        assertEquals(0x2800 + 8 + 2 + 4 + 128, grid.glyph(1, 0).charAt(0));
        grid.point(-1, 0);
        grid.point(4, 0);
        grid.segment(-10, -5, -2, -1);
        assertEquals(0x2800 + 1 + 16 + 32 + 64, grid.glyph(0, 0).charAt(0));
        assertThrows(IllegalArgumentException.class, () -> grid.reset(65537, 1));
        grid.reset(0, 0);
        grid.segment(0, 0, 3, 3);
    }

    @Test
    void densePlotsPreserveEndpointsAndRestrictedFallback() {
        int[] samples = new int[256];
        samples[255] = 100;
        for (TextChart.Kind kind : List.of(TextChart.Kind.LINE, TextChart.Kind.SCATTER)) {
            TextChart chart = new TextChart(kind, samples).axes("AM", "PM").braille(true);
            Frame frame = paint(chart, GlyphSet.MODERN, 12, 5);
            assertEquals("100%│", frame.row(0).substring(0, 5));
            assertEquals("AM   PM", frame.row(4).substring(5));
            assertEquals(8, frame.row(0).charAt(11) & 8);
            assertEquals(192, frame.row(2).charAt(5) & 192);
            for (GlyphSet profile : List.of(GlyphSet.BASIC, GlyphSet.ASCII, GlyphSet.LEGACY)) {
                Frame fallback = paint(chart, profile, 12, 5);
                assertTrue(fallback.row(0).contains("*") || fallback.row(4).contains("*"));
            }
            chart.values(50, 50, 50);
            Frame constant = paint(chart, GlyphSet.MODERN, 8, 3);
            assertEquals(4, constant.row(1).charAt(0) & 4);
            assertEquals(32, constant.row(1).charAt(7) & 32);
            assertThrows(IllegalArgumentException.class, () -> chart.values());
            assertThrows(IllegalArgumentException.class, () -> chart.values(new int[257]));
        }
    }

    @Test
    void quantizationPreservesEndpointsAndOpposingSeries() {
        assertEquals(0, Quantize.scale(0, Integer.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE, Quantize.scale(100, Integer.MAX_VALUE));
        assertEquals(1, Quantize.scale(50, 1));
        TextChart mirror = new TextChart(TextChart.Kind.MIRROR, 25, 100);
        mirror.second(25, 100);
        Frame graph = paint(mirror, GlyphSet.MODERN, 8, 5);
        assertTrue(graph.row(1).startsWith("▄█"));
        assertTrue(graph.row(3).startsWith("▀█"));
        assertNotEquals(graph.ink(1, 1), graph.ink(1, 3));
        assertTrue(paint(mirror, GlyphSet.ASCII, 8, 5).row(3).contains("+"));
        TextChart dual = new TextChart(TextChart.Kind.DUAL, 0, 100);
        dual.second(100, 0);
        assertTrue(paint(dual, GlyphSet.MODERN, 8, 2).row(1).startsWith("B █▁"));
        assertTrue(paint(new TextChart(TextChart.Kind.BARS, 50), GlyphSet.MODERN, 8, 1).row(0).endsWith("█▌░"));
        assertTrue(paint(new TextChart(TextChart.Kind.COLUMNS, 25), GlyphSet.MODERN, 8, 1).row(0).startsWith("▂"));
        assertTrue(paint(new TextChart(TextChart.Kind.SPARKLINE, 0, 100), GlyphSet.MODERN, 8, 1).row(0).startsWith("▁█"));
    }

    @Test
    void onlyActualChartChangesAreDelivered() {
        TextChart chart = new TextChart(TextChart.Kind.LINE, 10, 20, 30);
        List<TextChart.Change> changes = new ArrayList<>();
        chart.observeChart(changes::add);
        chart.values(10, 20, 30);
        chart.values(10, 25, 30);
        chart.braille(true).braille(true);
        chart.axes("a", "b").axes("a", "b");
        assertEquals(3, changes.size());
        TextChart.DataChanged delta = assertInstanceOf(TextChart.DataChanged.class, changes.getFirst());
        assertEquals(1, delta.from());
        assertEquals(2, delta.to());
        paint(chart, GlyphSet.MODERN, 20, 5);
        chart.values(1);
        assertEquals(3, changes.size());
        TextChart gauge = new TextChart(TextChart.Kind.GAUGE, 0);
        gauge.observeChart(changes::add);
        gauge.values(100);
        gauge.values(100);
        assertEquals(new TextChart.ValueChanged(null, Observation.Cause.PROGRAMMATIC, 0, 100), changes.getLast());
        assertThrows(IllegalStateException.class, () -> gauge.braille(true));
    }

    @Test
    void modernGaugesReserveWidthAndSampleOnce() {
        AtomicInteger reads = new AtomicInteger();
        for (int value : List.of(0, 9, 10, 100, 101)) {
            LineGauge gauge = new LineGauge(() -> {
                reads.incrementAndGet();
                return value;
            });
            String row = paint(gauge, GlyphSet.MODERN, 15, 1).row(0);
            assertEquals('%', row.charAt(3));
            assertEquals(10, row.substring(5).length());
            assertEquals(value == 0 ? "──────────" : value >= 100 ? "━━━━━━━━━━" : "━─────────", row.substring(5));
        }
        assertEquals(5, reads.get());
        assertEquals(4101, paint(new TextChart(TextChart.Kind.GAUGE, 100), GlyphSet.MODERN, 4101, 1).row(0).length());
    }

    @Test
    void paragraphAndErrorPublishOnlyOwnedTransitions() {
        String source = "int x = 1;\nreturn x;";
        Paragraph paragraph = new Paragraph(source);
        List<Paragraph.Change> changes = new ArrayList<>();
        paragraph.observeParagraph(changes::add);
        paragraph.prefix(Paragraph.Prefix.NUMBERS).highlight(SyntaxHighlighter.javaLines());
        paragraph.value(source);
        assertEquals(2, changes.size());
        assertEquals(source, paragraph.source());
        Frame frame = paint(paragraph, GlyphSet.MODERN, 15, 2);
        assertTrue(frame.row(0).startsWith("1 int"));
        assertNotEquals(frame.ink(2, 0), frame.ink(6, 0));
        ErrorDisplay report = new ErrorDisplay("Import failed", "one\ntwo\nthree");
        List<ErrorDisplay.DetailsChanged> details = new ArrayList<>();
        report.observeDetails(details::add);
        report.expanded(true);
        report.expanded(true);
        List<ScrollBar.RangeChange> ranges = new ArrayList<>();
        report.observableModel().observeRange(ranges::add);
        report.update(new Rect(0, 0, 10, 1));
        report.position(8);
        report.position(8);
        assertEquals(2, ranges.size());
        assertEquals(1, details.size());
        assertTrue(paint(report, GlyphSet.MODERN, 20, 3).row(0).contains("Details"));
    }

    @Test
    void animationConfigurationDoesNotPollTheSupplier() {
        AtomicInteger reads = new AtomicInteger();
        Spinner spinner = Spinner.styled("Import", () -> reads.incrementAndGet() > 0, "Ready", Spinner.Style.CIRCLE);
        List<AnimatedView.ActivityStateChanged> changes = new ArrayList<>();
        spinner.observeActivity(changes::add);
        spinner.pause();
        spinner.pause();
        spinner.resume();
        spinner.intervalMillis(200);
        spinner.intervalMillis(200);
        assertEquals(0, reads.get());
        spinner.advance();
        assertEquals(3, changes.size());
        assertEquals(1, reads.get());
        assertTrue(paint(spinner, GlyphSet.MODERN, 12, 1).row(0).startsWith("◓"));
        assertTrue(paint(spinner, GlyphSet.ASCII, 12, 1).row(0).startsWith("\\"));
    }

    @Test
    void allSpinnerFamiliesAndWaveUseProfileAwareInk() {
        String[] glyphs = {"⠋", "◐", "◴", "▁", "-"};
        for (Spinner.Style style : Spinner.Style.values()) {
            Spinner spinner = Spinner.styled("Sync", () -> true, "Ready", style);
            assertTrue(paint(spinner, GlyphSet.MODERN, 12, 1).row(0).startsWith(glyphs[style.ordinal()]));
            assertTrue(paint(spinner, GlyphSet.BASIC, 12, 1).row(0).startsWith("-"));
        }
        WaveText wave = new WaveText("Transfer", () -> true);
        Frame frame = paint(wave, GlyphSet.MODERN, 12, 1);
        assertNotEquals(frame.ink(0, 0), frame.ink(1, 0));
        assertNotEquals(frame.ink(1, 0), frame.ink(4, 0));
        assertTrue(paint(new Logo("A", true), GlyphSet.MODERN, 6, 5).row(0).contains("▒"));
    }

    @Test
    void activityCyclesUseDistinctCellsAndRespectRoleOverrides() {
        List<String> sequences = List.of("⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏", "◐◓◑◒", "◴◷◶◵", "▁▂▃▄▅▆▇█", "-\\|/");
        for (Spinner.Style style : Spinner.Style.values()) {
            String sequence = sequences.get(style.ordinal());
            Spinner spinner = Spinner.styled("Sync", () -> true, "Ready", style);
            for (int step = 0; step <= sequence.length(); step++) {
                for (GlyphSet set : List.of(GlyphSet.MODERN, GlyphSet.EXTENDED)) {
                    assertEquals(sequence.charAt(step % sequence.length()), paint(spinner, set, 12, 1).row(0).charAt(0));
                }
                assertEquals("-\\|/".charAt(step % 4), paint(spinner, GlyphSet.ASCII, 12, 1).row(0).charAt(0));
                spinner.advance();
            }
        }
        Spinner blocks = Spinner.styled("Sync", () -> true, "Ready", Spinner.Style.BLOCKS);
        GlyphSet custom = GlyphSet.MODERN.with(Map.of(GlyphSet.Role.VERTICAL_1, "+"));
        assertTrue(paint(blocks, custom, 12, 1).row(0).startsWith("+"));
    }

    @Test
    void passiveViewsKeepTextualCuesAndWholeClusters() {
        AtomicInteger calls = new AtomicInteger();
        View reading = Controls.value("Size", () -> {
            calls.incrementAndGet();
            return "13";
        }, "MiB");
        Frame frame = paint(reading, GlyphSet.MODERN, 16, 1);
        assertEquals(1, calls.get());
        assertTrue(frame.row(0).startsWith("Size: 13 MiB"));
        assertNotEquals(frame.ink(0, 0), frame.ink(6, 0));
        assertTrue(paint(Controls.text(() -> "a中bc", true), GlyphSet.MODERN, 3, 1).row(0).endsWith("…"));
        for (Controls.Status state : Controls.Status.values()) {
            assertTrue(paint(Controls.status(state, () -> "Job"), GlyphSet.ASCII, 20, 1).row(0).contains(state.name()));
        }
        assertTrue(paint(Controls.separator(Controls.Rule.DASHED, "Job"), GlyphSet.MODERN, 12, 1).row(0).contains("┄ Job ┄"));
        assertTrue(paint(Controls.busy("Wait", () -> false, "Done"), GlyphSet.MODERN, 12, 1).row(0).startsWith("Done"));
    }

    @Test
    void guttersFollowSourceLinesAcrossWrapping() {
        Paragraph paragraph = new Paragraph("alpha beta\nnext").prefix(Paragraph.Prefix.NUMBERS);
        Frame frame = paint(paragraph, GlyphSet.MODERN, 7, 3);
        assertEquals("1 alpha", frame.row(0));
        assertTrue(frame.row(1).startsWith("  beta"));
        assertTrue(frame.row(2).startsWith("2 next"));
        assertTrue(paint(paragraph.prefix(Paragraph.Prefix.OPEN), GlyphSet.MODERN, 12, 2).row(0).startsWith("◦ "));
        assertTrue(paint(paragraph.prefix(Paragraph.Prefix.BULLET), GlyphSet.MODERN, 12, 2).row(0).startsWith("• "));
    }

    @Test
    void sharedViewportAndNestedListenersSeeCommittedTransitions() {
        ErrorDisplay report = new ErrorDisplay("one\ntwo", "one\ntwo");
        report.update(new Rect(0, 0, 10, 1));
        report.position(1);
        report.expanded(true);
        assertEquals(0, report.range().position());
        TextChart gauge = new TextChart(TextChart.Kind.GAUGE, 0);
        List<TextChart.Change> events = new ArrayList<>();
        gauge.observeChart(change -> {
            if (change instanceof TextChart.ValueChanged value && value.current() == 50) {
                gauge.values(100);
            }
        });
        gauge.observeChart(events::add);
        gauge.values(50);
        assertEquals(2, events.size());
        assertEquals(50, assertInstanceOf(TextChart.ValueChanged.class, events.getFirst()).current());
        for (GaugeFormat.Style style : GaugeFormat.Style.values()) {
            GaugeFormat format = new GaugeFormat(GaugeFormat.AFTER_BRACKETS, style);
            gauge.gaugeFormat(format);
            gauge.gaugeFormat(new GaugeFormat(GaugeFormat.AFTER_BRACKETS, style));
            assertInstanceOf(TextChart.FormatChanged.class, events.getLast());
            assertTrue(paint(new LineGauge(() -> 100, format), GlyphSet.MODERN, 16, 1).row(0).endsWith("100%"));
        }
        assertEquals(2 + GaugeFormat.Style.values().length, events.size());
    }

    @Test
    void projectedEndpointsSurviveNarrowCellPlots() {
        Frame frame = paint(new TextChart(TextChart.Kind.LINE, 100, 0), GlyphSet.ASCII, 1, 3);
        assertEquals("*", frame.row(0));
        assertEquals("*", frame.row(2));
        int[] samples = new int[256];
        samples[255] = 100;
        assertEquals("▁█", paint(new TextChart(TextChart.Kind.SPARKLINE, samples), GlyphSet.MODERN, 2, 1).row(0));
        assertEquals(" █", paint(new TextChart(TextChart.Kind.COLUMNS, samples), GlyphSet.MODERN, 2, 1).row(0));
    }

    @Test
    void viewportStorageIsBoundedAndReused() {
        Braille grid = new Braille();
        grid.reset(256, 256);
        grid.point(511, 1023);
        assertEquals(65536, grid.capacity());
        assertEquals("⢀", grid.glyph(255, 255));
        grid.reset(2, 2);
        assertEquals(65536, grid.capacity());
        assertEquals("⠀", grid.glyph(1, 1));
        grid.reset(256, 256);
        assertEquals("⠀", grid.glyph(255, 255));
        int[] samples = new int[256];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = i % 2 == 0 ? 0 : 100;
        }
        TextChart chart = new TextChart(TextChart.Kind.LINE, samples).braille(true);
        Frame frame = paint(chart, GlyphSet.MODERN, 1, 8);
        for (int row = 0; row < 8; row++) {
            assertEquals("⣿", frame.row(row));
        }
    }

    @Test
    void linkedBarsReportOneActualRangeAndRetireWithTheirModel() {
        Paragraph paragraph = new Paragraph("a\nb\nc\nd");
        ScrollBar.ObservableModel model = paragraph.observableModel();
        ScrollBar first = new ScrollBar(ScrollBar.Axis.VERTICAL, model);
        ScrollBar second = new ScrollBar(ScrollBar.Axis.VERTICAL, model);
        List<ScrollBar.RangeChange> changes = new ArrayList<>();
        model.observeRange(changes::add);
        paragraph.update(new Rect(0, 0, 8, 2));
        model.position(2);
        assertEquals(first.range(), second.range());
        assertEquals(2, second.range().position());
        assertEquals(2, changes.size());
        paragraph.update(new Rect(0, 0, 8, 4));
        assertEquals(0, changes.getLast().after().position());
        assertEquals(Observation.Cause.LAYOUT, changes.getLast().cause());
        paragraph.close();
        model.position(0);
        paragraph.update(new Rect(0, 0, 8, 1));
        assertEquals(3, changes.size());
    }

    @Test
    void formatPaddingStaysInsideThePercentageField() {
        GaugeFormat format = new GaugeFormat("Load %1$2d%% %2$s", GaugeFormat.Style.LINE);
        assertTrue(paint(new LineGauge(() -> 9, format), GlyphSet.MODERN, 20, 1).row(0).startsWith("Load   9% "));
        assertTrue(paint(new LineGauge(() -> 9, format), GlyphSet.LEGACY, 20, 1).row(0).startsWith("Load  9% "));
        GaugeFormat escaped = new GaugeFormat("%%d %s %d", GaugeFormat.Style.HASH);
        assertTrue(paint(new LineGauge(() -> 9, escaped), GlyphSet.MODERN, 20, 1).row(0).startsWith("%d "));
    }

    @Test
    void attachedObserversRetainIdentityAndIgnorePainting() {
        TextChart chart = new TextChart(TextChart.Kind.DUAL, 1, 2, 3);
        List<TextChart.Change> changes = new ArrayList<>();
        chart.observeChart(changes::add);
        Rect box = new Rect(0, 0, 10, 3);
        Screen.Profile profile = new Screen.Profile(10, 3, false, Palette.RGB);
        try (Root root = new Root(Node.rows("panel", Node.leaf("chart", chart).size(2, 2, 0),
                Node.leaf("field", Controls.input("A"))), "field", 1, 1, Theme.modernLight())) {
            root.glyphs(GlyphSet.MODERN);
            chart.second(99, 50);
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, box);
            root.paint(new Frame(profile), box);
            assertEquals(1, changes.size());
            TextChart.DataChanged change = assertInstanceOf(TextChart.DataChanged.class, changes.getFirst());
            assertEquals("chart", change.target().id());
            assertEquals(2, change.series());
            assertEquals(2, change.count());
            assertTrue(frame.row(1).startsWith("B █▅"));
        }
        chart.second(100);
        assertEquals(1, changes.size());
    }

    @Test
    void invalidInputsDoNotTriggerObservers() {
        TextChart chart = new TextChart(TextChart.Kind.LINE, 10);
        List<TextChart.Change> events = new ArrayList<>();
        chart.observeChart(events::add);
        assertThrows(IllegalArgumentException.class, () -> chart.values(101));
        assertThrows(IllegalArgumentException.class, () -> chart.axes("bad\n", "ok"));
        assertTrue(events.isEmpty());
        assertThrows(NullPointerException.class, () -> chart.observeChart(null));
        assertThrows(NullPointerException.class, () -> Controls.separator(null, ""));
        assertThrows(NullPointerException.class, () -> Controls.text(null, true));
        assertThrows(NullPointerException.class, () -> Spinner.styled("Job", () -> true, "Ready", null));
        assertThrows(NullPointerException.class, () -> new Paragraph("text").prefix(null));
    }

    @Test
    void allChartModesRenderAcrossLegacyModernAndRestrictedProfiles() {
        for (GlyphSet profile : List.of(GlyphSet.LEGACY, GlyphSet.MODERN, GlyphSet.BASIC, GlyphSet.ASCII)) {
            for (TextChart.Kind kind : TextChart.Kind.values()) {
                TextChart chart = new TextChart(kind, kind == TextChart.Kind.GAUGE ? new int[]{50} : new int[]{0, 50, 100});
                if (kind == TextChart.Kind.DUAL || kind == TextChart.Kind.MIRROR) {
                    chart.second(100, 50, 0);
                }
                List<TextChart.Change> events = new ArrayList<>();
                chart.observeChart(events::add);
                Frame frame = paint(chart, profile, 18, 5);
                boolean marked = false;
                for (int row = 0; row < 5; row++) {
                    marked |= !frame.row(row).isBlank();
                    if (profile == GlyphSet.ASCII) {
                        assertTrue(frame.row(row).chars().allMatch(ch -> ch >= 32 && ch <= 126));
                    }
                }
                assertTrue(marked, kind.name());
                assertTrue(events.isEmpty());
            }
        }
    }

    @Test
    void partialRasterPaintLeavesObscuredCellsUntouched() {
        TextChart chart = new TextChart(TextChart.Kind.LINE, 50, 50).braille(true);
        Rect box = new Rect(0, 0, 12, 4);
        Screen.Profile profile = new Screen.Profile(12, 4, false, Palette.RGB);
        Frame frame = new Frame(profile);
        frame.glyphs(GlyphSet.MODERN);
        Theme theme = Theme.modernDark();
        Theme.Style style = theme.resolve(new Theme.Node("surface", "", "", Set.of()), null);
        View.Canvas canvas = new View.Canvas(frame, box.top(3), theme, style, false, null, 0);
        List<Visibility> mask = Visibility.compose(box, List.of(box, new Rect(4, 0, 4, 3)));
        frame.clipped(mask.getFirst(), () -> chart.paint(canvas));
        canvas.expire();
        assertEquals("⠤⠤⠤⠤    ⠤⠤⠤⠤", frame.row(1));
    }
}
