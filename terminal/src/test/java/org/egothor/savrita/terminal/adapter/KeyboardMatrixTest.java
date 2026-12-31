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

package org.egothor.savrita.terminal.adapter;

import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import static org.egothor.savrita.terminal.Screen.Input.*;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises each wire representation in isolation and immediately before another key.
 * A row describes a received gesture, independent of the emulator's keyboard layout.
 */
class KeyboardMatrixTest {
    private static final String CSI = "\033[";
    private static final String SS3 = "\033O";

    private record Gesture(String sequence, Input expected) {
    }

    private static List<Gesture> ordinary() {
        List<Gesture> rows = new ArrayList<>();
        for (int code = 32; code <= 126; code++) {
            String text = Character.toString(code);
            rows.add(new Gesture(text, new Input(TEXT, text)));
            // These seven bytes introduce terminal protocols after Escape.
            if ("[O]P^_X".indexOf(code) < 0) {
                rows.add(new Gesture("\033" + text, alt(code)));
            }
            rows.add(new Gesture(CSI + code + ";3u", alt(code)));
            rows.add(new Gesture(CSI + "27;3;" + code + "~", alt(code)));
        }
        for (String text : List.of("é", "界", "🙂", "\u0301")) {
            int code = text.codePointAt(0);
            rows.add(new Gesture(text, new Input(TEXT, text)));
            rows.add(new Gesture("\033" + text, new Input(CHARACTER, text, ALT)));
            rows.add(new Gesture(CSI + code + ";3u", new Input(CHARACTER, text, ALT)));
        }
        rows.add(new Gesture(CSI + "65;2u", new Input(TEXT, "A", SHIFT)));
        rows.add(new Gesture(CSI + "65;4u", new Input(CHARACTER, "A", SHIFT | ALT)));
        rows.add(new Gesture(CSI + "27;4;65~", new Input(CHARACTER, "A", SHIFT | ALT)));
        rows.add(new Gesture(CSI + "27;5;49~", new Input(CHARACTER, "1", CTRL)));
        rows.add(new Gesture(CSI + "128578;8u", new Input(CHARACTER, "🙂", SHIFT | ALT | CTRL)));
        return rows;
    }

    private static Input alt(int code) {
        if (code >= 'a' && code <= 'z' || code >= 'A' && code <= 'Z') {
            return new Input(MNEMONIC, Character.toString(Character.toLowerCase(code)));
        }
        return new Input(CHARACTER, Character.toString(code), ALT);
    }

    private static List<Gesture> controls() {
        List<Gesture> rows = new ArrayList<>();
        String letters = " abcdefghijklmnopqrstuvwxyz[\\]^_";
        for (int code = 0; code < letters.length(); code++) {
            String letter = letters.substring(code, code + 1);
            Input expected = switch (code) {
                case 3 -> new Input(COPY);
                case 8 -> new Input(BACKSPACE);
                case 9 -> new Input(NEXT);
                case 10, 13 -> new Input(ENTER);
                case 22 -> new Input(PASTE);
                case 27 -> new Input(ESCAPE);
                default -> new Input(CONTROL, letter);
            };
            rows.add(new Gesture(Character.toString(code), expected));
            for (int modifiers : new int[]{CTRL, CTRL | SHIFT, CTRL | ALT, CTRL | ALT | SHIFT}) {
                Input chord = new Input(CONTROL, letter, modifiers);
                if (modifiers == CTRL && code == 3) {
                    chord = new Input(COPY);
                } else if (modifiers == CTRL && code == 22) {
                    chord = new Input(PASTE);
                } else if (modifiers == (CTRL | ALT) && code == 3) {
                    chord = new Input(HOST_COPY);
                } else if (modifiers == (CTRL | ALT) && code == 25) {
                    chord = new Input(HOST_COPY_ALT);
                }
                rows.add(new Gesture(CSI + (int) letter.charAt(0) + ";" + (modifiers + 1) + "u", chord));
                rows.add(new Gesture(CSI + "27;" + (modifiers + 1) + ";" + (int) letter.charAt(0) + "~", chord));
            }
        }
        rows.add(new Gesture("\177", new Input(BACKSPACE)));
        rows.add(new Gesture(CSI + "Z", new Input(PREVIOUS)));
        rows.add(new Gesture(CSI + "1;6Z", new Input(PREVIOUS, "", SHIFT | CTRL)));
        return rows;
    }

