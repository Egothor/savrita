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

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;

/**
 * Browses application-supplied directory listings using an owner-thread {@link Resources} controller.
 * Activating a directory requests its listing. Activating a file passes its
 * opaque key and display name to the application callback.
 */
public class FilePicker implements View {
    /**
     * One entry in a directory listing.
     *
     * @param name nonblank display name of at most 128 UTF-16 units
     * @param key nonblank application-owned identity of at most 128 UTF-16 units
     * @param directory true to navigate on activation
     */
    public record Entry(String name, String key, boolean directory) {
        /**
         * Creates an entry with a display caption and an opaque application key.
         *
         * @param name nonblank display name of at most 128 UTF-16 units
         * @param key nonblank application key of at most 128 UTF-16 units
         * @param directory true to browse the entry instead of selecting a file
         * @throws IllegalArgumentException for a blank or overlong name or key
         * @throws NullPointerException for a null name or key
         */
        public Entry {
            Controls.caption(name);
            Controls.caption(key);
        }
    }

    private final Resources.Read<String, List<Entry>> listing;
    private final Source<String, List<Entry>> source;
    private final Consumer<Entry> accept;
    private final java.util.ArrayDeque<String> parents = new java.util.ArrayDeque<>();
    private String directory;
    private int index;
    private int top;
    private int rows;
    private long epoch;
    private final Resources resources;

    /**
     * Opens a bounded listing. The source supplies immutable lists of up to 256 entries.
     *
     * @param resources session controller
     * @param root nonblank directory key of at most 128 UTF-16 units
     * @param source worker-side listing adapter
     * @param accept invoked on the UI thread for a selected file
     * @throws IllegalArgumentException for a blank or overlong directory key
     * @throws NullPointerException for a null controller, directory key, source or callback
     */
    public FilePicker(Resources resources, String root, Source<String, List<Entry>> source, Consumer<Entry> accept) {
        this.resources = resources;
        this.source = Objects.requireNonNull(source);
        this.accept = Objects.requireNonNull(accept);
        directory = Controls.caption(root);
        epoch = resources.epoch();
        listing = resources.resource();
        load(directory);
    }

    private void load(String key) {
        directory = key;
        index = 0;
        top = 0;
        listing.load(key, source);
    }

    private List<Entry> entries() {
        List<Entry> data = listing.snapshot().value();
        return data == null || data.size() > 256 ? List.of() : data;
    }

    /**
     * Fits the current listing to the viewport and clears navigation after a scope change.
     *
     * @param box clipped content allocation in screen cells
     */
    @Override public void update(Rect box) {
        rows = Math.max(0, box.height() - 1);
        if (epoch != resources.epoch()) {
            parents.clear();
            directory = "";
            index = 0;
            top = 0;
            return;
        }
        index = Math.clamp(index, 0, Math.max(0, entries().size() - 1));
        // The clipped allocation may contain only the directory header.
        top = rows == 0 ? index : Math.clamp(top, Math.max(0, index - rows + 1), index);
    }

    /**
     * Draws the directory status and exposed entries from the current snapshot.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    @Override public void paint(Canvas canvas) {
        Resources.Snapshot<List<Entry>> snapshot = listing.snapshot();
        List<Entry> entries = entries();
        String status = snapshot.value() != null && snapshot.value().size() > 256 ? "Too many entries"
                : snapshot.state() == Resources.State.READY ? entries.size() + " entries" : snapshot.state().name();
        canvas.text(0, directory + "  " + status);
        for (int i = 0; i < rows && top + i < entries.size(); i++) {
            if (!canvas.visible(i + 1, 0, canvas.box().width())) {
                continue;
            }
            Entry entry = entries.get(top + i);
            View.Canvas line = canvas.strip(i + 1, 0, canvas.box().width(), "record", top + i == index ? "focus" : "");
            line.text(0, (top + i == index ? ">" : " ") + (entry.directory() ? "/ " : "  ") + entry.name());
        }
    }

    /**
     * Navigates the listing, opens a directory or passes a selected file to the callback.
     *
     * @param input focused keyboard or text event
     * @return true if the event was handled
     */
    @Override public boolean handle(Input input) {
        if (epoch != resources.epoch() || resources.denied()) {
            return false;
        }
        if (input.key() == Key.BACKSPACE && !parents.isEmpty()) {
            load(parents.removeLast());
            return true;
        }
        List<Entry> entries = entries();
        if (entries.isEmpty() || listing.snapshot().state() != Resources.State.READY) {
            return false;
        }
        switch (input.key()) {
            case UP -> index = Math.max(0, index - 1);
            case DOWN -> index = Math.min(entries.size() - 1, index + 1);
            case PAGE_UP -> index = Math.max(0, index - rows);
            case PAGE_DOWN -> index = Math.min(entries.size() - 1, index + rows);
            case HOME -> index = 0;
            case END -> index = entries.size() - 1;
            case ENTER -> {
                Entry item = entries.get(index);
                if (item.directory()) {
                    if (parents.size() >= 16) {
                        return false;
                    }
                    parents.addLast(directory);
                    load(item.key());
                } else {
                    accept.accept(item);
                }
            }
            default -> { return false; }
        }
        return true;
    }

    /**
     * Activates an entry in the visible listing below the status header.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     * @return true if the entry was activated
     */
    @Override public boolean hit(int row, int column) {
        if (row < 1 || row > rows || top + row > entries().size()) {
            return false;
        }
        index = top + row - 1;
        return handle(new Input(Key.ENTER));
    }

    /**
     * Disposes the listing resource owned by this chooser.
     * The chooser gives up its current resource handle.
     */
    @Override public void close() {
        listing.dispose();
    }
}
