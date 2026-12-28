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

package org.egothor.savrita.example;

import static org.junit.jupiter.api.Assertions.*;

import java.util.OptionalLong;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Source;
import org.junit.jupiter.api.Test;

class RecordsTest {
    @Test
    void filtersExcludeOnlyKeysKnownToBeAbsent() {
        assertTrue(Records.included("reverse", "R1.3"));
        assertTrue(Records.included("even", "R12.2"));
        assertFalse(Records.included("even", "R1.2"));
        assertFalse(Records.included("even", "R12.3"));
        assertFalse(Records.included("empty", "R0"));
    }

    @Test
    void generatedPagesUseDirectOffsetsAndBoundedChildren() throws Exception {
        Records table = new Records(Records.Kind.TABLE, null);
        assertTrue(table.capabilities().indexed());
        assertTrue(table.capabilities().knownTotal());
        PageSource.Request end = new PageSource.Request("all", null, 9_999_999, null, 16);
        PageSource.Page page = table.load(end, null).result().toCompletableFuture().join();
        assertEquals(OptionalLong.of(10_000_000), page.total());
        assertEquals(1, page.entries().size());
        assertEquals("R9999999", page.entries().getFirst().key());
        assertNull(page.next());

        Records tree = new Records(Records.Kind.TREE, null);
        assertFalse(tree.capabilities().indexed());
        assertTrue(tree.capabilities().previous());
        PageSource.Request first = new PageSource.Request("all", "R9999999", 0, null, 16);
        PageSource.Page children = tree.load(first, null).result().toCompletableFuture().join();
        assertTrue(children.total().isEmpty());
        assertEquals(16, children.entries().size());
        assertEquals("R9999999.0", children.entries().getFirst().key());
        assertNotNull(children.next());
        PageSource.Request more = new PageSource.Request("all", first.parent(), 0, children.next(), 16);
        PageSource.Page next = tree.load(more, null).result().toCompletableFuture().join();
        assertEquals("R9999999.16", next.entries().getFirst().key());
        assertNotNull(next.previous());
        PageSource.Request back = new PageSource.Request("all", first.parent(), 0, next.previous(), 16);
        assertEquals(children, tree.load(back, null).result().toCompletableFuture().join());
    }

    @Test
    void rejectsUnsupportedQueriesOffsetsAndMalformedResponses() {
        Records table = new Records(Records.Kind.TABLE, null);
        for (PageSource.Request request : java.util.List.of(
                new PageSource.Request("all", "R0", 0, null, 16),
                new PageSource.Request("all", null, 10_000_001, null, 16),
                new PageSource.Request("all", null, 0, "p16", 16),
                new PageSource.Request("other", null, 0, null, 16))) {
            assertThrows(Source.Failure.class, () -> table.load(request, null));
        }
        String header = "1|-|-\n";
        String row = "R1|Item 1|Root\n";
        assertThrows(Source.Failure.class, () -> Records.decode(header + row.repeat(2), 1));
        assertThrows(Source.Failure.class, () -> Records.decode(header + "R1|Item 1|Root", 1));
        assertThrows(Source.Failure.class, () -> Records.decode(header + "R1|Item 1|Root|Extra\n", 1));
        assertThrows(Source.Failure.class, () -> Records.decode(header + "R" + "1".repeat(48) + "|Item 1|Root\n", 1));
        assertThrows(Source.Failure.class, () -> Records.decode("x".repeat(1025), 1));
        assertThrows(Source.Failure.class, () -> Records.decode("bad|-|-\n", 1));
        assertThrows(Source.Failure.class, () -> Records.respond("/pages/TREE/all/R0/0/invalid/1"));
    }
}
