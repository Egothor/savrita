# Document listeners

For a first [typed listener](counter-form.md), start with Counter.

All registrations return `Observation.Subscription`. Call `close()` on the owner thread to remove the registration. There is no replay. Delivery snapshots membership when the event is issued. Nested operations queue their notifications behind the current fan-out. A failing listener does not remove other listeners or undo committed work. Detachment retires subscriptions. A closed surface or editor rejects new registrations. The root bounds nested feedback. Inspect [delivery](listeners.md) for the shared rules.

| Owner | Registration | Event and transition |
| --- | --- | --- |
| DocumentViewer, DocumentEditor and RichTextViewer | `DocumentSurface.observe(Consumer<DocumentSurface.Change>)` | D02 navigation, selection and layout. D03 search, plus viewer read and follow dispositions. |
| All document surfaces | `DocumentSurface.observePresentation(Consumer<DocumentSurface.PresentationChange>)` | D02 configuration, effective ruler and status visibility, gutter and cell coordinates. |
| File, local and indexed viewer | `DocumentViewer.observeViewer(Consumer<DocumentViewer.Change>)` | D01, D03, D04 read, search and follow. [Viewer states](document-viewer.md#listeners) |
| DocumentEditor | `DocumentEditor.observeEdits(Consumer<DocumentEditor.Edit>)` | D05 and D06 edit, history, rejection, adoption and saved baseline. |
| Root clipboard | `TextClipboard.observe(Consumer<TextClipboard.Change>)` | D07 request and eligibility. [Clipboard states](document-clipboard.md) |
| Host export | `HostClipboard.observe(Consumer<HostClipboard.Change>)` | D07 export disposition. [Host operations](document-clipboard.md#host-operations) |
| DocumentFiles, including chooser and exit handler | `DocumentFiles.observe(Consumer<DocumentFiles.Change>)` | D06, D08, D09 lifecycle, picker and operation results. [File states](document-files.md) |
| Private chooser listing and entry | `DocumentFiles.observePicker(Consumer<DocumentFiles.PickerChange>)` | D08 picker milestones with opaque directory and entry IDs, including `PROGRESS` and `SUPERSEDED`. [File states](document-files.md#observations) |
| Private chooser presentation | `DocumentFiles.observeListing(Consumer<DocumentFiles.ListingChange>)` | D08 discovery count, sort, filter, layout and page. [Listing metadata](document-files.md#observations) |
| Root, window and menu | `Root.observeFocus(Consumer<Observation.FocusChange>)`, `Root.observeNodes(Consumer<Observation.NodeChange>)`, `Root.observeScope(Consumer<Observation.ScopeChange>)`, `Root.observeWindows(Consumer<Observation.WindowChange>)`, `Root.observeCommands(Consumer<Observation.Activation>)` | Effective attachment, input target, visibility, availability, scope, window and routed command changes. [Layout](listeners-layout.md) and [commands](listeners-commands.md) |

The chooser relays FilePicker listing and highlight milestones. Observe progress separately from the outcome of target validation.

```java
Observation.Subscription listing = files.observePicker(change -> {
    if (change.kind() == FilePicker.Kind.PROGRESS) {
        status[0] = "Entries available";
    } else if (change.kind() == FilePicker.Kind.FAILED) {
        status[0] = change.after().status().name();
    }
});
```

Here `status` is an application-owned string array with one element. Close the subscription on the owner thread when the status view retires.

The standalone picker also exposes viewport changes. Use `observeListing` for progress counts and presentation changes. The filter text stays private. Filename edits use an ordinary Field. The controller publishes bounded metadata for the active dialog. Its target handle, constructor configuration, storage functions, snapshots and passive status views have no independent listener. The window dismissal and quit policies request a decision. A committed close appears through the window channel. A cancelled decision appears through the controller.

## Navigation

`DocumentSurface.Change` carries source, attachment target, cause, kind, result, generation, progress and before/after `State`. A mark toggle reports kind `selection` with result `extend` or `fixed` and unchanged endpoints. Explicit selection ends extension. The navigation state contains anchor and caret positions, first and last visible lines, first segment, horizontal displacement, allocation, wrap and line numbers. Programmatic, pointer, keyboard, layout and resource binding causes distinguish the origin. A position contains a zero-based absolute line and UTF-16 offset. Registration does not fetch content. Identical navigation, passive queries and painting are silent.

```mermaid
stateDiagram-v2
    [*] --> Caret: initial position / silent
    Caret --> Range: drag or extend with movement / navigation
    Range --> Range: endpoint changes / navigation
    Range --> Caret: collapse or successful edit / navigation
    Caret --> Caret: navigation or viewport changes / navigation
    Caret --> Range: search match or explicit selection / navigation
    Caret --> Caret: unchanged layout / silent
    Caret --> Caret: mark mode toggle / selection
    Range --> Range: mark mode toggle / selection
    Range --> Range: wrap or resize / navigation
    Range --> Caret: page replaced / navigation
    Caret --> Closed: detach / retire
    Range --> Closed: detach / retire
    Closed --> [*]: terminal / silent
```

## Presentation and reflow

```java
record PresentationChange(DocumentSurface source, Observation.Target target,
        Observation.Cause cause, Display before, Display after)
record Display(Presentation settings, long line, int cell, int gutter,
        boolean ruler, boolean status, int left, boolean ascii)
record Presentation(int margin, boolean ruler, List<TabStop> stops,
        boolean status, List<StatusField> fields)
record TabStop(int column, Alignment alignment)
```

`observePresentation` returns an owner-scoped `Observation.Subscription`. The requested settings are immutable. Effective ruler and status visibility depend on the allocation. A display change is queued before the corresponding navigation transition. Configuration, navigation and layout may each change display coordinates. Identical settings and unchanged display snapshots are silent. No event carries document text. The application title uses committed editor and file transitions. A blocked window defers the caption update until the active scope permits it.

```java
Observation.Subscription display = editor.observePresentation(change -> {
    int column = change.after().cell();
    // Update an application-owned column indicator.
});
display.close();
```

```mermaid
stateDiagram-v2
    [*] --> Hidden: ruler initially off / silent
    Hidden --> Visible: enable with room / PresentationChange
    Hidden --> Suppressed: enable without room / PresentationChange
    Suppressed --> Visible: allocation permits ruler / PresentationChange
    Visible --> Suppressed: insufficient rows / PresentationChange
    Suppressed --> Hidden: disable ruler / PresentationChange
    Visible --> Hidden: disable ruler / PresentationChange
    Visible --> Visible: margin stops or cell changes / PresentationChange
    Hidden --> Hidden: settings or cursor changes / PresentationChange
    Suppressed --> Suppressed: effective display changes / PresentationChange
    Visible --> Visible: identical settings or paint / silent
    Hidden --> Retired: detach / retire
    Visible --> Retired: detach / retire
    Suppressed --> Retired: detach / retire
    Retired --> [*]: terminal / silent
```

The ruler is one part of display state. Changes to the status fields, effective gutter, horizontal offset or cell profile can also emit `PresentationChange` in any live state. Invalid settings throw before mutation. The status text itself is a passive query. Editor and file observations expose the dirty and save states that it formats.

```mermaid
stateDiagram-v2
    [*] --> Ready: editor open / silent
    Ready --> Ready: blank or unchanged paragraph / reflow unchanged
    Ready --> Ready: unsupported or excessive edit / Edit rejected
    Ready --> Applied: admitted replacement / Edit accepted
    Applied --> Ready: undo reflow / Edit undo
    Ready --> Applied: redo reflow / Edit redo
    Applied --> Applied: another successful reflow / Edit accepted
    Applied --> Ready: new baseline load or reset / Edit adoption
    Ready --> Retired: detach / retire
    Applied --> Retired: detach / retire
    Retired --> [*]: terminal / silent
```

The diagram tracks a reflow transaction. Rejection or no change also preserves any previously applied transaction. Save updates the baseline without clearing history. A newer edit can evict an older transaction under the ordinary history limits. The `reflow` disposition on `DocumentSurface.Change` reports an unchanged paragraph. A committed or rejected reflow uses `DocumentEditor.Edit` with operation `reflow`. The editor queues any changed display and navigation snapshots before the edit event.

## Edits and baseline

`DocumentEditor.Edit` has the source, target, cause, operation, accepted flag, start position, counts of removed and inserted units and before/after `DocumentEditor.State`. State reports revision, dirty, undo and redo counts, retained units, logical size, encoded bytes and line count. Neither channel carries the query, clipboard text or edited characters.

```java
Observation.Subscription edits = editor.observeEdits(change -> {
    if (change.accepted() && change.before().dirty() != change.after().dirty()) {
        root.invalidate();
    }
});
```

```mermaid
stateDiagram-v2
    [*] --> Clean: new editor / silent
    Clean --> Dirty: edit changes content / Edit
    Dirty --> Dirty: accepted edit or replay still differs / Edit
    Clean --> Clean: saved identical image / saved
    Dirty --> Clean: inverse edit or replay equals baseline / Edit
    Dirty --> Clean: save matches current image / saved
    Dirty --> Dirty: saved image differs from later edits / saved
    Clean --> Dirty: earlier image saved after revert / saved
    Dirty --> Clean: load or new adopted / Edit
    Clean --> Clean: load or new adopted / Edit
    Dirty --> Dirty: rejected transaction / accepted false
    Clean --> Clean: rejected transaction / accepted false
    Dirty --> Dirty: failed or cancelled save / file disposition
    Clean --> Clean: unchanged replacement or unavailable replay / silent
    Dirty --> Dirty: unchanged replacement or unavailable replay / silent
    Clean --> Closed: detach / retire
    Dirty --> Closed: detach / retire
    Closed --> [*]: terminal / silent
```

```mermaid
stateDiagram-v2
    [*] --> Empty: construction / silent
    Empty --> Undo: first accepted edit / Edit
    Undo --> Undo: edit or eviction / Edit
    Undo --> Both: undo with older entries / Edit
    Undo --> Redo: undo last entry / Edit
    Both --> Redo: undo last entry / Edit
    Both --> Undo: edit clears redo or redo last / Edit
    Both --> Both: partial replay / Edit
    Redo --> Both: redo with more entries / Edit
    Redo --> Undo: edit or last redo / Edit
    Empty --> Empty: undo or redo unavailable / silent
    Undo --> Empty: load or reset / Edit
    Both --> Empty: load or reset / Edit
    Redo --> Empty: load or reset / Edit
    Undo --> Undo: save or rejected edit / history unchanged
    Redo --> Redo: save or rejected edit / history unchanged
    Both --> Both: save or rejected edit / history unchanged
    Empty --> Empty: save or rejected edit / history unchanged
    Empty --> Empty: load or reset / Edit
    Undo --> Undo: redo unavailable / silent
    Redo --> Redo: undo unavailable / silent
```

Closing the editor from any history state clears both stacks and retires the channel silently. Replay moves a previously admitted delta between stacks. Its retained cost stays constant. A rejected edit reports zero inserted and removed units when it reaches the edit admission check. An identical replacement and a missing match return false without an edit event. Replace-all preflight can also decline an invalid query or oversized expansion before admission.

## Editor search

A synchronous request completes in the same owner turn. Delivery preserves the captured order even when a listener starts a new operation. Invalid queries report rejection. The viewer has a separate [cancellable search](document-viewer.md#search-and-following).

```mermaid
stateDiagram-v2
    [*] --> Idle: construction / silent
    Idle --> Searching: valid literal / started
    Idle --> Idle: invalid literal / rejected
    Searching --> Idle: occurrence / navigation and match
    Searching --> Idle: exhausted / missing
    Idle --> Closed: detach / retire
    Closed --> [*]: terminal / silent
```

[Rich viewer and browser operations](listeners-rich.md) extend these channels.
