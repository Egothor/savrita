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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextChart;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TextChartTest {
    @Test void valuesAndSecondStayBoundedAcrossProfiles() {
        TextChart chart = new TextChart(TextChart.Kind.DUAL, 0, 100);
        chart.values(0, 100);
        chart.second(100, 0);
        assertThrows(IllegalArgumentException.class, () -> chart.values(-1));
        assertThrows(IllegalArgumentException.class, () -> chart.second(101));
        Node tree = Node.rows("tree", Node.leaf("chart", chart).size(2, 2, 0),
                Node.leaf("field", Controls.input("A")));
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            Rect box = new Rect(0, 0, 8, 3);
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(8, 3, false));
            root.paint(frame, box);
            assertTrue(frame.row(0).startsWith("▁█"));
            assertTrue(frame.row(1).startsWith("█▁"));
            Frame ascii = new Frame(new Screen.Profile(8, 3, true));
            root.paint(ascii, box);
            assertTrue(ascii.row(0).startsWith(".@"));
        }
    }

    @Test
    void mirroredSeriesShareABaselineAndColumnsGrowFromTheBottom() {
        TextChart mirror = new TextChart(TextChart.Kind.MIRROR, 100, 0, 50);
        mirror.second(0, 100);
        TextChart columns = new TextChart(TextChart.Kind.COLUMNS, 100, 0, 50);
        assertThrows(IllegalStateException.class, () -> columns.second(1));
        Node tree = Node.rows("tree", Node.leaf("mirror", mirror).size(5, 5, 0),
                Node.leaf("columns", columns).size(2, 2, 0), Node.leaf("field", Controls.input("A")));
        Rect box = new Rect(0, 0, 8, 8);
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(8, 8, true));
            root.paint(frame, box);
            assertEquals("#  ", frame.row(0).substring(0, 3));
            assertEquals("# #", frame.row(1).substring(0, 3));
            assertTrue(frame.row(2).startsWith("---"));
            assertTrue(frame.row(4).startsWith(" +"));
            assertEquals("#  ", frame.row(5).substring(0, 3));
            assertEquals("# #", frame.row(6).substring(0, 3));
            Frame unicode = new Frame(new Screen.Profile(8, 8, false));
            root.paint(unicode, box);
            assertTrue(unicode.row(2).startsWith("───"));
            assertTrue(unicode.row(4).startsWith(" █"));
        }
    }

    @Test
    void equalSeriesKeepTheSameScaleAfterResize() {
        TextChart chart = new TextChart(TextChart.Kind.MIRROR, 100);
        chart.second(100);
        Node tree = Node.rows("tree", Node.leaf("chart", chart), Node.leaf("field", Controls.input("A")).size(1, 1, 0));
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            for (int height : new int[]{2, 4, 8}) {
                Rect box = new Rect(0, 0, 12, height + 1);
                root.update(box, Palette.MONO);
                Frame frame = new Frame(new Screen.Profile(12, height + 1, true));
                root.paint(frame, box);
                int above = 0;
                int below = 0;
                for (int row = 0; row < height; row++) {
                    if (frame.row(row).startsWith("#")) {
                        above++;
                    }
                    if (frame.row(row).startsWith("+")) {
                        below++;
                    }
                }
                assertEquals(above, below);
                assertTrue(above > 0);
            }
        }
    }

    @Test
    void axesFitAtThresholdAndYieldToDataInCompactPlots() {
        TextChart chart = new TextChart(TextChart.Kind.SCATTER, 0, 100);
        assertSame(chart, chart.axes("AM", "PM"));
        assertThrows(IllegalArgumentException.class, () -> chart.axes("x", "bad\n"));
        assertThrows(IllegalArgumentException.class, () -> chart.axes("a".repeat(25), "b"));
        assertThrows(NullPointerException.class, () -> chart.axes(null, "b"));
        assertThrows(IllegalStateException.class, () -> new TextChart(TextChart.Kind.BARS, 1).axes("a", "b"));
        Node tree = Node.rows("tree", Node.leaf("chart", chart),
                Node.leaf("field", Controls.input("A")).size(1, 1, 0));
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            for (int width : new int[]{10, 9}) {
                Rect box = new Rect(0, 0, width, 6);
                root.update(box, Palette.MONO);
                Frame frame = new Frame(new Screen.Profile(width, 6, false));
                root.paint(frame, box);
                if (width == 10) {
                    assertEquals("100%│    *", frame.row(0));
                    assertEquals("  0%│*    ", frame.row(2));
                    assertEquals("    +─────", frame.row(3));
                    assertEquals("     AM PM", frame.row(4));
                } else {
                    assertTrue(frame.row(0).startsWith(" *"));
                    assertTrue(frame.row(4).startsWith("*"));
                }
            }
        }
    }

    @Test
    void lineConnectsSpacedSamplesAndSingleSampleHasOneLabel() {
        TextChart chart = new TextChart(TextChart.Kind.LINE, 100, 100, 0).axes("A", "B");
        Node tree = Node.rows("tree", Node.leaf("chart", chart),
                Node.leaf("field", Controls.input("A")).size(1, 1, 0));
        Rect box = new Rect(0, 0, 10, 6);
        try (Root root = new Root(tree, "field", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(10, 6, true));
            root.paint(frame, box);
            assertEquals("100%|*-*-+", frame.row(0));
            assertEquals("    |    |", frame.row(1));
            assertEquals("  0%|    *", frame.row(2));
            chart.values(50);
            chart.axes("A", "Long end");
            root.paint(frame, box);
            assertEquals("     A    ", frame.row(4));
        }
    }
}
