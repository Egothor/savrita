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

package org.egothor.savrita.example;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.ActionSet;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.StatusBar;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares two independent controllers with the same command and desktop configuration.
 */
final class CounterDesktopTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    private Application direct(CounterDesktop owner) {
        Command command = new Command("add", "Add", owner::canAdd, owner::add);
        ActionSet actions = new ActionSet(List.of(new ActionSet.Entry(command, FunctionKey.F8, false)),
                new ActionSet.Layout(List.of(new ActionSet.Group("count", "Count", 0, "", false)),
                        List.of(new ActionSet.Placement("add", ActionSet.Placement.Surface.MENU,
                                        "count", 0, false, false),
                                new ActionSet.Placement("add", ActionSet.Placement.Surface.STATUS,
                                        "", 0, false, false))));
        Application app = Application.desktop("Counter", "Count accepted entries", actions,
                ThemeCatalogue.builtIns(), List.of(new StatusBar.Text("total", owner::total)));
        app.root().observeCommands(owner::activated);
        return app;
    }

    @Test
    void commandIdentityAndRenderedCellsMatchDirectDesktop() {
        CounterDesktop declared = new CounterDesktop();
        CounterDesktop manual = new CounterDesktop();
        try (Application generated = CounterDesktopApplication.create(declared);
             Application direct = direct(manual);
             Automation actual = new Automation(PROFILE, generated.root());
             Automation expected = new Automation(PROFILE, direct.root())) {
            Command command = generated.actions().command("add");
            assertSame(command, generated.actions().statusItems().getFirst().command());
            assertSame(command, generated.actions().group("count").getFirst());
            assertNotSame(command, direct.actions().command("add"));
            assertEquals(expected.screenshot(), actual.screenshot());
            List<String> generatedEvents = new ArrayList<>();
            List<String> directEvents = new ArrayList<>();
            generated.root().observeCommands(event -> generatedEvents.add(event.commandId() + event.surface()
                    + event.cause() + event.result()));
            direct.root().observeCommands(event -> directEvents.add(event.commandId() + event.surface()
                    + event.cause() + event.result()));
            for (Application app : List.of(generated, direct)) {
                app.root().openMenu("menu");
                app.root().handle(new Screen.Input(Screen.Key.ENTER));
                Frame frame = new Frame(PROFILE);
                app.root().paint(frame, new Rect(0, 0, 80, 24));
                int column = frame.row(23).indexOf("F8 Add");
                assertTrue(column >= 0);
                app.root().click(column + 1, 23);
                app.ask("Continue?", result -> {});
                app.root().handle(FunctionKey.F8.input());
                app.root().activeWindow().orElseThrow().close();
                assertEquals("workspace", app.root().focused());
            }
            assertEquals(" | Total 2", declared.total());
            for (int step = 0; step < 9; step++) {
                actual.send(FunctionKey.F8.input());
                expected.send(FunctionKey.F8.input());
                assertEquals(expected.screenshot(), actual.screenshot());
                assertEquals(manual.total(), declared.total());
                assertEquals(manual.activations(), declared.activations());
                assertEquals(manual.checks(), declared.checks());
            }
            assertEquals(" | Total 10", declared.total());
            assertTrue(declared.activations() > 0);
            assertEquals(directEvents, generatedEvents);
        }
    }

    @Test
    void runClosesTerminalAtEndOfInput() throws IOException {
        boolean[] closed = {false};
        CounterDesktop.run(new Screen() {
            @Override public Profile profile() {
                return PROFILE;
            }

            @Override public Input read() {
                return new Input(Key.QUIT);
            }

            @Override public void write(Frame.Run run) {}

            @Override public void flush() {}

            @Override public void close() {
                closed[0] = true;
            }
        });
        assertTrue(closed[0]);
    }
}
