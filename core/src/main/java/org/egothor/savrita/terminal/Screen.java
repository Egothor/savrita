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

package org.egothor.savrita.terminal;

import java.io.IOException;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;

/**
 * Provides input and output for a terminal lease owned by one UI thread.
 * Coordinates refer to zero-based usable cells. A resize event requires a new profile.
 * A failed write or flush invalidates the physical screen.
 */
public interface Screen extends TerminalBackend.Lease {
    /**
     * Supports bounded waits between data and keyboard events.
     * A timeout preserves incomplete input sequences for the next poll.
     */
    interface Timed extends Screen {
        /**
         * Reads at most one event. A polling timeout preserves partial input
         * until the protocol's own deadline.
         *
         * @param timeoutMillis positive upper bound on the input wait in milliseconds
         * @return the next event or null if none is ready
         * @throws IOException on input failure
         * @throws IllegalArgumentException for a nonpositive timeout
         */
        Input poll(int timeoutMillis) throws IOException;
    }

    /**
     * Lets other threads wake the owner without injecting a terminal event.
     * A signal sent before the wait is retained. Multiple signals may be coalesced.
     */
    interface Wakeable extends Timed {
        /**
         * Waits for input, a signal or expiry. Only the owner calls this method.
         *
         * @param nanos maximum wait in nanoseconds, zero for an immediate check
         *              or Long.MAX_VALUE for an indefinite wait
         * @return the next event, or null on timeout or a wakeup without input
         * @throws IOException on transport failure
         * @throws IllegalArgumentException for a negative timeout
         */
        Input await(long nanos) throws IOException;

        /**
         * Signals pending work from any thread without invoking application callbacks.
         * The next wait observes the signal even if it arrived before the wait began.
         */
        void wake();
    }

    /**
     * Immutable input and display profile with resize events and four text attributes.
     * ASCII mode replaces other clusters. The limited Unicode mode supports Latin
     * with combining marks, single-cell box and window control glyphs and width-two CJK ideographs.
     * Applications explicitly select extended graphical repertoires through the independent
     * {@link org.egothor.savrita.render.GlyphSet}. A profile never detects font support.
     *
     * @param columns usable columns, excluding any reserved wrap guard
     * @param rows usable rows
     * @param ascii true to replace non-ASCII glyphs
     * @param palette assumed output colors, with terminal default always unknown
     * @param mouse whether primary presses and vertical wheel events are supported
     */
    record Profile(int columns, int rows, boolean ascii, Palette palette, boolean mouse) {
        /**
         * Selects monochrome output.
         *
         * @param columns usable columns
         * @param rows usable rows
         * @param ascii whether to restrict display to ASCII
         * @throws IllegalArgumentException if either dimension is nonpositive or the product exceeds 65,536 cells
         */
        public Profile(int columns, int rows, boolean ascii) {
            this(columns, rows, ascii, Palette.MONO);
        }

        /**
         * Selects keyboard-only input with the specified display palette.
         *
         * @param columns usable columns
         * @param rows usable rows
         * @param ascii whether to restrict display to ASCII
         * @param palette non-null palette
         * @throws NullPointerException for a null palette
         * @throws IllegalArgumentException if either dimension is nonpositive or the product exceeds 65,536 cells
         */
        public Profile(int columns, int rows, boolean ascii, Palette palette) {
            this(columns, rows, ascii, palette, false);
        }

        /**
         * Creates a profile with a positive width and height and at most 65,536 usable cells.
         *
         * @param columns usable columns
         * @param rows usable rows
         * @param ascii whether to restrict display to ASCII
         * @param palette non-null palette
         * @param mouse whether primary presses and vertical wheel events are supported
         * @throws NullPointerException for a null palette
         * @throws IllegalArgumentException if either dimension is nonpositive or the product exceeds 65,536 cells
         */
        public Profile {
            java.util.Objects.requireNonNull(palette);
            if (columns <= 0 || rows <= 0 || (long) columns * rows > 65_536) {
                throw new IllegalArgumentException("Invalid screen dimensions");
            }
        }
    }

