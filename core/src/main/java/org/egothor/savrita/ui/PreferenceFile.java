/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 */

package org.egothor.savrita.ui;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.Preferences.Snapshot;

/**
 * Canonical LF records. Only the bounded schema crosses the file boundary.
 */
final class PreferenceFile {
    // Seven standard records, all B2 assignments and nine extension records.
    private static final int FIELDS = 7 + 128 + 16 + 9;
    private static final int KEY_LIMIT = "heading.".length() + 4 * 128;
    private static final int VALUE_LIMIT = 128;
    // Maximum standard lines including separators and LF, then full key,
    // heading and extension records. NONE is the longest function key.
    private static final int STANDARD_BYTES = 69 + 71 + 15 + 12 + 17 + 75 + 10;
    static final int LIMIT = STANDARD_BYTES + 128 * (4 + 512 + 1 + 4 + 1)
            + 16 * (8 + 512 + 1 + 1 + 1) + 9 * (KEY_LIMIT + 1 + VALUE_LIMIT + 1);
    private static final HexFormat HEX = HexFormat.of();
    private final String namespace;
    private final String scalar;

    PreferenceFile(String namespace, String scalar) {
        this.namespace = identifier(namespace);
        this.scalar = identifier(scalar);
    }

    static String identifier(String id) {
        if (id.length() > 64 || !id.matches("[A-Za-z][A-Za-z0-9_-]*")) {
            throw invalid();
        }
        return id;
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid preference data");
    }

    byte[] encode(Snapshot value) {
        Map<String, String> fields = new TreeMap<>();
        fields.put("version", "3");
        fields.put("app", namespace);
        fields.put("theme", value.theme());
        fields.put("glyph", value.glyph());
        fields.put("workspace", value.workspace().name());
        fields.put("language", value.language());
        fields.put("scalar." + scalar, Integer.toString(value.scalar()));
        value.commands().forEach((id, key) -> fields.put("key." + encodeId(id), key.name()));
        value.headings().forEach((id, letter) -> fields.put("heading." + encodeId(id),
                letter == 0 ? "-" : letter.toString()));
        StringBuilder text = new StringBuilder();
        fields.forEach((key, item) -> text.append(key).append('=').append(item).append('\n'));
        byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length > LIMIT || fields.size() > FIELDS) {
            throw invalid();
        }
        return bytes;
    }

    Snapshot decode(byte[] bytes, int defaultScalar) {
        Map<String, String> fields = parse(bytes);
        String version = take(fields, "version");
        if (!namespace.equals(take(fields, "app")) || !java.util.Set.of("1", "2", "3").contains(version)) {
            throw invalid();
        }
        String theme = take(fields, "theme");
        String glyph = take(fields, "glyph");
        String language = take(fields, "language");
        Application.Workspace workspace = Application.Workspace.valueOf(take(fields, "workspace"));
        int number = defaultScalar;
        if (!version.equals("1")) {
            String value = take(fields, "scalar." + scalar);
            number = Integer.parseInt(value);
            if (!Integer.toString(number).equals(value)) {
                throw invalid();
            }
        }
        Map<String, FunctionKey> commands = new LinkedHashMap<>();
        Map<String, Character> headings = new LinkedHashMap<>();
        fields.forEach((key, value) -> {
            if (key.startsWith("key.")) {
                commands.put(decodeId(key.substring(4), version), FunctionKey.valueOf(value));
            } else if (key.startsWith("heading.")) {
                if (value.length() != 1) {
                    throw invalid();
                }
                headings.put(decodeId(key.substring(8), version), value.equals("-") ? '\0' : value.charAt(0));
            } else if (!key.startsWith("x.") || key.length() == 2) {
                throw invalid();
            }
        });
        return new Snapshot(theme, glyph, workspace, language, commands, headings, number);
    }

    // Encode Java code units directly. Charset conversion would replace isolated
    // surrogates and merge distinct B2 identifiers. No normalization is applied.
    private static String encodeId(String id) {
        StringBuilder result = new StringBuilder(id.length() * 4);
        for (int i = 0; i < id.length(); i++) {
            result.append(HEX.toHexDigits(id.charAt(i)));
        }
        return result.toString();
    }

    private static String decodeId(String token, String version) {
        if (!version.equals("3")) {
            return identifier(token);
        }
        if (token.length() > 512 || token.length() % 4 != 0 || !token.matches("[0-9a-f]+")) {
            throw invalid();
        }
        StringBuilder result = new StringBuilder(token.length() / 4);
        for (int i = 0; i < token.length(); i += 4) {
            result.append((char) HexFormat.fromHexDigits(token, i, i + 4));
        }
        return Controls.caption(result.toString());
    }

    private static String take(Map<String, String> fields, String name) {
        String value = fields.remove(name);
        if (value == null) {
            throw invalid();
        }
        return value;
    }

    private static Map<String, String> parse(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > LIMIT || bytes[bytes.length - 1] != '\n') {
            throw invalid();
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException failure) {
            throw new IllegalArgumentException("Invalid UTF-8", failure);
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : text.lines().toList()) {
            int split = line.indexOf('=');
            if (split < 1 || split > KEY_LIMIT || line.length() - split > VALUE_LIMIT + 1 || fields.size() == FIELDS) {
                throw invalid();
            }
            String key = line.substring(0, split);
            String value = line.substring(split + 1);
            if (!key.matches("[A-Za-z0-9_.-]+") || !value.matches("[A-Za-z0-9_-]+")
                    || fields.putIfAbsent(key, value) != null) {
                throw invalid();
            }
        }
        if (text.indexOf('\r') >= 0) {
            throw invalid();
        }
        return fields;
    }
}
