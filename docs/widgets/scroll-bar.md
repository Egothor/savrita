# Scroll bar

![Scroll bar in the widget gallery](../assets/screens/parts/tree.webp)

```java
import java.util.*;
import org.egothor.savrita.ui.*;

Tree reports = new Tree(List.of(
        new Tree.Item("reports", "Reports", List.of(
                new Tree.Item("daily", "Daily", List.of()),
                new Tree.Item("weekly", "Weekly", List.of())))));
reports.expand(true);
ScrollBar track = new ScrollBar(ScrollBar.Axis.VERTICAL, reports.scrollModel());
Node outline = Node.columns("outline",
        Node.leaf("tree", reports),
        Node.leaf("treeTrack", track).size(1, 1, 0));
```

## Scroll model

| Setting | Contract |
| --- | --- |
| `ScrollBar(Axis axis, Model model)` | Required non-null axis and live model. Null raises `NullPointerException`. |
| `Range(int total, int page, int position)` | Nonnegative counts and a position no greater than `maximum()`. Invalid values raise `IllegalArgumentException`. |
| `range()`, `Model.position(int position)` | Read model snapshot or set a valid item index. The model owns invalidation. |
| `presentation(Style style, boolean conceal)` | Modern default LINE and true. Choose LINE, BLOCK or LEGACY. A change cancels an active drag and invalidates the track. |

Use the [layout setup](../layout.md#run-a-layout-example) with `outline`, fallback `tree` and height two. For a horizontal track use `Axis.HORIZONTAL` and `Node.rows` with the same one-cell size for the final row. Use direct construction for the linked model. An [annotated region](../annotations/composition.md) can retain the result as a part.

`new ScrollBar(axis, model)` accepts `Axis.VERTICAL` or `Axis.HORIZONTAL`. Reserve one column for a vertical track or one row for a horizontal track. The model supplies `range()` and accepts `position(int)`. A `ScrollBar.Range(total, page, position)` uses nonnegative counts and a zero-based first visible item. The maximum is zero for an empty viewport and otherwise `max(0, total - page)`. A page can exceed the content length.

A bar receives focus only when the range permits movement. Up and Left step back. Down and Right step forward. Home and End select the bounds. Page Up and Page Down move by the page count. Clicking outside the thumb seeks along the track. Pressing the thumb preserves the grab point during dragging. Scrolling the bar changes the viewport independently of the tree's selected item.

The track belongs to the [tree](tree.md) in this example. Reduce the outline height to two rows and press End on the track. The final two items become visible while Reports stays selected.

## Read and style the track

A fully visible range has no thumb or active direction. The bar retains its allocation. At either bound the corresponding endpoint is blank. When scrolling is available the thumb length is the track length multiplied by the page size and divided by the total, rounded down to at least one cell. The start position is proportional to the available travel, rounded to the nearest cell. For a ten-cell track with a page of 20 out of 100, a position of 40 puts a two-cell thumb halfway along its travel.

Legacy Unicode uses `░` for the track, `●` for the thumb start and `▒` for the rest. ASCII uses dots and hash marks. Use `.track` for the whole bar's background and `.thumb` or `.thumb:focus` for the handle's foreground. A separate bar seeks along its model. A [scroll panel](scroll-vertical.md) pages when clicked outside the thumb.

## Modern tracks and observers

In Retro, open Settings and choose Access. Drag the horizontal thumb to read the second notice. The dark blue track stays continuous as focus moves to the policy panel.

=== "Initial"

    ![Retro Access panel with the scrollbar at its initial position](../assets/screens/parts/access-initial-retro.webp)

=== "After dragging"

    ![Retro Access panel with the thumb moved to the right](../assets/screens/parts/access-scrolled-retro.webp)

The same fill covers the rail, endpoints and thumb. The thumb uses its own glyph and foreground. Focus can change that foreground. A separate thumb background or reverse video would break the continuous track. The renderer keeps the track fill even when an application requests either effect. Modern selectors add `.scrollTrack` and `.scrollThumb` to the corresponding roles. These rules also apply to embedded tracks in fields, scroll regions and virtual views.

Modern tracks reserve one endpoint per side when at least four cells fit. The remaining span determines the thumb. Endpoints step one item. The default line style uses thin rules and a heavy thumb. Use `track.presentation(ScrollBar.Style.BLOCK, true)` for blocks or `Style.LEGACY` for the original marks. Concealing a redundant track preserves its allocation so layout remains stable.

Observe a shared model once with `reports.scrollModel().observeRange(listener)`. This adapter delegates to the tree and reports the previous and actual new range, including changes made outside either linked bar. It does not own another offset. `track.observe(listener)` reports actual capture milestones. For an ordinary third-party model it also reports confirmed changes made through that bar, using the resulting range after the setter. External model mutations require the model's own notification mechanism. A cursor source cannot supply this finite range.

Subscriptions have no initial replay. Read `track.range()` for an initial snapshot. Close registrations on the UI thread when finished. Widget detachment retires its observers. Observers receive immutable snapshots in registration order. Reentrant changes queue behind the current event. Exceptions are isolated and reported by class. No transition consumes input.

## States, listeners and transitions

After allocation, observe the linked model and move to its end. The first movement prints the new position. A repeated End at the limit is silent.

```java
try (Observation.Subscription changes = reports.scrollModel().observeRange(event ->
        System.out.println(event.after().position()))) {
    root.focus("treeTrack");
    root.handle(new org.egothor.savrita.terminal.Screen.Input(
            org.egothor.savrita.terminal.Screen.Key.END));
}
```

`ScrollBar.RangeChange(before, after, cause, target)` carries model snapshots. `ScrollBar.Change(target, axis, kind, before, after, cause)` carries the bar gesture or confirmed plain-model movement. See <a href="../../javadoc/core/org/egothor/savrita/ui/ScrollBar.html#observe(java.util.function.Consumer)">ScrollBar.observe</a> and <a href="../../javadoc/core/org/egothor/savrita/ui/ScrollBar.ObservableModel.html#observeRange(java.util.function.Consumer)">ObservableModel.observeRange</a>.

The model owns position. The bar owns capture and reads the confirmed range. Movement through a plain model and changes on an observable model have different notification paths. Track style and concealment are presentation choices.

**Registration** `ScrollBar.observe`, `ScrollBar.ObservableModel.observeRange`. See the exact signatures, event fields and Java examples in [Scroll bars and linked models](../listeners-displays.md#scroll-bars-and-linked-models). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    AtStart --> Scrolled : plain model move or seek changes position / RANGE
    Scrolled --> AtStart : plain model Home changes position / RANGE
    AtStart --> Scrolled : linked model changes position / model RangeChange only
    Scrolled --> AtStart : linked model resets position / model RangeChange only
```

```mermaid
stateDiagram-v2
    Idle --> Captured : press thumb on scrollable track / DRAG_STARTED
    Captured --> Idle : release / DRAG_FINISHED
    Captured --> Idle : capture loss / DRAG_CANCELLED
```
