/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.terminal.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class InlineDisplayTest {
    @Test
    void plainOutputCannotInjectControlsOrExtraLines() throws java.io.IOException {
        StringBuilder text = new StringBuilder();
        InlineDisplay.plain(text, "中\033[2J\r\n\u009b\u202e");
        assertEquals("中 [2J    \n", text.toString());
        assertThrows(IllegalArgumentException.class, () -> InlineDisplay.plain(text, "x".repeat(4097)));
        assertThrows(IllegalArgumentException.class, () -> new JLineBackend(false).inline(0));
        assertThrows(IllegalArgumentException.class, () -> new JLineBackend(false).inline(9));
    }
}
