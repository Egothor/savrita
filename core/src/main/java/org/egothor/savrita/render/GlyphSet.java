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

package org.egothor.savrita.render;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.egothor.savrita.terminal.Screen.Profile;

/**
 * Immutable single-cell decorations. A physical ASCII profile always wins.
 * Unicode policies are explicit application choices, independent of color.
 */
public final class GlyphSet {
    /**
     * Each role identifies a semantic position in a control. A catalogue supplies a single narrow grapheme
     * for that position, with a printable fallback for restricted screens.
     */
    public enum Role {
        /**
         * The checkbox is clear. A blank in the legacy catalogue leaves the surrounding control outline
         * visible.
         */
        CHECK_EMPTY(" ", " ", "□", "☐"),
        /**
         * The checkbox is set. The modern ballot mark requests text presentation to keep the indicator
         * narrow.
         */
        CHECKED("x", "x", "x", "☑︎"),
        /**
         * The checkbox represents a partial selection. This is a separate state from either binary value.
         */
        MIXED("-", "-", "-", "⊟"),
        /**
         * The option is available for selection but is not the current choice. The surrounding group
         * determines which option is active.
         */
        RADIO_EMPTY("o", "o", "o", "◯"),
        /**
         * The option holds the group selection. The center mark distinguishes it from the unselected
         * outline.
         */
        RADIO_SELECTED("*", "*", "*", "◉"),
        /**
         * Marks a selected entry in a collection. The marker can remain visible when keyboard focus moves
         * elsewhere.
         */
        SELECTION("*", "*", "*", "✓"),
        /**
         * Points to the current keyboard target. Selection is represented separately when the control
         * supports both states.
         */
        FOCUS(">", ">", ">", "›"),
        /**
         * Indicates that a collapsed branch can be opened. The mark describes the available operation.
         */
        EXPAND(">", ">", ">", "▸"),
        /**
         * Indicates that an expanded branch can be closed. The mark accompanies the visible descendants.
         */
        COLLAPSE("v", "v", "v", "▾"),
        /**
         * Points upward on an open drop-down. This slot has its own override even where it shares a glyph
         * with DROP_UP.
         */
        DROPUP("^", "▲", "^", "▴"),
        /**
         * Marks the control that reduces a numeric value. Its role is independent of the minus sign in
         * formatted data.
         */
        DECREMENT("-", "-", "-", "−"),
        /**
         * Marks the spinner button that increases the numeric value.
         */
        INCREMENT("+", "+", "+", "+"),
        /**
         * Replaces a spinner direction when that adjustment is unavailable.
         */
        STEP_UNAVAILABLE(".", ".", ".", "◦"),
        /**
         * Locates the movable handle on a compact switch. Its position represents the current setting.
         */
        SWITCH_KNOB("*", "█", "█", "●"),
        /**
         * Marks a closed list that can be opened. The downward indicator occupies one cell beside
         * the current value.
         */
        DROPDOWN("v", "▼", "v", "▾"),
        /**
         * Indicates an upward drop-down direction. An application can override this slot separately from
         * DROPUP.
         */
        DROP_UP("^", "▲", "^", "▴"),
        /**
         * Marks a menu entry that opens another level. The indicator distinguishes navigation from a leaf
         * command.
         */
        SUBMENU(">", "▶", ">", "▸"),
        /**
         * Signals that an action opens a dialog. The mark fits in one cell even where the catalogue uses an
         * ellipsis.
         */
        DIALOG(".", "…", ".", "…"),
        /**
         * Points to the preceding position in a sequence. Its direction is independent of the current
         * selection.
         */
        PREVIOUS("<", "<", "<", "‹"),
        /**
         * Points to the following position in a sequence. It shares a default shape with some rightward
         * controls.
         */
        NEXT(">", ">", ">", "›"),
        /**
         * Terminates a tree path at an item without children. There is no branch toggle at this position.
         */
        LEAF(".", ".", ".", "•"),
        /**
         * Marks the accepted collection entry. The preview may point to a different entry while navigation
         * is in progress.
         */
        COMMITTED("*", "*", "*", "✓"),
        /**
         * Points to the entry currently being explored. Moving this marker need not commit a new value.
         */
        PREVIEW(">", ">", ">", "›"),
        /**
         * Identifies a directory in a file listing. Activation navigates to its contents when permitted.
         */
        DIRECTORY("+", "+", "+", "▸"),
        /**
         * Identifies a file candidate in a listing. The marker itself carries no authorization information.
         */
        FILE(".", ".", ".", "•"),
        /**
         * Identifies the synthetic parent entry. This navigation target cannot be returned as a selected
         * file.
         */
        PARENT("^", "^", "^", "↑"),
        /**
         * Draws the continuation of an ancestor column. Tree connectors can be customized independently of
         * window frames.
         */
        TREE_VERTICAL("|", "│", "│", "│"),
        /**
         * Draws the junction leading to a sibling with more entries below. Tree connectors can be
         * customized independently of window frames.
         */
        TREE_BRANCH("+", "+", "+", "├"),
        /**
         * Draws the horizontal connector from a junction to a node. Tree connectors can be customized
         * independently of window frames.
         */
        TREE_HORIZONTAL("-", "─", "─", "─"),
        /**
         * Draws the final junction at the end of a sibling group. Tree connectors can be customized
         * independently of window frames.
         */
        TREE_END("+", "+", "+", "╰"),
        /**
         * Draws the vertical edge between frame corners. The ASCII fallback joins the adjacent segments
         * without changing their allocation.
         */
        VERTICAL("|", "│", "│", "│"),
        /**
         * Draws the horizontal edge between frame corners. The ASCII fallback joins the adjacent segments
         * without changing their allocation.
         */
        HORIZONTAL("-", "─", "─", "─"),
        /**
         * Draws the junction of the top and left edges. The ASCII fallback joins the adjacent segments
         * without changing their allocation.
         */
        TOP_LEFT("+", "┌", "┌", "┌"),
        /**
         * Draws the junction of the top and right edges. The ASCII fallback joins the adjacent segments
         * without changing their allocation.
         */
        TOP_RIGHT("+", "┐", "┐", "┐"),
        /**
         * Draws the junction of the bottom and left edges. The ASCII fallback joins the adjacent segments
         * without changing their allocation.
         */
        BOTTOM_LEFT("+", "└", "└", "└"),
        /**
         * Draws the junction of the bottom and right edges. The ASCII fallback joins the adjacent segments
         * without changing their allocation.
         */
        BOTTOM_RIGHT("+", "┘", "┘", "┘"),
        /**
         * Draws the unoccupied portion of a vertical scrollbar. The glyph distinguishes the two portions
         * against a shared background.
         */
        TRACK_VERTICAL(".", "░", "░", "│"),
        /**
         * Draws the unoccupied portion of a horizontal scrollbar. The glyph distinguishes the two portions
         * against a shared background.
         */
        TRACK_HORIZONTAL(".", "░", "░", "─"),
        /**
         * Draws the movable portion of a vertical scrollbar. The glyph distinguishes the two portions
         * against a shared background.
         */
        THUMB_VERTICAL("#", "▒", "▒", "┃"),
        /**
         * Draws the movable portion of a horizontal scrollbar. The glyph distinguishes the two portions
         * against a shared background.
         */
        THUMB_HORIZONTAL("#", "▒", "▒", "━"),
        /**
         * Marks the leading cell of a scrollbar thumb. The remaining cells use the axis-specific thumb
         * role.
         */
        THUMB_START("#", "●", "#", "●"),
        /**
         * Indicates upward movement. Its ASCII substitute is a caret.
         */
        UP("^", "▲", "^", "▴"),
        /**
         * Indicates downward movement. Its ASCII substitute is a lowercase v.
         */
        DOWN("v", "▼", "v", "▾"),
        /**
         * Indicates movement toward the left edge. The role is distinct from navigation to the previous
         * entry.
         */
        LEFT("<", "<", "<", "◂"),
        /**
         * Indicates movement toward the right edge. The role is distinct from navigation to the next entry.
         */
        RIGHT(">", "▶", ">", "▸"),
        /**
         * Marks the current slider position. The handle can be styled separately from the filled interval.
         */
        SLIDER_HANDLE("#", "#", "#", "●"),
        /**
         * Uses a diamond to identify the slider position. A hash provides a printable substitute.
         */
        SLIDER_DIAMOND("#", "◆", "#", "◆"),
        /**
         * Uses a solid cell for the slider handle. The position remains visible on a thin track.
         */
        SLIDER_BLOCK("#", "█", "█", "█"),
        /**
         * Uses a vertical stroke at the slider position. This shape crosses the horizontal track.
         */
        SLIDER_BAR("#", "┃", "|", "┃"),
        /**
         * Draws the interval up to the slider position. The unfilled interval uses the track role.
         */
        SLIDER_FILL("-", "─", "─", "━"),
        /**
         * Draws the interval beyond the slider position. The handle identifies the exact position.
         */
        SLIDER_TRACK("-", "─", "─", "─"),
        /**
         * Marks the moving part of a toggle. Compact switches have their own handle role.
         */
        TOGGLE_KNOB("*", "█", "█", "█"),
        /**
         * Masks confidential input during display. The glyph carries no plaintext and provides no storage
         * protection by itself.
         */
        PASSWORD("*", "*", "*", "•"),
        /**
         * Marks the window close control. The role changes its appearance without changing the hit target.
         */
        CLOSE("X", "■", "X", "×"),
        /**
         * Marks the window enlargement control. A zoomed window can use the separate restore role.
         */
        ZOOM("Z", "↑", "Z", "□"),
        /**
         * Marks the return to the previous window size. This role is distinct from the initial zoom
         * control.
         */
        RESTORE("U", "↕", "U", "▣"),
        /**
         * Identifies the frame control for moving a window. The glyph itself does not initiate a drag.
         */
        MOVE("M", "↔", "M", "↔"),
        /**
         * Identifies the frame control for changing window dimensions. The corner grip has a separate role.
         */
        RESIZE("+", "↘", "+", "↘"),
        /**
         * Marks the corner grip for resizing. The diagonal shape distinguishes it from a frame junction.
         */
        RESIZE_CORNER("/", "◢", "/", "◢"),
        /**
         * Identifies the reserved system heading. Modern and Extended use U+2756 when supported, with an
         * asterisk on restricted profiles.
         */
        SYSTEM_MENU("*", "*", "*", "❖"),
        /**
         * Indicates successful completion. The symbol complements the status color.
         */
        STATUS_OK("+", "+", "+", "✓"),
        /**
         * Calls attention to a warning. The exclamation mark remains available in ASCII.
         */
        STATUS_WARNING("!", "!", "!", "!"),
        /**
         * Indicates failure. The cross remains distinct from the warning mark without color.
         */
        STATUS_ERROR("X", "X", "X", "×"),
        /**
         * Identifies an informational status. A plain lowercase i substitutes for the circled symbol.
         */
        STATUS_INFO("i", "i", "i", "ⓘ"),
        /**
         * Indicates inactivity. The open shape distinguishes idle status from successful completion.
         */
        STATUS_IDLE("o", "o", "o", "○"),
        /**
         * Represents a negative sign. This slot is independent of decrement controls.
         */
        MINUS("-", "-", "-", "−"),
        /**
         * Draws a thin divider between regions. The rule occupies one cell per segment.
         */
        SEPARATOR("-", "─", "─", "─"),
        /**
         * Draws a thicker divider for stronger separation. ASCII uses an equals sign.
         */
        HEAVY_SEPARATOR("=", "━", "=", "━"),
        /**
         * Draws an interrupted divider where supported. Restricted profiles use a hyphen.
         */
        DASHED_SEPARATOR("-", "-", "-", "┄"),
        /**
         * Draws a fully occupied gauge cell. A fractional endpoint can use a separate partial block.
         */
        GAUGE_FILL("#", "█", "█", "█"),
        /**
         * Draws the unfilled portion of a gauge. Its texture contrasts with the occupied portion.
         */
        GAUGE_TRACK(".", "░", "░", "░"),
        /**
         * Draws the filled interval in a shaded gauge. The track uses a lighter pattern.
         */
        GAUGE_SHADE("#", "▓", "▓", "▓"),
        /**
         * Fine desktop texture.
         */
        WORKSPACE_LIGHT(" ", " ", " ", "░"),
        /**
         * Intermediate desktop texture.
         */
        WORKSPACE_MEDIUM(" ", " ", " ", "▒"),
        /**
         * Dense desktop texture.
         */
        WORKSPACE_DARK(" ", " ", " ", "▓"),
        /**
         * Draws the filled interval in a line gauge. The heavier stroke contrasts with the thin rule.
         */
        GAUGE_LINE("=", "━", "=", "━"),
        /**
         * Marks the final occupied position in a marker gauge. The preceding cells need no solid fill.
         */
        GAUGE_MARKER("#", "◆", "#", "◆"),
        /**
         * Fills 1 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a dot.
         */
        HORIZONTAL_1(".", "▏", ".", "▏"),
        /**
         * Fills 2 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a dot.
         */
        HORIZONTAL_2(".", "▎", ".", "▎"),
        /**
         * Fills 3 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a dot.
         */
        HORIZONTAL_3(".", "▍", ".", "▍"),
        /**
         * Fills 4 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a hash.
         */
        HORIZONTAL_4("#", "▌", "#", "▌"),
        /**
         * Fills 5 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a hash.
         */
        HORIZONTAL_5("#", "▋", "#", "▋"),
        /**
         * Fills 6 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a hash.
         */
        HORIZONTAL_6("#", "▊", "#", "▊"),
        /**
         * Fills 7 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a hash.
         */
        HORIZONTAL_7("#", "▉", "#", "▉"),
        /**
         * Fills 8 of eight subdivisions from the left edge of a cell. ASCII approximates the fraction with
         * a hash.
         */
        HORIZONTAL_8("#", "█", "#", "█"),
        /**
         * Fills 1 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a dot.
         */
        VERTICAL_1(".", "▁", ".", "▁"),
        /**
         * Fills 2 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a dot.
         */
        VERTICAL_2(".", "▂", ".", "▂"),
        /**
         * Fills 3 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a dot.
         */
        VERTICAL_3(".", "▃", ".", "▃"),
        /**
         * Fills 4 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a hash.
         */
        VERTICAL_4("#", "▄", "#", "▄"),
        /**
         * Fills 5 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a hash.
         */
        VERTICAL_5("#", "▅", "#", "▅"),
        /**
         * Fills 6 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a hash.
         */
        VERTICAL_6("#", "▆", "#", "▆"),
        /**
         * Fills 7 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a hash.
         */
        VERTICAL_7("#", "▇", "#", "▇"),
        /**
         * Fills 8 of eight subdivisions from the bottom edge of a cell. ASCII approximates the fraction
         * with a hash.
         */
        VERTICAL_8("#", "█", "#", "█"),
        /**
         * Frame 1 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_0("-", "⠋", "-", "⠋"),
        /**
         * Frame 2 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_1("\\", "⠙", "\\", "⠙"),
        /**
         * Frame 3 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_2("/", "⠹", "/", "⠹"),
        /**
         * Frame 4 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_3("|", "⠸", "|", "⠸"),
        /**
         * Frame 5 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_4("-", "⠼", "-", "⠼"),
        /**
         * Frame 6 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_5("\\", "⠴", "\\", "⠴"),
        /**
         * Frame 7 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_6("/", "⠦", "/", "⠦"),
        /**
         * Frame 8 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_7("|", "⠧", "|", "⠧"),
        /**
         * Frame 9 of 10 in the Braille activity cycle. The next frame advances the pattern within the same
         * cell.
         */
        SPINNER_8("-", "⠇", "-", "⠇"),
        /**
         * Frame 10 of 10 in the Braille activity cycle. The next frame returns to the start of the
         * sequence.
         */
        SPINNER_9("\\", "⠏", "\\", "⠏"),
        /**
         * Introduces a logical paragraph line with an open bullet. Wrapped continuations use the allocated
         * gutter.
         */
        BULLET_OPEN("o", "o", "o", "◦"),
        /**
         * Fills the upper half of a mirrored column cell. The lower half remains available for the
         * background.
         */
        UPPER_HALF("+", "+", "+", "▀"),
        /**
         * Frame 1 of 4 in the half-circle activity cycle. The next frame advances the pattern within the
         * same cell.
         */
        CIRCLE_0("-", "-", "-", "◐"),
        /**
         * Frame 2 of 4 in the half-circle activity cycle. The next frame advances the pattern within the
         * same cell.
         */
        CIRCLE_1("\\", "\\", "\\", "◓"),
        /**
         * Frame 3 of 4 in the half-circle activity cycle. The next frame advances the pattern within the
         * same cell.
         */
        CIRCLE_2("|", "|", "|", "◑"),
        /**
         * Frame 4 of 4 in the half-circle activity cycle. The next frame returns to the start of the
         * sequence.
         */
        CIRCLE_3("/", "/", "/", "◒"),
        /**
         * Frame 1 of 4 in the quarter-circle activity cycle. The next frame advances the pattern within the
         * same cell.
         */
        QUARTER_0("-", "-", "-", "◴"),
        /**
         * Frame 2 of 4 in the quarter-circle activity cycle. The next frame advances the pattern within the
         * same cell.
         */
        QUARTER_1("\\", "\\", "\\", "◷"),
        /**
         * Frame 3 of 4 in the quarter-circle activity cycle. The next frame advances the pattern within the
         * same cell.
         */
        QUARTER_2("|", "|", "|", "◶"),
        /**
         * Frame 4 of 4 in the quarter-circle activity cycle. The next frame returns to the start of the
         * sequence.
         */
        QUARTER_3("/", "/", "/", "◵");

