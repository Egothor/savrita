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

import java.util.Arrays;
import java.util.Objects;

/**
 * Plots one or two series of percentages in terminal cells.
 * Each series is copied on assignment. Replace samples on the owner thread
 * to request a redraw without replacing the view.
 */
public class TextChart implements View {
    /**
     * Supported text presentations.
     * Choose a presentation that matches the number and meaning of the sample series.
     */
    public enum Kind {
        /**
         * Horizontal bars with numeric values.
         * Each sample occupies a separate row.
         */
        BARS,
        /**
         * Displays one sample series as a single-row trend.
         * The available width limits the displayed samples.
         */
        SPARKLINE,
        /**
         * Aligns two trend rows by sample index.
         * Supply the second series through {@link TextChart#second(int...)}.
         */
        DUAL,
        /**
         * Discrete points on a cell grid.
         * The vertical position represents the sample percentage.
         */
        SCATTER,
        /**
         * Connected points on a cell grid.
         * Adjacent samples share a connecting segment.
         */
        LINE,
        /**
         * Single percentage gauge.
         * Supply exactly one sample from 0 through 100.
         */
        GAUGE,
        /**
         * Vertical columns rising from the bottom edge.
         * The column height represents the sample percentage.
         */
        COLUMNS,
        /**
         * Two opposing series around a shared horizontal baseline.
         * Use two percentage series to compare corresponding samples.
         */
        MIRROR
    }

    /**
     * Groups changes to stored samples and chart configuration. Supplier-backed readings remain under the
     * control of their model.
     */
    public sealed interface Change permits DataChanged, ValueChanged, RenderModeChanged, AxesChanged, FormatChanged {}
    /**
     * Series metadata with half-open changed interval.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param generation series revision
     * @param series one-based series index
     * @param previousCount prior sample count
     * @param count current sample count
     * @param from first changed index
     * @param to exclusive end of change
     */
    public record DataChanged(Observation.Target target, Observation.Cause cause, long generation,
                              int series, int previousCount, int count, int from, int to) implements Change {}
    /**
     * Stored percentage transition.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param previous prior state
     * @param current resulting state
     */
    public record ValueChanged(Observation.Target target, Observation.Cause cause, int previous, int current)
            implements Change {}
    /**
     * Explicit raster preference.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param braille requested raster preference
     */
    public record RenderModeChanged(Observation.Target target, Observation.Cause cause, boolean braille)
            implements Change {}
    /**
     * Endpoint labels changed.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param start first label
     * @param end last label
     */
    public record AxesChanged(Observation.Target target, Observation.Cause cause, String start, String end)
            implements Change {}
    /**
     * Gauge format transition.
     *
     * @param target attached identity or null before attachment
     * @param cause origin of the transition
     * @param previous prior state
     * @param current resulting state
     */
    public record FormatChanged(Observation.Target target, Observation.Cause cause, GaugeFormat previous,
                                GaugeFormat current) implements Change {}

    final DisplayEvents<Change> events = new DisplayEvents<>();
    private long generation;
    private boolean braille;
    private Braille raster;
    private int rasterWidth;
    private int rasterHeight;
    private int[] projectedX;
    private int[] projectedY;
    private int projectedWidth;
    private int projectedHeight;
    private final Kind kind;

    /**
     * Observes actual changes without replay until removal or retirement.
     * Updates describe only changed samples or presentation settings. Invalid input is rejected before
     * mutation. Close the registration on the owner thread. Detachment retires it.
     *
     * @param listener owner-thread observer
     * @return removable subscription
     */
    public Observation.Subscription observeChart(java.util.function.Consumer<Change> listener) {
        return events.subscribe(listener);
    }

