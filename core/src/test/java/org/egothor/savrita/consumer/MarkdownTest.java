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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.egothor.savrita.ui.Markdown;
import org.egothor.savrita.ui.RichText;
import org.egothor.savrita.ui.RichText.Kind;
import org.junit.jupiter.api.Test;

class MarkdownTest {
    @Test
    void projectsBlocksAndInlineMarkupIntoTheSameModel() {
        String source = "# Title\r\n\r\n**bold** and *soft* with `a*b` [go](topic)\r\n"
                + "> - item\r\n1. ordered\r\n---\r\n```java\r\n**literal**\r\n```";
        RichText parsed = Markdown.parse(source);
        assertEquals("Title\n\nbold and soft with a*b go\n- item\n1. ordered\n---\n**literal**", parsed.text());
        assertEquals(source.length(), parsed.units());
        assertEquals(List.of(Kind.HEADING, Kind.PARAGRAPH, Kind.PARAGRAPH, Kind.STRONG, Kind.EMPHASIS,
                Kind.CODE, Kind.LINK, Kind.UNORDERED, Kind.QUOTE, Kind.ORDERED, Kind.RULE, Kind.FENCE),
                parsed.spans().stream().map(RichText.Span::kind).toList());
        assertEquals(parsed.spans(), Markdown.parse(source).spans());
        assertEquals("topic", parsed.spans().get(6).target());
    }

    @Test
    void constrainedTablesRetainCellOrderAndMalformedRows() {
        RichText parsed = Markdown.parse("| A | B |\n| --- | --- |\n| x | y |\n| bad |");
        assertEquals("A | B\nx | y\n| bad |", parsed.text());
        assertEquals(2, parsed.spans().getFirst().level());
        assertEquals(Kind.TABLE, parsed.spans().get(1).kind());
        assertEquals("| a |\n| --- |", Markdown.parse("| a |\n| --- |").text());
    }

    @Test
    void escapesAndUnsupportedConstructsStayVisible() {
        assertEquals("*literal* [x] #", Markdown.parse("\\*literal\\* \\[x\\] \\#").text());
        for (String source : List.of("![image](https://example.invalid)", "unclosed *bold", "a [b](no end",
                "~~~\nraw\n~~~", "```\nunclosed", "<script>alert(1)</script>", "<b>raw</b>",
                "####### title", "[]()", "[link](has spaces)", "[link](abc(def))", "~~~", "\\x")) {
            assertEquals(source, Markdown.parse(source).text());
        }
    }

    @Test
    void nestedLinksAndAmbiguousDelimitersStayLiteral() {
        for (String source : List.of("[outer [inner](inside)](outside)", "***bold***",
                "``code``", "[a](x(*b*))", "![a [b](x)](y)")) {
            RichText parsed = Markdown.parse(source);
            assertEquals(source, parsed.text());
            assertEquals(1, parsed.spans().size());
        }
        assertEquals("a b c", Markdown.parse("**a *b* c**").text());
        assertEquals("x * y", Markdown.parse("*x [*](target) y*").text());
    }

    @Test
    void uriTargetsRemainOpaqueAndNeverBecomeVisibleMarkup() {
        for (String target : List.of("https://example.invalid", "file:///missing", "javascript:alert", "../x")) {
            RichText parsed = Markdown.parse("[open](" + target + ")");
            assertEquals("open", parsed.text());
            assertEquals(target, parsed.spans().getLast().target());
        }
    }

    @Test
    void rejectsControlsBinaryAndMalformedInputWithoutEchoingText() {
        for (String source : List.of("a\u0000", "\u001b]52;x", "\u009b", "\ud800", "\udc00", "a\rb",
                "a\r\nb\nc", "\u202e", "[label](\u0007)")) {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> Markdown.parse(source));
            assertTrue(error.getMessage().length() < 64);
        }
        assertThrows(IllegalArgumentException.class, () -> Markdown.parse(null));
    }

    @Test
    void enforcesSourceLineDepthAndElementCeilings() {
        String line = "x".repeat(RichText.MAX_LINE - 1) + "\n";
        String source = line.repeat(64);
        assertEquals(RichText.MAX_UNITS, Markdown.parse(source).units());
        assertThrows(IllegalArgumentException.class, () -> Markdown.parse(source + "a"));
        assertThrows(IllegalArgumentException.class, () -> Markdown.parse("a".repeat(RichText.MAX_LINE + 1)));
        assertEquals(16, Markdown.parse("> ".repeat(15) + "x").spans().size());
        assertThrows(IllegalArgumentException.class, () -> Markdown.parse("> ".repeat(16) + "x"));
        assertThrows(IllegalArgumentException.class, () -> Markdown.parse("*x* ".repeat(12500)
                + "\n" + "*x* ".repeat(12500) + "\n" + "*x* ".repeat(12500) + "\n" + "*x* ".repeat(12500)));
    }

    @Test
    void preservesEmptyAndTrailingLines() {
        assertEquals("", Markdown.parse("").text());
        assertEquals("a\n\nb\n", Markdown.parse("a\n\nb\n").text());
    }
}