        private final String ascii;
        private final String legacy;
        private final String basic;
        private final String modern;

        Role(String ascii, String legacy, String basic, String modern) {
            this.ascii = ascii;
            this.legacy = legacy;
            this.basic = basic;
            this.modern = modern;
        }
    }

    /**
     * Retains the original widget geometry and symbols. Use this policy with the legacy theme to reproduce
     * the compatibility preset.
     */
    public static final GlyphSet LEGACY = new GlyphSet(Policy.LEGACY, Map.of());
    /**
     * Restricts decorations to printable ASCII even on Unicode screens. The policy does not change the
     * screen’s color capabilities.
     */
    public static final GlyphSet ASCII = new GlyphSet(Policy.ASCII, Map.of());
    /**
     * Uses simple box drawing and block characters where supported. Other roles fall back to their ASCII
     * representations.
     */
    public static final GlyphSet BASIC = new GlyphSet(Policy.BASIC, Map.of());
    /**
     * Selects the current narrow symbols, including the system heading mark. A restricted character profile
     * still takes precedence.
     */
    public static final GlyphSet MODERN = new GlyphSet(Policy.MODERN, Map.of());
    /**
     * Extends the modern repertoire for custom overrides. In particular, it permits Braille patterns in
     * roles that do not normally use them.
     */
    public static final GlyphSet EXTENDED = new GlyphSet(Policy.EXTENDED, Map.of());

