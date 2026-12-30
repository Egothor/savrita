# Virtual list

![Virtual list in the Modern Dark widget gallery](../assets/screens/parts/virtualList.webp)

Use `Virtual.Mode.LIST` to display the first cell of each entry. Create the view on the owner thread and use the same controller in the timed session. The source runs on a worker thread.

## Build a viewport

```java
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.LongStream;
import org.egothor.savrita.data.*;
import org.egothor.savrita.ui.*;
import org.egothor.savrita.style.Theme;

Resources data = new Resources("reports");
PageSource source = new PageSource() {
    @Override
    public Capabilities capabilities() {
        return new Capabilities(true, true, false, false, false, true);
    }

    @Override
    public Source.Work<Page> load(Request request, Source.Context context) {
        long total = 1_000_000L;
        long start = request.offset();
        long end = Math.min(total, start + request.limit());
        List<Entry> entries = LongStream.range(start, end)
                .mapToObj(i -> new Entry("report-" + i,
                        List.of("Report " + i, "Operations", "Ready")))
                .toList();
        Page page = new Page(entries, OptionalLong.of(total), null, null);
        return Source.Work.direct(CompletableFuture.completedFuture(page));
    }
};
Virtual.Selection selected = new Virtual.Selection(data);
Virtual view = new Virtual(data, source, "all", selected, Virtual.Mode.LIST);
Node pane = Node.leaf("reports", view);
Root root = new Root(pane, "reports", 32, 4, new Theme(""));
```

The query may be empty and is limited to 128 UTF-16 units. Use the same `Resources` instance for the view and selection. Construct a fresh view for each leaf. Omit column widths.

Reserve one header row. The first allocation with room for data starts demand. A zero width or zero body height releases the page leases. A width of at least four cells and at least three body rows enables the right-edge track. The header reports the zero-based indexed position or cursor navigation, the total when available, and loading or failure state. Opaque cursor tokens stay out of the display.

Modern layouts use amber for the highlighted row, green for the committed key, a focus marker and a minus sign for disabled rows. A check identifies the committed key even in mono. The header uses `tableHeader` and the track uses `scrollTrack` and `scrollThumb`. A short result that fits the viewport hides the modern track. Cursor tracks show movement within the current page. Legacy retains its `>`, `*`, `columnHeader`, `track` and `thumb` appearance. The `~` marks retained stale rows in every mode.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Virtual(data, source, query, selected, Mode.LIST)` | All arguments required. Omit widths. Nonempty widths fail. A different selection controller raises IllegalArgumentException. |
| `PageSource.capabilities()` | Declare indexed or cursor access, known total, previous, filter, sort and consistency support. The example uses indexed access with a consistent known total. |
| `query(String)`, `refresh()`, `retry()` | The initial query has no default. Replace with 0–128 UTF-16 units. Refresh active pages or retry a focused failure. |
| `Virtual.Selection(data)`, `key()`, `clear()` | Shared key initially null. Clear it explicitly. Closing the view releases only its own leases. |
| `position()`, `selected()`, `canTarget()` | Read-only metadata, resolved entry and freshness. A visible stale entry may still be selected. Require a fresh target before writing. |
| `columns(Columns)` | Table only. Calling it here raises IllegalStateException. |

Use a direct view in a timed session. The source owns data and ordering. The view handles navigation and bounded caching. Indexed seeking requires a visible, active view and a reachable offset. Cursor navigation retains at most 16 history entries.

## Page contract

The view requests pages of 16 entries. Each entry has a stable key of 1–128 UTF-16 units and 1–8 cells of at most 256 units each. A page may be empty. Keys must be unique within it. An indexed source with a known total must fill each page until the final partial page. A cursor source may return a short page even with a known total. Use null continuation tokens for indexed sources. Cursor sources return opaque continuation tokens and use offset zero. See [page sources](../data/collections.md) for capability settings and validation.

Six page reservations cover the controller. An indexed view can demand up to six pages. A cursor view requests one page. If capacity runs out, the header shows a window limit and the view retries when capacity changes.

## Navigation

The sample returns three cells per entry. Only the report name appears. After layout, call `view.seek(42)` and wait for the page to load. Press Enter to select Report 42. A [virtual table](virtual-table.md) can display the other cells.

| Input | Effect |
| --- | --- |
| Up, Down or wheel | Move one row, crossing page boundaries where available |
| Home, End | Seek the first row or the final viewport on an indexed source. End requires a known, reachable total. |
| Page Up, Page Down | Move to the previous or next page |
| Left, Right | Move to the preceding or following page. |
| Enter | Commit the focused row's stable key |
| Backspace | Retry the focused failed page |
| Click | Select a visible row, including a retained stale row |
| Track | Use the end arrows for one-row movement. A track click seeks when the indexed end is available and otherwise pages. Drag the thumb to move through the collection. |

Use `seek(offset)`, `end()`, `previous()`, `next()`, `select()` and `retry()` to attempt the corresponding operation. Each returns whether the operation was accepted. Use `canSeek()`, `canEnd()`, `canPrevious()` and `canNext()` for command availability. Cursor sources cannot seek by index. With the indexed example, `seek(42)` places row 42 first without loading the preceding pages. `expand()` and `collapse()` are tree-only operations.

## Selection, refresh and diagnostics

The cursor determines which row Enter selects. The shared `Virtual.Selection` holds the selected key independently of the cursor. `selected.key()` returns the key or `null`. `selected.clear()` clears it for every sharing view. A change of authorization scope invalidates the old key.

`view.selected()` resolves the key against the visible rows and returns an entry or `null`. When the desired row is visible and fresh, `view.canTarget()` is true. Use that predicate for an operation that needs a fresh target. `view.target("save")` captures the current key and operation identity in a guarded `Resources.Target` or returns `null` for an unresolved selection. The operation ID is 1–128 UTF-16 units.

- `query(text)` resets navigation and page demand when the query changes. The stable selection survives until cleared or invalidated by a scope change.
- `refresh()` reloads the active viewport. A same-query snapshot can remain visible as stale while replacement work runs. A stale selection cannot satisfy `canTarget()`.
- `status()` returns the header text. `demands()` counts demand reconciliations and `visits()` counts row visits during painting. `data.pageMetrics()` reports controller-wide page usage.
- `close()` releases the view's leases and navigation state. The owning tree calls it when the view is removed or the session ends.

See [observing navigation and commitments](../data/collections.md#observing-navigation-and-commitments) for the shared observer contract.

Pass the root and the same controller to the driver or timed session. The [indexed table exercise](../data/collections.md#inspect-the-last-seven-rows) shows the complete setup and cleanup.

Place the direct control in a generated region with [`@Part` and the region companion](table.md#generated-region). The control retains the same ownership and listeners.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Virtual.html">Virtual</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Virtual.Selection.html">Virtual.Selection</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## Observe the view and selection

Register before the first session turn. The first page adoption reports PAGE. Enter on a fresh row changes the shared key before the view reports SELECTION. Repeating the same selection is silent.

```java
Observation.Subscription changes = view.observe(change ->
        System.out.println(change.kind()));
