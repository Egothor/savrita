# Plain text and logs

Use a `DocumentViewer` as a leaf in a canvas, dialog or desktop. The same view supports ordinary reading and explicit tail refresh. It accepts navigation and selection, with copy through the [session clipboard](document-clipboard.md).

## Sources and navigation

Import `org.egothor.savrita.ui.*`, `org.egothor.savrita.data.Resources` and `java.nio.file.Path`. Use the session's `Resources resources` and authorized absolute `Path directory` and `Path file` for the file form. Choose one viewer for each leaf. Close unused examples on the owner thread.

```java
DocumentViewer local = new DocumentViewer("First line\nSecond line");
local.wrap(true);
local.numbers(true);

DocumentViewer rows = new DocumentViewer(10_000_000L, i -> "Record " + i);
rows.jump(5_000_000L);

DocumentViewer log = new DocumentViewer(resources, directory, file);
log.follow(true);
```

The string constructor accepts up to 1,048,576 UTF-16 units. The indexed constructor takes a nonnegative line count and a synchronous, immutable, nonblocking `LongFunction<String>`. Each supplied line may contain up to 16,384 UTF-16 units without line terminators. The file constructors accept a session `Resources` and either a directory and file or just a file, granting its parent. Use local regular files in a trusted directory. Worker validation rejects symbolic links and paths outside the authorized directory. Protect the namespace from concurrent hostile changes.

The file reader accepts strict UTF-8 with an optional initial BOM. LF and CRLF delimit logical lines. A final separator creates an empty final line. Lone CR, NUL and malformed encoding fail when encountered. Tabs, combining marks, wide glyphs and trailing spaces retain their logical positions. An empty stream has zero lines.

