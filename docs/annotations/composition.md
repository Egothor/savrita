# Generate a region at compile time

Use `@Region` to describe a container and `@Part` to identify its children. The processor generates a package-local companion that reads the supplied instance once per part and calls the ordinary layout factories. The application creates the instance and its controls. Compile with the processor and run with the core library and generated classes.

## Build a search panel

Save the following as `src/main/java/demo/SearchPanel.java`. See [external build instructions](processor.md) for the application layout.

```java
package demo;

import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;
import org.egothor.savrita.ui.View;

@Region(id = "search")
public final class SearchPanel {
    @Part(order = 0, cells = 1)
    public final View heading = Controls.label("Search");

    @Part(order = 1, id = "query")
    public final TextField term = new TextField("Term");

    public static void main(String[] args) {
        SearchPanel panel = new SearchPanel();
        Root root = new Root(SearchPanelRegion.build(panel), "query", 20, 4, new Theme(""));
        try (Automation session = new Automation(new Screen.Profile(60, 12, true), root)) {
            session.send(new Screen.Input(Screen.Key.TEXT, "alpha"));
            if (!"alpha".equals(panel.term.value())) {
                throw new AssertionError("Search field did not receive the input");
            }
            System.out.println(panel.term.value());
        }
    }
}
```

Run `gradle run -Pdemo=demo.SearchPanel`. The output is `alpha`. The first part reserves one row. The second part uses the explicit ID `query`, so the root focuses that field even though its Java name is `term`. The application retains the field reference and can read its current value on the owner thread.

## Choose a layout

A region defaults to a vertical split. Set `layout` to a member of `Compose.Layout` to change how children use the available cells.

| Layout | Behavior | Additional options |
| --- | --- | --- |
| `SPLIT` | Rows in part order | Set `horizontal = true` for columns. |
| `TABS` | One visible page with a tab strip | Assign `tabCaption` to direct children. |
| `STACK` | One active page without a tab strip | Select a child with `root.select(id, index)`. |
| `SCROLL` | Scroll along one axis | Use `horizontal = true` for horizontal scrolling. |
| `CANVAS` | Vertical content with overflow | Choose `Node.Overflow.SCROLL` or `Node.Overflow.PAGES`. |
| `FLOW` | Wrap children from left to right | Set horizontal and vertical gaps. |
| `GRID` | Place children on equal tracks | Specify automatic columns or a named template. |
| `DOCK` | Place optional edges around a flexible center | Assign a distinct `Node.Dock` position to each child. |

For a named grid, define a rectangular template with whitespace-separated IDs. A dot leaves one cell empty. Repeating an ID across adjacent cells creates one rectangular area. The declaration `@Region(id = "summary", layout = Compose.Layout.GRID, areas = {"title title", "list detail"})` places the title across both columns above the list and details. Each ID must identify a direct child in the resulting tree. A group wrapper changes the child's outer ID.

## Compose nested regions

Declare a nested region as a public class in the same package and expose it through an accessible instance field or a no-argument accessor marked with `@Part`. Its own `@Region.id` supplies the child ID. A supplied `Node` contributes its own ID and style. A `View` becomes a leaf whose ID defaults to the field or method name. For a region from another package, supply a detached `Node` through a typed factory.

Use `@Part(label = "Filters")` to wrap a child in a group. For a leaf named `query`, the generated group is `query-group` and the leaf remains `query`. Fixed allocation applies to the outer group. For localized captions, use `@Label` and pass a `UiOptions` instance to `SearchPanelRegion.build(panel, options)`.

## Validate the tree before attachment

- Declare between 1 and 255 parts directly on each region. The processor rejects inherited or hidden parts. Use distinct nonnegative order values. Gaps in the sequence are allowed.
- Supply non-null values through accessible instance fields or non-generic, no-argument instance methods that declare no exceptions. Use public fields for record bindings. A nested region cannot also implement `View`. A part whose declared type is `Node` must be a fresh, detached node.
- Use unique IDs and fresh view instances throughout the tree. The processor rejects cyclic declarations and duplicate known IDs. Generated code checks supplied nodes for conflicting IDs, shared views and existing ownership. The complete tree has a 256-node budget and a depth limit of 32. The root also accounts for its other layers.
- Keep IDs and style names compatible with the theme grammar. Use a letter followed by letters, digits, underscores or hyphens. The maximum length is 128 UTF-16 units.

Replace `Compose.build(panel)` with `SearchPanelRegion.build(panel)` in existing clients. For a dynamic layout, construct a `Node` directly. The generated build throws `IllegalArgumentException` if a supplied value violates the tree constraints. See the [declaration reference](reference.md) for every option.

## States, listeners and transitions

Composition creates the same tree and retains the supplied controls. Observe the actual widget for values and Root for focus, exposure, tabs, stack selection, divider movement and scrolling. There is no separate annotation event.

**Registration** `Root.observeNodes`, `Root.observeFocus`, `Root.observeTabs`, `Root.observeStack`, `Root.observeDivider`, `Root.observeScroll`. See the exact signatures, event fields and Java examples in [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows), [Tabs, stacks, dividers and scroll regions](../listeners-layout.md#tabs-stacks-dividers-and-scroll-regions). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Exposed --> Covered : layout loses last visible cell / NodeChange
    Covered --> Exposed : layout restores visible cells / NodeChange
```

```mermaid
stateDiagram-v2
    PageA --> PageB : select different stack page / StackChange
    TabA --> TabB : select eligible tab / TabSelection
```
