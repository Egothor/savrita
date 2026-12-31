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

import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Raster;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Tree;
import org.egothor.savrita.ui.View;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ViewTest {
    /**
     * A custom view can reserve Enter and inspect its window's default command.
     * The view can handle Enter before default dispatch.
     */
    @Test
    void customViewConsumesEnterBeforeDefaultButton() {
        Command save = new Command("save", "Save", () -> true, () -> fail("Unexpected default action"));
        View editor = new View() {
            @Override
            public boolean focusable() {
                return true;
            }

            @Override
            public boolean handle(Screen.Input input) {
                return input.key() == Screen.Key.ENTER;
            }

            @Override
            public void paint(Canvas canvas) {
                assertTrue(canvas.defaultButton(save));
                assertFalse(canvas.defaultButton(null));
                canvas.text(0, "Editor");
            }
        };
        assertTrue(editor.handleDefaultEnter());
        try (Root root = new Root(Node.leaf("base", Controls.input("Base")),
                "base", 1, 1, new Theme(""))) {
            root.open(Node.leaf("editor", editor), "editor", new Rect(1, 1, 20, 6), true).defaultButton(save);
            Rect box = new Rect(0, 0, 40, 10);
            root.update(box, Palette.MONO);
            Frame frame = new Frame(new Screen.Profile(40, 10, true));
            root.paint(frame, box);
            assertTrue(frame.row(1).contains("Editor"));
            root.handle(new Screen.Input(Screen.Key.ENTER));
        }
    }

    @Test
    void outsideReleaseDelegatesToCancellationEvenWithoutAnActivePress() {
        class Capture implements View {
            int cancellations;
            boolean pressed;

            @Override
            public void paint(Canvas canvas) {}

            @Override
            public boolean press(int row, int column) {
                pressed = true;
                return true;
            }

            @Override
            public void cancelPress() {
                cancellations++;
                pressed = false;
            }
        }
        Capture capture = new Capture();
        assertTrue(capture.press(0, 0));
        capture.releaseOutside();
        assertFalse(capture.pressed);
        assertEquals(1, capture.cancellations);
        capture.releaseOutside();
        assertEquals(2, capture.cancellations);
        View failing = new View() {
            @Override
            public void paint(Canvas canvas) {}

            @Override
            public void cancelPress() {
                throw new IllegalStateException("Cancellation failed");
            }
        };
        assertThrows(IllegalStateException.class, () -> failing.releaseOutside());
    }

    @Test
    void regionRequestsAreClippedToTheAttachedLeaf() {
        View.Invalidation[] signal = new View.Invalidation[1];
        View view = new View() {
            @Override
            public void attach(Invalidation changes) {
                signal[0] = changes;
            }

            @Override
            public void paint(Canvas canvas) {}
        };
        assertFalse(view.focusDependsOnAllocation());
        assertFalse(view.press(0, 0));
        view.release(0, 0);
        view.cancelPress();
        try (Root root = new Root(Node.leaf("one", view), "one", 1, 1, new Theme(""))) {
            root.update(new Rect(0, 0, 8, 2), Palette.MONO);
            signal[0].region(new Rect(9, 0, 1, 1));
            assertFalse(root.invalidated());
            signal[0].region(new Rect(7, 0, 2, 1));
            assertTrue(root.invalidated());
            assertThrows(NullPointerException.class, () -> signal[0].region(null));
        }
    }

    @Test
    void dragClampsTheSliderAndLeavesStaticViewsUnchanged() {
        Controls.NumberField slider = Controls.slider("Limit", 0, 100, 50);
        slider.update(new Rect(0, 0, 30, 1));
        slider.drag(0, 29);
        assertEquals(100, slider.value());
        slider.drag(0, -1);
        assertEquals(0, slider.value());
        View text = Controls.label("Static");
        assertDoesNotThrow(() -> text.drag(0, 0));
    }

    @Test
    void stateUsesThemeAndClipsToTheAllocation() {
        Rect box = new Rect(0, 0, 4, 1);
        Frame frame = new Frame(new Screen.Profile(4, 1, false, Palette.RGB));
        Node node = Node.leaf("field", canvas -> {
            assertEquals("─", canvas.rule());
            assertTrue(canvas.color());
            canvas.strip(0, 0, 1, "item", "selected").text(0, "x");
            canvas.state(0, "Error", "error");
            canvas.state(1, "ignored", "error");
            assertThrows(IllegalArgumentException.class, () -> canvas.state(0, "bad", "invalid"));
        });
        try (Root root = new Root(node, "field", 1, 1, new Theme(":error { color: red }"))) {
            root.update(box, Palette.RGB);
            root.paint(frame, box);
            assertEquals("Erro", frame.row(0));
            assertEquals(0xff0000, frame.ink(0, 0).foreground());
        }
    }

    @Test
    void shortcutClipsTheCaptionAndExpiresWithItsCanvas() {
        Rect box = new Rect(0, 0, 6, 1);
        Frame frame = new Frame(new Screen.Profile(6, 1, false, Palette.RGB));
        View.Canvas[] held = new View.Canvas[1];
        Node node = Node.leaf("hint", canvas -> {
            held[0] = canvas;
            assertThrows(NullPointerException.class, () -> canvas.shortcut(null, "Help", true));
            assertThrows(IllegalArgumentException.class, () -> canvas.shortcut("F1", "A".repeat(4096), true));
            canvas.shortcut("F1", "Help", true);
        });
        try (Root root = new Root(node, "hint", 1, 1, Theme.modernDark())) {
            root.update(box, Palette.RGB);
            root.paint(frame, box);
            assertEquals(" F1 He", frame.row(0));
            assertNotEquals(frame.ink(1, 0), frame.ink(4, 0));
            assertThrows(IllegalStateException.class, () -> held[0].shortcut("F1", "Help", true));
        }
    }

    @Test
    void canvasRasterUsesFallbackMetricsAndExpiresAfterPainting() {
        Rect box = new Rect(0, 0, 1, 1);
        Frame frame = new Frame(new Screen.Profile(1, 1, false, Palette.RGB));
        Raster image = new Raster(1, 1, new int[]{0xff0000}, null);
        View.Canvas[] held = new View.Canvas[1];
        Node node = Node.leaf("image", canvas -> {
            held[0] = canvas;
            assertTrue(canvas.exposed());
            assertEquals(new Raster.Metrics(1, 2, false), canvas.metrics());
            assertThrows(NullPointerException.class, () -> canvas.raster(null));
            canvas.raster(image);
        });
        try (Root root = new Root(node, "image", 1, 1, Theme.modernDark())) {
            root.update(box, Palette.RGB);
            root.paint(frame, box);
            assertThrows(IllegalStateException.class, held[0]::exposed);
            assertThrows(IllegalStateException.class, held[0]::metrics);
            assertThrows(IllegalStateException.class, () -> held[0].raster(image));
        }
    }

    @Test
    void styledClearClipsLocallyAndExpiresWithTheParent() {
        Rect box = new Rect(0, 0, 8, 3);
        Frame frame = new Frame(new Screen.Profile(8, 3, false, Palette.RGB));
        View.Canvas[] target = new View.Canvas[1];
        Node node = Node.leaf("field", canvas -> {
            canvas.text(0, "abcdefgh");
            canvas.text(1, "abcdefgh");
            canvas.text(2, "abcdefgh");
            target[0] = canvas.clear(new Rect(3, 1, 8, 4), "panel", "");
            target[0].text(0, "X");
            assertThrows(NullPointerException.class, () -> canvas.clear(null, "", ""));
            assertThrows(IllegalArgumentException.class, () -> canvas.clear(box, "", "invalid"));
        });
        try (Root root = new Root(node, "field", 1, 1, new Theme(".panel { background-color: blue }"))) {
            root.update(box, Palette.RGB);
            root.paint(frame, box);
            assertEquals("abcdefgh", frame.row(0));
            assertEquals("abcX    ", frame.row(1));
            assertEquals("abc     ", frame.row(2));
            assertEquals(0x0000ff, frame.ink(7, 2).background());
            assertThrows(IllegalStateException.class, () -> target[0].clear(box, "", ""));
        }
    }

    @Test
    void customViewUsesEffectiveDisabledStyleAndLocalDamage() {
        class Sample implements View {
            private Runnable redraw;
            private Invalidation changes;

            @Override
            public void attached(Runnable invalidate) {
                redraw = invalidate;
            }

            @Override
            public void attach(Invalidation next) {
                changes = next;
                View.super.attach(next);
            }

            @Override
            public void paint(Canvas canvas) {
                if (canvas.visible(0, 0, canvas.box().width())) {
                    assertTrue(canvas.ascii());
                    assertFalse(canvas.focused());
                    assertTrue(canvas.strip(0, 0, 1, "record", "disabled").disabled());
                    canvas.text(0, canvas.glyph(GlyphSet.Role.COMMITTED));
                }
            }
        }
        Sample view = new Sample();
        assertNotNull(view.measure());
        assertFalse(view.scroll(1));
        assertFalse(view.hit(0, 0));
        view.blur();
        Tree tree = new Tree(List.of(
                new Tree.Item("one", "One", List.of())));
        Node nodes = Node.rows("nodes", Node.leaf("sample", view), Node.leaf("tree", tree));
        try (Root root = new Root(nodes, "tree", 1, 1, Theme.modernDark())) {
            root.enabled("sample", false);
            root.enabled("tree", false);
            root.glyphs(GlyphSet.MODERN);
            Screen.Profile profile = new Screen.Profile(20, 4, true);
            root.updateProfile(profile);
            Frame frame = new Frame(profile);
            root.paint(frame, new Rect(0, 0, 20, 4));
            assertTrue(frame.row(0).startsWith("*"));
            assertTrue(frame.row(2).contains("-One"));
            view.changes.content();
            view.redraw.run();
            assertTrue(root.invalidated());
        }
    }
}
