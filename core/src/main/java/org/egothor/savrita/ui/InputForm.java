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
import java.util.Objects;

/**
 * Ordered validation for text controls in the active root scope.
 * Rules run on the owner thread. Submission focuses the first failing field,
 * including a field on an inactive tab. The application owns the draft and commit.
 */
public final class InputForm implements FormChanges, AutoCloseable {
    /**
     * A prompt, side-effect-free check of one input value.
     * Return a diagnostic for invalid input or null for a valid value.
     */
    @FunctionalInterface
    public interface Rule {
        /**
         * Checks a value.
         *
         * @param value field contents
         * @return a nonblank diagnostic of at most 128 units, or null on success
         */
        String check(String value);
    }

    /**
     * Checks a temporary copy of a confidential value. The callback runs on
     * the owner thread and must return promptly. Do not retain, log or convert
     * the array to a string. The form clears it even when the callback fails.
     */
    @FunctionalInterface
    public interface SecretRule {
        /**
         * Decides validity without returning a diagnostic containing input.
         *
         * @param units borrowed UTF-16 units for this invocation only
         * @return true to accept the value
         */
        boolean valid(char[] units);
    }

    private record BuiltIn(java.util.function.BiFunction<CharSequence, Messages, String> test) implements Rule {
        @Override public String check(String value) {
            return test.apply(value, UiOptions.DEFAULT.messages());
        }

        boolean valid(char[] units) {
            return test.apply(java.nio.CharBuffer.wrap(units), UiOptions.DEFAULT.messages()) == null;
        }
    }

    private static final class Entry {
        final String id;
        final Controls.Field field;
        final List<Rule> rules;
        final List<SecretRule> secretRules;
        String initial;
        String valid;
        String checked;
        char[] baseline;
        char[] accepted;
        char[] inspected;

        Entry(String id, Controls.Field field, List<Rule> rules, List<SecretRule> secretRules) {
            this.id = id;
            this.field = field;
            this.rules = rules;
            this.secretRules = secretRules;
            reset();
        }

        void reset() {
            if (field.masked()) {
                release();
                baseline = field.copySecret();
            } else {
                initial = field.value();
                valid = initial;
                checked = null;
            }
        }

        void release() {
            erase(baseline);
            erase(accepted);
            erase(inspected);
            baseline = null;
            accepted = null;
            inspected = null;
        }

        boolean dirty() {
            return field.masked() ? !field.matchesSecret(baseline) : !initial.equals(field.value());
        }

        String error(Messages messages) {
            if (field.masked()) {
                for (SecretRule rule : secretRules) {
                    char[] units = field.copySecret();
                    try {
                        if (!rule.valid(units)) {
                            return messages.text("validation.invalid");
                        }
                    } catch (RuntimeException failure) {
                        throw ControlEvents.confidentialFailure("Confidential validation failed", failure);
                    } finally {
                        erase(units);
                    }
                }
            } else {
                for (Rule rule : rules) {
                    String error = rule instanceof BuiltIn builtIn ? builtIn.test.apply(field.value(), messages)
                            : rule.check(field.value());
                    if (error != null) {
                        return error;
                    }
                }
            }
            return null;
        }

        void preserveSecret(Draft.Part part) {
            if (inspected == null || !field.matchesSecret(inspected)) {
                erase(inspected);
                inspected = field.copySecret();
                if (error(UiOptions.DEFAULT.messages()) == null) {
                    erase(accepted);
                    accepted = field.copySecret();
                }
            }
            char[] last = accepted == null ? baseline : accepted;
            if (!field.matchesSecret(last) && inactive(part)) {
                field.setSecret(last);
                field.validation(null);
                erase(inspected);
                inspected = field.copySecret();
            }
        }
    }

    private static void erase(char[] units) {
        if (units != null) {
            java.util.Arrays.fill(units, '\0');
        }
    }

    private static boolean inactive(Draft.Part part) {
        return part.enabled() != null && !part.enabled().getAsBoolean()
                || part.visible() != null && !part.visible().getAsBoolean();
    }

    Runnable draftChecks(List<Draft.Part> parts) {
        List<Runnable> checks = new ArrayList<>();
        for (Draft.Part part : parts) {
            if (part.enabled() == null && part.visible() == null) {
                continue;
            }
            for (Entry entry : fields) {
                if (entry.field == part.node().view) {
                    checks.add(() -> preserveValid(entry, part));
                    break;
                }
            }
        }
        return checks.isEmpty() ? null : () -> checks.forEach(Runnable::run);
    }

    private static void preserveValid(Entry entry, Draft.Part part) {
        if (entry.field.masked()) {
            entry.preserveSecret(part);
            return;
        }
        String value = entry.field.value();
        if (!value.equals(entry.checked)) {
            entry.checked = value;
            if (entry.error(UiOptions.DEFAULT.messages()) == null) {
                entry.valid = value;
            }
        }
        if (!value.equals(entry.valid) && inactive(part)) {
            entry.field.value(entry.valid);
            entry.field.validation(null);
            entry.checked = entry.valid;
        }
    }

