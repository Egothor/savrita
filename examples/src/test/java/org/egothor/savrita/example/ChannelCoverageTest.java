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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.Range;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Compiling this controller checks every typed channel against the public API.
 * The failure case only needs the first two sources to exercise rollback.
 */
class ChannelCoverageTest {
    enum Mode { BASIC, ADVANCED }

    @org.egothor.savrita.annotation.Form(title = "Profile")
    record Profile(String name, boolean active, @Range(min = 0, max = 9) int quantity, Mode mode) {}

    interface GenericSource<T> {
        Observation.Subscription observeAccess(Consumer<T> listener);
    }

    static final class Monitor {
        final StatusBar source;
        final List<String> events = new ArrayList<>();

        Monitor(StatusBar source) {
            this.source = source;
        }

        @Listen(source = "source", channel = "observeItem", order = 1)
        void item(StatusBar.Event event) {
            events.add(event.kind().name());
        }

        @Listen(source = "source", channel = "observeLine", order = 0)
        void line(StatusBar.LineChange event) {
            events.add(event.current().mode().name());
        }
    }

    private final List<Object> received = new ArrayList<>();

    static final class DocumentMonitor {
        final List<Object> events = new ArrayList<>();
        final DocumentEditor editor;
        final TextClipboard clipboard;
        final DocumentFiles files;
        final HelpBrowser help;

        DocumentMonitor(DocumentEditor editor, Root root, Resources resources, Path directory, HelpBrowser help) {
            this.editor = editor;
            clipboard = root.clipboard();
            files = new DocumentFiles(root, resources, editor, directory);
            this.help = help;
        }

        @Listen(source = "editor", channel = "observeEdits")
        void edit(DocumentEditor.Edit event) {
            events.add(event);
        }

        @Listen(source = "clipboard", channel = "observe", order = 1)
        void copy(TextClipboard.Change event) {
            events.add(event);
        }

        @Listen(source = "files", channel = "observeListing", order = 2)
        void listing(DocumentFiles.ListingChange event) {
            events.add(event);
        }

        @Listen(source = "help", channel = "observe", order = 3)
        void topic(HelpBrowser.Change event) {
            events.add(event);
        }
    }

    @Test
    void generatedAndDirectDocumentObserversReceiveTheSameTransitions(@TempDir Path temp) throws Exception {
        Files.writeString(temp.resolve("sample.txt"), "Sample");
        DocumentEditor document = new DocumentEditor();
        RichText content = RichText.builder().paragraph("Help").build();
        HelpBrowser browser = new HelpBrowser(new RichTextViewer(content),
                List.of(new HelpBrowser.Topic("intro", "Introduction", content, Map.of())));
        Node tree = Node.rows("desk", Node.leaf("editor", document), Node.leaf("help", browser));
        List<Object> direct = new ArrayList<>();
        try (Resources resources = new Resources("parity"); Application app = Application.canvas(tree, "editor")) {
            Root root = app.root();
            DocumentMonitor monitor = new DocumentMonitor(document, root, resources, temp, browser);
            document.observeEdits(direct::add);
            monitor.clipboard.observe(direct::add);
            monitor.files.observeListing(direct::add);
            browser.observe(direct::add);
            Resources.Metrics before = resources.metrics();
            try (Observation.Subscription binding = DocumentMonitorListeners.bind(monitor, root)) {
                assertNotNull(binding);
                assertEquals(before, resources.metrics());
                assertTrue(monitor.events.isEmpty());
                assertTrue(document.insert("sample"));
                monitor.clipboard.request(TextClipboard.Action.SELECT_ALL);
                monitor.clipboard.request(TextClipboard.Action.COPY);
                assertTrue(browser.open("intro"));
                monitor.files.choose(DocumentFiles.Mode.OPEN, ignored -> {});
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (monitor.files.state().listing() != FilePicker.Status.READY) {
                    resources.advance();
                    root.update(new Rect(0, 0, 80, 24), Palette.RGB);
                    assertTrue(System.nanoTime() < deadline, () -> "Expected completed listing: " + monitor.files.state());
                    Thread.yield();
                }
                assertEquals(direct, monitor.events);
                assertTrue(direct.stream().anyMatch(DocumentEditor.Edit.class::isInstance));
                assertTrue(direct.stream().anyMatch(TextClipboard.Change.class::isInstance));
                assertTrue(direct.stream().anyMatch(DocumentFiles.ListingChange.class::isInstance));
                assertTrue(direct.stream().anyMatch(HelpBrowser.Change.class::isInstance));
            }
            int count = monitor.events.size();
            monitor.files.cancel();
            browser.contents();
            assertEquals(count, monitor.events.size());
            assertTrue(direct.size() > count);
        }
    }

