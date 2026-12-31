# Tabs

![Tabs in the widget gallery](../assets/screens/parts/charts.webp)

The gallery uses a tab strip to switch between chart presentations. Each tab owns a separate page.

```java
import java.util.*;
import org.egothor.savrita.ui.*;

Node tabs = Node.tabs("reports",
        Node.leaf("daily", Controls.input("Daily total")).tabCaption("Daily"),
        Node.leaf("weekly", Controls.input("Weekly total")).tabCaption("Weekly"));
```

`Node.tabs(id, pages...)` displays a focusable tab strip and one active page. Page IDs are the default captions. Set a nonblank single-line `tabCaption` before transferring the tree. With the strip focused, arrows move among eligible pages and Home or End selects an endpoint. `root.select(id, index)` chooses an available page by its zero-based index. Use `Node.stack` for the same page model without a tab strip.

Supply 1–256 pages. The first available page starts active. Focus the strip and press Right to switch to Weekly. Press Tab to enter its field. To restore Daily from a command, call `root.select("reports", 0)`. Set `tabOrder(priority)` before transfer to change traversal order. Lower nonnegative priorities come first. Equal priorities retain depth-first order.

## Switch pages and style the strip

Click a visible enabled caption or use Left and Right while the strip has focus. Up and Down also navigate. Hidden pages disappear and disabled pages remain visible but are skipped. The strip keeps the active caption in view, fitting preceding captions where possible. Each caption needs four cells in addition to its text. A narrow strip shows a directional indicator wherever more visible pages extend beyond the allocation.

=== "Daily with strip focus"

    ![Daily has focus while Weekly is available](../assets/screens/parts/tabs-first.webp)

=== "Weekly with editor focus"

    ![Weekly is selected and its input has focus](../assets/screens/parts/tabs-second.webp)

Modern strips use `.tab` with `:selected` for the active page and both `:selected` and `:focus` while the strip has focus. A leading asterisk identifies the active page, a chevron shows strip focus and a minus marks disabled pages. The default `Node.TabStyle.BOXED` brackets each caption. Use `tabs.tabStyle(Node.TabStyle.UNDERLINE)` before transfer for an unboxed strip with an underline on monochrome profiles or `ANGLED` for the original shape. Narrow strips indicate clipped ends. Legacy catalogues retain the original style.

Read `root.selectedTab("reports")` for the current attachment, or null before selection. Register `root.observeTabs("reports", listener)` for `Observation.TabSelection` and `Observation.TabAvailability`. Selection includes old and new qualified IDs, including fallback on layout and replacement with the same local ID. Availability reports local enabled and shown flags. Use `root.observeFocus` for keyboard focus. A click on the current caption produces no new selection. The subscription ends on strip replacement or closure.

## Selection and availability

| Setting | Contract |
| --- | --- |
| `Node.tabs(String id, Node... pages)` | Required unique ID and 1–256 fresh ordered pages. First available page active. |
| `tabCaption(String caption)` | Page ID by default. Override with a nonblank single line up to 128 UTF-16 units. |
| `tabStyle(Node.TabStyle style)` | BOXED by default. Set UNDERLINE or ANGLED on an unattached strip. A non-tab or attached node raises `IllegalArgumentException`. |
| `tabOrder(int priority)` | Default `Integer.MAX_VALUE`, nonnegative. Lower ranks first. |
| `root.select(String id, int index)` | Live, zero-based child index. Hidden, disabled or out-of-range pages raise `IllegalArgumentException`. |

Use the [layout setup](../layout.md#run-a-layout-example) with `tabs` as the tree and `reports` as the focus ID. After initial allocation, the first selection below prints `weekly`. Repeating the selection is silent.

```java
try (Observation.Subscription changes = root.observeTabs("reports", event -> {
    if (event instanceof Observation.TabSelection selected) {
        System.out.println(selected.after().id());
    }
})) {
    root.select("reports", 1);
    root.select("reports", 1);
}
```

`TabSelection(strip, before, after, cause)` may have a missing before or after target. `TabAvailability(strip, page, wasEnabled, wasShown, enabled, shown, cause)` tracks local changes. Both use scoped targets. No replay. The owner closes the subscription or detachment retires it. Reentrant changes queue in delivery order and observer failures are isolated.

For generation, use [@Region](../annotations/composition.md) with `layout = Compose.Layout.TABS` and set `@Part.tabCaption` on each page. The companion builds the strip. Configure `tabStyle` on the returned strip before transferring it. See <a href="../../javadoc/core/org/egothor/savrita/ui/Node.html#tabs(java.lang.String,org.egothor.savrita.ui.Node...)">Node.tabs</a> and <a href="../../javadoc/core/org/egothor/savrita/ui/Root.html#observeTabs(java.lang.String,java.util.function.Consumer)">Root.observeTabs</a>.

In the legacy strip use `.tab` for all captions. The classes `.tab0` through `.tab3` repeat by page index. The active page uses `:focus` while the strip has focus and `:selected` when the focus moves to its editor. Disabled pages use `:disabled`.

```css
.tab0 { background-color: #164a8a; color: white }
.tab1 { background-color: #006744; color: white }
.tab:focus { background-color: #ffcd72; color: black }
.tab:selected { background-color: #71edcd; color: black }
.tab:disabled { background-color: #36445a; color: #a7bbcd }
```

Angled edges require Unicode, an explicit color palette and a contrast ratio of at least 2 between the mapped tab and surface fills. Otherwise the strip uses slashes. Monochrome and unknown palettes put a `>` before the active caption.

## States, listeners and transitions

Observe page selection and page availability on the strip. A disabled or hidden page can force fallback. A same-name replacement has a new attachment identity. Selecting the page does not run an action. Focus inside the page is separate.

**Registration** `Root.observeTabs`. See the exact signatures, event fields and Java examples in [Tabs, stacks, dividers and scroll regions](../listeners-layout.md#tabs-stacks-dividers-and-scroll-regions). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    PageA --> PageB : select or navigate to eligible tab / TabSelection
    PageB --> PageA : fallback changes active tab / TabSelection
    PageA --> NoneAvailable : no eligible tab / TabSelection
    NoneAvailable --> PageA : reconcile eligible tab / TabSelection
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / TabAvailability
    Disabled --> Enabled : enabled true / TabAvailability
    Shown --> Hidden : visible false / TabAvailability
    Hidden --> Shown : visible true / TabAvailability
```

## Restore a selection

Register the strip ID in [WorkspaceLayout](workspace.md). The saved page is the
selected attachment's local ID. Two windows may both contain `tabs` and `weekly`.
Restoration resolves the current page in the registered window, checks availability
and calls `select` with its current index. A missing, hidden or disabled page leaves
the current choice alone and reports `tab unavailable`. Layout selects the first
eligible page if the previous selection is unavailable. Focus follows the ordinary
page transition. No page data or focus handle crosses sessions.

```text
saved page → available → select → reconcile focus
           → unavailable → report → retain eligible selection or fall back
```

![Weekly selected in Sales and Daily in Orders](../assets/presentation/gb4-restored.svg)
