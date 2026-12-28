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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.FunctionKey;

/**
 * Edits an immutable model in a window with local field state.
 * {@link #save()} validates the fields and candidate, then requests confirmation.
 * Only confirmation invokes the consumer. {@link #cancel()} discards local changes.
 *
 * @param <T> immutable model type
 */
public final class Draft<T> {
    /**
     * Describes one field in model order.
     *
     * @param node fresh leaf
     * @param page tab caption or empty
     * @param group group caption or empty
     * @param enabled dynamic eligibility or null
     * @param visible dynamic visibility or null
     */
    public record Part(Node node, String page, String group, BooleanSupplier enabled, BooleanSupplier visible) {}

    private final List<Part> parts;
    private final List<Controls.Choice> dynamic;
    private final Runnable checks;
    private final UiOptions options;
    private final Root root;
    private final InputForm rules;
    private final Supplier<T> read;
    private final Function<T, List<FieldError>> validate;
    private final Consumer<T> apply;
    private final Root.Window window;
    private String error = "";

    /**
     * Opens a fresh draft in the active root on its owner thread.
     *
     * @param root window owner
     * @param title nonblank window caption of at most 128 UTF-16 units
     * @param width columns
     * @param height rows
     * @param parts ordered model fields
     * @param rules local validation rules for the draft fields
     * @param read factory that reads the current field values into a candidate
     * @param validate cross-field validator returning diagnostics in display order
     * @param apply consumer invoked on the owner thread after confirmation
     * @throws IllegalArgumentException for an invalid tree or dimensions
     * @throws NullPointerException for missing required arguments
     * @throws IllegalStateException if the root is closed or the caller is not its owner
     */
    public Draft(Root root, String title, int width, int height, List<Part> parts, InputForm rules,
                 Supplier<T> read, Function<T, List<FieldError>> validate, Consumer<T> apply) {
        this(root, title, width, height, parts, rules, read, validate, apply, UiOptions.DEFAULT);
    }

    /**
     * Opens a draft with presentation overrides.
     *
     * @param root owner of the draft window on the current UI thread
     * @param title nonblank window caption of at most 128 UTF-16 units
     * @param width requested width in cells
     * @param height requested height in rows
     * @param parts ordered fields
     * @param rules local validation rules for the draft fields
     * @param read factory that reads the current field values into a candidate
     * @param validate cross-field validator returning diagnostics in display order
     * @param apply consumer invoked on the owner thread after confirmation
     * @param options caption and shortcut overrides
     * @throws IllegalArgumentException for invalid dimensions, captions or tree structure
     * @throws NullPointerException for missing required arguments
     * @throws IllegalStateException if the root is closed or the caller is not its owner
     */
    public Draft(Root root, String title, int width, int height, List<Part> parts, InputForm rules,
                 Supplier<T> read, Function<T, List<FieldError>> validate, Consumer<T> apply, UiOptions options) {
        this(root, title, width, height, parts, rules, read, validate, apply, options, Map.of(), Map.of(), List.of());
    }