    private enum Policy { LEGACY, ASCII, BASIC, MODERN, EXTENDED }

    private final Policy policy;
    private final Map<Role, String> overrides;

    private GlyphSet(Policy policy, Map<Role, String> overrides) {
        this.policy = policy;
        this.overrides = Map.copyOf(overrides);
    }

    /**
     * Copies validated overrides. On ASCII screens only printable ASCII overrides
     * from the ASCII catalogue apply. Other catalogues retain the built-in fallback.
     *
     * @param symbols role replacements, each a single safe narrow grapheme
     * @return an independent immutable catalogue
     * @throws IllegalArgumentException for unsupported, unsafe or multi-cell replacements
     * @throws NullPointerException for null input, keys or values
     */
    public GlyphSet with(Map<Role, String> symbols) {
        EnumMap<Role, String> copy = new EnumMap<>(Role.class);
        copy.putAll(overrides);
        for (Map.Entry<Role, String> entry : symbols.entrySet()) {
            String glyph = Objects.requireNonNull(entry.getValue());
            if (glyph.isEmpty() || glyph.length() > 8 || !glyph.equals(Cells.safe(glyph, policy == Policy.ASCII, extended()))
                    || Cells.width(glyph, false) != 1 || policy == Policy.BASIC && !Cells.basic(glyph.charAt(0))
                    || policy != Policy.EXTENDED && glyph.charAt(0) >= 0x2800 && glyph.charAt(0) <= 0x28ff
                    && !glyph.equals(entry.getKey().modern)) {
                throw new IllegalArgumentException("Expected a supported single-cell glyph");
            }
            copy.put(entry.getKey(), glyph);
        }
        return new GlyphSet(policy, copy);
    }

