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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.render.Ink;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.render.Renderer;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.terminal.Screen.Profile;
import org.egothor.savrita.ui.Application.Workspace;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class WorkspaceTest {
    private static final Profile RGB = new Profile(64, 16, false, Palette.RGB, true);

    private static Frame paint(Root root, Frame frame) {
        Profile profile = frame.profile();
        root.updateProfile(profile);
        root.paint(frame, new Rect(0, 0, profile.columns(), profile.rows()));
        return frame;
    }

    @Test
    void textureUsesThemeInkAndKeepsPreferenceAcrossRestrictions() {
        try (Application app = Application.desktop(); Application other = Application.desktop()) {
            Root root = app.root();
            Frame dark = paint(root, new Frame(RGB));
            assertEquals("░".repeat(64), dark.row(2));
            assertEquals(new Ink(0x2d3644, 0x111b2b, 0), dark.ink(0, 2));
            app.workspace(Workspace.DARK);
            app.selectTheme("modernLight");
            assertEquals("▓".repeat(64), paint(root, new Frame(RGB)).row(2));
            assertEquals(Workspace.LIGHT, other.workspace());
            for (GlyphSet set : List.of(GlyphSet.BASIC, GlyphSet.LEGACY, GlyphSet.ASCII)) {
                root.glyphs(set);
                assertTrue(paint(root, new Frame(RGB)).row(2).isBlank());
            }
            root.glyphs(GlyphSet.EXTENDED);
            for (Palette palette : List.of(Palette.MONO, Palette.UNKNOWN, Palette.ANSI16, Palette.ANSI256)) {
                assertTrue(paint(root, new Frame(new Profile(64, 16, false, palette))).row(2).isBlank());
            }
            assertTrue(paint(root, new Frame(new Profile(64, 16, true, Palette.RGB))).row(2).isBlank());
            assertEquals("▓".repeat(45), paint(root, new Frame(new Profile(45, 12, false, Palette.RGB))).row(2));
        }
    }

    @Test
    void choicesShareOneChannelAndRespectModalScope() {
        List<Application.WorkspaceChange> events = new ArrayList<>();
        try (Application app = Application.desktop(); Automation ui = new Automation(RGB, app.root());
             Observation.Subscription subscription = app.observeWorkspace(events::add)) {
            app.workspace(Workspace.LIGHT);
            assertFalse(app.root().invalidated());
            app.root().openSystemMenu("system");
            ui.tick();
            for (Key key : List.of(Key.DOWN, Key.DOWN, Key.DOWN, Key.RIGHT, Key.DOWN, Key.DOWN, Key.ENTER)) {
                ui.send(new Input(key));
            }
            assertEquals(Workspace.MEDIUM, app.workspace());
            ui.send(new Input(Key.CLICK, 1, 0));
            ui.send(new Input(Key.RELEASE, 1, 0));
            ui.send(new Input(Key.CLICK, 8, 5));
            ui.send(new Input(Key.RELEASE, 8, 5));
            ui.send(new Input(Key.CLICK, 35, 9));
            ui.send(new Input(Key.RELEASE, 35, 9));
            assertEquals(Workspace.DARK, app.workspace());
            app.workspace(Workspace.SOLID);
            assertEquals(List.of(Workspace.MEDIUM, Workspace.DARK, Workspace.SOLID),
                    events.stream().map(Application.WorkspaceChange::current).toList());
            subscription.close();
            app.workspace(Workspace.LIGHT);
            app.ask("Continue?", answer -> {});
            ui.tick();
            ui.send(new Input(Key.MNEMONIC, "y"));
            assertEquals(3, events.size());
        }
    }

    @Test
    void coveredCellsAndSettledOutputStayQuiet() throws IOException {
        List<Frame.Run> output = new ArrayList<>();
        Renderer renderer = new Renderer(new Screen() {
            @Override public Profile profile() {
                return RGB;
            }

            @Override public Input read() {
                return new Input(Key.QUIT);
            }

            @Override public void write(Frame.Run run) {
                output.add(run);
            }

            @Override public void flush() {}
            @Override public void close() {}
        });
        try (Application app = Application.desktop()) {
            Root root = app.root();
            root.open(Node.leaf("note", Controls.input("Note")), "note", new Rect(20, 4, 25, 7), false);
            Frame first = paint(root, renderer.nextFrame(RGB));
            renderer.present(first);
            output.clear();
            app.workspace(Workspace.MEDIUM);
            Frame second = paint(root, renderer.nextFrame(RGB));
            renderer.present(second);
            assertEquals(first.row(6).substring(20, 45), second.row(6).substring(20, 45));
            assertEquals('▒', second.row(6).charAt(0));
            assertFalse(output.isEmpty());
            output.clear();
            app.workspace(Workspace.MEDIUM);
            assertFalse(root.invalidated());
            renderer.present(paint(root, renderer.nextFrame(RGB)));
            assertTrue(output.isEmpty());
        }
    }

    @Test
    void customCanvasHasNoDesktopPreference() {
        try (Application app = Application.canvas(Node.leaf("plot", canvas -> canvas.text(0, "Plot")), "plot")) {
            assertThrows(IllegalStateException.class, app::workspace);
            assertEquals("Plot", paint(app.root(), new Frame(RGB)).row(0).strip());
        }
    }
}
