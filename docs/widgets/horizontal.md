# Horizontal scrolling

![Horizontal scrolling in the widget gallery](../assets/screens/parts/horizontal.webp)

Use a wide layout when the content needs more columns than its viewport provides.

```java
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.*;

Node pane = Node.scroll("horizontal", true,
        Node.leaf("wide", Controls.label("A long line of text can extend beyond the window. "
                + "Drag the thumb to reveal the rest of the line."))
            .size(120, 120, 0)).wheelStep(4);
```

`Node.scroll(id, horizontal, children...)` allocates 1–256 children along the chosen axis. Use `true` for columns and `false` for rows. Minimum child sizes determine overflow. A one-cell track appears when needed. An overflowing panel without eligible children becomes a keyboard stop. Use arrows, Page Up, Page Down, Home and End, or drag its thumb.

After the first layout, `root.scroll(id, position)` sets a clamped absolute offset in cells. `root.offset(id)` reads it. `wheelStep(cells)` accepts 0–256. The default zero lets children handle wheel input first. A positive value gives an overflowing panel priority, including over empty space. `Node.canvas(id, children...)` uses vertical scrolling. Pass `Node.Overflow.PAGES` as the second argument to advance a page at a time.

Allocate 55 columns and two rows to this panel. The track appears along the bottom edge. Press End to inspect the last columns and Home to return to the start. The example uses a wheel step of four cells. Set it before attaching the panel to its root.

## Move the viewport

Use `root.scroll("horizontal", 36)` after layout on the gallery example. The first visible character shifts to the final letter of “beyond” and the thumb moves right. Read the actual clamped position with `root.offset("horizontal")`.

![A horizontal offset of 36 cells](../assets/screens/parts/horizontal-shift.webp)

## Track and focus

For a standalone panel use `new Root(pane, "horizontal", 12, 2, new Theme("split { separation: none }"))`. The panel can serve as the fallback when the viewport is too small for its children. The scroll region has no separate focus stop when it fits and has no interactive descendants.

Click before or after the thumb to move one viewport. Drag the thumb to change the offset. Legacy Unicode draws a dotted track `░` with a `●` leading the shaded handle `▒`. ASCII uses dots and hash marks. The panel paints the track with its own surface style. To style it independently, use a [standalone scroll bar](scroll-bar.md) with a compatible model.

Modern tracks use thin rules and a heavy thumb. When at least four cells are available the first and last cells step by one. The track is allocated only for overflow. Use `root.viewport(id)` for the measured extent, page, offset and maximum. The last discrete page can be partial.

`root.observeScroll(id, listener)` reports `Observation.ScrollChange` for actual viewport changes and captured drag start, finish or cancellation. The axis, target and before/after viewports use the same local coordinates as hit testing. Layout reports a clamped position with the new extent in one transition. A click outside the thumb does not start a drag. A cancelled drag retains committed movement. Closing or replacing the region retires its subscriptions.

## States, listeners and transitions

| Configuration | Contract |
| --- | --- |
| `Node.scroll(String id, boolean horizontal, Node... children)` | Unique ID, required `true` for columns, 1–256 fresh children. Null child raises `NullPointerException`. |
| `wheelStep(int cells)` | Default 0, range 0–256. Invalid values raise `IllegalArgumentException`. A transferred node rejects changes with `IllegalStateException`. |
| `root.offset(String id)`, `root.viewport(String id)` | Initial offset zero. Read the active scope's current cell range. |
| `root.scroll(String id, int position)` | Set a clamped position after allocation. Missing IDs and other node kinds raise `IllegalArgumentException`. |

Use [layout setup](../layout.md#run-a-layout-example) with `pane` and fallback `horizontal`. After an overflowing layout, observe the first movement. The repeated offset produces no second event.

```java
try (Observation.Subscription moves = root.observeScroll("horizontal", event ->
        System.out.println(event.after().offset()))) {
    root.scroll("horizontal", 3);
    root.scroll("horizontal", 3);
}
```

`ScrollChange(target, axis, kind, before, after, cause)` includes `Viewport(extent, page, offset, maximum)` before and after the change. There is no replay. Close the subscription on its owner. Reentrant events queue behind the current event. Observer failures remain isolated.

For [generation](../annotations/composition.md), choose `@Region(layout = Compose.Layout.SCROLL, id = "horizontal", horizontal = true)`. Apply `wheelStep` to the companion's result before transfer. See <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#scroll(java.lang.String,boolean,org.egothor.savrita.ui.Node...)">Node.scroll</a> and <a href="../../javadoc/core/org/egothor/savrita/ui/Root.html#observeScroll(java.lang.String,java.util.function.Consumer)">Root.observeScroll</a>.

The horizontal region exposes an offset, measured extent, visible span and maximum. Keyboard, wheel, track presses, thumb drag, programmatic scroll and allocation share the same range. Observe the region by ID. Its children retain their own selection and value channels.

**Registration** `Root.observeScroll`. See the exact signatures, event fields and Java examples in [Tabs, stacks, dividers and scroll regions](../listeners-layout.md#tabs-stacks-dividers-and-scroll-regions). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    AtStart --> Scrolled : move or seek changes position / RANGE
    Scrolled --> AtStart : Home or layout clamp changes range / RANGE
```

```mermaid
stateDiagram-v2
    Idle --> Captured : thumb press / DRAG_STARTED
    Captured --> Idle : release / DRAG_FINISHED
    Captured --> Idle : capture loss / DRAG_CANCELLED
```
