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

Labels align left and shortcuts align right. A narrow row clips the label to make room for the hint. The macOS Command symbol `⌘` appears as `@` in ASCII. These strings are display hints. Bind supported keys separately, for example through `Shortcuts.bind(root)`. Showing `⌘-A` does not add a key mapping to the terminal.

### Submenu indicators

The indicator follows the shortcut, if present. Set it on the menu containing the submenu entries. The change applies even while the menu is open. New child menus inherit the setting and can override it for their own entries.

```java
menu.submenuIndicator(Controls.Menu.SubmenuIndicator.CHEVRON);
```

| `Controls.Menu.SubmenuIndicator` | Unicode | With a shortcut |
| --- | --- | --- |
| `TRIANGLE` (default) | `▶` | `F2 ▶` |
| `MIDLINE_ELLIPSIS` | `⋯` | `F2 ⋯` |
| `ELLIPSIS` | `…` | `F2 …` |
| `VERTICAL_ELLIPSIS` | `⋮` | `F2 ⋮` |
| `CHEVRON` | `❯` | `F2 ❯` |
| `ANGLE` | `⟩` | `F2 ⟩` |

All six indicators occupy one cell. ASCII uses `>` for every style. A directional symbol makes a submenu easy to distinguish from an action that opens a dialog, for which a trailing ellipsis is common.

## Checkboxes and radio items

The Example workbench uses both kinds of marks in the **Display** menu. A command changes the application state. The menu reads that state when it paints the marks. Moving the highlight alone leaves the settings unchanged.

### Independent checkboxes

Open **Display → Editor options**. Word wrap and Line numbers can be switched independently. Press Enter on Word wrap and reopen the submenu to see both checks.

=== "Before toggling Word wrap"

    ![Word wrap is highlighted and unchecked. Line numbers is checked.](../assets/screens/parts/menu-editor-checks.webp)

=== "After toggling Word wrap"

    ![Both Word wrap and Line numbers are checked.](../assets/screens/parts/menu-editor-both.webp)

```java
boolean[] wrap = {false};
boolean[] numbers = {true};
Command wordWrap = new Command("wrap", "Word wrap", () -> true,
        () -> wrap[0] = !wrap[0]);
Command lineNumbers = new Command("numbers", "Line numbers", () -> true,
        () -> numbers[0] = !numbers[0]);
Controls.Menu editor = Controls.menu("Editor options", List.of(
        new Controls.Group("Editor", List.of(wordWrap, lineNumbers))))
        .check("wrap", () -> wrap[0])
        .check("numbers", () -> numbers[0]);
```

Each `check` takes the local command ID and a boolean supplier. Unicode uses one cell for the checked box `☑` or the empty box `☐`. ASCII uses `[x]` and `[ ]`. A disabled command keeps its mark.

The checked box includes U+FE0E (Text Presentation Selector) to request a text glyph. The terminal and font determine whether that request is honored.

### Optional partial selection

Use `checkState` for an item that represents several settings. Here the command enables both options when either is off and disables both when both are on. Add this command to the Editor group and register its mark before opening the menu.

```java
Command all = new Command("all", "All options", () -> true, () -> {
    boolean enable = !(wrap[0] && numbers[0]);
    wrap[0] = enable;
    numbers[0] = enable;
});
// Include all in the group alongside wordWrap and lineNumbers.
editor.checkState("all", () -> {
    if (wrap[0] != numbers[0]) {
        return Controls.Menu.CheckState.MIXED;
    }
    return wrap[0] ? Controls.Menu.CheckState.CHECKED : Controls.Menu.CheckState.UNCHECKED;
});
```

With only Line numbers enabled, All options shows `⊟` or `[-]` in ASCII. The supplier determines the mark on each paint. The command determines what happens on activation. Individual `check` entries still have two states.

Choose a Unicode set with `editor.checkStyle(Controls.Menu.CheckStyle.SHADED)`. The setting applies to this level and is inherited by new submenus. ASCII always uses the last row.

