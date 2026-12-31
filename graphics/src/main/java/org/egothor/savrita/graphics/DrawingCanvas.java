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

import java.awt.Graphics2D;
import java.util.Objects;
import java.util.function.BiConsumer;
import org.egothor.savrita.layout.Rect;

/**
 * Displays a uniformly fitted Java 2D drawing in a passive leaf.
 * Construct and use the view on the session owner. Attach once with
 * {@code Node.leaf}. Close an abandoned view to release any reservations.
 * A failed drawing shows a placeholder until the next generation.
 */
public final class DrawingCanvas extends Graphic {
    /**
     * Draws a bounded logical scene synchronously on the owner thread.
     */
    @FunctionalInterface
    public interface Painter {
        /**
         * Paints a trusted immutable model snapshot. Do not retain or dispose
         * the graphics context, perform I/O, block or modify framework state.
         *
         * @param graphics framework-owned clipped and transformed Java 2D context
         * @param context immutable geometry and background for this invocation
         */
        void paint(Graphics2D graphics, Context context);
    }

    /**
     * Describes one logical drawing and the visible leaf allocation.
     *
     * @param width positive logical width
     * @param height positive logical height
     * @param viewport absolute content rectangle in cells
     * @param background opaque RGB letterbox and drawing background
     */
    public record Context(int width, int height, Rect viewport, int background) {}

    private final int width;
    private final int height;
    private Painter painter;
    private BiConsumer<Double, Double> observer;

    /**
     * Creates a centered drawing with the supplied logical dimensions.
     *
     * @param width positive logical width
     * @param height positive logical height
     * @param painter trusted owner-thread drawing callback
     * @throws IllegalArgumentException for a nonpositive dimension
     * @throws NullPointerException if the painter is null
     */
    public DrawingCanvas(int width, int height, Painter painter) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid logical dimensions");
        }
        this.width = width;
        this.height = height;
        this.painter = Objects.requireNonNull(painter);
    }

    /**
     * Requests one fresh drawing on the next visible paint. Repeated requests
     * before painting coalesce and retire the previous hit geometry immediately.
     *
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public void invalidate() {
        live();
        changed();
    }

    /**
     * Replaces the drawing callback and invalidates the current generation.
     *
     * @param painter new trusted callback
     * @throws NullPointerException if the painter is null
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public void replace(Painter painter) {
        live();
        this.painter = Objects.requireNonNull(painter);
        changed();
    }

    /**
     * Registers an optional primary-click observer. The two arguments are
     * logical x and y at the cell center. Supply an ordinary keyboard command
     * for essential actions. Observation does not give the leaf keyboard focus.
     *
     * @param observer owner-thread callback, or null to stop observation
     * @throws IllegalStateException if closed, painting or off the owner
     */
    public void onPoint(BiConsumer<Double, Double> observer) {
        live();
        this.observer = observer;
    }

    /**
     * Maps a visible cell through the current inverse fit. The root handles
     * clipping, capture and modal dispatch before invoking this method.
     *
     * @param row zero-based content row
     * @param column zero-based content column
     * @return true if a live observer received a point inside the drawing
     * @throws IllegalStateException if closed, painting or off the owner
     */
    @Override
    public boolean hit(int row, int column) {
        if (!current(row, column) || observer == null) {
            return false;
        }
        double x = logicalX(column);
        double y = logicalY(row);
        if (x < 0 || y < 0 || x >= width || y >= height) {
            return false;
        }
        observer.accept(x, y);
        return true;
    }

    @Override
    int width() {
        return width;
    }

    @Override
    int height() {
        return height;
    }

    @Override
    ImageView.Fit fitMode() {
        return ImageView.Fit.CONTAIN;
    }

    @Override
    void draw(Graphics2D graphics, Rect viewport, int background) {
        painter.paint(graphics, new Context(width, height, viewport, background));
    }

    @Override
    String placeholder() {
        return "[!]";
    }

    @Override
    void releaseContent() {
        observer = null;
        painter = null;
    }
}