    /**
     * Identifies the event kind and determines which payload {@link Input} accepts.
     * Pointer events carry coordinates. Keyboard payloads distinguish text, numbered keys and modified characters.
     */
    enum Key {
        /**
         * Moves the active position up by one row.
         * The event carries no text or pointer coordinates.
         */
        UP,
        /**
         * Moves the active position down by one row.
         * The event carries no text or pointer coordinates.
         */
        DOWN,
        /**
         * Moves left within a control or collapses the selected branch.
         * The focused control interprets the direction in its own context.
         */
        LEFT,
        /**
         * Moves right within a control or expands the selected branch.
         * The focused control interprets the direction in its own context.
         */
        RIGHT,
        /**
         * Requests contextual cancellation.
         * Standalone Escape produces this event. Ctrl+G is a separate control gesture.
         */
        ESCAPE,
        /**
         * Moves focus to the next eligible control in traversal order.
         * The xterm profile translates Tab into this event.
         */
        NEXT,
        /**
         * Moves focus to the preceding eligible control in traversal order.
         * The event carries no text or pointer coordinates.
         */
        PREVIOUS,
        /**
         * Requests activation of the focused control.
         * The xterm profile translates carriage return and line feed into this event.
         */
        ENTER,
        /**
         * Requests deletion of the grapheme immediately before the cursor.
         * The xterm profile accepts both backspace and the ASCII delete character.
         */
        BACKSPACE,
        /**
         * Requests deletion of the grapheme immediately after the cursor.
         * The focused editor interprets the request at the current insertion point.
         */
        DELETE,
        /**
         * Moves to the beginning of the focused control.
         * The control determines the applicable text or collection boundary.
         */
        HOME,
        /**
         * Moves to the end of the focused control.
         * The control determines the applicable text or collection boundary.
         */
        END,
        /**
         * Requests one page of backward navigation.
         * The focused control determines the size of the page.
         */
        PAGE_UP,
        /**
         * Requests one page of forward navigation.
         * The focused control determines the size of the page.
         */
        PAGE_DOWN,
        /**
         * Requests activation of an explicitly bound mnemonic.
         * The payload contains exactly one lowercase ASCII letter.
         */
        MNEMONIC,
        /**
         * Reports a numbered function key by name, from F1 through F20.
         */
        FUNCTION,
        /**
         * Requests insertion mode or another context-dependent editing action.
         */
        INSERT,
        /**
         * Reports a control chord with a lowercase ASCII letter or punctuation payload.
         */
        CONTROL,
        /**
         * Reports a modified printable Unicode scalar outside ordinary text input.
         */
        CHARACTER,
        /**
         * Reports a distinguishable application keypad key by name or symbol.
         */
        KEYPAD,
        /**
         * Delivers a complete bracketed paste to a text receiver.
         */
        PASTE_TEXT,
        /**
         * Reports a primary mouse button press.
         * The coordinates identify the cell where the press began.
         */
        CLICK,
        /**
         * Reports pointer movement while the primary button is held.
         * The coordinates identify the current cell.
         */
        DRAG,
        /**
         * Reports release of the primary mouse button.
         * The coordinates identify the release cell, which may differ from the press cell.
         */
        RELEASE,
        /**
         * Requests scrolling toward the beginning of the content.
         * The coordinates identify the cell under the pointer.
         */
        WHEEL_UP,
        /**
         * Requests scrolling toward the end of the content.
         * The coordinates identify the cell under the pointer.
         */
        WHEEL_DOWN,
        /**
         * Delivers text for insertion into the focused input.
         * The payload may contain up to 1,024 UTF-16 units and is never a command.
         */
        TEXT,
        /**
         * Reports that a paste exceeded the supported size.
         * The decoder discards the payload and supplies no partial text.
         */
        PASTE_LIMIT,
        /**
         * Reports a terminal size change.
         * Read a fresh profile and invalidate the physical image before repainting.
         */
        RESIZE,
        /**
         * Requests termination of the session.
         * A screen also supplies this event when its input stream reaches EOF.
         */
        QUIT,
        /**
         * Requests a copy of the active selection to the session clipboard.
         * The xterm profile maps Ctrl+C to this payload-free event.
         */
        COPY,
        /**
         * Requests insertion from the session clipboard at the active target.
         * The xterm profile maps Ctrl+V to this event. Bracketed host paste uses PASTE_TEXT.
         */
        PASTE,
        /**
         * Requests an authorized system clipboard export of the active selection.
         * The xterm profile accepts Ctrl+Alt+C. The event carries no text.
         */
        HOST_COPY,
        /**
         * Requests the same export when the application selects the alternate shortcut.
         * The xterm profile accepts Ctrl+Alt+Y. The event carries no text.
         */
        HOST_COPY_ALT
    }

