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

package org.egothor.savrita.terminal.adapter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.HostClipboard.Outcome;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Osc52Test {
    @Test
    void writesOneClipboardFrameBetweenRendererBatchesAndNeverQueries() throws IOException {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        Osc52 output = new Osc52(stream, () -> true);
        String text = "é e\u0301🙂中\t\n  \n";
        Supplier<Outcome> transfer = output.prepare(text);
        assertEquals(0, stream.size());
        stream.writeBytes("before".getBytes(StandardCharsets.US_ASCII));
        assertEquals(Outcome.TRANSMITTED, transfer.get());
        assertEquals(Outcome.UNAVAILABLE, transfer.get());
        stream.writeBytes("after".getBytes(StandardCharsets.US_ASCII));
        String encoded = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
        assertEquals("before\033]52;c;" + encoded + "\033\\after", stream.toString(StandardCharsets.US_ASCII));
        assertFalse(stream.toString(StandardCharsets.US_ASCII).contains("?"));
    }

    @Test
    void rejectsMalformedTextAndOversizeUtf8BeforeAnyWrite() {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        Osc52 output = new Osc52(stream, () -> true);
        assertEquals(Outcome.NO_SELECTION, output.prepare("").get());
        for (String invalid : java.util.List.of("a\033]52;c;?", "a\007", "\ud800", "\udc00",
                "a".repeat(65_537), "é".repeat(32_769))) {
            assertEquals(Outcome.REJECTED, output.prepare(invalid).get());
        }
        assertEquals(0, stream.size());
        assertEquals(Outcome.TRANSMITTED, output.prepare("é".repeat(32_768)).get());
        assertEquals(87_393, stream.size());
        assertEquals(Outcome.TRANSMITTED, output.prepare("x".repeat(65_536)).get());
        assertEquals(2 * 87_393, stream.size());
    }

    @Test
    void refusesForeignThreadsAndRetiredLeases() throws InterruptedException {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        AtomicBoolean active = new AtomicBoolean(true);
        Osc52 output = new Osc52(stream, active::get);
        AtomicReference<Outcome> result = new AtomicReference<>();
        Supplier<Outcome> transfer = output.prepare("text");
        Thread.ofVirtual().start(() -> result.set(transfer.get())).join();
        assertEquals(Outcome.UNAVAILABLE, result.get());
        Supplier<Outcome> retired = output.prepare("text");
        active.set(false);
        assertEquals(Outcome.UNAVAILABLE, retired.get());
        assertEquals(0, stream.size());
    }

    @Test
    void aFailedFlushIsAmbiguousAndNeverRetried() {
        ByteArrayOutputStream stream = new ByteArrayOutputStream() {
            @Override public void flush() throws IOException {
                throw new IOException("closed");
            }
        };
        Supplier<Outcome> transfer = new Osc52(stream, () -> true).prepare("a");
        assertEquals(Outcome.UNKNOWN, transfer.get());
        assertEquals(Outcome.UNAVAILABLE, transfer.get());
        assertEquals("\033]52;c;YQ==\033\\", stream.toString(StandardCharsets.US_ASCII));
    }

    @Test
    void aPartialWriteIsAmbiguousAndNeverRetried() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (OutputStream output = new OutputStream() {
            @Override public void write(int unit) throws IOException {
                if (bytes.size() == 3) {
                    throw new IOException("stopped");
                }
                bytes.write(unit);
            }
        }) {
            Supplier<Outcome> transfer = new Osc52(output, () -> true).prepare("a");
            assertEquals(Outcome.UNKNOWN, transfer.get());
            assertEquals(Outcome.UNAVAILABLE, transfer.get());
        }
        assertEquals(3, bytes.size());
    }

    @Test
    void ordinaryScreensDoNotExposeAControlChannel() throws IOException {
        try (Screen.Timed screen = new Screen.Timed() {
            @Override public Profile profile() { return new Profile(80, 24, false); }
            @Override public Input read() { throw new AssertionError(); }
            @Override public Input poll(int timeoutMillis) { throw new AssertionError(); }
            @Override public void write(Frame.Run run) { throw new AssertionError(); }
            @Override public void flush() { throw new AssertionError(); }
            @Override public void close() {}
        }) {
            assertEquals(Outcome.UNAVAILABLE, Osc52.prepare(screen, "hello").get());
            assertEquals(Outcome.UNAVAILABLE, Osc52.prepare(null, "hello").get());
        }
    }
}
