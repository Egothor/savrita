# SplitPane

Use `Node.splitPane(id, horizontal, first, second)` for two adjustable panes.
The horizontal flag is required. True puts the first pane on the left. False
puts it above the second. Both children are required. The divider takes one
cell on the split axis and uses the existing theme and glyph policy.

```java
import org.egothor.savrita.ui.*;

Node split = Node.splitPane("pane", true,
        Node.leaf("left", Controls.input("Left")),
        Node.leaf("right", Controls.input("Right")));
```

Transfer the tree to a root and resolve the live attachment after activation.

```java
Observation.Target pane = root.dividerTarget("pane");
root.preferDivider(pane, 20);
int requested = root.preferredDivider(pane);
int allocated = root.effectiveDivider(pane);
```

| State | Contract |
| --- | --- |
| Preferred | First pane cells, 0–65535. Default and reset value -1 centers using integer division. |
| Effective | Last allocation, -1 before first layout. Excluding the divider, each side gets at least one cell when two fit. With fewer cells the existing allocation allows a zero-length side. |
| Ownership | Active root scope and current generation only. Missing, foreign, retired or non-split targets and invalid values throw `IllegalArgumentException`. Closed roots and off-owner calls throw `IllegalStateException`. |
| Construction | Unique ID, required boolean and exactly two fresh children. Null children raise `NullPointerException`. Apply [node settings](../layout.md#node-settings) before attachment. |

Use the [layout setup](../layout.md#run-a-layout-example) with `split` and initial focus `left`. A 41-column allocation with no padding or border gives 20 cells to each pane. After the first update, focus the divider with `root.focus("pane")`. On ASCII profiles, the divider uses a rule glyph. For the vertical arrangement pass false and use rows as the unit. This factory is direct. A generated region can take a fresh split as a `@Part`.

```text
request → layout → clamp → effective change → DividerChange
                    ↓
             resize → recompute from request
```

Focus the divider and use Left or Up to subtract a cell, Right or Down to add
one. Drag the divider on a mouse-capable profile. An effective move remembers
the resulting position. A clamped move that changes nothing preserves the old
request. The setter can change the preference alone. A hidden or disabled
divider is unavailable for interaction.

```java
try (Observation.Subscription listener = root.observeDivider("pane", change ->
        System.out.println(change.axis() + " " + change.before() + " → " + change.after()))) {
    root.preferDivider(root.dividerTarget("pane"), 12);
    root.update(box, Palette.MONO);
}
```

Insert this block after the first update in the linked layout setup. Use its imports and `box` with a 41 × 4 allocation. The request reserves 12 cells for the first pane. The listener reports 20 → 12. Close it only after the operation. Observer failures are isolated and reentrant events queue in registration order. See [delivery](../listeners.md#delivery-and-lifetime).

The owner receives `Observation.DividerChange(target, axis, before, after, cause)`
after allocation, without replay or first-allocation notification. Pointer,
keyboard, programmatic and layout causes follow the normal delivery rules.
No-op requests and repaint alone produce no event. Replacement or closure
retires the listener. The [workspace example](workspace.md) uses direct
construction with either counter startup route.

![ASCII profile at 24 by 8 with a temporarily clamped split](../assets/presentation/gb4-small.svg)

<a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#splitPane(java.lang.String,boolean,org.egothor.savrita.ui.Node,org.egothor.savrita.ui.Node)">Node.splitPane</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Root.html#observeDivider(java.lang.String,java.util.function.Consumer)">Root.observeDivider</a>
