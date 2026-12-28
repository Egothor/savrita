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

import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.Screen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(12)
class AdaptiveTest {
    private static Frame paint(Demo demo, int width, int height, Palette palette) {
        Frame frame = new Frame(new Screen.Profile(width, height, true, palette));
        demo.paint(frame, new Rect(0, 0, width, height));
        return frame;
    }

    private static void keys(Demo demo, Screen.Key... keys) {
        for (Screen.Key key : keys) {
            demo.handle(new Screen.Input(key));
        }
    }

    @Test
    void exactGeometryAndChecksAcrossThemeThresholds() {
        try (Resources data = new Resources("local")) {
            Demo demo = new Demo(data, (q, c) -> { throw new AssertionError(); });
            Rect narrow = new Rect(0, 0, 40, 12);
            Rect normal = new Rect(0, 0, 80, 24);
            Rect wide = new Rect(0, 0, 200, 60);
            assertEquals(new Layout.Choice(2, 3), demo.plan(narrow, Palette.RGB).choice());
            assertEquals(List.of(narrow), demo.plan(narrow, Palette.RGB).panes());
            assertEquals(new Layout.Choice(1, 2), demo.plan(normal, Palette.RGB).choice());
            assertEquals(List.of(new Rect(0, 0, 64, 24), new Rect(64, 0, 16, 24)),
                    demo.plan(normal, Palette.RGB).panes());
            assertEquals(new Layout.Choice(0, 1), demo.plan(wide, Palette.RGB).choice());
            assertEquals(List.of(new Rect(0, 0, 122, 60), new Rect(122, 0, 16, 60), new Rect(138, 0, 62, 60)),
                    demo.plan(wide, Palette.RGB).panes());
            assertEquals(List.of(new Rect(0, 0, 120, 60), new Rect(121, 0, 16, 60), new Rect(138, 0, 62, 60)),
                    demo.plan(wide, Palette.MONO).panes());
            Rect threshold = new Rect(0, 0, 76, 8);
            assertEquals(1, demo.plan(threshold, Palette.RGB).choice().index());
            assertEquals(2, demo.plan(threshold, Palette.MONO).choice().index());
            keys(demo, PREVIOUS);
            assertTrue(paint(demo, 76, 8, Palette.RGB).row(4).contains(">Theme"));
            keys(demo, PREVIOUS);
            assertTrue(paint(demo, 76, 8, Palette.RGB).row(4).contains(">Resolve-"));
            assertTrue(paint(demo, 36, 6, Palette.MONO).row(3).contains(">Resolve-"));
            demo.switchTheme(1);
            assertEquals(2, demo.plan(threshold, Palette.RGB).choice().index());
            assertEquals(1, demo.plan(normal, Palette.RGB).choice().index());
            assertEquals(0xa7c7df, paint(demo, 80, 24, Palette.RGB).ink(79, 23).background());
            assertFalse(demo.fits(new Rect(0, 0, 35, 12)));
            assertFalse(demo.fits(new Rect(0, 0, 80, 5)));
            Frame tiny = paint(demo, 20, 3, Palette.MONO);
            assertEquals("Ctrl-Q quit", tiny.row(0).strip());
            assertEquals("Resize to 36x6", tiny.row(1).strip());
            for (int w = 34; w <= 130; w++) {
                for (int h = 5; h <= 10; h++) {
                    Rect box = new Rect(3, 7, w, h);
                    Demo.Plan plan = demo.plan(box, Palette.ANSI16);
                    assertTrue(plan.choice().checks() <= 3);
                    int edge = 3;
                    for (Rect pane : plan.panes()) {
                        assertTrue(pane.x() >= edge);
                        assertEquals(7, pane.y());
                        assertEquals(h, pane.height());
                        edge = pane.x() + pane.width();
                        assertTrue(edge <= 3 + w);
                    }
                    assertEquals(demo.fits(box), !plan.panes().isEmpty());
                }
            }
        }
    }

