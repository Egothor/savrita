# Plain text

Use a supplier for a one-line reading that is already formatted.

![Plain text in a Savrita terminal](../assets/screens/parts/text.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Node reading = Node.leaf("reading", Controls.text(() -> "860 pending jobs")).size(1, 1, 0);
```

The supplier must be non-null. Supply at most 4,096 UTF-16 units of text. Use a [paragraph](paragraph.md) when the content should reflow or scroll. For a fixed prefix, use a [labelled value](value.md).

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

A supplier is evaluated when the visible row is painted. Return a bounded, non-null value promptly on the owner thread. A change to the value alone does not schedule a repaint. Use `root.invalidate()` after changing local state outside an input turn, or [subscribe to updates](../data/live.md).
