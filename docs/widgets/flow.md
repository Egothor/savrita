# Flow layout

Use `Node.flow` for fields that wrap when the terminal narrows. A [grid](grid.md) keeps aligned tracks.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.flow("filters", 1, 1,
        Node.leaf("a", Controls.input("A")).size(6, 6, 0),
        Node.leaf("b", Controls.input("B")).size(6, 6, 0),
        Node.leaf("c", Controls.input("C")).size(6, 6, 0));
String focus = "a";
```

| Configuration | Contract |
| --- | --- |
| `Node.flow(String id, int horizontalGap, int verticalGap, Node... children)` | Required ID and 1–256 ordered children. Both gaps are required, 0–256 cells. |
| Child `size` | Preferred width sets the wrap point. Measured height determines the line height. Hiding an item frees its slot. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

Flow has no independent layout listener. Use `Root.observeNodes` for effective exposure and `Root.observeFocus` for traversal between children. See [root observations](../listeners-layout.md#root-focus-exposure-and-windows).

At 13 columns the third item wraps. At 20 columns it fits beside B. Focus stays on the same field across reflow. Tab follows declaration order and a mouse click selects the field at the new location. There is no wrap event.

Production frame, ASCII MONO, 13 × 5

```text
>A:     B:

 C:
```

## Generated construction

Save the declaration as `FlowPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "filters", layout = Compose.Layout.FLOW, horizontalGap = 1, verticalGap = 1)
public final class FlowPanel {
    @Part(order = 0, cells = 6) View a = Controls.input("A");
    @Part(order = 1, cells = 6) View b = Controls.input("B");
    @Part(order = 2, cells = 6) View c = Controls.input("C");
}
```

```java
Node tree = FlowPanelRegion.build(new FlowPanel());
String focus = "a";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#flow(java.lang.String,int,int,org.egothor.savrita.ui.Node...)">Node.flow</a>
