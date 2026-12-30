# Grid layout

Use equal tracks for fields aligned across rows. Choose automatic placement when hidden items should release their cells. Use a named template for a title spanning more than one column.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.grid("fields", 2, 1, 1,
        Node.leaf("a", Controls.input("A")),
        Node.leaf("b", Controls.input("B")),
        Node.leaf("c", Controls.input("C")));
String focus = "a";
```

| Configuration | Contract |
| --- | --- |
| `Node.grid(String id, int columns, int horizontalGap, int verticalGap, Node... children)` | Required ID, 1–256 columns and 1–256 children. Both gaps are required, 0–256 cells. |
| `Node.grid(String id, String[] template, int horizontalGap, int verticalGap, Node... children)` | Required rectangular template of 1–256 rows and columns. Use the same gaps and child count. Every child occupies a single rectangle. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

Both grid forms have no independent layout listener. Use `Root.observeNodes` for effective exposure and `Root.observeFocus` for traversal between children. See [root observations](../listeners-layout.md#root-focus-exposure-and-windows).

Tab follows declaration order and pointer clicks focus visible controls. Track widths reflect available space. The layout has no selection or resize listener. Use [flow](flow.md) for variable-width wrapping.

Production frame, ASCII MONO, 25 × 5

```text
>A:           B:


 C:
```

## Named areas

```java
Node tree = Node.grid("fields", new String[]{"a a", "b c", "b ."}, 1, 1,
        Node.leaf("a", Controls.input("A")),
        Node.leaf("b", Controls.input("B")),
        Node.leaf("c", Controls.input("C")));
String focus = "a";
```

Separate IDs with whitespace. A dot leaves one cell vacant. Repeating an ID spans the internal gaps. Missing IDs, unknown IDs, ragged rows and nonrectangular spans raise `IllegalArgumentException`. A hidden area keeps its slot. In automatic mode hidden children release cells and the remaining children pack from left to right. Child heights set the row demand. For generation, replace `columns = 2` below with `areas = {"a a", "b c", "b ."}`.

## Generated construction

Save the declaration as `GridPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "fields", layout = Compose.Layout.GRID, columns = 2, horizontalGap = 1, verticalGap = 1)
public final class GridPanel {
    @Part(order = 0) View a = Controls.input("A");
    @Part(order = 1) View b = Controls.input("B");
    @Part(order = 2) View c = Controls.input("C");
}
```

```java
Node tree = GridPanelRegion.build(new GridPanel());
String focus = "a";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#grid(java.lang.String,int,int,int,org.egothor.savrita.ui.Node...)">Node.grid</a>
