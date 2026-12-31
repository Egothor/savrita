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
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JLineBackendTest {
    @Test
    void reportsCharacterFallbackBeforeAnInteractiveLease() {
        JLineBackend backend = new JLineBackend(false);
        assertEquals("CHARACTER_ONLY: no graphics request", backend.graphicsStatus());
        assertThrows(IOException.class, () -> backend.inline(1));
        assertEquals("CHARACTER_ONLY: no graphics request", backend.graphicsStatus());
    }

    @Test
    void acceptsOnlyBoundedEscapeDelays() {
        assertDoesNotThrow(() -> new JLineBackend(false, Palette.MONO, true, 10));
        assertDoesNotThrow(() -> new JLineBackend(false, Palette.MONO, true, 1000));
        assertThrows(IllegalArgumentException.class, () -> new JLineBackend(false, Palette.MONO, true, 9));
        assertThrows(IllegalArgumentException.class, () -> new JLineBackend(false, Palette.MONO, true, 1001));
    }

    @Test
    void serializesOnlyTypedXtermStyles() {
        assertEquals("\033[1m\033[4m\033[7m\033[2m\033[38;2;18;52;86m\033[48;2;0;0;0m",
                JLineBackend.sgr(new Ink(0x123456, 0, 15), Palette.RGB));
        assertEquals("\033[91m\033[40m", JLineBackend.sgr(new Ink(0xff0000, 0, 0), Palette.ANSI16));
        assertEquals("\033[38;5;67m", JLineBackend.sgr(new Ink(0x5f87af, -1, 0), Palette.ANSI256));
        assertEquals("", JLineBackend.sgr(new Ink(-1, -1, 0), Palette.MONO));
        assertEquals("\033[7m", JLineBackend.sgr(new Ink(-1, -1, 4), Palette.UNKNOWN));
        assertThrows(NullPointerException.class, () -> new JLineBackend(false, null));
        assertThrows(NullPointerException.class, () -> new JLineBackend(false, null, true));
    }

    @Test
    void openRejectsMissingConfigurationAndNeverConfiguresAnUnavailableLease() {
        JLineBackend backend = new JLineBackend(false);
        assertThrows(NullPointerException.class, () -> backend.open(null));
        IOException failure = assertThrows(IOException.class, () -> backend.open(screen -> fail("No lease")));
        assertTrue(failure.getMessage().contains("TTY"));
    }

    @Test
    void rejectsNonInteractiveStreams() {
        JLineBackend backend = new JLineBackend(false);
        IOException failure = assertThrows(IOException.class, backend::open);
        assertTrue(failure.getMessage().contains("TTY"));
    }
}
