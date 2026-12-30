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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks compiler diagnostics against declarations in an external package.
 */
final class SavritaApplicationTest {
    @Test
    void rejectsUnsupportedShellAndHandlers(@TempDir Path temp) throws Exception {
        String source = """
                package demo;
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.ui.Application;

                @SavritaApplication(mode = SavritaApplication.Mode.DIALOGS, content = "missing",
                        name = "Test", about = "Details", focus = "name", system = true,
                        theme = "unknown", start = "bad")
                class Wrong {
                    @SystemHandler("exit") void exit(Application app) {}
                    @StatusText(id = "test", order = 0) int text() { return 1; }
                }

                @SavritaApplication(mode = SavritaApplication.Mode.CANVAS, focus = "missing")
                @Region(id = "panel")
                public class BadFocus {
                    @Part(order = 0) public org.egothor.savrita.ui.TextField name;
                }

                @SavritaApplication
                class Handlers {
                    @SystemHandler("about") void about(Application app) {}
                    @SystemHandler("about") void duplicate(Application app) {}
                    @SystemHandler("unknown") void missing(Application app) {}
                }

                class Listeners {
                    @Listen(source = "missing", channel = "observeText", control = "id", order = 1)
                    void missing(String event) {}
                    @Listen(channel = "observeFocus", order = 2)
                    private void hidden(String event) {}
                    @Listen(channel = "observeCommands", order = 3)
                    void wrong(String event) {}
                }
                """;
        Path file = Files.writeString(temp.resolve("BadFocus.java"), source);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        String processor = System.getProperty("savrita.processor.path");
        List<String> options = List.of("-classpath", processor, "-processorpath", processor,
                "-processor", "org.egothor.savrita.processor.FormProcessor", "-d", temp.toString());
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            assertFalse(compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjects(file)).call());
        }
        List<String> errors = diagnostics.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                .map(diagnostic -> diagnostic.getMessage(Locale.ROOT)).toList();
        for (String expected : List.of("shell", "source", "handler", "event", "Unknown application focus",
                "duplicate system handler", "status text")) {
            assertTrue(errors.stream().anyMatch(error -> error.contains(expected)), errors.toString());
        }
    }
}
