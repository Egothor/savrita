# Label

Use a fixed caption for a heading or the name of a group.

![Label in the Modern Dark RGB gallery](../assets/screens/parts/label.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Node reading = Node.leaf("reading", Controls.label("Import queue")).size(1, 1, 0);
```

A label accepts a nonblank string of at most 128 UTF-16 units. Null raises `NullPointerException`. A blank or oversized caption raises `IllegalArgumentException`. To display a changing caption use [plain text](text.md).

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

## Configuration

| API | Startup and runtime |
| --- | --- |
| `label(String)` | Required fixed caption. Replace the leaf to change it. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html#label(java.lang.String)">Controls.label</a> and [styling](styling.md).

## Presentation and observation

For a changing caption with an optional final truncation marker, use `Controls.text(() -> caption, true)`. The display clips at grapheme boundaries. A fixed label is passive.

## States, listeners and transitions

A fixed caption has no value setter. Replace the leaf to change it and observe attachment or exposure on the root. This view has no independent state-change listener. Repainting never creates a notification.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Display : render supplied or fixed content / no view event
```