    private final List<Entry> fields = new ArrayList<>();
    private final ControlEvents events = new ControlEvents();
    private Delivery.Signal<Observation.FormChange> changes;
    private List<String> diagnostics = List.of();
    private boolean dirty;

    /**
     * Compares registered values with their registration or last clean snapshot.
     *
     * @return true if any registered value differs
     */
    public boolean dirty() {
        return fields.stream().anyMatch(Entry::dirty);
    }

    /**
     * Replaces each registered baseline with the current value after loading a record. Superseded
     * confidential snapshots are cleared and a dirty notification follows only if the flag changes.
     */
    public void markClean() {
        Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
        try {
            for (Entry entry : fields) {
                entry.reset();
            }
            updateDirty();
        } finally {
            events.end(prior);
        }
    }

    private void updateDirty() {
        boolean next = dirty();
        if (next != dirty) {
            dirty = next;
            publish(Observation.FormKind.DIRTY);
        }
    }

    /**
     * Observes validation results and field IDs on the owner thread.
     *
     * @param listener observer
     * @return scoped registration
     */
    @Override public Observation.Subscription observeForm(java.util.function.Consumer<Observation.FormChange> listener) {
        if (changes == null) {
            changes = events.signal();
        }
        boolean first = !changes.active();
        Observation.Subscription registration = changes.subscribe(listener);
        if (first) {
            dirty = dirty();
            fields.forEach(this::track);
        }
        return () -> {
            registration.close();
            if (!changes.active()) {
                untrack();
            }
        };
    }

    private void publish(Observation.FormKind kind) {
        if (changes != null && changes.active()) {
            changes.emit(new Observation.FormChange(this, kind, dirty, diagnostics, events.cause()));
        }
    }

    private void track(Entry entry) {
        entry.field.events.trackForm(this);
    }

    void changed(Delivery owner) {
        if (changes != null && changes.active()) {
            events.bind(owner, null);
            updateDirty();
        }
    }

    private void untrack() {
        for (Entry entry : fields) {
            if (!entry.field.masked()) {
                entry.field.events.untrackForm(this);
            }
        }
    }

    void detach() {
        events.detach();
        for (Entry entry : fields) {
            entry.field.events.untrackForm(this);
            entry.release();
        }
        if (fields.stream().anyMatch(entry -> entry.field.masked())) {
            fields.clear();
            diagnostics = List.of();
            dirty = false;
        }
    }

    /**
     * Releases validation registrations and erases all form-owned snapshots.
     * Call on the owner thread when a standalone form is no longer needed.
     * The form does not own its fields. Draft closure and confidential field
     * disposal also release these snapshots.
     */
    @Override public void close() {
        events.delivery().check();
        detach();
        fields.clear();
        diagnostics = List.of();
        dirty = false;
    }

    List<String> diagnostics() {
        return diagnostics;
    }

    /**
     * Creates an empty form.
     * Register the fields in the order in which validation should visit them.
     */
    public InputForm() {}

    /**
     * Requires a nonblank value with a bounded trimmed length.
     *
     * @param maximum maximum number of UTF-16 units after stripping whitespace
     * @return rule for required input
     * @throws IllegalArgumentException for a limit outside 1 through 128
     */
    public static Rule required(int maximum) {
        if (maximum < 1 || maximum > 128) {
            throw new IllegalArgumentException("Expected a limit of 1–128");
        }
        return new BuiltIn((value, messages) -> {
            int first = 0;
            int last = value.length();
            while (first < last && Character.isWhitespace(value.charAt(first))) {
                first++;
            }
            while (last > first && Character.isWhitespace(value.charAt(last - 1))) {
                last--;
            }
            return first == last || last - first > maximum
                    ? messages.format("validation.required", maximum) : null;
        });
    }

    /**
     * Checks a fixed-width template. A matches an ASCII letter, # a digit,
     * and ? either. Other printable ASCII characters are literal.
     *
     * @param pattern template of 1 through 112 printable ASCII characters
     * @return rule matching the entire input
     * @throws IllegalArgumentException for an invalid pattern
     * @throws NullPointerException for a null pattern
     */
    public static Rule template(String pattern) {
        if (pattern.isEmpty() || pattern.length() > 112
                || pattern.chars().anyMatch(ch -> ch < 32 || ch > 126)) {
            throw new IllegalArgumentException("Invalid input template");
        }
        return new BuiltIn((value, messages) -> matches(pattern, value) ? null : messages.format("validation.expected", pattern));
    }

