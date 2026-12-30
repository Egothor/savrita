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

## Configuration

| API | Startup and runtime |
| --- | --- |
| `separator()` | Plain rule with no caption. |
| `separator(Rule, String)` | Choose the rule and title at construction. Replace the leaf to change them. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html#separator()">Controls.separator</a> and [styling](styling.md).

## Presentation and observation

Use `Controls.separator(Controls.Rule.HEAVY, "Transfer monitor")` for a labeled rule. THIN, HEAVY and DASHED follow the active glyph catalogue. Pass an empty caption for a plain rule.

## States, listeners and transitions

The rule and optional title decorate the allocation. Their appearance follows the surface style. This view has no independent state-change listener. Repainting never creates a notification.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Display : render supplied or fixed content / no view event
```
