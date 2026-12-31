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

import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.SystemHandler;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Frame;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Draft;
import org.egothor.savrita.ui.Observation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises generated event and dialog shells with real owner-thread input.
 */
final class ReportDeskTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(80, 24, false, Palette.RGB, true);

    @Test
    void generatedCancelTakesPriorityAndModalBlocksUnderlyingMnemonic() {
        ReportDesk owner = new ReportDesk();
        try (Application app = ReportDeskApplication.create(owner);
             Automation ui = new Automation(PROFILE, app.root())) {
            ui.send(FunctionKey.F8.input());
            Draft<ReportOptions> draft = owner.current();
            Observation.Target prior = app.root().focusTarget();
            app.root().message(new Rect(1, 1, 32, 6), "Blocked", false);
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "l"));
            assertEquals("ok", app.root().focused());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals(prior, app.root().focusTarget());
            app.root().focus("draft-actions");
            ui.tick();
            ui.send(new Screen.Input(Screen.Key.RIGHT));
            ui.send(new Screen.Input(Screen.Key.ENTER));
            assertFalse(draft.window().open());
            assertEquals(1, app.root().windows());
            assertEquals(" | Ready", owner.message());
        }
    }

    @Test
    void opensFreshConditionalDraftsWithScopedListeners() {
        ReportDesk owner = new ReportDesk();
        try (Application app = ReportDeskApplication.create(owner);
             Automation ui = new Automation(PROFILE, app.root())) {
            assertEquals("name", app.root().focused());
            ui.send(FunctionKey.F8.input());
            Draft<ReportOptions> first = owner.current();
            Controls.Check flag = first.control("limited", Controls.Check.class);
            ui.send(new Screen.Input(Screen.Key.MNEMONIC, "l"));
            assertEquals("limited", app.root().focused());
            assertFalse(flag.checked());
            flag.checked(true);
            assertEquals(" | Limit changed", owner.message());
            first.window().close();
            ui.tick();
            Frame frame = new Frame(PROFILE);
            app.root().paint(frame, new Rect(0, 0, 80, 24));
            assertTrue(frame.row(23).contains("Limit changed"), frame.row(23));
            ui.send(FunctionKey.F8.input());
            Draft<ReportOptions> next = owner.current();
            assertNotSame(first, next);
            assertFalse(next.control("limited", Controls.Check.class).checked());
            next.window().close();
        }
    }

    @SavritaApplication(mode = SavritaApplication.Mode.DIALOGS, start = "start")
    static final class Questions {
        int dispositions;
        Application.ExitRequest pending;

        void start(Application app) {
            app.ask("Continue?", result -> app.ask("Confirm?", next -> app.exit()));
        }

        @Listen(channel = "observeDialogs")
        void disposition(Observation.DialogOutcome event) {
            dispositions++;
        }

        @SystemHandler("exit")
        void exit(Application.ExitRequest request) {
            pending = request;
        }
    }

    @Test
    void dialogContinuationsAndDeferredExitShareOneSession() {
        Questions owner = new Questions();
        try (Application app = QuestionsApplication.create(owner);
             Automation ui = new Automation(PROFILE, app.root())) {
            assertTrue(app.root().activeScope().modal());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertTrue(app.root().activeScope().modal());
            ui.send(new Screen.Input(Screen.Key.ESCAPE));
            assertEquals(2, owner.dispositions);
            assertTrue(owner.pending.cancel());
            assertFalse(owner.pending.complete());
            app.exit();
            assertTrue(owner.pending.complete());
            assertFalse(owner.pending.cancel());
        }
    }
}