    StatusBar status;
    Controls.Check check;
    Controls.ActionBar actions;
    Controls.Menu menu;
    TextField name;
    TextField password;
    Controls.Choice choice;
    Controls.NumberField number;
    TriStateCheck triState;
    DatePicker date;
    Form form;
    InputForm inputForm;
    Draft<Profile> draft;
    Virtual collection;
    Virtual.Selection selection;
    Tree tree;
    TextTable table;
    ScrollBar bar;
    ScrollBar.ObservableModel range;
    Paragraph paragraph;
    ErrorDisplay error;
    TextChart chart;
    AnimatedView animation;
    DocumentViewer viewer;
    DocumentEditor editor;
    RichTextViewer rich;
    HelpBrowser help;
    DocumentFiles files;
    FilePicker picker;
    TextClipboard clipboard;
    HostClipboard host;
    GenericSource<Observation.Access> generic;

    @Test
    void generatedStatusBindingsFollowTheActualAttachmentAcrossReplacementAndReopen() {
        StatusBar.Layout initial = new StatusBar.Layout(List.of(new StatusBar.Text("hint", () -> "Ready")), List.of());
        StatusBar source = new StatusBar(initial);
        Monitor first = new Monitor(source);
        Monitor second = new Monitor(source);
        List<StatusBar.LineChange> manual = new ArrayList<>();
        Rect box = new Rect(0, 0, 32, 8);
        Node base = Node.leaf("input", Controls.input("Name"));
        try (Root root = new Root(base, "input", 1, 1, new Theme(""));
             Observation.Subscription direct = source.observeLine(manual::add)) {
            Node window = Node.rows("window", Node.leaf("field", Controls.input("Task")),
                    Node.leaf("line", source).size(1, 1, 0));
            Root.Window owner = root.open(window, "field", new Rect(1, 1, 24, 6), false);
            owner.own(MonitorListeners.bind(first, root));
            root.update(box, Palette.MONO);
            root.replace("line", Node.leaf("line", new StatusBar(initial)));
            root.replace("line", Node.leaf("line", source));
            Observation.Subscription binding = owner.own(MonitorListeners.bind(second, root));
            assertNotSame(direct, binding);
            source.layout(new StatusBar.Layout(List.of(), List.of()));
            root.update(box, Palette.MONO);
            binding.close();
            source.layout(initial);
            root.update(box, Palette.MONO);
            owner.close();
            assertEquals(List.of("NORMAL", "ADDED"), first.events);
            assertEquals(List.of("NORMAL", "REMOVED"), second.events);
            assertEquals(3, manual.size());
        }
    }