| Style | Unchecked | Checked | Mixed |
| --- | --- | --- | --- |
| `BALLOT` (default) | ☐ | ☑︎ | ⊟ |
| `CROSS` | ☐ | ☒ | ⊟ |
| `SQUARE` | □ | ■ | ▣ |
| `SHADED` | □ | ▣ | ▨ |
| `MEDIUM` | ◻ | ◼ | ▣ |
| `BOX` | ⊡ | ⊠ | ⊟ |
| ASCII | `[ ]` | `[x]` | `[-]` |

### One choice from a radio group

Open **Display → Theme** and move down to Light. The highlighted row shows where Enter will act. The circle with a central dot still marks Dark, the active theme. Press Enter to apply Light.

![Dark has a dot inside its circle. Light is highlighted with an empty circle.](../assets/screens/parts/menu-theme-radio.webp)

```java
String[] selected = {"theme-Dark"};
List<Command> choices = List.of("Dark", "Light", "Limited", "Retro").stream()
        .map(name -> new Command("theme-" + name, name, () -> true,
                () -> selected[0] = "theme-" + name))
        .toList();
Controls.Menu themes = Controls.menu("Theme", List.of(
        new Controls.Group("Theme", choices)))
        .radioGroup(choices.stream().map(Command::id).toList(), () -> selected[0]);
```

The example stores the selected ID. In the workbench, the command also applies the theme through `root.theme(...)`. The supplier returns a **command ID**, such as `theme-Dark`. A null or unmatched ID leaves all circles empty. The default `CIRCLES` style uses `◉` and `◯`. Use `themes.radioStyle(Controls.Menu.RadioStyle.DOTS)` for `●` and `○`. ASCII uses `(*)` and `( )`.

To place either group inside another menu, use `parent.submenu(id, groups)` in place of `Controls.menu(label, groups)` and configure the returned child in the same way. A command can have one check, one radio group or one submenu.

## Contextual help

Register observers on the top menu to follow the entire tree. The example uses a status line to describe the highlighted command before the user activates it. One listener handles opening and closing. The other follows the highlighted item.

```java
var hints = Map.of("open", "Open a report.", "edit", "Edit this report.",
        "export", "Choose an export format.", "exit", "Close the application.",
        "csv", "Export rows as CSV.", "text", "Export a plain text report.");
String[] help = {""};
java.util.function.Consumer<Controls.Menu.Event> levels = event -> {
    if (event.kind() == Controls.Menu.Kind.OPENED) {
        help[0] = hints.get(event.command().id());
    } else {
        help[0] = event.menu() == menu ? ""
                : menu.highlighted().map(c -> hints.get(c.id())).orElse("");
    }
};
java.util.function.Consumer<Controls.Menu.Event> items = event -> {
    if (event.kind() == Controls.Menu.Kind.HIGHLIGHTED) {
        help[0] = hints.get(event.command().id());
    }
};
menu.addMenuListener(levels);
menu.addItemListener(items);
Node panel = Node.rows("panel", heading,
        Node.leaf("body", Controls.text(() -> "")),
        Node.leaf("hint", Controls.text(() -> help[0])).size(1, 1, 0));
```

`event.menu()` identifies the level, `event.command()` identifies the item and `event.enabled()` reports its availability. IDs are local to each level. If levels reuse IDs, use the menu or command instance to disambiguate them. Callbacks run synchronously on the UI owner thread.

| Register | Events | Unregister |
| --- | --- | --- |
| `addMenuListener(levels)` | `OPENED`, `CLOSED` | `removeMenuListener(levels)` |
| `addItemListener(items)` | `HIGHLIGHTED`, `ACTIVATED` | `removeItemListener(items)` |
| `addListener(listener)` | All four | `removeListener(listener)` |

Each registration covers the selected menu and its descendants. Repeating the same registration has no effect. Registering the same callback for all events and for a subset delivers matching events twice, once per registration.

## Menu states and listener events

The diagram describes one menu level. Each level is either closed or open. A parent stays open while a child is visible. The menu listener observes transitions between these states. The item listener observes the two loops.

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
