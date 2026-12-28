# Menu

The gallery's Actions heading opens a Counter group. Count enables Reset. Keep these commands shared with the buttons or shortcuts that perform the same work.

![Menu in the widget gallery](../assets/screens/parts/menu.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

int[] count = {0};
Command increment = new Command("increment", "Count", () -> true, () -> count[0]++);
Command reset = new Command("reset", "Reset", () -> count[0] > 0, () -> count[0] = 0);
var group = new Controls.Group("Counter", java.util.List.of(increment, reset));
Controls.Menu menu = Controls.menu("Actions", java.util.List.of(group));
Node leaf = Node.leaf("actions", menu);
```

Use nonblank captions of at most 128 UTF-16 units. Each group copies 1–64 commands. Each level accepts 1–16 groups and up to 64 commands with unique IDs. The tree allows four levels and 256 items including separators.

## Configure a closed menu

| Method | Effect |
| --- | --- |
| `check("reset", () -> count[0] > 0)` | Draw a check marker from application state. |
| `radioGroup(ids, selectedId)` | Mark the ID supplied by a string supplier. Null or an unmatched ID leaves all clear. |
| `submenu("reset", groups)` | Replace activation with a child menu and return that menu. The parent supplies its label and availability. |
| `separatorBefore("reset")` | Insert a rule before a noninitial entry in fixed order. |
| `rotate(true)` | Keep the current entry at the top and retain selection across openings. Fixed order starts at the first entry. |
| `belowHeading()` | Place the dropdown beneath the heading. |
| `shortcuts(Map.of("reset", "F8"))` | Replace display hints. |
| `withShortcuts(keys)` | Add function-key hints for shared commands and retain unrelated hints. |

Choose one mark or submenu per entry. Mark suppliers only report state. The action changes it. Use `.menuItem`, `.menuItem:focus`, `.menuItem:disabled` and `.menuSeparator` to distinguish rows.

## Navigate

Enter opens the focused heading. Up and Down cycle past separators. Home and End jump to endpoints. Page Up and Page Down move by a viewport. Enter runs an enabled action and dismisses the menu. Right or Enter opens a submenu. Left or Escape dismisses the current level. Tab and Shift+Tab dismiss and traverse. Disabled commands stay visible.

Use `menu.opened()` to inspect visibility. `root.openMenu("actions")` focuses an eligible menu and remembers previous focus. For context actions, register a fresh menu with `root.context("table", menu)`. Call `root.popup()` to open the nearest association on the focused region or its ancestors. Dismissal restores focus.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.

## Inspect the open menu

Give the menu enough rows for its entries. To open it from code, focus its leaf and call `menu.open()`. `root.openMenu("actions")` also handles focus. A click on a command activates it. A click on a separator has no effect. The wheel moves the highlight and dismisses any open child menu.

=== "Reset disabled"

    ![Count is focused and Reset is unavailable](../assets/screens/parts/open-menu.webp)

=== "Reset enabled"

    ![Reset after invoking Count, reopening the menu and pressing Down](../assets/screens/parts/enabled-menu.webp)

The screenshots use `menu.withShortcuts(keys)` with F2 assigned to Count and F8 to Reset. Register the actual keys with `keys.bind(root)`. The menu displays shortcut labels independently of keyboard registration.
