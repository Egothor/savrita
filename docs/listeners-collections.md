# Tables, trees and paging

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime) · [Component matrix](listeners-matrix.md)

## Local grid

TextTable compares bounded cell and viewport metadata. An explicit action such as INSERTED, COLUMNS or EDIT_COMMITTED precedes derived EDIT_CANCELLED, ACTIVE, SELECTION, EDIT_STARTED and VIEWPORT where applicable. Enter can commit unchanged text. Locking a column cancels its open edit. Draft keystrokes do not expose cell values. Stable row IDs survive insertion. Selection endpoints describe the rectangle without copying cells.

- `Observation.Subscription TextTable.observe(Consumer<TextTable.Change> listener)`

Payload components in declaration order

- `TextTable.Change(TextTable source, Observation.Target target, Kind kind, State before, State after, Cell inserted, Observation.Cause cause)`
- `TextTable.State(Cell active, Selection selection, boolean editing, int rows, int top, int left, int height, int width, Columns columns, List<Integer> widths, List<Integer> locked)`
- `TextTable.Cell(int rowId, int row, int column)`
- `TextTable.Selection(Cell anchor, Cell active)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveTable {
    static void observeTextTable(TextTable source, Consumer<TextTable.Change> listener, Runnable operation) {
        try (var subscription = source.observe(listener)) {
            operation.run();
        }
    }
}
```

## Local tree

Tree reports SELECTED for its single active selection. Expansion and collapse follow a successful branch change. The action precedes VIEWPORT and the linked range notification. A leaf has no expansion. A range change can occur independently on scrolling or layout. The event carries the selected ID, expansion and range, never the subtree.

- `Observation.Subscription Tree.observe(Consumer<Tree.Change> listener)`

Payload components in declaration order

- `Tree.Change(Tree source, Observation.Target target, Kind kind, State before, State after, Observation.Cause cause)`
- `Tree.State(String id, boolean expanded, ScrollBar.Range range)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveTree {
    static void observeTree(Tree source, Consumer<Tree.Change> listener, Runnable operation) {
        try (var subscription = source.observe(listener)) {
            operation.run();
        }
    }
}
```

## File picker

Registration does not replay the constructor request. Backspace, an eligible parent click and Enter on the settled parent row use the same parent load. A directory load reports REQUESTED. Current adoption reports RESOLVED or FAILED, followed by changed LISTING and HIGHLIGHT. A successful file callback reports SELECTED, even on repeated acceptance. A thrown callback reports ACCEPT_FAILED and propagates. Scope loss or disposal suppresses stale delivery. The viewport includes the local parent when present and excludes the header. The parent has a null highlight key and only navigates. A request that replaces a pending read can leave LISTING unchanged. Only opaque keys are included. Keep keys private and never infer paths from them.

- `Observation.Subscription FilePicker.observe(Consumer<FilePicker.Change> listener)`
- `Observation.Subscription FilePicker.observeListing(Consumer<FilePicker.ListingChange> listener)`
- `Observation.Subscription FilePicker.observeViewport(Consumer<Observation.ListViewportChange> listener)`

