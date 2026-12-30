/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package demo;

import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.ui.DocumentViewer;

/**
 * Supplies a fresh read-only guide for the optional second window.
 */
@Region(id = "notes")
@Window(title = "Counter guide", x = 24, y = 2, width = 32, height = 8, focus = "guide")
public final class Guide {
    @Part(order = 0)
    final DocumentViewer guide = new DocumentViewer("F8 adds an entry.\nF9 edits the name.\nF2 exits.");

    /**
     * Creates a guide with a fresh viewer for one window on the UI owner thread.
     */
    public Guide() {}
}
