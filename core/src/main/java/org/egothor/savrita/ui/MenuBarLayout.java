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
import java.util.List;
import java.util.regex.Matcher;

import org.egothor.savrita.render.Cells;
import org.egothor.savrita.ui.Controls.Menu.Caption;

/**
 * Allocates one row of menu headings in terminal cells. The caller owns the
 * page position and draws the overflow indicator in the reserved final cell.
 */
final class MenuBarLayout {
    /**
     * A display caption with the original mnemonic mapped to its new offset.
     *
     * @param text visible graphemes
     * @param index UTF-16 mnemonic offset or -1
     * @param cells terminal width of the text
     */
    record Label(String text, int index, int cells) {}

    private MenuBarLayout() {}

    /**
     * Checks whether a single row can contain every heading at its minimum.
     *
     * @param captions ordered logical captions
     * @param minimum positive meaningful grapheme count
     * @param width available cells
     * @param ascii whether to use the ASCII cell policy
     * @return true if no overflow indicator is necessary
     */
    static boolean fits(List<Caption> captions, int minimum, int width, boolean ascii) {
        int remaining = width + 1;
        for (Caption caption : captions) {
            remaining -= 1 + new Options(caption, ascii).minimum(minimum).cells();
            if (remaining < 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Selects a contiguous page, returning to the start when all headings fit.
     * Each pair of adjacent captions needs one separating cell.
     *
     * @param captions ordered logical captions
     * @param minimum positive meaningful grapheme count
     * @param width available cells including any overflow indicator
     * @param first starting index for a partial page
     * @param ascii whether to use the ASCII cell policy
     * @return visible labels in logical order
     */
    static List<Label> arrange(List<Caption> captions, int minimum, int width, int first, boolean ascii) {
        List<Label> full = new ArrayList<>();
        int remaining = width + 1;
        for (Caption caption : captions) {
            Label label = new Label(caption.text(), caption.index(), Cells.width(caption.text(), ascii));
            full.add(label);
            remaining -= 1 + label.cells();
        }
        if (remaining >= 0) {
            return full;
        }

        boolean overflow = !fits(captions, minimum, width, ascii);
        int start = overflow ? first : 0;
        remaining = overflow && captions.size() > 1 ? width : width + 1;
        List<Options> page = new ArrayList<>();
        for (int i = start; i < captions.size(); i++) {
            Options options = new Options(captions.get(i), ascii);
            int cost = 1 + options.minimum(minimum).cells();
            if (cost > remaining) {
                if (page.isEmpty()) {
                    return options.narrowestPage(remaining - 1);
                }
                break;
            }
            remaining -= cost;
            page.add(options);
        }

        // Give each heading one more grapheme per pass. A wide character
        // that cannot fit must not prevent a later heading from growing.
        boolean grew = true;
        while (grew && remaining > 0) {
            grew = false;
            for (Options options : page) {
                int extra = options.grow(remaining);
                remaining -= extra;
                grew |= extra > 0;
            }
        }
        List<Label> labels = new ArrayList<>(page.size());
        for (Options options : page) {
            Label label = options.display(remaining);
            remaining -= label.cells() - options.current().cells();
            labels.add(label);
        }
        return labels;
    }

    /**
     * Compact prefixes retain the marked letter even when it lies beyond
     * the cutoff. The original spacing is restored only after distributing
     * cells to meaningful graphemes.
     */
    private static final class Options {
        private final Caption caption;
        private final boolean ascii;
        private final List<Label> prefixes = new ArrayList<>();
        private final List<Integer> ends = new ArrayList<>();
        private int selected;

        Options(Caption caption, boolean ascii) {
            this.caption = caption;
            this.ascii = ascii;
            String text = caption.text();
            Matcher cursor = Cells.clusters(text);
            StringBuilder prefix = new StringBuilder();
            int mark = -1;
            if (caption.index() >= 0) {
                prefixes.add(new Label(text.substring(caption.index(), caption.index() + 1), 0, 1));
                ends.add(0);
            }
            int ellipsisEnd = 0;
            while (cursor.find()) {
                String cluster = cursor.group();
                if (cluster.equals(".") && text.startsWith("...", cursor.start())) {
                    ellipsisEnd = cursor.start() + 3;
                }
                if (cursor.start() < ellipsisEnd || cluster.equals("…") || cluster.isBlank()
                        || cluster.codePoints().allMatch(Character::isSpaceChar)) {
                    continue;
                }
                if (cursor.start() == caption.index()) {
                    mark = prefix.length();
                    prefix.append(cluster);
                    ends.set(ends.size() - 1, cursor.end());
                    continue;
                }
                prefix.append(cluster);
                ends.add(cursor.end());
                if (mark < 0 && caption.index() >= 0) {
                    String visible = prefix.toString() + text.charAt(caption.index());
                    prefixes.add(new Label(visible, prefix.length(), Cells.width(visible, ascii)));
                } else {
                    String visible = prefix.toString();
                    prefixes.add(new Label(visible, mark, Cells.width(visible, ascii)));
                }
            }
            if (prefixes.isEmpty()) {
                cursor.reset();
                cursor.find();
                prefixes.add(new Label(cursor.group(), -1, 1));
                ends.add(cursor.end());
            }
        }

        Label minimum(int minimum) {
            selected = Math.min(minimum, prefixes.size()) - 1;
            return current();
        }

        Label current() {
            return prefixes.get(selected);
        }

        List<Label> narrowestPage(int available) {
            while (selected > 0 && current().cells() > available) {
                selected--;
            }
            return current().cells() <= available ? List.of(display(available - current().cells())) : List.of();
        }

        int grow(int available) {
            if (selected + 1 == prefixes.size()) {
                return 0;
            }
            int cost = prefixes.get(selected + 1).cells() - current().cells();
            if (cost > available) {
                return 0;
            }
            selected++;
            return cost;
        }

        Label display(int available) {
            String text = caption.text();
            int end = ends.get(selected);
            int mark = caption.index();
            if (selected == prefixes.size() - 1) {
                end = text.length();
            }
            String visible = text.substring(0, end);
            if (mark >= end) {
                visible += text.charAt(mark);
                mark = end;
            }
            int width = Cells.width(visible, ascii);
            return width <= current().cells() + available ? new Label(visible, mark, width) : current();
        }
    }
}