    /**
     * Opens a draft with captions separate from stable page and group identities.
     *
     * @param root owner of the draft window on the current UI thread
     * @param title nonblank window caption of at most 128 UTF-16 units
     * @param width requested width in cells
     * @param height requested height in rows
     * @param parts ordered fields
     * @param rules local validation rules for the draft fields
     * @param read factory that reads the current field values into a candidate
     * @param validate cross-field validator returning diagnostics in display order
     * @param apply consumer invoked on the owner thread after confirmation
     * @param options caption and shortcut overrides
     * @param pageLabels captions by original page name
     * @param groupLabels captions by original group name
     * @param dynamic choices refreshed in dependency order before each update
     * @throws IllegalArgumentException for invalid dimensions, captions or tree structure
     * @throws NullPointerException for missing required arguments
     * @throws IllegalStateException if the root is closed or the caller is not its owner
     */
    public Draft(Root root, String title, int width, int height, List<Part> parts, InputForm rules,
                 Supplier<T> read, Function<T, List<FieldError>> validate, Consumer<T> apply, UiOptions options,
                 Map<String, String> pageLabels, Map<String, String> groupLabels, List<Controls.Choice> dynamic) {
        this.dynamic = List.copyOf(dynamic);
        this.parts = List.copyOf(parts);
        this.options = Objects.requireNonNull(options);
        FunctionKey key = options.shortcut("save", FunctionKey.F8);
        this.root = Objects.requireNonNull(root);
        this.rules = Objects.requireNonNull(rules);
        this.read = Objects.requireNonNull(read);
        this.validate = Objects.requireNonNull(validate);
        this.apply = Objects.requireNonNull(apply);
        Controls.caption(title);
        Command save = new Command("save", options.text("draft.save", "Save"), () -> true, this::save);
        Command cancel = new Command("cancel", options.text("draft.cancel", "Cancel"), () -> true, this::cancel);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(save, key, "", true)));
        Node tree = Node.rows("draft-form", pages(parts, pageLabels, groupLabels),
                Node.leaf("draft-error", Controls.text(() -> error))
                .style("surface", "error").size(1, 1, 0),
                Node.leaf("draft-actions", Controls.bar(List.of(save, cancel))).size(1, 1, 0))
                .style("split", "window");
        checks = rules.draftChecks(this.parts);
        if (!dynamic.isEmpty() || checks != null) {
            tree.beforeUpdate = this::refresh;
        }
        window = root.open(tree, null, new Rect(2, 1, width, height), false).title(title)
                .defaultButton(save).footer(options.text("draft.footer", "Tab  Space select  Enter save  Ctrl-G cancel"));
        window.commands(actions);
    }

    private void refresh() {
        dynamic.forEach(Controls.Choice::refresh);
        if (checks != null) {
            checks.run();
        }
    }

    private static Node pages(List<Part> parts, Map<String, String> pageLabels, Map<String, String> groupLabels) {
        Map<String, Map<String, List<Node>>> pages = new LinkedHashMap<>();
        for (Part part : parts) {
            part.node().enabledWhen = part.enabled();
            part.node().visibleWhen = part.visible();
            pages.computeIfAbsent(part.page(), key -> new LinkedHashMap<>())
                    .computeIfAbsent(part.group(), key -> new ArrayList<>()).add(part.node());
        }
        List<Node> tabs = new ArrayList<>();
        int index = 0;
        for (Map.Entry<String, Map<String, List<Node>>> page : pages.entrySet()) {
            List<Node> fields = new ArrayList<>();
            for (Map.Entry<String, List<Node>> group : page.getValue().entrySet()) {
                if (group.getKey().isEmpty()) {
                    fields.addAll(group.getValue());
                } else {
                    String caption = groupLabels.getOrDefault(group.getKey(), group.getKey());
                    fields.add(Node.group("draft-group" + index++, caption, group.getValue().toArray(Node[]::new)));
                }
            }
            String label = page.getKey().isEmpty() ? "General" : pageLabels.getOrDefault(page.getKey(), page.getKey());
            tabs.add(Node.canvas("draft-page" + index++, fields.toArray(Node[]::new)).tabCaption(label));
        }
        return tabs.size() == 1 && pages.containsKey("") ? tabs.getFirst()
                : Node.tabs("draft-tabs", tabs.toArray(Node[]::new));
    }

    /**
     * Returns the window for programmatic placement and focus.
     *
     * @return the window owned by the root, including its handle after closure
     */
    public Root.Window window() {
        return window;
    }

    /**
     * Validates the active draft before opening a confirmation dialog.
     * The first eligible field with an error receives focus. Diagnostics for
     * ineligible fields are ignored. Confirmation publishes the candidate
     * and closes the draft after the consumer returns.
     *
     * @throws IllegalStateException if the draft has been closed or is inactive
     */
    public void save() {
        if (!window.open() || !root.active(window)) {
            throw new IllegalStateException("Inactive draft");
        }
        error = "";
        refresh();
        for (Part part : parts) {
            if (part.node().view instanceof Controls.Choice choice) {
                if (choice.missingChoice() && root.eligible(part.node().id)) {
                    error = options.text("draft.choice", "Select an available option");
                    root.focus(part.node().id);
                    return;
                }
            }
        }
        if (!rules.validate(root)) {
            return;
        }
        T candidate = read.get();
        for (FieldError issue : validate.apply(candidate)) {
            if (root.eligible(issue.id())) {
                error = issue.message();
                root.focus(issue.id());
                return;
            }
        }
        root.confirm(new Rect(4, 3, 36, 6), options.text("draft.confirm", "Apply changes?"), () -> {
            apply.accept(candidate);
            window.close();
        });
    }

    /**
     * Discards the draft without publishing the candidate.
     *
     * @throws IllegalStateException if blocked by a modal dialog
     */
    public void cancel() {
        if (window.open()) {
            window.close();
        }
    }

    /**
     * Creates a typed selection for an enum set.
     *
     * @param <E> enum type
     * @param options enum constants in display order
     * @param selected zero-based indices into the supplied array
     * @return immutable set of enum values
     * @throws IndexOutOfBoundsException for an invalid index
     * @throws NullPointerException for a null options array, index set, selected index or selected option
     */
    public static <E extends Enum<E>> Set<E> selected(E[] options, Set<Integer> selected) {
        return selected.stream().map(index -> options[index]).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
}