    /**
     * Selects a two-by-four dot grid for line or scatter on detailed profiles.
     * Both kinds accept one series. Coincident points share a dot without recording
     * multiplicity. A cell uses one foreground for all its dots. Restricted profiles
     * use the ordinary cell plot.
     *
     * @param enabled true to prefer Braille
     * @return this chart
     * @throws IllegalStateException for other chart kinds
     */
    public TextChart braille(boolean enabled) {
        requirePlot();
        if (braille != enabled) {
            events.mutation();
            braille = enabled;
            invalidate.run();
            events.emit(new RenderModeChanged(events.target(), events.cause(), enabled));
        }
        return this;
    }

    @Override public void close() {
        events.retire();
        invalidate = () -> {};
        raster = null;
        rasterWidth = 0;
    }

    private void requirePlot() {
        if (kind != Kind.LINE && kind != Kind.SCATTER) {
            throw new IllegalStateException("Expected line or scatter");
        }
    }
    private GaugeFormat gaugeFormat = new GaugeFormat(GaugeFormat.BEFORE, GaugeFormat.Style.BLOCKS);
    private int[] first;
    private String startLabel;
    private String endLabel;
    private int[] second;
    private Runnable invalidate = () -> {};

    /**
     * Creates a chart with normalized percentages.
     *
     * @param kind requested presentation
     * @param samples one to 256 percentages from 0 through 100, exactly one for a gauge
     * @throws IllegalArgumentException for an invalid sample count or percentage
     * @throws NullPointerException for a null presentation or sample array
     */
    public TextChart(Kind kind, int... samples) {
        this.kind = Objects.requireNonNull(kind);
        values(samples);
    }

    /**
     * Changes the layout and glyphs of a stored gauge and requests a redraw.
     *
     * @param format gauge presentation
     * @throws IllegalStateException for another chart kind
     * @throws NullPointerException for a null format
     */
    public void gaugeFormat(GaugeFormat format) {
        if (kind != Kind.GAUGE) {
            throw new IllegalStateException("Expected a gauge");
        }
        Objects.requireNonNull(format);
        if (!gaugeFormat.sameAs(format)) {
            events.mutation();
            GaugeFormat previous = gaugeFormat;
            gaugeFormat = format;
            invalidate.run();
            events.emit(new FormatChanged(events.target(), events.cause(), previous, format));
        }
    }

    /**
     * Replaces the first series. A second series is independent.
     *
     * @param samples one to 256 percentages, exactly one for a gauge
     * @throws IllegalArgumentException for an invalid sample count or percentage
     * @throws NullPointerException for a null sample array
     */
    public void values(int... samples) {
        if (kind == Kind.GAUGE && samples.length != 1) {
            throw new IllegalArgumentException("Expected one gauge value");
        }
        replace(samples, false);
    }

    /**
     * Replaces the second series in a dual or mirrored chart.
     *
     * @param samples one to 256 percentages
     * @throws IllegalArgumentException for an invalid sample count or percentage
     * @throws NullPointerException for a null sample array
     * @throws IllegalStateException for a chart other than dual or mirror
     */
    public void second(int... samples) {
        if (kind != Kind.DUAL && kind != Kind.MIRROR) {
            throw new IllegalStateException("Expected dual or mirrored chart");
        }
        replace(samples, true);
    }

    private void replace(int[] samples, boolean secondary) {
        int[] previous = secondary ? second : first;
        if (previous != null && Arrays.equals(previous, samples)) {
            return;
        }
        int[] next = checked(samples);
        events.mutation();
        if (secondary) {
            second = next;
        } else {
            first = next;
        }
        rasterWidth = 0;
        projectedWidth = 0;
        generation++;
        invalidate.run();
        if (kind == Kind.GAUGE && previous != null) {
            events.emit(new ValueChanged(events.target(), events.cause(), previous[0], next[0]));
        } else if (kind != Kind.GAUGE) {
            int count = previous == null ? 0 : previous.length;
            int from = previous == null ? 0 : Arrays.mismatch(previous, next);
            int to = Math.max(count, next.length);
            while (count == next.length && to > from && previous[to - 1] == next[to - 1]) {
                to--;
            }
            events.emit(new DataChanged(events.target(), events.cause(), generation, secondary ? 2 : 1,
                    count, next.length, from, to));
        }
    }

