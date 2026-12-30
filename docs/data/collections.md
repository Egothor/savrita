# Page sources and virtual collections

Use `Virtual` for a collection whose size makes loading every row impractical. A virtual view requests pages when it receives a usable allocation. Measurement and painting use existing state. The first row is a status header, so a one-row allocation has no room for data.

## Implement an indexed source

This adapter exposes a fixed set of ten million records without constructing a ten-million-element list. It supports the single query `all` and uses stable record keys.

```java
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.PageSource;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;

final class Records implements PageSource {
    private static final long COUNT = 10_000_000;

    @Override
    public Capabilities capabilities() {
        return new Capabilities(true, true, false, false, false, true);
    }

    @Override
    public Work<Page> load(Request request, Context context) throws Failure {
        if (!"all".equals(request.query()) || request.parent() != null
                || request.cursor() != null || request.offset() > COUNT) {
            throw new Failure(Resources.Problem.INVALID_REQUEST);
        }
        int size = (int) Math.min(request.limit(), COUNT - request.offset());
        List<Entry> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            if (context.cancelled()) {
                throw new Failure(Resources.Problem.CANCELLED);
            }
            long number = request.offset() + i;
            String key = "R" + number;
            rows.add(new Entry(key, List.of(key, "Item " + number)));
        }
        Page page = new Page(rows, OptionalLong.of(COUNT), null, null);
        return Source.Work.direct(CompletableFuture.completedFuture(page));
    }
}
```

Attach a table to a session's view tree using the same controller that runs its event loop. The two widths below are in terminal cells.

```java
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Virtual;

Virtual.Selection selection = new Virtual.Selection(data);
Virtual table = new Virtual(data, new Records(), "all", selection,
        Virtual.Mode.TABLE, 12, 14);
Node pane = Node.leaf("table", table);
```

Once visible, the table can seek directly to offset 9,999,993. A request at that exact offset with a limit of 16 returns seven rows. The view itself aligns indexed requests to 16-row boundaries, so it requests the page starting at 9,999,984 and displays the requested suffix.

## Inspect the last seven rows

Save the adapter above as `Records.java`. Save the following class beside it as `Browse.java`. Both files use the unnamed package for this standalone exercise. The driver presents the initial page, jumps near the end and selects the first visible record. It checks the key and the number of retained pages before exporting the frame.

```java
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Virtual;

public final class Browse {
    public static void main(String[] args) {
        var data = new Resources("warehouse-04");
        var selection = new Virtual.Selection(data);
        var table = new Virtual(data, new Records(), "all", selection,
                Virtual.Mode.TABLE, 12, 14);
        var root = new Root(Node.leaf("table", table), "table", 32, 4,
                new Theme("""
                        :root { color: white; background-color: #10243b }
                        .record:focus { color: black; background-color: #71edcd }
                        """));
        var profile = new Screen.Profile(40, 9, false, Palette.RGB);
        try (var driver = new Automation(profile, data, root, Automation.Capture.INTERNAL)) {
            if (!driver.settle(2000) || !table.seek(9_999_993) || !driver.settle(2000)) {
                throw new AssertionError("Page unavailable");
            }
            driver.send(new Screen.Input(Screen.Key.ENTER));
            if (!"R9999993".equals(selection.key()) || data.pageMetrics().retained() > 6) {
                throw new AssertionError("Unexpected selection or page count");
            }
            System.out.print(driver.screenshot());
        }
    }
}
```

In the application directory from [development checkout](../development-build.md), run these commands with the core JAR in `libs/`.

```sh
javac --release 25 -cp 'libs/*' -d classes Records.java Browse.java
java -cp 'classes:libs/*' Browse > browse.svg
```

![The virtual table shows the final seven records and focuses R9999993](../assets/screens/parts/browse.webp)

The header shows the zero-based focus offset followed by the total record count. The `>` marks focus and the `*` marks selection. The final row is **R9999999**. The first page supplies the total and the last page supplies the visible records.

## Describe capabilities and payloads

The six booleans in `PageSource.Capabilities` remain stable for the life of the source.

