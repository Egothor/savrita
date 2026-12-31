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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import org.egothor.savrita.render.Cells;

/**
 * Immutable, shareable rich document with logical UTF-16 offsets. Text contains
 * LF line separators, literal tabs and link labels. Styles and destinations are
 * separate from the text. The model contains no viewport or terminal commands.
 */
public final class RichText {
    /**
     * Maximum admitted UTF-16 units.
     */
    public static final int MAX_UNITS = 1_048_576;
    /**
     * Maximum semantic spans and, separately, logical lines.
     */
    public static final int MAX_ELEMENTS = 50_000;
    /**
     * Maximum simultaneous semantic nesting.
     */
    public static final int MAX_DEPTH = 16;
    /**
     * Maximum logical line length in UTF-16 units.
     */
    public static final int MAX_LINE = 16_384;

    /**
     * Semantic roles independent of the display profile.
     */
    public enum Kind {
        /**
         * Ordinary prose.
         */
        PARAGRAPH,
        /**
         * Heading with level one through six.
         */
        HEADING,
        /**
         * Strong emphasis.
         */
        STRONG,
        /**
         * Emphasis.
         */
        EMPHASIS,
        /**
         * Inline literal.
         */
        CODE,
        /**
         * Literal block.
         */
        FENCE,
        /**
         * Numbered item.
         */
        ORDERED,
        /**
         * Bulleted item.
         */
        UNORDERED,
        /**
         * Quoted content.
         */
        QUOTE,
        /**
         * Label with an opaque destination.
         */
        LINK,
        /**
         * Horizontal separator.
         */
        RULE,
        /**
         * Pipe-separated row.
         */
        TABLE
    }

    /**
     * A semantic interval. Offsets in a document lie on grapheme boundaries.
     * The start offset identifies a link within its document.
     *
     * @param start inclusive UTF-16 offset
     * @param end exclusive UTF-16 offset
     * @param kind semantic role
     * @param target opaque destination for a link, otherwise null
     * @param level heading level, table column count or zero
     */
    public record Span(int start, int end, Kind kind, String target, int level) {}

    private final String text;
    private final List<Span> spans;
    private final int units;
    private final TreeMap<Integer, Integer> styles = new TreeMap<>();
    private final TreeMap<Integer, Span> links = new TreeMap<>();

    private RichText(Builder builder, int sourceUnits) {
        text = builder.buffer.toString();
        units = Math.max(sourceUnits, text.length() + builder.targets);
        ArrayList<Span> ordered = new ArrayList<>(builder.spans);
        ordered.sort(Comparator.comparingInt(Span::start).thenComparing(
                Comparator.comparingInt(Span::end).reversed()).thenComparing(Span::kind));
        spans = List.copyOf(ordered);
        index();
    }

    // Index semantic boundaries once, independently of width and theme.
    private void index() {
        ArrayList<Span> ends = new ArrayList<>();
        int mask = 0;
        for (Span span : spans) {
            while (!ends.isEmpty() && ends.getLast().end <= span.start) {
                Span closed = ends.removeLast();
                mask = stylesOf(ends);
                styles.put(closed.end, mask);
            }
            if (ends.size() == MAX_DEPTH || !ends.isEmpty() && ends.getLast().end < span.end) {
                throw new IllegalArgumentException("Invalid rich nesting");
            }
            if (span.start == span.end) {
                continue;
            }
            if (span.kind == Kind.LINK) {
                links.put(span.start, span);
            }
            ends.add(span);
            mask |= 1 << span.kind.ordinal();
            styles.put(span.start, mask);
        }
        while (!ends.isEmpty()) {
            Span closed = ends.removeLast();
            mask = stylesOf(ends);
            styles.put(closed.end, mask);
        }
        Matcher cursor = Cells.clusters(text);
        int offset = 0;
        for (int end : styles.keySet()) {
            while (offset < end && cursor.find()) {
                offset = cursor.end();
            }
            if (offset != end) {
                throw new IllegalArgumentException("Split grapheme");
            }
        }
    }

    private static int stylesOf(List<Span> active) {
        int mask = 0;
        for (Span span : active) {
            mask |= 1 << span.kind.ordinal();
        }
        return mask;
    }

    int styleAt(int offset) {
        Map.Entry<Integer, Integer> entry = styles.floorEntry(offset);
        return entry == null ? 0 : entry.getValue();
    }

    Span linkAt(int offset) {
        Map.Entry<Integer, Span> entry = links.floorEntry(offset);
        return entry != null && offset < entry.getValue().end ? entry.getValue() : null;
    }

    static void validate(String value) {
        if (value == null || value.length() > MAX_UNITS || value.codePoints().anyMatch(cp ->
                cp >= 0xd800 && cp <= 0xdfff || Character.isISOControl(cp) && cp != '\n' && cp != '\t'
                || cp >= 0x202a && cp <= 0x202e || cp >= 0x2066 && cp <= 0x2069
                || cp == 0x200e || cp == 0x200f || cp == 0x061c)) {
            throw new IllegalArgumentException("Invalid rich text");
        }
    }

    /**
     * Returns the logical reading order, independent of wrapping.
     *
     * @return immutable text including explicit line separators
     */
    public String text() {
        return text;
    }

    /**
     * Returns the semantic intervals in start order, longest first on ties.
     * Coincident intervals follow the declaration order of their roles.
     *
     * @return immutable list of spans
     */
    public List<Span> spans() {
        return spans;
    }