    /**
     * Represents one input event with a payload determined by its key. Text is data, never a command.
     * A text event may carry an empty string. Pointer coordinates describe cells
     * independently of the current screen size.
     *
     * @param key non-null event kind
     * @param text text data, a key name or a single character as specified by the key
     * @param x pointer column from 0 through 65,535, or -1 for other events
     * @param y pointer row from 0 through 65,535, or -1 for other events
     * @param modifiers bit mask of reported Shift, Alt and Ctrl modifiers
     */
    record Input(Key key, String text, int x, int y, int modifiers) {
        /**
         * Shift modifier bit.
         */
        public static final int SHIFT = 1;
        /**
         * Alt modifier bit.
         */
        public static final int ALT = 2;
        /**
         * Control modifier bit.
         */
        public static final int CTRL = 4;

        /**
         * Creates an event without a payload.
         *
         * @param key event kind without data or coordinates
         * @throws NullPointerException for a null key
         * @throws IllegalArgumentException if the key requires data or coordinates
         */
        public Input(Key key) {
            this(key, "");
        }

        /**
         * Creates a non-pointer event.
         *
         * @param key event kind
         * @param text payload appropriate to the key
         * @throws NullPointerException for a null key or text
         * @throws IllegalArgumentException for an invalid payload or pointer key
         */
        public Input(Key key, String text) {
            this(key, text, -1, -1);
        }

        /**
         * Creates a primary press, motion, release or wheel event.
         *
         * @param key pointer event kind
         * @param x pointer column from 0 through 65,535
         * @param y pointer row from 0 through 65,535
         * @throws NullPointerException for a null key
         * @throws IllegalArgumentException for an invalid key or coordinates
         */
        public Input(Key key, int x, int y) {
            this(key, "", x, y);
        }

        /**
         * Creates a keyboard event with explicit modifiers.
         *
         * @param key keyboard event kind
         * @param text payload appropriate to the key
         * @param modifiers combination of SHIFT, ALT and CTRL
         * @throws IllegalArgumentException for an invalid payload or modifier mask
         * @throws NullPointerException for a null key or payload
         */
        public Input(Key key, String text, int modifiers) {
            this(key, text, -1, -1, modifiers);
        }

        /**
         * Creates an event with the modifiers implied by its legacy key kind.
         *
         * @param key event kind
         * @param text payload appropriate to the key
         * @param x pointer column or -1
         * @param y pointer row or -1
         * @throws IllegalArgumentException for inconsistent coordinates or payload
         * @throws NullPointerException for a null key or payload
         */
        public Input(Key key, String text, int x, int y) {
            this(key, text, x, y, switch (key) {
                case MNEMONIC -> ALT;
                case CONTROL, COPY, PASTE -> CTRL;
                case HOST_COPY, HOST_COPY_ALT -> CTRL | ALT;
                case PREVIOUS -> SHIFT;
                default -> 0;
            });
        }

        /**
         * Checks the event shape before dispatch.
         *
         * @param key event kind
         * @param text up to 1,024 UTF-16 units of data or a key-specific identifier
         * @param x pointer column or -1
         * @param y pointer row or -1
         * @param modifiers reported modifier bits
         * @throws NullPointerException for a null key or text
         * @throws IllegalArgumentException for inconsistent payload, modifiers or coordinates
         */
        public Input {
            java.util.Objects.requireNonNull(key);
            java.util.Objects.requireNonNull(text);
            boolean pointer = key == Key.CLICK || key == Key.DRAG || key == Key.RELEASE
                    || key == Key.WHEEL_UP || key == Key.WHEEL_DOWN;
            if (pointer ? x < 0 || y < 0 || x >= 65536 || y >= 65536 : x != -1 || y != -1) {
                throw new IllegalArgumentException("Invalid input coordinates");
            }
            if (modifiers < 0 || modifiers > (SHIFT | ALT | CTRL)
                    || pointer && modifiers != 0 || text.length() > 1024) {
                throw new IllegalArgumentException("Invalid input shape");
            }
            boolean valid = switch (key) {
                case TEXT -> modifiers == 0 || modifiers == SHIFT;
                case PASTE_TEXT -> modifiers == 0;
                case MNEMONIC -> modifiers == ALT && text.length() == 1
                        && text.charAt(0) >= 'a' && text.charAt(0) <= 'z';
                case FUNCTION -> text.matches("F(?:[1-9]|1[0-9]|20)");
                case CONTROL -> (modifiers & CTRL) != 0 && text.length() == 1
                        && (text.charAt(0) >= 'a' && text.charAt(0) <= 'z'
                        || " [\\]^_?".contains(text));
                case CHARACTER -> (modifiers & (ALT | CTRL)) != 0 && text.codePointCount(0, text.length()) == 1
                        && !Character.isISOControl(text.codePointAt(0))
                        && (text.length() == 2 || !Character.isSurrogate(text.charAt(0)));
                case KEYPAD -> text.equals("Enter") || text.equals("Begin")
                        || text.length() == 1 && "0123456789=+,-.*/".contains(text);
                case COPY, PASTE -> text.isEmpty() && modifiers == CTRL;
                case HOST_COPY, HOST_COPY_ALT -> text.isEmpty() && modifiers == (CTRL | ALT);
                case PASTE_LIMIT, RESIZE, QUIT -> text.isEmpty() && modifiers == 0;
                default -> text.isEmpty();
            };
            if (!valid) {
                throw new IllegalArgumentException("Invalid input payload");
            }
        }