Observation.Subscription keys = selected.observe(change ->
        System.out.println(change.retired() ? "Retired" : "Selection changed"));
```

Close `keys` explicitly when the shared model is no longer needed. Close `changes` to stop early or let the owner retire it when detaching the view.

## States, listeners and transitions

A list uses one highlighted entry and one committed key. An indexed source can seek. A cursor source navigates via its anchors. Observe active entry, viewport, shared selection, page, query, refresh, retry and scope separately. Staleness is a flag on a page. An unavailable or stale result cannot authorize a write. The view reports thumb capture only when a track is available.

`Virtual.Change(source, target, kind, before, after, oldPage, newPage, cause)` carries position and page metadata. An explicit action precedes changes to viewport, active entry and selection, then page and seek outcome. A changed indexed seek reports SEEK_REQUESTED then its current outcome. `Virtual.Selection.Change(source, before, after, scope, retired, cause)` reports the shared key once. Scope retirement redacts old identities. Neither channel initiates reads.

**Registration** `Virtual.observe`, `Virtual.Selection.observe`. See the exact signatures, event fields and Java examples in [Virtual collections and shared keys](../listeners-collections.md#virtual-collections-and-shared-keys). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Idle --> Loading : allocate retained slot / PAGE if metadata changes
    Loading --> Ready : adopt current page / PAGE
    Ready --> Loading : refresh accepted / REFRESH then changed PAGE
    Loading --> Failed : current service failure / PAGE
    Failed --> Loading : retry focused failed page / RETRY then changed PAGE
    Loading --> Retired : release slot / suppress late result
    Ready --> Retired : reconcile new scope / SCOPE with redacted prior
    Loading --> Loading : retain previous snapshot / stale flag on PAGE
    Failed --> Loading : refresh active view / REFRESH then changed PAGE
    Ready --> Loading : change query with visible view / QUERY then changed PAGE
```

```mermaid
stateDiagram-v2
    Unselected --> Selected : commit visible key including retained stale / Selection change
    Selected --> Selected : commit different key / Selection change
    Selected --> Unselected : clear / Selection change
    Selected --> Unselected : adopt new scope / redacted Selection change
```

```mermaid
stateDiagram-v2
    Current --> Requested : valid changed indexed seek / SEEK_REQUESTED
    Requested --> Current : current page has entry / SEEK_RESOLVED
    Requested --> Unavailable : current page fails or lacks entry / SEEK_FAILED
    Requested --> Retired : target or generation lost / no outcome
```

### Track capture

```mermaid
stateDiagram-v2
    Idle --> Captured : press visible thumb / DRAG_STARTED
    Captured --> Idle : release including outside / DRAG_FINISHED
    Captured --> Idle : capture loss / DRAG_CANCELLED
```

A thumb requires an active, scrollable track. A drag can change the viewport without changing the committed key. A same-position seek is silent. Refresh and retry require a started read. A changed query can reset the viewport without clearing the shared key. Page notifications compare retained metadata. A stale snapshot can accompany loading or failure. A retained entry can still be selected. Only a fresh target permits a guarded write. Stale data never authorizes a target.
