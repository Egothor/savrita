# Local tree

=== "Modern Dark"

    ![Local tree in the widget gallery, Modern Dark](../assets/screens/parts/tree.webp)

=== "Modern Light"

    ![Local tree in the widget gallery, Modern Light](../assets/screens/parts/tree-light.webp)

=== "Retro"

    ![Local tree in the widget gallery, Retro](../assets/screens/parts/tree-retro.webp)

```java
import java.util.*;
import org.egothor.savrita.ui.*;

Tree reports = new Tree(List.of(
        new Tree.Item("reports", "Reports", List.of(
                new Tree.Item("daily", "Daily", List.of()),
                new Tree.Item("weekly", "Weekly", List.of())))));
reports.expand(true);
ScrollBar track = new ScrollBar(ScrollBar.Axis.VERTICAL, reports);
Node outline = Node.columns("outline",
        Node.leaf("tree", reports),
        Node.leaf("treeTrack", track).size(1, 1, 0));
```

A `Tree.Item` has a unique ID, a single-line caption and an ordered, immutable child list. Use an empty list for a leaf. The outline accepts one or more roots, up to 256 total items and 16 levels. Branches start collapsed and the first root is selected. `selected()` returns the item even if the viewport has moved away from it. `expand(boolean)` changes the selected branch and reports whether the outline changed.

| Input | Effect |
| --- | --- |
| Up, Down | Move by one visible item |
| Home, End | Select the first or last item in the expanded outline |
| Page Up, Page Down | Move by a viewport |
| Enter | Toggle the selected branch |
| Right | Expand a branch or move to the first child of an expanded branch |
| Left | Collapse a branch or move to its parent |
| Click | Select the row. Clicking its marker also toggles expansion. |

The outline shows ancestors and indents descendants by two cells per level, capped to leave room for the marker. A right edge indicator marks a clipped caption. Style rows with `.record`, the current focused row with `.record:focus` and the retained selection with `.record:selected`. Use distinct nonblank IDs and nonblank captions of at most 128 UTF-16 units each. Modern outlines use ▸ and ▾ for branches, a dot for leaves and connected lines for visible ancestry. The selected row is green and the focused row adds a marker. ASCII uses > and v for expansion. Legacy uses plus, minus and dot markers. The scroll bar is a separate view sharing the tree's `ScrollBar.Model`. A `Paragraph` or `ErrorDisplay` also supplies this model.

The example expands Reports before presentation. Press Right once to select Daily. Starting with a collapsed branch, press Right once to expand it and again to select Daily. Press Left twice from Daily to return to Reports and collapse it. The child rows disappear. For a remote hierarchy, use a [virtual tree](virtual-tree.md).


Use `reports.range()` for the total visible rows, page size and first visible index. `reports.position(index)` changes the viewport without selecting a new branch. The separate track uses these operations.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Tree(List<Item>)` | Required, nonempty roots. Duplicate IDs, more than 256 items or more than 16 levels raise IllegalArgumentException. Null items fail. |
| `Item(id, label, children)` | Required ID and label, each 1–128 units and nonblank. No CR or LF in captions. Children are copied. |
| `selected()`, `expand(boolean)` | First root selected initially. All branches start closed. Expansion returns false for a leaf or repeated state. |
| `scrollModel()`, `range()`, `position(int)` | Read the shared vertical range or change the first visible position. A linked track uses the same range. |

Manage the outline directly. Selection changes do not modify the application’s immutable item list.

## Observe the outline

```java
Observation.Subscription selection = reports.observe(change -> {
    if (change.kind() == Tree.Kind.SELECTED) {
        System.out.println(change.after().id());
    }
});
ScrollBar.ObservableModel model = reports.scrollModel();
Observation.Subscription range = model.observeRange(
        change -> System.out.println(change.after().position()));
```

`state()` reports the selected ID, expansion and range. Selection and active node move together. Expanding or collapsing a branch reports the affected ID and the visible row count before and after the change. The tree delivers the selection or expansion milestone first, then any resulting viewport change. The shared model delivers one range change to each observer, even with multiple linked bars. It also reports changes from layout and clamping. The existing `ScrollBar.Model` interface remains available.

Subscriptions run on the UI owner thread, without replay or duplicate registration. Close the returned subscription to stop delivery. Detachment retires it. Changes carry the attachment when available and distinguish keyboard, pointer, application and layout causes. Nested changes follow the current notification in FIFO order. Repeated requests that leave state unchanged and repainting produce no events.

Place the direct control in a generated region with [`@Part` and the region companion](table.md#generated-region). The control retains the same ownership and listeners.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Tree.html">Tree</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/ScrollBar.ObservableModel.html">ScrollBar.ObservableModel</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

The active node is the selected node. Opening a branch changes the visible outline. A linked scroll bar observes the same range model. Changes contain stable IDs, not branches or labels.

`Change(source, target, kind, before, after, cause)` carries both snapshots of `State(id, expanded, range)`. `RangeChange(before, after, cause, target)` follows viewport movement. Close `selection` or `range` early to stop that channel. Right from the expanded Reports branch prints `daily`.

**Registration** `Tree.observe`, `ScrollBar.ObservableModel.observeRange`. See the exact signatures, event fields and Java examples in [Local tree](../listeners-collections.md#local-tree), [Scroll bars and linked models](../listeners-displays.md#scroll-bars-and-linked-models). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Closed --> Open : expand true on branch / EXPANDED
    Open --> Closed : expand false on branch / COLLAPSED
    Current --> Other : move to different item / SELECTED
    Closed --> Closed : expand leaf / no event
```

```mermaid
stateDiagram-v2
    Top --> Scrolled : position or reveal changes range / VIEWPORT then RangeChange
    Scrolled --> Top : position zero changes range / VIEWPORT then RangeChange
```
