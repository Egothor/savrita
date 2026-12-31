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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.egothor.savrita.ui.RichText;
import org.egothor.savrita.ui.RichText.Kind;
import org.junit.jupiter.api.Test;

class RichTextTest {
    @Test
    void snapshotsPreserveLiteralTextAndTypedRanges() {
        RichText.Builder builder = RichText.builder().heading(2, "*title*").paragraph("See ")
                .link("guide", "topic").inline(Kind.STRONG, "!").inline(Kind.EMPHASIS, "a")
                .inline(Kind.CODE, "b");
        RichText first = builder.build();
        builder.block(Kind.FENCE, 0, "x\ny").block(Kind.QUOTE, 0, "words")
                .block(Kind.ORDERED, 0, "1. item").block(Kind.UNORDERED, 0, "- item")
                .block(Kind.TABLE, 2, "a | b").block(Kind.RULE, 0, "---");
        assertEquals("*title*\nSee guide!ab", first.text());
        assertEquals(first.text().length() + 5, first.units());
        assertEquals(List.of(Kind.HEADING, Kind.PARAGRAPH, Kind.LINK, Kind.STRONG, Kind.EMPHASIS, Kind.CODE),
                first.spans().stream().map(RichText.Span::kind).toList());
        assertEquals(new RichText.Span(12, 17, Kind.LINK, "topic", 0), first.spans().get(2));
        assertEquals(12, builder.build().spans().size());
        assertThrows(UnsupportedOperationException.class, () -> first.spans().clear());
    }

    @Test
    void invalidAppendsLeavePreviousSnapshotIntact() {
        RichText.Builder builder = RichText.builder().heading(6, "title");
        assertThrows(IllegalArgumentException.class, () -> builder.heading(7, "title"));
        assertThrows(IllegalArgumentException.class, () -> builder.heading(0, "title"));
        assertThrows(IllegalArgumentException.class, () -> builder.block(Kind.CODE, 0, "x"));
        assertThrows(IllegalArgumentException.class, () -> builder.inline(Kind.RULE, "x"));
        assertThrows(IllegalArgumentException.class, () -> builder.link("", "t"));
        assertThrows(IllegalArgumentException.class, () -> builder.link("a", "x y"));
        assertThrows(IllegalArgumentException.class, () -> builder.link("a", "x".repeat(257)));
        assertThrows(IllegalArgumentException.class, () -> builder.paragraph("\u001b"));
        assertEquals("title", builder.build().text());
    }

    @Test
    void rejectsGraphemeSplitsAtEitherLinkBoundary() {
        assertThrows(IllegalArgumentException.class, () -> RichText.builder().paragraph("a")
                .link("\u0301", "x").build());
        assertThrows(IllegalArgumentException.class, () -> RichText.builder().link("a", "x")
                .inline(Kind.CODE, "\u0301").build());
        assertEquals("a\u0301", RichText.builder().link("a\u0301", "x").build().text());
    }

    @Test
    void boundsLinesAndSemanticElements() {
        RichText.Builder builder = RichText.builder().paragraph("x".repeat(RichText.MAX_LINE));
        assertThrows(IllegalArgumentException.class, () -> builder.inline(Kind.CODE, "y"));
        assertThrows(IllegalArgumentException.class, () -> builder.paragraph("\n".repeat(RichText.MAX_ELEMENTS)));
        RichText.Builder runs = RichText.builder();
        for (int i = 0; i < RichText.MAX_LINE; i++) {
            runs.inline(Kind.STRONG, "x");
        }
        RichText.Builder blocks = RichText.builder();
        for (int i = 0; i < RichText.MAX_ELEMENTS; i++) {
            blocks.paragraph("x");
        }
        assertThrows(IllegalArgumentException.class, () -> blocks.link("y", "t"));
        assertEquals(RichText.MAX_ELEMENTS, blocks.build().spans().size());
        assertEquals(RichText.MAX_LINE, runs.build().text().length());
    }
}
