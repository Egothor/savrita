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

import java.util.Objects;
import java.util.Set;
import org.egothor.savrita.layout.Layout;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen.Input;

/**
 * Extension contract for one retained semantic leaf or enclosing event scope.
 * Supply one instance per node. All callbacks and invalidation run on the
 * session owner. Keep state bounded and callbacks prompt. Measurement and
 * painting are pure snapshot reads. Only update and input may initiate work.
 */
@FunctionalInterface
public interface View extends AutoCloseable {
    /**
     * Owner-thread redraw signal. Use {@link Runnable#run()} for a full update whenever layout,
     * eligibility, dependencies or another component may have changed.
     */
    interface Invalidation extends Runnable {
        /**
         * Requests painting only within this leaf's content.
         *
         * @param area local rectangle including both cells of any changed wide glyph
         */
        void region(Rect area);

        /**
         * Requests painting all of this leaf's content without a layout change.
         * Use this when local drawing changes but layout and eligibility stay the same.
         */
        void content();
    }

    /**
     * Receives a scoped redraw signal once on attachment. The default forwards
     * the full-update callback to existing views.
     *
     * @param changes owner-thread invalidation signal
     */
    default void attach(Invalidation changes) {
        attached(changes);
    }

    /**
     * Receives the redraw signal once on attachment. Invoke after local changes
     * outside input handling, e.g. from a posted owner-thread update.
     *
     * @param invalidate owner-thread invalidation signal
     */
    default void attached(Runnable invalidate) {}

    /**
     * Declares a structural content minimum independently of available space.
     *
     * @return minimum content dimensions and required actions
     */
    default Layout.Variant measure() {
        return new Layout.Variant(1, 1, Set.of());
    }

    /**
     * Reconciles state before presentation. Compare effective demand before
     * issuing requests. A zero rectangle signals that the view has been hidden.
     *
     * @param box clipped content allocation in screen cells
     */
    default void update(Rect box) {}

    /**
     * Draws the current snapshot without modifying state, dispatching work,
     * changing the hierarchy or retaining the canvas.
     *
     * @param canvas clipped drawing context valid only during this callback
     */
    void paint(Canvas canvas);

    /**
     * Checks keyboard eligibility.
     *
     * @return whether the visible leaf participates in focus traversal
     */
    default boolean focusable() {
        return true;
    }

    /**
     * Requests an eligibility check after all visible views have received their
     * allocations. Use this for controls whose focus depends on viewport size.
     *
     * @return true if layout can change the result of {@link #focusable()}
     */
    default boolean focusDependsOnAllocation() {
        return false;
    }

    /**
     * Called when this leaf loses focus, before another leaf receives input.
     * Use this callback to discard any state tied to keyboard focus.
     */
    default void blur() {}

    /**
     * Handles a wheel step over this leaf. Unconsumed steps bubble to scrollable parents.
     *
     * @param direction -1 toward the beginning or 1 toward the end
     * @return true if this leaf consumed the event instead of passing it to its parent
     */
    default boolean scroll(int direction) {
        return handle(new Input(direction < 0
                ? org.egothor.savrita.terminal.Screen.Key.UP
                : org.egothor.savrita.terminal.Screen.Key.DOWN));
    }

    /**
     * Handles a focused event before enclosing scopes and commands.
     *
     * @param input keyboard or text event
     * @return true to consume the event
     */
    default boolean handle(Input input) {
        return false;
    }

    /**
     * Gives a focused editor or other control first refusal on Enter when the
     * window has a default button. Selection controls defer to the button.
     *
     * @return true if the control consumed Enter
     */
    default boolean handleDefaultEnter() {
        return handle(new Input(org.egothor.savrita.terminal.Screen.Key.ENTER));
    }

    /**
     * Handles a click supplied by a capable transport. The default activates
     * the hit leaf as Enter would.
     *
     * @param row zero-based row relative to the content origin
     * @param column zero-based column relative to the content origin
     * @return true to consume the event
     */
    default boolean hit(int row, int column) {
        return handle(new Input(org.egothor.savrita.terminal.Screen.Key.ENTER));
    }

    /**
     * Begins a pointer gesture. Ordinary controls handle the hit immediately.
     *
     * @param row zero-based row relative to the content origin
     * @param column zero-based column relative to the content origin
     * @return true to defer activation to release
     */
    default boolean press(int row, int column) {
        hit(row, column);
        return false;
    }

