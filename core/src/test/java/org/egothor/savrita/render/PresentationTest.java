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

package org.egothor.savrita.render;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.GlyphSet.Role;
import org.egothor.savrita.terminal.Screen.Profile;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PresentationTest {
    private static final Profile UNICODE = new Profile(256, 1, false);
    private static final Profile ASCII = new Profile(256, 1, true);
    private static final Rect BOX = new Rect(0, 0, 256, 1);

    @Test
    void everyBuiltInRoleSurvivesItsProfileAndOccupiesOneCell() {
        for (GlyphSet set : List.of(GlyphSet.LEGACY, GlyphSet.ASCII, GlyphSet.BASIC,
                GlyphSet.MODERN, GlyphSet.EXTENDED)) {
            for (Profile profile : List.of(UNICODE, ASCII)) {
                Frame frame = new Frame(profile);
                frame.glyphs(set);
                StringBuilder expected = new StringBuilder();
                for (Role role : Role.values()) {
                    String symbol = frame.glyph(role);
                    assertEquals(1, Cells.width(symbol, profile.ascii()), role.name());
                    if (profile.ascii() || set == GlyphSet.ASCII) {
                        assertTrue(Cells.printableAscii(symbol));
                    }
                    expected.append(symbol);
                }
                frame.text(BOX, 0, expected.toString(), false);
                assertEquals(expected.toString().stripTrailing(), frame.row(0).stripTrailing());
                assertEquals(Role.values().length, frame.writes());
            }
        }
        assertEquals("❖", GlyphSet.MODERN.glyph(Role.SYSTEM_MENU, UNICODE));
        assertEquals("*", GlyphSet.MODERN.glyph(Role.SYSTEM_MENU, ASCII));
        assertEquals("*", GlyphSet.BASIC.glyph(Role.SYSTEM_MENU, UNICODE));
    }

    @Test
    void customRolesAreCopiedAndRejectUnsafeOrVariableWidths() {
        EnumMap<Role, String> overrides = new EnumMap<Role, String>(Role.class);
        overrides.put(Role.FOCUS, "e\u0301");
        GlyphSet set = GlyphSet.MODERN.with(overrides);
        overrides.clear();
        assertEquals("e\u0301", set.glyph(Role.FOCUS, UNICODE));
        assertEquals(">", set.glyph(Role.FOCUS, ASCII));
        assertEquals("›", GlyphSet.MODERN.glyph(Role.FOCUS, UNICODE));
        assertThrows(NullPointerException.class, () -> set.with(null));
        assertThrows(NullPointerException.class, () -> set.glyph(null, ASCII));
        for (String invalid : List.of("", "ab", "中", "😃", "\u001b", "\u009b", "\u007f", "\u202e",
                "\ud800", "\udfff", "☑\ufe0f", "\u0301", "a" + "\u0301".repeat(8), "a\u200d")) {
            assertThrows(IllegalArgumentException.class, () -> set.with(Map.of(Role.FOCUS, invalid)));
        }
        assertThrows(IllegalArgumentException.class, () -> GlyphSet.BASIC.with(Map.of(Role.FOCUS, "❖")));
        assertThrows(IllegalArgumentException.class, () -> GlyphSet.ASCII.with(Map.of(Role.FOCUS, "✓")));
        assertEquals("⣿", GlyphSet.EXTENDED.with(Map.of(Role.FOCUS, "⣿")).glyph(Role.FOCUS, UNICODE));
    }

    @Test
    void graphicalRepertoireAndReplacementAreBounded() {
        for (int first : List.of(0x2500, 0x2800)) {
            int length = first == 0x2500 ? 160 : 256;
            StringBuilder graphics = new StringBuilder();
            for (int i = 0; i < length; i++) {
                graphics.appendCodePoint(first + i);
            }
            Frame frame = new Frame(UNICODE);
            frame.glyphs(GlyphSet.EXTENDED);
            frame.text(BOX, 0, graphics.toString(), false);
            assertEquals(graphics.toString(), frame.row(0).stripTrailing());
            Frame ascii = new Frame(ASCII);
            ascii.glyphs(GlyphSet.EXTENDED);
            ascii.text(BOX, 0, graphics.toString(), false);
            assertEquals("?".repeat(length), ascii.row(0).stripTrailing());
        }
        Frame legacy = new Frame(UNICODE);
        legacy.text(BOX, 0, "❖⣿✓", false);
        assertEquals("???", legacy.row(0).stripTrailing());
        assertThrows(IllegalStateException.class, () -> legacy.glyphs(GlyphSet.MODERN));
        assertThrows(IllegalArgumentException.class, () -> legacy.text(BOX, 0, "x".repeat(4097), false));
    }

    @Test
    void unsafeTextKeepsSourceAndMatchesMeasurement() {
        String source = "e\u0301中☑\ufe0e☑\ufe0f\u001b[31m\u009b\u007f\ud800\u202e😃";
        Matcher cursor = Cells.clusters(source);
        assertTrue(cursor.find());
        assertEquals(2, cursor.end());
        assertEquals(1, Cells.width(source, 0, 2, false));
        assertThrows(IndexOutOfBoundsException.class, () -> Cells.width(source, 0, 0, false));
        assertThrows(IndexOutOfBoundsException.class, () -> Cells.width(source, -1, 2, false));
        assertThrows(NullPointerException.class, () -> Cells.width(null, false));
        for (Profile profile : List.of(UNICODE, ASCII)) {
            Frame frame = new Frame(profile);
            frame.glyphs(GlyphSet.MODERN);
            frame.text(BOX, 0, source, false);
            assertEquals(Cells.width(source, profile.ascii()), frame.writes());
            assertEquals(profile.ascii() ? "?????[31m?????" : "e\u0301中·☑\ufe0e??[31m?????", frame.row(0).stripTrailing());
        }
    }

    @Test
    void wideRulesShareOneValidatedClusterWithoutExceedingTextLimits() {
        Profile profile = new Profile(4096, 1, false);
        Rect box = new Rect(0, 0, 4096, 1);
        String glyph = "e\u0301";
        Frame frame = new Frame(profile);
        frame.glyphs(GlyphSet.MODERN.with(Map.of(Role.SEPARATOR, glyph)));
        frame.repeat(box, frame.glyph(Role.SEPARATOR), new Ink(-1, -1, 0));
        assertEquals(4096, frame.writes());
        assertEquals(glyph.repeat(4096), frame.row(0));
        assertThrows(IllegalArgumentException.class, () -> frame.repeat(box, "中", new Ink(-1, -1, 0)));
        assertThrows(IllegalArgumentException.class, () -> frame.repeat(box, "ab", new Ink(-1, -1, 0)));
        assertThrows(NullPointerException.class, () -> frame.repeat(box, null, new Ink(-1, -1, 0)));
        Frame next = new Frame(profile, frame);
        next.glyphs(frame.glyphs());
        assertTrue(next.restore());
        assertThrows(IllegalStateException.class, () -> next.glyphs(GlyphSet.BASIC));
    }

    @Test
    void partialDamageRepairsWideGlyphsWithoutCrossingAnOverlay() {
        Rect box = new Rect(0, 0, 6, 1);
        Frame frame = new Frame(UNICODE);
        Visibility full = Visibility.compose(box, List.of(box)).getFirst();
        Rect half = new Rect(2, 0, 1, 1);
        frame.clippedDamage(full, half, () -> frame.text(box, 1, "中", false));
        assertEquals(" 中·", frame.row(0).stripTrailing());
        frame.clippedDamage(full, half, () -> frame.text(box, 2, "X", false));
        assertEquals("  X", frame.row(0).stripTrailing());
        Visibility covered = Visibility.compose(box, List.of(box, new Rect(1, 0, 1, 1))).getFirst();
        frame.clippedDamage(covered, half, () -> frame.text(box, 1, "中", false));
        assertEquals("  X", frame.row(0).stripTrailing());
        assertThrows(IllegalStateException.class, () -> frame.clippedDamage(full, half,
                () -> frame.clippedDamage(full, half, () -> {})));
        assertThrows(NullPointerException.class, () -> frame.clippedDamage(null, half, () -> {}));
        frame.text(box, 5, "中", false);
        assertEquals("  X", frame.row(0).stripTrailing());
    }
}
