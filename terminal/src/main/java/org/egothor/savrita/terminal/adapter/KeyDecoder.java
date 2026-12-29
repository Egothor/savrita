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

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen.Input;
import static org.egothor.savrita.terminal.Screen.Key.*;

/**
 * Decodes the xterm character stream into terminal input events.
 * The decoder retains incomplete escape sequences and paste data across polling timeouts.
 */
final class KeyDecoder {
    private enum State { KEY, ESC, CSI, SS3, STRING, STRING_ESC, PASTE }
    private static final String PASTE_END = "\033[201~";
    private static final int PASTE_BYTES = 1024;
    private static final Pattern POINTER = Pattern.compile("<(0|32|64|65);([1-9][0-9]{0,4});([1-9][0-9]{0,4})([Mm])");
    private static final Pattern ALT = Pattern.compile("(?:27;3;([0-9]{2,3})~|([0-9]{2,3});3u)");
    private final boolean mouse;
    private boolean pressed;
    private State state = State.KEY;
    private final StringBuilder buffer = new StringBuilder();
    private boolean overflow;
    private boolean osc;
    private char high;

    KeyDecoder() {
        this(false);
    }

    KeyDecoder(boolean mouse) {
        this.mouse = mouse;
    }

    Input accept(char c) {
        return switch (state) {
            case KEY -> key(c);
            case ESC -> {
                osc = c == ']';
                state = switch (c) {
                    case '[' -> State.CSI;
                    case 'O' -> State.SS3;
                    case ']', 'P', '^', '_', 'X' -> State.STRING;
                    default -> State.KEY;
                };
                buffer.setLength(0);
                yield state == State.KEY ? mnemonic(c) : null;
            }
            case CSI -> csi(c);
            case SS3 -> {
                state = State.KEY;
                yield switch (c) {
                    case 'P' -> FunctionKey.F1.input();
                    case 'Q' -> FunctionKey.F2.input();
                    case 'R' -> FunctionKey.F3.input();
                    case 'S' -> FunctionKey.F4.input();
                    case 'H' -> new Input(HOME);
                    case 'F' -> new Input(END);
                    default -> null;
                };
            }
            case STRING, STRING_ESC -> {
                // BEL is an alternate OSC terminator only. Other strings require ST.
                if ((osc && c == 7) || c == 0x9c || (state == State.STRING_ESC && c == '\\')) {
                    state = State.KEY;
                } else {
                    state = c == 27 ? State.STRING_ESC : State.STRING;
                }
                yield null;
            }
            case PASTE -> paste(c);
        };
    }

    private static Input mnemonic(int code) {
        if (code >= 'A' && code <= 'Z') {
            code += 'a' - 'A';
        }
        return code >= 'a' && code <= 'z' ? new Input(MNEMONIC, Character.toString(code)) : null;
    }

    private Input key(char c) {
        if (high != 0 && Character.isLowSurrogate(c)) {
            String pair = new String(new char[]{high, c});
            high = 0;
            return new Input(TEXT, pair);
        }
        if (Character.isHighSurrogate(c)) {
            high = c;
            return null;
        }
        high = 0;
        return switch (c) {
            case 3, 4, 17 -> new Input(QUIT);
            case 7 -> new Input(ESCAPE);
            case 8, 127 -> new Input(BACKSPACE);
            case 9 -> new Input(NEXT);
            case 10, 13 -> new Input(ENTER);
            case 27 -> {
                state = State.ESC;
                yield null;
            }
            case 0x9b -> {
                buffer.setLength(0);
                state = State.CSI;
                yield null;
            }
            case 0x8f -> {
                state = State.SS3;
                yield null;
            }
            case 0x90, 0x98, 0x9d, 0x9e, 0x9f -> {
                osc = c == 0x9d;
                state = State.STRING;
                yield null;
            }
            default -> Character.isISOControl(c) || Character.isSurrogate(c)
                    ? null : new Input(TEXT, String.valueOf(c));
        };
    }

    private Input csi(char c) {
        if (buffer.length() < 32) {
            buffer.append(c);
        }
        if (c < '@' || c > '~') {
            return null;
        }
        state = State.KEY;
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
            case "1;1P", "11~" -> FunctionKey.F1.input();
            case "1;1Q" -> FunctionKey.F2.input();
            case "1;1R" -> FunctionKey.F3.input();
            case "1;1S" -> FunctionKey.F4.input();
            case "12~" -> FunctionKey.F2.input();
            case "13~" -> FunctionKey.F3.input();
            case "14~" -> FunctionKey.F4.input();
            case "15~" -> FunctionKey.F5.input();
            case "17~" -> FunctionKey.F6.input();
            case "18~" -> FunctionKey.F7.input();
            case "19~" -> FunctionKey.F8.input();
            case "20~" -> FunctionKey.F9.input();
            case "21~" -> FunctionKey.F10.input();
            case "1~", "7~" -> new Input(HOME);
            case "4~", "8~" -> new Input(END);
            case "3~" -> new Input(DELETE);
            case "5~" -> new Input(PAGE_UP);
            case "6~" -> new Input(PAGE_DOWN);
            case "200~" -> {
                state = State.PASTE;
                buffer.setLength(0);
                overflow = false;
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
        buffer.append(c);
        if (buffer.length() > PASTE_BYTES + PASTE_END.length()) {
            overflow = true;
            buffer.delete(0, buffer.length() - PASTE_END.length());
        }
        if (c != '~' || !buffer.toString().endsWith(PASTE_END)) {
            return null;
        }
        state = State.KEY;
        buffer.setLength(buffer.length() - PASTE_END.length());
        if (overflow || buffer.toString().getBytes(StandardCharsets.UTF_8).length > PASTE_BYTES) {
            return new Input(PASTE_LIMIT);
        }
        for (int i = 0; i < buffer.length(); i++) {
            if (Character.isISOControl(buffer.charAt(i))) {
                buffer.setCharAt(i, '?');
            }
        }
        return new Input(TEXT, buffer.toString());
    }
}
