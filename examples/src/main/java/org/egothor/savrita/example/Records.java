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

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources.Problem;

/**
 * One generated data set shared by local reads and the loopback service.
 * The wire format uses ASCII fields with | separators and LF records. The
 * adapter accepts at most 16 rows, 48 characters per field and 1024 body bytes.
 */
final class Records implements PageSource {
    enum Kind { TABLE, LIST, TREE }

    private static final long COUNT = 10_000_000;
    private static final int LIMIT = 16;
    private static final int FIELD = 48;
    private final Kind kind;
    private final Loopback http;

    Records(Kind kind, Loopback http) {
        this.kind = kind;
        this.http = http;
    }

    /**
     * Reports the navigation supported by the selected fixture.
     *
     * @return indexed navigation for tables or cursor navigation for lists and trees
     */
    @Override
    public Capabilities capabilities() {
        boolean indexed = kind == Kind.TABLE;
        return new Capabilities(indexed, indexed, !indexed, true, true, true);
    }

    /**
     * Loads one bounded page locally or through the configured loopback server.
     *
     * @param request query, parent, offset or cursor and a limit of 1 to 16 entries
     * @param context deadline and cancellation state for the request
     * @return completed work containing the page
     * @throws Failure if the request, transport or response fails validation
     */
    @Override
    public Work<Page> load(Request request, Context context) throws Exception {
        check(kind, request);
        Page page;
        if (http == null) {
            page = generate(kind, request);
        } else {
            String path = "/pages/" + kind + "/" + request.query() + "/" + field(request.parent())
                    + "/" + request.offset() + "/" + field(request.cursor()) + "/" + request.limit();
            page = decode(http.request(path, context), request.limit());
        }
        return Work.direct(CompletableFuture.completedFuture(page));
    }

    private static String field(String value) {
        return value == null ? "-" : value;
    }

    private static String nullable(String value) {
        return value.equals("-") ? null : value;
    }

    static boolean validKey(String key) {
        return key != null && key.length() <= FIELD && key.matches("R[0-9]{1,8}(\\.[0-9]{1,2})*");
    }

