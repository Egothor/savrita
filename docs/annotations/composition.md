# Compose a region at runtime

Use `@Region` to describe a container and `@Part` to identify its children. The runtime composer reads a supplied object and builds a detached `Node` tree. It does not instantiate the object or its fields. A region-only application needs the core JAR and can omit annotation processing.

## Build a search panel

Save the following as `src/main/java/demo/SearchPanel.java`. See [external build instructions](processor.md) for the application layout.

```java
package demo;

import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Compose;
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
        Root root = new Root(Compose.build(panel), "query", 20, 4, new Theme(""));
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

Declare a nested region as a public class and expose it through a public instance field marked with `@Part`. Its own `@Region.id` supplies the child ID. A supplied `Node` similarly contributes its own ID and style. A field declared as a `View` becomes a leaf. Its ID defaults to the field name.

Use `@Part(label = "Filters")` to wrap a child in a group. For a leaf named `query`, the generated group is `query-group` and the leaf remains `query`. Fixed allocation applies to the outer group. For localized captions, use `@Label` and pass a `UiOptions` instance to `Compose.build(owner, options)`.

## Validate the tree before attachment

- Declare between 1 and 255 parts directly on each region. Inherited fields are outside the declaration. Use distinct nonnegative order values. Gaps in the sequence are allowed.
- Supply non-null values through accessible public instance fields. A nested region cannot also implement `View`. A part whose declared type is `Node` must be a fresh, detached node.
- Use unique IDs and fresh view instances throughout the tree. Cycles, aliases, duplicate IDs and already-owned nodes cause composition to fail. The composer checks the tree against a 256-node budget and a depth limit of 32. The root also accounts for its other layers.
- Keep IDs and style names compatible with the theme grammar. Use a letter followed by letters, digits, underscores or hyphens. The maximum length is 128 UTF-16 units.

When `Compose.build` raises `IllegalArgumentException`, inspect the named field or node first. A shared control instance, a generated group ID collision, or a child supplied in the wrong layout position often explains the failure. See the [declaration reference](reference.md) for every option.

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