    /**
     * Completes a deferred press on the captured control.
     *
     * @param row release row relative to the content origin, possibly outside the allocation
     * @param column release column relative to the content origin, possibly outside the allocation
     */
    default void release(int row, int column) {}

    /**
     * Completes a captured gesture when the pointer is released outside the visible allocation.
     * Controls that do not distinguish this from loss of capture cancel the gesture.
     */
    default void releaseOutside() {
        cancelPress();
    }

    /**
     * Cancels a pending gesture on loss of capture without activating it.
     * A subsequent release must not activate the cancelled gesture.
     */
    default void cancelPress() {}

    /**
     * Continues a primary press captured by this leaf. Coordinates may extend
     * beyond its allocation. A new press, keyboard event or scope change ends capture.
     *
     * @param row row relative to the content origin
     * @param column column relative to the content origin
     */
    default void drag(int row, int column) {}

    /**
     * Releases owned resources exactly once on removal or session exit.
     * The default implementation has no resources to release.
     */
    @Override
    default void close() {}

    /**
     * Clips drawing to the visible cells of one leaf during {@link View#paint(Canvas)}.
     * A canvas and all its subregions expire when the paint callback returns.
     * Cell coordinates are relative to the canvas unless specified otherwise.
     */
    final class Canvas {
        // Effective leaf availability is independent of whether the theme
        // supplies a disabled style for this particular control.
        boolean documentEnabled = true;
        private Frame frame;
        boolean clipped;
        private Canvas owner;
        private final Rect box;
        private final Ink ink;
        private final boolean focused;
        private final Command defaultButton;
        private final int clippedLeft;

        private final Theme theme;
        private final Theme.Style style;

        Canvas(Frame frame, Rect box, Theme theme, Theme.Style style, boolean focused, Command defaultButton, int clippedLeft) {
            this.defaultButton = defaultButton;
            this.clippedLeft = clippedLeft;
            this.theme = theme;
            this.style = style;
            this.frame = frame;
            this.box = box;
            this.ink = Surface.ink(style);
            this.focused = focused;
        }

        void expire() {
            frame = null;
        }

        /**
         * Locates the content.
         *
         * @return absolute content rectangle in cells
         */
        public Rect box() {
            return box;
        }

        /**
         * Tests a relative row or column segment before preparing expensive content.
         *
         * @param row row relative to the content origin
         * @param column column relative to the content origin
         * @param width number of cells
         * @return whether the segment has exposed cells
         * @throws IllegalStateException outside painting
         */
        public boolean visible(int row, int column, int width) {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            return row >= 0 && column >= 0 && width > 0
                    && frame.visible(box.below(row).top(1).split(column)[1].split(width)[0]);
        }

        /**
         * Resolves the opaque letterbox color, using black for unknown terminal defaults.
         *
         * @return effective RGB background
         * @throws IllegalStateException outside painting
         */
        public int background() {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            int value = frame.profile().palette().map(ink.background());
            return Math.max(0, value);
        }

        /**
         * Tests the full layer exposure independently of local damage.
         *
         * @return true if the complete content rectangle is exposed
         * @throws IllegalStateException outside painting
         */
        public boolean exposed() {
            visible(0, 0, 1);
            return !clipped && frame.exposed(box);
        }

        /**
         * Checks input eligibility independently of the theme's disabled style.
         *
         * @return true for an enabled surface
         */
        public boolean enabled() {
            return documentEnabled && !disabled();
        }

        /**
         * Requests sampling geometry for this graphics leaf.
         *
         * @return current metrics, assuming a 1 by 2 cell when unknown
         * @throws IllegalStateException outside painting
         */
        public org.egothor.savrita.render.Raster.Metrics metrics() {
            visible(0, 0, 1);
            return frame.metrics();
        }

        /**
         * Draws the canonical cells and offers native placement when fully exposed.
         *
         * @param image immutable opaque generation
         * @throws IllegalArgumentException if the visible allocation exceeds 65,536 cells
         * @throws IllegalStateException outside painting
         * @throws NullPointerException for a null image
         */
        public void raster(org.egothor.savrita.render.Raster image) {
            frame.raster(box, image, background(), exposed());
        }

        /**
         * Checks the terminal color policy.
         *
         * @return true for an explicit color profile
         */
        public boolean color() {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            org.egothor.savrita.render.Palette palette = frame.profile().palette();
            return palette != org.egothor.savrita.render.Palette.MONO
                    && palette != org.egothor.savrita.render.Palette.UNKNOWN;
        }

