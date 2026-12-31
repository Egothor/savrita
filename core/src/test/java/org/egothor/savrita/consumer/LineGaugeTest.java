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

import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.GaugeFormat;
import org.egothor.savrita.ui.LineGauge;
import org.egothor.savrita.ui.TextChart;
import org.egothor.savrita.ui.View;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LineGaugeTest {
    @Test
    void progressClampsAndDistinguishesTheTrackInBothProfiles() {
        AtomicInteger value = new AtomicInteger(50);
        LineGauge gauge = new LineGauge(value::get);
        Node screen = Node.rows("screen", Node.leaf("gauge", gauge).size(1, 1, 0),
                Node.leaf("field", Controls.input("A")));
        Rect box = new Rect(0, 0, 12, 2);
        try (Root root = new Root(screen, "field", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(12, 2, false));
            root.paint(frame, box);
            assertEquals("50% ━━━━────", frame.row(0));
            Frame ascii = new Frame(new Screen.Profile(12, 2, true));
            root.paint(ascii, box);
            assertEquals("50% ====----", ascii.row(0));
            value.set(-1);
            root.paint(ascii, box);
            assertEquals("0% ---------", ascii.row(0));
            value.set(101);
            root.paint(ascii, box);
            assertEquals("100% =======", ascii.row(0));
            assertFalse(gauge.focusable());
            assertThrows(NullPointerException.class, () -> new LineGauge(null));
        }
    }

    @Test
    void formatsBothOrdersAndReservesSpaceForLabels() {
        assertEquals(" 50% [██░░]", row(new LineGauge(() -> 50,
                new GaugeFormat(GaugeFormat.BEFORE_BRACKETS, GaugeFormat.Style.BLOCKS)), 11, false));
        assertEquals("[##..]  50%", row(new LineGauge(() -> 50,
                new GaugeFormat(GaugeFormat.AFTER_BRACKETS, GaugeFormat.Style.BLOCKS)), 11, true));
        assertEquals("Load: 50 ▓▓░░", row(new LineGauge(() -> 50,
                new GaugeFormat("Load: %d %s", GaugeFormat.Style.SHADED)), 13, false));
        assertEquals("##.. 50%", row(new LineGauge(() -> 50,
                new GaugeFormat("%s %d%%", GaugeFormat.Style.HASH)), 8, false));
        assertEquals("?50 ##..", row(new LineGauge(() -> 50,
                new GaugeFormat("負%d %s", GaugeFormat.Style.BLOCKS)), 8, true));
        assertEquals(" 50%", row(new LineGauge(() -> 50,
                new GaugeFormat(GaugeFormat.BEFORE, GaugeFormat.Style.LINE)), 4, false));
    }

    @Test
    void rendersFixedAndStoredBarsInBothProfiles() {
        View progress = Controls.progress(() -> 65);
        assertEquals("65% [██████▌░░░]", row(progress, 16, false));
        assertEquals("65% [######....]", row(progress, 16, true));
        assertEquals("65% [###", row(progress, 8, true));
        assertEquals(" 50% ██░░", row(new TextChart(TextChart.Kind.GAUGE, 50), 9, false));
        assertEquals("─◆──  50%", row(marker(50), 9, false));
        assertEquals("-#--  50%", row(marker(50), 9, true));
        assertEquals("----   0%", row(marker(0), 9, true));
        assertEquals("---# 100%", row(marker(100), 9, true));
    }

    @Test
    void parsesAdjacentTokensAndChecksTheFirstCharacterAfterEachToken() {
        GaugeFormat format = new GaugeFormat("%%%1$3d%%[%2$s]%%", GaugeFormat.Style.HASH);
        assertEquals("% 65%[######....]%", row(Controls.progress(() -> 65, format), 18, true));
        assertThrows(IllegalArgumentException.class, () -> new GaugeFormat("%s%d\n", GaugeFormat.Style.HASH));
        assertThrows(IllegalArgumentException.class, () -> new GaugeFormat("%s%d%q", GaugeFormat.Style.HASH));
    }

    @Test
    void rejectsInvalidFormatsBeforePainting() {
        for (String pattern : new String[]{"%d", "%s", "%d %d %s", "%s %s %d", "%2$d %1$s",
                "%9999d %s", "%d %s %", "%d %s %n", "%d\n%s"}) {
            assertThrows(IllegalArgumentException.class, () -> new GaugeFormat(pattern, GaugeFormat.Style.LINE));
        }
        TextChart bars = new TextChart(TextChart.Kind.BARS, 50);
        assertThrows(IllegalStateException.class, () -> bars.gaugeFormat(
                new GaugeFormat(GaugeFormat.BEFORE, GaugeFormat.Style.LINE)));
    }

    private static TextChart marker(int value) {
        TextChart chart = new TextChart(TextChart.Kind.GAUGE, value);
        chart.gaugeFormat(new GaugeFormat(GaugeFormat.AFTER, GaugeFormat.Style.MARKER));
        return chart;
    }

    private static String row(View gauge, int width, boolean ascii) {
        Node screen = Node.rows("screen", Node.leaf("gauge", gauge).size(1, 1, 0),
                Node.leaf("field", Controls.input("A")));
        Rect box = new Rect(0, 0, width, 2);
        try (Root root = new Root(screen, "field", 1, 1, new Theme("split { separation: none }"))) {
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(width, 2, ascii));
            root.paint(frame, box);
            return frame.row(0);
        }
    }
}