    @Test
    void rejectsInvalidChannelsAndUnsafeHandlers(@TempDir Path temp) throws Exception {
        Path source = Files.writeString(temp.resolve("Invalid.java"), """
                package demo;
                import org.egothor.savrita.annotation.*;
                import org.egothor.savrita.ui.*;
                import org.egothor.savrita.ui.Observation.*;

                @Region(id = "editor")
                @BindForm(model = Invalid.Saved.class)
                public class Invalid {
                    record Saved(String name) {}
                    @Part(order = 0) @BindField public TextField name;
                    @Part(order = 1) @Secret public TextField password;

                    @Listen(source = "password", channel = "observeText", order = 0)
                    void confidential(TextChange change) {}
                    @Listen(source = "name", channel = "observeUnknown", order = 1)
                    void unknown(TextChange change) {}
                    @Listen(source = "name", control = "missing", channel = "observeText", order = 2)
                    void missing(TextChange change) {}
                    @Listen(channel = "observeFocus", order = 3)
                    static void shared(FocusChange change) {}
                    @Listen(channel = "observeFocus", order = 4)
                    void checked(FocusChange change) throws java.io.IOException {}
                    @Listen(channel = "observeFocus", order = 5)
                    void ambiguous(FocusChange change) {}
                    void ambiguous(String change) {}
                    @Listen(channel = "observeScope", order = 6)
                    void scope(ScopeChange change) {}
                    @Listen(channel = "observeWindows", order = 6)
                    void windows(WindowChange change) {}
                }
                """);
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
                .map(diagnostic -> diagnostic.getMessage(Locale.ROOT)).toList();
        for (String expected : List.of("Confidential source", "observeUnknown", "Unknown generated draft control",
                "unique nonnegative listener order")) {
            assertTrue(errors.stream().anyMatch(error -> error.contains(expected)), errors.toString());
        }
        assertEquals(3, errors.stream().filter(error -> error.contains("unambiguous accessible void handler")).count());
    }

    @Test
    void failedInstallationRemovesTheEarlierStatusSubscriptions() {
        status = new StatusBar(new StatusBar.Layout(List.of(new StatusBar.Text("hint", () -> "Ready")), List.of()));
        check = Controls.checkbox("Enabled", false);
        Node content = Node.rows("screen", Node.leaf("input", Controls.input("Name")), Node.leaf("status", status));
        try (Root root = new Root(content, "input", 1, 1, new Theme(""))) {
            assertThrows(IllegalArgumentException.class, () -> ChannelCoverageTestListeners.bind(this, root));
            root.update(new Rect(0, 0, 32, 8), Palette.MONO);
            assertTrue(received.isEmpty());
        }
    }

    @Listen(source = "status", channel = "observeLine", order = 0)
    void onStatusBarLineChange(StatusBar.LineChange event) {
        received.add(event);
    }

    @Listen(source = "status", channel = "observeItem", order = 1)
    void onStatusBarEvent(StatusBar.Event event) {
        received.add(event);
    }

    @Listen(source = "check", channel = "observeBoolean", order = 2)
    @Listen(source = "draft", control = "active", channel = "observeBoolean", order = 40)
    void onObservationBooleanChange(Observation.BooleanChange event) {
        received.add(event);
    }

    @Listen(source = "check", channel = "observeAccess", order = 3)
    @Listen(source = "name", channel = "observeAccess", order = 19)
    @Listen(source = "password", channel = "observeAccess", order = 22)
    @Listen(source = "choice", channel = "observeAccess", order = 26)
    @Listen(source = "draft", control = "name", channel = "observeAccess", order = 38)
    @Listen(source = "generic", channel = "observeAccess", order = 73)
    void onObservationAccess(Observation.Access event) {
        received.add(event);
    }

    @Listen(channel = "observeFocus", order = 4)
    void onObservationFocusChange(Observation.FocusChange event) {
        received.add(event);
    }

    @Listen(channel = "observeScope", order = 5)
    void onObservationScopeChange(Observation.ScopeChange event) {
        received.add(event);
    }

    @Listen(channel = "observeNodes", order = 6)
    void onObservationNodeChange(Observation.NodeChange event) {
        received.add(event);
    }

    @Listen(channel = "observeWindows", order = 7)
    void onObservationWindowChange(Observation.WindowChange event) {
        received.add(event);
    }

    @Listen(channel = "observeDialogs", order = 8)
    void onObservationDialogOutcome(Observation.DialogOutcome event) {
        received.add(event);
    }

