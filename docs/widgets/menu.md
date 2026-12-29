# Menu

A menu presents commands in a dropdown or a context popup. Each level can contain ordinary commands, disabled items, separators and submenus. A listener can show what an item does as soon as the user highlights it.

=== "File menu"

    ![A framed menu with Open highlighted, Edit disabled, Export leading to a submenu and Exit below a separator](../assets/screens/parts/menu-open.webp)

=== "Export submenu"

    ![The Export submenu highlights CSV and the help line describes the export before activation](../assets/screens/parts/menu-export.webp)

=== "Retro"

    ![The submenu overlaps the parent menu with a dark shadow along the right and bottom edges](../assets/screens/parts/menu-retro.webp)

## Create the menu

The example uses plain labels, a border and three shortcut hints. The shared commands supply the actions. Replace the sample callbacks with application logic.

```java
import org.egothor.savrita.ui.*;
import java.util.List;
import java.util.Map;

Command open = new Command("open", "Open", () -> true, () -> {});
Command edit = new Command("edit", "Edit", () -> true, () -> {});
Command export = new Command("export", "Export", () -> true, () -> {});
Command exit = new Command("exit", "Exit", () -> true, () -> {});
var files = new Controls.Group("File", List.of(open, edit, export, exit));
Controls.Menu menu = Controls.menu("File", List.of(files))
        .belowHeading().showGroups(false).bordered(true)
        .separatorBefore("exit")
        .shortcuts(Map.of("open", "F2", "edit", "⌘-A", "exit", "Alt-X"))
        .enabled("edit", false);

Command csv = new Command("csv", "CSV", () -> true, () -> {});
Command text = new Command("text", "Plain text", () -> true, () -> {});
Controls.Menu formats = menu.submenu("export",
        List.of(new Controls.Group("Format", List.of(csv, text))));
Node heading = Node.leaf("file", menu).size(1, 1, 0);
```

Use nonblank captions of at most 128 UTF-16 units. Each group copies 1–64 commands. Each level accepts 1–16 groups and up to 64 commands with unique IDs. The tree allows four levels and 256 items including separators. Call `formats.submenu(id, groups)` to nest another level.

## Availability and appearance

Use `menu.enabled("edit", true)` to enable Edit in this menu. Call it with `false` to disable the item. These changes apply while the menu is open or closed. The command's own availability predicate must also return true. A disabled item remains visible and can be highlighted for help, but it cannot run or open a submenu. To change availability across all presentations, update the shared predicate's state and invalidate the root.

| Method | Effect |
| --- | --- |
| `bordered(true)` | Draw a one-cell frame around the open menu. The default is frameless. A viewport too small for a frame and an item uses the frameless layout. |
| `showGroups(false)` | Show the label alone. By default the group name precedes it. |
| `submenu("export", groups)` | Return the child menu. The parent supplies its label and availability. Its action is bypassed. |
| `separatorBefore("exit")` | Insert a rule before a noninitial entry in fixed order. |
| `check("edit", checked)` | Draw a check marker using a boolean supplier. |
| `radioGroup(ids, selectedId)` | Mark the ID supplied by a string supplier. Null or an unmatched ID leaves all clear. |
| `rotate(true)` | Keep the current entry at the top and retain selection across openings. Fixed order starts at the first entry. |
| `belowHeading()` | Place the dropdown beneath the heading. |
| `shortcuts(hints)` | Replace display hints keyed by command ID. |
| `withShortcuts(keys)` | Add function-key hints for shared commands and retain unrelated hints. |

Configure borders, marks, separators and children while the level is closed. New submenus inherit the border and group-caption settings from their parent. Choose one mark or submenu per entry. Use `.popup`, `.menuItem`, `.menuItem:focus`, `.menuItem:disabled` and `.menuSeparator` to style the surface and rows.

