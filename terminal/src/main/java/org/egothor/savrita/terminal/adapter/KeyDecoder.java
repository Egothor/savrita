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

package org.egothor.savrita.terminal.adapter;

import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import org.egothor.savrita.terminal.Screen.Key;
import static org.egothor.savrita.terminal.Screen.Input.*;
import org.egothor.savrita.terminal.Screen.Input;
import static org.egothor.savrita.terminal.Screen.Key.*;

/**
 * Decodes the xterm character stream into terminal input events.
 * Polling preserves fragments until their inter-character deadline.
 */
final class KeyDecoder {
    private enum State { KEY, ESC, ALT_HIGH, CSI, SS3, LINUX_FUNCTION, STRING, STRING_ESC, PASTE }
    private static final String PASTE_END = "\033[201~";
    private static final String C1_PASTE_END = "\u009b201~";
    private static final int PASTE_BYTES = 1024;
    private static final Pattern POINTER = Pattern.compile("<(0|32|64|65);([1-9][0-9]{0,4});([1-9][0-9]{0,4})([Mm])");
    private static final Pattern DIRECT = Pattern.compile("(?:1;([1-8]))?([A-Z])");
    private static final Pattern SS3_KEY = Pattern.compile("(?:(?:1;)?([1-8]))?([A-Za-z])");
    private static final Pattern TILDE = Pattern.compile("([1-9][0-9]?)(?:;([1-8]))?~");
    private static final Pattern EXTENDED = Pattern.compile(
            "(?:27;([1-8]);([1-9][0-9]{0,6})~|([1-9][0-9]{0,6})(?:;([1-8]))?u)");
    private static final int[] FUNCTION_CODES = {11, 12, 13, 14, 15, 17, 18, 19, 20, 21,
            23, 24, 25, 26, 28, 29, 31, 32, 33, 34};
    private static final long PAYLOAD_TIMEOUT = TimeUnit.SECONDS.toNanos(5);
    private final boolean mouse;
    private final long escapeTimeout;
    private long deadline;
    private boolean pressed;
    private State state = State.KEY;
    private final StringBuilder buffer = new StringBuilder();
    private boolean overflow;
    private boolean confidential;
    private boolean discard;
    private boolean recovering;
    private final java.util.concurrent.atomic.AtomicReference<char[]> secret = new java.util.concurrent.atomic.AtomicReference<>();
    private final char[] paste = new char[PASTE_BYTES + PASTE_END.length()];
    private int used;
    private boolean c1;
    private String pasteEnd = PASTE_END;

    void confidential(boolean enabled) {
        if (confidential != enabled) {
            discard = state == State.PASTE;
            int prefix = recovering ? used : discard ? delimiterPrefix() : 0;
            clear();
            // Retain only protocol progress, never the unfinished payload.
            pasteEnd.getChars(0, prefix, paste, 0);
            used = prefix;
            confidential = enabled;
        }
    }

    private int delimiterPrefix() {
        for (int length = Math.min(used, pasteEnd.length() - 1); length > 0; length--) {
            int matched = 0;
            while (matched < length && paste[used - length + matched] == pasteEnd.charAt(matched)) {
                matched++;
            }
            if (matched == length) {
                return length;
            }
        }
        return 0;
    }

    char[] takeSecret() {
        return secret.getAndSet(null);
    }

    void clear() {
        char[] previous = takeSecret();
        if (previous != null) {
            Arrays.fill(previous, '\0');
        }
        Arrays.fill(paste, '\0');
        used = 0;
        high = 0;
        overflow = false;
    }

    private Input text(char[] units, Key kind, int modifiers) {
        if (confidential) {
            char[] previous = secret.getAndSet(units);
            if (previous != null) {
                Arrays.fill(previous, '\0');
            }
            return new Input(TEXT);
        }
        return new Input(kind, new String(units), modifiers);
    }

    private boolean osc;
    private boolean apc;
    private GraphicsTransport graphics;

    void graphics(GraphicsTransport transport) {
        graphics = transport;
    }
    private char high;

    KeyDecoder() {
        this(false);
    }

    KeyDecoder(boolean mouse) {
        this(mouse, 150);
    }

    KeyDecoder(boolean mouse, int escapeMillis) {
        this.mouse = mouse;
        escapeTimeout = TimeUnit.MILLISECONDS.toNanos(escapeMillis);
    }

    long remaining(long now) {
        return state == State.KEY ? Long.MAX_VALUE : Math.max(0, deadline - now);
    }