    @Listen(channel = "observeCommands", order = 9)
    @Listen(source = "actions", channel = "observeActivation", order = 14)
    void onObservationActivation(Observation.Activation event) {
        received.add(event);
    }

    @Listen(control = "stack", channel = "observeStack", order = 10)
    void onObservationStackChange(Observation.StackChange event) {
        received.add(event);
    }

    @Listen(control = "divider", channel = "observeDivider", order = 11)
    void onObservationDividerChange(Observation.DividerChange event) {
        received.add(event);
    }

    @Listen(control = "tabs", channel = "observeTabs", order = 12)
    void onObservationTabChange(Observation.TabChange event) {
        received.add(event);
    }

    @Listen(control = "scroll", channel = "observeScroll", order = 13)
    void onObservationScrollChange(Observation.ScrollChange event) {
        received.add(event);
    }

    @Listen(source = "menu", channel = "observeInteractions", order = 15)
    void onObservationMenuChange(Observation.MenuChange event) {
        received.add(event);
    }

    @Listen(source = "menu", channel = "observeItems", order = 16)
    void onObservationItemChange(Observation.ItemChange event) {
        received.add(event);
    }

    @Listen(source = "name", channel = "observeText", order = 17)
    @Listen(source = "choice", channel = "observeText", order = 24)
    @Listen(source = "draft", control = "name", channel = "observeText", order = 37)
    void onObservationTextChange(Observation.TextChange event) {
        received.add(event);
    }

    @Listen(source = "name", channel = "observeValidation", order = 18)
    @Listen(source = "password", channel = "observeValidation", order = 21)
    @Listen(source = "choice", channel = "observeValidation", order = 25)
    @Listen(source = "form", channel = "observeValidation", order = 33)
    @Listen(source = "draft", control = "name", channel = "observeValidation", order = 39)
    void onObservationValidation(Observation.Validation event) {
        received.add(event);
    }

    @Listen(source = "password", channel = "observeSecret", order = 20)
    void onObservationSecretChange(Observation.SecretChange event) {
        received.add(event);
    }

    @Listen(source = "choice", channel = "observeSelection", order = 23)
    @Listen(source = "draft", control = "mode", channel = "observeSelection", order = 43)
    void onObservationChoiceChange(Observation.ChoiceChange event) {
        received.add(event);
    }

    @Listen(source = "choice", channel = "observeViewport", order = 27)
    @Listen(source = "draft", control = "mode", channel = "observeViewport", order = 44)
    @Listen(source = "picker", channel = "observeViewport", order = 70)
    void onObservationListViewportChange(Observation.ListViewportChange event) {
        received.add(event);
    }

    @Listen(source = "number", channel = "observeInt", order = 28)
    @Listen(source = "draft", control = "quantity", channel = "observeInt", order = 41)
    void onObservationIntChange(Observation.IntChange event) {
        received.add(event);
    }

    @Listen(source = "number", channel = "observeGestures", order = 29)
    @Listen(source = "draft", control = "quantity", channel = "observeGestures", order = 42)
    void onObservationGesture(Observation.Gesture event) {
        received.add(event);
    }

    @Listen(source = "triState", channel = "observeState", order = 30)
    void onObservationTriStateChange(Observation.TriStateChange event) {
        received.add(event);
    }

    @Listen(source = "date", channel = "observeDate", order = 31)
    void onObservationDateChange(Observation.DateChange event) {
        received.add(event);
    }

    @Listen(source = "form", channel = "observeFocus", order = 32)
    void onFormFocusChange(Form.FocusChange event) {
        received.add(event);
    }

    @Listen(source = "form", channel = "observeForm", order = 34)
    @Listen(source = "inputForm", channel = "observeForm", order = 35)
    @Listen(source = "draft", channel = "observeForm", order = 36)
    void onObservationFormChange(Observation.FormChange event) {
        received.add(event);
    }

    @Listen(source = "collection", channel = "observe", order = 45)
    void onVirtualChange(Virtual.Change event) {
        received.add(event);
    }

