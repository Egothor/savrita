# Rich text

Build a width-independent document and pass it to a viewer. The [report example](rich-example.md) shows a complete application with an explicit link handler and contextual help.

![Modern Dark rich report with highlighted links](assets/screens/documents/dark-rich.webp)

Import `org.egothor.savrita.ui.*`. Here the application supplies the link action. Use the direct viewer inside a leaf, including in an annotated window.

```java
Runnable showManifest = () -> System.out.println("Open manifest");
RichText report = RichText.builder()
        .heading(1, "Dispatch")
        .paragraph("Open ")
        .link("the manifest", "manifest")
        .inline(RichText.Kind.STRONG, " before shipping.")
        .build();
RichTextViewer view = new RichTextViewer(report);
view.onLink(span -> {
    if ("manifest".equals(span.target())) {
        showManifest.run();
    }
});
```

Blocks insert LF between entries. Inline runs append directly. Use `block(kind, level, text)` for a rule, quote, list item, fence or table row. Supply the visible list marker or row separators. Heading levels run from 1 to 6, table levels count 2 to 16 columns and other blocks use zero. Paragraphs and fences may contain LF. Each `build()` snapshots the builder. [Markdown](markdown.md) produces the same immutable text and spans.

Offsets count UTF-16 units. Spans use inclusive starts and exclusive ends in the logical text. Link identity is the start offset within one revision. Copy and literal search use labels, LF, original tabs and list markers. Link destinations, wrap padding and visual substitutions stay out of copied text.

## Configuration

| API | Initial value and changes |
| --- | --- |
| `RichTextViewer(RichText)`, `source()`, `source(RichText)` | Required immutable report. Replace it on the owner thread. |
| `markdown(String)` | Parse and adopt on success. Invalid source preserves the old report. |
| `onLink(Consumer<Span>)`, `focusLink(int)`, `activate()` | No action until installed. Move and activate explicitly or by input. |
| `wrap`, `numbers`, `extend` | Initially true, false and false. Change the navigation mode at runtime. |
| `presentation()`, `presentation(Presentation)` | Initial margin 80 cells, no ruler or stops, status visible. See [presentation](documents.md#presentation). |

```java
try (Observation.Subscription changes = view.observeRich(change ->
        System.out.println(change.action() + " " + change.revision()))) {
    view.focusLink(1);
    view.activate();
}
```

This reports focus and activation with source, target, cause, revision and old and new link offsets. The explicit action prints the manifest message. Equal navigation and repaint are silent. The owner delivers without replay, queues nested changes and isolates observer failures. Close the subscription or let detachment retire it. See <a href="../javadoc/core/org/egothor/savrita/ui/RichTextViewer.html#observeRich(java.util.function.Consumer)">RichTextViewer.observeRich</a> and [rich events](listeners-rich.md).

```mermaid
stateDiagram-v2
    Reading --> Link : caret enters label
    Link --> Link : activate / callback
    Link --> Reading : leave label
    Reading --> Reading : rejected Markdown / retain source
```

### Selection and presentation listeners

The rich viewer inherits both channels. Register on the UI owner. Each returns an `Observation.Subscription`. The two records carry the surface, attachment target (null before attachment), cause and before/after snapshots.

| Registration | Payload and delivery |
| --- | --- |
| `DocumentSurface.observe(Consumer<DocumentSurface.Change>)` | `DocumentSurface.Change(DocumentSurface source, Observation.Target target, Observation.Cause cause, String kind, String result, long generation, long progress, State before, State after)` reports changed navigation and operation dispositions. `State` contains anchor, caret, first, last, segment, left, width, height, wrap and numbers. Positions use zero-based lines and UTF-16 offsets. Extending a selection can report a mode change with unchanged endpoints. |
| `DocumentSurface.observePresentation(Consumer<DocumentSurface.PresentationChange>)` | `DocumentSurface.PresentationChange(DocumentSurface source, Observation.Target target, Observation.Cause cause, Display before, Display after)` reports a changed `Display(settings, line, cell, gutter, ruler, status, left, ascii)`. The line and display cell are one-based when present. Settings, caret movement, resizing and profile changes can affect this snapshot. |

The generation tracks the report revision. Navigation includes link movement and search. Use observeRich for source adoption and link outcomes. A changed display is queued before the corresponding navigation change. Repeated equal settings, unchanged navigation and paint alone are silent. There is no replay. Closing a subscription stops future notifications. Detach or close retires it. Nested events queue behind the current delivery and one failing observer leaves the others active. See [navigation](listeners-documents.md#navigation) and [presentation](listeners-documents.md#presentation-and-reflow).

Use the report above after its first layout. The select call moves the selection to the first two units of the heading.

```java
try (Observation.Subscription navigation = view.observe(change ->
        System.out.println(change.kind() + " " + change.after().caret().column()));
     Observation.Subscription presentation = view.observePresentation(change ->
        System.out.println("margin " + change.after().settings().margin()))) {
    view.select(0, 0, 0, 2);
    view.margin(72);
}
```

The caret move first reports `margin 80` because the display cell changes while the margin stays at its default. The navigation event prints `navigation 2`. Changing the margin prints `margin 72` before the subscriptions close. Use application-owned state in a live terminal instead of printing into the display.

## Navigation

Use arrows, Home, End and Page Up or Down. Use the existing mark and clipboard commands to extend or copy a selection. Drag to select. **N** and **P** move between links. Enter activates the link at the caret. Click a label or press and release on it without selecting a range. Link activation calls the supplied handler once. Treat destinations as opaque data. A missing handler reports an unsupported action.

`search(query, backwards)` starts at the corresponding selection edge and stops at the document boundary. It selects a complete grapheme-aligned match. Queries are case-sensitive and limited to 256 units. Copy accepts up to 65,536 units atomically. The viewer starts wrapped with no gutter. Narrow tables and long code wrap at cell boundaries. Tabs default to four-cell stops. A cluster too wide for the view can display as a question mark.

Headings, strong text and links use bold. Emphasis, quotes and code use dim. Focused links use reverse video. Theme colors distinguish links where available. The caret and selection follow the shared surface policies.

## Lifetime and limits

Keep one viewer per attachment. `source(document)` resets navigation and advances the revision. `markdown(text)` adopts a parsed snapshot or returns false and preserves the previous state. Close releases the source, callbacks and subscriptions. See [listeners](listeners-rich.md).

The immutable model holds up to 1,048,576 UTF-16 units including destinations, 50,000 spans and lines, 16 levels and 16,384 units per line. A viewer retains one line-start integer per line and at most 1,024 visible text rows. Taller allocations leave the excess body area blank. Source indexes are shared across viewers. A search builds temporary grapheme boundaries. Layout is synchronous. Resizing can remeasure lines. Settled paint reads only visible segments and status.
