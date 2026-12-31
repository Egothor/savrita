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

import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.ui.RichText.Builder;
import org.egothor.savrita.ui.RichText.Kind;

/**
 * Pure parser for a bounded, line-oriented Markdown subset. Recognizes
 * headings, lists, quotes, rules, fences and simple pipe tables. Inline
 * markup uses stars, single backticks and bracketed labels. It never follows
 * or interprets a destination, executes content or reads external resources.
 */
public final class Markdown {
    private static final String ESCAPABLE = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";
    private static final String FENCE = "```";
    private final Builder output = RichText.builder();
    private final String[] lines;

    private Markdown(String source) {
        if (source.chars().filter(c -> c == '\n').count() >= RichText.MAX_ELEMENTS) {
            throw new IllegalArgumentException("Too many Markdown lines");
        }
        lines = source.split("\n", -1);
        for (String line : lines) {
            if (line.length() > RichText.MAX_LINE) {
                throw new IllegalArgumentException("Markdown line too long");
            }
        }
    }

    /**
     * Parses a complete document, preserving literal line breaks and tabs.
     * Unsupported markup can remain literal. Errors contain no source text.
     *
     * @param source text with LF or CRLF line breaks, up to 1,048,576 UTF-16 units
     * @return immutable document with logical text and semantic intervals
     * @throws IllegalArgumentException for null, invalid Unicode, controls,
     *         mixed or bare CR breaks, split clusters or capacity violations
     */
    public static RichText parse(String source) {
        if (source == null || source.length() > RichText.MAX_UNITS) {
            throw new IllegalArgumentException("Markdown capacity");
        }
        String normalized = source.replace("\r\n", "\n");
        int pairs = source.length() - normalized.length();
        if (pairs > 0 && pairs != normalized.chars().filter(c -> c == '\n').count()) {
            throw new IllegalArgumentException("Mixed Markdown line breaks");
        }
        RichText.validate(normalized);
        Markdown parser = new Markdown(normalized);
        parser.blocks();
        return parser.output.build(source.length());
    }

    private void blocks() {
        int row = 0;
        while (row < lines.length) {
            String line = lines[row];
            if (line.startsWith(FENCE) && line.substring(3).chars().allMatch(c ->
                    Character.isLetterOrDigit(c) || c == '-' || c == '_')) {
                row = fence(row);
            } else if (line.startsWith("|") && row + 1 < lines.length) {
                row = table(row);
            } else {
                block(line);
                row++;
            }
        }
    }

    private int fence(int row) {
        int end = row + 1;
        while (end < lines.length && !FENCE.equals(lines[end])) {
            end++;
        }
        if (end == lines.length) {
            // An unterminated fence remains visible, including the opening line.
            for (int i = row; i < end; i++) {
                output.paragraph(lines[i]);
            }
            return end;
        }
        StringBuilder code = new StringBuilder();
        for (int i = row + 1; i < end; i++) {
            if (i > row + 1) {
                code.append('\n');
            }
            code.append(lines[i]);
        }
        output.block(Kind.FENCE, 0, code.toString());
        return end + 1;
    }

    private static List<String> cells(String line) {
        if (!line.startsWith("|") || !line.endsWith("|") || line.length() < 3) {
            return List.of();
        }
        ArrayList<String> cells = new ArrayList<>();
        int start = 1;
        int i = 1;
        while (i < line.length()) {
            if (escaped(line, i)) {
                i++;
            } else if (line.charAt(i) == '|') {
                String cell = line.substring(start, i).strip();
                if (cell.isEmpty() || cells.size() == 16) {
                    return List.of();
                }
                cells.add(cell);
                start = i + 1;
            }
            i++;
        }
        return start == line.length() && cells.size() >= 2 ? cells : List.of();
    }

    private int table(int row) {
        List<String> header = cells(lines[row]);
        List<String> separator = cells(lines[row + 1]);
        if (header.isEmpty() || header.size() != separator.size()
                || separator.stream().anyMatch(cell -> cell.length() < 3 || cell.chars().anyMatch(c -> c != '-'))) {
            block(lines[row]);
            return row + 1;
        }
        tableRow(header);
        int next = row + 2;
        while (next < lines.length) {
            List<String> body = cells(lines[next]);
            if (body.size() != header.size()) {
                break;
            }
            tableRow(body);
            next++;
        }
        return next;
    }

    private void tableRow(List<String> cells) {
        output.literal("", true);
        int start = output.position();
        for (String cell : cells) {
            if (output.position() > start) {
                output.literal(" | ", false);
            }
            inline(cell, 1);
        }
        output.mark(Kind.TABLE, cells.size(), start);
    }

    private void block(String line) {
        int depth = 0;
        while (line.startsWith("> ", depth * 2)) {
            depth++;
            if (depth >= RichText.MAX_DEPTH) {
                throw new IllegalArgumentException("Markdown nesting");
            }
        }
        String content = line.substring(depth * 2);
        output.literal("", true);
        int start = output.position();
        int level = heading(content);
        Kind kind = Kind.PARAGRAPH;
        if (level > 0) {
            kind = Kind.HEADING;
            content = content.substring(level + 1);
        } else if ("---".equals(content)) {
            kind = Kind.RULE;
        } else if (content.startsWith("- ") || content.startsWith("* ")) {
            kind = Kind.UNORDERED;
            output.literal(content.substring(0, 2), false);
            content = content.substring(2);
        } else if (ordered(content)) {
            kind = Kind.ORDERED;
        }
        inline(content, depth + 1);
        output.mark(kind, level, start);
        for (int i = 0; i < depth; i++) {
            output.mark(Kind.QUOTE, 0, start);
        }
    }

