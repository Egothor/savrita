/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */
package org.egothor.savrita.ui;

import org.egothor.savrita.render.Frame;

/**
 * Bridges capture fixtures to the production frame exporter. The capture path uses the same cell
 * representation as Automation.
 */
public final class FrameExport {
    private FrameExport() {}

    /**
     * Exports a painted frame without advancing a session clock.
     *
     * @param frame composed, non-null frame owned by the caller
     * @return the standalone SVG with production cell geometry and ink
     */
    public static String svg(Frame frame) {
        return Screenshot.svg(frame);
    }
}
