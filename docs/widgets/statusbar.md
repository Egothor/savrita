# Status bar

A status bar combines clickable shortcuts, text and menus in one row. The left group starts at the left edge. The right group ends at the right edge. The bar stays outside keyboard traversal.

=== "Commands and menu"

    ![F2 Save and F8 File on the left, a clock on the right and the File menu above its shortcut](../assets/screens/parts/status-menu.webp)

=== "Dialog help"

    ![The New report dialog replaces the shortcuts with F1 Help and a hint while keeping the clock on the right](../assets/screens/parts/status-help.webp)

## Build a status bar

Use the following code on the session owner thread. Supply the actual application actions in place of the sample callbacks.

```java
import org.egothor.savrita.ui.*;
import org.egothor.savrita.terminal.FunctionKey;
import java.util.List;

Command save = new Command("save", "Save", () -> true, () -> {});
Command help = new Command("help", "Help", () -> true, () -> {});
Command open = new Command("open", "Open", () -> true, () -> {});
Command close = new Command("close", "Close", () -> false, () -> {});
Controls.Menu file = Controls.menu("File", List.of(
        new Controls.Group("File", List.of(open, close))))
        .showGroups(false).bordered(true);

var clock = new StatusBar.Text("clock",
        () -> java.time.LocalTime.now().format(
                java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
var normal = new StatusBar.Layout(List.of(
        new StatusBar.Action(FunctionKey.F2, save),
        new StatusBar.Popup("file", FunctionKey.F8, file, () -> true)),
        List.of(clock));
StatusBar bar = new StatusBar(normal);
Node screen = Node.rows("screen", Node.leaf("input", Controls.input("Report")),
        Node.leaf("status", bar).size(1, 1, 0).style("surface", "footer"));
```

The layout copies both groups. Each group uses left-to-right order. Supply up to 64 elements with unique IDs and shortcuts. A popup needs its own [menu](menu.md). A text supplier returns one line of up to 4,096 UTF-16 units. For a clock, schedule a periodic invalidation on the owner thread. The bar reads the supplier when the view updates.

The right group reserves space first, starting at the right edge. The left group uses the remaining cells. An overflowing text item is clipped. A command or menu needs its complete width, including one cell on each side. The first item that cannot fit ends that group's layout. Only displayed shortcuts are active.

## Switch to contextual help

Use `bar.layout(layout)` to change the normal line. For a temporary change, attach the layout to a window. The active window's layout takes precedence. Closing it restores the previous window's layout or the normal line.

```java
var contextual = new StatusBar.Layout(List.of(
        new StatusBar.Action(FunctionKey.F1, help),
        new StatusBar.Text("hint", () -> "| Enter a report name")),
        List.of(clock));

Root.Window dialog = root.open(
        Node.rows("dialog", Node.leaf("name", Controls.input("Name")))
                .style("split", "dialog"),
        "name", new org.egothor.savrita.layout.Rect(3, 1, 38, 4), true)
        .title("New report").statusBar(contextual);
```

The base tree must contain the bar. Leave its row visible below the dialog. Pass null to `dialog.statusBar(null)` to remove the override. A modal window without an override blocks access to the underlying shortcuts.

## Invoke a command or open a menu

Click a displayed shortcut or press its function key. Both paths use the same command and recheck availability. A disabled command stays visible but cannot run. A popup opens above its entry and preserves the original focus. At the top of the screen it opens below instead. Escape closes it.

Function keys share the [mnemonic mappings](../keyboard.md). F1 maps to Alt+H. F5–F7 are reserved for window management. Inside a floating window, the window's own bindings take precedence and F4 and F9 remain available for window and context navigation. Use other keys for the window's status shortcuts.

## Observe the whole line

Use a line listener for a change of mode or layout. The initial update reports the current presentation with an empty previous state. Subsequent events carry the previous and current `LineState`, each with a mode and a layout. A clock tick, a command activation or a change in availability leaves the line state unchanged.

```java
java.util.function.Consumer<StatusBar.LineChange> lineListener =
        change -> updateHelpContext(change.current().mode());
bar.addLineListener(lineListener);
```

Here `updateHelpContext` is an application callback. Remove the observer with `bar.removeLineListener(lineListener)`.

```mermaid
stateDiagram-v2
    direction LR
    Normal --> Contextual: LineChange
    Contextual --> Normal: LineChange
    Normal --> Normal: LineChange
    Contextual --> Contextual: LineChange
```

Opening a window with an override changes Normal to Contextual. Closing it restores Normal unless the previous window also has an override. The loops represent a replacement layout within the same mode, for example when a nested dialog supplies different help.

## Observe individual elements

Register a listener before the first update. Each event identifies the element by ID. The snapshots carry its text and availability. On the first update, each element sends `ADDED`. Later updates report only changes. A clock tick changes the clock item alone.

```java
var changes = new java.util.ArrayList<StatusBar.Event>();
java.util.function.Consumer<StatusBar.Event> listener = changes::add;
bar.addItemListener(listener);
```

Observers run synchronously on the UI owner thread. A line change is delivered before the associated item changes. Remove an observer with `bar.removeItemListener(listener)`. For selection changes within a popup, use the [menu listener](menu.md#contextual-help).

## Element states and listener events

The diagram follows one ID across layout changes. Present elements carry their own text and availability. Menu open is a temporary interaction state of a popup item.

```mermaid
stateDiagram-v2
    direction LR
    Absent --> Present: ADDED
    Present --> Absent: REMOVED
    Present --> Present: CHANGED / ACTIVATED
    Present --> MenuOpen: MENU_OPENED
    MenuOpen --> Present: MENU_CLOSED
```

| Event | Cause | Snapshots |
| --- | --- | --- |
| `ADDED` | An ID enters the layout. | Current only |
| `CHANGED` | Text or availability changes, including enabled to disabled and the reverse. | Previous and current |
| `REMOVED` | An ID leaves the layout. | Previous only |
| `ACTIVATED` | The command completes successfully. | Same item before and after the action |
| `MENU_OPENED` | The popup opens. | Same item |
| `MENU_CLOSED` | The popup closes. | Same item |

An unchanged update, a click on plain text or an attempt to invoke a disabled command sends no activation event. A command that changes its availability can produce `ACTIVATED` followed by `CHANGED` on the next update.

## Command-only lines

For a fixed list of display hints, `Controls.statusBar(Map<Command, String>)` copies 1–64 mappings in iteration order. Each nonblank hint is limited to 128 UTF-16 units. A complete entry uses the widths of its hint and command label plus three cells. Bind these keys separately or use `Shortcuts.statusBar()` with `keys.bind(root)`.

Use `.shortcut` for the whole entry and `.shortcutKey` for the enabled key alone. The key is bold. Dark uses gold keys and Retro uses dark red. Disabled entries use `.shortcut:disabled` throughout. Monochrome output prefixes disabled entries with a minus sign.

```css
.shortcut { color: #e4ecfc; background-color: #203d60 }
.shortcutKey { color: #ffcc62 }
.shortcut:disabled { color: #8b9bb1; dim: true }
```