    private static boolean matches(String pattern, CharSequence value) {
        if (value.length() != pattern.length()) {
            return false;
        }
        for (int i = 0; i < pattern.length(); i++) {
            char ch = value.charAt(i);
            boolean letter = ch >= 'a' && ch <= 'z' || ch >= 'A' && ch <= 'Z';
            boolean digit = ch >= '0' && ch <= '9';
            boolean valid = switch (pattern.charAt(i)) {
                case 'A' -> letter;
                case '#' -> digit;
                case '?' -> letter || digit;
                default -> ch == pattern.charAt(i);
            };
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    /**
     * Allows an empty field and otherwise applies the supplied rule.
     *
     * @param rule validation for a nonempty value
     * @return optional rule
     * @throws NullPointerException for a null rule
     */
    public static Rule optional(Rule rule) {
        Objects.requireNonNull(rule);
        if (rule instanceof BuiltIn builtIn) {
            return new BuiltIn((value, messages) -> value.isEmpty() ? null : builtIn.test().apply(value, messages));
        }
        return value -> value.isEmpty() ? null : rule.check(value);
    }

    /**
     * Registers an existing field. Use the same ID as its leaf or annotated part.
     * Built-in required, template and optional rules inspect confidential data
     * in mutable storage. Custom String rules are rejected on masked fields.
     * Use secretField for application-defined confidential validation.
     *
     * @param id field ID in the active scope
     * @param field field to validate
     * @param rules one to sixteen rules, checked in order until the first error
     * @return this form
     * @throws IllegalArgumentException for duplicates, invalid IDs or exceeded limits
     * @throws NullPointerException for null arguments
     */
    public InputForm field(String id, Controls.Field field, Rule... rules) {
        List<Rule> ordinary = List.of(rules);
        if (field.masked()) {
            List<SecretRule> confidential = new ArrayList<>();
            for (Rule rule : ordinary) {
                if (!(rule instanceof BuiltIn builtIn)) {
                    throw new IllegalArgumentException("Use secretField for confidential validation");
                }
                confidential.add(builtIn::valid);
            }
            return register(id, field, List.of(), confidential);
        }
        return register(id, field, ordinary, List.of());
    }

    /**
     * Registers ordered confidential checks. A failed rule produces a generic
     * diagnostic and stops checks for this field. The form owns its baseline
     * until markClean, detachment or close. Use field with the built-in rules
     * when a generated binding supplies a required or template constraint.
     *
     * @param id matching leaf ID
     * @param field confidential editor
     * @param rules one to sixteen checks in evaluation order
     * @return this form
     * @throws IllegalArgumentException for an ordinary field, duplicate or invalid registration
     * @throws NullPointerException for a null argument
     */
    public InputForm secretField(String id, Controls.Field field, SecretRule... rules) {
        if (!field.masked()) {
            throw new IllegalArgumentException("Expected a confidential field");
        }
        return register(id, field, List.of(), List.of(rules));
    }

    private InputForm register(String id, Controls.Field field, List<Rule> rules, List<SecretRule> secretRules) {
        Controls.caption(id);
        int count = rules.size() + secretRules.size();
        if (fields.size() >= 256 || count < 1 || count > 16
                || fields.stream().anyMatch(entry -> entry.id.equals(id) || entry.field == field)) {
            throw new IllegalArgumentException("Invalid form field or rule count");
        }
        Entry entry = new Entry(id, field, rules, secretRules);
        fields.add(entry);
        if (field.masked() || changes != null && changes.active()) {
            track(entry);
        }
        return this;
    }

    /**
     * Updates diagnostics and focuses the first invalid field. Disabled fields are skipped.
     *
     * @param root owner of the current form
     * @return true if all enabled fields passed
     * @throws IllegalArgumentException for an invalid diagnostic or an unavailable focus target
     * @throws IllegalStateException for a closed root or a different thread
     * @throws NullPointerException for a null root
     */
    public boolean validate(Root root) {
        Objects.requireNonNull(root);
        events.bind(root.delivery(), null);
        Observation.Cause prior = events.begin(Observation.Cause.PROGRAMMATIC);
        try {
            return check(root);
        } finally {
            events.end(prior);
        }
    }

    private boolean check(Root root) {
        dirty = dirty();
        String first = null;
        List<String> errors = new ArrayList<>();
        for (Entry entry : fields) {
            String error = null;
            if (entry.field.focusable() && root.eligible(entry.id)) {
                error = entry.error(root.messages());
                if (error != null) {
                    errors.add(entry.id);
                    if (first == null) {
                        first = entry.id;
                    }
                }
            }
            entry.field.validation(error);
        }
        if (first != null) {
            root.focus(first);
        }
        if (!diagnostics.equals(errors)) {
            diagnostics = List.copyOf(errors);
            publish(Observation.FormKind.DIAGNOSTICS);
        }
        publish(Observation.FormKind.VALIDATED);
        return first == null;
    }
}
