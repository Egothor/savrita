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
import java.util.Set;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FormProcessorTest {
    @Test
    void rejectsNonpositiveStepsAndSliderStepOverrides(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("Invalid.java");
        Files.writeString(source, """
                import org.egothor.savrita.annotation.*;
                @Form(title = "Invalid")
                public record Invalid(@Range(min = 0, max = 10, step = 0) int zero,
                                      @Range(min = 0, max = 10, step = -1) int negative,
                                      @Range(min = 0, max = 10, kind = RangeKind.SLIDER, step = 2) int slider) {}
                """);
        List<String> errors = diagnostics(temp, source);
        assertEquals(3, errors.stream().filter(error -> error.contains("positive spinner step")).count());
        assertFalse(Files.exists(temp.resolve("InvalidForm.java")));
    }

    @Test
    void settingsRoundTripIncludesAllValuesButExcludesTheTemporaryToken() {
        Settings.Saved values = new Settings.Saved("Example", "even", "Custom", 1, Set.of(0, 2),
                2, 8, 92, false, true, 3, "Notes");
        Settings settings = new Settings(values, 3, model -> {}, () -> {}, null);
        settings.pages.access.token.setSecret("AB-1234".toCharArray());
        assertEquals(values, SettingsBindings.read(settings));
        settings.workspace.value("  New name  ");
        assertEquals("New name", SettingsBindings.read(settings).workspace());
        assertEquals("Example", values.workspace());
        settings.pages.access.token.clearSecret();
    }

    @Test
    void rejectsSecretsOutsideTemporaryTextFieldBindings(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("Invalid.java");
        Files.writeString(source, """
                import org.egothor.savrita.annotation.*;
                @Form(title = "Invalid")
                public record Invalid(@Secret String value) {}
                """);
        List<String> errors = diagnostics(temp, source);
        assertTrue(errors.stream().anyMatch(error -> error.contains("Secret")), errors.toString());
        assertFalse(Files.exists(temp.resolve("InvalidForm.java")));
    }

    @Test
    void compilerRejectsInvalidBindingsAtTheirDeclarations(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("Invalid.java");
        Files.writeString(source, """
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.ui.TextField;
                @BindForm(model = Invalid.Model.class)
                @Region(id = "root")
                public class Invalid {
                    record Model(String title, int count, boolean enabled) {}
                    @Part(order = 0) @BindField public TextField title;
                    @Part(order = 1) @BindField("title") public TextField duplicate;
                    @Part(order = 2) @BindField public TextField count;
                    @Part(order = 3) @BindField public TextField unknown;
                    @Part(order = 4) @Validate(required = 129) public TextField invalid;
                    @Part(order = 4, id = "root") public TextField collision;
                    @Part(order = 5) public String unsupported;
                }
                """);
        List<String> errors = diagnostics(temp, source);
        assertTrue(errors.contains("8 Duplicate binding: title"), errors.toString());
        assertTrue(errors.contains("9 Incompatible binding for count: int"), errors.toString());
        assertTrue(errors.contains("10 Unknown model component: unknown"), errors.toString());
        assertTrue(errors.contains("11 Invalid text validation rule"), errors.toString());
        assertTrue(errors.contains("5 Missing binding: enabled"), errors.toString());
        assertTrue(errors.contains("12 Duplicate leaf ID: root"), errors.toString());
        assertTrue(errors.contains("12 Expected a unique nonnegative part order: 4"), errors.toString());
        assertTrue(errors.contains("13 Expected View, Node or @Region part"), errors.toString());
        assertEquals(8, errors.size(), errors.toString());
        assertFalse(Files.exists(temp.resolve("InvalidBindings.java")));
    }

    @Test
    void compilerRejectsConflictingCommandsAndInvalidModels(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("Invalid.java");
        Files.writeString(source, """
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.terminal.FunctionKey;
                public class Invalid {
                    @Action(id = "save", label = "Save", key = FunctionKey.F8) void save() {}
                    @Action(id = "other", label = "Other", key = FunctionKey.F8) void other() {}
                    @Every(milliseconds = 0, targets = "clock") void tick() {}
                    @Form(title = "Broken") record Model(
                        @Input(max = 129) String name,
                        @Range(min = 5, max = 2) int count,
                        @EnabledBy("name") boolean active) {
                        @Validate int check() { return 0; }
                    }
                }
                """);
        List<String> errors = diagnostics(temp, source);
        assertTrue(errors.stream().anyMatch(e -> e.contains("duplicate ID, gesture")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("Invalid periodic callback")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("Invalid input limit")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("Incompatible form type")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("different boolean component")), errors.toString());
        assertTrue(errors.stream().anyMatch(e -> e.contains("List<FieldError>")), errors.toString());
        assertFalse(Files.exists(temp.resolve("ModelForm.java")));
    }

    /**
     * Diagnostic coverage for statically declared windows and draft dependencies.
     * The compiler tests use invalid declarations to exercise source-level diagnostics.
     */
    @Test
    void rejectsUnknownTargetsDuplicateDefaultsAndInvalidPredicates(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("Invalid.java");
        Files.writeString(source, """
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.ui.TextField;
                @Window(title = "Test", width = 30, height = 8, focus = "missing")
                @Region(id = "panel")
                public class Invalid {
                    @Window(title = "Fixed", width = 20, height = 8, maxWidth = 19)
                    @Region(id = "fixed")
                    public static class Fixed {
                        @Part(order = 0) public TextField name = new TextField("Name");
                    }
                    @Part(order = 0) public TextField name = new TextField("Name");
                    @Action(id = "yes", label = "Yes", place = @Place(surface = Place.Surface.BUTTON, order = 0, primary = true)) void yes() {}
                    @Action(id = "no", label = "No", place = @Place(surface = Place.Surface.BUTTON, order = 1, primary = true)) void no() {}
                    @Every(milliseconds = 100, targets = "typo") void tick() {}
                    @Form(title = "Bad") record Model(
                        @EnabledBy("b") boolean a, @VisibleBy("a") boolean b,
                        @EnabledBy(value = "check", inputs = {"a", "b"}) String name,
                        @Choice(source = "items") String item,
                        @Choice(source = "dynamic", inputs = {"missing"}) String bad,
                        @Choice(source = "dynamic", inputs = {"a"}) String mismatch,
                        @Choice(source = "dynamic", inputs = {"cycle"}) String loop,
                        @Choice(source = "dynamic", inputs = {"loop"}) String cycle) {
                        static java.util.List<String> dynamic(String value) { return java.util.List.of(value); }
                        static boolean check(int a, int b) { return false; }
                        static java.util.List<Integer> items() { return java.util.List.of(); }
                    }
                }
                """);
        List<String> errors = diagnostics(temp, source);
        for (String expected : List.of("valid window geometry", "Unknown window focus", "Duplicate default button",
                "Unknown update target", "Cyclic form dependency", "static boolean predicate",
                "static List<String> options method", "Invalid choice input", "matching the choice inputs",
                "Cyclic form dependency")) {
            assertTrue(errors.stream().anyMatch(error -> error.contains(expected)), errors.toString());
        }
    }

    @Test
    void rejectsInvalidRegionShapesBeforeGeneratingCompanions(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("Invalid.java");
        Files.writeString(source, """
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.ui.Compose;
                import org.egothor.savrita.ui.View;
                public class Invalid {
                    @Part(order = 0) public View orphan;
                    @Region(id = "cycle") public static class Cycle {
                        @Part(order = 0) public Cycle next;
                    }
                    @Region(id = "members") public static class Members {
                        @Part(order = 0) private View hidden;
                        @Part(order = 1) public static View shared;
                        @Part(order = 1) public String invalid;
                        @Part(order = 2, id = "members") public View duplicate;
                        @Part(order = 3, style = "bad!style") public View badStyle;
                        @Part(order = 4) public View accessor(int index) { return null; }
                    }
                    @Region(id = "layout", layout = Compose.Layout.TABS, horizontal = true)
                    public static class InvalidLayout {
                        @Part(order = 0) public View page;
                    }
                    @Region(id = "grid", layout = Compose.Layout.GRID, areas = {"first typo"})
                    public static class InvalidGrid {
                        @Part(order = 0) public View first;
                    }
                    @Region(id = "child") public static class Child {
                        @Part(order = 0) public View name;
                    }
                    @Region(id = "parent") public static class Parent {
                        @Part(order = 0) public Child child;
                        @Part(order = 1) public View name;
                    }
                    @Region(id = "hidden") public static class Hidden extends Child {
                        @Part(order = 0) public View name;
                    }
                    @Region(id = "mixed") public abstract static class Mixed implements View {
                        @Part(order = 0) public View field;
                    }
                }
                """);
        List<String> errors = diagnostics(temp, source);
        for (String expected : List.of("Expected @Region for a declared part", "Recursive region",
                "accessible instance part", "unique nonnegative part order",
                "Expected View, Node or @Region part", "Duplicate leaf ID: members", "Invalid part or region style",
                "no-argument part accessor", "Invalid region layout options", "Invalid named grid",
                "Duplicate leaf ID: name", "Inherited and hidden parts", "separate from View")) {
            assertTrue(errors.stream().anyMatch(error -> error.contains(expected)), errors.toString());
        }
        for (String name : List.of("Cycle", "Members", "InvalidLayout", "InvalidGrid", "Parent", "Hidden", "Mixed")) {
            assertFalse(Files.exists(temp.resolve(name + "Region.java")));
        }
    }

    @Test
    void rejectsInvalidPlacementTreeAndApplicationCollisions(@TempDir Path temp) throws Exception {
        Path source = Files.writeString(temp.resolve("Invalid.java"), """
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.terminal.FunctionKey;
                @SavritaApplication(mode = SavritaApplication.Mode.EVENTS, content = "content")
                class Unplaced {
                    org.egothor.savrita.ui.Node content() { return null; }
                }
                @SavritaApplication
                class Reserved {
                    @Action(id = "exit", label = "Close") void close() {}
                    @Action(id = "other", label = "Other", key = FunctionKey.F2) void other() {}
                    @Action(id = "bad", label = "Bad") private void hidden() {}
                }
                @MenuGroup(id = "first", label = "First", parent = "second", order = 0)
                @MenuGroup(id = "second", label = "Second", parent = "first", order = 0)
                class Cycle {
                    @Action(id = "first", label = "One", place = @Place(group = "first", order = 0)) void one() {}
                    @Action(id = "second", label = "Two", place = @Place(group = "second", order = 0)) void two() {}
                }
                @MenuGroup(id = "root", label = "Root", order = 0)
                class Positions {
                    @Action(id = "a", label = "A", place = @Place(group = "root", order = 0)) void a() {}
                    @Action(id = "b", label = "B", place = @Place(group = "root", order = 0)) void b() {}
                }
                @MenuGroup(id = "one", label = "~Browse", order = 0)
                @MenuGroup(id = "two", label = "~Books", order = 1)
                class RepeatedHeading {
                    @Action(id = "a", label = "A", place = @Place(group = "one", order = 0)) void a() {}
                    @Action(id = "b", label = "B", place = @Place(group = "two", order = 0)) void b() {}
                }
                @MenuGroup(id = "root", label = "S~ystem", order = 0)
                class SystemHeading {
                    @Action(id = "a", label = "A", place = @Place(group = "root", order = 0)) void a() {}
                }
                class Missing {
                    @Action(id = "a", label = "A", place = @Place(group = "unknown", order = 0)) void a() {}
                }
                class Status {
                    @Action(id = "a", label = "A", place = @Place(surface = Place.Surface.STATUS, order = 0))
                    void a() {}
                }
                """);
        List<String> errors = diagnostics(temp, source);
        for (String expected : List.of("signature: exit", "signature: other", "signature: bad", "Cyclic submenu",
                "Duplicate heading mnemonic: b", "Invalid or reserved heading mnemonic: 121",
                "Duplicate placement or order", "Unknown menu group", "status shortcut", "requires at least one menu group")) {
            assertTrue(errors.stream().anyMatch(error -> error.contains(expected)), errors.toString());
        }
    }

    private static List<String> diagnostics(Path temp, Path source) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        String processor = System.getProperty("savrita.processor.path");
        List<String> options = List.of("-classpath", processor, "-processorpath", processor,
                "-processor", "org.egothor.savrita.processor.FormProcessor", "-d", temp.toString());
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, null)) {
            assertFalse(compiler.getTask(null, files, diagnostics, options, null,
                    files.getJavaFileObjects(source)).call());
        }
        List<String> errors = diagnostics.getDiagnostics().stream()
                .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                .map(diagnostic -> diagnostic.getLineNumber() + " " + diagnostic.getMessage(Locale.ROOT)).toList();
        return errors;
    }
}
