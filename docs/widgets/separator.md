# Separator

Separate content from commands using a horizontal rule.

![Separator in a Savrita terminal](../assets/screens/parts/separator.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Node reading = Node.leaf("reading", Controls.separator()).size(1, 1, 0);
```

The factory has no arguments. The rule fills the full allocation on its first row. Unicode mode uses a horizontal line and ASCII uses hyphens. To change the rule color, style the leaf. The rule is a view, so it can also occupy a fixed row inside a layout with automatic separation disabled.

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.
