# Rich text and help listeners

Register on the UI owner thread. Each registration returns an `Observation.Subscription`. Call `close()` on that thread to remove it. There is no replay. Delivery snapshots membership at emission. Nested changes follow the current fan-out in FIFO order. A failing observer leaves other listeners active. The shared feedback guard bounds nested delivery. Retirement clears registrations and pending delivery. See [delivery](listeners.md).

| Owner | Registration | Observable state |
| --- | --- | --- |
| RichTextViewer | `observeRich(Consumer<RichTextViewer.Change>)` | D10 and D11 source, parse and link dispositions. |
| RichTextViewer including the browser's viewer | `DocumentSurface.observe(Consumer<DocumentSurface.Change>)` | D01 synchronous ready generation, D02 selection, viewport and wrapping, D03 search. |
| Same viewer | `DocumentSurface.observePresentation(Consumer<DocumentSurface.PresentationChange>)` | D02 effective cell, gutter, status, ruler and profile. |
| HelpBrowser | `observe(Consumer<HelpBrowser.Change>)` | D12 registry, topic, history, query, context and link outcomes. |
| Root clipboard | `TextClipboard.observe(Consumer<TextClipboard.Change>)` | D07 copy, selection and eligibility. See [clipboard](document-clipboard.md). |
| Root | `observeFocus(Consumer<Observation.FocusChange>)`, `observeNodes(Consumer<Observation.NodeChange>)`, `observeWindows(Consumer<Observation.WindowChange>)`, `observeScope(Consumer<Observation.ScopeChange>)`, `observeCommands(Consumer<Observation.Activation>)` | Attachment, exposure, focus, window lifecycle and routed F1 or preview commands. |

`RichText`, spans, builder snapshots, `Markdown.parse`, help topics, generated pages and static layout data have no independent delivery. Observe the owner that adopts the result. `onLink(Consumer<RichText.Span>)` installs an application action. It receives the explicit destination on activation. Observations carry no document, destination, search string, clipboard value or exception message. Equal presentation and navigation, paint, passive reads and registration are silent. No listener requires extra parsing, layout, commands or content retrieval.

```java
var subscription = view.observeRich(change -> {
    if (change.action() == RichTextViewer.Action.REJECTED) {
        showInvalidInput.run();
    }
});
// On the same owner thread
subscription.close();
```

## D10 source and links

`RichTextViewer.Change` holds source, attachment target, cause, action, revision and before/after link offsets. A missing link uses -1. Source adoption resets the caret and link identity. D02 reports effective layout separately. Keyboard, pointer, layout and programmatic causes use the shared delivery. A callback can replace the source. Its activation identifies the originating revision.

```mermaid
stateDiagram-v2
    [*] --> Ready: constructor / silent
    [*] --> Focused: constructor at link / silent
    Ready --> Focused: source begins with link / SOURCE and ready
    Focused --> Focused: source begins with link / SOURCE and ready
    Ready --> Ready: source / SOURCE and ready
    Ready --> Ready: resize or wrap changed / navigation
    Ready --> Ready: same layout or paint / silent
    Ready --> Focused: caret enters label / FOCUS
    Focused --> Focused: another label / FOCUS
    Focused --> Ready: caret leaves label / FOCUS
    Focused --> Focused: explicit activation succeeds / ACTIVATED
    Focused --> Focused: handler fails / FAILED
    Focused --> Focused: no handler / UNSUPPORTED
    Ready --> Ready: activate without link / UNSUPPORTED
    Focused --> Ready: source resets caret outside link / SOURCE
    Ready --> Closed: close / retire
    Focused --> Closed: close / retire
    Closed --> [*]
```

## D11 Markdown adoption

The parser runs synchronously. A failed parse keeps the previous revision, viewport and selection. There is no pending read or cancellation window. The preview command creates a new viewer from the editor snapshot. The editor retains its normal edit and save channels.

```mermaid
stateDiagram-v2
    [*] --> Current: initial source / silent
    Current --> Current: markdown invalid / REJECTED
    Current --> Current: markdown valid / MARKDOWN then ready
    Current --> Current: direct parse / silent
    Current --> Retired: close / retire
    Retired --> [*]
```

## D12 help

`HelpBrowser.Change` holds source, attachment target, cause, kind, result, link offset and before/after `State`. State contains registry generation, topic ordinal, result count, history counts, prompt activity and length. Topic and result indices use -1 outside their respective pages. See [help registration](help-browser.md).

```mermaid
stateDiagram-v2
    [*] --> Contents: constructor / silent
    Contents --> Topic: known ID or title link / COMMITTED
    Topic --> Topic: mapped link / COMMITTED or UNCHANGED
    Topic --> Topic: invalid mapping / BROKEN or UNMAPPED
    Topic --> Contents: index / COMMITTED
    Results --> Topic: open or result link / COMMITTED
    Results --> Contents: index / COMMITTED
    Contents --> Results: valid query / STARTED then MATCH or MISS
    Topic --> Results: valid query / STARTED then MATCH or MISS
    Results --> Results: repeat or new query / STARTED then MATCH or MISS
    Contents --> Contents: index / UNCHANGED
    Topic --> Topic: replacement retains ID / REGISTRY COMMITTED
    Topic --> Contents: replacement removes ID / REGISTRY COMMITTED
    Results --> Contents: replacement / REGISTRY COMMITTED
    Contents --> Contents: replacement / REGISTRY COMMITTED
```

History and prompt activity apply independently to all three pages. A successful visit pushes the old page, evicts the oldest entry at capacity and clears forward history. History restores a recorded page without adding a fresh visit.

```mermaid
stateDiagram-v2
    [*] --> Page: contents / silent
    Page --> Page: missing ID / MISSING
    Page --> Page: invalid registry or query / REJECTED
    Page --> Page: back or forward available / HISTORY COMMITTED
    Page --> Page: exhausted direction / EMPTY
    Page --> Page: context known / PAGE then CONTEXT COMMITTED
    Page --> Page: absent context / FALLBACK
    Page --> Page: resolver throws / FAILED
    Page --> Page: newer operation during resolution / STALE
    Page --> Prompt: begin search / STARTED
    Prompt --> Prompt: edit / EDITED or REJECTED
    Prompt --> Prompt: repeated begin or empty erase / silent
    Prompt --> Page: Escape or blur / CANCELLED
    Prompt --> Page: valid submit / STARTED then MATCH or MISS
    Prompt --> Prompt: invalid submit or registry / REJECTED
    Prompt --> Page: known context / CANCELLED then COMMITTED
    Prompt --> Prompt: missing context / FALLBACK
    Prompt --> Prompt: failed resolver / FAILED
    Prompt --> Page: navigate or replace / CANCELLED then outcome
    Page --> Closed: close / retire
    Prompt --> Closed: close / retire
    Closed --> [*]
```
