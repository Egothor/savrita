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
ScrollBar track = new ScrollBar(ScrollBar.Axis.VERTICAL, reports);
Node outline = Node.columns("outline",
        Node.leaf("tree", reports),
        Node.leaf("treeTrack", track).size(1, 1, 0));
```

## Scroll model

`new ScrollBar(axis, model)` accepts `Axis.VERTICAL` or `Axis.HORIZONTAL`. Reserve one column for a vertical track or one row for a horizontal track. The model supplies `range()` and accepts `position(int)`. A `ScrollBar.Range(total, page, position)` uses nonnegative counts and a zero-based first visible item. The maximum is zero for an empty viewport and otherwise `max(0, total - page)`. A page can exceed the content length.

A bar receives focus only when the range permits movement. Up and Left step back. Down and Right step forward. Home and End select the bounds. Page Up and Page Down move by the page count. Clicking outside the thumb seeks along the track. Pressing the thumb preserves the grab point during dragging. Scrolling the bar changes the viewport independently of the tree's selected item.

The track belongs to the [tree](tree.md) in this example. Reduce the outline height to two rows and press End on the track. The final two items become visible while Reports stays selected.

## Read and style the track

The thumb covers the entire track when there is no scroll range. Otherwise its length is the track length multiplied by the page size and divided by the total, rounded down to at least one cell. The start position is proportional to the available travel, rounded to the nearest cell. For a ten-cell track with a page of 20 out of 100, a position of 40 puts a two-cell thumb halfway along its travel.

Unicode uses `░` for the track, `●` for the thumb start and `▒` for the rest. ASCII uses dots and hash marks. Style the track with `.track`, the handle with `.thumb` and the focused handle with `.thumb:focus`. A separate bar seeks along its model. A [scroll panel](scroll-vertical.md) uses its own surface style and pages when clicked outside the thumb.