    /**
     * Checks the entire record path against the active filter.
     *
     * @param query fixture filter, including {@code empty} and {@code even}
     * @param key record path or null for the root
     * @return true for the root or a path whose components all pass the filter
     */
    static boolean included(String query, String key) {
        if (key == null) {
            return true;
        }
        if (query.equals("empty")) {
            return false;
        }
        if (query.equals("even")) {
            for (int i = 1; i < key.length(); i++) {
                if ((i + 1 == key.length() || key.charAt(i + 1) == '.') && (key.charAt(i) - '0') % 2 != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void check(Kind kind, Request request) throws Failure {
        String parent = request.parent();
        String cursor = request.cursor();
        if (request.limit() < 1 || request.limit() > LIMIT || request.offset() < 0
                || (parent != null && (kind != Kind.TREE || !validKey(parent)
                        || parent.length() > FIELD - 3))
                || (kind == Kind.TABLE ? cursor != null : request.offset() != 0)
                || (cursor != null && (cursor.length() > 9 || !cursor.matches("p[0-9]{1,8}")))) {
            throw new Failure(Problem.INVALID_REQUEST);
        }
        switch (request.query()) {
            case "all", "empty", "even", "reverse" -> { }
            default -> throw new Failure(Problem.INVALID_REQUEST);
        }
    }

    private static Page generate(Kind kind, Request request) throws Failure {
        String parent = request.parent();
        boolean even = request.query().equals("even");
        boolean reverse = request.query().equals("reverse");
        long count = parent == null ? COUNT : 64;
        if (even) {
            count /= 2;
        }
        if (request.query().equals("empty")) {
            count = 0;
        }
        long start = request.cursor() == null ? request.offset() : Long.parseLong(request.cursor().substring(1));
        if (start > count) {
            throw new Failure(Problem.INVALID_REQUEST);
        }
        int length = (int) Math.min(count - start, request.limit());
        ArrayList<PageSource.Entry> entries = new ArrayList<>(length);
        for (int i = 0; i < length; i++) {
            long index = start + i;
            long number = even ? 2 * index : reverse ? count - 1 - index : index;
            String key = parent == null ? "R" + number : parent + "." + number;
            entries.add(new Entry(key, List.of(key, "Item " + number, parent == null ? "Root" : "Child")));
        }
        if (kind == Kind.TABLE) {
            return new Page(entries, OptionalLong.of(count), null, null);
        }
        String next = start + length < count ? "p" + (start + length) : null;
        String previous = start > 0 ? "p" + Math.max(0, start - request.limit()) : null;
        return new Page(entries, OptionalLong.empty(), next, previous);
    }

    /**
     * Validates a page request and serializes the result for the loopback fixture.
     *
     * @param path slash-separated request path of at most 128 UTF-16 units
     * @return page header and entry rows separated by line feeds
     * @throws Failure if the path or page request is invalid
     */
    static String respond(String path) throws Failure {
        if (path.length() > 128) {
            throw new Failure(Problem.INVALID_REQUEST);
        }
        String[] parts = path.split("/", -1);
        if (parts.length != 8) {
            throw new Failure(Problem.INVALID_REQUEST);
        }
        try {
            Kind kind = Kind.valueOf(parts[2]);
            PageSource.Request request = new Request(parts[3], nullable(parts[4]), Long.parseLong(parts[5]),
                    nullable(parts[6]), Integer.parseInt(parts[7]));
            check(kind, request);
            Page page = generate(kind, request);
            StringBuilder wire = new StringBuilder();
            wire.append(page.total().isPresent() ? page.total().getAsLong() : "-")
                    .append('|').append(field(page.next())).append('|').append(field(page.previous())).append('\n');
            for (PageSource.Entry entry : page.entries()) {
                wire.append(entry.key()).append('|').append(entry.cells().get(1))
                        .append('|').append(entry.cells().get(2)).append('\n');
            }
            return wire.toString();
        } catch (IllegalArgumentException invalid) {
            throw new Failure(Problem.INVALID_REQUEST, invalid);
        }
    }

    /**
     * Decodes a bounded response into an immutable page.
     *
     * @param wire page header and entry rows, limited to 1024 characters
     * @param limit maximum accepted entries from 1 through 16
     * @return decoded page with its total or navigation cursors
     * @throws Failure if the data is malformed or exceeds the requested limit
     */
    static Page decode(String wire, int limit) throws Failure {
        if (wire.length() > Loopback.BODY_LIMIT || limit < 1 || limit > LIMIT) {
            throw new Failure(Problem.INVALID_RESPONSE);
        }
        int end = wire.indexOf('\n');
        String[] header = fields(wire, 0, end);
        OptionalLong total;
        try {
            total = header[0].equals("-") ? OptionalLong.empty() : OptionalLong.of(Long.parseLong(header[0]));
        } catch (NumberFormatException invalid) {
            throw new Failure(Problem.INVALID_RESPONSE, invalid);
        }
        ArrayList<PageSource.Entry> entries = new ArrayList<>(limit);
        while (end + 1 < wire.length()) {
            if (entries.size() == limit) {
                throw new Failure(Problem.INVALID_RESPONSE);
            }
            int start = end + 1;
            end = wire.indexOf('\n', start);
            String[] cells = fields(wire, start, end);
            if (!validKey(cells[0]) || !cells[1].matches("Item [0-9]{1,8}")
                    || !(cells[2].equals("Root") || cells[2].equals("Child"))) {
                throw new Failure(Problem.INVALID_RESPONSE);
            }
            entries.add(new Entry(cells[0], List.of(cells)));
        }
        return new Page(entries, total, nullable(header[1]), nullable(header[2]));
    }

    private static String[] fields(String wire, int start, int end) throws Failure {
        if (end < start || end - start > 3 * FIELD + 2) {
            throw new Failure(Problem.INVALID_RESPONSE);
        }
        String[] cells = wire.substring(start, end).split("\\|", -1);
        if (cells.length != 3) {
            throw new Failure(Problem.INVALID_RESPONSE);
        }
        for (String value : cells) {
            if (value.isEmpty() || value.length() > FIELD) {
                throw new Failure(Problem.INVALID_RESPONSE);
            }
        }
        return cells;
    }
}
