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

import java.util.regex.Matcher;
import org.egothor.savrita.render.Cells;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;

/**
 * Pure-JDK vector export of the sanitized logical frame.
 * The export uses a fixed cell size and the resolved foreground and background colors.
 */
final class Screenshot {
    private static final int WIDTH = 9;
    private static final int HEIGHT = 18;

    private Screenshot() {}

    static String svg(Frame frame) {
        int columns = frame.profile().columns();
        int rows = frame.profile().rows();
        int width = columns * WIDTH;
        int height = rows * HEIGHT;
        StringBuilder result = new StringBuilder();
        result.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(width)
                .append("\" height=\"").append(height).append("\" viewBox=\"0 0 ").append(width)
                .append(' ').append(height).append("\" font-family=\"monospace\" font-size=\"14\">");
        // A fallback font can extend a glyph beyond its cell. Paint the entire row's
        // backgrounds before its text so the next cell cannot erase the glyph edge.
        StringBuilder text = new StringBuilder();
        for (int y = 0; y < rows; y++) {
            text.setLength(0);
            Matcher glyphs = Cells.clusters(frame.row(y));
            int x = 0;
            while (glyphs.find()) {
                String glyph = glyphs.group();
                int cells = Cells.width(glyph, 0, glyph.length(), frame.profile().ascii());
                cell(result, text, x * WIDTH, y * HEIGHT, cells * WIDTH, glyph, frame.ink(x, y));
                x += cells;
                if (cells == 2) {
                    glyphs.find();
                }
            }
            result.append(text);
        }
        return result.append("</svg>").toString();
    }

    private static String color(int value, String fallback) {
        return value < 0 ? fallback : "#" + java.util.HexFormat.of().toHexDigits(value, 6);
    }

    private static void cell(StringBuilder result, StringBuilder text, int x, int y, int width, String glyph, Ink ink) {
        String foreground = color(ink.foreground(), "#e4e9ef");
        String background = color(ink.background(), "#111827");
        result.append("<rect x=\"").append(x).append("\" y=\"").append(y)
                .append("\" width=\"").append(width).append("\" height=\"").append(HEIGHT)
                .append("\" fill=\"").append(ink.reverse() ? foreground : background).append("\"/>");
        int flags = ink.attributes();
        if (glyph.equals(" ") && (flags & 2) == 0) {
            return;
        }
        text.append("<text x=\"").append(x).append("\" y=\"").append(y + 14)
                .append("\" fill=\"").append(ink.reverse() ? background : foreground).append('"');
        if ((flags & 1) != 0) {
            text.append(" font-weight=\"bold\"");
        }
        if ((flags & 2) != 0) {
            text.append(" text-decoration=\"underline\"");
        }
        if ((flags & 8) != 0) {
            text.append(" opacity=\"0.6\"");
        }
        text.append('>').append(glyph.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
                .append("</text>");
    }
}