    /**
     * Enables a percentage scale and horizontal endpoint labels on the UI owner thread.
     * Narrow or short allocations retain the original compact plot.
     *
     * @param start printable ASCII label for the first sample, 1 to 24 characters
     * @param end printable ASCII label for the last sample when there are multiple samples, 1 to 24 characters
     * @return this chart
     * @throws IllegalStateException for presentations other than line and scatter
     * @throws IllegalArgumentException for blank, oversized or non-printable labels
     * @throws NullPointerException for a null label
     */
    public TextChart axes(String start, String end) {
        requirePlot();
        checkLabel(start);
        checkLabel(end);
        if (!start.equals(startLabel) || !end.equals(endLabel)) {
            events.mutation();
            startLabel = start;
            endLabel = end;
            invalidate.run();
            events.emit(new AxesChanged(events.target(), events.cause(), start, end));
        }
        return this;
    }

    private static void checkLabel(String label) {
        if (label.length() > 24 || label.isBlank() || !label.chars().allMatch(ch -> ch >= 32 && ch <= 126)) {
            throw new IllegalArgumentException("Expected 1–24 printable ASCII characters");
        }
    }

    private static int[] checked(int[] samples) {
        if (samples.length < 1 || samples.length > 256 || Arrays.stream(samples).anyMatch(n -> n < 0 || n > 100)) {
            throw new IllegalArgumentException("Expected 1–256 percentages");
        }
        return samples.clone();
    }

    /**
     * Registers the redraw callback for changes to the sample series or axis labels.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override public void attached(Runnable invalidate) {
        this.invalidate = Objects.requireNonNull(invalidate);
    }

    /**
     * Excludes this display from keyboard traversal.
     *
     * @return false because this display accepts no input
     */
    @Override public boolean focusable() {
        return false;
    }

    /**
     * Plots the current series in the allocated cells using the selected presentation.
     *
     * @param canvas drawing target valid for this paint call only
     */
    @Override public void paint(Canvas canvas) {
        switch (kind) {
            case GAUGE -> {
                if (canvas.visible(0, 0, canvas.box().width())) {
                    gaugeFormat.paint(canvas, first[0], 4096, false);
                }
            }
            case BARS -> {
                int width = Math.min(4096, Math.max(0, canvas.box().width() - 5));
                for (int row = 0; row < Math.min(first.length, canvas.box().height()); row++) {
                    if (!canvas.visible(row, 0, canvas.box().width())) {
                        continue;
                    }
                    int value = first[row];
                    canvas.text(row, String.format(java.util.Locale.ROOT, "%3d%% ", value));
                    if (!canvas.legacy()) {
                        GaugeFormat.track(canvas, row, 5, width, value, GaugeFormat.Style.BLOCKS);
                        continue;
                    }
                    int filled = width * value / 100;
                    canvas.display(row, 5, filled, "bar").text(0, "#".repeat(filled));
                    canvas.text(row, 5 + filled, ".".repeat(width - filled));
                }
            }
            case SPARKLINE, DUAL -> {
                trend(canvas, first, 0);
                if (second != null) {
                    trend(canvas, second, 1);
                }
            }
            case LINE, SCATTER -> plot(canvas);
            case COLUMNS, MIRROR -> columns(canvas);
        }
    }

    private void columns(Canvas canvas) {
        int height = canvas.legacy() ? canvas.box().height() : canvas.plotHeight();
        int count = Math.max(first.length, second == null ? 0 : second.length);
        int width = Math.min(canvas.box().width(), count);
        boolean mirror = kind == Kind.MIRROR;
        int capacity = mirror ? height == 2 ? 1 : (height - 1) / 2 : height;
        int baseline = mirror ? height / 2 : height;
        if (mirror && height != 2 && canvas.visible(baseline, 0, width)) {
            canvas.repeat(baseline, 0, width, canvas.rule());
        }
        for (int x = 0; x < width; x++) {
            int index = canvas.legacy() ? x : Quantize.project(x, width, count - 1);
            if (index < first.length) {
                column(canvas, x, baseline - 1, capacity, first[index], true);
            }
            if (second != null && index < second.length) {
                column(canvas, x, height == 2 ? 1 : baseline + 1, capacity, second[index], false);
            }
        }
    }