    /**
     * Resolves one decoration for the selected profile.
     *
     * @param role semantic slot
     * @param profile physical screen policy
     * @return a single logical cell
     * @throws NullPointerException for a null argument
     */
    public String glyph(Role role, Profile profile) {
        Objects.requireNonNull(role);
        if (profile.ascii() && policy != Policy.ASCII) {
            return role.ascii;
        }
        String custom = overrides.get(role);
        if (custom != null) {
            return custom;
        }
        return switch (policy) {
            case ASCII -> role.ascii;
            case LEGACY -> role.legacy;
            case BASIC -> role.basic;
            case MODERN, EXTENDED -> role.modern;
        };
    }

    /**
     * Checks whether the original widget presentation is selected.
     *
     * @return true only for the unmodified legacy catalogue
     */
    public boolean legacy() {
        return policy == Policy.LEGACY && overrides.isEmpty();
    }

    /**
     * Checks whether decoration options require ASCII substitutes.
     *
     * @param profile physical screen policy
     * @return true for an ASCII screen or catalogue
     * @throws NullPointerException for a null profile
     */
    public boolean ascii(Profile profile) {
        return profile.ascii() || policy == Policy.ASCII;
    }

    /**
     * Identifies the restricted rule and block catalogue.
     *
     * @return true for the basic policy including validated overrides
     */
    public boolean basic() {
        return policy == Policy.BASIC;
    }

    boolean extended() {
        return policy == Policy.MODERN || policy == Policy.EXTENDED;
    }
}
