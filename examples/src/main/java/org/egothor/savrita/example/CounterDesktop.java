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
import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.SavritaApplication;
import org.egothor.savrita.annotation.StatusText;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Observation;

/**
 * A desktop counter with a shared command and a separate activation observer.
 */
@SavritaApplication(name = "Counter", about = "Count accepted entries")
@MenuGroup(id = "count", label = "Count", order = 0)
public final class CounterDesktop {
    private int count;
    private int activations;
    private int checks;

    /**
     * Creates an independent counter with no previous entries.
     */
    public CounterDesktop() {}

    @Action(id = "add", label = "Add", key = FunctionKey.F8, enabledBy = "canAdd",
            place = {@Place(group = "count", order = 0), @Place(surface = Place.Surface.STATUS, order = 0)})
    void add() {
        count++;
    }

    boolean canAdd() {
        checks++;
        return count < 10;
    }

    int checks() {
        return checks;
    }

    @StatusText(id = "total", order = 0)
    String total() {
        return " | Total " + count;
    }

    @Listen(channel = "observeCommands")
    void activated(Observation.Activation event) {
        activations++;
    }

    int activations() {
        return activations;
    }

    /**
     * Runs the generated desktop until the session ends.
     *
     * @param screen terminal transferred to the session
     * @throws IOException if terminal access fails
     */
    public static void run(Screen screen) throws IOException {
        CounterDesktopApplication.run(new CounterDesktop(), screen);
    }
}