    @Test
    void invalidReplacementRetainsEveryCellAndGeometry() {
        try (Resources data = new Resources("local")) {
            Demo demo = new Demo(data, (q, c) -> { throw new AssertionError(); });
            Frame before = paint(demo, 80, 8, Palette.RGB);
            for (String css : List.of("row{color:var(--x)}", ":root{--x:var(--x)}",
                    "split:focus{padding:1}", "row{color:#eee}", "row{display:grid}")) {
                assertThrows(IllegalArgumentException.class, () -> demo.install(css));
                Frame after = paint(demo, 80, 8, Palette.RGB);
                for (int y = 0; y < 8; y++) {
                    assertEquals(before.row(y), after.row(y));
                    for (int x = 0; x < 80; x++) {
                        assertEquals(before.ink(x, y), after.ink(x, y));
                    }
                }
            }
        }
    }

    @Test
    void sameKeyboardPathAndStableRequestsInEverySkin() throws Exception {
        for (int skin = 0; skin < 3; skin++) {
            Palette palette = skin == 2 ? Palette.MONO : Palette.RGB;
            CountDownLatch started = new CountDownLatch(1);
            AtomicInteger calls = new AtomicInteger();
            CompletableFuture<String> pending = new CompletableFuture<String>();
            try (Resources data = new Resources("local")) {
                Demo demo = new Demo(data, (q, c) -> {
                    calls.incrementAndGet();
                    started.countDown();
                    return Source.Work.direct(pending);
                });
                demo.switchTheme(skin);
                Rect box = new Rect(0, 0, 80, 24);
                Demo.Plan geometry = demo.plan(box, palette);
                Frame initial = paint(demo, 80, 24, palette);
                assertTrue(initial.row(3).contains(">Local"));
                assertTrue(initial.row(3).contains("Cancel-"));
                assertTrue(initial.row(5).contains("* Record A"));
                keys(demo, ENTER, NEXT, ENTER);
                assertTrue(started.await(1, TimeUnit.SECONDS));
                assertTrue(paint(demo, 80, 24, palette).row(2).contains("LOADING"));
                assertEquals(geometry, demo.plan(box, palette));
                Resources.Metrics admitted = data.metrics();
                for (int i = 0; i < 12; i++) {
                    demo.switchTheme(i % 3);
                    Frame frame = paint(demo, i % 2 == 0 ? 40 : 200, 12, palette);
                    assertTrue(frame.row(3).contains(">Read"));
                    assertTrue(frame.row(1).contains("Record A / visit 1"));
                    assertTrue(frame.row(2).contains("LOADING"));
                    assertEquals(admitted, data.metrics());
                }
                demo.switchTheme(skin);
                assertEquals(1, calls.get());
                pending.completeExceptionally(new Source.Failure(Resources.Problem.UNAVAILABLE));
                while (data.metrics().active() != 0) {
                    data.advance();
                    Thread.yield();
                }
                assertEquals(geometry, demo.plan(box, palette));
                assertTrue(paint(demo, 40, 12, palette).row(2).contains("FAILED UNAVAILABLE"));
                keys(demo, BACKSPACE, NEXT);
                assertTrue(paint(demo, 200, 60, palette).row(3).contains("page 2"));
                keys(demo, ENTER);
                assertTrue(paint(demo, 40, 12, palette).row(3).contains(">Read"));
                keys(demo, NEXT, NEXT, NEXT, NEXT, NEXT, ENTER);
                assertTrue(paint(demo, 40, 12, palette).row(5).contains("Confirm save A"));
                demo.switchTheme((skin + 1) % 3);
                assertTrue(paint(demo, 200, 60, palette).row(5).contains("Confirm save A"));
                keys(demo, ENTER);
                Resources.Metrics mutation = data.metrics();
                assertEquals(1, mutation.guards());
                for (int width : List.of(40, 80, 200, 40)) {
                    assertTrue(paint(demo, width, 12, palette).row(3).contains(">Save-"));
                    assertEquals(mutation, data.metrics());
                }
                while (data.metrics().active() != 0) {
                    data.advance();
                    Thread.yield();
                }
                assertEquals(2, data.metrics().transitions());
                assertTrue(paint(demo, 40, 12, palette).row(4).contains("UNKNOWN"));
                keys(demo, NEXT, ENTER);
                assertTrue(paint(demo, 40, 12, palette).row(4).contains("SUCCEEDED"));
                assertEquals(0, data.metrics().guards());
                keys(demo, NEXT, ENTER);
                assertTrue(paint(demo, 40, 12, palette).row(3).contains(">Theme"));
                assertEquals(1, calls.get());
            }
        }
    }
}
