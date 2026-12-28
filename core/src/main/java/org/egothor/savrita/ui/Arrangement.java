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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;

/**
 * Geometry for wrapping, equal-column and edge layouts.
 * Children are measured before allocation and retain their traversal order.
 */
final class Arrangement {
    private Arrangement() {}

    static Layout.Variant measure(Node node, List<Region> items) {
        if (node.kind == Node.Kind.DOCK) {
            EnumMap<Node.Dock, Region> regions = positions(node, items);
            int middle = extent(regions, Node.Dock.LEFT, true) + extent(regions, Node.Dock.CENTER, true)
                    + extent(regions, Node.Dock.RIGHT, true);
            int width = Math.max(middle, Math.max(extent(regions, Node.Dock.TOP, true),
                    extent(regions, Node.Dock.BOTTOM, true)));
            int height = extent(regions, Node.Dock.TOP, false) + extent(regions, Node.Dock.BOTTOM, false);
            int body = 0;
            for (Node.Dock side : List.of(Node.Dock.LEFT, Node.Dock.CENTER, Node.Dock.RIGHT)) {
                body = Math.max(body, extent(regions, side, false));
            }
            return new Layout.Variant(width, height + body, Set.of());
        }
        int width = 0;
        int height = 0;
        if (node.areas != null) {
            return node.areas.measure(node, items);
        }
        if (node.kind == Node.Kind.GRID) {
            int columns = Math.min(node.columns, items.size());
            for (Region item : items) {
                width = Math.max(width, item.size(true) + Surface.overhead(item.style));
            }
            width = width * columns + Math.max(0, columns - 1) * node.horizontalGap;
            List<Layout.Part> rows = gridRows(items, columns);
            height = rows.stream().mapToInt(Layout.Part::minimum).sum()
                    + Math.max(0, rows.size() - 1) * node.verticalGap;
        } else {
            for (Region item : items) {
                width = Math.max(width, item.part(true).minimum());
                height = Math.max(height, cross(item));
            }
        }
        return new Layout.Variant(width, height, Set.of());
    }

    private static int cross(Region item) {
        return item.size(false) + Surface.overhead(item.style);
    }

    static int flow(Node node, List<Region> items, Rect box, List<Rect> result) {
        int x = 0;
        int y = 0;
        int rowHeight = 0;
        for (Region item : items) {
            int width = Math.min(box.width(), item.part(true).preferred());
            int height = cross(item);
            if (x != 0 && x + node.horizontalGap + width > box.width()) {
                y += rowHeight + node.verticalGap;
                x = 0;
                rowHeight = 0;
            }
            if (x != 0) {
                x += node.horizontalGap;
            }
            if (result != null) {
                result.add(box.below(y).top(height).split(x)[1].split(width)[0]);
            }
            x += width;
            rowHeight = Math.max(rowHeight, height);
        }
        return y + rowHeight;
    }

    static List<Rect> grid(Node node, List<Region> items, Rect box) {
        if (node.areas != null) {
            return node.areas.arrange(node, items, box);
        }
        int columns = Math.min(node.columns, items.size());
        List<Rect> result = new ArrayList<>(items.size());
        List<Layout.Part> widths = java.util.Collections.nCopies(columns, new Layout.Part(0, 0, 1));
        List<Rect> tracks = Layout.arrange(box, true, widths,
                java.util.Collections.nCopies(columns - 1, node.horizontalGap));
        List<Layout.Part> heights = gridRows(items, columns);
        List<Rect> bands = Layout.arrange(box, false, heights,
                java.util.Collections.nCopies(heights.size() - 1, node.verticalGap));
        for (int i = 0; i < items.size(); i++) {
            Rect column = tracks.get(i % columns);
            Rect row = bands.get(i / columns);
            result.add(new Rect(column.x(), row.y(), column.width(), row.height()));
        }
        return result;
    }

    private static List<Layout.Part> gridRows(List<Region> items, int columns) {
        if (columns == 0) {
            return List.of();
        }
        int rows = Math.ceilDiv(items.size(), columns);
        List<Layout.Part> heights = new ArrayList<>(rows);
        for (int row = 0; row < rows; row++) {
            int height = 0;
            for (int index = row * columns; index < Math.min(items.size(), (row + 1) * columns); index++) {
                height = Math.max(height, items.get(index).part(false).minimum());
            }
            heights.add(new Layout.Part(height, height, 1));
        }
        return heights;
    }

    private static EnumMap<Node.Dock, Region> positions(Node node, List<Region> items) {
        EnumMap<Node.Dock, Region> regions = new EnumMap<>(Node.Dock.class);
        for (Region item : items) {
            regions.put(node.docks.get(node.children.indexOf(item.node)), item);
        }
        return regions;
    }

    private static int extent(EnumMap<Node.Dock, Region> regions, Node.Dock side, boolean horizontal) {
        Region child = regions.get(side);
        if (child == null) {
            return 0;
        }
        boolean edge = horizontal ? side == Node.Dock.LEFT || side == Node.Dock.RIGHT
                : side == Node.Dock.TOP || side == Node.Dock.BOTTOM;
        return edge ? child.part(horizontal).preferred() : child.size(horizontal) + Surface.overhead(child.style);
    }

    static List<Rect> dock(Node node, List<Region> items, Rect box) {
        EnumMap<Node.Dock, Region> regions = positions(node, items);
        int top = Math.min(box.height(), extent(regions, Node.Dock.TOP, false));
        int bottom = Math.min(box.height() - top, extent(regions, Node.Dock.BOTTOM, false));
        Rect body = box.below(top).top(box.height() - top - bottom);
        int left = Math.min(body.width(), extent(regions, Node.Dock.LEFT, true));
        int right = Math.min(body.width() - left, extent(regions, Node.Dock.RIGHT, true));
        List<Rect> result = new ArrayList<>(items.size());
        for (Node.Dock side : regions.keySet()) {
            result.add(switch (side) {
                case TOP -> box.top(top);
                case BOTTOM -> box.below(box.height() - bottom);
                case LEFT -> body.split(left)[0];
                case RIGHT -> body.split(body.width() - right)[1];
                case CENTER -> body.split(left)[1].split(body.width() - left - right)[0];
            });
        }
        return result;
    }
}
