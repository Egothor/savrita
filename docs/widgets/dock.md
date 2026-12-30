# Dock layout

Put a banner and footer around a flexible body. Use [rows](rows.md) for a single axis or [grid](grid.md) for repeated tracks.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.dock("page", java.util.Map.of(
        Node.Dock.TOP, Node.leaf("title", Controls.label("Report")).size(1, 1, 0),
        Node.Dock.LEFT, Node.leaf("side", Controls.input("ID")).size(7, 7, 0),
        Node.Dock.CENTER, Node.leaf("main", Controls.input("Name")),
        Node.Dock.BOTTOM, Node.leaf("hint", Controls.label("Tab to move")).size(1, 1, 0)));
String focus = "side";
```

| Configuration | Contract |
| --- | --- |
| `Node.dock(String id, Map<Node.Dock, Node> regions)` | Required ID and one CENTER. Each of TOP, LEFT, RIGHT and BOTTOM is optional and unique. Missing CENTER raises `IllegalArgumentException`. |
| Edge `size` | Preferred rows for TOP and BOTTOM across the full width. Preferred columns for LEFT and RIGHT in the remaining middle row. CENTER receives the remainder. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

Dock has no independent layout listener. Use `Root.observeNodes` for effective exposure and `Root.observeFocus` for traversal between children. See [root observations](../listeners-layout.md#root-focus-exposure-and-windows).

Traversal follows TOP, LEFT, CENTER, RIGHT, BOTTOM independent of map order. A click focuses an exposed field. Hiding an edge releases space. A narrow viewport clips the result. There is no dock event.

Production frame, ASCII MONO, 24 × 5

```text
Report
>ID     Name:


Tab to move
```

For a right sidebar substitute `Node.Dock.RIGHT` for LEFT. The generated center part uses the default `@Part.dock` value.

## Generated construction

Save the declaration as `DockPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "page", layout = Compose.Layout.DOCK)
public final class DockPanel {
    @Part(order = 0, dock = Node.Dock.TOP, cells = 1) View title = Controls.label("Report");
    @Part(order = 1, dock = Node.Dock.LEFT, cells = 7) View side = Controls.input("ID");
    @Part(order = 2) View main = Controls.input("Name");
    @Part(order = 3, dock = Node.Dock.BOTTOM, cells = 1) View hint = Controls.label("Tab to move");
}
```

```java
Node tree = DockPanelRegion.build(new DockPanel());
String focus = "side";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#dock(java.lang.String,java.util.Map)">Node.dock</a>
