# Stack

Switch content from an application command or a focus request. A [tab strip](tabs.md) gives the operator a visible page selector.

## Direct construction

Use the [layout setup](../layout.md#run-a-layout-example) with a fresh tree.

```java
Node tree = Node.stack("pages",
        Node.leaf("daily", Controls.input("Daily")),
        Node.leaf("weekly", Controls.input("Weekly")));
String focus = "daily";
```

| Configuration | Contract |
| --- | --- |
| `Node.stack(String id, Node... children)` | Required ID and 1–256 ordered pages. The first available page starts active. |
| `root.select(String id, int index)` | Live zero-based child index. Hidden, disabled or out-of-range selections raise `IllegalArgumentException`. Focusing a descendant also activates its page. |
| [Common node settings](../layout.md#node-settings) | Before transfer, configure sizes, styles and input. Only the owner may mutate the attached tree through Root. |

Use unique IDs and fresh children. Invalid counts or settings raise `IllegalArgumentException`. Null inputs raise `NullPointerException`.

## Allocation and input

Inactive pages keep their values outside traversal. A click reaches only the exposed page. Tab visits the active controls. No stack-specific key or pointer selector is drawn. Resize clips that page without changing its identity.

Production frame, ASCII MONO, 24 × 3

```text
>Daily:
```

## Selection

```java
try (Observation.Subscription changes = root.observeStack("pages", event ->
        System.out.println(event.after().id()))) {
    root.select("pages", 1);
    root.select("pages", 1);
}
```

With Daily active, this prints Weekly's ID `weekly` once. `StackChange(stack, before, after, cause)` gives the stack and page targets with scope and generation. A missing page can be null. The channel reports actual selection changes, including fallback on layout. Registration has no replay. Closing the subscription, replacing the stack or closing the root ends observation.

```mermaid
stateDiagram-v2
    Daily --> Weekly : select index 1 or focus Weekly
    Weekly --> Daily : select index 0 or hide Weekly
```

## Generated construction

Save the declaration as `StackPanel.java` and compile with the [processor](../annotations/processor.md). The companion reads parts in order.

```java
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.ui.*;

@Region(id = "pages", layout = Compose.Layout.STACK)
public final class StackPanel {
    @Part(order = 0) View daily = Controls.input("Daily");
    @Part(order = 1) View weekly = Controls.input("Weekly");
}
```

```java
Node tree = StackPanelRegion.build(new StackPanel());
String focus = "daily";
```

[Part and region options](../annotations/composition.md) · [Layout events](../listeners-layout.md) · <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#stack(java.lang.String,org.egothor.savrita.ui.Node...)">Node.stack</a>
