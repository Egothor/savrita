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

package org.egothor.savrita.consumer;

import static org.egothor.savrita.ui.Automation.Status.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Button;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.junit.jupiter.api.Test;

class SemanticAutomationTest {
    private static final Screen.Profile PROFILE = new Screen.Profile(40, 10, false, Palette.MONO, true);
    private final AtomicInteger calls = new AtomicInteger();

    private Node button() {
        return Node.leaf("run", new Button(new Command("run", "Execute", () -> true, calls::incrementAndGet)));
    }

    private Root root() {
        return new Root(Node.rows("body", button(), Node.leaf("note", Controls.label("Note")),
                Node.leaf("key", Controls.password("Key"))), "run", 10, 4, new Theme(""));
    }

    @Test
    void scopesAndModalAuthority() {
        Root root = root();
        try (Automation ui = new Automation(PROFILE, root)) {
            Automation.Selector base = ui.selectCurrent("run");
            Root.Window window = root.open(button(), "run", new Rect(0, 0, 20, 5), false);
            ui.tick();
            Automation.Selector other = ui.select(window, "run");
            assertEquals(WRONG_SCOPE, ui.click(base));
            assertEquals(SENT, ui.activate(other));
            root.open(button(), "run", new Rect(0, 0, 20, 5), true);
            ui.tick();
            assertEquals(BLOCKED, ui.click(other));
            assertFalse(ui.inspect(base).exists());
            root.dismiss();
            window.close();
            ui.tick();
            assertEquals(RETIRED, ui.activate(other));
            assertThrows(IllegalArgumentException.class, () -> ui.select(window, "run"));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void exposedFaceAndCoverage() {
        Root root = root();
        try (Automation ui = new Automation(PROFILE, root)) {
            Automation.Selector run = ui.selectCurrent("run");
            Root.Window cover = root.open(button(), "run", new Rect(3, 0, 37, 10), false);
            root.cycleWindows();
            ui.tick();
            assertTrue(ui.inspect(run).partial());
            assertEquals(SENT, ui.click(run));
            cover.place(new Rect(0, 0, 40, 10));
            ui.tick();
            assertEquals(COVERED, ui.activate(run));
            assertEquals(COVERED, ui.click(run));
            cover.place(new Rect(0, 0, 20, 10));
            ui.tick();
            assertEquals(NO_HIT, ui.click(run));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void rejectsChangedAttachmentsAtDispatch() {
        Root root = root();
        Resources data = new Resources("test");
        try (Automation ui = new Automation(PROFILE, data, root, Automation.Capture.DISABLED)) {
            Automation.Selector old = ui.selectCurrent("run");
            assertTrue(data.post(() -> root.replace("run", button())));
            assertEquals(REPLACED, ui.activate(old));
            assertEquals(REPLACED, ui.click(old));
            Automation.Selector current = ui.selectCurrent("run");
            assertTrue(data.post(() -> root.remove("run")));
            assertEquals(RETIRED, ui.click(current));
            assertEquals(0, calls.get());
        }
    }

    @Test
    void cancelsChangedGestureAndRejectsMovedPress() {
        Root root = root();
        Resources data = new Resources("test");
        try (Automation ui = new Automation(PROFILE, data, root, Automation.Capture.DISABLED)) {
            Root.Window window = root.open(button(), "run", new Rect(0, 0, 20, 5), false);
            ui.tick();
            Automation.Selector run = ui.select(window, "run");
            assertTrue(data.post(() -> window.place(new Rect(10, 0, 20, 5))));
            assertEquals(STALE, ui.click(run));
            assertTrue(data.post(() -> data.post(() -> root.replace("run", button()))));
            assertEquals(REPLACED, ui.click(run));
            assertEquals(0, calls.get());
            assertEquals(SENT, ui.click(ui.selectCurrent("run")));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void safeFlagsAndBoundedFailures() {
        Root root = root();
        try (Automation ui = new Automation(PROFILE, root)) {
            Automation.Selector run = ui.selectCurrent("run");
            assertEquals(MISSING, ui.click(ui.selectCurrent("missing")));
            assertEquals(NONINTERACTIVE, ui.click(ui.selectCurrent("note")));
            assertThrows(IllegalArgumentException.class, () -> ui.selectCurrent("x".repeat(129)));
            assertEquals(MISSING, ui.inspect(ui.selectCurrent("x".repeat(128))).status());
            root.enabled("run", false);
            assertEquals(STALE, ui.activate(run));
            ui.tick();
            assertEquals(DISABLED, ui.click(run));
            root.enabled("run", true);
            ui.resize(5, 3);
            assertEquals(HIDDEN, ui.click(run));
            ui.resize(40, 10);
            root.visible("run", false);
            ui.tick();
            assertEquals(HIDDEN, ui.activate(run));
            assertEquals(0, calls.get());
        }
    }

    @Test
    void confidentialInputHasOnlySafeFlags() {
        try (Automation ui = new Automation(PROFILE, root())) {
            Automation.Selector key = ui.selectCurrent("key");
            assertEquals(NOT_FOCUSED, ui.activate(key));
            assertEquals(SENT, ui.next(ui.selectCurrent("run")));
            assertTrue(ui.inspect(key).focused());
            assertEquals(UNSUPPORTED, ui.activate(key));
            char[] units = "synthetic".toCharArray();
            try {
                ui.sendSecret(units);
                String capture = ui.screenshot();
                assertFalse(capture.contains("synthetic"));
                assertFalse(capture.contains(">s</text>"));
                assertFalse(ui.inspect(key).toString().contains("synthetic"));
                assertFalse(ui.selectCurrent("synthetic").toString().contains("synthetic"));
            } finally {
                java.util.Arrays.fill(units, '\0');
            }
        }
    }

    @Test
    void refusesForeignSelectorsAndWrongOwner() throws InterruptedException {
        try (Automation ui = new Automation(PROFILE, root());
             Automation other = new Automation(PROFILE, root())) {
            Automation.Selector run = ui.selectCurrent("run");
            assertThrows(IllegalArgumentException.class, () -> other.click(run));
            assertThrows(NullPointerException.class, () -> ui.inspect(null));
            assertThrows(IllegalArgumentException.class, () -> ui.selectCurrent(" "));
            AtomicInteger rejected = new AtomicInteger();
            Thread worker = Thread.startVirtualThread(() -> {
                try {
                    ui.inspect(run);
                } catch (IllegalStateException expected) {
                    rejected.incrementAndGet();
                }
            });
            worker.join(1000);
            assertEquals(1, rejected.get());
            assertEquals(0, calls.get());
        }
    }

    @Test
    void ordinaryPointerFocusAndKeyboardUseOneSharedCommand() {
        Root root = root();
        try (Automation ui = new Automation(PROFILE, root)) {
            Automation.Selector run = ui.selectCurrent("run");
            assertEquals(SENT, ui.next(run));
            assertEquals(NOT_FOCUSED, ui.activate(run));
            assertEquals(SENT, ui.click(run));
            assertTrue(ui.inspect(run).focused());
            assertEquals(1, calls.get());
            assertEquals(SENT, ui.activate(run));
            assertEquals(2, calls.get());
            root.open(button(), "run", new Rect(0, 0, 20, 5), true);
            ui.tick();
            assertEquals(BLOCKED, ui.click(run));
        }
    }

    @Test
    void rejectsReplacementBeforePointerPressAndRetirementBeforeNavigation() {
        Root root = root();
        Resources data = new Resources("test");
        try (Automation ui = new Automation(PROFILE, data, root, Automation.Capture.DISABLED)) {
            Automation.Selector run = ui.selectCurrent("run");
            assertTrue(data.post(() -> root.replace("run", button())));
            assertEquals(REPLACED, ui.click(run));
            Automation.Selector current = ui.selectCurrent("run");
            assertTrue(data.post(() -> root.remove("run")));
            assertEquals(RETIRED, ui.next(current));
            assertEquals(0, calls.get());
        }
    }

    @Test
    void inspectionDoesNotCallApplicationFocusPolicy() {
        AtomicInteger checks = new AtomicInteger();
        Controls.Check check = new Controls.Check("Check", false) {
            @Override public boolean focusable() {
                checks.incrementAndGet();
                return super.focusable();
            }
        };
        Root root = new Root(Node.rows("body", Node.leaf("check", check), button()),
                "check", 1, 1, new Theme(""));
        try (Automation ui = new Automation(PROFILE, root)) {
            int before = checks.get();
            Automation.Selector selected = ui.selectCurrent("check");
            assertTrue(ui.inspect(selected).focused());
            assertEquals(before, checks.get());
            assertEquals(SENT, ui.next(selected));
            assertTrue(ui.inspect(ui.selectCurrent("run")).focused());
        }
    }

    @Test
    void pendingPostsExceedZeroDeadline() {
        Resources data = new Resources("test");
        try (Automation ui = new Automation(PROFILE, data, root(), Automation.Capture.INTERNAL)) {
            assertTrue(data.post(() -> data.post(calls::incrementAndGet)));
            assertFalse(ui.settle(0));
            assertTrue(ui.settle(0));
            assertEquals(1, calls.get());
        }
    }
}