        /**
         * Reports the effective disabled state of this surface.
         *
         * @return true for a disabled surface
         */
        public boolean disabled() {
            return style.disabled();
        }

        /**
         * Chooses a horizontal line glyph.
         *
         * @return single-cell horizontal rule glyph for this profile
         * @throws IllegalStateException outside painting
         */
        public String rule() {
            return glyph(GlyphSet.Role.SEPARATOR);
        }

        /**
         * Resolves a semantic decoration without changing text measurement.
         *
         * @param role requested slot
         * @return one logical cell
         * @throws IllegalStateException outside painting
         * @throws NullPointerException for a null role
         */
        public String glyph(GlyphSet.Role role) {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            return frame.glyph(role);
        }

        void workspace(GlyphSet.Role role) {
            if (role != null) {
                frame.workspace(box, role, ink);
            }
        }

        void repeat(int row, int column, int width, String glyph) {
            frame.repeat(box.below(row).top(1).split(column)[1].split(width)[0], glyph, ink);
        }

        ScrollBar.TrackInk scrollInk() {
            return ScrollBar.inks(theme, style, legacy(), disabled(), focused);
        }

        void mnemonicCell(int column, String letter, boolean enabled) {
            if (enabled && color()) {
                richCell(0, column, 1, letter, 1, true);
            } else {
                // Invert the current row even when focus already uses reverse video.
                scrollCell(0, column, letter, new Ink(ink.foreground(), ink.background(),
                        ink.attributes() ^ 4, ink.disabled()));
            }
        }

        void richCell(int row, int column, int width, String glyph, int flags, boolean link) {
            Ink base = ink;
            if (link && color()) {
                Theme.Style key = theme.resolve(new Theme.Node("surface", "", "shortcutKey", Set.of()), style);
                base = Surface.ink(key);
            }
            Ink marked = new Ink(base.foreground(), base.background(), base.attributes() | flags, base.disabled());
            frame.text(box.below(row).top(1).split(column)[1].split(width)[0], 0, glyph, marked);
        }

        void scrollCell(int row, int column, String glyph, Ink style) {
            frame.text(box.below(row).top(1), column, glyph, style);
        }

        String track(boolean horizontal, int cell, int start, int end) {
            return ScrollBar.glyph(frame.glyphs(), frame.profile(), horizontal, cell, start, end);
        }

        Canvas below(int rows) {
            Canvas target = new Canvas(frame, box.below(rows), theme, style, focused, defaultButton, clippedLeft);
            target.owner = owner == null ? this : owner;
            return target;
        }

        boolean detailed() {
            return !legacy() && !asciiGlyphs() && !basicGlyphs();
        }

        int plotWidth() {
            return Math.min(box.width(), frame.profile().columns());
        }

        int plotHeight() {
            return Math.min(box.height(), frame.profile().rows());
        }

        boolean legacy() {
            return frame.glyphs().legacy();
        }

        boolean monochrome() {
            return frame.profile().palette() == org.egothor.savrita.render.Palette.MONO
                    || frame.profile().palette() == org.egothor.savrita.render.Palette.UNKNOWN;
        }

        boolean asciiGlyphs() {
            return frame.glyphs().ascii(frame.profile());
        }

        boolean basicGlyphs() {
            return frame.glyphs().basic();
        }

        /**
         * Checks the window's default action by command identity.
         *
         * @param command the command displayed by this control
         * @return true for the command assigned to Enter in this window
         */
        public boolean defaultButton(Command command) {
            return command != null && command == defaultButton;
        }

        /**
         * Identifies local focus.
         *
         * @return true if this leaf has keyboard focus
         */
        public boolean focused() {
            return focused;
        }

        /**
         * Reports the display policy for measuring text within this callback.
         *
         * @return true for the ASCII replacement profile
         * @throws IllegalStateException outside painting
         */
        public boolean ascii() {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            return frame.profile().ascii();
        }

        /**
         * Draws a line with a semantic transient state inherited from the current surface.
         *
         * @param row row relative to the content origin
         * @param text display text
         * @param state supported theme state
         * @throws IllegalArgumentException for an invalid state or oversized text
         * @throws NullPointerException for null text or state
         * @throws IllegalStateException outside painting
         */
        public void state(int row, String text, String state) {
            if (visible(row, 0, box.width())) {
                Theme.Style resolved = theme.resolve(new Theme.Node("surface", "", "", Set.of(state)), style);
                frame.text(box.below(row), 0, text, Surface.ink(resolved));
            }
        }

