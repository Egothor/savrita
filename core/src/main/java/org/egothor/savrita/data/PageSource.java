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

package org.egothor.savrita.data;

import java.util.List;
import java.util.OptionalLong;

/**
 * Provides bounded pages of immutable rows for an indexed or cursor-based collection.
 * Capabilities are stable for the source lifetime.
 * Indexed requests use absolute zero-based offsets. Cursor requests start with a
 * null token and use only supplied continuations. Never expose tokens to presentation.
 * Adapters must bound bytes before decoding and release payloads on termination.
 */
public interface PageSource extends Source<PageSource.Request, PageSource.Page> {
    /**
     * Describes source navigation.
     *
     * @return immutable navigation and query capabilities
     */
    Capabilities capabilities();

    /**
     * Declares the navigation and query operations supported for the lifetime of a source.
     *
     * @param indexed supports direct seeking
     * @param knownTotal supplies a total on every response
     * @param previous supports backward cursor continuation
     * @param filter accepts application filter queries
     * @param sort accepts application sort queries
     * @param consistent guarantees a stable snapshot within a scope, query and parent
     */
    record Capabilities(boolean indexed, boolean knownTotal, boolean previous,
                        boolean filter, boolean sort, boolean consistent) {}

    /**
     * Identifies one page within a query and optional parent.
     *
     * @param query immutable application query, at most 128 UTF-16 units
     * @param parent parent key or null for root
     * @param offset absolute indexed offset, zero for cursor mode
     * @param cursor opaque continuation or null for start/indexed
     * @param limit maximum entries, 1–16
     */
    record Request(String query, String parent, long offset, String cursor, int limit) {
        /**
         * Creates a bounded request with an indexed offset or an opaque continuation.
         *
         * @param query application query of at most 128 UTF-16 units, possibly empty
         * @param parent parent key, or null for a top-level request
         * @param offset nonnegative row offset, zero for cursor requests
         * @param cursor continuation supplied by the source, or null to start or seek by offset
         * @param limit maximum row count, from 1 through 16
         * @throws IllegalArgumentException if the query is null or too long, a non-null key or token
         *         is empty or longer than 128 UTF-16 units, the limit is invalid, the offset plus
         *         limit overflows a long, or a cursor accompanies a nonzero offset
         */
        public Request {
            if (query == null || query.length() > 128 || !token(parent) || !token(cursor)
                    || limit < 1 || limit > 16 || offset < 0 || offset > Long.MAX_VALUE - limit
                    || cursor != null && offset != 0) {
                throw new IllegalArgumentException("Invalid page request");
            }
        }

        /**
         * Returns the offset and limit without exposing the query or continuation tokens.
         *
         * @return a diagnostic description suitable for logging
         */
        @Override public String toString() {
            return "Request[offset=" + offset + ", limit=" + limit + "]";
        }
    }

    /**
     * Associates a stable domain key with the display cells of one row.
     *
     * @param key stable domain identity, 1–128 UTF-16 units
     * @param cells one to eight display strings, each at most 256 UTF-16 units
     */
    record Entry(String key, List<String> cells) {
        /**
         * Copies the display cells into an immutable list.
         *
         * @param key stable domain key of 1 through 128 UTF-16 units
         * @param cells one to eight non-null strings, each at most 256 UTF-16 units
         * @throws IllegalArgumentException if the key or list is null or outside its size bounds,
         *         or a cell exceeds the text limit
         * @throws NullPointerException if an individual cell is null
         */
        public Entry {
            if (key == null || !token(key) || cells == null || cells.isEmpty() || cells.size() > 8) {
                throw new IllegalArgumentException("Invalid entry");
            }
            cells = List.copyOf(cells);
            for (String cell : cells) {
                if (cell.length() > 256) {
                    throw new IllegalArgumentException("Cell limit");
                }
            }
        }
    }

    /**
     * Indexed sources return the requested length except at the end. A short indexed
     * response ends forward navigation without implying an exact total. Cursor sources
     * may return short pages. Null continuations denote boundaries.
     *
     * @param entries up to 16 immutable rows
     * @param total exact row count for this query and parent, or empty if unknown
     * @param next opaque next token or null
     * @param previous opaque previous token or null
     */
    record Page(List<Entry> entries, OptionalLong total, String next, String previous) {
        /**
         * Copies the rows and preserves the source's navigation metadata.
         *
         * @param entries up to 16 non-null rows in display order
         * @param total exact count or an empty optional if the count is unknown
         * @param next forward continuation or null at the boundary
         * @param previous backward continuation or null at the boundary
         * @throws IllegalArgumentException if the row list or total is null, there are more than
         *         16 rows, or a non-null token is empty or longer than 128 UTF-16 units
         * @throws NullPointerException if a row is null
         */
        public Page {
            if (entries == null || entries.size() > 16 || total == null || !token(next) || !token(previous)) {
                throw new IllegalArgumentException("Invalid page");
            }
            entries = List.copyOf(entries);
        }

        /**
         * Returns the row count without exposing row contents or continuation tokens.
         *
         * @return a diagnostic description suitable for logging
         */
        @Override public String toString() {
            return "Page[count=" + entries.size() + "]";
        }
    }

    private static boolean token(String text) {
        return text == null || !text.isEmpty() && text.length() <= 128;
    }
}
