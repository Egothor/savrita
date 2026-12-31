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
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen.Input;
import static org.egothor.savrita.terminal.Screen.Key.*;

/**
 * Decodes the xterm character stream into terminal input events.
 * Polling preserves fragments until their inter-character deadline.
 */
final class KeyDecoder {
    private enum State { KEY, ESC, CSI, SS3, STRING, STRING_ESC, PASTE }
    private static final String PASTE_END = "\033[201~";
    private static final int PASTE_BYTES = 1024;
    private static final Pattern POINTER = Pattern.compile("<(0|32|64|65);([1-9][0-9]{0,4});([1-9][0-9]{0,4})([Mm])");
    private static final Pattern ALT = Pattern.compile("(?:27;3;([0-9]{2,3})~|([0-9]{2,3});3u)");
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

    void confidential(boolean enabled) {
        if (confidential != enabled) {
            discard = state == State.PASTE;
            int prefix = recovering ? used : discard ? delimiterPrefix() : 0;
            clear();
            // Retain only protocol progress, never the unfinished payload.
            PASTE_END.getChars(0, prefix, paste, 0);
            used = prefix;
            confidential = enabled;
        }
    }

    private int delimiterPrefix() {
        for (int length = Math.min(used, PASTE_END.length() - 1); length > 0; length--) {
            int matched = 0;
            while (matched < length && paste[used - length + matched] == PASTE_END.charAt(matched)) {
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

    private Input text(char[] units) {
        if (confidential) {
            char[] previous = secret.getAndSet(units);
            if (previous != null) {
                Arrays.fill(previous, '\0');
            }
            return new Input(TEXT);
        }
        return new Input(TEXT, new String(units));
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
            return new Input(ESCAPE);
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
                yield switch (c) {
                    case 3 -> new Input(HOST_COPY);
                    case 25 -> new Input(HOST_COPY_ALT);
                    default -> state == State.KEY ? mnemonic(c) : null;
                };
            }
            case CSI -> csi(c, now);
            case SS3 -> {
                if (c < '@' || c > '~') {
                    overflow = true;
                    yield null;
                }
                state = State.KEY;
                if (overflow) {
                    yield null;
                }
                yield switch (c) {
                    case 'P' -> function(FunctionKey.F1);
                    case 'Q' -> function(FunctionKey.F2);
                    case 'R' -> function(FunctionKey.F3);
                    case 'S' -> function(FunctionKey.F4);
                    case 'H' -> new Input(HOME);
                    case 'F' -> new Input(END);
                    default -> null;
                };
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

    private static Input function(FunctionKey key) {
        return new Input(FUNCTION, Character.toString(key.mnemonic()));
    }

    private static Input mnemonic(int code) {
        if (code >= 'A' && code <= 'Z') {
            code += 'a' - 'A';
        }
        return code >= 'a' && code <= 'z' ? new Input(MNEMONIC, Character.toString(code)) : null;
    }

    private Input key(char c) {
        if (high != 0 && Character.isLowSurrogate(c)) {
            char first = high;
            high = 0;
            return text(new char[]{first, c});
        }
        if (Character.isHighSurrogate(c)) {
            high = c;
            return null;
        }
        high = 0;
        return switch (c) {
            case 3 -> new Input(COPY);
            case 22 -> new Input(PASTE);
            case 4, 17 -> new Input(QUIT);
            case 7 -> new Input(ESCAPE);
            case 8, 127 -> new Input(BACKSPACE);
            case 9 -> new Input(NEXT);
            case 10, 13 -> new Input(ENTER);
            case 27 -> {
                state = State.ESC;
                yield null;
            }
            case 0x9b -> {
                overflow = false;
                buffer.setLength(0);
                state = State.CSI;
                yield null;
            }
            case 0x8f -> {
                overflow = false;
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
            default -> Character.isISOControl(c) || Character.isSurrogate(c)
                    ? null : text(new char[]{c});
        };
    }

    private Input csi(char c, long now) {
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
        if (graphics != null && !recovering && (c == 'c' || c == 't')) {
            graphics.reply(buffer.toString(), now, false);
            return null;
        }
        if (buffer.length() == 1) {
            return switch (c) {
                case 'A' -> new Input(UP);
                case 'B' -> new Input(DOWN);
                case 'C' -> new Input(RIGHT);
                case 'D' -> new Input(LEFT);
                case 'Z' -> new Input(PREVIOUS);
                case 'H' -> new Input(HOME);
                case 'F' -> new Input(END);
                default -> null;
            };
        }
        if (mouse && (c == 'M' || c == 'm')) {
            return pointer();
        }
        java.util.regex.Matcher alt = ALT.matcher(buffer);
        if (alt.matches()) {
            return mnemonic(Integer.parseInt(alt.group(1) == null ? alt.group(2) : alt.group(1)));
        }
        return switch (buffer.toString()) {
            case "99;7u", "27;7;99~" -> new Input(HOST_COPY);
            case "121;7u", "27;7;121~" -> new Input(HOST_COPY_ALT);
            case "1;1P", "11~" -> function(FunctionKey.F1);
            case "1;1Q" -> function(FunctionKey.F2);
            case "1;1R" -> function(FunctionKey.F3);
            case "1;1S" -> function(FunctionKey.F4);
            case "12~" -> function(FunctionKey.F2);
            case "13~" -> function(FunctionKey.F3);
            case "14~" -> function(FunctionKey.F4);
            case "15~" -> function(FunctionKey.F5);
            case "17~" -> function(FunctionKey.F6);
            case "18~" -> function(FunctionKey.F7);
            case "19~" -> function(FunctionKey.F8);
            case "20~" -> function(FunctionKey.F9);
            case "21~" -> function(FunctionKey.F10);
            case "1~", "7~" -> new Input(HOME);
            case "4~", "8~" -> new Input(END);
            case "3~" -> new Input(DELETE);
            case "5~" -> new Input(PAGE_UP);
            case "6~" -> new Input(PAGE_DOWN);
            case "200~" -> {
                state = State.PASTE;
                buffer.setLength(0);
                clear();
                discard = false;
                yield null;
            }
            default -> null;
        };
    }

    private Input pointer() {
        java.util.regex.Matcher report = POINTER.matcher(buffer);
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
        org.egothor.savrita.terminal.Screen.Key key = switch (report.group(1)) {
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
            if (c == PASTE_END.charAt(used)) {
                if (++used == PASTE_END.length()) {
                    used = 0;
                    state = State.KEY;
                }
            } else {
                used = c == PASTE_END.charAt(0) ? 1 : 0;
            }
            return null;
        }
        if (used == paste.length) {
            overflow = true;
            int keep = PASTE_END.length() - 1;
            System.arraycopy(paste, used - keep, paste, 0, keep);
            Arrays.fill(paste, keep, used, '\0');
            used = keep;
        }
        paste[used++] = c;
        if (c != '~' || used < PASTE_END.length()) {
            return null;
        }
        int size = used - PASTE_END.length();
        for (int i = 0; i < PASTE_END.length(); i++) {
            if (paste[size + i] != PASTE_END.charAt(i)) {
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
            return text(Arrays.copyOf(paste, size));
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
