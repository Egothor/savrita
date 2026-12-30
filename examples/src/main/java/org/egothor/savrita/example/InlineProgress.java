/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.example;

import java.io.IOException;
import java.util.List;
import org.egothor.savrita.terminal.adapter.InlineDisplay;
import org.egothor.savrita.terminal.adapter.JLineBackend;

/**
 * Writes a bounded status region and an ordinary line above it.
 */
public final class InlineProgress {
    private InlineProgress() {}

    /**
     * Runs a two-step demonstration in an exclusively owned xterm.
     *
     * @param args optional --plain for redirected output
     * @throws IOException if the destination fails
     */
    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--plain")) {
            InlineDisplay.plain(System.out, "Checked 2 files");
            return;
        }
        try (InlineDisplay display = new JLineBackend(false).inline(2)) {
            display.show(List.of("Checking 1 / 2", "Waiting"));
            display.line("Read report.txt");
            display.show(List.of("Checked 2 / 2", "Done"));
        }
    }
}
