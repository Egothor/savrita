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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resolves Savrita stylesheet rules into immutable styles on the owning UI thread.
 * Construct a candidate before replacing the active theme. Validation covers even unused rules.
 *
 * <p>Each rule has a selector and a braced list of declarations. Separate declarations
 * with semicolons and join each property name to its value with a colon. Identifiers
 * start with an ASCII letter and continue with ASCII letters, digits, underscores
 * or hyphens. Names are case-sensitive. A selector may start with a type followed
 * by class (.name), ID (#name) and state (:name) components in any order. At least
 * one component is required. There is no whitespace between components. The
 * highest count of IDs, then classes plus states, then types wins per property.
 * Later declarations win ties. Only :root may declare --name variables. A whole
 * value may be var(--name), including in another variable declaration.
 *
 * <p>Color, background-color and border-color accept {@code #RRGGBB}, default, black,
 * white, red, green, blue, yellow, cyan or magenta. Only background-color accepts
 * transparent. Background-extent accepts box (default) or text. For a leaf or
 * semantic drawing area, text limits the background to cells written by the view.
 * Font-weight accepts normal or bold. Underline, reverse and dim
 * accept true or false. Padding and gap are decimal counts of 0 through 65536
 * cells. Gap requires separation:space for the same selector. Separation accepts
 * none, surface, space, line, auto or adaptive. Border-style accepts none or line.
 * Shadow accepts true or false.
 * Transient states can set only colors, background extent and text attributes.
 *
 * <p>Limits are 16384 UTF-8 bytes, 128 rules, 128 characters and eight components
 * per selector, 16 variables per reference chain and 256 cached semantic keys.
 * The owning UI thread must perform all style resolution.
 */
public final class Theme {
    /**
     * Creates a fresh modern dark theme for the calling UI thread.
     *
     * @return dark workspace, window and control styles
     */
    public static Theme modernDark() {
        return modern("Modern Dark", """
                :root {
                    --workspace: #111B2B; --paper: #263445; --ink: #F1F4F7; --edge: #81C3C9;
                    --title: #086B73; --inactive: #46546A; --control: #101D2A; --entry: #C6F6FB;
                    --accent: #6FE4D7; --hold: #4B4052; --quiet: #303943; --muted: #B5C4D1;
                    --command: #364F6A; --action: #FFCC66; --actionInk: #302008;
                    --list: #1B2939; --selection: #135D53; --preview: #654516;
                    --menu: #324255; --bar: #192D3E; --warning: #FFD787; --error: #FF9B95;
                    --errorBg: #582D38; --rule: #8AA2B6; --focus: #12474F; --aside: #1D2E3D
                }
                """);
    }

    /**
     * Creates the light modern workspace.
     *
     * @return light workspace, window and control styles
     */
    public static Theme modernLight() {
        return modern("Modern Light", """
                :root {
                    --workspace: #F5F7FA; --paper: #FFFCF5; --ink: #18283B; --edge: #136779;
                    --title: #155B76; --inactive: #566578; --control: #E1F1FA; --entry: #102E45;
                    --accent: #006E62; --hold: #EFE6F4; --quiet: #E2E5E8; --muted: #303B42;
                    --command: #D1E1EC; --action: #FFCE63; --actionInk: #332208;
                    --list: #FFFFFF; --selection: #C0EADB; --preview: #FFE5AA;
                    --menu: #D4E1EA; --bar: #D7EBE8; --warning: #815000; --error: #922936;
                    --errorBg: #FFE1E0; --rule: #486679; --focus: #C5EBEE; --aside: #E7EDF2
                }
                """);
    }

    private static Theme modern(String name, String colors) {
        // Resolve focus on the active semantic role. Structural surfaces retain their base ink.
        return new Theme(colors + """
                :root { background-color: var(--workspace); color: var(--ink) }
                split { separation: none }
                .panes { separation: auto }
                .side { background-color: var(--aside) }
                .info { background-color: var(--aside) }
                .bar { color: var(--accent); font-weight: bold }
                .track { color: var(--muted) }
                .displayLabel:disabled { color: var(--muted); background-color: var(--quiet); dim: false }
                .secondaryBar { color: var(--warning) }
                .displayLabel { color: var(--muted) }
                .syntaxKeyword { color: var(--accent); font-weight: bold }
                .syntaxNumber { color: var(--warning) }
                .syntaxString { color: var(--edge) }
                .syntaxComment { color: var(--muted) }
                .displayError { color: var(--error); background-color: var(--errorBg); font-weight: bold }
                .header { background-color: var(--bar); font-weight: bold }
                .menubar { background-color: var(--menu); font-weight: bold }
                .system { background-color: var(--action); color: var(--actionInk); font-weight: bold }
                .footer { background-color: var(--bar) }
                .clock { color: var(--accent); font-weight: bold }
                .statusHint { color: var(--accent); font-weight: bold }
                .shortcutKey { background-color: var(--action); color: var(--actionInk); font-weight: bold }
                .shortcutCaption { color: var(--ink) }
                .window { background-color: var(--paper); border-style: line; border-color: var(--edge) }
                .dialog { background-color: var(--paper); border-style: line; border-color: var(--edge) }
                .formSurface { background-color: var(--paper); border-style: line; border-color: var(--edge) }
                .window:selected { color: var(--ink); border-color: var(--edge); font-weight: normal }
                .window:disabled { color: var(--ink); border-color: var(--rule); dim: false }
                .windowTitle { font-weight: bold; color: white; background-color: var(--title) }
                .windowTitle:disabled { background-color: var(--inactive); color: white; dim: false; font-weight: normal }
                .windowFooter:disabled { color: var(--muted); dim: false }
                .windowFooter:selected { color: var(--accent) }
                .windowTitle:selected { color: white }
                .frameControl:selected { color: white }
                .frameControl:disabled { color: white; dim: false }
                .windowClose:selected { color: #FFE1A8 }
                .windowFooter { color: var(--rule); dim: false }
                .popup { background-color: var(--list); color: var(--ink); border-color: var(--edge) }
                .menuItem:disabled { color: var(--muted); dim: false }
                .fieldLabel:disabled { color: var(--muted); dim: false }
                .fieldLabel:readOnly { color: var(--ink); dim: false }
                .memo:readOnly { background-color: var(--hold); color: var(--ink); dim: false }
                .memo:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .shortcut:disabled { color: var(--muted); dim: false }
                .shortcutCaption:disabled { color: var(--muted); dim: false }
                .button:pressed { background-color: var(--action); color: var(--actionInk) }
                .monoFocus:focus { reverse: true }
                .option { color: var(--ink) }
                .optionPreview { background-color: var(--preview); color: var(--ink); font-weight: bold }
                .status { background-color: var(--aside); color: var(--ink) }
                .notice { color: var(--accent) }
                .comboPopup { border-style: line; border-color: var(--edge) }
                .menuItem:focus { background-color: var(--preview); color: var(--ink); font-weight: bold }
                .option:focus { background-color: var(--preview); color: var(--ink); font-weight: bold }
                .menuHint { color: var(--rule) }
                .menuHint:focus { color: var(--ink) }
                .menuSeparator { color: var(--rule) }
                .option:selected { background-color: var(--selection); color: var(--ink); font-weight: bold }
                .option:focus:selected { background-color: var(--selection); color: var(--ink); font-weight: bold }
                .fieldValue { background-color: var(--control); color: var(--entry) }
                .fieldPlaceholder { background-color: var(--control); color: var(--muted) }
                .memo { background-color: var(--control); color: var(--entry) }
                .fieldValue.part:focus { background-color: var(--focus); color: var(--entry); font-weight: bold }
                .memo.part:focus { background-color: var(--focus); color: var(--entry) }
                .fieldValue:readOnly { background-color: var(--hold); color: var(--ink); dim: false }
                .fieldPlaceholder:readOnly { background-color: var(--hold); color: var(--ink); dim: false }
                .fieldValue:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .fieldPlaceholder:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .option:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .fieldLabel { font-weight: bold }
                .fieldError { background-color: var(--errorBg); color: var(--error); font-weight: bold }
                .comboArrow { background-color: var(--command); color: var(--ink); font-weight: bold }
                .comboArrow:focus { background-color: var(--action); color: var(--actionInk) }
                .checkMark { color: var(--accent); font-weight: bold }
                .radioMark { color: var(--accent); font-weight: bold }
                .toggleTrack { background-color: var(--quiet); color: var(--ink) }
                .toggleTrack:selected { background-color: var(--selection); color: var(--ink) }
                .toggleTrack:focus { background-color: var(--preview); color: var(--ink) }
                .toggleTrack:disabled { background-color: var(--quiet); color: var(--muted) }
                .toggleKnob { color: var(--accent); font-weight: bold }
                .sliderTrack { color: var(--rule) }
                .sliderFill { color: var(--accent); font-weight: bold }
                .sliderHandle { color: var(--accent); font-weight: bold }
                .scrollTrack { background-color: var(--aside); color: var(--rule) }
                .scrollThumb { color: var(--accent); font-weight: bold }
                .today { color: var(--accent); font-weight: bold }
                .tableHeader { background-color: var(--menu); color: var(--ink); font-weight: bold }
                .tableHeader:focus { color: var(--accent) }
                .record { color: var(--ink); font-weight: normal }
                .record.optionPreview { background-color: var(--preview); color: var(--ink); font-weight: bold }
                .record:focus { background-color: var(--preview); color: var(--ink); font-weight: bold }
                .record:selected { background-color: var(--selection); color: var(--ink); font-weight: bold }
                .record:focus:selected { background-color: var(--selection); color: var(--ink); font-weight: bold }
                .record:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .tableHeader:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .tab:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .tab:focus:selected { background-color: var(--preview); color: var(--ink) }
                .scrollThumb:focus { color: var(--ink) }
                .scrollThumb:disabled { color: var(--muted); dim: false }
                .scrollTrack:disabled { color: var(--muted); dim: false }
                .treeConnector { color: var(--accent) }
                .button { background-color: var(--command); color: var(--ink); font-weight: bold }
                .button:default { background-color: var(--action); color: var(--actionInk); font-weight: bold }
                .primary { background-color: var(--action); color: var(--actionInk); font-weight: bold }
                .button:focus { background-color: var(--selection); color: var(--ink) }
                .button:focus:default { background-color: var(--action); color: var(--actionInk) }
                .button:disabled { background-color: var(--quiet); color: var(--muted); dim: false }
                .tertiary { background-color: transparent; color: var(--accent) }
                .destructive { background-color: var(--errorBg); color: var(--error) }
                .tab { background-color: var(--menu); color: var(--ink) }
                .tab:selected { background-color: var(--selection); color: var(--ink) }
                :selected { font-weight: bold; color: var(--accent) }
                :focus:selected { font-weight: bold }
                :readOnly { dim: true }
                :default { font-weight: bold }
                :pressed { reverse: true }
                :loading { color: var(--warning) }
                :stale { color: var(--warning); dim: true }
                :error { color: var(--error); font-weight: bold }
                :disabled { dim: true }
                """, name);
    }

    private static final String NAME = "[a-zA-Z][a-zA-Z0-9_-]*";
    private static final Pattern PART = Pattern.compile("([.#:]?)(" + NAME + ")");
    private static final Pattern VARIABLE = Pattern.compile("var\\((--" + NAME + ")\\)");
    private static final Set<String> STATES = Set.of("focus", "selected", "disabled",
            "loading", "error", "stale", "pressed", "readOnly", "default");
    private static final Set<String> GEOMETRY = Set.of("padding", "gap", "separation", "border-style", "shadow");
    private static final Map<String, Integer> COLORS = Map.of(
            "default", -1, "black", 0, "white", 0xffffff, "red", 0xff0000,
            "green", 0x008000, "blue", 0x0000ff, "yellow", 0xffff00,
            "cyan", 0x00ffff, "magenta", 0xff00ff);

    /**
     * Identifies one element for selector matching. An element matches the root
     * selector when its resolved parent is null.
     *
     * <p>Each name starts with an ASCII letter and may contain ASCII letters,
     * digits, underscores and hyphens. The type, ID and entire class list
     * each have a limit of 128 UTF-16 units.
     *
     * @param type type identifier or empty string
     * @param id stable local identifier or empty string
     * @param cssClass space-separated class identifiers or empty string
     * @param states immutable snapshot of focus, selected, disabled, loading, error, stale or pressed
     */
    public record Node(String type, String id, String cssClass, Set<String> states) {
        /**
         * Validates the semantic key and copies the state set.
         *
         * @param type type identifier or empty string
         * @param id stable local identifier or empty string
         * @param cssClass space-separated class identifiers or empty string
         * @param states active transient states, copied into an immutable set
         * @throws IllegalArgumentException for unsupported names, states or overlong keys
         * @throws NullPointerException if a component or state is null
         */
        public Node {
            if (type.length() > 128 || id.length() > 128 || cssClass.length() > 128
                    || !type.isEmpty() && !type.matches(NAME)
                    || !id.isEmpty() && !id.matches(NAME)
                    || !cssClass.isEmpty() && !cssClass.matches(NAME + "(?: +" + NAME + ")*")
                    || states.size() > STATES.size() || !STATES.containsAll(states)) {
                throw new IllegalArgumentException("Invalid semantic key");
            }
            states = Set.copyOf(states);
        }
    }

    /**
     * Resolved source colors, text attributes and local geometry before palette mapping.
     *
     * @param foreground RGB or -1 for terminal default
     * @param background RGB, -1 for terminal default or -2 for transparent
     * @param fill effective RGB including inherited fill, or -1 for terminal default
     * @param attributes bold (1), underline (2), reverse (4), dim (8) bit mask
     * @param padding cells on each side
     * @param separation none, surface, space, line, auto or adaptive
     * @param gap space separation in cells
     * @param border whether to draw a one-cell line border
     * @param borderColor RGB or -1 for terminal default
     * @param shadow whether to request a decorative shadow
     * @param disabled whether this element has the disabled state
     * @param textBackground whether the background is restricted to written cells
     */
    public record Style(int foreground, int background, int fill, int attributes,
                        int padding, String separation, int gap, boolean border, int borderColor, boolean shadow,
                        boolean disabled, boolean textBackground) {
        /**
         * Creates a style with a full surface background.
         *
         * @param foreground foreground RGB or -1 for the terminal default
         * @param background background RGB, -1 for the terminal default or -2 for transparent
         * @param fill effective background RGB or -1 for the terminal default
         * @param attributes text attributes
         * @param padding inset in cells
         * @param separation separator mode
         * @param gap space separation in cells
         * @param border whether the border is enabled
         * @param borderColor border RGB or -1 for the terminal default
         * @param shadow whether to request a decorative shadow
         * @param disabled whether this element has the disabled state
         */
        public Style(int foreground, int background, int fill, int attributes,
                     int padding, String separation, int gap, boolean border, int borderColor,
                     boolean shadow, boolean disabled) {
            this(foreground, background, fill, attributes, padding, separation, gap, border,
                    borderColor, shadow, disabled, false);
        }

        /**
         * Creates a style for an enabled element without a shadow.
         *
         * @param foreground foreground RGB or -1 for the terminal default
         * @param background background RGB, -1 for the terminal default or -2 for transparent
         * @param fill effective background RGB or -1 for the terminal default
         * @param attributes text attributes
         * @param padding inset in cells
         * @param separation separator mode
         * @param gap space separation in cells
         * @param border whether the border is enabled
         * @param borderColor border RGB or -1 for the terminal default
         */
        public Style(int foreground, int background, int fill, int attributes,
                     int padding, String separation, int gap, boolean border, int borderColor) {
            this(foreground, background, fill, attributes, padding, separation, gap, border, borderColor, false, false);
        }
    }

    private record Selector(List<String> parts, int specificity, boolean transientState) {
        boolean matches(Node node, boolean root) {
            for (String part : parts) {
                String name = part.substring(1);
                boolean matched = switch (part.charAt(0)) {
                    case '#' -> name.equals(node.id);
                    case '.' -> (" " + node.cssClass + " ").contains(" " + name + " ");
                    case ':' -> name.equals("root") ? root : node.states.contains(name);
                    default -> part.equals(node.type);
                };
                if (!matched) {
                    return false;
                }
            }
            return true;
        }
    }

    private record Declaration(Selector selector, String property, String value) {}
    private record Variable(String value, int depth) {}
    private record Key(Node node, Style parent) {}

    private final List<Declaration> declarations = new ArrayList<>();
    private final LinkedHashMap<Key, Style> cache = new LinkedHashMap<>();

    /**
     * Parses and validates a complete local stylesheet before it can be installed.
     *
     * @param css stylesheet in the grammar described by {@link Theme}, possibly empty
     * @throws IllegalArgumentException for invalid syntax, values, variables or limit violations
     * @throws NullPointerException if the stylesheet is null
     */
    public Theme(String css) {
        this(css, "");
    }

    private final String name;
    private final String source;

    /**
     * Exposes the complete validated stylesheet including built-in defaults.
     * The immutable source excludes separate glyph and workspace selections.
     *
     * @return the original CSS, suitable for a UTF-8 round trip
     */
    public String source() {
        return source;
    }

    /**
     * Decodes a self-contained stylesheet using strict UTF-8. Rejects terminal
     * controls, invalid encoding and external imports before parsing.
     *
     * @param bytes at most 16384 bytes, without an encoding marker
     * @return validated theme
     * @throws IllegalArgumentException for unsupported or malformed input
     */
    public static Theme decode(byte[] bytes) {
        if (bytes.length > 16384) {
            throw new IllegalArgumentException("Theme exceeds 16384 bytes");
        }
        try {
            String css = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            if (css.codePoints().anyMatch(cp -> cp == 0xfeff || Character.isISOControl(cp)
                    && cp != '\n' && cp != '\r' && cp != '\t')) {
                throw new IllegalArgumentException("Unsafe theme text");
            }
            return new Theme(css);
        } catch (java.nio.charset.CharacterCodingException failure) {
            throw new IllegalArgumentException("Invalid UTF-8 theme", failure);
        }
    }

    /**
     * Identifies a built-in skin independently of its glyph catalogue.
     *
     * @return the built-in display name or an empty string for custom CSS
     */
    public String name() {
        return name;
    }

    private Theme(String css, String name) {
        this.name = name;
        source = css;
        if (css.length() > 16384 || css.getBytes(StandardCharsets.UTF_8).length > 16384) {
            throw new IllegalArgumentException("Theme exceeds 16384 bytes");
        }
        HashMap<String, String> variables = new HashMap<>();
        ArrayList<Declaration> raw = new ArrayList<>();
        ArrayList<String> variableValues = new ArrayList<>();
        int start = 0;
        int count = 0;
        while (start < css.length()) {
            if (Character.isWhitespace(css.charAt(start))) {
                start++;
                continue;
            }
            int open = css.indexOf('{', start);
            int close = css.indexOf('}', start);
            if (++count > 128 || open < 0 || close < open) {
                throw new IllegalArgumentException("Invalid rule or rule count");
            }
            Selector selector = selector(css.substring(start, open).strip());
            String[] pairs = css.substring(open + 1, close).split(";", -1);
            for (int i = 0; i < pairs.length; i++) {
                String pair = pairs[i].strip();
                if (pair.isEmpty() && i == pairs.length - 1) {
                    break;
                }
                int colon = pair.indexOf(':');
                if (colon < 1 || pair.substring(colon + 1).isBlank()) {
                    throw new IllegalArgumentException("Invalid declaration");
                }
                String property = pair.substring(0, colon).strip();
                String value = pair.substring(colon + 1).strip();
                if (property.matches("--" + NAME) && selector.parts.equals(List.of(":root"))) {
                    variables.put(property, value);
                    variableValues.add(value);
                } else {
                    raw.add(new Declaration(selector, property, value));
                }
            }
            start = close + 1;
        }
        HashMap<String, Variable> resolved = new HashMap<>();
        for (String value : variableValues) {
            variable(value, variables, resolved, 0);
        }
        HashMap<Selector, String> separations = new HashMap<>();
        for (Declaration item : raw) {
            String value = variable(item.value, variables, resolved, 0).value;
            validate(item.selector, item.property, value);
            if (item.property.equals("separation")) {
                separations.put(item.selector, value);
            }
            declarations.add(new Declaration(item.selector, item.property, value));
        }
        for (Declaration item : declarations) {
            if (item.property.equals("gap") && !"space".equals(separations.get(item.selector))) {
                throw new IllegalArgumentException("Gap requires space separation");
            }
        }
    }

    private static Selector selector(String text) {
        if (text.isEmpty() || text.length() > 128) {
            throw new IllegalArgumentException("Invalid selector length");
        }
        ArrayList<String> parts = new ArrayList<>();
        java.util.regex.Matcher matcher = PART.matcher(text);
        int score = 0;
        int position = 0;
        boolean transientState = false;
        while (position < text.length()) {
            if (parts.size() == 8 || !matcher.region(position, text.length()).lookingAt()) {
                throw new IllegalArgumentException("Invalid selector or too many components");
            }
            String prefix = matcher.group(1);
            String name = matcher.group(2);
            if (prefix.isEmpty() && position != 0) {
                throw new IllegalArgumentException("Type must precede selector components");
            }
            if (prefix.equals(":") && !name.equals("root")) {
                if (!STATES.contains(name)) {
                    throw new IllegalArgumentException("Unsupported state");
                }
                transientState = true;
            }
            // Eight components fit in each decimal digit without carrying into the next rank.
            score += switch (prefix) {
                case "#" -> 100;
                case "" -> 1;
                default -> 10;
            };
            parts.add(matcher.group());
            position = matcher.end();
        }
        return new Selector(parts, score, transientState);
    }

    private static Variable variable(String value, Map<String, String> variables,
                                     Map<String, Variable> resolved, int depth) {
        java.util.regex.Matcher match = VARIABLE.matcher(value);
        if (!match.matches()) {
            if (!value.matches("#[0-9a-fA-F]{6}")
                    && !COLORS.containsKey(value)
                    && !Set.of("true", "false", "transparent", "normal", "bold",
                            "none", "space", "surface", "line", "auto", "adaptive", "box", "text").contains(value)
                    && !(value.matches("[0-9]+") && Integer.parseInt(value) <= 65536)) {
                throw new IllegalArgumentException("Invalid value syntax");
            }
            return new Variable(value, 0);
        }
        String name = match.group(1);
        if (depth == 16 || !variables.containsKey(name)) {
            throw new IllegalArgumentException("Undefined variable, cycle or depth exceeded");
        }
        Variable result = resolved.get(name);
        if (result == null) {
            Variable target = variable(variables.get(name), variables, resolved, depth + 1);
            result = new Variable(target.value, target.depth + 1);
            resolved.put(name, result);
        }
        if (depth + result.depth > 16) {
            throw new IllegalArgumentException("Variable depth exceeded");
        }
        return result;
    }

    private static void validate(Selector selector, String property, String value) {
        if (selector.transientState && GEOMETRY.contains(property)) {
            throw new IllegalArgumentException("Transient geometry is forbidden");
        }
        boolean valid = switch (property) {
            case "color", "background-color", "border-color" ->
                    COLORS.containsKey(value) || value.matches("#[0-9a-fA-F]{6}")
                    || property.equals("background-color") && value.equals("transparent");
            case "background-extent" -> value.equals("box") || value.equals("text");
            case "font-weight" -> value.equals("bold") || value.equals("normal");
            case "underline", "reverse", "dim", "shadow" -> value.equals("true") || value.equals("false");
            case "padding", "gap" -> value.matches("[0-9]+") && Integer.parseInt(value) <= 65536;
            case "separation" -> Set.of("none", "surface", "space", "line", "auto", "adaptive").contains(value);
            case "border-style" -> value.equals("none") || value.equals("line");
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Unsupported theme declaration");
        }
    }

    /**
     * Resolves one semantic element. Pass the corresponding non-transient parent
     * and empty states when computing structural backgrounds.
     *
     * @param node non-null semantic key
     * @param parent resolved parent, or null for the theme root
     * @return immutable style with inherited foreground and attributes, and the
     *         effective parent fill behind transparent backgrounds
     * @throws NullPointerException if the semantic key is null
     */
    public Style resolve(Node node, Style parent) {
        Key key = new Key(node, parent);
        Style style = cache.get(key);
        if (style == null) {
            style = cascade(node, parent);
            if (cache.size() == 256) {
                cache.pollFirstEntry();
            }
            cache.put(key, style);
        }
        return style;
    }

    int cacheSize() {
        return cache.size();
    }

    private Style cascade(Node node, Style parent) {
        HashMap<String, Declaration> winners = new HashMap<>();
        for (Declaration item : declarations) {
            if (item.selector.matches(node, parent == null)) {
                Declaration previous = winners.get(item.property);
                if (previous == null || item.selector.specificity >= previous.selector.specificity) {
                    winners.put(item.property, item);
                }
            }
        }
        int foreground = parent == null ? -1 : parent.foreground;
        int attributes = parent == null ? 0 : parent.attributes;
        int background = -2;
        int borderColor = -1;
        int padding = 0;
        int gap = 1;
        String separation = "auto";
        boolean border = false;
        boolean shadow = false;
        Declaration extent = winners.remove("background-extent");
        for (Declaration item : winners.values()) {
            String value = item.value;
            switch (item.property) {
                case "color" -> foreground = color(value);
                case "background-color" -> background = value.equals("transparent") ? -2 : color(value);
                case "border-color" -> borderColor = color(value);
                case "font-weight" -> attributes = attribute(attributes, 1, value.equals("bold"));
                case "underline" -> attributes = attribute(attributes, 2, value.equals("true"));
                case "reverse" -> attributes = attribute(attributes, 4, value.equals("true"));
                case "dim" -> attributes = attribute(attributes, 8, value.equals("true"));
                case "padding" -> padding = Integer.parseInt(value);
                case "gap" -> gap = Integer.parseInt(value);
                case "separation" -> separation = value;
                case "border-style" -> border = value.equals("line");
                case "shadow" -> shadow = value.equals("true");
                default -> throw new IllegalStateException("Unvalidated property");
            }
        }
        int fill = background == -2 ? parent == null ? -1 : parent.fill : background;
        // A transparent nested drawing area inherits the text-only extent along with the ink.
        boolean textBackground = extent == null
                ? background == -2 && parent != null && parent.textBackground
                : extent.value.equals("text");
        boolean disabled = node.states.contains("disabled") || (" " + node.cssClass + " ").contains(" disabled ");
        return new Style(foreground, background, fill, attributes, padding, separation, gap, border,
                borderColor, shadow, disabled, textBackground);
    }

    private static int color(String value) {
        return value.startsWith("#") ? Integer.parseInt(value.substring(1), 16) : COLORS.get(value);
    }

    private static int attribute(int mask, int bit, boolean enabled) {
        return enabled ? mask | bit : mask & ~bit;
    }
}

