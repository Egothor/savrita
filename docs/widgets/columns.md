# Columns

Use `Node.columns` for a fixed-width field beside a flexible one. Choose [SplitPane](split-pane.md) when the operator should move the boundary.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.columns("panel",
        Node.leaf("code", Controls.input("Code")).size(9, 9, 0),
        Node.leaf("name", Controls.input("Name")));
String focus = "code";
```

| Configuration | Contract |
| --- | --- |
| `Node.columns(String id, Node... children)` | Required ID and 1–256 ordered children. Horizontal orientation is fixed. |
| `size` on a child | Width in columns. Nine cells stay reserved for Code while Name expands. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

Columns have no independent layout listener. Use `Root.observeNodes` for effective exposure and `Root.observeFocus` for traversal between children. See [root observations](../listeners-layout.md#root-focus-exposure-and-windows).

Tab moves from Code to Name. A mouse click can focus either field. The split has no independent event or drag handle. A narrow allocation clips the trailing content.

Production frame, ASCII MONO, 24 × 3

```text
>Cod      Name:
```

## Generated construction

Save the declaration as `ColumnsPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "panel", horizontal = true)
public final class ColumnsPanel {
    @Part(order = 0, cells = 9) View code = Controls.input("Code");
    @Part(order = 1) View name = Controls.input("Name");
}
```

```java
Node tree = ColumnsPanelRegion.build(new ColumnsPanel());
String focus = "code";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#columns(java.lang.String,org.egothor.savrita.ui.Node...)">Node.columns</a>