        /**
         * Returns a drawing target using the segment's semantic ink.
         * The segment is filled unless its background extent is text.
         * The target expires with the parent canvas.
         *
         * @param row row relative to the content origin
         * @param column first relative column
         * @param width maximum width
         * @param role theme class, joined by the internal part class for nonempty roles up to 123 characters
         * @param state transient state or empty string
         * @return clipped row target
         * @throws IllegalArgumentException for an invalid theme selector
         * @throws NullPointerException for a null role or state
         * @throws IllegalStateException outside painting
         */
        public Canvas strip(int row, int column, int width, String role, String state) {
            return styledArea(box.below(row).top(1).split(column)[1].split(width)[0], role, state, false);
        }

        Canvas display(int row, int column, int width, String role) {
            if (disabled() && !legacy()) {
                return strip(row, column, width, "displayLabel", "disabled");
            }
            return strip(row, column, width, role, "");
        }

        /**
         * Clears a local rectangle to spaces with the inherited semantic style.
         * The allocation and current visibility mask clip the fill. A wide glyph
         * crossing the edge is erased in full, retaining its outside style.
         *
         * @param region rectangle relative to this canvas in cells
         * @param role theme class or empty string
         * @param state transient theme state or empty string
         * @return clipped drawing target with local origin at the cleared area
         * @throws IllegalStateException outside painting
         * @throws NullPointerException for a null argument
         * @throws IllegalArgumentException for an invalid theme selector
         */
        public Canvas clear(Rect region, String role, String state) {
            Rect area = box.below(region.y()).top(region.height()).split(region.x())[1].split(region.width())[0];
            return styledArea(area, role, state, true);
        }

        private Canvas styledArea(Rect area, String role, String state, boolean clear) {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            // Keep role selectors distinct from a leaf whose implicit class is its ID.
            String classes = role.isEmpty() || role.length() > 123 ? role : role + " part";
            Theme.Style resolved = theme.resolve(new Theme.Node("surface", "", classes,
                    state.isEmpty() ? Set.of() : Set.of(state.split(" "))), style);
            if ((clear || !resolved.textBackground()) && frame.visible(area)) {
                frame.fill(area, Surface.ink(resolved));
            }
            Canvas target = new Canvas(frame, area, theme, resolved, focused, defaultButton, 0);
            target.owner = owner == null ? this : owner;
            return target;
        }

        Canvas menuInterior() {
            Theme.Style outline = new Theme.Style(style.foreground(), style.background(), style.fill(),
                    style.attributes(), 0, style.separation(), style.gap(), true,
                    legacy() || style.borderColor() < 0 ? style.foreground() : style.borderColor());
            Surface.paintBorder(frame, box, outline, Surface.Border.PLAIN);
            Canvas target = new Canvas(frame, Surface.content(box, outline), theme, style, focused, defaultButton, 0);
            target.owner = owner == null ? this : owner;
            return target;
        }

        void caret(int row, int column) {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            if (focused && row >= 0 && row < box.height()) {
                frame.invert(box.below(row), column);
            }
        }

        /**
         * Draws a shortcut and caption on the first row, starting with a marker cell.
         * The key and caption use the theme's shortcut styles. The hint is purely visual.
         * Text is clipped to the allocation. Disabled entries retain the surrounding
         * disabled style and use a minus marker without color.
         *
         * @param hint key designation
         * @param label visible action caption
         * @param enabled whether to emphasize the key
         * @throws IllegalStateException outside painting
         * @throws IllegalArgumentException for oversized display text
         * @throws NullPointerException for a null hint or caption
         */
        public void shortcut(String hint, String label, boolean enabled) {
            Objects.requireNonNull(hint);
            Objects.requireNonNull(label);
            text(0, !enabled && !color() ? "-" : " ");
            int cells = Editor.cells(hint, ascii());
            shortcutKey(1, hint, enabled);
            if (legacy()) {
                text(0, cells + 1, " " + label);
            } else {
                strip(0, cells + 1, Math.max(0, box.width() - cells - 1), "shortcutCaption", enabled ? "" : "disabled")
                        .text(0, " " + label);
            }
        }

