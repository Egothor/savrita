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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.HostClipboard.Outcome;

/**
 * Stages a single write-only OSC 52 command for an authorized JLine lease.
 * Encoding runs on the resource worker. Only the owner of the active lease
 * can write the prepared command among normal renderer output batches.
 */
final class Osc52 {
    private static final int LIMIT = 65_536;
    private final Thread owner = Thread.currentThread();
    private final OutputStream stream;
    private final BooleanSupplier active;

    Osc52(OutputStream stream, BooleanSupplier active) {
        this.stream = stream;
        this.active = active;
    }

    /**
     * Prepares a one-shot transfer without accessing terminal output on the worker.
     * Terminal support and authorization are the caller's responsibility.
     *
     * @param screen the candidate terminal lease
     * @param text logical text from the current selection
     * @return owner-thread operation reporting transmission or a bounded failure
     */
    static Supplier<Outcome> prepare(Screen.Timed screen, String text) {
        Osc52 endpoint = JLineBackend.osc52(screen);
        return endpoint == null ? () -> Outcome.UNAVAILABLE : endpoint.prepare(text);
    }

    Supplier<Outcome> prepare(String text) {
        if (text.isEmpty()) {
            return () -> Outcome.NO_SELECTION;
        }
        if (text.length() > LIMIT || text.codePoints().anyMatch(unit ->
                unit >= Character.MIN_SURROGATE && unit <= Character.MAX_SURROGATE
                        || Character.isISOControl(unit) && unit != '\n' && unit != '\t')) {
            return () -> Outcome.REJECTED;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > LIMIT) {
            return () -> Outcome.REJECTED;
        }
        // The fixed wrapper and padded alphabet bound the complete frame to 87,393 bytes.
        String frame = "\033]52;c;" + Base64.getEncoder().encodeToString(bytes) + "\033\\";
        AtomicReference<byte[]> pending = new AtomicReference<>(frame.getBytes(StandardCharsets.US_ASCII));
        return () -> transmit(pending.getAndSet(null));
    }

    private Outcome transmit(byte[] frame) {
        if (frame == null) {
            return Outcome.UNAVAILABLE;
        }
        try {
            if (Thread.currentThread() != owner || !active.getAsBoolean()) {
                return Outcome.UNAVAILABLE;
            }
            stream.write(frame);
            stream.flush();
            return Outcome.TRANSMITTED;
        } catch (IOException | RuntimeException failure) {
            // A partial write or failed flush cannot establish whether the terminal accepted the frame.
            return Outcome.UNKNOWN;
        } finally {
            Arrays.fill(frame, (byte) 0);
        }
    }
}
