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

import java.util.Map;
import org.egothor.savrita.terminal.FunctionKey;

/**
 * Immutable presentation overrides for a generated window, action set or form.
 *
 * @param labels translations indexed by label key, each nonblank and at most 128 UTF-16 units
 * @param shortcuts function keys indexed by command ID, with {@link FunctionKey#NONE} to unbind
 * @param messages immutable framework messages for the shell
 * @param catalogue available themes for generated system shells
 */
public record UiOptions(Map<String, String> labels, Map<String, FunctionKey> shortcuts, Messages messages,
                        org.egothor.savrita.style.ThemeCatalogue catalogue) {
    /**
     * Uses declared captions and keys.
     * Both override maps are empty.
     */
    public static final UiOptions DEFAULT = new UiOptions(Map.of(), Map.of());

    /**
     * Uses English framework messages with explicit caption and key overrides.
     *
     * @param labels application caption keys
     * @param shortcuts command key overrides
     * @throws IllegalArgumentException for invalid captions
     * @throws NullPointerException for null maps or entries
     */
    public UiOptions(Map<String, String> labels, Map<String, FunctionKey> shortcuts) {
        this(labels, shortcuts, Messages.forLocale(java.util.Locale.ENGLISH));
    }

    /**
     * Uses the built-in catalogue and explicit framework language.
     *
     * @param labels application caption keys
     * @param shortcuts command key overrides
     * @param messages framework messages selected at startup
     * @throws IllegalArgumentException for invalid captions
     * @throws NullPointerException for null arguments
     */
    public UiOptions(Map<String, String> labels, Map<String, FunctionKey> shortcuts, Messages messages) {
        this(labels, shortcuts, messages, org.egothor.savrita.style.ThemeCatalogue.builtIns());
    }

    /**
     * Copies the overrides so later map changes cannot affect the presentation.
     *
     * @param labels translations indexed by label key, each nonblank and at most 128 UTF-16 units
     * @param shortcuts function keys indexed by command ID, with {@link FunctionKey#NONE} to unbind
     * @param messages framework messages selected at startup
     * @param catalogue immutable theme choices
     * @throws IllegalArgumentException for a blank or overlong translation
     * @throws NullPointerException for a null map, key or value
     */
    public UiOptions {
        java.util.Objects.requireNonNull(messages);
        java.util.Objects.requireNonNull(catalogue);
        labels = Map.copyOf(labels);
        shortcuts = Map.copyOf(shortcuts);
        labels.values().forEach(Controls::caption);
    }

    /**
     * Resolves a presentation key.
     *
     * @param key translation key or empty for the declared caption
     * @param fallback declared caption returned when the key is empty or absent
     * @return matching override or the supplied fallback
     * @throws NullPointerException for a null translation key
     */
    public String text(String key, String fallback) {
        return key.isEmpty() ? fallback : labels.getOrDefault(key, fallback);
    }

    /**
     * Resolves a command binding before construction of the shared shortcuts.
     *
     * @param id stable command ID
     * @param fallback declared function key used when no override exists
     * @return matching override, including NONE, or the supplied fallback
     * @throws NullPointerException for a null command ID
     */
    public FunctionKey shortcut(String id, FunctionKey fallback) {
        return shortcuts.getOrDefault(id, fallback);
    }
}