    /**
     * Returns the admission charge for a registry.
     *
     * @return larger of input length and text plus destination lengths in UTF-16 units
     */
    public int units() {
        return units;
    }

    /**
     * Starts a programmatic document.
     *
     * @return new empty builder for single-threaded use
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Constructs blocks and inline runs without interpreting markup.
     * Each block starts a logical line. Inline runs extend the current line.
     * A rejected append leaves the previous content intact.
     */
    public static final class Builder {
        private final StringBuilder buffer = new StringBuilder();
        private final List<Span> spans = new ArrayList<>();
        private int targets;
        private int lines = 1;
        private int column;
        private boolean started;

        private Builder() {}

        /**
         * Adds a paragraph with literal content.
         *
         * @param value paragraph text, possibly empty
         * @return this builder
         * @throws IllegalArgumentException for invalid content or excessive size
         */
        public Builder paragraph(String value) {
            return block(Kind.PARAGRAPH, 0, value);
        }

        /**
         * Adds a heading with literal content.
         *
         * @param level heading level from one through six
         * @param value heading text
         * @return this builder
         * @throws IllegalArgumentException for invalid level, content or size
         */
        public Builder heading(int level, String value) {
            return block(Kind.HEADING, level, value);
        }

        /**
         * Adds a block with its literal reading text, including any list markers.
         * Table rows use separated cells with {@code  | } between them.
         *
         * @param kind paragraph, heading, quote, list item, fence, rule or table
         * @param level heading level 1–6, table column count 2–16, otherwise zero
         * @param value literal text with LF breaks allowed in paragraphs and fences
         * @return this builder
         * @throws IllegalArgumentException for invalid block, content or size
         */
        public Builder block(Kind kind, int level, String value) {
            validate(value);
            if (kind == null || kind == Kind.LINK || kind == Kind.STRONG || kind == Kind.EMPHASIS
                    || kind == Kind.CODE || kind != Kind.FENCE && kind != Kind.PARAGRAPH
                    && value.indexOf('\n') >= 0 || kind == Kind.HEADING && (level < 1 || level > 6)
                    || kind == Kind.TABLE && (level < 2 || level > 16)
                    || kind != Kind.HEADING && kind != Kind.TABLE && level != 0) {
                throw new IllegalArgumentException("Invalid rich block");
            }
            add(kind, level, value, null, true);
            return this;
        }

        /**
         * Appends a styled literal run to the current line.
         *
         * @param kind strong, emphasis or code
         * @param value nonempty single-line text
         * @return this builder
         * @throws IllegalArgumentException for invalid style, content or size
         */
        public Builder inline(Kind kind, String value) {
            if (kind != Kind.STRONG && kind != Kind.EMPHASIS && kind != Kind.CODE) {
                throw new IllegalArgumentException("Invalid inline style");
            }
            add(kind, 0, value, null, false);
            return this;
        }

        /**
         * Appends a link to the current line. Destinations are inert application data.
         *
         * @param label nonempty single-line text
         * @param target nonempty destination without whitespace, up to 256 UTF-16 units
         * @return this builder
         * @throws IllegalArgumentException for invalid label, destination or size
         */
        public Builder link(String label, String target) {
            validate(target);
            if (target.isEmpty() || target.length() > 256 || target.codePoints()
                    .anyMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp))) {
                throw new IllegalArgumentException("Invalid link");
            }
            add(Kind.LINK, 0, label, target, false);
            return this;
        }

        private void add(Kind kind, int level, String value, String target, boolean block) {
            validate(value);
            if (kind != null && !block && (value.isEmpty() || value.indexOf('\n') >= 0)) {
                throw new IllegalArgumentException("Invalid inline text");
            }
            int separator = block && started ? 1 : 0;
            int destination = target == null ? 0 : target.length();
            if (buffer.length() + targets + value.length() + separator + destination > MAX_UNITS
                    || kind != null && spans.size() == MAX_ELEMENTS) {
                throw new IllegalArgumentException("Rich capacity");
            }
            int width = separator == 1 ? 0 : column;
            int rows = lines + separator;
            for (int i = 0; i < value.length(); i++) {
                if (value.charAt(i) == '\n') {
                    rows++;
                    width = 0;
                } else {
                    width++;
                }
                if (width > MAX_LINE) {
                    throw new IllegalArgumentException("Rich line too long");
                }
            }
            if (rows > MAX_ELEMENTS) {
                throw new IllegalArgumentException("Too many rich lines");
            }
            if (separator == 1) {
                buffer.append('\n');
            }
            int start = buffer.length();
            buffer.append(value);
            if (kind != null) {
                spans.add(new Span(start, buffer.length(), kind, target, level));
            }
            targets += destination;
            lines = rows;
            column = width;
            started = true;
        }

        void literal(String value, boolean block) {
            add(null, 0, value, null, block);
        }

        int position() {
            return buffer.length();
        }

        void mark(Kind kind, int level, int start) {
            if (spans.size() == MAX_ELEMENTS) {
                throw new IllegalArgumentException("Rich capacity");
            }
            spans.add(new Span(start, position(), kind, null, level));
        }

        /**
         * Takes an immutable snapshot. The builder remains usable.
         *
         * @return independent document
         * @throws IllegalArgumentException if a run boundary splits a grapheme
         */
        public RichText build() {
            return new RichText(this, 0);
        }

        RichText build(int sourceUnits) {
            return new RichText(this, sourceUnits);
        }
    }
}