    private static List<Gesture> navigation() {
        List<Gesture> rows = new ArrayList<>();
        Key[] arrows = {UP, DOWN, RIGHT, LEFT, END, HOME};
        Key[] editing = {HOME, INSERT, DELETE, END, PAGE_UP, PAGE_DOWN, HOME, END};
        for (int modifiers = 0; modifiers <= 7; modifiers++) {
            String parameter = "1;" + (modifiers + 1);
            for (int i = 0; i < arrows.length; i++) {
                String suffix = "ABCDFH".substring(i, i + 1);
                Input event = new Input(arrows[i], "", modifiers);
                rows.add(new Gesture(CSI + parameter + suffix, event));
                rows.add(new Gesture(SS3 + parameter + suffix, event));
                rows.add(new Gesture(SS3 + (modifiers + 1) + suffix, event));
                if (modifiers == 0) {
                    rows.add(new Gesture(CSI + suffix, event));
                    rows.add(new Gesture(SS3 + suffix, event));
                }
            }
            for (int i = 0; i < editing.length; i++) {
                Input event = new Input(editing[i], "", modifiers);
                rows.add(new Gesture(CSI + (i + 1) + ";" + (modifiers + 1) + "~", event));
                if (modifiers == 0) {
                    rows.add(new Gesture(CSI + (i + 1) + "~", event));
                }
            }
            for (int code : new int[]{8, 9, 10, 13, 27, 127}) {
                Key key = switch (code) {
                    case 8, 127 -> BACKSPACE;
                    case 9 -> (modifiers & SHIFT) == 0 ? NEXT : PREVIOUS;
                    case 27 -> ESCAPE;
                    default -> ENTER;
                };
                Input event = new Input(key, "", modifiers);
                rows.add(new Gesture(CSI + code + ";" + (modifiers + 1) + "u", event));
                rows.add(new Gesture(CSI + "27;" + (modifiers + 1) + ";" + code + "~", event));
            }
        }
        return rows;
    }

    private static List<Gesture> functions() {
        List<Gesture> rows = new ArrayList<>();
        int[] codes = {11, 12, 13, 14, 15, 17, 18, 19, 20, 21, 23, 24, 25, 26, 28, 29, 31, 32, 33, 34};
        for (int i = 0; i < codes.length; i++) {
            String name = "F" + (i + 1);
            Input plain = new Input(FUNCTION, name);
            rows.add(new Gesture(CSI + codes[i] + "~", plain));
            if (i < 5) {
                rows.add(new Gesture(CSI + "[" + (char) ('A' + i), plain));
            }
            for (int modifiers = 0; modifiers <= 7; modifiers++) {
                Input event = new Input(FUNCTION, name, modifiers);
                rows.add(new Gesture(CSI + codes[i] + ";" + (modifiers + 1) + "~", event));
                if (i < 4) {
                    char suffix = (char) ('P' + i);
                    rows.add(new Gesture(CSI + "1;" + (modifiers + 1) + suffix, event));
                    rows.add(new Gesture(SS3 + "1;" + (modifiers + 1) + suffix, event));
                    if (modifiers == 0) {
                        rows.add(new Gesture(SS3 + suffix, plain));
                        rows.add(new Gesture(CSI + suffix, plain));
                    }
                }
            }
        }
        return rows;
    }

