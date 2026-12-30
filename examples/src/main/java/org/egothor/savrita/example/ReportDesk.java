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

import java.util.Set;
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.StatusText;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Draft;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;

/**
 * Opens an independent conditional report draft on each invocation. Only confirmed
 * values become the next draft's initial values.
 */
@SavritaApplication(mode = SavritaApplication.Mode.EVENTS, content = "content",
        focus = "name", start = "ready", system = true, name = "Reports", about = "Report settings")
@MenuGroup(id = "report", label = "Report", order = 0)
final class ReportDesk {
    private ReportOptions settings = new ReportOptions("Daily", false, 10, "records",
            ReportOptions.Format.TEXT, Set.of(ReportOptions.Column.QUEUE), "");
    private final Controls.Field name = Controls.input("Report");
    private Application application;
    private Draft<ReportOptions> current;
    private String message = "Ready";

    Node content() {
        name.value(settings.name());
        return Node.leaf("name", name);
    }

    void ready(Application app) {
        application = app;
    }

    @Action(id = "options", label = "Options", key = FunctionKey.F8,
            place = {@Place(group = "report", order = 0), @Place(surface = Place.Surface.STATUS, order = 0)})
    void options() {
        Draft<ReportOptions> draft = ReportOptionsForm.open(application.root(), settings, value -> {
            settings = value;
            name.value(value.name());
            message = "Applied";
        });
        try {
            draft.window().own(ReportDraftListeners.bind(new ReportDraft(draft), application.root()));
            current = draft;
        } catch (RuntimeException | Error failure) {
            try {
                draft.window().close();
            } catch (RuntimeException | Error cleanup) {
                if (failure != cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
    }

    Draft<ReportOptions> current() {
        return current;
    }

    @StatusText(id = "message", order = 0)
    String message() {
        return " | " + message;
    }

    final class ReportDraft {
        final Draft<ReportOptions> draft;

        ReportDraft(Draft<ReportOptions> draft) {
            this.draft = draft;
        }

        @Listen(source = "draft", control = "limited", channel = "observeBoolean")
        void changed(Observation.BooleanChange event) {
            message = "Limit changed";
        }
    }
}
