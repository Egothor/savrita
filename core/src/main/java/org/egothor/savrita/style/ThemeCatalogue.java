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

package org.egothor.savrita.style;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Immutable ordered theme choices for one application. Construction does not
 * evaluate factories. Create themes on the owner thread that will use them.
 */
public final class ThemeCatalogue {
    /**
     * A stable identifier, visible caption and factory for a single color theme.
     *
     * @param id ASCII letter followed by up to 63 ASCII letters, digits, underscores or hyphens
     * @param displayName nonblank caption of at most 128 UTF-16 units without controls
     * @param factory supplier of a validated theme
     */
    public record Entry(String id, String displayName, Supplier<Theme> factory) {
        /**
         * Validates the identifier and caption without invoking the factory.
         *
         * @throws IllegalArgumentException for invalid identifiers or captions
         * @throws NullPointerException for a null argument
         */
        public Entry {
            Objects.requireNonNull(factory);
            if (!id.matches("[A-Za-z][A-Za-z0-9_-]{0,63}") || displayName.isBlank()
                    || displayName.length() > 128 || displayName.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Invalid theme entry");
            }
        }

        /**
         * Creates the selected theme on the calling thread.
         * The factory supplies the actual theme. Construction is deferred until the caller selects it.
         *
         * @return the supplied theme
         * @throws NullPointerException if the factory returns null
         */
        public Theme create() {
            return Objects.requireNonNull(factory.get());
        }
    }

    private final List<Entry> entries;

    private ThemeCatalogue(List<Entry> entries) {
        this.entries = List.copyOf(entries);
    }

    /**
     * Returns the core themes in display order.
     * The catalogue contains Modern Dark and Modern Light. Compose application entries with with.
     *
     * @return Modern Dark and Modern Light
     */
    public static ThemeCatalogue builtIns() {
        return new ThemeCatalogue(List.of(new Entry("modernDark", "Modern Dark", Theme::modernDark),
                new Entry("modernLight", "Modern Light", Theme::modernLight)));
    }

    /**
     * Reads a trusted, explicitly selected stylesheet at startup. The
     * returned catalogue retains validated text and never reopens the file.
     * Call outside painting and interactive input handling.
     *
     * @param id unique catalogue identifier
     * @param name display caption
     * @param path user-authorized regular file
     * @return independent catalogue containing the imported stylesheet
     * @throws java.io.IOException if the file cannot be read
     * @throws IllegalArgumentException for duplicate IDs or unsupported CSS
     */
    public ThemeCatalogue withFile(String id, String name, java.nio.file.Path path) throws java.io.IOException {
        if (!java.nio.file.Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new java.io.IOException("Expected a regular theme file");
        }
        try (java.io.InputStream input = java.nio.file.Files.newInputStream(path,
                java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            String css = Theme.decode(input.readNBytes(16385)).source();
            return with(new Entry(id, name, () -> new Theme(css)));
        }
    }

    /**
     * Appends an application choice without modifying this catalogue.
     * The returned catalogue preserves earlier ordering and rejects duplicate IDs. Existing menus keep their
     * own catalogue.
     *
     * @param entry new choice
     * @return independent catalogue in insertion order
     * @throws IllegalArgumentException for a duplicate ID
     * @throws NullPointerException for null
     */
    public ThemeCatalogue with(Entry entry) {
        Objects.requireNonNull(entry);
        if (entries.stream().anyMatch(existing -> existing.id().equals(entry.id()))) {
            throw new IllegalArgumentException("Duplicate theme ID");
        }
        List<Entry> result = new ArrayList<>(entries);
        result.add(entry);
        return new ThemeCatalogue(result);
    }

    /**
     * Enumerates the available choices without creating any themes.
     * The list is immutable and includes application entries in composition order.
     *
     * @return immutable ordered entries
     */
    public List<Entry> entries() {
        return entries;
    }

    /**
     * Looks up a choice by its case-sensitive stable identifier.
     * Use a stable ID from entries. The lookup never invokes a theme factory.
     *
     * @param id theme identifier
     * @return matching entry
     * @throws IllegalArgumentException for an unknown ID
     * @throws NullPointerException for null
     */
    public Entry entry(String id) {
        Objects.requireNonNull(id);
        return entries.stream().filter(entry -> entry.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown theme ID"));
    }
}