        /**
         * Tests whether the event has the modifiers implied by its key kind.
         * Built-in navigation and editing use these default gestures.
         *
         * @return true for the default gesture, including Shift+Tab and Alt mnemonics
         */
        public boolean standard() {
            return switch (key) {
                case MNEMONIC, COPY, PASTE, HOST_COPY, HOST_COPY_ALT -> true;
                case CONTROL -> modifiers == CTRL;
                case PREVIOUS -> modifiers == SHIFT;
                case TEXT -> true;
                default -> modifiers == 0;
            };
        }

        /**
         * Distinguishes a space keystroke from other text events.
         *
         * @return true only for a text payload consisting of one ASCII space
         */
        public boolean space() {
            return key == Key.TEXT && text.equals(" ");
        }

        /**
         * Describes the event without including typed or pasted text.
         *
         * @return the key name, any shortcut identifier and modifiers, or pointer coordinates
         */
        @Override
        public String toString() {
            if (x >= 0) {
                return key + "(" + x + "," + y + ")";
            }
            return switch (key) {
                case FUNCTION, CONTROL, CHARACTER, KEYPAD, MNEMONIC -> key + "(" + text + "," + modifiers + ")";
                default -> modifiers == 0 ? key.name() : key + "(" + modifiers + ")";
            };
        }
    }

    /**
     * Optional owner-thread transport for confidential text. A session sets
     * the mode before waiting for input. A complete keystroke or bracketed
     * paste in confidential mode uses an empty TEXT envelope. Its mutable
     * payload transfers once to the session. Implementations must discard
     * incomplete or unclaimed data on closure and never convert it to String.
     */
    interface Confidential {
        /**
         * Selects the input representation before the next read. An incomplete
         * paste must not cross from confidential to ordinary text.
         *
         * @param enabled whether the focused editor requires mutable input
         */
        void confidential(boolean enabled);

        /**
         * Transfers the most recent confidential text payload to its owner.
         * The receiver must erase the array after dispatch.
         *
         * @return owned units for this event, or null if none are pending
         */
        char[] takeSecret();
    }

    /**
     * Distinguishes a forced end of input from a user-requested quit. The
     * default treats QUIT as a user action for application sessions. A
     * transport reporting EOF must return true for the corresponding QUIT.
     *
     * @return true for a terminal end that cannot be deferred
     */
    default boolean endOfInput() {
        return false;
    }

    /**
     * Reads the current profile on startup or resize.
     *
     * @return the current usable geometry and character policy
     * @throws IOException if the terminal cannot supply a usable profile
     */
    Profile profile() throws IOException;

    /**
     * Waits for the next event without repainting while idle.
     *
     * @return the next event, or QUIT when the input stream ends
     * @throws IOException on input failure
     */
    Input read() throws IOException;

    /**
     * Writes a sanitized run at its absolute position without completing the output batch.
     *
     * @param run clipped, sanitized output from the renderer
     * @throws IOException on transport failure
     */
    void write(Frame.Run run) throws IOException;

    /**
     * Flushes the current output batch. A failure invalidates the physical screen image.
     *
     * @throws IOException if output could not be flushed
     */
    void flush() throws IOException;
}
