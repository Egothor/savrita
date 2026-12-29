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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Logical terminal cells for Savrita's pinned repertoire. Segmentation uses
 * Java 25 graphemes. Unsupported clusters occupy one replacement cell.
 * This policy makes no assumption about installed fonts.
 */
public final class Cells {
    private static final Pattern GRAPHEMES = Pattern.compile("\\X");
    private static final String LEGACY = "─│┌┐└┘╭╮╰╯═║╔╗╚╝┃┏┓┗┛↑↘↕↔↵⌘□▣☐☑⊟☒■▨◻◼⊡⊠◯◉◢◣░▒▓◆▏▎▍▌▋▊▉●○▲▼▶⋯…⋮❯⟩━⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏▁▂▃▄▅▆▇█▀▖▘";
    private static final String GRAPHICS = "◦◐◓◑◒◴◷◶◵▀○…├−✓›‹▸▾▴◂•×ⓘ❖←→↓↖↗↙↨";
    private Cells() {}

    /**
     * Creates an independent cursor over UTF-16 grapheme boundaries.
     *
     * @param text source text
     * @return matcher positioned before the first cluster
     * @throws NullPointerException for null text
     */
    public static Matcher clusters(String text) {
        return GRAPHEMES.matcher(text);
    }

    /**
     * Segments a bounded mutable character sequence without making a text copy.
     * Keep the sequence stable during iteration. Use only the boundary offsets
     * for confidential data, because matcher groups can materialize strings.
     *
     * @param text source sequence
     * @return matcher positioned before the first cluster
     * @throws NullPointerException for a null sequence
     */
    public static Matcher clusters(CharSequence text) {
        return GRAPHEMES.matcher(text);
    }

    /**
     * Measures the displayed cells without modifying the source.
     *
     * @param text source text
     * @param ascii whether non-ASCII clusters occupy a single replacement cell
     * @return logical width
     * @throws NullPointerException for null text
     */
    public static int width(String text, boolean ascii) {
        if (printableAscii(text)) {
            return text.length();
        }
        int width = 0;
        Matcher cursor = clusters(text);
        while (cursor.find()) {
            width += width(text, cursor.start(), cursor.end(), ascii);
        }
        return width;
    }

    /**
     * Measures one already segmented cluster.
     *
     * @param text source text
     * @param start inclusive UTF-16 offset
     * @param end exclusive UTF-16 offset
     * @param ascii whether to use the ASCII policy
     * @return one cell, or two for a single supported ideograph
     * @throws IndexOutOfBoundsException for an invalid or empty range
     * @throws NullPointerException for null text
     */
    public static int width(String text, int start, int end, boolean ascii) {
        java.util.Objects.checkFromToIndex(start, end, text.length());
        if (start == end) {
            throw new IndexOutOfBoundsException("Empty cluster");
        }
        return !ascii && end == start + 1 && ideograph(text.charAt(start)) ? 2 : 1;
    }

    private static boolean ideograph(char base) {
        return base >= 0x4e00 && base <= 0x9fff;
    }

    static boolean printableAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < 32 || ch > 126) {
                return false;
            }
        }
        return true;
    }

    static boolean basic(char ch) {
        return ch >= 32 && ch <= 126 || "─│┌┐└┘├┤┬┴┼█░▒▓".indexOf(ch) >= 0;
    }

    static String safe(String cluster, boolean ascii, boolean extended) {
        char base = cluster.charAt(0);
        boolean printable = base >= 32 && base <= 126;
        if (ascii) {
            return printable && cluster.length() == 1 ? cluster : "?";
        }
        if (cluster.equals("☑\uFE0E")) {
            return cluster;
        }
        if (cluster.length() == 1 && (LEGACY.indexOf(base) >= 0 || extended &&
                (base >= 0x2500 && base <= 0x259f || base >= 0x2800 && base <= 0x28ff
                        || GRAPHICS.indexOf(base) >= 0))) {
            return cluster;
        }
        if (ideograph(base)) {
            return cluster.length() == 1 ? cluster : "?";
        }
        if (!(printable || base >= 0xc0 && base <= 0x24f) || cluster.length() > 8) {
            return "?";
        }
        for (int i = 1; i < cluster.length(); i++) {
            if (cluster.charAt(i) < 0x300 || cluster.charAt(i) > 0x36f) {
                return "?";
            }
        }
        return cluster;
    }
}