    Input expire(long now) {
        if (remaining(now) != 0) {
            return null;
        }
        State previous = state;
        boolean reply = responsePrefix();
        state = State.KEY;
        buffer.setLength(0);
        clear();
        // Clear the payload immediately. Allow one bounded interval for a late
        // terminator without interpreting its suffix as shortcuts or text.
        if (!recovering && (reply || previous == State.PASTE || previous == State.STRING || previous == State.STRING_ESC)) {
            recovering = true;
            state = previous;
            deadline = now + PAYLOAD_TIMEOUT;
        } else {
            recovering = false;
        }
        return previous == State.ESC ? new Input(ESCAPE) : null;
    }

    Input accept(char c) {
        return accept(c, System.nanoTime());
    }

    Input accept(char c, long now) {
        // A fresh control introducer cancels an incomplete CSI. Retain the
        // new sequence even when the previous response has already expired.
        if (graphics != null && state == State.CSI && (c == 27 || c == 0x9b || c == 0x9f)) {
            buffer.setLength(0);
            recovering = false;
            state = State.KEY;
        }
        if (recovering && c == 7) {
            clear();
            state = State.KEY;
            recovering = false;
            return new Input(CONTROL, "g");
        }
        Input event = decode(c, now);
        if (recovering) {
            if (state == State.KEY) {
                recovering = false;
            }
            return null;
        }
        if (state != State.KEY) {
            boolean payload = state == State.PASTE || state == State.STRING || state == State.STRING_ESC;
            deadline = now + (payload ? PAYLOAD_TIMEOUT : escapeTimeout);
            if (responsePrefix()) {
                deadline = Math.max(deadline, graphics.probeDeadline());
            }
        }
        return event;
    }

    private boolean responsePrefix() {
        return graphics != null && state == State.CSI && !buffer.isEmpty()
                && "?46".indexOf(buffer.charAt(0)) >= 0;
    }

    private Input decode(char c, long now) {
        return switch (state) {
            case KEY -> key(c);
            case ESC -> {
                if (c == 27) {
                    yield new Input(ESCAPE);
                }
                c1 = false;
                osc = c == ']';
                apc = c == '_';
                state = switch (c) {
                    case '[' -> State.CSI;
                    case 'O' -> State.SS3;
                    case ']', 'P', '^', '_', 'X' -> State.STRING;
                    default -> State.KEY;
                };
                buffer.setLength(0);
                overflow = false;
                if (state != State.KEY) {
                    yield null;
                }
                if (Character.isHighSurrogate(c)) {
                    high = c;
                    state = State.ALT_HIGH;
                    yield null;
                }
                yield c < 32 || c == 127 ? control(c, ALT) : character(c, ALT);
            }
            case ALT_HIGH -> {
                state = State.KEY;
                char first = high;
                high = 0;
                yield Character.isLowSurrogate(c) ? character(Character.toCodePoint(first, c), ALT) : null;
            }
            case CSI, SS3 -> sequence(c, now);
            case LINUX_FUNCTION -> {
                state = State.KEY;
                if (c == 27 || c == 0x9b || c == 0x8f) {
                    yield key(c);
                }
                yield c >= 'A' && c <= 'E' ? function(c - 'A' + 1, 0) : null;
            }
            case STRING, STRING_ESC -> {
                // BEL is an alternate OSC terminator only. Other strings require ST.
                if ((osc && c == 7) || c == 0x9c || (state == State.STRING_ESC && c == '\\')) {
                    if (apc && graphics != null && !overflow && !recovering) {
                        graphics.reply(buffer.toString(), now, true);
                    }
                    buffer.setLength(0);
                    state = State.KEY;
                } else {
                    if (apc && graphics != null && state == State.STRING_ESC) {
                        overflow = true;
                    }
                    if (apc && graphics != null && c != 27) {
                        if (buffer.length() < 128 && c >= ' ' && c <= '~' && state != State.STRING_ESC) {
                            buffer.append(c);
                        } else {
                            overflow = true;
                        }
                    }
                    state = c == 27 ? State.STRING_ESC : State.STRING;
                }
                yield null;
            }
            case PASTE -> paste(c);
        };
    }

    private static Input function(int number, int modifiers) {
        return new Input(FUNCTION, "F" + number, modifiers);
    }

    private static Input control(int code, int modifiers) {
        Key key = switch (code) {
            case 8, 127 -> BACKSPACE;
            case 9 -> NEXT;
            case 10, 13 -> ENTER;
            case 27 -> ESCAPE;
            default -> null;
        };
        if (key != null) {
            return new Input(key, "", modifiers);
        }
        int letter = switch (code) {
            case 0 -> ' ';
            case 28 -> '\\';
            case 29 -> ']';
            case 30 -> '^';
            case 31 -> '_';
            default -> 'a' + code - 1;
        };
        return shortcut(letter, modifiers | CTRL);
    }

