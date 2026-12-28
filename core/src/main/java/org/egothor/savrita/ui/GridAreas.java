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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;

/**
 * Validated track coordinates held by child position, including across replacements.
 * Each child occupies a single rectangular set of tracks.
 */
final class GridAreas {
    private final int columns;
    private final int rows;
    final List<Rect> slots = new ArrayList<>();

    GridAreas(String[] template, List<Node> children) {
        rows = template.length;
        if (rows < 1 || rows > 256) {
            throw new IllegalArgumentException("Expected 1–256 rows");
        }
        Map<String, Integer> indices = new HashMap<>();
        for (Node child : children) {
            if (child.id.equals(".") || indices.put(child.id, slots.size()) != null) {
                throw new IllegalArgumentException("Invalid area ID");
            }
            slots.add(null);
        }
        int count = 0;
        int[] occupied = new int[children.size()];
        for (int y = 0; y < rows; y++) {
            String line = template[y].strip();
            if (line.isEmpty() || line.length() > 33024) {
                throw new IllegalArgumentException("Invalid template row");
            }
            String[] names = line.split("\\s+");
            if (y == 0) {
                count = names.length;
            }
            if (names.length != count || count > 256) {
                throw new IllegalArgumentException("Expected equal rows of 1–256 columns");
            }
            for (int x = 0; x < count; x++) {
                if (names[x].equals(".")) {
                    continue;
                }
                Integer index = indices.get(names[x]);
                if (index == null) {
                    throw new IllegalArgumentException("Unknown area " + names[x]);
                }
                Rect first = slots.get(index);
                if (first == null) {
                    slots.set(index, new Rect(x, y, 1, 1));
                } else {
                    int left = Math.min(first.x(), x);
                    int right = Math.max(first.x() + first.width(), x + 1);
                    slots.set(index, new Rect(left, first.y(), right - left, y - first.y() + 1));
                }
                occupied[index]++;
            }
        }
        columns = count;
        for (int index = 0; index < slots.size(); index++) {
            Rect area = slots.get(index);
            if (area == null || area.width() * area.height() != occupied[index]) {
                throw new IllegalArgumentException("Expected a rectangle for " + children.get(index).id);
            }
        }
    }

    Layout.Variant measure(Node node, List<Region> items) {
        int width = 0;
        int height = 0;
        for (Region item : items) {
            Rect area = slot(node, item);
            width = Math.max(width, minimum(item.part(true).minimum(), area.width(), node.horizontalGap));
            height = Math.max(height, minimum(item.part(false).minimum(), area.height(), node.verticalGap));
        }
        return new Layout.Variant(width * columns + (columns - 1) * node.horizontalGap,
                height * rows + (rows - 1) * node.verticalGap, Set.of());
    }

    private static int minimum(int cells, int span, int gap) {
        return Math.ceilDiv(Math.max(0, cells - (span - 1) * gap), span);
    }

    private Rect slot(Node node, Region child) {
        return slots.get(node.children.indexOf(child.node));
    }

    List<Rect> arrange(Node node, List<Region> items, Rect box) {
        List<Rect> horizontal = tracks(box, true, columns, node.horizontalGap);
        List<Rect> vertical = tracks(box, false, rows, node.verticalGap);
        List<Rect> result = new ArrayList<>(items.size());
        for (Region item : items) {
            Rect area = slot(node, item);
            int x = horizontal.get(area.x()).x();
            int y = vertical.get(area.y()).y();
            Rect right = horizontal.get(area.x() + area.width() - 1);
            Rect bottom = vertical.get(area.y() + area.height() - 1);
            result.add(new Rect(x, y, right.x() + right.width() - x, bottom.y() + bottom.height() - y));
        }
        return result;
    }

    private static List<Rect> tracks(Rect box, boolean horizontal, int count, int gap) {
        return Layout.arrange(box, horizontal, java.util.Collections.nCopies(count, new Layout.Part(0, 0, 1)),
                java.util.Collections.nCopies(count - 1, gap));
    }
}
