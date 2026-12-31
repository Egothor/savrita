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

import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.View;
import org.junit.jupiter.api.Test;

class EditorGeometryTest {
    private static Root root(View view, GlyphSet glyphs) {
        Root root = new Root(Node.leaf("input", view), "input", 1, 1, Theme.modernDark());
        root.glyphs(glyphs);
        return root;
    }

    private static Frame paint(Root root, int width) {
        Frame frame = new Frame(new Screen.Profile(width, 1, false, Palette.MONO, true));
        Rect box = new Rect(0, 0, width, 1);
        root.update(box, frame.profile().palette());
        root.paint(frame, box);
        return frame;
    }

    @Test
    void marginsRemainBlankAndCaretStaysInsideAtBothEndpoints() {
        Controls.Field field = Controls.input("A");
        try (Root root = root(field, GlyphSet.ASCII)) {
            Frame empty = paint(root, 12);
            assertEquals("        ", empty.row(0).substring(4));
            assertTrue(empty.ink(5, 0).reverse());
            field.value("abc");
            Frame end = paint(root, 12);
            assertEquals(" abc    ", end.row(0).substring(4));
            assertTrue(end.ink(8, 0).reverse());
            root.handle(new Screen.Input(HOME));
            Frame start = paint(root, 12);
            assertEquals(" abc    ", start.row(0).substring(4));
            assertTrue(start.ink(5, 0).reverse());
            assertFalse(start.ink(4, 0).reverse());
            assertFalse(start.ink(11, 0).reverse());
        }
    }

    @Test
    void indicatorsNavigateWithoutEditingAndSelectionStaysInside() {
        Controls.Field field = Controls.input("A");
        try (Root root = root(field, GlyphSet.ASCII)) {
            field.value("0123456789");
            List<Observation.TextChange> changes = new ArrayList<>();
            field.textChanges().observeText(changes::add);
            assertEquals("<6789  ", paint(root, 11).row(0).substring(4));
            root.click(4, 0);
            assertEquals("<56789 ", paint(root, 11).row(0).substring(4));
            root.handle(new Screen.Input(LEFT));
            assertEquals("<45678>", paint(root, 11).row(0).substring(4));
            root.click(10, 0);
            assertEquals("<56789 ", paint(root, 11).row(0).substring(4));
            root.handle(new Screen.Input(HOME));
            assertEquals(" 01234>", paint(root, 11).row(0).substring(4));
            root.click(10, 0);
            assertEquals("0123456789", field.value());
            assertEquals(List.of(10, 9, 8, 9, 0, 1), changes.stream().map(Observation.TextChange::caret).toList());
            assertTrue(changes.stream().allMatch(change -> change.previous().equals(change.current())));
            root.handle(new Screen.Input(CLICK, 5, 0));
            root.handle(new Screen.Input(DRAG, 10, 0));
            root.handle(new Screen.Input(RELEASE, 10, 0));
            Frame selected = paint(root, 11);
            assertFalse(selected.ink(4, 0).reverse());
            assertFalse(selected.ink(10, 0).reverse());
        }
    }

    @Test
    void wideAndCombiningClustersSurviveNarrowAllocations() {
        Controls.Field field = Controls.input("A");
        try (Root root = root(field, GlyphSet.MODERN)) {
            String text = "中é中";
            field.value(text);
            root.handle(new Screen.Input(HOME));
            Frame full = paint(root, 13);
            assertTrue(full.row(0).contains("中·é中·"));
            assertTrue(full.ink(5, 0).reverse());
            assertTrue(full.ink(6, 0).reverse());
            for (int width = 1; width < 9; width++) {
                Frame narrow = paint(root, width);
                assertFalse(narrow.ink(width - 1, 0).reverse());
                assertEquals(text, field.value());
            }
            assertTrue(paint(root, 13).row(0).contains("中·é中·"));
        }
    }

    @Test
    void editableComboLeavesTheExpansionArrowOutsideTheMargins() {
        Controls.Choice choice = Controls.combo("A", List.of("0123456789"), true);
        try (Root root = root(choice, GlyphSet.ASCII)) {
            assertEquals("<789   v", paint(root, 12).row(0).substring(4));
            root.click(4, 0);
            assertFalse(choice.opened());
            assertEquals("<6789  v", paint(root, 12).row(0).substring(4));
            root.click(11, 0);
            assertTrue(choice.opened());
            assertEquals("0123456789", choice.value());
        }
    }

    @Test
    void automationMasksConfidentialOverflowAndPreservesCapacity() {
        Controls.Field secret = Controls.password("A");
        Screen.Profile profile = new Screen.Profile(11, 1, true, Palette.MONO, true);
        try (Automation ui = new Automation(profile, root(secret, GlyphSet.ASCII))) {
            ui.sendSecret("private".toCharArray());
            String svg = ui.screenshot();
            assertTrue(svg.contains("&lt;"));
            assertFalse(svg.contains("private"));
            ui.resize(4, 1);
            ui.resize(18, 1);
            assertFalse(ui.screenshot().contains("private"));
            assertThrows(IllegalStateException.class, secret::value);
        }
    }
}