    private static List<Gesture> keypad() {
        List<Gesture> rows = new ArrayList<>();
        String keys = "jklmnopqrstuvwxy";
        String symbols = "*+,-./0123456789";
        for (int i = 0; i < symbols.length(); i++) {
            String symbol = symbols.substring(i, i + 1);
            rows.add(new Gesture(SS3 + keys.charAt(i), new Input(KEYPAD, symbol)));
            rows.add(new Gesture(SS3 + "1;5" + keys.charAt(i), new Input(KEYPAD, symbol, CTRL)));
        }
        rows.add(new Gesture(SS3 + "M", new Input(KEYPAD, "Enter")));
        rows.add(new Gesture(SS3 + "X", new Input(KEYPAD, "=")));
        rows.add(new Gesture(SS3 + "E", new Input(KEYPAD, "Begin")));
        rows.add(new Gesture(CSI + "E", new Input(KEYPAD, "Begin")));
        return rows;
    }

    private static List<Gesture> matrix() {
        List<Gesture> rows = ordinary();
        rows.addAll(controls());
        rows.addAll(navigation());
        rows.addAll(functions());
        rows.addAll(keypad());
        return rows;
    }

    @ParameterizedTest
    @MethodSource("matrix")
    void decodesOneGestureAndPreservesTheFollowingKey(Gesture row) {
        KeyDecoder decoder = new KeyDecoder(false, 10);
        long now = 0;
        Input event = null;
        for (char unit : row.sequence().toCharArray()) {
            assertNull(event);
            now += 9_000_000;
            assertNull(decoder.expire(now));
            event = decoder.accept(unit, now);
        }
        if (row.sequence().equals("\033")) {
            assertNull(event);
            now += 10_000_000;
            event = decoder.expire(now);
        }
        assertEquals(row.expected(), event);
        assertEquals(new Input(TEXT, "z"), decoder.accept('z', now));
    }

    @Test
    void rejectsMalformedReportsWithoutExecutingEmbeddedCommands() {
        KeyDecoder decoder = new KeyDecoder();
        for (String invalid : List.of("1;0P", "1;9P", "1;;2P", "11;9~", "0;3u", "55296;3u",
                "1114112;3u", "999999999999999999;3u", "27;9;99~", "99;7;3u", "99;7:3u",
                "99;7;0u", "99;7\003u", "99;7\021u", "99;7\033u", "1;2:3A", "1;02A", "999~")) {
            for (char unit : (CSI + invalid).toCharArray()) {
                assertNull(decoder.accept(unit), invalid);
            }
            assertEquals(new Input(TEXT, "x"), decoder.accept('x'));
        }
    }

    @Test
    void preservesTheNextKeyAfterC1PasteAndInterruptedLinuxPrefix() {
        KeyDecoder decoder = new KeyDecoder();
        for (char unit : "\u009b200~x\u009b201".toCharArray()) {
            assertNull(decoder.accept(unit));
        }
        assertEquals(new Input(PASTE_TEXT, "x"), decoder.accept('~'));
        for (char unit : (CSI + "[" + SS3).toCharArray()) {
            assertNull(decoder.accept(unit));
        }
        assertEquals(new Input(FUNCTION, "F1"), decoder.accept('P'));
    }

    @Test
    void c1PasteRetainsOnlyTheClosingPrefixOnConfidentialModeChange() {
        KeyDecoder decoder = new KeyDecoder();
        for (char unit : "\u009b200~private\u009b20".toCharArray()) {
            assertNull(decoder.accept(unit));
        }
        decoder.confidential(true);
        assertNull(decoder.accept('1'));
        assertEquals(new Input(PASTE_LIMIT), decoder.accept('~'));
        assertNull(decoder.takeSecret());
    }

    @Test
    void transfersExtendedConfidentialTextOnlyThroughTheMutablePayload() {
        KeyDecoder decoder = new KeyDecoder();
        decoder.confidential(true);
        for (char unit : (CSI + "128578;2").toCharArray()) {
            assertNull(decoder.accept(unit));
        }
        assertEquals(new Input(TEXT), decoder.accept('u'));
        assertArrayEquals("🙂".toCharArray(), decoder.takeSecret());
        assertNull(decoder.takeSecret());
    }
}