The status row shows one-based logical line and display-cell column, read disposition, total or `?`, follow mode and search result. `jump(long)` uses zero-based lines. `select(int,int,int,int)` uses page-relative lines and UTF-16 offsets at grapheme boundaries. Use arrows, Home, End, Page Up and Page Down to navigate. Drag to select. `extend(true)` extends selection with navigation keys. `wrap(boolean)` and `numbers(boolean)` change the display. Without wrap the horizontal origin follows the caret. The [shared presentation settings](documents.md#presentation) configure the right-aligned gutter, optional ruler, tab stops and status fields. The viewer reports UTF-8 with LF or CRLF support. It has no editing or paragraph reflow command.

Each page holds up to 64 lines of at most 4,096 units each. A partial preview has an ellipsis where space allows and a `PARTIAL` status. Copy refuses ranges touching an incomplete line. The first page may stop at a long line. Explicit navigation beyond it can traverse the remainder. Page changes reset page-local selection. Indexed sources seek directly. File readers can advance from the last complete page boundary. An uncached reverse seek may traverse from the beginning. Explicit traversals share the session's read deadline and may fail. `cancel()` abandons pending demand.

| API | Initial value and runtime |
| --- | --- |
| `DocumentViewer(String)` | Required local snapshot. Use a fresh view for a new snapshot. |
| `DocumentViewer(long, LongFunction<String>)` | Fixed count and indexed source. Jump or search within the admitted window. |
| `DocumentViewer(Resources, Path)`, `DocumentViewer(Resources, Path, Path)` | Required resource owner and file, with optional explicit grant. Initial read pending. |
| `wrap`, `numbers`, `extend` | Initially false, true and false. Change on the UI owner. |
| `presentation()`, `presentation(Presentation)` | Margin 80, ruler off, no stops and status on. |
| `state()`, `navigation()`, `display()` | Read request, selection and effective geometry. Follow starts off. |

Use the direct constructor in a [leaf](widgets/index.md#build-a-view-tree) or the [generated guide window](getting-started.md#add-a-document-and-saved-settings). The root owns the viewer. The [theme](themes.md) supplies selection, status and syntax roles. The focused caret inverts the current cell. See <a href="../javadoc/core/org/egothor/savrita/ui/DocumentViewer.html#observeViewer(java.util.function.Consumer)">DocumentViewer.observeViewer</a>.

## Highlighting

Use `local.highlight(SyntaxHighlighter.javaLines())` or install a [custom line strategy](widgets/syntax.md#editor-and-viewer-source-lines). The default is plain. Pass null to restore it. A strategy change on the UI owner requests repaint without source demand or viewer, navigation or presentation notifications. The viewer remains read-only. Only complete resident lines needed by the paint reach the callback. Partial previews retain their ellipsis and plain ink.

![Modern Dark RGB with the snapshot viewer beside the selected editor text](assets/presentation/gb5-selection-RGB.svg)

![ANSI16 with ASCII replacement in both panes](assets/presentation/gb5-selection-ANSI16.svg)

![Monochrome with the same wrapped selection and caret](assets/presentation/gb5-selection-MONO.svg)

The second profile skips syntax. Both preserve the original source for search and copy.

## Search and following

`search(String, boolean)` returns whether the request was admitted. It finds a case-sensitive literal of 1–256 UTF-16 units within a complete line, ending at grapheme boundaries. Use `true` for the previous occurrence. Search proceeds from the active position or appropriate selection endpoint, without wraparound. It selects a match. The result describes the last search and can outlast the selection during cached navigation. A miss retains the resident page and selection. Cross-line queries, incomplete lines encountered during search and searches exceeding the synchronous indexed window of 4,096 candidates report `UNSUPPORTED`.

`follow(true)` enables or resumes tail mode. Navigation pauses it. `follow(false)` disables it. Call `refresh()` explicitly after a log update. An active follower requests the tail. A paused or ordinary view requests its current first line. Refresh during pending follow cancels that request and requests the tail again. File refresh starts at the beginning and can traverse the entire file within the existing deadline. There is no polling loop. Growth, truncation and replacement distinguish changes in file size, key and modification time. Growth alone does not establish an unchanged prefix. Refresh rereads the requested range and discards old selection and search. A change detected during ordinary demand reports stale and clears the page. A changed source requires a fresh request. Filesystems with coarse timestamps or missing keys can miss changes. The application controls the trusted directory and refresh timing.

## Listeners

```java
try (Observation.Subscription registration = local.observeViewer(change -> {
    if (change.kind() == DocumentViewer.Kind.FOLLOW) {
        System.out.println(change.after().follow());
    }
})) {
    local.follow(true);
    local.follow(false);
}
```

Use the local snapshot above with follow initially off. The two transitions print `ON` and `OFF`. Repeating either request while already in that mode is silent.

`DocumentViewer.observeViewer(Consumer<DocumentViewer.Change>)` observes D01, D03 and D04. `DocumentSurface.observe(Consumer<DocumentSurface.Change>)` covers D02 and operation dispositions. Both return `Observation.Subscription`. The viewer records have these signatures.

```java
record Change(DocumentViewer source, Observation.Target target, Kind kind,
              Observation.Cause cause, State before, State after)
record State(Read read, Search search, Follow follow, long generation, long first,
             int lines, long total, long progress, long bytes, long visits,
             long requests, int retained)
```

`state()` returns current metadata. The total is −1 while unknown. Progress counts visited lines. Bytes and visits describe the last completed request. Retained counts page payload in UTF-16 units. A source change advances the generation. The attachment target is absent before attachment. Events carry neither text, search terms, paths nor exception messages.

Registration runs on the owner thread without replay, work or repaint. Each committed notification captures its subscribers. Removal affects future notifications. Nested operations follow the existing FIFO order. An exception in one observer leaves subsequent subscribers active. Closing the view releases content, cancels work and retires listeners. Scope loss expires file access. Root owns effective focus, access and exposure. See [listeners](listeners.md).

### Selection and presentation listeners

The viewer inherits both channels. Register on the UI owner. Each returns an `Observation.Subscription`. The two records carry the surface, attachment target (null before attachment), cause and before/after snapshots.

| Registration | Payload and delivery |
| --- | --- |
| `DocumentSurface.observe(Consumer<DocumentSurface.Change>)` | `DocumentSurface.Change(DocumentSurface source, Observation.Target target, Observation.Cause cause, String kind, String result, long generation, long progress, State before, State after)` reports changed navigation and operation dispositions. `State` contains anchor, caret, first, last, segment, left, width, height, wrap and numbers. Positions use zero-based lines and UTF-16 offsets. Extending a selection can report a mode change with unchanged endpoints. |
| `DocumentSurface.observePresentation(Consumer<DocumentSurface.PresentationChange>)` | `DocumentSurface.PresentationChange(DocumentSurface source, Observation.Target target, Observation.Cause cause, Display before, Display after)` reports a changed `Display(settings, line, cell, gutter, ruler, status, left, ascii)`. The line and display cell are one-based when present. Settings, caret movement, resizing and profile changes can affect this snapshot. |

The generation identifies the source. Page adoption, search and follow can report dispositions alongside navigation. Use observeViewer for read, search and follow state. A changed display is queued before the corresponding navigation change. Repeated equal settings, unchanged navigation and paint alone are silent. There is no replay. Closing a subscription stops future notifications. Detach or close retires it. Nested events queue behind the current delivery and one failing observer leaves the others active. See [navigation](listeners-documents.md#navigation) and [presentation](listeners-documents.md#presentation-and-reflow).

Use the local snapshot above after its first layout. The file reader can still be waiting for a page.

```java
try (Observation.Subscription navigation = local.observe(change ->
        System.out.println(change.kind() + " " + change.after().caret().column()));
     Observation.Subscription presentation = local.observePresentation(change ->
        System.out.println("margin " + change.after().settings().margin()))) {
    local.select(0, 0, 0, 2);
    local.margin(72);
}
```

The caret move first reports `margin 80` because the display cell changes while the margin stays at its default. The navigation event prints `navigation 2`. Changing the margin prints `margin 72` before the subscriptions close. Use application-owned state in a live terminal instead of printing into the display.

## Read states

```mermaid
stateDiagram-v2
    [*] --> PENDING : construct and request / READ
    PENDING --> PENDING : explicit scan progress / PROGRESS
    PENDING --> READY : complete page / operation
    PENDING --> PARTIAL : limited preview / operation
    PENDING --> EMPTY : zero lines / operation
    PENDING --> FAILED : invalid input or read failure / operation
    PENDING --> CANCELLED : cancel pending / operation
    PENDING --> STALE : version mismatch or lost position / operation
    PENDING --> UNAVAILABLE : out of range with resident page / READ
    READY --> UNAVAILABLE : known invalid jump / READ
    UNAVAILABLE --> PARTIAL : cached jump to partial page / READ
    UNAVAILABLE --> READY : jump inside complete page / READ
    READY --> PENDING : seek search or refresh / operation
    PARTIAL --> PENDING : further demand / operation
    EMPTY --> PENDING : refresh / REFRESH
    FAILED --> PENDING : retry / REFRESH
    CANCELLED --> PENDING : retry / operation
    STALE --> PENDING : refresh in live scope / REFRESH
    UNAVAILABLE --> PENDING : uncached jump / READ
    READY --> READY : settled paint or cached navigation / silent read
    READY --> STALE : expired scope / STALE
    PENDING --> STALE : expired scope / STALE
    CANCELLED --> CANCELLED : cached jump / navigation only
    EMPTY --> CLOSED : close / retire silently
    PARTIAL --> CLOSED : close / retire silently
    FAILED --> CLOSED : close / retire silently
    CANCELLED --> CLOSED : close / retire silently
    UNAVAILABLE --> CLOSED : close / retire silently
    STALE --> CLOSED : close / retire
    READY --> CLOSED : close / retire
    PENDING --> CLOSED : close / abandon and retire
    CLOSED --> [*] : terminal / silent
```

Scope retirement applies from any open file state. A retired scope cannot refresh. A late completion is ignored. Close is terminal from any open state. A repeated cancellation with no pending work is silent. The operation kind is `READ`, `REFRESH` or `SEARCH`. Every live state permits refresh and invalid jumps. A pending request is cancelled before a replacement request. A cached jump restores page status only from UNAVAILABLE. A changed version first emits `GROWTH`, `TRUNCATED` or `REPLACED`.

## Search states

```mermaid
stateDiagram-v2
    [*] --> NONE : construct / silent
    NONE --> PENDING : valid search with page / SEARCH
    NONE --> UNSUPPORTED : invalid query or absent page / SEARCH
    PENDING --> MATCH : complete hit / navigation then SEARCH
    PENDING --> MISS : interval exhausted / SEARCH
    PENDING --> UNSUPPORTED : preview or candidate limit / SEARCH
    PENDING --> CANCELLED : cancel or navigate / SEARCH
    PENDING --> FAILED : read failure or stale version / SEARCH
    MATCH --> PENDING : next or previous / SEARCH
    MISS --> PENDING : retry / SEARCH
    UNSUPPORTED --> PENDING : supported retry / SEARCH
    CANCELLED --> PENDING : retry / SEARCH
    FAILED --> NONE : refresh / REFRESH
    MATCH --> NONE : page request / READ
    MATCH --> MATCH : cached navigation / silent search
    NONE --> [*] : retire / release silently
```

Every non-search page request clears the prior search outcome. A pending search is cancelled before a new search starts. A cached move leaves the most recent search result intact. A replacement detected during search clears the old page and yields FAILED with STALE read status. A refresh starts a fresh generation when the source version changes. An unsupported query can follow any search disposition. Retiring the source clears the result.

## Follow states

```mermaid
stateDiagram-v2
    [*] --> OFF : construct / silent
    OFF --> ON : follow true / FOLLOW and REFRESH
    ON --> ON : refresh with no pending work / REFRESH
    ON --> ON : refresh during pending work / cancellation then REFRESH
    ON --> PAUSED : manual navigation / FOLLOW
    ON --> PAUSED : failure stale or cancel / operation
    PAUSED --> ON : follow true / FOLLOW and REFRESH
    PAUSED --> OFF : follow false / FOLLOW
    PAUSED --> PAUSED : manual navigation / silent follow
    ON --> OFF : follow false / FOLLOW
    OFF --> OFF : follow false / silent
    OFF --> [*] : retire / release silently
```

Repeated enable while following is silent. Disabling while a tail read is pending first cancels that request, then emits FOLLOW with OFF. A refresh supersedes a pending tail read while keeping ON. Scope retirement and close clear the mode from every state. File work is asynchronous. Synchronous source operations can complete before the initiating call returns.
