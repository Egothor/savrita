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

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.FilePicker;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ProgressivePickerDeadlineTest {
    @Test
    void viewportPageUsesTheConfiguredPickerDeadline() {
        AtomicLong clock = new AtomicLong();
        Rect box = new Rect(0, 0, 48, 6);
        SpillableObjectStore.Limits limits = new SpillableObjectStore.Limits(2 << 20, 1 << 20, 2, 32, 8192, 2048, 1 << 20, 8, 8);
        FilePicker.Options options = new FilePicker.Options(null, limits, Duration.ofNanos(20));
        try (Resources data = new Resources("fixture", clock::get, 10, 30);
             FilePicker picker = FilePicker.browse(data, "root", "Documents", (key, context, publish) -> {
                 for (int i = 0; i < 100; i++) {
                     FilePicker.Entry entry = new FilePicker.Entry("item" + i, "id" + i, false);
                     publish.accept(new FilePicker.Metadata(entry, 1L, null));
                 }
             }, options, ignored -> fail("Expired request accepted"))) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (picker.state().status() != FilePicker.Status.READY) {
                data.advance();
                picker.update(box);
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            assertTrue(picker.handle(new Screen.Input(Screen.Key.END)));
            assertEquals(1, data.metrics().timers());
            clock.set(10);
            data.advance();
            picker.update(box);
            assertEquals(FilePicker.Status.READY, picker.state().status());
            while (!"id99".equals(picker.state().highlighted())) {
                data.advance();
                picker.update(box);
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
        }
    }

    @Test
    void deadlineAfterPartialAdmissionDisablesSelectionAndRejectsLateEntries() {
        AtomicLong clock = new AtomicLong();
        CountDownLatch gate = new CountDownLatch(1);
        Rect box = new Rect(0, 0, 48, 6);
        try (Resources data = new Resources("fixture", clock::get, 10, 20);
             FilePicker picker = FilePicker.progressive(data, "root", "Documents", (key, context, publish) -> {
                 publish.accept(new FilePicker.Entry("one", "one", false));
                 gate.await();
                 publish.accept(new FilePicker.Entry("late", "late", false));
             }, ignored -> fail("Expired request accepted"))) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (picker.state().status() != FilePicker.Status.PARTIAL) {
                data.advance();
                picker.update(box);
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            clock.set(10);
            data.advance();
            picker.update(box);
            assertEquals(FilePicker.Status.TIMEOUT, picker.state().status());
            assertFalse(picker.handle(new Screen.Input(Screen.Key.ENTER)));
            assertEquals(1, data.metrics().active());
            gate.countDown();
            while (data.metrics().active() + data.metrics().posts() > 0) {
                data.advance();
                picker.update(box);
                assertTrue(System.nanoTime() < deadline);
                Thread.yield();
            }
            assertEquals(FilePicker.Status.TIMEOUT, picker.state().status());
            assertEquals(1, picker.discovered());
            assertFalse(picker.hit(1, 3));
        } finally {
            gate.countDown();
        }
    }
}
