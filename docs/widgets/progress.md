# Progress indicator

Display a percentage and a fixed ten-cell bar. The gallery slider starts at 65%.

![Progress indicator in a Savrita terminal](../assets/screens/parts/progress.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Controls.NumberField volume = Controls.slider("Volume", 0, 100, 65);
Node reading = Node.leaf("reading", Controls.progress(volume::value)).size(1, 1, 0);
```

The non-null integer supplier is clamped to 0–100. Each complete ten percent fills one cell with `#`. Remaining cells use dots. For 65% the result is `65% [######....]`. The prefix grows at 10% and 100%. Reserve 17 columns for the longest representation. For a track that expands with the window use a [line gauge](gauge.md).

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

A supplier is evaluated when the visible row is painted. Return a bounded, non-null value promptly on the owner thread. A change to the value alone does not schedule a repaint. Use `root.invalidate()` after changing local state outside an input turn, or [subscribe to updates](../data/live.md).