| Component | Commitment |
| --- | --- |
| `indexed` | Accept absolute, zero-based row offsets. Otherwise use cursor navigation. |
| `knownTotal` | Supply an exact total on every response. |
| `previous` | Support reverse cursor navigation. |
| `filter`, `sort` | Accept application-defined filters and ordering in the query. |
| `consistent` | Keep rows and totals stable within the same scope, query and parent. |

| Record | Bounds and interpretation |
| --- | --- |
| `Request(query, parent, offset, cursor, limit)` | Query up to 128 UTF-16 units. Parent key and cursor are nullable, otherwise 1–128 units. Offset is nonnegative and must leave room for the limit. Limit is 1–16. |
| `Entry(key, cells)` | Stable key of 1–128 UTF-16 units. One to eight non-null strings, each up to 256 units. |
| `Page(entries, total, next, previous)` | Up to 16 rows, an `OptionalLong` total and nullable continuations of 1–128 UTF-16 units. |

The records copy the supplied lists. Keep keys stable across sorting and filtering. Treat continuation tokens as opaque. A diagnostic may show the page size or position while keeping tokens and row contents private.

## Choose a navigation model

For indexed navigation, send a null cursor and return null continuations. With a known total, the response must contain exactly the smaller of the requested limit and the remaining row count. Without a total, a short page establishes a forward boundary without establishing an exact count.

For cursor navigation, set the offset to zero. Start with a null cursor and request only tokens returned by the source. A null next or previous token means that direction is unavailable. A cursor page can be short. A forward token requires at least one row. The first page cannot advertise a previous token.

The controller rejects duplicate keys, inconsistent totals, oversized responses and invalid continuations as `INVALID_RESPONSE`. For a consistent source it also checks retained peer pages with the same query and parent. Overlapping indexed rows must agree on keys and positions. Cursor pages must not repeat keys across retained peers.

## Manage the page budget

The controller shares page data when two leases use the same source instance and equal requests. Each caller closes its own lease. The final close releases the page and abandons outstanding demand. An abandoned dispatch can keep its reservation until local work stops.

`data.page(source, request)` returns null when the reservation budget is exhausted or an earlier dispatch for the same demand is still outstanding. Otherwise inspect `lease.snapshot()`, look up a key with `lease.index(key)` and close the lease when finished. An index of `-1` means the row is unavailable.

If acquisition returns null, remember `data.capacity()` and retry after that generation changes. Release pages that no longer serve a visible view. A full dispatch queue can instead yield a lease with state `FAILED` and problem `BUSY`. Keep that lease and call `reload()` when a dispatch slot becomes available. Avoid polling in a tight loop on the UI thread.

After `lease.close()`, `index(key)` returns `-1`, both reload variants return false and `snapshot()` throws `IllegalStateException`. Acquire a new lease to resume reading.

Six reservations cover the entire session, including retained pages, extra refresh buffers and abandoned page work. `lease.reload()` keeps the prior value if capacity permits. `lease.reload(true)` allows the old value to be discarded when there is no spare buffer. A false result means no reload started.

An indexed view initially samples one page, then requests enough pages for the viewport within the budget. A cursor view requests one page at a time. Hidden views release demand on update. When a blocked view observes a changed capacity generation, it can request pages again.

Use `data.pageMetrics()` to inspect reservations, retained pages, rows, stale pages, active and pending jobs, successful admissions, validated entries and cross-page comparisons. `view.demands()` counts demand reconciliations and `view.visits()` counts row visits during painting. A large total alone should not increase the number of retained pages.

## Navigate and select

| Mode | Display and navigation |
| --- | --- |
| `LIST` | Shows the first cell of each row. Use indexed or cursor paging. |
| `TABLE` | Accepts one to eight column widths of 1–256 cells. Use indexed navigation for direct jumps. |
| `TREE` | Shows one sibling group at a time. Expansion uses the focused key as the next parent. Collapse restores the saved parent position. |

Use Up and Down to move, Enter to select, Page Up and Page Down to page, and Backspace to retry a failed page. Left and Right navigate pages in a list or table and collapse or expand a tree. Home and End require an indexed list or table. End also requires a known, reachable total.

The view keeps up to eight saved tree levels and rejects cycles through the current ancestor path. It tracks up to 16 recent cursor positions to avoid repeatedly following a forward continuation. Use `canNext()`, `canPrevious()`, `canSeek()` and `canEnd()` to enable commands. A successful navigation call means the move was accepted. Data may still be loading.

