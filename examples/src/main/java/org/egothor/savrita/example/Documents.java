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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.DocumentEditor;
import org.egothor.savrita.ui.DocumentFiles;
import org.egothor.savrita.ui.DocumentSurface;
import org.egothor.savrita.ui.DocumentViewer;
import org.egothor.savrita.ui.HelpBrowser;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.RichText;
import org.egothor.savrita.ui.RichTextViewer;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.StatusBar;
import org.egothor.savrita.ui.SyntaxHighlighter;
import org.egothor.savrita.ui.TextClipboard;

/**
 * Composes document controls in one session, using a directory prepared
 * by the launcher before entering the session loop.
 */
final class Documents {
    final DocumentEditor editor = new DocumentEditor();
    final DocumentViewer log;
    final DocumentFiles files;
    private final Root root;
    private final Supplier<String> clipboardStatus;
    private Root.Window window;
    private String query = "ready";
    private boolean marking;
    private String filename = "Untitled";
    private DocumentSurface target = editor;
    private Observation.Subscription focus;
    private Observation.Subscription scopeChanges;
    private String caption;

    Documents(Root root, Resources resources, Path directory) {
        this(root, resources, directory, () -> "Clipboard in app only");
    }

    Documents(Root root, Resources resources, Path directory, Supplier<String> clipboardStatus) {
        this.root = root;
        this.clipboardStatus = clipboardStatus;
        log = new DocumentViewer(resources, directory, directory.resolve("service.log"));
        editor.highlight(Documents::setting);
        log.highlight(Documents::timestamp);
        files = new DocumentFiles(root, resources, editor, directory);
        editor.load("service = reports\nretries = 3\noutput = daily.csv\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        files.observe(change -> {
            if (change.after().phase() == DocumentFiles.Phase.CLOSED || resources.denied()) {
                filename = "Grant expired";
            } else if (change.before().binding() != change.after().binding()) {
                filename = files.path().map(path -> path.getFileName().toString()).orElse("Untitled");
            }
            title();
            root.invalidate();
        });
        editor.observeEdits(change -> title());
    }

    private static List<SyntaxHighlighter.Span> setting(String line) {
        int separator = line.indexOf(" = ");
        if (separator <= 0 || !line.substring(0, separator).matches("[a-z]+")) {
            return List.of();
        }
        return List.of(new SyntaxHighlighter.Span(0, separator, SyntaxHighlighter.Kind.KEYWORD));
    }

    private static List<SyntaxHighlighter.Span> timestamp(String line) {
        if (line.length() < 7 || !line.substring(0, 7).matches("[0-9]{2}:[0-9]{2}  ")) {
            return List.of();
        }
        return List.of(new SyntaxHighlighter.Span(0, 5, SyntaxHighlighter.Kind.NUMBER));
    }

    static Path fixture() throws IOException {
        Path directory = Files.createTempDirectory("savrita-documents-");
        Files.createDirectory(directory.resolve("archive"));
        Files.writeString(directory.resolve("settings.txt"), "service = reports\nretries = 3\n");
        Files.writeString(directory.resolve("service.log"), """
                09:00  Starting reports
                09:01  Reading schedule
                09:02  Daily report ready
                09:03  Archive ready
                """);
        return directory;
    }

    static void clean(Path directory) throws IOException {
        if (directory != null) {
            try (Stream<Path> paths = Files.walk(directory)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static Command command(String id, String label, Runnable action) {
        return new Command(id, label, () -> true, action);
    }

    private DocumentSurface active() {
        return target;
    }

    private void prompt(String title, Consumer<String> result) {
        Controls.Field field = Controls.input(title);
        Command ok = command("accept", "OK", () -> {
            String value = field.value();
            root.dismiss();
            result.accept(value);
        });
        root.open(Node.rows("documentPrompt",
                Node.leaf("query", field).size(1, 1, 0),
                Node.leaf("actions", Controls.bar(List.of(ok, command("cancel", "Cancel", root::dismiss))))
                        .size(1, 1, 0)).style("split", "dialog"),
                "query", new Rect(3, 3, 42, 6), true).title(title).defaultButton(ok);
    }

    private void find() {
        DocumentSurface target = active();
        prompt("Find", value -> {
            query = value;
            target.search(query, false);
        });
    }

    private void replace(boolean all) {
        prompt("Find", value -> prompt("Replace with", replacement -> {
            if (all) {
                editor.replaceAll(value, replacement);
            } else {
                editor.replaceNext(value, replacement);
            }
        }));
    }

    private void jump() {
        DocumentSurface target = active();
        prompt("Line", value -> {
            if (value.matches("[0-9]{1,18}")) {
                target.jump(Long.parseLong(value) - 1);
            }
        });
    }
    private void title() {
        if (!openWindow() || root.activeScope().modal()) {
            return;
        }
        String phase = switch (files.state().phase()) {
            case WRITING -> " - Saving";
            case CANCELLING -> " - Cancelling";
            case FAILED, CONFLICT -> " - Failed";
            case UNKNOWN -> " - Unknown";
            default -> "";
        };
        String next = "Documents" + (editor.dirty() ? " *" : "") + phase + " | service.log (read-only)";
        if (!next.equals(caption)) {
            window.title(next);
            caption = next;
        }
    }

    private static List<DocumentSurface.TabStop> stops(String value) {
        ArrayList<DocumentSurface.TabStop> result = new ArrayList<DocumentSurface.TabStop>();
        for (String token : value.strip().split(" +")) {
            if (token.isEmpty()) {
                continue;
            }
            if (!token.matches("[LCR][0-9]{1,4}")) {
                throw new IllegalArgumentException("Invalid stop");
            }
            DocumentSurface.Alignment alignment = switch (token.charAt(0)) {
                case 'L' -> DocumentSurface.Alignment.LEFT;
                case 'C' -> DocumentSurface.Alignment.CENTER;
                default -> DocumentSurface.Alignment.RIGHT;
            };
            result.add(new DocumentSurface.TabStop(Integer.parseInt(token.substring(1)), alignment));
        }
        return result;
    }

    private void presentation() {
        DocumentSurface surface = active();
        DocumentSurface.Presentation current = surface.presentation();
        Controls.NumberField margin = Controls.spinner("Margin", 1, 4096, current.margin());
        Controls.Field tabs = Controls.input("Tabs");
        Controls.Field more = Controls.input("More");
        StringJoiner values = new StringJoiner(" ");
        StringJoiner extra = new StringJoiner(" ");
        int position = 0;
        for (DocumentSurface.TabStop stop : current.stops()) {
            (position++ < 16 ? values : extra).add(stop.alignment().name().substring(0, 1) + stop.column());
        }
        tabs.value(values.toString());
        more.value(extra.toString());
        Controls.Check ruler = Controls.checkbox("Ruler", current.ruler());
        Controls.Check status = Controls.checkbox("Status line", current.status());
        Command ok = command("applyPresentation", "Apply", () -> {
            DocumentSurface.Presentation next;
            try {
                next = new DocumentSurface.Presentation(margin.value(), ruler.checked(),
                        stops(tabs.value() + " " + more.value()), status.checked(), current.fields());
            } catch (IllegalArgumentException invalid) {
                root.message(new Rect(4, 4, 48, 6), "Use increasing tab columns, e.g. L5 C12 R24.", true);
                return;
            }
            root.dismiss();
            surface.presentation(next);
        });
        root.open(Node.rows("presentation",
                Node.leaf("margin", margin).size(1, 1, 0),
                Node.columns("tabStops", Node.leaf("tabs", tabs), Node.leaf("moreStops", more)).size(1, 1, 0),
                Node.leaf("ruler", ruler).size(1, 1, 0),
                Node.leaf("status", status).size(1, 1, 0),
                Node.leaf("actions", Controls.bar(List.of(ok, command("cancel", "Cancel", root::dismiss))))
                        .size(1, 1, 0)).style("split", "dialog"),
                "margin", new Rect(3, 3, 45, 9), true).title("Presentation").defaultButton(ok);
    }

    private Command fileCommand(String id, String label, Runnable action) {
        return new Command(id, label, this::idle, action);
    }

    private void preview() {
        RichTextViewer viewer = new RichTextViewer(RichText.builder().build());
        if (!viewer.markdown(editor.text())) {
            root.message(new Rect(4, 4, 50, 6), "Markdown preview rejected. Check input and limits.", true);
            return;
        }
        viewer.onLink(link -> root.message(new Rect(4, 4, 48, 6), "Preview links stay inside the document.", false));
        root.open(Node.leaf("markdownPreview", viewer).style("surface", "main"), "markdownPreview",
                new Rect(10, 4, 68, 15), true).title("Markdown preview");
    }

    private static List<HelpBrowser.Topic> topics() {
        return List.of(
                new HelpBrowser.Topic("edit", "Editing reports", RichText.builder()
                        .heading(1, "Editing reports")
                        .paragraph("Use File to open or save. An asterisk marks unsaved changes.")
                        .paragraph("F8 previews Markdown. Escape returns to the plain text editor.")
                        .paragraph("Next: ")
                        .link("Reading the report log", "log").build(), Map.of("log", "log")),
                new HelpBrowser.Topic("log", "Reading the report log", RichText.builder()
                        .heading(1, "Reading the report log")
                        .paragraph("Follow shows new entries. Move up to pause, then resume from View.")
                        .paragraph("Find searches the report log. Copy uses the session clipboard.")
                        .paragraph("Next: ")
                        .link("Editing reports", "edit").build(), Map.of("edit", "edit")));
    }

    private void help() {
        HelpBrowser browser = new HelpBrowser(new RichTextViewer(RichText.builder().build()), topics());
        Runnable show = () -> {
            Root.Window help = root.open(Node.leaf("documentHelp", browser).style("surface", "main"),
                    "documentHelp", new Rect(12, 4, 70, 15), false).title("Document help");
            help.onDismiss(help::close);
        };
        browser.help(() -> switch (root.focused()) {
            case "documentEditor" -> "edit";
            case "documentLog" -> "log";
            default -> "index";
        }, show, () -> {
            browser.contents();
            show.run();
        }).invoke();
    }

    private Node status() {
        StatusBar actions = new StatusBar(new StatusBar.Layout(List.of(
                new StatusBar.Action(FunctionKey.F1, command("documentHelp", "Help", this::help)),
                new StatusBar.Action(FunctionKey.F8, command("preview", "Preview", this::preview))), List.of()));
        return Node.columns("documentFooter",
                Node.leaf("documentActions", actions).size(12, 21, 0),
                Node.leaf("documentStatus", Controls.text(() -> filename + "  " + files.state().phase()
                        + "  " + clipboardStatus.get(), true))).size(1, 1, 0);
    }

    private List<Controls.Group> groups() {
        TextClipboard clipboard = root.clipboard();
        return List.of(
                new Controls.Group("File", List.of(
                        fileCommand("newDocument", "New", files::newDocument),
                        fileCommand("openDocument", "Open", files::open),
                        fileCommand("saveDocument", "Save", files::save),
                        fileCommand("saveDocumentAs", "Save As", files::saveAs),
                        fileCommand("closeDocument", "Close", this::close))),
                new Controls.Group("Edit", List.of(clipboard.copy(), clipboard.cut(), clipboard.paste(),
                        clipboard.selectAll(), command("mark", "Mark range", () -> {
                            marking = !marking;
                            active().extend(marking);
                        }),
                        new Command("undo", "Undo", () -> editor.state().undo() > 0, editor::undo),
                        new Command("redo", "Redo", () -> editor.state().redo() > 0, editor::redo),
                        command("replace", "Replace next", () -> replace(false)),
                        command("replaceAll", "Replace all", () -> replace(true)),
                        command("preview", "Markdown preview", this::preview),
                        new Command("reflow", "Reflow Paragraph", () -> active() == editor, editor::reflowParagraph))),
                new Controls.Group("View", List.of(
                        command("find", "Find", this::find),
                        command("next", "Find next", () -> active().search(query, false)),
                        command("previous", "Find previous", () -> active().search(query, true)),
                        command("jump", "Go to line", this::jump),
                        command("wrap", "Wrap", () -> active().wrap(!active().navigation().wrap())),
                        command("numbers", "Line numbers", () -> active().numbers(!active().navigation().numbers())),
                        command("follow", "Follow / resume", () -> log.follow(true)),
                        command("pause", "Stop following", () -> log.follow(false)),
                        command("refresh", "Refresh log", log::refresh),
                        command("cancelRead", "Cancel read", log::cancel),
                        command("presentation", "Presentation", this::presentation))));
    }

    Node content() {
        Node menu = Node.leaf("documentMenu", Controls.menu("Documents", groups()).belowHeading()).size(1, 1, 0);
        Node panels = Node.columns("documents",
                Node.leaf("documentEditor", editor).style("surface", "main").size(18, 30, 1),
                Node.leaf("documentLog", log).style("surface", "info").size(18, 30, 1));
        return Node.rows("documentPanel", menu, panels, status()).style("split", "window");
    }

    void open() {
        window = root.open(content(), "documentEditor", new Rect(2, 2, 84, 18), false)
                .title("Documents").onDismiss(this::close);
        title();
        scopeChanges = root.observeScope(change -> title());
        Observation.ScopeId scope = root.activeScope();
        focus = root.observeFocus(change -> {
            if (change.current() != null && change.current().scope().equals(scope)) {
                if (change.current().id().equals("documentLog")) {
                    target = log;
                } else if (change.current().id().equals("documentEditor")) {
                    target = editor;
                }
            }
        });
        log.follow(true);
    }

    boolean openWindow() {
        return window != null && window.open();
    }

    private boolean idle() {
        return switch (files.state().phase()) {
            case READING, WRITING, CANCELLING, UNKNOWN, CLOSED -> false;
            default -> !files.busy() && !root.activeScope().modal();
        };
    }

    void close() {
        if (files.state().phase() == DocumentFiles.Phase.CLOSED) {
            retireWindow(this::closeWindow);
        } else if (idle()) {
            files.closeDocument(this::closeWindow);
        }
    }

    private void closeWindow() {
        scopeChanges.close();
        focus.close();
        window.close();
    }

    private void retireWindow(Runnable close) {
        if (!editor.dirty()) {
            close.run();
        } else {
            root.confirm(new Rect(3, 3, 48, 6), "Grant expired. Discard unsaved text?", close);
        }
    }

    void exit() {
        if (files.state().phase() == DocumentFiles.Phase.CLOSED) {
            retireWindow(root::requestExit);
        } else if (idle()) {
            files.closeDocument(root::requestExit);
        }
    }

    static void desktop(Application app, Resources resources, Path directory) {
        Documents documents = new Documents(app.root(), resources, directory);
        documents.open();
        app.onExit(request -> {
            if (documents.openWindow()) {
                documents.files.exit(request);
            } else {
                request.complete();
            }
        });
    }
}