    private static Input shortcut(int code, int modifiers) {
        String value = Character.toString(code);
        if (modifiers == CTRL) {
            if (code == 'c') {
                return new Input(COPY);
            }
            if (code == 'v') {
                return new Input(PASTE);
            }
        }
        if (modifiers == (CTRL | ALT)) {
            if (code == 'c') {
                return new Input(HOST_COPY);
            }
            if (code == 'y') {
                return new Input(HOST_COPY_ALT);
            }
        }
        return new Input(CONTROL, value, modifiers);
    }

    private Input character(int code, int modifiers) {
        if (!Character.isValidCodePoint(code) || Character.isISOControl(code)
                || code >= Character.MIN_SURROGATE && code <= Character.MAX_SURROGATE) {
            return null;
        }
        if ((modifiers & (ALT | CTRL)) == 0) {
            return text(Character.toChars(code), TEXT, modifiers);
        }
        int lower = code >= 'A' && code <= 'Z' ? code + 'a' - 'A' : code;
        boolean letter = lower >= 'a' && lower <= 'z';
        if ((modifiers & CTRL) != 0 && (letter || " [\\]^_?".indexOf(lower) >= 0)) {
            return shortcut(lower, modifiers);
        }
        if (modifiers == ALT && letter) {
            return new Input(MNEMONIC, Character.toString(lower), modifiers);
        }
        return new Input(CHARACTER, Character.toString(code), modifiers);
    }

    private Input key(char c) {
        if (high != 0 && Character.isLowSurrogate(c)) {
            char first = high;
            high = 0;
            return text(new char[]{first, c}, TEXT, 0);
        }
        if (Character.isHighSurrogate(c)) {
            high = c;
            return null;
        }
        high = 0;
        return switch (c) {
            case 27 -> {
                state = State.ESC;
                yield null;
            }
            case 0x9b -> {
                c1 = true;
                overflow = false;
                buffer.setLength(0);
                state = State.CSI;
                yield null;
            }
            case 0x8f -> {
                overflow = false;
                buffer.setLength(0);
                state = State.SS3;
                yield null;
            }
            case 0x90, 0x98, 0x9d, 0x9e, 0x9f -> {
                osc = c == 0x9d;
                apc = c == 0x9f;
                buffer.setLength(0);
                overflow = false;
                state = State.STRING;
                yield null;
            }
            default -> c < 32 || c == 127 ? control(c, 0) : character(c, 0);
        };
    }

    private Input sequence(char c, long now) {
        boolean ss3 = state == State.SS3;
        if (!ss3 && c == '[' && buffer.isEmpty() && !overflow) {
            state = State.LINUX_FUNCTION;
            return null;
        }
        if (buffer.length() < 32 && c >= ' ' && c <= '~') {
            buffer.append(c);
        } else {
            overflow = true;
        }
        if (c < '@' || c > '~') {
            return null;
        }
        state = State.KEY;
        if (overflow) {
            return null;
        }
        if (!ss3 && graphics != null && !recovering && (c == 'c' || c == 't')) {
            graphics.reply(buffer.toString(), now, false);
            return null;
        }
        if (!ss3 && mouse && (c == 'M' || c == 'm')) {
            return pointer();
        }
        if (!ss3 && "200~".contentEquals(buffer)) {
            state = State.PASTE;
            pasteEnd = c1 ? C1_PASTE_END : PASTE_END;
            buffer.setLength(0);
            clear();
            discard = false;
            return null;
        }
        Matcher direct = (ss3 ? SS3_KEY : DIRECT).matcher(buffer);
        if (direct.matches()) {
            return direct(c, modifiers(direct.group(1)), ss3);
        }
        if (ss3) {
            return null;
        }
        Matcher tilde = TILDE.matcher(buffer);
        if (tilde.matches()) {
            return tilde(Integer.parseInt(tilde.group(1)), modifiers(tilde.group(2)));
        }
        Matcher extended = EXTENDED.matcher(buffer);
        if (extended.matches()) {
            return extended(extended);
        }
        return null;
    }

    private static int modifiers(String parameter) {
        return parameter == null ? 0 : Integer.parseInt(parameter) - 1;
    }

    private static Input direct(char c, int modifiers, boolean ss3) {
        Key key = switch (c) {
            case 'A' -> UP;
            case 'B' -> DOWN;
            case 'C' -> RIGHT;
            case 'D' -> LEFT;
            case 'H' -> HOME;
            case 'F' -> END;
            default -> null;
        };
        if (key != null) {
            return new Input(key, "", modifiers);
        }
        if (c >= 'P' && c <= 'S') {
            return function(c - 'P' + 1, modifiers);
        }
        if (c == 'E') {
            return new Input(KEYPAD, "Begin", modifiers);
        }
        if (c == 'Z' && !ss3) {
            return new Input(PREVIOUS, "", modifiers | SHIFT);
        }
        return ss3 ? keypad(c, modifiers) : null;
    }