Submenus overlap the parent by three columns when space permits. They open to the right or, near the right edge, to the left. The Retro theme sets `.popup { shadow: true }` for both levels. The shadow uses the same `.shadow` colors as a window and extends two cells to the right and one below. It preserves the underlying text and clips at the viewport edge. Monochrome profiles omit the shadow.

Labels align left and shortcuts align right. A submenu adds a right arrow. A narrow row clips the label to make room for the hint. The macOS Command symbol `⌘` appears as `@` in ASCII. These strings are display hints. Bind supported keys separately, for example through `Shortcuts.bind(root)`. Showing `⌘-A` does not add a key mapping to the terminal.

## Contextual help

Register a listener on the top menu to observe the entire tree. The example uses a status line to describe the highlighted command before the user activates it.

```java
var hints = Map.of("open", "Open a report.", "edit", "Edit this report.",
        "export", "Choose an export format.", "exit", "Close the application.",
        "csv", "Export rows as CSV.", "text", "Export a plain text report.");
String[] help = {""};
java.util.function.Consumer<Controls.Menu.Event> listener = event -> {
    switch (event.kind()) {
        case OPENED, HIGHLIGHTED -> help[0] = hints.get(event.command().id());
        case CLOSED -> help[0] = event.menu() == menu ? ""
                : menu.highlighted().map(c -> hints.get(c.id())).orElse("");
        case ACTIVATED -> help[0] = "";
    }
};
menu.addListener(listener);
Node panel = Node.rows("panel", heading,
        Node.leaf("body", Controls.text(() -> "")),
        Node.leaf("hint", Controls.text(() -> help[0])).size(1, 1, 0));
```

`event.menu()` identifies the level, `event.command()` identifies the item and `event.enabled()` reports its availability. IDs are local to each level. If levels reuse IDs, use the menu or command instance to disambiguate them. Callbacks run synchronously on the UI owner thread. Remove an observer with `menu.removeListener(listener)`.

## Menu states and listener events

The diagram describes one menu level. Each level is either closed or open. The highlight is a value within the open state. A parent stays open while a child is visible.

```mermaid
stateDiagram-v2
    direction LR
    Closed --> Open: OPENED
    Open --> Open: HIGHLIGHTED
    Open --> Closed: CLOSED
    Closed --> Closed: ACTIVATED
```

| Transition | Event | Cause and payload |
| --- | --- | --- |
| Closed → Open | `OPENED` | The menu opens. The event carries its initial item. |
| Open → Open | `HIGHLIGHTED` | Navigation, scrolling or pointer down changes the highlight. The event carries the new item. |
| Open → Closed | `CLOSED` | The level closes through dismissal, loss of focus or activation. The event carries its last item. |
| Closed → Closed | `ACTIVATED` | An enabled leaf command returns successfully after the tree closes. Only the originating level sends this event to its observers and ancestors. |

Opening a child sends its own `OPENED`. Closing the tree sends `CLOSED` from the deepest level outward, then `ACTIVATED` for a successful command. A repeated highlight, a separator or a cancelled pointer press sends no activation event. A listener can query `menu.highlighted()` for the current item, or an empty result while closed.

## Navigate and invoke

Enter opens the focused heading. Up and Down cycle past separators. Home and End jump to endpoints. Page Up and Page Down move by a viewport. Enter runs an enabled action. Right or Enter opens a submenu. Left or Escape dismisses the current level. Tab and Shift+Tab dismiss and traverse.

Pressing the mouse button on a row highlights it immediately. Releasing over the same enabled item runs it or opens its submenu. Releasing elsewhere cancels activation and retains the highlight. The frame and separators have no action. The wheel moves the highlight and dismisses any open child menu.

Use `menu.opened()` to inspect visibility. `root.openMenu("file")` focuses an eligible menu and remembers previous focus. For context actions, register a fresh menu with `root.context("table", menu)`. Call `root.popup()` to open the nearest association on the focused region or its ancestors. Dismissal restores focus.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.
