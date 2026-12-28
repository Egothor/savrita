# Label

Use a fixed caption for a heading or the name of a group.

![Label in a Savrita terminal](../assets/screens/parts/label.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Node reading = Node.leaf("reading", Controls.label("Import queue")).size(1, 1, 0);
```

A label accepts a nonblank string of at most 128 UTF-16 units. Null raises `NullPointerException`. A blank or oversized caption raises `IllegalArgumentException`. To display a changing caption use [plain text](text.md).

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.
