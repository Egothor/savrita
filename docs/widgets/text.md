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

## Configuration

| API | Startup and runtime |
| --- | --- |
| `text(Supplier<String>)` | Required model. Overflow clips without a marker. |
| `text(Supplier<String>, boolean)` | Set ellipsis at construction. The model stays live. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html#text(java.util.function.Supplier)">Controls.text</a> and [styling](styling.md).

## Presentation and observation

Use `Controls.text(() -> reading, true)` to reserve a truncation marker when the line overflows. `Controls.status(Controls.Status.STALE, () -> "Capacity")` shows the state in text and as a symbol. Other states are OK, WARNING, ERROR, INFO, IDLE and UNKNOWN.

## States, listeners and transitions

The text supplier owns the value. The ellipsis flag affects clipping only. Observe the binding that updates the supplier. This view has no independent state-change listener. Repainting never creates a notification.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Display : render supplied or fixed content / no view event
```
