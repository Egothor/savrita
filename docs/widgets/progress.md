# Progress indicator

Display a percentage and a fixed ten-cell bar. The gallery slider starts at 65%.

![Progress indicator in a Savrita terminal](../assets/screens/parts/progress.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;

Controls.NumberField volume = Controls.slider("Volume", 0, 100, 65);
Node reading = Node.leaf("reading", Controls.progress(volume::value)).size(1, 1, 0);
```

The non-null integer supplier is clamped to 0–100. In Legacy at 65% the default `BLOCKS` style displays `65% [██████▌░░░]` in Unicode and `65% [######....]` in ASCII. Pass a [gauge format](gauge.md#format-and-style) as the second argument to select the layout and glyphs. The Legacy prefix grows at 10% and 100%. Reserve 17 columns for the longest default representation. For a track that expands with the window use a [line gauge](gauge.md).

## Appearance and updates

This is a noninteractive view. It takes no keyboard focus and consumes no pointer input. Allocate one row. The line is clipped to the available width. Use `.bar` and `.track` to style the bar. Use the leaf class to set the foreground and background of the surrounding text, for example `.reading { color: #71edcd; background-color: #10243b }`. The default class is the node ID. Set a different class with `.style("surface", "reading")`.

A supplier is evaluated when the visible row is painted. Return a bounded, non-null value promptly on the owner thread. A change to the value alone does not schedule a repaint. Use `root.invalidate()` after changing local state outside an input turn, or [subscribe to updates](../data/live.md).

## Configuration

| API | Startup and runtime |
| --- | --- |
| `progress(IntSupplier)` | Required model, default BLOCKS with the percentage first. |
| `progress(IntSupplier, GaugeFormat)` | Supply a fixed format. Only the reading changes at paint. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html#progress(java.util.function.IntSupplier)">Controls.progress</a> and [styling](styling.md).

## Presentation and observation

Modern layouts reserve the full numeric field across transitions from 9 to 10 to 100. The ten-cell track stays fixed. Observe the source model for progress changes. The view reads the supplier once per visible paint.

## States, listeners and transitions

Both progress factories read a bounded percentage from the application. Observe a slider through IntValue or subscribe to the application model. This view has no independent state-change listener. Repainting never creates a notification.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Display : render supplied or fixed content / no view event
```