Both list and [progressive](widgets/file.md#progressive-listings) sources use these registrations. A progressive source reports `PROGRESS` when the owner admits new entries during discovery. The first batch can change `LOADING` to `PARTIAL`. Further arrivals can leave the status and highlighted key unchanged. Read the current retained count with `discovered()`. The viewport reports the count including the parent after layout. Several arrivals can share a single viewport change. Animation and passive queries are silent.

The worker's `DirectorySource.enumerate` callback publishes entries to the picker. Application observers run on the owner thread. A change contains the original cause and the request generation. Close either subscription on that thread to stop future deliveries. Registration does not fetch entries or replay prior states. Membership is captured for each event. Nested mutations queue behind the current delivery and runtime listener failures are isolated. Detachment retires both channels.

Replacing a pending request emits `SUPERSEDED` for the previous generation before `REQUESTED` for the new one. Explicit cancellation changes the pending status to `CANCELLED` and emits `LISTING`. A changed highlight follows the status notification. The private document chooser forwards picker milestones through [DocumentFiles.observePicker](listeners-documents.md). The activity indicator uses the existing animation schedule and produces no separate semantic event for each frame.

The listing channel reports the effective count, filter presence, typed order and presentation. It shares the owner’s existing delivery and retirement rules. PAGE denotes adoption of a requested page. SORT and FILTER identify the requested change. PRESENTATION switches layouts. No callback contains a path, filter value or decoded row. Use the viewport channel for the exposed range.

Payload components in declaration order

- `FilePicker.ListingChange(FilePicker source, Observation.Target target, Kind kind, Listing before, Listing after, Cause cause)`
- `FilePicker.Listing(long generation, Presentation presentation, Column column, boolean descending, boolean filtered, int found, int visible, int sorted, int pages, Status status)`
- `FilePicker.Change(FilePicker source, Observation.Target target, Kind kind, State before, State after, Cause cause)`
- `FilePicker.State(String directory, long generation, Status status, String highlighted, String committed, String committedDirectory)`
- `Observation.ListViewportChange(Observation.Target target, Observation.ListViewport before, Observation.ListViewport after, Observation.Cause cause)`
- `Observation.ListViewport(int first, int capacity, int count)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveFile {
    static void observeFilePicker(FilePicker source, Consumer<FilePicker.Change> listener,
                                  java.util.function.IntConsumer progress, Runnable operation) {
        try (var subscription = source.observe(listener);
             var listing = source.observeListing(change -> {
                 if (change.kind() == FilePicker.Kind.PROGRESS) {
                     progress.accept(change.after().found());
                 }
             })) {
            operation.run();
        }
    }
}
```

## Virtual collections and shared keys

Virtual compares the retained position and page metadata without loading pages. SCOPE redacts the old position. An explicit navigation action precedes changed VIEWPORT, ACTIVE_ENTRY and SELECTION, then PAGE and any seek outcome. A shared key change is reported once by Selection before the associated view changes. Each view also reports an indexed seek request, resolution or failure where supported. Tree changes distinguish DESCENDED from ASCENDED. A table reports COLUMNS. Thumb capture reports DRAG_STARTED, DRAG_FINISHED or DRAG_CANCELLED. Clear or scope retirement can remove the key. Retired results cannot disclose prior keys. Position includes the level, query revision, range, active and selected keys and targetability. Indexed sources use offsets. Cursor sources use opaque anchors. PAGE describes retained metadata, not row contents. Never log keys or use stale entries as mutation targets.

- `Observation.Subscription Virtual.observe(Consumer<Virtual.Change> listener)`
- `Observation.Subscription Virtual.Selection.observe(Consumer<Virtual.Selection.Change> listener)`

Payload components in declaration order

- `Virtual.Change(Virtual source, Observation.Target target, Kind kind, Position before, Position after, PageState oldPage, PageState newPage, Cause cause)`
- `Virtual.Position(Mode mode, long scope, long queryRevision, String parent, int depth, OptionalLong offset, Anchor anchor, int row, int rows, int width, String activeKey, String selectedKey, boolean canTarget, PageState page, Columns columns, boolean blocked)`
- `Virtual.PageState(long generation, OptionalLong offset, Anchor anchor, OptionalLong total, Resources.State state, boolean stale, Resources.Problem problem, int count, boolean previous, boolean next)`
- `Virtual.Selection.Change(Selection source, String before, String after, long scope, boolean retired, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveVirtual {
    static void observeVirtual(Virtual source, Consumer<Virtual.Change> listener, Runnable operation) {
        try (var subscription = source.observe(listener)) {
            operation.run();
        }
    }

    static void observeSelection(Virtual.Selection source, Consumer<Virtual.Selection.Change> listener, Runnable operation) {
        try (var subscription = source.observe(listener)) {
            operation.run();
        }
    }
}
```
