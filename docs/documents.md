# Documents

Launch [Example and Workbench](examples.md#explore-the-demonstration), then open **Display → Documents**. The left pane edits a configuration file. The right pane follows a log. The example creates an isolated directory before the session and removes it on exit. Use **Documents → File** to open or save a file there. The Edit and View groups apply to the last document pane in focus.

- [Plain text and logs](document-viewer.md) covers paging, search and tail refresh.
- [Open, Save and document lifetime](document-files.md) covers authorization, modal choices and unresolved writes.
- [Session and system clipboards](document-clipboard.md#why-the-clipboards-are-separate) explains logical selection, terminal paste, optional export and the confidential boundary.
- [Document listeners](listeners-documents.md) covers event signatures and navigation.


For a formatted report, press **F8** in Documents or choose **Edit → Markdown preview**. **F1** opens help for the current pane. See [rich text](rich-text.md), [Markdown](markdown.md), [context help](help-browser.md) and the [report example](rich-example.md).

## Directory browsing and storage

The core data package provides temporary compressed storage, indexed records and external sorting. The shared chooser uses this capture for [progressive directory browsing](widgets/file.md#progressive-listings). The original 256-entry ceiling now triggers spill under the default policy. The [object store](spill-store.md) and [record guide](data/spill-records.md) define the storage budgets and ownership. The editor and viewer share the presentation settings below. Paragraph reflow is an explicit plain-text edit. Document limits, clipboard isolation and publication safeguards retain their existing contracts.

## Editing

Use a separate `DocumentEditor` for ordinary, non-confidential text. A new editor starts with an empty LF document. Enter inserts a newline. Backspace and Delete remove a selected range or a whole adjacent grapheme. Drag to select. For keyboard selection, enable **Mark range**, navigate, then end marking. The window title and editor status show an asterisk when dirty. The title also distinguishes Saving, Cancelling, Failed and Unknown. A successful save clears the marker only if the editor still equals the saved snapshot. The active grapheme or the blank at the end of a line is inverted.

`select(int,int,int,int)` sets anchor and caret using zero-based lines and UTF-16 offsets. `jump(long)` uses zero-based lines. The display column counts terminal cells from one, independently of the UTF-16 position. `wrap(boolean)` and `numbers(boolean)` affect presentation only. The gutter disappears when it would leave fewer than two content cells. A cluster too wide to fit uses a question mark. The logical source remains available to copy.

`insert(String)` replaces the selection. `search(String,boolean)` searches literally, with true for backwards. `replaceNext(String,String)` starts at the lower selection endpoint. `replaceAll(String,String)` replaces nonoverlapping matches in one undo transaction. The editor accepts queries of 1–256 units, including LF. Search stops at the boundary, with no automatic wraparound. A failed operation preserves the selection and text.

### Editor configuration and events

| API | Initial value and changes |
| --- | --- |
| `DocumentEditor()`, `DocumentEditor(Limits)` | Empty text and clean baseline. The optional positive ceilings are fixed at construction. |
| `wrap`, `numbers`, `extend` | Initially false, true and false. Change on the owner thread. |
| `presentation()`, `presentation(Presentation)` | Margin 80, ruler off, no stops, status on. See [presentation](#presentation). |
| `state()`, `dirty()`, `revision()` | Read current metadata without editing. See [admission](#admission) for history and storage. |

```java
import org.egothor.savrita.ui.*;

DocumentEditor editor = new DocumentEditor();
try (Observation.Subscription changes = editor.observeEdits(event ->
        System.out.println(event.operation() + " " + event.after().dirty()))) {
    editor.insert("Notes");
    editor.undo();
}
Node text = Node.leaf("editor", editor);
```

The example reports a dirty insert and a clean undo. The root owns the attached editor. Use the direct constructor for the editable buffer, including in generated windows. Edit carries source, target, cause, operation, acceptance, start, removed and inserted counts and before and after state. Navigation and presentation changes can precede the edit. Rejected edits preserve text. Unchanged replacements and unavailable replay are silent. Delivery is owner-thread, without replay, with queued nested changes and isolated observer failures. Close registrations or let detachment retire them. See <a href="../javadoc/core/org/egothor/savrita/ui/DocumentEditor.html#observeEdits(java.util.function.Consumer)">DocumentEditor.observeEdits</a> and [document listeners](listeners-documents.md#edits-and-baseline).

```mermaid
stateDiagram-v2
    Clean --> Dirty : insert
    Dirty --> Clean : undo to baseline
    Clean --> Dirty : redo
    Dirty --> Dirty : rejected edit
    Dirty --> Clean : adopt saved image
```

### Selection and presentation listeners

The editor inherits both channels. Register on the UI owner. Each returns an `Observation.Subscription`. The two records carry the surface, attachment target (null before attachment), cause and before/after snapshots.

| Registration | Payload and delivery |
| --- | --- |
| `DocumentSurface.observe(Consumer<DocumentSurface.Change>)` | `DocumentSurface.Change(DocumentSurface source, Observation.Target target, Observation.Cause cause, String kind, String result, long generation, long progress, State before, State after)` reports changed navigation and operation dispositions. `State` contains anchor, caret, first, last, segment, left, width, height, wrap and numbers. Positions use zero-based lines and UTF-16 offsets. Extending a selection can report a mode change with unchanged endpoints. |
| `DocumentSurface.observePresentation(Consumer<DocumentSurface.PresentationChange>)` | `DocumentSurface.PresentationChange(DocumentSurface source, Observation.Target target, Observation.Cause cause, Display before, Display after)` reports a changed `Display(settings, line, cell, gutter, ruler, status, left, ascii)`. The line and display cell are one-based when present. Settings, caret movement, resizing and profile changes can affect this snapshot. |

The generation tracks the editor revision. A search or reflow disposition can be reported even when the selection stays put. Edit history and dirty state belong to observeEdits. A changed display is queued before the corresponding navigation change. Repeated equal settings, unchanged navigation and paint alone are silent. There is no replay. Closing a subscription stops future notifications. Detach or close retires it. Nested events queue behind the current delivery and one failing observer leaves the others active. See [navigation](listeners-documents.md#navigation) and [presentation](listeners-documents.md#presentation-and-reflow).

Continue with the editor above. Insert a line first because the previous example undoes its edit.

```java
editor.insert("Notes");
try (Observation.Subscription navigation = editor.observe(change ->
        System.out.println(change.kind() + " " + change.after().caret().column()));
     Observation.Subscription presentation = editor.observePresentation(change ->
        System.out.println("margin " + change.after().settings().margin()))) {
    editor.select(0, 0, 0, 2);
    editor.margin(72);
}
```

The caret move first reports `margin 80` because the display cell changes while the margin stays at its default. The navigation event prints `navigation 2`. Changing the margin prints `margin 72` before the subscriptions close. Use application-owned state in a live terminal instead of printing into the display.

## Highlighting

Use `editor.highlight(SyntaxHighlighter.javaLines())` on the owner thread. The default is plain and `editor.highlight(null)` restores it. A new strategy requests repaint only. It leaves the selection, edit history, revision, dirty flag and file state intact. It emits no edit, navigation or presentation event. The [compiled example and callback contract](widgets/syntax.md#editor-and-viewer-source-lines) cover UTF-16 spans, invalid results and the custom strategy.

![The selected search match crosses the soft wrap in the editor](assets/presentation/gb5-selection-RGB.svg)

The search hit uses selection ink over the comment. The focused caret inverts the cell after the match. The viewer on the right shows the same source without the selection.

## Presentation

The editor and viewer share presentation settings. Choose **View → Presentation** from the Documents menu. Set a margin, enter tab stops such as `L5 C12 R24` across the Tabs and More fields, and toggle the ruler and status line. Apply commits the entire configuration. Cancel leaves it intact. Use Tab to move between controls and Space to toggle a checkbox. Invalid stops leave the dialog open.

```java
editor.presentation(new DocumentSurface.Presentation(72, true, List.of(
        new DocumentSurface.TabStop(5, DocumentSurface.Alignment.LEFT),
        new DocumentSurface.TabStop(12, DocumentSurface.Alignment.CENTER),
        new DocumentSurface.TabStop(24, DocumentSurface.Alignment.RIGHT)), true));
editor.statusFields(List.of(DocumentSurface.StatusField.POSITION,
        DocumentSurface.StatusField.MODE, DocumentSurface.StatusField.ENCODING));
```

The margin defaults to 80 cells. `margin(int)`, `ruler(boolean)`, `tabStops(List<TabStop>)` and `statusLine(boolean)` change individual settings. The margin and stop columns range from 1 to 4096. Up to 32 stops must be strictly increasing. `statusFields(List<StatusField>)` accepts a nonempty ordered subset without duplicates. The default status includes logical line and cell column, editing or navigation modes, and UTF-8 with the line ending policy. The editor indicates a retained BOM. To compose a separate status view, hide the built-in row and use `Controls.text(editor::statusText, true)`. The supplier keeps the selected fields even when the row is hidden.

The line number gutter right-aligns the numbers and leaves one separating cell. Continuation rows start at the same text origin with a blank gutter. The ruler uses that origin and follows horizontal scrolling. It marks stops with L, C and R, and the margin with a vertical bar that takes precedence on overlap. The ruler needs one additional row beyond the text and optional status. A narrow allocation can hide the gutter or ruler without changing the saved configuration.

A tab uses the first stop strictly beyond the current cell. LEFT places the next field's first cell there. CENTER places its middle cell there, choosing the later middle cell for even widths. RIGHT places its last cell there. Field width extends to the next tab or line end. Overlapping fields receive at least one separating space. After the last stop, and by default, tabs advance to the next four-cell boundary. Measurement uses the current glyph profile and logical line origin, even across a soft wrap. An oversized tab advances by its logical width and shows a blank when it cannot fit. A wide cluster that cannot fit uses a question mark. Settings never change text, dirty state or history.

## Reflow Paragraph

Choose **Edit → Reflow Paragraph** on an editor or call `editor.reflowParagraph()`. The margin controls this explicit edit independently of viewport width and soft wrapping. Use it on plain prose. The command operates on the paragraph at the caret, bounded by blank lines or document ends. Each line must have the same leading ASCII spaces. That indentation is repeated on each output line. The command joins words with single spaces, removes trailing whitespace and wraps at word boundaries. A long word occupies its own line without truncation. Tabs, mismatched indentation and common structural prefixes such as headings, lists and fences are rejected. The command does not parse source code or Markdown. No automatic reformatting occurs.

A successful reflow is one undoable replacement. A blank line or unchanged result leaves history untouched. An unsupported paragraph or capacity rejection preserves the selection and text. The operation returns true only for a committed edit. See [presentation and reflow listeners](listeners-documents.md#presentation-and-reflow).

## Admission

| Resource | Default and ceiling |
| --- | ---: |
| UTF-8 bytes including BOM and CRLF | 4,194,304 |
| Logical UTF-16 units including LF | 1,048,576 |
| Logical lines including the trailing empty line | 100,000 |
| Units per line | 16,384 |
| Combined undo and redo transactions | 128 |
| Retained inserted and removed units | 524,288 |

Pass a smaller `DocumentEditor.Limits` to the constructor. An oversized transaction is rejected whole. New edits clear redo and evict the oldest undo entries until both budgets fit. `undo()` and `redo()` retain their meaning after save. `load(byte[])` and `reset()` adopt a new baseline and clear history. Call them only after a destructive-action decision. A leading U+FEFF in a document without a BOM is rejected because its bytes would be indistinguishable from an encoding marker. Import rejects malformed UTF-8, mixed separators, lone CR and controls other than tab and newline.

`text()` copies logical LF text. `snapshot()` returns a new byte array preserving the original BOM, LF or CRLF convention, trailing spaces and final newline. The editor measures changed ranges and replaces affected lines. The saved baseline shares immutable line strings. Equality compares actual content and write representation. An edit followed by its inverse can clear dirty state. Saving an earlier snapshot leaves subsequent changes dirty.

## Standalone editor

Save this program as `EditNotes.java`. It takes one trusted local directory. Alt+O opens a file, Alt+S saves, Alt+N starts a new document and Alt+Y copies a selection within this session. Ctrl+Q requests an exit. A dirty editor opens a Save, Discard or Cancel decision. The file listener updates the status without rerunning the action.

```java
import java.nio.file.Path;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public class EditNotes {
    public static void main(String[] args) throws Exception {
        DocumentEditor editor = new DocumentEditor();
        String[] message = {"Alt+O Open   Alt+S Save   Alt+N New   Ctrl+Q Exit"};
        Node body = Node.rows("notes", Node.leaf("text", editor),
                Node.leaf("status", Controls.text(() -> message[0], true)).size(1, 1, 0));
        try (Resources resources = new Resources("notes");
             Application app = Application.canvas(body, "text")) {
            Root root = app.root();
            Path directory = Path.of(args[0]).toAbsolutePath().normalize();
            DocumentFiles files = new DocumentFiles(app, resources, editor, directory, ".txt");
            app.onExit(files::exit);
            files.observe(change -> {
                message[0] = change.after().phase().name();
                root.invalidate();
            });
            root.mnemonic('o', new Command("open", "Open", () -> true, files::open));
            root.mnemonic('s', new Command("save", "Save", () -> true, files::save));
            root.mnemonic('n', new Command("new", "New", () -> true, files::newDocument));
            root.mnemonic('y', root.clipboard().copy());
            root.mnemonic('v', root.clipboard().paste());
            app.run(new JLineBackend(false).open(), resources);
        }
    }
}
```

## Desktop log

Save this program as `LogWindow.java`. Supply the path of a local log. Alt+R requests a fresh tail. Navigation pauses following. Alt+T resumes it.

```java
import java.nio.file.Path;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public class LogWindow {
    public static void main(String[] args) throws Exception {
        try (var resources = new Resources("log"); var app = Application.desktop()) {
            var log = new DocumentViewer(resources, Path.of(args[0]).toAbsolutePath().normalize());
            Root root = app.root();
            root.open(Node.leaf("log", log), "log", new Rect(2, 2, 64, 15), false).title("Log");
            log.follow(true);
            root.mnemonic('r', new Command("refresh", "Refresh", () -> true, log::refresh));
            root.mnemonic('t', new Command("tail", "Follow", () -> true, () -> log.follow(true)));
            app.run(new JLineBackend(false).open(), resources);
        }
    }
}
```
