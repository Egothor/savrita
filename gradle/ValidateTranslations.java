/*
 * Copyright (c) 2026, Leo Galambos
 * SPDX-License-Identifier: BSD-3-Clause
 * See LICENSE in the project root for the full terms.
 */

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the supplied UTF-8 property files with the JDK's actual escape and
 * continuation rules. Duplicate keys are detected after decoding.
 */
final class ValidateTranslations {
    private static final Pattern ARGUMENT = Pattern.compile("\\{(\\d+)(?:,([^{}]+))?}");
    private static final Pattern BUNDLE = Pattern.compile("messages(?:_[a-zA-Z0-9_]+)?\\.properties");

    private ValidateTranslations() {}

    private static Properties read(Path file) throws IOException {
        Properties data = new Properties() {
            @Override public synchronized Object put(Object key, Object value) {
                if (containsKey(key)) {
                    throw new IllegalArgumentException(file + ": duplicate key " + key);
                }
                return super.put(key, value);
            }
        };
        try (Reader reader = Files.newBufferedReader(file)) {
            data.load(reader);
        } catch (IllegalArgumentException | IOException failure) {
            throw new IllegalArgumentException(file + ": " + failure.getMessage(), failure);
        }
        return data;
    }

    private static List<String> arguments(String value) {
        MessageFormat format = new MessageFormat(value, Locale.ROOT);
        List<String> result = new ArrayList<>();
        Matcher matcher = ARGUMENT.matcher(format.toPattern());
        while (matcher.find()) {
            if (Integer.parseInt(matcher.group(1)) > 15) {
                throw new IllegalArgumentException("Excessive argument index");
            }
            result.add(matcher.group());
        }
        result.sort(String::compareTo);
        return result;
    }

    private static void validate(Path file, Properties base, boolean complete) throws IOException {
        Properties actual = read(file);
        TreeSet<String> missing = new TreeSet<>(base.stringPropertyNames());
        missing.removeAll(actual.stringPropertyNames());
        if (!missing.isEmpty()) {
            System.out.println(file + ": missing " + missing);
            if (complete) {
                throw new IllegalArgumentException("Incomplete reference bundle: " + file);
            }
        }
        for (String key : new TreeSet<>(actual.stringPropertyNames())) {
            String value = actual.getProperty(key);
            String original = base.getProperty(key);
            if (original == null) {
                throw new IllegalArgumentException(file + ": unknown or obsolete key " + key);
            }
            if (value.isBlank() || value.length() > 4096 || value.codePoints().anyMatch(cp ->
                    Character.isISOControl(cp) || Character.getType(cp) == Character.SURROGATE
                    || cp == 0x2028 || cp == 0x2029 || cp >= 0x202a && cp <= 0x202e
                    || cp >= 0x2066 && cp <= 0x2069)) {
                throw new IllegalArgumentException(file + ": unsafe value " + key);
            }
            if (key.startsWith("toggle.") && value.length() > 3) {
                throw new IllegalArgumentException(file + ": switch exceeds three units " + key);
            }
            if (ARGUMENT.matcher(original).find()) {
                try {
                    if (!arguments(original).equals(arguments(value))) {
                        throw new IllegalArgumentException("Argument mismatch");
                    }
                } catch (IllegalArgumentException failure) {
                    throw new IllegalArgumentException(file + ": " + key + ": " + failure.getMessage(), failure);
                }
            }
        }
        System.out.println(file + ": " + actual.size() + " of " + base.size());
    }

    /**
     * Validates every supplied message bundle in the owning directory.
     *
     * @param args directory paths containing a base and Czech reference
     * @throws IOException if a directory cannot be read
     * @throws IllegalArgumentException for invalid content or incomplete references
     */
    public static void main(String[] args) throws IOException {
        for (String arg : args) {
            Path directory = Path.of(arg);
            Properties base = read(directory.resolve("messages.properties"));
            if (base.isEmpty() || !Files.isRegularFile(directory.resolve("messages_cs.properties"))) {
                throw new IllegalArgumentException("Missing reference messages in " + directory);
            }
            try (java.util.stream.Stream<Path> files = Files.list(directory)) {
                for (Path file : files.sorted().toList()) {
                    String name = file.getFileName().toString();
                    if (BUNDLE.matcher(name).matches()) {
                        validate(file, base, name.equals("messages_cs.properties"));
                    }
                }
            }
        }
    }
}