    private static void column(Canvas canvas, int x, int start, int capacity, int percent, boolean up) {
        if (!canvas.legacy()) {
            int resolution = canvas.detailed() ? (up ? 8 : 2) : 1;
            int units = Quantize.scale(percent, capacity * resolution);
            for (int i = 0; i * resolution < units; i++) {
                int row = up ? start - i : start + i;
                if (canvas.visible(row, x, 1)) {
                    int level = Math.min(resolution, units - i * resolution);
                    String symbol = up ? canvas.glyph(Quantize.VERTICAL.get(level * 8 / resolution - 1))
                            : level == 1 ? canvas.glyph(org.egothor.savrita.render.GlyphSet.Role.UPPER_HALF)
                            : canvas.color() && canvas.detailed() ? "█" : "+";
                    canvas.display(row, x, 1, up ? "bar" : "secondaryBar").text(0, symbol);
                }
            }
            return;
        }
        int filled = (capacity * percent + 99) / 100;
        String glyph = canvas.ascii() ? up ? "#" : "+" : "█";
        for (int i = 0; i < filled; i++) {
            int row = up ? start - i : start + i;
            if (canvas.visible(row, x, 1)) {
                canvas.display(row, x, 1, up ? "bar" : "secondaryBar").text(0, glyph);
            }
        }
    }

    private void trend(Canvas canvas, int[] samples, int row) {
        if (!canvas.legacy()) {
            boolean legend = kind == Kind.DUAL && canvas.box().width() >= 3;
            if (legend) {
                canvas.text(row, row == 0 ? "A " : "B ");
            }
            int offset = legend ? 2 : 0;
            int extent = Math.max(first.length, second == null ? 0 : second.length);
            int count = Math.min(extent, canvas.box().width() - offset);
            if (canvas.visible(row, offset, count)) {
                StringBuilder line = new StringBuilder();
                for (int i = 0; i < count; i++) {
                    int index = Quantize.project(i, count, extent - 1);
                    if (index >= samples.length) {
                        break;
                    }
                    int level = Quantize.scale(samples[index], 7);
                    line.append(canvas.detailed() ? canvas.glyph(Quantize.VERTICAL.get(level))
                            : "._-~^*#@".charAt(level));
                }
                canvas.display(row, offset, count, row == 0 ? "bar" : "secondaryBar").text(0, line.toString());
            }
            return;
        }
        String levels = canvas.ascii() ? "._-~^*#@" : "▁▂▃▄▅▆▇█";
        for (int i = 0; i < Math.min(samples.length, canvas.box().width()); i++) {
            if (canvas.visible(row, i, 1)) {
                canvas.text(row, i, String.valueOf(levels.charAt(samples[i] * 7 / 100)));
            }
        }
    }

