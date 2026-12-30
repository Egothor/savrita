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
import java.util.Objects;
import java.util.Set;

/**
 * Supplies semantic highlights for one line of text.
 * Implementations run on the UI owner thread and must be prompt and side-effect free.
 */
@FunctionalInterface
public interface SyntaxHighlighter {
    /**
     * Semantic highlight roles resolved by the active theme.
     * Each role identifies a token category within a single input line.
     */
    enum Kind {
        /**
         * Applies the {@code syntaxKeyword} theme role to a keyword.
         * Use this role for reserved words in the highlighted language.
         */
        KEYWORD("syntaxKeyword"),
        /**
         * Applies the {@code syntaxString} theme role to a quoted literal.
         * The span can include the opening and closing delimiters.
         */
        STRING("syntaxString"),
        /**
         * Applies the {@code syntaxNumber} theme role to a number.
         * The span covers the numeric token within the visible line.
         */
        NUMBER("syntaxNumber"),
        /**
         * Applies the {@code syntaxComment} theme role to a comment.
         * The span can extend to the end of the line.
         */
        COMMENT("syntaxComment");

        final String role;

        Kind(String role) {
            this.role = role;
        }
    }

    /**
     * A half-open interval of UTF-16 offsets on grapheme boundaries.
     *
     * @param start inclusive first offset
     * @param end exclusive last offset
     * @param kind semantic role
     */
    record Span(int start, int end, Kind kind) {
        /**
         * Validates a nonempty interval.
         *
         * @throws IllegalArgumentException for negative or unordered offsets
         * @throws NullPointerException for a null role
         */
        public Span {
            if (start < 0 || end <= start) {
                throw new IllegalArgumentException("Invalid highlight range");
            }
            Objects.requireNonNull(kind);
        }
    }

    /**
     * Finds semantic spans. Unmarked text retains the surface style.
     * Paragraph supplies wrapped display lines. Ordinary documents supply
     * complete logical lines with original tabs, up to 16,384 UTF-16 units.
     * Return a stable list for the duration of the paint. Documents ignore
     * malformed results and runtime failures for the affected line.
     *
     * @param line one line without a line separator
     * @return non-null ordered, non-overlapping spans within the line,
     *         at most one per UTF-16 unit, or an empty list
     */
    List<Span> highlight(String line);

    /**
     * Creates a line-local Java highlighter for keywords, decimal integers,
     * quoted literals and line comments. State does not cross calls.
     *
     * @return reusable highlighter
     */
    static SyntaxHighlighter javaLines() {
        Set<String> keywords = Set.of("abstract", "assert", "boolean", "break", "byte", "case", "catch",
                "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends",
                "false", "final", "finally", "float", "for", "if", "implements", "import", "instanceof",
                "int", "interface", "long", "native", "new", "null", "package", "private", "protected",
                "public", "record", "return", "short", "static", "strictfp", "super", "switch", "synchronized",
                "this", "throw", "throws", "transient", "true", "try", "void", "volatile", "while");
        return line -> {
            List<Span> spans = new ArrayList<>();
            int offset = 0;
            while (offset < line.length()) {
                int start = offset;
                int ch = line.codePointAt(offset);
                offset += Character.charCount(ch);
                if (ch == '/' && offset < line.length() && line.charAt(offset) == '/') {
                    spans.add(new Span(start, line.length(), Kind.COMMENT));
                    break;
                }
                if (ch == '"' || ch == '\'') {
                    while (offset < line.length()) {
                        char current = line.charAt(offset++);
                        if (current == ch) {
                            break;
                        }
                        if (current == '\\' && offset < line.length()) {
                            offset++;
                        }
                    }
                    spans.add(new Span(start, offset, Kind.STRING));
                } else if (Character.isJavaIdentifierPart(ch)) {
                    while (offset < line.length() && Character.isJavaIdentifierPart(line.codePointAt(offset))) {
                        offset += Character.charCount(line.codePointAt(offset));
                    }
                    String word = line.substring(start, offset);
                    if (keywords.contains(word)) {
                        spans.add(new Span(start, offset, Kind.KEYWORD));
                    } else if (word.chars().allMatch(c -> c >= '0' && c <= '9')) {
                        spans.add(new Span(start, offset, Kind.NUMBER));
                    }
                }
            }
            return List.copyOf(spans);
        };
    }
}
