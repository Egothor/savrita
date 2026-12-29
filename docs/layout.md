# Layout and focus

A `Node` describes a leaf or container. A `Root` owns the tree and keeps the focus, window scopes and current projection. Build and configure nodes before transferring them. After transfer, change visibility, selection and other live properties through the root or the control itself.

## Compose a responsive view

Use the following fragment with a `TextField` called `query` and an independent results view. Give the input a fixed allocation and allow the result pane to use the remaining rows.

```java
Node screen = Node.rows("search",
        Node.leaf("query", query).size(2, 2, 0),
        Node.leaf("results", results).size(3, 10, 1))
        .style("split", "panel");
Root root = new Root(screen, "query", 40, 8,
        new Theme(".panel { separation: line }"));
```

`size(minimum, preferred, weight)` describes the child along its parent's axis. Content sizes exclude the child's padding and border. Each argument is in 0–65,536, with preferred at least minimum. Zero weight prevents a child from taking a share of surplus space. The layout first reserves structural minima, then works toward preferences and distributes remaining space by weight. An insufficient viewport clips content.

For multiple alternatives, attach one to four `Node.Variant` descriptors to a split. The first feasible alternative wins. Each descriptor supplies a `Layout.Variant` and distinct child indices. Keep the same set of essential action IDs across alternatives. Index −1 selects the last focused branch, initially the first. If none fits, the final alternative clips.

## Choose a container

| Factory | Geometry and interaction |
| --- | --- |
| `rows`, `columns` | Vertical or horizontal splits with ordered children. |
| `flow` | Wraps items in declaration order. Preferred width determines placement. |
| `grid` | Equal columns with row-major placement, or a rectangular template of child IDs. |
| `dock` | Requires `Dock.CENTER`. Optional top, left, right and bottom regions reserve their preferred edge sizes. |
| `splitPane` | Two regions separated by an adjustable divider. The horizontal flag selects a left and right arrangement. |
| `group` | Adds a label row above a vertical group. |
| `stack` | Displays one page. Change it with `root.select(id, index)`. |
| `tabs` | Adds a keyboard-accessible tab strip. Use `tabCaption` to display a different caption from the page ID. |
| `scroll` | Provides a viewport along one axis. Configure wheel increments with `wheelStep`. |
| `canvas` | Places a sequence of children in a scrolling or paged viewport. Select `Node.Overflow.PAGES` for discrete pages. |

Packed layouts take horizontal and vertical gaps in 0–256 cells. Grid templates use whitespace-separated IDs and a dot for an empty cell. Repeated IDs form rectangular areas. The first control below spans two columns.

```java
Node panel = Node.grid("panel", new String[]{"title title", "name code"}, 2, 1,
        Node.leaf("title", Controls.label("Account")),
        Node.leaf("name", Controls.input("Name")),
        Node.leaf("code", Controls.input("Code")));
```

A root admits up to 16 trees, with 256 nodes in total and 32 levels per tree. A node ID identifies the element within its tree. Use unique identifiers that start with an ASCII letter and contain only letters, digits, underscores or hyphens. The tree and each view instance have one owner. Share application state through commands or a model rather than reusing a leaf in multiple positions.

## Control traversal and visibility

The fallback ID identifies a focusable leaf, tab strip or scroll region. Set `tabOrder` on a leaf or tab strip before transfer to prioritize traversal independently of geometry. An input handler on a node can consume a key before it reaches enclosing scopes. Keep application-wide shortcuts separate from editor-specific input.

| Operation | Effect |
| --- | --- |
| `root.focus("name")` | Requests an eligible target in the current scope and reveals its branch. |
| `root.focusBase("name")` | Activates the base tree when no modal blocks it. |
| `root.visible("panel", false)` | Hides a subtree and releases its allocation. |
| `root.enabled("panel", false)` | Prevents interaction with the subtree. |
| `root.select("tabs", 1)` | Selects the second available page by its zero-based index. |
| `root.scroll("log", 20)` | Moves to an absolute offset after layout. The value is clamped. |
| `root.offset("log")` | Reads the current offset in cells. |
| `root.replace("results", replacement)` | Exchanges a subtree for a fresh one. |
| `root.remove("results")` | Removes the subtree, subject to the tree's structural constraints. |

## Implement a custom view

A `View` is a leaf. It can expose its structural minimum through `measure`, receive a clipped allocation in `update` and draw through `paint`. A zero rectangle signals that the leaf is hidden. A canvas is valid only for the current callback.

```java
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.View;

final class Counter implements View {
    private int count;

    @Override public boolean handle(Screen.Input input) {
        if (input.key() != Screen.Key.ENTER) {
            return false;
        }
        count++;
        return true;
    }

    @Override public void paint(Canvas canvas) {
        canvas.text(0, "Count: " + count);
    }
}
```

Input dispatch schedules presentation. For a state change outside input handling, retain the owner-thread signal supplied to `attach(Invalidation)`. Call `run()` for a full update, `content()` for paint-only changes or `region(rect)` for a local rectangle. Include both cells of any changed wide glyph. Use a full update when layout or focus eligibility changes. Never block or mutate the hierarchy while painting.

## States, listeners and transitions

Rows, columns, group, flow, grid, dock and canvas allocate children. Their geometry and style have no independent event. Observe effective focus, availability and exposure on Root. A stack changes its active page without a tab strip. A split pane reports the effective first-pane length after allocation. Tabs and scroll regions have their own channels. Changing a responsive variant can change exposure without changing the model.

**Registration** `Root.observeFocus`, `Root.observeScope`, `Root.observeNodes`, `Root.observeTabs`, `Root.observeScroll`, `Root.observeStack`, `Root.observeDivider`. See the exact signatures, event fields and Java examples in [Root focus, exposure and windows](listeners-layout.md#root-focus-exposure-and-windows), [Tabs, stacks, dividers and scroll regions](listeners-layout.md#tabs-stacks-dividers-and-scroll-regions). [Delivery and removal](listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    PageA --> PageB : select or focus different stack page / StackChange
    PageB --> PageA : fallback changes page / StackChange
```

```mermaid
stateDiagram-v2
    Position --> Position : keyboard or drag then layout / DividerChange if moved
    Position --> Clamped : resize changes allocation / DividerChange
```

```mermaid
stateDiagram-v2
    Exposed --> Covered : layout loses last visible cell / NodeChange
    Covered --> Exposed : layout restores visible cells / NodeChange
```
