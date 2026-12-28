# Labelled value

Display a stable caption and a changing value on one line. The gallery counter starts at zero.

![Labelled value in a Savrita terminal](../assets/screens/parts/value.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

int[] count = {0};
Node reading = Node.leaf("reading", Controls.value("Clicks", () -> Integer.toString(count[0]))).size(1, 1, 0);
```

The caption is nonblank and at most 128 UTF-16 units. The view inserts a colon and space after it. The supplier should return at most 3,966 units. A null caption or supplier raises `NullPointerException`. A blank or oversized caption raises `IllegalArgumentException`.

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

A supplier is evaluated when the visible row is painted. Return a bounded, non-null value promptly on the owner thread. A change to the value alone does not schedule a repaint. Use `root.invalidate()` after changing local state outside an input turn, or [subscribe to updates](../data/live.md).
