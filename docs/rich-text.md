# Rich text

Build a width-independent document and pass it to a viewer. The [report example](rich-example.md) shows a complete application with an explicit link handler and contextual help.

```java
RichText report = RichText.builder()
        .heading(1, "Dispatch")
        .paragraph("Open ")
        .link("the manifest", "manifest")
        .inline(RichText.Kind.STRONG, " before shipping.")
        .build();
var view = new RichTextViewer(report);
view.onLink(span -> {
    if ("manifest".equals(span.target())) {
        showManifest.run();
    }
});
```

Blocks insert LF between entries. Inline runs append directly. Use `block(kind, level, text)` for a rule, quote, list item, fence or table row. Supply the visible list marker or row separators. Heading levels run from 1 to 6, table levels count 2 to 16 columns and other blocks use zero. Paragraphs and fences may contain LF. Each `build()` snapshots the builder. [Markdown](markdown.md) produces the same immutable text and spans.

Offsets count UTF-16 units. Spans use inclusive starts and exclusive ends in the logical text. Link identity is the start offset within one revision. Copy and literal search use labels, LF, original tabs and list markers. Link destinations, wrap padding and visual substitutions stay out of copied text.

## Navigation

Use arrows, Home, End and Page Up or Down. Use the existing mark and clipboard commands to extend or copy a selection. Drag to select. **N** and **P** move between links. Enter activates the link at the caret. Click a label or press and release on it without selecting a range. Link activation calls the supplied handler once. Treat destinations as opaque data. A missing handler reports an unsupported action.

`search(query, backwards)` starts at the corresponding selection edge and stops at the document boundary. It selects a complete grapheme-aligned match. Queries are case-sensitive and limited to 256 units. Copy accepts up to 65,536 units atomically. The viewer starts wrapped with no gutter. Narrow tables and long code wrap at cell boundaries. Tabs default to four-cell stops. A cluster too wide for the view can display as a question mark.

Headings, strong text and links use bold. Emphasis, quotes and code use dim. Focused links use reverse video. Theme colors distinguish links where available. The caret and selection follow the shared surface policies.

## Lifetime and limits

Keep one viewer per attachment. `source(document)` resets navigation and advances the revision. `markdown(text)` adopts a parsed snapshot or returns false and preserves the previous state. Close releases the source, callbacks and subscriptions. See [listeners](listeners-rich.md).

The immutable model holds up to 1,048,576 UTF-16 units including destinations, 50,000 spans and lines, 16 levels and 16,384 units per line. A viewer retains one line-start integer per line and at most 1,024 visible text rows. Taller allocations leave the excess body area blank. Source indexes are shared across viewers. A search builds temporary grapheme boundaries. Layout is synchronous. Resizing can remeasure lines. Settled paint reads only visible segments and status.
