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
public final class Draft<T> implements FormChanges {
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
    private final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Observation.FormChange> changes;
    private final Map<View, Object> initial = new LinkedHashMap<>();
    private char[] pendingSecret;
    private List<String> diagnostics = List.of();
    private boolean dirty;

    /**
     * Reads whether a field differs from its initial value.
     *
     * @return whether a field differs from its initial value
     */
    public boolean dirty() {
        return dirty;
    }

    /**
     * Observes local draft milestones. Application means that the callback
     * returned normally. Persistence belongs to the application.
     *
     * @param listener observer
     * @return registration for this draft
     */
    @Override public Observation.Subscription observeForm(Consumer<Observation.FormChange> listener) {
        if (!window.open()) {
            throw new IllegalStateException("Closed draft");
        }
        if (changes == null) {
            changes = events.signal();
        }
        return changes.subscribe(listener);
    }

    /**
     * Reads a generated or programmatic control through a supported capability.
     *
     * @param id field identifier
     * @param capability requested type
     * @param <C> capability type
     * @return the existing control or its validated text capability
     */
    public <C> C control(String id, Class<C> capability) {
        if (!window.open()) {
            throw new IllegalStateException("Closed draft");
        }
        for (Part part : parts) {
            if (part.node().id.equals(id)) {
                View view = part.node().view;
                if (capability == TextChanges.class) {
                    if (view instanceof Controls.Field field) {
                        return capability.cast(field.textChanges());
                    }
                    if (view instanceof Controls.Choice choice) {
                        return capability.cast(choice.textChanges());
                    }
                }
                if (capability == SecretChanges.class && view instanceof Controls.Field field) {
                    return capability.cast(field.secretChanges());
                }
                return capability.cast(view);
            }
        }
        throw new IllegalArgumentException("Unknown field");
    }

    private void publish(Observation.FormKind kind) {
        if (changes != null && changes.active()) {
            changes.emit(new Observation.FormChange(this, kind, dirty, diagnostics, events.cause()));
        }
    }

    private static Object snapshot(View view) {
        return switch (view) {
            case Controls.Field field -> field.masked() ? field.copySecret() : field.value();
            case Controls.Choice choice -> choice.draftValue();
            case BooleanValue check -> check.checked();
            case IntValue number -> number.value();
            case DatePicker date -> date.value();
            case TriStateChanges check -> check.state();
            default -> null;
        };
    }

    private void changed() {
        boolean next = initial.entrySet().stream().anyMatch(entry -> entry.getValue() instanceof char[] secret
                ? !((Controls.Field) entry.getKey()).matchesSecret(secret)
                : !Objects.equals(entry.getValue(), snapshot(entry.getKey())));
        if (next != dirty) {
            dirty = next;
            publish(Observation.FormKind.DIRTY);
        }
    }

