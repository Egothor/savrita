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

import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentSurface;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;
import static org.egothor.savrita.terminal.Screen.Key.*;
import static org.junit.jupiter.api.Assertions.*;

class KeyDecoderTest {
    private KeyDecoder decoder = new KeyDecoder();

    private Input feed(String input) {
        Input event = null;
        for (char c : input.toCharArray()) {
            assertNull(event);
            event = decoder.accept(c);
        }
        return event;
    }

    @Test
    void distinguishesModifiedNavigationFromPlainNavigation() {
        assertEquals(new Input(UP, "", Input.CTRL), feed("\033[1;5A"));
        assertEquals(new Input(INSERT), feed("\033[2~"));
        assertEquals(new Input(FUNCTION, "F12"), feed("\033[24~"));
        assertEquals(new Input(CONTROL, "q", Input.ALT | Input.CTRL), feed("\033\021"));
    }

    @Test
    void bracketedHostPasteReplacesTheFocusedDocumentSelectionInOneUndoStep() {
        DocumentEditor editor = new DocumentEditor(new DocumentEditor.Limits(64, 32, 2, 8, 4, 64));
        try (Root root = new Root(Node.leaf("text", editor), "text", 1, 1, Theme.modernDark())) {
            root.update(new Rect(0, 0, 36, 4), Palette.RGB);
            assertTrue(editor.load("aXYZb".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            editor.select(0, 1, 0, 4);
            assertNull(feed("\033[200~h"));
            assertEquals("aXYZb", editor.text());
            Input event = feed("é界e\u0301\033[201~");
            assertEquals(new Input(PASTE_TEXT, "hé界e\u0301"), event);
            root.handle(event);
            assertEquals("ahé界e\u0301b", editor.text());
            assertEquals(1, editor.state().undo());
            assertTrue(editor.dirty());
            DocumentEditor.State committed = editor.state();
            DocumentSurface.State selection = editor.navigation();
            root.handle(feed("\033[200~xx\033[201~"));
            root.handle(feed("\033[200~" + "é".repeat(513) + "\033[201~"));
            assertEquals(committed, editor.state());
            assertEquals(selection, editor.navigation());
            assertEquals("ahé界e\u0301b", editor.text());
            assertTrue(editor.undo());
            assertEquals("aXYZb", editor.text());
            assertFalse(editor.dirty());
            assertTrue(editor.redo());
            assertEquals("ahé界e\u0301b", editor.text());
        }
    }

    @Test
    void bracketedPasteRespectsTheEditorCapacityAsOneMutation() {
        Controls.Field ordinary = Controls.input("Name");
        ordinary.maxLength(16);
        ordinary.handle(feed("\033[200~" + "a".repeat(15) + "\033[201~"));
        ordinary.handle(feed("\033[200~🙂\033[201~"));
        assertEquals("a".repeat(15), ordinary.value());
        ordinary.handle(feed("\033[200~中\033[201~"));
        assertEquals("a".repeat(15) + "中", ordinary.value());

        Controls.Field field = Controls.password("Key");
        field.maxLength(16);
        decoder.confidential(true);
        Node node = Node.leaf("key", field);
        try (Root root = new Root(node, "key", 1, 1, new Theme(""))) {
            root.update(new Rect(0, 0, 36, 2), Palette.RGB);
            for (String paste : java.util.List.of("a".repeat(15), "🙂", "中")) {
                assertEquals(new Input(TEXT), feed("\033[200~" + paste + "\033[201~"));
                char[] units = decoder.takeSecret();
                try {
                    root.inputSecret(units);
                } finally {
                    java.util.Arrays.fill(units, '\0');
                }
            }
            char[] copy = field.copySecret();
            try {
                assertArrayEquals(("a".repeat(15) + "中").toCharArray(), copy);
            } finally {
                java.util.Arrays.fill(copy, '\0');
            }
        }
    }

    @Test
    void confidentialKeystrokesAndPastesTransferOnceWithoutStringPayloads() {
        decoder.confidential(true);
        assertEquals(new Input(TEXT), feed("🙂"));
        assertArrayEquals("🙂".toCharArray(), decoder.takeSecret());
        assertNull(decoder.takeSecret());
        assertNull(feed("\033[200~a中"));
        assertEquals(new Input(TEXT), feed("b\033[201~"));
        assertArrayEquals(new char[]{'a', '中', 'b'}, decoder.takeSecret());
        assertEquals(new Input(PASTE_LIMIT), feed("\033[200~" + "中".repeat(342) + "\033[201~"));
        assertNull(decoder.takeSecret());
        assertNull(feed("\033[200~partial"));
        decoder.confidential(false);
        assertEquals(new Input(PASTE_LIMIT), feed("text\033[201~"));
        assertEquals(new Input(TEXT, "x"), feed("x"));
        decoder.confidential(true);
        assertNull(feed("\033[200~partial\033[20"));
        decoder.confidential(false);
        assertEquals(new Input(PASTE_LIMIT), feed("1~"));
        assertEquals(new Input(CONTROL, "q"), feed("\021"));
        decoder.confidential(true);
        assertEquals(new Input(TEXT), feed("a"));
        decoder.clear();
        assertNull(decoder.takeSecret());
    }

    @Test
    void resolvesEscapeOnceAndPreservesTheNextPrefix() {
        long delay = 150_000_000L;
        assertNull(decoder.accept('\033', 0));
        assertNull(decoder.expire(delay - 1));
        assertEquals(new Input(ESCAPE), decoder.expire(delay));
        assertNull(decoder.expire(delay));
        assertNull(decoder.accept('\033', delay));
        assertEquals(new Input(ESCAPE), decoder.accept('\033', delay + 1));
        assertEquals(new Input(ESCAPE), decoder.expire(2 * delay + 1));
        assertNull(feed("\033"));
        assertEquals(new Input(ESCAPE), feed("\033"));
        assertEquals(new Input(FUNCTION, "F1"), feed("OP"));
        assertEquals(new Input(TEXT, "z"), feed("z"));
    }

    @Test
    void renewsTheConfiguredDeadlineForFragmentedKeys() {
        decoder = new KeyDecoder(false, 10);
        assertNull(decoder.accept('\033', 0));
        assertEquals(10_000_000L, decoder.remaining(0));
        assertNull(decoder.accept('[', 9_000_000L));
        assertNull(decoder.expire(10_000_000L));
        assertEquals(new Input(UP), decoder.accept('A', 18_000_000L));
        assertEquals(Long.MAX_VALUE, decoder.remaining(18_000_000L));
    }

    @Test
    void expiresIncompleteSequencesWithoutDispatchingTheirContents() {
        for (String prefix : new String[]{"\033[1;", "\033O", "\033]52;c;", "\033[200~private"}) {
            decoder.confidential(true);
            assertNull(feed(prefix));
            assertNull(decoder.expire(System.nanoTime() + 6_000_000_000L));
            assertNull(decoder.takeSecret());
            assertEquals(new Input(CONTROL, "g"), feed("\007"));
            assertEquals(Long.MAX_VALUE, decoder.remaining(System.nanoTime()));
        }
        assertNull(feed("\033[\007A"));
        assertNull(feed("\033O\007P"));
        assertNull(feed("\033[" + "1".repeat(32) + "Z"));
    }

    @Test
    void latePayloadCannotBecomeACommand() {
        for (String prefix : new String[]{"\033[200~private", "\033]52;c;"}) {
            assertNull(feed(prefix));
            long now = System.nanoTime() + 6_000_000_000L;
            assertNull(decoder.expire(now));
            String suffix = "late\021\033q" + (prefix.endsWith(";") ? "\033\\" : "\033[201~");
            for (char unit : suffix.toCharArray()) {
                assertNull(decoder.accept(unit, now));
            }
            assertEquals(new Input(ENTER), decoder.accept('\r', now));
        }
    }

    @Test
    void fragmentedKeysAndData() {
        assertNull(feed("\033["));
        assertEquals(new Input(PREVIOUS), feed("Z"));
        assertEquals(new Input(UP), feed("\033[A"));
        assertEquals(new Input(DOWN), feed("\033[B"));
        assertEquals(new Input(RIGHT), feed("\033[C"));
        assertEquals(new Input(LEFT), feed("\033[D"));
        assertEquals(new Input(CONTROL, "g"), feed("\007"));
        assertEquals(new Input(PASTE_TEXT, "?"), feed("\033[200~\007\033[201~"));
        assertEquals(new Input(NEXT), feed("\t"));
        assertEquals(new Input(ENTER), feed("\r"));
        assertEquals(new Input(BACKSPACE), feed("\177"));
        assertEquals(new Input(TEXT, "界"), feed("界"));
        assertEquals(new Input(TEXT, "🙂"), feed("🙂"));
        assertEquals(new Input(COPY), feed("\003"));
        assertEquals(new Input(PASTE), feed("\026"));
        assertEquals(new Input(CONTROL, "q"), feed("\021"));
        assertEquals(new Input(CONTROL, "d"), feed("\004"));
    }

    @Test
    void navigationAndMnemonicsRemainDistinctFromPastedText() {
        assertEquals(new Input(HOME), feed("\033[H"));
        assertEquals(new Input(END), feed("\033OF"));
        assertEquals(new Input(DELETE), feed("\033[3~"));
        assertEquals(new Input(PAGE_UP), feed("\033[5~"));
        assertEquals(new Input(PAGE_DOWN), feed("\033[6~"));
        assertEquals(new Input(MNEMONIC, "s"), feed("\033s"));
        assertEquals(new Input(PASTE_TEXT, "?s"), feed("\033[200~\033s\033[201~"));
    }

    @Test
    void hostShortcutsRequireDistinctCtrlAltSequencesAndNeverComeFromPaste() {
        for (String sequence : new String[]{"\033\003", "\033[99;7u", "\033[27;7;99~"}) {
            assertEquals(new Input(HOST_COPY), feed(sequence));
        }
        for (String sequence : new String[]{"\033\031", "\033[121;7u", "\033[27;7;121~"}) {
            assertEquals(new Input(HOST_COPY_ALT), feed(sequence));
        }
        assertEquals(new Input(CONTROL, "c", Input.SHIFT | Input.CTRL), feed("\033[99;6u"));
        assertEquals(new Input(CONTROL, "c", Input.SHIFT | Input.CTRL), feed("\033[27;6;99~"));
        assertEquals(new Input(MNEMONIC, "c"), feed("\033c"));
        assertEquals(new Input(FUNCTION, "F9"), feed("\033[20~"));
        assertEquals(new Input(MNEMONIC, "y"), feed("\033y"));
        assertEquals(new Input(COPY), feed("\003"));
        assertEquals(new Input(PASTE), feed("\026"));
        assertEquals(new Input(CONTROL, "q"), feed("\021"));
        assertEquals(new Input(PASTE_TEXT, "???[99;7u?[27;7;121~"), feed("\033[200~\033\003\033[99;7u\033[27;7;121~\033[201~"));
        assertNull(feed("\033]52;c;\033\003\007"));
    }

    @Test
    void acceptsAltEncodingsAndFunctionKeyFallbacksWithoutConsumingText() {
        for (String sequence : new String[]{"\033OP", "\033[11~", "\033[1;1P"}) {
            assertEquals(new Input(FUNCTION, "F1"), feed(sequence));
        }
        assertEquals(new Input(MNEMONIC, "h"), feed("\033h"));
        for (String sequence : new String[]{"\033s", "\033S", "\033[115;3u", "\033[27;3;115~"}) {
            assertEquals(new Input(MNEMONIC, "s"), feed(sequence));
        }
        assertEquals(new Input(FUNCTION, "F2"), feed("\033OQ"));
        assertEquals(new Input(FUNCTION, "F2"), feed("\033[12~"));
        assertEquals(new Input(FUNCTION, "F3"), feed("\033OR"));
        assertEquals(new Input(FUNCTION, "F4"), feed("\033OS"));
        assertEquals(new Input(FUNCTION, "F8"), feed("\033[19~"));
        assertEquals(new Input(FUNCTION, "F4"), feed("\033[14~"));
        assertEquals(new Input(FUNCTION, "F9"), feed("\033[20~"));
        assertEquals(new Input(FUNCTION, "F10"), feed("\033[21~"));
        assertEquals(new Input(CONTROL, "s"), feed("\033[115;5u"));
        assertEquals(new Input(CHARACTER, "ϧ", Input.ALT), feed("\033[27;3;999~"));
        assertEquals(new Input(TEXT, "s"), feed("s"));
        assertEquals(new Input(PASTE_TEXT, "?[115;3u"), feed("\033[200~\033[115;3u\033[201~"));
    }

    @Test
    void acceptsOnlyOptedInPrimaryPressAndVerticalWheelReports() {
        assertNull(feed("\033[<0;2;3M"));
        decoder = new KeyDecoder(true);
        assertNull(feed("\033[<0;2;"));
        assertEquals(new Input(CLICK, 1, 2), feed("3M"));
        assertEquals(new Input(WHEEL_UP, 0, 0), feed("\033[<64;1;1M"));
        assertEquals(new Input(WHEEL_DOWN, 3, 5), feed("\033[<65;4;6M"));
        assertEquals(new Input(DRAG, 0, 0), feed("\033[<32;1;1M"));
        assertEquals(new Input(RELEASE, 0, 0), feed("\033[<0;1;1m"));
        for (String invalid : new String[]{"0;1;1m", "1;1;1M", "32;1;1M", "4;1;1M",
                "0;0;1M", "0;1;0M", "0;65537;1M", "0;1;99999999999999999999999999999M",
                "0;;1M", "0;1;1;1M", "0;1;1\021M"}) {
            assertNull(feed("\033[<" + invalid), invalid);
        }
        assertEquals(new Input(PASTE_TEXT, "?[<0;1;1M"), feed("\033[200~\033[<0;1;1M\033[201~"));
        assertEquals(new Input(NEXT), feed("\t"));
    }

    @Test
    void pasteNeverDispatchesCommands() {
        assertNull(feed("\033[200~a\t\003\026\021\r\033[Z"));
        assertEquals(new Input(PASTE_TEXT, "a??????[Z"), feed("\033[201~"));
        assertEquals(new Input(PASTE_LIMIT), feed("\033[200~" + "x".repeat(1025) + "\033[201~"));
        assertEquals(new Input(PASTE_TEXT, "x".repeat(1024)), feed("\033[200~" + "x".repeat(1024) + "\033[201~"));
        assertEquals(new Input(PASTE_LIMIT), feed("\033[200~" + "界".repeat(342) + "\033[201~"));
        assertEquals(new Input(CONTROL, "q"), feed("\021"));
    }

    @Test
    void bellEndsOscButCannotExposeCommandsInsideOtherStrings() {
        assertNull(feed("\033Pfoo\007\021\033\\"));
        assertNull(feed("\033_bar\007\003\033\\"));
        assertNull(feed("\u0090foo\007\r\u009c"));
        assertNull(feed("\033]title\007"));
        assertEquals(new Input(CONTROL, "q"), feed("\021"));
    }

    @Test
    void unsupportedEscapesCannotActivateControls() {
        assertNull(feed("\033]52;abc\021\007"));
        assertNull(feed("\033Pfoo\003\033\\"));
        assertNull(feed("\033[1;9A"));
        assertNull(feed("\033[123456789012345678901234567890123456789Z"));
        assertNull(feed("\033[1;0A"));
        assertEquals(new Input(TEXT, "x"), feed("x"));
    }
}
