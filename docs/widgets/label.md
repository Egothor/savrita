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

The one-argument label is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row.

Use `Controls.label("~Name", "name")` for a linked caption. Clicking it or pressing Alt+N focuses the eligible leaf with ID `name` in the same live scope. The link expires on replacement. Use `Controls.mnemonic(Controls.input("~Name"))` for an integrated caption. Double a tilde to display it literally. The marked letter must be a standalone ASCII letter. C, M, R, W, X, Y and Z are reserved. Duplicate keys in a scope and conflicts with registered shortcuts reject the configuration. Physical function keys retain their command aliases. The mnemonic transfers focus only.

For a record component add `@Label(mnemonic = true)` and mark the resolved caption. For example, `@Input(label = "~Name")` uses Alt+N. Apply the same markup to translations.

For a static label, allocate one row. The line is clipped to the available width. Use the leaf class to set the foreground and background, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

## Configuration

| API | Startup and runtime |
| --- | --- |
| `label(String)` | Required fixed caption. Replace the leaf to change it. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html#label(java.lang.String)">Controls.label</a> and [styling](styling.md).

## Presentation and observation

For a changing caption with an optional final truncation marker, use `Controls.text(() -> caption, true)`. The display clips at grapheme boundaries. A fixed label is passive.

## States, listeners and transitions

A fixed caption has no value setter. Replace the leaf to change it and observe attachment or exposure on the root. The view has no independent listener. Use `Root.observeFocus` to observe a linked label's actual focus transfer. Repainting and repeated requests for the current target are silent.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Display : render supplied or fixed content
    Display --> Focused : click or Alt with an eligible target
    Display --> Display : unavailable or replaced target
```