    private void diagnostics(List<String> errors) {
        if (!diagnostics.equals(errors)) {
            diagnostics = List.copyOf(errors);
            publish(Observation.FormKind.DIAGNOSTICS);
        }
        publish(Observation.FormKind.VALIDATED);
    }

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
        Command save = new Command("save", options.text("draft.save", root.messages().text("draft.save")), () -> true, this::save);
        Command cancel = new Command("cancel", options.text("draft.cancel", root.messages().text("draft.cancel")), () -> true, this::cancel);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(save, key, false),
                new ActionSet.Entry(cancel, FunctionKey.NONE, true)));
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
                .defaultButton(save).footer(options.text("draft.footer", root.messages().text("draft.footer")));
        window.commands(actions);
        events.bind(root.delivery(), null);
        for (Part part : this.parts) {
            View view = part.node().view;
            ControlEvents owner = ControlEvents.of(view);
            if (owner != null) {
                initial.put(view, snapshot(view));
                owner.track(this::changed, () -> erase(initial.remove(view)));
            }
        }
        window.onClose(() -> {
            initial.values().forEach(Draft::erase);
            initial.clear();
            discardCandidate();
            rules.detach();
            if (changes != null) {
                changes.release();
            }
        });
    }

    private void refresh() {
        dynamic.forEach(Controls.Choice::refresh);
        if (checks != null) {
            checks.run();
        }
    }

    private Node pages(List<Part> parts, Map<String, String> pageLabels, Map<String, String> groupLabels) {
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
            String label = page.getKey().isEmpty() ? root.messages().text("draft.general") : pageLabels.getOrDefault(page.getKey(), page.getKey());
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
     * For a confidential draft, a char[] candidate must be a fresh copy.
     * The draft owns it until the apply callback returns successfully.
     * A rejected, cancelled, failed or abandoned candidate is erased.
     * Application-owned aggregates must exclude secrets or manage their own
     * copies explicitly. Generated temporary secrets stay outside the record.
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
        Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
        try {
            submit();
        } finally {
            events.end(prior);
        }
    }

    private void submit() {
        error = "";
        refresh();
        for (Part part : parts) {
            if (part.node().view instanceof Controls.Choice choice) {
                if (choice.missingChoice() && root.eligible(part.node().id)) {
                    error = options.text("draft.choice", root.messages().text("draft.choice"));
                    root.focus(part.node().id);
                    diagnostics(List.of(part.node().id));
                    publish(Observation.FormKind.REJECTED);
                    return;
                }
            }
        }
        if (!rules.validate(root)) {
            diagnostics(rules.diagnostics());
            publish(Observation.FormKind.REJECTED);
            return;
        }
        T candidate;
        try {
            candidate = read.get();
        } catch (RuntimeException failure) {
            throw failed(failure, "Confidential draft validation failed");
        }
        if (confidential() && candidate instanceof char[] units) {
            pendingSecret = units;
        }
        boolean confirming = false;
        try {
            confirming = review(candidate);
        } finally {
            if (!confirming) {
                discardCandidate();
            }
        }
    }

    private static void erase(Object value) {
        if (value instanceof char[] units) {
            java.util.Arrays.fill(units, '\0');
        }
    }

    private void discardCandidate() {
        erase(pendingSecret);
        pendingSecret = null;
    }

    private RuntimeException failed(RuntimeException failure, String message) {
        publish(Observation.FormKind.FAILED);
        return confidential() ? ControlEvents.confidentialFailure(message, failure) : failure;
    }

    private boolean review(T candidate) {
        List<FieldError> issues;
        try {
            issues = validate.apply(candidate);
        } catch (RuntimeException failure) {
            throw failed(failure, "Confidential draft validation failed");
        }
        for (FieldError issue : issues) {
            if (confidential() && parts.stream().noneMatch(part -> part.node().id.equals(issue.id()))) {
                throw new IllegalStateException("Unknown confidential draft field");
            }
            if (root.eligible(issue.id())) {
                error = confidential() ? root.messages().text("validation.invalid") : issue.message();
                root.focus(issue.id());
                diagnostics(List.of(issue.id()));
                publish(Observation.FormKind.REJECTED);
                return false;
            }
        }
        diagnostics(List.of());
        publish(Observation.FormKind.ACCEPTED);
        root.confirmResult(new Rect(4, 3, 36, 6), options.text("draft.confirm", root.messages().text("draft.confirm")), result -> {
            if (result == Observation.DialogResult.CONFIRMED) {
                applyCandidate(candidate);
            } else {
                discardCandidate();
            }
        });
        publish(Observation.FormKind.SUBMITTED);
        return true;
    }

    private void applyCandidate(T candidate) {
        try {
            apply.accept(candidate);
            pendingSecret = null;
        } catch (RuntimeException failure) {
            throw failed(failure, "Confidential draft application failed");
        } finally {
            discardCandidate();
        }
        publish(Observation.FormKind.APPLIED);
        window.close();
    }

    private boolean confidential() {
        return parts.stream().anyMatch(part -> part.node().view instanceof Controls.Field field && field.masked());
    }

    /**
     * Discards the draft without publishing the candidate.
     *
     * @throws IllegalStateException if blocked by a modal dialog
     */
    public void cancel() {
        if (window.open()) {
            Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
            try {
                window.check();
                publish(Observation.FormKind.CANCELLED);
                window.close();
            } finally {
                events.end(prior);
            }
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
