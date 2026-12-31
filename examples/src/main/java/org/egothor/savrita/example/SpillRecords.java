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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.SpillableObjectStore;
import org.egothor.savrita.data.SpillableRecordStore;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Virtual;

/**
 * Builds a sorted local report before entering the session. The table
 * subsequently requests only the pages that its viewport needs.
 */
public final class SpillRecords {
    private record Row(long identity, int units) {}

    private static final SpillableObjectStore.Codec<Row> CODEC = new SpillableObjectStore.Codec<>() {
        @Override
        public byte[] encode(Row row) {
            return ByteBuffer.allocate(12).putLong(row.identity()).putInt(row.units()).array();
        }

        @Override
        public Row decode(byte[] bytes) {
            ByteBuffer input = ByteBuffer.wrap(bytes);
            return new Row(input.getLong(), input.getInt());
        }
    };

    private SpillRecords() {}

    /**
     * Displays a report of synthetic measurements on a caller-supplied screen.
     * Call from the session owner before entering any other event loop.
     *
     * @param screen terminal screen owned and closed by the session
     * @param scratch trusted, absolute and normalized local directory
     * @throws IOException if storage or terminal I/O fails
     * @throws IllegalArgumentException if the scratch directory is missing or invalid
     */
    public static void run(Screen.Timed screen, Path scratch) throws IOException {
        SpillableObjectStore.Limits limits = new SpillableObjectStore.Limits(
                8 << 20, 4096, 2, 128, 32768, 32, 16L << 20, 4, 12);
        try (SpillableObjectStore store = new SpillableObjectStore(scratch, limits, () -> false);
             SpillableRecordStore<Row> rows = new SpillableRecordStore<>(store, CODEC)) {
            for (int i = 0; i < 10_000; i++) {
                rows.append(new Row(i, i % 101));
            }
            rows.seal();
            try (SpillableRecordStore<Row> sorted = rows.sorted(
                    Comparator.comparingInt(Row::units), () -> false, ignored -> {});
                 Resources data = new Resources("report")) {
                PageSource source = sorted.source(row -> new PageSource.Entry(Long.toString(row.identity()),
                        List.of(Long.toString(row.identity()), Integer.toString(row.units()))));
                Virtual table = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TABLE, 12, 8);
                try (Application app = Application.canvas(Node.leaf("report", table), "report")) {
                    app.run(screen, data);
                }
            }
        }
    }
}