        void shortcutKey(int column, String hint, boolean enabled) {
            if (!enabled) {
                text(0, column, hint);
                return;
            }
            Theme.Style key = theme.resolve(new Theme.Node("surface", "", "shortcutKey", Set.of()), style);
            int attributes = key.attributes() | 1;
            if (!color() && (ink.attributes() & 1) != 0) {
                // A bold button face needs an additional distinction on monochrome displays.
                attributes = ink.attributes() ^ 2;
            }
            frame.text(box.top(1), column, hint, new Ink(key.foreground(), key.fill(), attributes));
        }

        boolean shadowed() {
            return style.shadow();
        }

        void waveGlyph(int column, String glyph, boolean peak) {
            Ink color = peak ? new Ink(ink.foreground(), ink.background(), ink.attributes() ^ 4) : ink;
            frame.text(box.top(1), column, glyph, color);
        }

        boolean buttonShadow(int row, int offset, int width) {
            int right = offset + width;
            if (right >= box.width() || legacy() && (!color() || row + 1 >= box.height())) {
                return false;
            }
            boolean belowFace = row + 1 < box.height();
            if (legacy() && (!visible(row, right, 1) || !visible(row + 1, offset + 1, width))) {
                return false;
            }
            Rect below = box.below(row + 1).top(1);
            if (!color()) {
                frame.text(box.below(row).top(1), right, "|", ink);
                if (belowFace) {
                    frame.text(below, offset + 1, "_".repeat(width), ink);
                }
                return true;
            }
            Theme.Style shadow = theme.resolve(new Theme.Node("surface", "", "shadow buttonShadow", Set.of()), style);
            // Decorative half blocks need less contrast than button text.
            Ink edge = new Ink(shadow.fill(), style.fill(), 0, true);
            boolean simple = asciiGlyphs() || basicGlyphs();
            frame.text(box.below(row).top(1), right, simple ? "|" : "▖", edge);
            if (belowFace && simple) {
                frame.fill(below.split(offset + 1)[1].split(width)[0], Surface.ink(shadow));
            } else if (belowFace) {
                frame.text(below, offset + 1, "▀".repeat(width - 1), edge);
                frame.text(below, right, "▘", edge);
            }
            return true;
        }

        // Fixed-width views retain the logical origin inside a horizontal scroll region.
        int clippedLeft() {
            return clippedLeft;
        }

        /**
         * Draws a label from its original allocation, even when the viewport clips its start.
         *
         * @param text display text to draw on the first row
         */
        void prefixText(String text, int width) {
            frame.text(box.top(1).split(width)[0], -clippedLeft, text, ink);
        }

        void label(String text) {
            text(0, -clippedLeft, text);
        }

        /**
         * Draws a single clipped line at the left edge.
         *
         * @param row zero-based relative row
         * @param text display text up to 4096 UTF-16 units
         * @throws IllegalStateException outside painting
         * @throws IllegalArgumentException for oversized text
         */
        public void text(int row, String text) {
            text(row, 0, text);
        }

        /**
         * Draws a clipped line with the resolved ink. Unsafe glyphs are
         * replaced by the frame. Rows outside the allocation are ignored.
         *
         * @param row zero-based relative row
         * @param column signed relative column
         * @param text display text up to 4096 UTF-16 units
         * @throws IllegalStateException outside painting
         * @throws IllegalArgumentException for oversized text
         */
        public void text(int row, int column, String text) {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            if (row >= 0 && row < box.height()) {
                frame.text(box.below(row), column, text, ink);
            }
        }

        /**
         * Clips text to a fixed-width column inside this allocation.
         *
         * @param row zero-based relative row
         * @param column zero-based relative column
         * @param width maximum column width in cells
         * @param text display text up to 4096 UTF-16 units
         * @throws IllegalStateException outside painting
         * @throws IllegalArgumentException for negative column or width or oversized text
         */
        public void text(int row, int column, int width, String text) {
            if (frame == null || owner != null && owner.frame == null) {
                throw new IllegalStateException("Canvas expired");
            }
            if (column < 0 || width < 0) {
                throw new IllegalArgumentException("Invalid column");
            }
            if (row >= 0 && row < box.height() && column < box.width()) {
                Rect clip = box.below(row).split(column)[1].split(width)[0];
                frame.text(clip, 0, text, ink);
            }
        }
    }
}
