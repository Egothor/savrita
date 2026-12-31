/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.consumer;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.egothor.savrita.ui.Command;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CommandTest {
    @Test
    void displayLabelPreservesTheOriginalCaptionAndResolvesMarkup() {
        Command save = new Command("save", "~~ ~Save", () -> true, () -> {});
        assertEquals("~ Save", save.displayLabel());
        assertEquals("~~ ~Save", save.label());
        assertEquals("A".repeat(128), new Command("max", "A".repeat(128), () -> true, () -> {}).displayLabel());
        for (String text : List.of("~", "~1", "~A~B", "~A\u0301", "A".repeat(129))) {
            assertThrows(IllegalArgumentException.class, () -> new Command("bad", text, () -> true, () -> {}));
        }
    }

    @Test
    void invocationRechecksAvailabilityAfterTheCaptionIsResolved() {
        AtomicBoolean available = new AtomicBoolean(true);
        Command save = new Command("save", "~Save", available::get, () -> available.set(false));
        assertEquals("Save", save.displayLabel());
        assertTrue(save.enabled());
        assertTrue(save.invoke());
        assertFalse(save.enabled());
        assertFalse(save.invoke());
    }
}