    private static Input keypad(char c, int modifiers) {
        String symbol = switch (c) {
            case 'M' -> "Enter";
            case 'X' -> "=";
            case 'j' -> "*";
            case 'k' -> "+";
            case 'l' -> ",";
            case 'm' -> "-";
            case 'n' -> ".";
            case 'o' -> "/";
            default -> c >= 'p' && c <= 'y' ? Character.toString('0' + c - 'p') : null;
        };
        return symbol == null ? null : new Input(KEYPAD, symbol, modifiers);
    }

    private static Input tilde(int code, int modifiers) {
        Key key = switch (code) {
            case 1, 7 -> HOME;
            case 2 -> INSERT;
            case 3 -> DELETE;
            case 4, 8 -> END;
            case 5 -> PAGE_UP;
            case 6 -> PAGE_DOWN;
            default -> null;
        };
        if (key != null) {
            return new Input(key, "", modifiers);
        }
        for (int i = 0; i < FUNCTION_CODES.length; i++) {
            if (FUNCTION_CODES[i] == code) {
                return function(i + 1, modifiers);
            }
        }
        return null;
    }

    private Input extended(Matcher report) {
        boolean xterm = report.group(1) != null;
        int code = Integer.parseInt(report.group(xterm ? 2 : 3));
        int modifiers = modifiers(report.group(xterm ? 1 : 4));
        if (code == 9 && (modifiers & SHIFT) != 0) {
            return new Input(PREVIOUS, "", modifiers);
        }
        if (code == 8 || code == 9 || code == 10 || code == 13 || code == 27 || code == 127) {
            return control(code, modifiers);
        }
        // Kitty reserves the BMP private-use range for protocol-specific keys.
        if (code >= 0xe000 && code <= 0xf8ff) {
            return null;
        }
        return character(code, modifiers);
    }

    private Input pointer() {
        Matcher report = POINTER.matcher(buffer);
        if (!report.matches()) {
            return null;
        }
        int x = Integer.parseInt(report.group(2)) - 1;
        int y = Integer.parseInt(report.group(3)) - 1;
        if (x >= 65536 || y >= 65536) {
            return null;
        }
        if (report.group(4).equals("m")) {
            if (!pressed || !report.group(1).equals("0")) {
                return null;
            }
            pressed = false;
            return new Input(RELEASE, x, y);
        }
        Key key = switch (report.group(1)) {
            case "0" -> CLICK;
            case "32" -> DRAG;
            case "64" -> WHEEL_UP;
            case "65" -> WHEEL_DOWN;
            default -> throw new IllegalStateException("Unexpected pointer code");
        };
        if (key == DRAG && !pressed) {
            return null;
        }
        if (key == CLICK) {
            pressed = true;
        }
        return new Input(key, x, y);
    }

    private Input paste(char c) {
        if (recovering) {
            // Keep only the delimiter prefix, never delayed confidential text.
            if (c == pasteEnd.charAt(used)) {
                if (++used == pasteEnd.length()) {
                    used = 0;
                    state = State.KEY;
                }
            } else {
                used = c == pasteEnd.charAt(0) ? 1 : 0;
            }
            return null;
        }
        if (used == PASTE_BYTES + pasteEnd.length()) {
            overflow = true;
            int keep = pasteEnd.length() - 1;
            System.arraycopy(paste, used - keep, paste, 0, keep);
            Arrays.fill(paste, keep, used, '\0');
            used = keep;
        }
        paste[used++] = c;
        if (c != '~' || used < pasteEnd.length()) {
            return null;
        }
        int size = used - pasteEnd.length();
        for (int i = 0; i < pasteEnd.length(); i++) {
            if (paste[size + i] != pasteEnd.charAt(i)) {
                return null;
            }
        }
        state = State.KEY;
        try {
            if (discard || overflow || bytes(size) > PASTE_BYTES) {
                return new Input(PASTE_LIMIT);
            }
            for (int i = 0; i < size; i++) {
                if (Character.isISOControl(paste[i])) {
                    paste[i] = '?';
                }
            }
            return text(Arrays.copyOf(paste, size), PASTE_TEXT, 0);
        } finally {
            Arrays.fill(paste, 0, used, '\0');
            used = 0;
            discard = false;
            overflow = false;
        }
    }

    private int bytes(int size) {
        int count = 0;
        int i = 0;
        while (i < size) {
            char unit = paste[i++];
            if (Character.isHighSurrogate(unit) && i < size && Character.isLowSurrogate(paste[i])) {
                count += 4;
                i++;
            } else if (unit < 128 || Character.isSurrogate(unit)) {
                count++;
            } else {
                count += unit < 2048 ? 2 : 3;
            }
        }
        return count;
    }
}
