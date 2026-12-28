# Virtual tree

![Virtual tree in the widget gallery](../assets/screens/parts/virtualTree.webp)

Use `Virtual.Mode.TREE` to display the first cell of each sibling at the current depth. Create the view on the owner thread and use the same controller in the timed session. The source runs on a worker thread.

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
        long total = request.parent() == null ? 3 : request.parent().length() == 6 ? 2 : 0;
        long start = request.offset();
        long end = Math.min(total, start + request.limit());
        List<Entry> entries = LongStream.range(start, end)
                .mapToObj(i -> new Entry((request.parent() == null ? "root" : request.parent()) + "-" + i,
                        List.of("Report " + i, "Operations", "Ready")))
                .toList();
        Page page = new Page(entries, OptionalLong.of(total), null, null);
        return Source.Work.direct(CompletableFuture.completedFuture(page));
    }
};
Virtual.Selection selected = new Virtual.Selection(data);
Virtual view = new Virtual(data, source, "all", selected, Virtual.Mode.TREE);
Node pane = Node.leaf("reports", view);
Root root = new Root(pane, "reports", 32, 4, new Theme(""));
```

The query may be empty and is limited to 128 UTF-16 units. Use the same `Resources` instance for the view and selection. Construct a fresh view for each leaf. Omit column widths.

The tree source receives the current parent key. Start at the root with a null parent. Expanding saves the previous viewport and enters the selected branch. The maximum depth is eight descents. The view refuses cycles along the current path. A [local Tree](tree.md) retains visible ancestors in the same outline.

Reserve one header row. The first allocation with room for data starts demand. A zero width or zero body height releases the page leases. A width of at least four cells and at least three body rows enables the right-edge track. The header reports the zero-based indexed position or cursor navigation, the total when available, tree depth and loading or failure state. Opaque cursor tokens stay out of the display.

A leading `>` identifies the focused row, `*` marks the selected key and `~` identifies stale data. The `record` style uses focus or selected state. The header uses `columnHeader` and `columnHeader:focus`. The scrollbar uses `track` and `thumb`. The arrow cells show ▲ and ▼, or ^ and v in ASCII.

## Page contract

The view requests pages of 16 entries. Each entry has a stable key of 1–128 UTF-16 units and 1–8 cells of at most 256 units each. A page may be empty. Keys must be unique within it. An indexed source with a known total must fill each page until the final partial page. A cursor source may return a short page even with a known total. Use null continuation tokens for indexed sources. Cursor sources return opaque continuation tokens and use offset zero. See [page sources](../data/collections.md) for capability settings and validation.

Six page reservations cover the controller. An indexed view can demand up to six pages. A cursor view requests one page. If capacity runs out, the header shows a window limit and the view retries when capacity changes.

## Navigation

The sample has three roots, each with two children. Press Right to enter a root and inspect its children. The header changes from **Depth 0** to **Depth 1**. Press Left to restore the previous viewport. The fixture returns an empty page below each child. A production source should use a parent index instead of inferring depth from key length.

| Input | Effect |
| --- | --- |
| Up, Down or wheel | Move one row, crossing page boundaries where available |
| Home, End | No absolute jump in tree mode. |
| Page Up, Page Down | Move to the previous or next page |
| Left, Right | Return to the parent or descend into a branch. |
| Enter | Commit the focused row's stable key |
| Backspace | Retry the focused failed page |
| Click | Select a visible row, including a retained stale row, or descend through the leading tree marker |
| Track | Use the end arrows for one-row movement. Click the track to page through siblings. In an indexed tree the thumb cannot jump directly to an offset. In a cursor tree, dragging moves by rows. |

Use `expand()` and `collapse()` to navigate the tree. `next()` and `previous()` page through siblings. `select()` commits the focused key and `retry()` retries a failed page. These methods return whether the operation was accepted. Use `canNext()` and `canPrevious()` for command availability. In tree mode `canSeek()`, `canEnd()`, `seek(offset)` and `end()` return false, even for an indexed source.

## Selection, refresh and diagnostics

The cursor determines which row Enter selects. The shared `Virtual.Selection` holds the selected key independently of the cursor. `selected.key()` returns the key or `null`. `selected.clear()` clears it for every sharing view. A change of authorization scope invalidates the old key.

`view.selected()` resolves the key against the visible rows and returns an entry or `null`. When the desired row is visible and fresh, `view.canTarget()` is true. Use that predicate for an operation that needs a fresh target. `view.target("save")` captures the current key and operation identity in a guarded `Resources.Target` or returns `null` for an unresolved selection. The operation ID is 1–128 UTF-16 units.

- `query(text)` resets navigation and page demand when the query changes. The stable selection survives until cleared or invalidated by a scope change.
- `refresh()` reloads the active viewport. A same-query snapshot can remain visible as stale while replacement work runs. A stale selection cannot satisfy `canTarget()`.
- `status()` returns the header text. `demands()` counts demand reconciliations and `visits()` counts row visits during painting. `data.pageMetrics()` reports controller-wide page usage.
- `close()` releases the view's leases and navigation state. The owning tree calls it when the view is removed or the session ends.

Pass the root and the same controller to the driver or timed session. The [indexed table exercise](../data/collections.md#inspect-the-last-seven-rows) shows the complete setup and cleanup.
