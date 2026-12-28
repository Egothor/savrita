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

package org.egothor.savrita.terminal;

import java.io.IOException;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RendererTest {
    private final Headless screen = new Headless(4, 2);
    private final Renderer renderer = new Renderer(screen);
    private final Rect bottom = new Rect(0, 1, 4, 1);

    @Test
    void diffsEffectiveStylesIncludingEmptyCells() throws IOException {
        screen.size = new Screen.Profile(4, 2, false, Palette.ANSI16);
        Frame before = new Frame(screen.size);
        before.fill(bottom, new Ink(0xffffff, 0x101010, 1));
        renderer.present(before);
        assertEquals(new Ink(0xffffff, 0, 1), screen.runs.getLast().ink());
        assertThrows(IllegalStateException.class, () -> before.fill(bottom, new Ink(-1, -1, 0)));
        screen.runs.clear();
        Frame same = new Frame(screen.size);
        same.fill(bottom, new Ink(0xffffff, 0x202020, 1));
        renderer.present(same);
        assertTrue(screen.runs.isEmpty());
        Frame changed = new Frame(screen.size);
        changed.fill(bottom, new Ink(0xffffff, 0x202020, 1));
        changed.fill(new Rect(1, 1, 2, 1), new Ink(0xffffff, 0x0000ee, 1));
        renderer.present(changed);
        assertEquals(1, screen.runs.size());
        Frame.Run run = screen.runs.getFirst();
        assertEquals(1, run.x());
        assertEquals("  ", run.text());
        assertEquals(new Ink(0xffffff, 0x0000ee, 1), run.ink());
    }

    @Test
    void sendsOnlyChangedRunsIncludingSpacesAndStyle() throws IOException {
        Frame before = new Frame(screen.size);
        before.text(bottom, 2, "界", false);
        renderer.present(before);
        assertEquals(2, screen.runs.size());
        assertEquals("  界", screen.runs.getLast().text());
        assertThrows(IllegalStateException.class, () -> before.text(bottom, 0, "x", false));
        screen.runs.clear();
        Frame identical = new Frame(screen.size);
        identical.text(bottom, 2, "界", false);
        renderer.present(identical);
        assertTrue(screen.runs.isEmpty());
        assertEquals(1, screen.flushes);

        Frame after = new Frame(screen.size);
        after.text(bottom, 3, "X", true);
        renderer.present(after);
        assertEquals(2, screen.runs.size());
        assertEquals(" ", screen.runs.getFirst().text());
        Frame.Run last = screen.runs.getLast();
        assertEquals(3, last.x());
        assertEquals(1, last.y());
        assertTrue(last.reverse());
        assertEquals("X", last.text());
        screen.runs.clear();
        Frame plain = new Frame(screen.size);
        plain.text(bottom, 3, "X", false);
        renderer.present(plain);
        assertEquals(1, screen.runs.size());
        assertFalse(screen.runs.getFirst().reverse());
        renderer.invalidate();
        renderer.present(plain);
        assertEquals(3, screen.runs.size());
    }

    @Test
    void partialWriteLosesSynchronization() throws IOException {
        renderer.present(new Frame(screen.size));
        Frame next = new Frame(screen.size);
        next.text(bottom, 1, "abc", false);
        screen.failWrite = true;
        assertThrows(IOException.class, () -> renderer.present(next));
        screen.failWrite = false;
        screen.runs.clear();
        renderer.present(next);
        assertEquals(2, screen.runs.size());
        assertEquals(" abc", screen.runs.getLast().text());
    }

    @Test
    void failedFlushCannotCommitFrame() throws IOException {
        Frame frame = new Frame(screen.size);
        screen.failFlush = true;
        assertThrows(IOException.class, () -> renderer.present(frame));
        screen.failFlush = false;
        screen.runs.clear();
        renderer.present(frame);
        assertEquals(2, screen.runs.size());
        assertEquals(1, screen.flushes);
    }
}
