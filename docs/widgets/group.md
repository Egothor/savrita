# Labelled group

Use `Node.group` to keep a caption and its fields together. A [row split](rows.md) can instead hold a separate label leaf.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.group("filters", "Filters",
        Node.leaf("name", Controls.input("Name")));
String focus = "name";
```

| Configuration | Contract |
| --- | --- |
| `Node.group(String id, String label, Node... children)` | Required ID and nonblank heading of at most 128 UTF-16 units. Supply 1–256 children. |
| Child `size` | Vertical allocation below a one-row heading. The heading consumes space even when a short viewport clips the field. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

The group has no independent layout listener. Use `Root.observeNodes` for effective exposure and `Root.observeFocus` for traversal between children. See [root observations](../listeners-layout.md#root-focus-exposure-and-windows).

The label has no focus or semantic listener. Tab visits the field. A pointer can focus the field, while the heading has no action. The group uses the parent split styling and clips long text.

Production frame, ASCII MONO, 24 × 3

```text
Filters
>Name:
```

The generated group ID uses the part ID with a `-group` suffix. The direct example supplies its own ID.

## Generated construction

Save the declaration as `LabelledPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "panel")
public final class LabelledPanel {
    @Part(order = 0, label = "Filters") View name = Controls.input("Name");
}
```

```java
Node tree = LabelledPanelRegion.build(new LabelledPanel());
String focus = "name";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#group(java.lang.String,java.lang.String,org.egothor.savrita.ui.Node...)">Node.group</a>
