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

package org.egothor.savrita.ui;

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * An expandable diagnostic with a wrapped, scrollable body.
 * Supply presentation-safe text. The widget never inspects exceptions.
 */
public final class ErrorDisplay implements View, ScrollBar.Model {
    private final String summary;
    private final String details;
    private final Paragraph body;
    private boolean expanded;

    /**
     * Creates a collapsed report. Both texts may contain LF line breaks.
     *
     * @param summary short explanation shown initially
     * @param details extended diagnostic shown on request
     * @throws IllegalArgumentException for blank text, CR or more than 4096 units per text
     * @throws NullPointerException for null text
     */
    public ErrorDisplay(String summary, String details) {
        if (summary.isBlank() || details.isBlank() || details.length() > 4096 || details.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Expected a summary and bounded diagnostic text");
        }
        this.summary = summary;
        this.details = details;
        body = new Paragraph(summary);
    }

    /**
     * Reads the current presentation.
     *
     * @return true while the extended report is shown
     */
    public boolean expanded() {
        return expanded;
    }

    /**
     * Switches between summary and details and resets the scroll position.
     *
     * @param expanded whether to show the extended report
     */
    public void expanded(boolean expanded) {
        if (this.expanded != expanded) {
            this.expanded = expanded;
            body.value(expanded ? details : summary);
        }
    }

    /**
     * Registers the callback for changes to the report text.
     *
     * @param invalidate owner-thread invalidation signal
     */
    @Override
    public void attached(Runnable invalidate) {
        body.attached(invalidate);
    }

    /**
     * Updates the wrapped report to fit the available cells.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override
    public void update(Rect box) {
        body.update(box);
    }

    /**
     * Reports the scroll range of the current summary or details.
     *
     * @return the current range in visible rows
     */
    @Override
    public ScrollBar.Range range() {
        return body.range();
    }

    /**
     * Moves the first visible line of the report.
     *
     * @param position zero-based first visible row
     */
    @Override
    public void position(int position) {
        body.position(position);
    }

    /**
     * Draws the current report at its retained scroll position.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override
    public void paint(Canvas canvas) {
        body.paint(canvas);
    }

    /**
     * Switches between summary and details on Enter and delegates scrolling to the paragraph.
     *
     * @param input focused keyboard or text event
     * @return true if the report handled the event
     */
    @Override
    public boolean handle(Input input) {
        if (input.key() == Key.ENTER) {
            expanded(!expanded);
            return true;
        }
        return body.handle(input);
    }

    /**
     * Leaves pointer activation to the surrounding controls.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return false because the report does not activate on clicks
     */
    @Override
    public boolean hit(int row, int column) {
        return false;
    }
}
