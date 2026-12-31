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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Root;

/**
 * Explicit, process-local pipe adapter for repeatable documentation scenarios.
 * Each command runs against the external automation endpoint on its owner thread.
 */
final class Scenario {
    private Scenario() {}

    /**
     * Runs a line-oriented automation session on a virtual screen of 100 columns by 25 rows.
     *
     * Reads UTF-8 commands from standard input until EOF or {@code QUIT}. Invalid commands
     * produce {@code INVALID} and denied operations produce {@code DENIED} while the driver remains
     * live. The driver closes its view and resources on exit. Standard streams stay open.
     *
     * @param root view tree transferred to the automation driver
     * @param resources resource controller transferred to the driver
     * @param palette color model of the virtual screen
     * @param ascii whether to use the ASCII rendering profile
     * @param permission policy for screenshot access
     * @throws IOException if a command cannot be read
     */
    static void run(Root root, Resources resources, Palette palette, boolean ascii,
                    Automation.Capture permission) throws IOException {
        Screen.Profile profile = new Screen.Profile(100, 25, ascii, palette, true);
        try (Automation driver = new Automation(profile, resources, root, permission)) {
            @SuppressWarnings("PMD.CloseResource") // The process owns System.in.
            BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            Automation.External endpoint = driver.external();
            while (true) {
                String line = read(reader);
                if (line == null || line.equals("QUIT")) {
                    return;
                }
                try {
                    System.out.println(dispatch(endpoint, line));
                } catch (SecurityException denied) {
                    reject(driver, denied, "DENIED");
                } catch (IllegalArgumentException invalid) {
                    reject(driver, invalid, "INVALID");
                }
                System.out.flush();
            }
        }
    }

    private static void reject(Automation driver, RuntimeException failure, String response) {
        try {
            driver.external(); // A failed callback closes the driver.
            System.out.println(response);
            return;
        } catch (IllegalStateException closed) {
            failure.addSuppressed(closed);
        }
        throw failure;
    }

    private static String read(BufferedReader reader) throws IOException {
        StringBuilder text = new StringBuilder();
        int ch;
        while ((ch = reader.read()) >= 0 && ch != '\n') {
            if (text.length() <= 1056) {
                text.append((char) ch);
            }
        }
        if (ch < 0 && text.isEmpty()) {
            return null;
        }
        if (text.length() > 1056) {
            return "";
        }
        return text.toString();
    }

    /**
     * Executes one command against the external automation endpoint.
     *
     * @param endpoint live endpoint on its owner thread
     * @param line command without a line terminator
     * @return the screenshot for {@code SNAP}, {@code TIMEOUT} for an expired {@code WAIT}, or {@code OK} on success
     * @throws IllegalArgumentException for an unknown command or invalid arguments
     * @throws SecurityException if the capture policy denies a screenshot
     * @throws IllegalStateException if the driver is closed or used from another thread
     */
    static String dispatch(Automation.External endpoint, String line) {
        String[] parts = line.split(" ", 3);
        switch (parts[0]) {
            case "SNAP" -> {
                if (parts.length != 1) {
                    throw new IllegalArgumentException("Expected SNAP");
                }
                return endpoint.screenshot();
            }
            case "TICK" -> {
                if (parts.length != 1) {
                    throw new IllegalArgumentException("Expected TICK");
                }
                endpoint.tick();
            }
            case "WAIT" -> {
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Expected timeout");
                }
                return endpoint.settle(Integer.parseInt(parts[1])) ? "OK" : "TIMEOUT";
            }
            case "TEXT" -> {
                if (line.length() < 5) {
                    throw new IllegalArgumentException("Expected text");
                }
                endpoint.send(new Screen.Input(Screen.Key.TEXT, line.substring(5)));
            }
            case "RESIZE" -> {
                if (parts.length != 3) {
                    throw new IllegalArgumentException("Expected geometry");
                }
                endpoint.resize(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            }
            case "FUNCTION", "CONTROL", "MNEMONIC" -> {
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Expected one key identifier");
                }
                endpoint.send(new Screen.Input(Screen.Key.valueOf(parts[0]), parts[1]));
            }
            default -> {
                Screen.Key key = Screen.Key.valueOf(parts[0]);
                if (parts.length == 1) {
                    endpoint.send(new Screen.Input(key));
                } else if (parts.length == 3) {
                    endpoint.send(new Screen.Input(key, Integer.parseInt(parts[1]), Integer.parseInt(parts[2])));
                } else {
                    throw new IllegalArgumentException("Expected key or pointer coordinates");
                }
            }
        }
        return "OK";
    }
}