Share one `Virtual.Selection` across related views on the same controller. Its key can survive a query change or a view closing. Clear it explicitly when a filter excludes the record or deletion is confirmed. A scope change invalidates it automatically.

`selected()` returns the visible entry or null when the key is unresolved. `canTarget()` also requires a ready page. A retained stale row can remain visible during a refresh. Use the [guarded mutation](mutations.md) contract before submitting a write.

## Observing navigation and commitments

Subscribe on the controller owner thread. A presentation consumer can update contextual help and availability directly from the immutable state.

```java
var commitment = selection.observe(change -> updateSelection(change.after()));
var viewport = table.observe(change -> {
    var position = change.after();
    updateHelp(position.activeKey(), position.selectedKey(), position.canTarget());
});
```

`updateSelection` and `updateHelp` are application callbacks. Close both subscriptions with their consumer. View closure retires its own observers. The model subscription can outlive an individual view. Close it before closing the controller. Registration has no initial replay. Read `selection.key()` and `table.position()` for initial state. Identical registrations share one subscription. Delivery uses registration order, snapshots membership for each change and queues reentrant mutations. Failures are isolated and reported by exception class. Listeners cannot consume input.

The model publishes one key transition for all sharing views. Each view publishes its own `SELECTION` change alongside other state transitions. Repeating the current selection or clearing an empty selection emits no change. Authorization loss immediately invalidates access to the key. The next collection update adopts the scope and emits `SCOPE`. A lost selection is reported with `retired()` and no former key. On an authorization transition the previous view snapshot is also redacted.

`Virtual.Change` supplies the source, attached node identity, cause, kind and before and after positions. Positions carry at most the highlighted key, selected key, parent identity, column metadata and one focused page's status. They contain no display rows, query text or raw cursor tokens. The offset is the first indexed row. Cursor views supply an opaque anchor instead. The highlight is relative to the viewport. The total is available only when supplied by the source. `canTarget()` requires a fresh visible committed record, including when a different row is highlighted.

Navigation milestones precede viewport and active entry differences. `PAGE` adds old and new metadata for one retained page, including its session-local request generation. Sharing leases see the same generation. `Resources.Read.generation()` identifies the current generation within one scalar read. `PageLease.generation()` identifies a request across page release and reacquisition. A retained page can show stale records while loading or after a failure. The success or failure is adopted during update. A query replacement, discarded lease or superseding generation retires pending outcomes.

A changed indexed seek reports `SEEK_REQUESTED` before `SEEK_RESOLVED` or `SEEK_FAILED`. An already retained result can resolve immediately. Movement away from the requested position retires the pending outcome. Rejected operations have no success notification. Accepted refresh and retry operations report `REFRESH` and `RETRY` before page outcomes. Capturing a thumb emits `DRAG_STARTED` followed by `DRAG_FINISHED` or `DRAG_CANCELLED`. Cancellation preserves positions already applied.

Observation reads only retained metadata and the existing per-page key index. It does not retrieve pages, walk a collection or deliver notifications during painting.

Keep related views in one Root when relying on a common delivery order. The shared selection belongs to the controller. Separate roots have independent delivery guards and no cross-root ordering guarantee.

## States, listeners and transitions

Use the view for navigation and page events, and the shared selection for committed keys. The data source owns the asynchronous read. A new generation can retire pending work. A late page cannot restore an old selection.

**Registration** `Virtual.observe`, `Virtual.Selection.observe`. See the exact signatures, event fields and Java examples in [Virtual collections and shared keys](../listeners-collections.md#virtual-collections-and-shared-keys). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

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

### Track capture

```mermaid
stateDiagram-v2
    Idle --> Captured : press visible thumb / DRAG_STARTED
    Captured --> Idle : release including outside / DRAG_FINISHED
    Captured --> Idle : capture loss / DRAG_CANCELLED
```

A thumb requires an active, scrollable track. A drag can change the viewport without changing the committed key. A same-position seek is silent. Refresh and retry require a started read. A changed query can reset the viewport without clearing the shared key. Page notifications compare retained metadata. A stale snapshot can accompany loading or failure. A retained entry can still be selected. Only a fresh target permits a guarded write. Stale data never authorizes a target.
