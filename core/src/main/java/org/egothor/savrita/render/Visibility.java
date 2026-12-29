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

package org.egothor.savrita.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.egothor.savrita.layout.Rect;

/**
 * Describes exposed cell intervals for one layer in absolute screen coordinates.
 * Front layers hide the cells of layers behind them. A decorative shadow can
 * share exposed cells with the content it shades.
 */
public final class Visibility {
    private final Rect bounds;
    private final List<List<Rect>> rows = new ArrayList<>();
    private int cells;

    private Visibility(Rect bounds) {
        this.bounds = bounds;
        for (int y = 0; y < bounds.height(); y++) {
            rows.add(new ArrayList<>());
        }
    }

    /**
     * Partitions a bounded viewport among contained rectangles in back-to-front order.
     *
     * @param viewport screen allocation of at most 65,536 cells and 65,536 rows
     * @param layers at most 17 clipped rectangles
     * @return an immutable list of masks in the same order as the input rectangles
     * @throws IllegalArgumentException for excess bounds or layers
     */
    public static List<Visibility> compose(Rect viewport, List<Rect> layers) {
        return partition(viewport, layers, 17, Set.of());
    }

    /**
     * Partitions the screen with two optional shadow strips for each of the
     * fifteen floating windows, in addition to the base and up to four menu levels.
     *
     * @param viewport screen allocation of at most 65,536 cells and 65,536 rows
     * @param rectangles up to 50 clipped rectangles in back-to-front order
     * @return an immutable list of masks in the same order as the input rectangles
     * @throws IllegalArgumentException for excess bounds or rectangles
     */
    public static List<Visibility> composeDecorated(Rect viewport, List<Rect> rectangles) {
        return partition(viewport, rectangles, 50, Set.of());
    }

    /**
     * Includes style-only decorations without subtracting their cells from the underlying content.
     *
     * @param viewport screen allocation of at most 65,536 cells and 65,536 rows
     * @param rectangles up to 50 clipped rectangles in back-to-front order
     * @param shadows up to 30 zero-based indices of style-only rectangles
     * @return an immutable list of masks in the same order as the input rectangles
     * @throws IllegalArgumentException for invalid bounds, count or indices
     */
    public static List<Visibility> composeDecorated(Rect viewport, List<Rect> rectangles, Set<Integer> shadows) {
        if (shadows.size() > 30 || shadows.stream().anyMatch(index -> index < 0 || index >= rectangles.size())) {
            throw new IllegalArgumentException("Invalid shadow indices");
        }
        return partition(viewport, rectangles, 50, shadows);
    }

    private static List<Visibility> partition(Rect viewport, List<Rect> layers, int limit, Set<Integer> shadows) {
        if (layers.size() > limit || (long) viewport.width() * viewport.height() > 65536
                || viewport.height() > 65536) {
            throw new IllegalArgumentException("Visibility budget exceeded");
        }
        ArrayList<Visibility> result = new ArrayList<>();
        for (Rect layer : layers) {
            if (layer.x() < viewport.x() || layer.y() < viewport.y()
                    || layer.x() + layer.width() > viewport.x() + viewport.width()
                    || layer.y() + layer.height() > viewport.y() + viewport.height()) {
                throw new IllegalArgumentException("Unclipped layer");
            }
            result.add(new Visibility(layer));
        }
        for (int y = viewport.y(); y < viewport.y() + viewport.height(); y++) {
            ArrayList<Rect> free = new ArrayList<>();
            free.add(new Rect(viewport.x(), y, viewport.width(), 1));
            for (int index = result.size() - 1; index >= 0; index--) {
                Visibility layer = result.get(index);
                if (free.isEmpty()) {
                    break;
                }
                Rect box = layer.bounds;
                if (y < box.y() || y >= box.y() + box.height()) {
                    continue;
                }
                boolean shadow = shadows.contains(index);
                ArrayList<Rect> remaining = new ArrayList<>();
                for (Rect span : free) {
                    int left = Math.max(span.x(), box.x());
                    int right = Math.min(span.x() + span.width(), box.x() + box.width());
                    if (left >= right) {
                        remaining.add(span);
                        continue;
                    }
                    if (span.x() < left) {
                        remaining.add(new Rect(span.x(), y, left - span.x(), 1));
                    }
                    layer.rows.get(y - box.y()).add(new Rect(left, y, right - left, 1));
                    layer.cells += right - left;
                    if (right < span.x() + span.width()) {
                        remaining.add(new Rect(right, y, span.x() + span.width() - right, 1));
                    }
                }
                if (!shadow) {
                    free = remaining;
                }
            }
        }
        return List.copyOf(result);
    }

    /**
     * Restricts a layer to an absolute damage rectangle.
     *
     * @param area screen coordinates, clipped to this layer
     * @return a new mask containing only exposed cells within the requested area
     */
    public Visibility restrict(Rect area) {
        int left = Math.max(bounds.x(), area.x());
        int top = Math.max(bounds.y(), area.y());
        int right = Math.min(bounds.x() + bounds.width(), area.x() + area.width());
        int bottom = Math.min(bounds.y() + bounds.height(), area.y() + area.height());
        Visibility result = new Visibility(new Rect(left, top, Math.max(0, right - left), Math.max(0, bottom - top)));
        for (int y = top; y < bottom; y++) {
            for (Rect span : row(y)) {
                int start = Math.max(left, span.x());
                int end = Math.min(right, span.x() + span.width());
                if (start < end) {
                    result.rows.get(y - top).add(new Rect(start, y, end - start, 1));
                    result.cells += end - start;
                }
            }
        }
        return result;
    }

    List<Rect> row(int y) {
        int index = y - bounds.y();
        return index < 0 || index >= rows.size() ? List.of() : rows.get(index);
    }

    /**
     * Checks whether a horizontal run is fully exposed within one span.
     *
     * @param run single-row rectangle in absolute coordinates
     * @return true for a nonempty run entirely within one exposed span
     * @throws NullPointerException for a null run
     */
    public boolean covers(Rect run) {
        if (run.width() == 0 || run.height() != 1) {
            return false;
        }
        for (Rect span : row(run.y())) {
            if (span.x() <= run.x() && run.x() + run.width() <= span.x() + span.width()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Counts exposed cells.
     *
     * @return total exposed cells
     */
    public int cells() {
        return cells;
    }

    /**
     * Counts exposed intervals.
     *
     * @return number of retained nonempty intervals
     */
    public int intervals() {
        return rows.stream().mapToInt(List::size).sum();
    }

    /**
     * Tests overlap with exposed cells.
     *
     * @param box absolute rectangle
     * @return whether the rectangle intersects exposed cells
     */
    public boolean intersects(Rect box) {
        if (cells == 0 || box.width() == 0) {
            return false;
        }
        int end = Math.min(box.y() + box.height(), bounds.y() + bounds.height());
        for (int y = Math.max(box.y(), bounds.y()); y < end; y++) {
            for (Rect span : row(y)) {
                if (span.x() < box.x() + box.width() && box.x() < span.x() + span.width()) {
                    return true;
                }
            }
        }
        return false;
    }
}