    private static int heading(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == '#') {
            count++;
        }
        return count <= 6 && count + 1 < line.length() && line.charAt(count) == ' ' ? count : 0;
    }

    private static boolean ordered(String line) {
        int digits = 0;
        while (digits < line.length() && line.charAt(digits) >= '0' && line.charAt(digits) <= '9') {
            digits++;
        }
        return digits > 0 && digits <= 9 && line.startsWith(". ", digits);
    }

    private static boolean escaped(String text, int at) {
        return text.charAt(at) == '\\' && at + 1 < text.length() && ESCAPABLE.indexOf(text.charAt(at + 1)) >= 0;
    }

    private void inline(String text, int depth) {
        if (depth > RichText.MAX_DEPTH) {
            throw new IllegalArgumentException("Markdown nesting");
        }
        int start = 0;
        int cursor = 0;
        while (cursor < text.length()) {
            char marker = text.charAt(cursor);
            if (escaped(text, cursor)) {
                output.literal(text.substring(start, cursor), false);
                cursor++;
                start = cursor;
                cursor++;
            } else if (marker == '`' || marker == '*' || marker == '[') {
                output.literal(text.substring(start, cursor), false);
                cursor = marker == '[' ? link(text, cursor) : styled(text, cursor, depth);
                start = cursor;
            } else {
                cursor++;
            }
        }
        output.literal(text.substring(start), false);
    }

    private int styled(String text, int at, int depth) {
        boolean code = text.charAt(at) == '`';
        int length = run(text, at);
        if (length > (code ? 1 : 2)) {
            output.literal(text.substring(at, at + length), false);
            return at + length;
        }
        String token = text.substring(at, at + length);
        int end = close(text, at + length, token);
        if (end <= at + length) {
            output.literal(token, false);
            return at + length;
        }
        String body = text.substring(at + length, end);
        if (code) {
            output.inline(Kind.CODE, body);
        } else {
            int start = output.position();
            inline(body, depth + 1);
            output.mark(length == 2 ? Kind.STRONG : Kind.EMPHASIS, 0, start);
        }
        return end + length;
    }

    private static int run(String text, int at) {
        int end = at + 1;
        while (end < text.length() && text.charAt(end) == text.charAt(at)) {
            end++;
        }
        return end - at;
    }

    private static int close(String text, int from, String token) {
        if ("`".equals(token)) {
            return text.indexOf('`', from);
        }
        int i = from;
        while (i < text.length()) {
            if (escaped(text, i)) {
                i += 2;
            } else if (text.charAt(i) == '[') {
                i = linkEnd(text, i);
            } else if (text.charAt(i) == '`') {
                int end = text.indexOf('`', i + 1);
                i = end < 0 ? text.length() : end + 1;
            } else if (text.charAt(i) == '*') {
                int width = run(text, i);
                if (width == token.length()) {
                    return i;
                }
                i += width;
            } else {
                i++;
            }
        }
        return -1;
    }

    // Consume a malformed or nested group as a single literal rather than
    // accidentally activating a valid-looking link inside an unsupported one.
    private static int groupEnd(String text, int at, char closing) {
        int depth = 1;
        int i = at + 1;
        while (i < text.length()) {
            if (escaped(text, i)) {
                i += 2;
                continue;
            }
            if (text.charAt(i) == text.charAt(at)) {
                depth++;
                if (depth > RichText.MAX_DEPTH) {
                    throw new IllegalArgumentException("Markdown nesting");
                }
            } else if (text.charAt(i) == closing) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            i++;
        }
        return text.length();
    }

    private static int linkEnd(String text, int at) {
        int close = groupEnd(text, at, ']');
        if (!text.startsWith("](", close)) {
            return Math.min(close + 1, text.length());
        }
        return Math.min(groupEnd(text, close + 1, ')') + 1, text.length());
    }

    private int link(String text, int at) {
        int labelEnd = groupEnd(text, at, ']');
        int end = linkEnd(text, at);
        if (!text.startsWith("](", labelEnd) || text.charAt(end - 1) != ')'
                || groupEnd(text, labelEnd + 1, ')') == text.length()) {
            output.literal(text.substring(at, end), false);
            return end;
        }
        String label = text.substring(at + 1, labelEnd);
        String target = text.substring(labelEnd + 2, end - 1);
        if (at > 0 && text.charAt(at - 1) == '!' || label.isEmpty() || target.isEmpty()
                || label.indexOf('[') >= 0 || label.indexOf(']') >= 0 || label.indexOf('\\') >= 0
                || target.indexOf('(') >= 0 || target.indexOf(')') >= 0 || target.indexOf('\\') >= 0
                || target.codePoints()
                .anyMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp))) {
            output.literal(text.substring(at, end), false);
        } else {
            output.link(label, target);
        }
        return end;
    }
}
