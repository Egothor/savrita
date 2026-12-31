# Canvas layout

For logical coordinates and Java 2D primitives, use [DrawingCanvas](drawing-canvas.md).

A canvas places local children vertically. Use [vertical scrolling](scroll-vertical.md) for a continuous viewport or discrete pages for a short report. For custom drawing use [View.Canvas](custom-view.md).

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.canvas("pages", Node.Overflow.PAGES,
        Node.leaf("a", Controls.input("A")).size(1, 1, 0),
        Node.leaf("b", Controls.input("B")).size(1, 1, 0),
        Node.leaf("c", Controls.input("C")).size(1, 1, 0),
        Node.leaf("d", Controls.input("D")).size(1, 1, 0),
        Node.leaf("e", Controls.input("E")).size(1, 1, 0));
String focus = "a";
```

| Configuration | Contract |
| --- | --- |
| `Node.canvas(String id, Node... children)` | Required ID and 1–256 ordered children. Equivalent to `Node.scroll(id, false, children)` with `Overflow.SCROLL`. |
| `Node.canvas(String id, Node.Overflow overflow, Node... children)` | Required non-null `SCROLL` or `PAGES`. Both start at offset zero. `wheelStep(int)` accepts 0–256, default 0 for child-first input. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

A continuous canvas moves one row per arrow or by a page on Page Up/Down. In PAGES, overflow reserves the last row for a page indicator. One-row allocations still page without it. A click on either half of the indicator moves backward or forward. Home and End reach the limits. Resize recomputes page boundaries.

Production frame, ASCII MONO, 18 × 3

```text
>A:
 B:
     < 1/3 >
```

## Paged movement

```java
try (Observation.Subscription moves = root.observeScroll("pages", event ->
        System.out.println(event.after().offset()))) {
    root.scroll("pages", 4);
}
```

After the first 18 × 3 layout, the two-row page starts are 0, 2 and 4. The example prints 4 and shows just E on the final page. Requests clamp to the available range and round down to a page start. A positive wheel step gives the region priority but still advances one page per event in PAGES.

`ScrollChange(target, axis, kind, before, after, cause)` carries both viewports in cells. Read `root.viewport("pages")` for extent, page, offset and maximum. Changed positions and resize clamps produce RANGE. Repeated positions are silent. Only the continuous track supports thumb capture. Removal or replacement retires the subscription.

```mermaid
stateDiagram-v2
    First --> Second : Page Down
    Second --> Final : right half of indicator
    Final --> First : Home
```

## Generated construction

Save the declaration as `CanvasPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "pages", layout = Compose.Layout.CANVAS, overflow = Node.Overflow.PAGES)
public final class CanvasPanel {
    @Part(order = 0, cells = 1) View a = Controls.input("A");
    @Part(order = 1, cells = 1) View b = Controls.input("B");
    @Part(order = 2, cells = 1) View c = Controls.input("C");
    @Part(order = 3, cells = 1) View d = Controls.input("D");
    @Part(order = 4, cells = 1) View e = Controls.input("E");
}
```

```java
Node tree = CanvasPanelRegion.build(new CanvasPanel());
String focus = "a";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#canvas(java.lang.String,org.egothor.savrita.ui.Node.Overflow,org.egothor.savrita.ui.Node...)">Node.canvas</a>
