/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

package org.egothor.savrita.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;

/**
 * Immutable startup messages. Standard locale candidates fall back per key
 * to the English base. The process default locale is never consulted.
 */
public final class Messages {
    private static final String BASE = "org.egothor.savrita.ui.messages";
    private static final ResourceBundle.Control CONTROL =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);
    private final Locale locale;
    private final Map<String, String> values;

    private Messages(Locale locale, Map<String, String> values) {
        this.locale = locale;
        this.values = Map.copyOf(values);
    }

    /**
     * Loads the framework bundle once for the requested locale.
     *
     * @param locale requested application locale
     * @return immutable messages for the application lifetime
     * @throws MissingResourceException if the base is absent
     * @throws UncheckedIOException for an unreadable or malformed UTF-8 resource
     */
    public static Messages forLocale(Locale locale) {
        return load(Messages.class, BASE, locale);
    }

    /**
     * Loads an application-owned properties bundle using the declaring class
     * as the resource anchor, including when it belongs to a named module.
     *
     * @param anchor class in the supplying module or class loader
     * @param base fully qualified bundle name without suffix
     * @param locale locale for candidate selection and declared formats
     * @return independent immutable bundle
     * @throws MissingResourceException if the base is absent
     * @throws UncheckedIOException on malformed UTF-8 or read failure
     * @throws IllegalArgumentException for unsafe content or excessive entries
     */
    public static Messages load(Class<?> anchor, String base, Locale locale) {
        Objects.requireNonNull(anchor);
        Objects.requireNonNull(locale);
        Map<String, String> entries = new LinkedHashMap<>();
        List<Locale> candidates = CONTROL.getCandidateLocales(base, locale);
        for (Locale candidate : candidates.reversed()) {
            String name = CONTROL.toResourceName(CONTROL.toBundleName(base, candidate), "properties");
            try (InputStream stream = anchor.getResourceAsStream("/" + name)) {
                if (stream == null) {
                    if (candidate.equals(Locale.ROOT)) {
                        throw new MissingResourceException("Missing English base", base, "");
                    }
                    continue;
                }
                PropertyResourceBundle bundle = new PropertyResourceBundle(
                        new InputStreamReader(stream, StandardCharsets.UTF_8.newDecoder()));
                for (String key : bundle.keySet()) {
                    String value = bundle.getString(key);
                    if (value.length() > 4096 || key.startsWith("toggle.") && value.length() > 3
                            || value.codePoints().anyMatch(Messages::unsafe)) {
                        throw new IllegalArgumentException("Invalid message: " + key);
                    }
                    entries.put(key, value);
                    if (entries.size() > 2048) {
                        throw new IllegalArgumentException("Too many messages");
                    }
                }
            } catch (IOException failure) {
                throw new UncheckedIOException(name, failure);
            }
        }
        return new Messages(locale, entries);
    }

    static boolean unsafe(int cp) {
        return Character.isISOControl(cp) || Character.getType(cp) == Character.SURROGATE
                || cp == 0x2028 || cp == 0x2029 || cp >= 0x202a && cp <= 0x202e
                || cp >= 0x2066 && cp <= 0x2069;
    }

    /**
     * Returns the selected locale, including region and script.
     *
     * @return explicit locale
     */
    public Locale locale() {
        return locale;
    }

    /**
     * Reads a literal without interpreting quotes or braces.
     *
     * @param key stable message key
     * @return resolved text
     * @throws MissingResourceException for an unknown key
     */
    public String text(String key) {
        String value = values.get(key);
        if (value == null) {
            throw new MissingResourceException("Unknown message", BASE, key);
        }
        return value;
    }

    /**
     * Formats a declared parameter pattern with the selected locale.
     *
     * @param key pattern key
     * @param arguments positional values in declaration order
     * @return formatted text
     * @throws IllegalArgumentException for invalid patterns or argument types
     * @throws MissingResourceException for an unknown key
     */
    public String format(String key, Object... arguments) {
        return new MessageFormat(text(key), locale).format(arguments);
    }

    /**
     * Supplies resolved application captions to generated actions and forms.
     *
     * @return immutable label map
     */
    public Map<String, String> labels() {
        return values;
    }
}
