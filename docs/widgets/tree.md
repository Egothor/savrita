# Local tree

![Local tree in the widget gallery](../assets/screens/parts/tree.webp)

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

The outline shows ancestors and indents descendants by two cells per level, capped to leave room for the marker. Style rows with `.record`, the current focused row with `.record:focus` and the retained selection with `.record:selected`. Use distinct nonblank IDs and nonblank captions of at most 128 UTF-16 units each. A plus marks a collapsed branch, a minus an expanded branch and a dot a leaf. The scroll bar is a separate view sharing the tree's `ScrollBar.Model`. A `Paragraph` or `ErrorDisplay` also supplies this model.

The example expands Reports before presentation. Press Right once to select Daily. Starting with a collapsed branch, press Right once to expand it and again to select Daily. Press Left twice from Daily to return to Reports and collapse it. The child rows disappear. For a remote hierarchy, use a [virtual tree](virtual-tree.md).


Use `reports.range()` for the total visible rows, page size and first visible index. `reports.position(index)` changes the viewport without selecting a new branch. The separate track uses these operations.
