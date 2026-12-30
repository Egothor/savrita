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

package org.egothor.savrita.annotation;

import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks generated startup and failure disposal on the owner thread.
 */
final class SavritaApplicationTest {
    @SavritaApplication(mode = SavritaApplication.Mode.CANVAS, content = "tree",
            focus = "name", start = "start")
    static final class Editor {
        final TextField name = new TextField("Name");
        Root root;
        int edits;
        boolean reject;

        Node tree() {
            return Node.leaf("name", name);
        }

        @Listen(source = "name", channel = "observeText")
        void edited(Observation.TextChange event) {
            edits++;
        }

        void start(Application app) {
            root = app.root();
            name.value("Ready");
            if (reject) {
                throw new IllegalStateException("Startup failed");
            }
        }
    }

    @Test
    void startupFollowsRegistrationAndFailureRetiresTheView() {
        Editor owner = new Editor();
        try (Application app = EditorApplication.create(owner)) {
            assertEquals("name", app.root().focused());
            assertEquals(1, owner.edits);
        }
        assertThrows(IllegalStateException.class, () -> owner.name.value("Later"));
        assertEquals(1, owner.edits);
        Editor rejected = new Editor();
        rejected.reject = true;
        assertThrows(IllegalStateException.class, () -> EditorApplication.create(rejected));
        assertEquals(1, rejected.edits);
        assertThrows(IllegalStateException.class, rejected.root::activeScope);
        assertThrows(IllegalStateException.class, () -> rejected.name.value("Later"));
        assertEquals(1, rejected.edits);
    }

    @SavritaApplication(name = "Sample", about = "Details", theme = "modernLight")
    static final class Desktop {
        boolean about;

        @SystemHandler("about")
        void about(Application app) {
            about = true;
        }

        @StatusText(id = "note", order = 0)
        String note() {
            return " | Ready";
        }
    }

    @Test
    void defaultDesktopInstallsSystemAndStatus() {
        Desktop owner = new Desktop();
        try (Application app = DesktopApplication.create(owner)) {
            assertEquals("workspace", app.root().focused());
            assertEquals("Modern Light", app.root().theme().name());
            app.root().openSystemMenu("system");
            app.root().handle(new Screen.Input(
                    Screen.Key.ENTER));
            assertTrue(owner.about);
        }
    }
}