    @Listen(source = "selection", channel = "observe", order = 46)
    void onVirtualSelectionChange(Virtual.Selection.Change event) {
        received.add(event);
    }

    @Listen(source = "tree", channel = "observe", order = 47)
    void onTreeChange(Tree.Change event) {
        received.add(event);
    }

    @Listen(source = "table", channel = "observe", order = 48)
    void onTextTableChange(TextTable.Change event) {
        received.add(event);
    }

    @Listen(source = "bar", channel = "observe", order = 49)
    void onScrollBarChange(ScrollBar.Change event) {
        received.add(event);
    }

    @Listen(source = "range", channel = "observeRange", order = 50)
    void onScrollBarRangeChange(ScrollBar.RangeChange event) {
        received.add(event);
    }

    @Listen(source = "paragraph", channel = "observeParagraph", order = 51)
    void onParagraphChange(Paragraph.Change event) {
        received.add(event);
    }

    @Listen(source = "error", channel = "observeDetails", order = 52)
    void onErrorDisplayDetailsChanged(ErrorDisplay.DetailsChanged event) {
        received.add(event);
    }

    @Listen(source = "chart", channel = "observeChart", order = 53)
    void onTextChartChange(TextChart.Change event) {
        received.add(event);
    }

    @Listen(source = "animation", channel = "observeActivity", order = 54)
    void onAnimatedViewActivityStateChanged(AnimatedView.ActivityStateChanged event) {
        received.add(event);
    }

    @Listen(source = "viewer", channel = "observe", order = 55)
    @Listen(source = "editor", channel = "observe", order = 58)
    @Listen(source = "rich", channel = "observe", order = 61)
    void onDocumentSurfaceChange(DocumentSurface.Change event) {
        received.add(event);
    }

    @Listen(source = "viewer", channel = "observePresentation", order = 56)
    @Listen(source = "editor", channel = "observePresentation", order = 59)
    @Listen(source = "rich", channel = "observePresentation", order = 62)
    void onDocumentSurfacePresentationChange(DocumentSurface.PresentationChange event) {
        received.add(event);
    }

    @Listen(source = "viewer", channel = "observeViewer", order = 57)
    void onDocumentViewerChange(DocumentViewer.Change event) {
        received.add(event);
    }

    @Listen(source = "editor", channel = "observeEdits", order = 60)
    void onDocumentEditorEdit(DocumentEditor.Edit event) {
        received.add(event);
    }

    @Listen(source = "rich", channel = "observeRich", order = 63)
    void onRichTextViewerChange(RichTextViewer.Change event) {
        received.add(event);
    }

    @Listen(source = "help", channel = "observe", order = 64)
    void onHelpBrowserChange(HelpBrowser.Change event) {
        received.add(event);
    }

    @Listen(source = "files", channel = "observe", order = 65)
    void onDocumentFilesChange(DocumentFiles.Change event) {
        received.add(event);
    }

    @Listen(source = "files", channel = "observePicker", order = 66)
    void onDocumentFilesPickerChange(DocumentFiles.PickerChange event) {
        received.add(event);
    }

    @Listen(source = "files", channel = "observeListing", order = 67)
    void onDocumentFilesListingChange(DocumentFiles.ListingChange event) {
        received.add(event);
    }

    @Listen(source = "picker", channel = "observe", order = 68)
    void onFilePickerChange(FilePicker.Change event) {
        received.add(event);
    }

    @Listen(source = "picker", channel = "observeListing", order = 69)
    void onFilePickerListingChange(FilePicker.ListingChange event) {
        received.add(event);
    }

    @Listen(source = "clipboard", channel = "observe", order = 71)
    void onTextClipboardChange(TextClipboard.Change event) {
        received.add(event);
    }

    @Listen(source = "host", channel = "observe", order = 72)
    void onHostClipboardChange(HostClipboard.Change event) {
        received.add(event);
    }
}