    private void plot(Canvas canvas) {
        int height = canvas.legacy() ? canvas.box().height() : canvas.plotHeight();
        int width = canvas.legacy() ? canvas.box().width() : canvas.plotWidth();
        int left = 0;
        if (startLabel != null && height >= 5 && width >= 5 + minimumPlotWidth(canvas.legacy())) {
            left = 5;
            height -= 2;
            width -= left;
            drawAxes(canvas, height, width);
        }
        if (width <= 0 || height <= 0) {
            return;
        }
        if (braille && canvas.detailed()) {
            dots(canvas, left, width, height);
            return;
        }
        int count = canvas.legacy() ? Math.min(first.length, width) : first.length;
        if (!canvas.legacy()) {
            project(width, height);
        }
        int previous = 0;
        int previousX = 0;
        for (int index = 0; index < count; index++) {
            int x = !canvas.legacy() ? left + projectedX[index]
                    : left + (left == 0 || count == 1 ? index : (int) ((long) index * (width - 1) / (count - 1)));
            int y = !canvas.legacy() ? projectedY[index]
                    : (int) ((long) (height - 1) * (100 - first[index]) / 100);
            if (kind == Kind.LINE && index > 0) {
                for (int column = previousX + 1; column < x; column++) {
                    if (canvas.visible(previous, column, 1)) {
                        canvas.text(previous, column, canvas.rule());
                    }
                }
                if (x != previousX && y != previous && canvas.visible(previous, x, 1)) {
                    canvas.text(previous, x, "+");
                }
                for (int row = Math.min(previous, y) + 1; row < Math.max(previous, y); row++) {
                    if (canvas.visible(row, x, 1)) {
                        canvas.text(row, x, canvas.ascii() ? "|" : "│");
                    }
                }
            }
            if (canvas.visible(y, x, 1)) {
                if (canvas.legacy()) {
                    canvas.text(y, x, "*");
                } else {
                    canvas.display(y, x, 1, "bar").text(0, "*");
                }
            }
            previous = y;
            previousX = x;
        }
    }

    private int minimumPlotWidth(boolean legacy) {
        int labels = first.length == 1 ? startLabel.length() : startLabel.length() + endLabel.length() + 1;
        return legacy ? Math.max(first.length, labels) : labels;
    }

    private void project(int width, int height) {
        if (projectedWidth == width && projectedHeight == height) {
            return;
        }
        if (projectedX == null || projectedX.length < first.length) {
            projectedX = new int[first.length];
            projectedY = new int[first.length];
        }
        for (int index = 0; index < first.length; index++) {
            projectedX[index] = Quantize.project(index, first.length, width - 1);
            projectedY[index] = Quantize.scale(100 - first[index], height - 1);
        }
        projectedWidth = width;
        projectedHeight = height;
    }

    private void dots(Canvas canvas, int left, int width, int height) {
        if (rasterWidth != width || rasterHeight != height) {
            if (raster == null) {
                raster = new Braille();
            }
            raster.reset(width, height);
            rasterWidth = width;
            rasterHeight = height;
            project(width * 2, height * 4);
            if (kind == Kind.LINE) {
                connectColumns();
            } else {
                for (int index = 0; index < first.length; index++) {
                    raster.point(projectedX[index], projectedY[index]);
                }
            }
        }
        for (int row = 0; row < height; row++) {
            if (canvas.visible(row, left, width)) {
                Canvas strip = canvas.display(row, left, width, "bar");
                for (int column = 0; column < width; column++) {
                    String glyph = raster.glyph(column, row);
                    if (glyph.charAt(0) != 0x2800 && strip.visible(0, column, 1)) {
                        strip.text(0, column, glyph);
                    }
                }
            }
        }
    }

    // Consecutive samples sharing an x coordinate cover one continuous
    // vertical interval. Preserve its extrema and the entry and exit points.
    private void connectColumns() {
        int start = 0;
        while (start < first.length) {
            int x = projectedX[start];
            int low = projectedY[start];
            int high = low;
            if (start > 0) {
                raster.segment(projectedX[start - 1], projectedY[start - 1], x, low);
            }
            int next = start + 1;
            while (next < first.length && projectedX[next] == x) {
                low = Math.min(low, projectedY[next]);
                high = Math.max(high, projectedY[next]);
                next++;
            }
            raster.segment(x, low, x, high);
            start = next;
        }
    }

    private void drawAxes(Canvas canvas, int height, int width) {
        for (int row = 0; row < height; row++) {
            if (canvas.visible(row, 0, 5)) {
                canvas.text(row, 4, canvas.ascii() ? "|" : "│");
            }
        }
        canvas.text(0, "100%");
        canvas.text(height - 1, "  0%");
        canvas.text(height, 4, "+");
        canvas.repeat(height, 5, width, canvas.rule());
        canvas.text(height + 1, 5, startLabel);
        if (first.length > 1) {
            canvas.text(height + 1, 5 + width - endLabel.length(), endLabel);
        }
    }
}
