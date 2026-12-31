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

package org.egothor.savrita.graphics;

import org.egothor.savrita.graphics.Images.Usage;

/**
 * Shares a conservative widget and decode allowance across owners. This
 * includes views awaiting attachment and input held by an off-owner decoder.
 * Each owner also records its own usage for the public measurement API.
 */
final class Budget {
    private static final long LIMIT = 28L << 20;
    private static final ThreadLocal<Budget> OWNERS = ThreadLocal.withInitial(Budget::new);
    private static long total;
    private static long peak;
    private long bytes;
    private long highWater;
    private long conversions;

    static Budget current() {
        return OWNERS.get();
    }

    static synchronized long total() {
        return total;
    }

    static synchronized long peak() {
        return peak;
    }

    private static synchronized boolean admit(long size) {
        if (size < 0 || size > LIMIT - total) {
            return false;
        }
        total += size;
        peak = Math.max(peak, total);
        return true;
    }

    boolean reserve(long size) {
        if (!admit(size)) {
            return false;
        }
        bytes += size;
        highWater = Math.max(bytes, highWater);
        return true;
    }

    void release(long size) {
        if (size < 0 || size > bytes) {
            throw new IllegalStateException("Invalid graphics release");
        }
        bytes -= size;
        synchronized (Budget.class) {
            total -= size;
        }
    }

    void converted() {
        conversions++;
    }

    Usage usage() {
        return new Usage(bytes, highWater, conversions);
    }
}
