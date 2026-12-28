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

    private final Kind kind;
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
        gaugeFormat = Objects.requireNonNull(format);
        invalidate.run();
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
        first = checked(samples);
        invalidate.run();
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
        second = checked(samples);
        invalidate.run();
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
        if (kind != Kind.LINE && kind != Kind.SCATTER) {
            throw new IllegalStateException("Expected line or scatter");
        }
        checkLabel(start);
        checkLabel(end);
        startLabel = start;
        endLabel = end;
        invalidate.run();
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
                    int filled = width * value / 100;
                    canvas.strip(row, 5, filled, "bar", "").text(0, "#".repeat(filled));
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
        int height = canvas.box().height();
        int width = Math.min(canvas.box().width(), Math.max(first.length, second == null ? 0 : second.length));
        boolean mirror = kind == Kind.MIRROR;
        int capacity = mirror ? height == 2 ? 1 : (height - 1) / 2 : height;
        int baseline = mirror ? height / 2 : height;
        if (mirror && height != 2 && canvas.visible(baseline, 0, width)) {
            canvas.text(baseline, canvas.rule().repeat(width));
        }
        for (int x = 0; x < width; x++) {
            if (x < first.length) {
                column(canvas, x, baseline - 1, capacity, first[x], true);
            }
            if (second != null && x < second.length) {
                column(canvas, x, height == 2 ? 1 : baseline + 1, capacity, second[x], false);
            }
        }
    }

    private static void column(Canvas canvas, int x, int start, int capacity, int percent, boolean up) {
        int filled = (capacity * percent + 99) / 100;
        String glyph = canvas.ascii() ? up ? "#" : "+" : "█";
        for (int i = 0; i < filled; i++) {
            int row = up ? start - i : start + i;
            if (canvas.visible(row, x, 1)) {
                canvas.strip(row, x, 1, up ? "bar" : "secondaryBar", "").text(0, glyph);
            }
        }
    }

    private static void trend(Canvas canvas, int[] samples, int row) {
        String levels = canvas.ascii() ? "._-~^*#@" : "▁▂▃▄▅▆▇█";
        for (int i = 0; i < Math.min(samples.length, canvas.box().width()); i++) {
            if (canvas.visible(row, i, 1)) {
                canvas.text(row, i, String.valueOf(levels.charAt(samples[i] * 7 / 100)));
            }
        }
    }

    private void plot(Canvas canvas) {
        int height = canvas.box().height();
        int width = canvas.box().width();
        int left = 0;
        if (startLabel != null && height >= 5 && width >= 5 + minimumPlotWidth()) {
            left = 5;
            height -= 2;
            width -= left;
            drawAxes(canvas, height, width);
        }
        int count = Math.min(first.length, width);
        int previous = 0;
        int previousX = 0;
        for (int index = 0; index < count; index++) {
            int x = left + (left == 0 || count == 1 ? index : (int) ((long) index * (width - 1) / (count - 1)));
            int y = (int) ((long) (height - 1) * (100 - first[index]) / 100);
            if (kind == Kind.LINE && index > 0) {
                for (int column = previousX + 1; column < x; column++) {
                    if (canvas.visible(previous, column, 1)) {
                        canvas.text(previous, column, canvas.rule());
                    }
                }
                if (y != previous && canvas.visible(previous, x, 1)) {
                    canvas.text(previous, x, "+");
                }
                for (int row = Math.min(previous, y) + 1; row < Math.max(previous, y); row++) {
                    if (canvas.visible(row, x, 1)) {
                        canvas.text(row, x, canvas.ascii() ? "|" : "│");
                    }
                }
            }
            if (canvas.visible(y, x, 1)) {
                canvas.text(y, x, "*");
            }
            previous = y;
            previousX = x;
        }
    }

    private int minimumPlotWidth() {
        int labels = first.length == 1 ? startLabel.length() : startLabel.length() + endLabel.length() + 1;
        return Math.max(first.length, labels);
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
        for (int column = 0; column < width; column += 4096) {
            int length = Math.min(4096, width - column);
            if (canvas.visible(height, 5 + column, length)) {
                canvas.text(height, 5 + column, canvas.rule().repeat(length));
            }
        }
        canvas.text(height + 1, 5, startLabel);
        if (first.length > 1) {
            canvas.text(height + 1, 5 + width - endLabel.length(), endLabel);
        }
    }
}
