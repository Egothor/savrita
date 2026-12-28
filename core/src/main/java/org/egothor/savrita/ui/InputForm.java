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
public final class InputForm {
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

    private static final class Entry {
        final String id;
        final Controls.Field field;
        final List<Rule> rules;
        String valid;
        String checked;

        Entry(String id, Controls.Field field, List<Rule> rules) {
            this.id = id;
            this.field = field;
            this.rules = rules;
            valid = field.value();
        }

        String error() {
            for (Rule rule : rules) {
                String error = rule.check(field.value());
                if (error != null) {
                    return error;
                }
            }
            return null;
        }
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
        String value = entry.field.value();
        if (!value.equals(entry.checked)) {
            entry.checked = value;
            if (entry.error() == null) {
                entry.valid = value;
            }
        }
        if (!value.equals(entry.valid) && (part.enabled() != null && !part.enabled().getAsBoolean()
                || part.visible() != null && !part.visible().getAsBoolean())) {
            entry.field.value(entry.valid);
            entry.field.validation(null);
            entry.checked = entry.valid;
        }
    }

    private final List<Entry> fields = new ArrayList<>();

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
        return value -> {
            String trimmed = value.strip();
            return trimmed.isEmpty() || trimmed.length() > maximum
                    ? "Enter 1 to " + maximum + " characters" : null;
        };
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
        return value -> matches(pattern, value) ? null : "Expected " + pattern;
    }

    private static boolean matches(String pattern, String value) {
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
        return value -> value.isEmpty() ? null : rule.check(value);
    }

    /**
     * Registers an existing field. Use the same ID as its leaf or annotated part.
     *
     * @param id field ID in the active scope
     * @param field field to validate
     * @param rules one to sixteen rules, checked in order until the first error
     * @return this form
     * @throws IllegalArgumentException for duplicates, invalid IDs or exceeded limits
     * @throws NullPointerException for null arguments
     */
    public InputForm field(String id, Controls.Field field, Rule... rules) {
        Controls.caption(id);
        Objects.requireNonNull(field);
        if (fields.size() >= 256 || rules.length < 1 || rules.length > 16
                || fields.stream().anyMatch(entry -> entry.id.equals(id) || entry.field == field)) {
            throw new IllegalArgumentException("Invalid form field or rule count");
        }
        fields.add(new Entry(id, field, List.of(rules)));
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
        String first = null;
        for (Entry entry : fields) {
            String error = null;
            if (entry.field.focusable() && root.eligible(entry.id)) {
                error = entry.error();
                if (error != null && first == null) {
                    first = entry.id;
                }
            }
            entry.field.validation(error);
        }
        if (first != null) {
            root.focus(first);
        }
        return first == null;
    }
}
