# Rows

Use `Node.rows` to place a heading over an editor. The first child takes the top rows. Choose [columns](columns.md) for a side-by-side layout.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.rows("panel",
        Node.leaf("title", Controls.label("Account")).size(1, 1, 0),
        Node.leaf("name", Controls.input("Name")));
String focus = "name";
```

| Configuration | Contract |
| --- | --- |
| `Node.rows(String id, Node... children)` | Required ID and 1–256 ordered children. Vertical orientation is fixed. |
| `size` on a child | Height in rows. A fixed heading leaves the flexible field the surplus. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

Rows have no independent layout listener. Use `Root.observeNodes` for effective exposure and `Root.observeFocus` for traversal between children. See [root observations](../listeners-layout.md#root-focus-exposure-and-windows).

The editor receives keyboard input. Clicking its visible text moves focus on a mouse profile. The split has no input stop or geometry event. A short viewport clips lower rows.

Production frame, ASCII MONO, 24 × 3

```text
Account
>Name:
```

## Generated construction

Save the declaration as `RowsPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "panel")
public final class RowsPanel {
    @Part(order = 0, cells = 1) View title = Controls.label("Account");
    @Part(order = 1) View name = Controls.input("Name");
}
```

```java
Node tree = RowsPanelRegion.build(new RowsPanel());
String focus = "name";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#rows(java.lang.String,org.egothor.savrita.ui.Node...)">Node.rows</a>
