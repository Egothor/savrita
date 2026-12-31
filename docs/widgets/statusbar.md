# Status bar

A status bar combines clickable shortcuts, text and menus in one row. The left group starts at the left edge. The right group ends at the right edge. The bar stays outside keyboard traversal.

=== "Commands and menu"

    ![Modern Dark status bar with F2 Save, an open F8 File popup and a clock](../assets/screens/parts/status-menu.webp)

=== "Dialog help"

    ![Modern Dark New report dialog with F1 Help, a hint and the clock on the right](../assets/screens/parts/status-help.webp)

The standard application bar follows [runtime assignments](../commands.md#change-bindings-in-a-running-application). Unbinding a command with a menu or button placement removes its status item. A status-only command must keep a shortcut once assigned. A transaction that removes its last shortcut fails before changing the line. Restoring the key restores the item in placement order. The bar preserves registrations and reports layout and item changes on the next sample. Keyboard dispatch uses the new root assignments immediately. A custom layout owns its own shortcuts.

## Build a status bar

Create this control on the owner thread. Attach its leaf once and close the owning session when done. Supply the actual application actions in place of the sample callbacks.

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

StatusBar.Text clock = new StatusBar.Text("clock",
        () -> java.time.LocalTime.now().format(
                java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
StatusBar.Layout normal = new StatusBar.Layout(List.of(
        new StatusBar.Action(FunctionKey.F2, save),
        new StatusBar.Popup("file", FunctionKey.F8, file, () -> true)),
        List.of(clock));
StatusBar bar = new StatusBar(normal);
Node screen = Node.rows("screen", Node.leaf("input", Controls.input("Report")),
        Node.leaf("status", bar).size(1, 1, 0).style("surface", "footer"));
Root root = new Root(screen, "input", 48, 8, org.egothor.savrita.style.Theme.modernDark());
root.glyphs(org.egothor.savrita.render.GlyphSet.MODERN);
```

The layout copies both groups. Each group uses left-to-right order. Supply up to 64 elements with unique IDs and shortcuts. A popup needs its own [menu](menu.md). Its function key belongs to the popup. A menu assigned to a status popup cannot take a main heading shortcut. A text supplier returns one line of up to 4,096 UTF-16 units. For a clock, schedule a periodic invalidation on the owner thread. The bar reads the supplier when the view updates.

The right group reserves space first, starting at the right edge. The left group uses the remaining cells. An overflowing text item is clipped. A command or menu needs its complete width, including one cell on each side. The first item that cannot fit ends that group's layout. Only displayed shortcuts are active.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `new StatusBar(layout)`, `Controls.statusBar(layout)` | Required StatusBar.Layout. Use layout(Layout) to replace it at runtime. Null layouts fail. |
| `Layout(left, right)` | Two ordered lists, 0–64 items combined. Duplicate IDs, keys or popup menu instances raise IllegalArgumentException. |
| `Action(FunctionKey, Command)` | The shared command supplies the ID and availability. NONE is rejected. |
| `Text(String, Supplier<String>)` | Required ID, nonblank and at most 128 units. Supply up to 4,096 units on update. No input route. |
| `Popup(String, FunctionKey, Menu, BooleanSupplier)` | Required ID with the same bounds, unique key, fresh menu and availability predicate. The popup starts closed. |
| `Window.statusBar(Layout)` | No override initially. Pass null to restore the normal line. The top window’s override takes precedence. |

Use the [passive status view](selection.md) to display only a file selection. The generated desktop uses `@StatusText` and status placements from `@Action`. See [Counter](../getting-started.md#declare-the-desktop).

## Switch to contextual help

Use `bar.layout(layout)` to change the normal line. For a temporary change, attach the layout to a window. The active window's layout takes precedence. Closing it restores the previous window's layout or the normal line.

```java
StatusBar.Layout contextual = new StatusBar.Layout(List.of(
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

A status item matches the exact unmodified function key. F1 Help and Alt+H can invoke separate actions. Window management uses Alt+W, Alt+M, Alt+R and Alt+X. See [keyboard routing](../keyboard.md) for the order of local and application bindings.

For the `file` menu above, `file.observeInteractions(Consumer<Observation.MenuChange>)` reports open, highlight, dismissal and successful activation with target, level, menuId, kind, previous, current, dismissal and cause. `file.observeItems(Consumer<Observation.ItemChange>)` compares sampled availability and marks with target, menuId, commandId, previous, current and cause. The initial sample and unchanged samples are silent. Close the owner-thread subscriptions or let attachment retirement remove them.

For synchronous `Controls.Menu.Event(menu, kind, command, enabled)` callbacks, pair `addListener` with `removeListener` for all events, `addMenuListener` with `removeMenuListener` for opening and closing, or `addItemListener` with `removeItemListener` for highlight and activation. Remove the same consumer. Compatibility callback failures can propagate. See [menu delivery](../listeners-commands.md#menu-interaction-and-sampled-items).

## Observe the whole line

Use a line listener for a change of mode or layout. The initial update reports the current presentation with an empty previous state. Subsequent events carry the previous and current `LineState`, each with a mode and a layout. A clock tick, a command activation or a change in availability leaves the line state unchanged.

```java
java.util.function.Consumer<StatusBar.LineChange> lineListener =
        change -> System.out.println(change.current().mode());
Observation.Subscription line = root.own(bar, () -> bar.observeLine(lineListener));
```

The first update prints the current mode. Closing the dialog restores the normal mode on the next update. The root retires this registration with the attached bar. Call `line.close()` for early removal. For a generated binding, see the [status tracker](../annotations/listeners.md#observe-a-status-line).

```mermaid
stateDiagram-v2
    Initial --> Normal : first normal update / LineChange with empty previous
    Initial --> Contextual : first overridden update / LineChange with empty previous
    Normal --> Contextual : update with override / LineChange
    Contextual --> Normal : update after restore / LineChange
    Normal --> Normal : update changed layout / LineChange
    Contextual --> Contextual : update changed override / LineChange
```

Opening a window with an override changes Normal to Contextual. Closing it restores Normal unless the previous window also has an override. The loops represent a replacement layout within the same mode, for example when a nested dialog supplies different help.

## Observe individual elements

Register a listener before the first update. Each event identifies the element by ID. The snapshots carry its text and availability. On the first update, each element sends `ADDED`. Later updates report only changes. A clock tick changes the clock item alone.

```java
java.util.List<StatusBar.Event> changes = new java.util.ArrayList<StatusBar.Event>();
java.util.function.Consumer<StatusBar.Event> listener = changes::add;
Observation.Subscription items = root.own(bar, () -> bar.observeItem(listener));
```

Observers run on the UI owner thread. A line change is delivered before the associated item changes. Call `items.close()` for early removal. A direct `bar.observeItem(listener)` registration remains active until explicitly closed, even across detachment. For selection changes within a popup, use the [menu listener](menu.md#contextual-help).

## Element states and listener events

The diagram follows one ID across layout changes. Present elements carry their own text and availability. Menu open is a temporary interaction state of a popup item.

```mermaid
stateDiagram-v2
    Absent --> Present : update adds item / ADDED
    Present --> Absent : update removes item / REMOVED
    Present --> Present : update changes sample / CHANGED
    Present --> Present : successful command / ACTIVATED
    Present --> MenuOpen : open popup / MENU_OPENED
    MenuOpen --> Present : close popup / MENU_CLOSED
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

For a command-only line, replace the earlier `bar` with this view before attaching the tree. Bind a shortcut independently if you also need keyboard access.

```java
View commands = Controls.statusBar(java.util.Map.of(save, "F2"));
Node footer = Node.leaf("commands", commands).size(1, 1, 0);
```

![Compact F2 Save hint below the Report field, Modern Dark RGB](../assets/presentation/gb7-command-line.svg)

Use `Controls.statusBar(Map)` for a clickable hint, `Shortcuts.statusBar()` for the shortcut map or `ActionSet.statusBar()` for marked actions. The last returns passive empty text when no actions are marked. The Map overload has no item or line event. Observe routed commands on Root.

Use `.shortcut` for the whole entry, `.shortcutKey` for the enabled key and `.shortcutCaption` for the caption. The key is bold. On a bold monochrome surface the key also toggles underline. Dark uses gold keys and Retro uses dark red. Disabled entries use `.shortcut:disabled` throughout. Monochrome output prefixes disabled entries with a minus sign.

```css
.shortcut { color: #e4ecfc; background-color: #203d60 }
.shortcutKey { color: #ffcc62 }
.shortcut:disabled { color: #8b9bb1; dim: true }
```

## Contextual updates

For a custom view, draw a hint with the same theme styles and clipping. The first cell is reserved for the availability marker.

```java
View hint = canvas -> canvas.shortcut("F1", "Help", true);
```

Use a stable text item backed by a short help string. Change that string from focus, action selection and menu highlight callbacks, then invalidate the root. Keep the right-side clock or status item independent. A window override temporarily replaces the active layout. A modal without an override blocks underlying shortcuts. Shortcut activation requires a complete exposed slot. Clock changes generate item changes without replacing the line.

The modern workbench uses menu previews and inspector selection to update the visible hint. Its clock remains in the adjacent right-hand leaf. The current action remains subject to its availability predicate. The bar is outside focus traversal.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/StatusBar.html">StatusBar</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Shortcuts.html">Shortcuts</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/ActionSet.html">ActionSet</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

Use the Layout overload for line and item listeners. The Map overload and ActionSet.statusBar return a View with routed commands or empty text. They have no line or item channel. A Text item has sampled caption state, an Action has an invocation, and a Popup opens a menu. Observe the popup menu separately for highlights.

`LineChange(previous, current)` contains an optional previous line and the present mode and layout. `Event(id, kind, previous, current)` contains optional snapshots of text and enabled state. Legacy `addLineListener` and `addItemListener` callbacks run synchronously. Remove the same instance with `removeLineListener` or `removeItemListener`. Typed registrations have independent handles. Close the root when the session ends.

**Registration** `StatusBar.observeLine`, `StatusBar.observeItem`, `Root.observeCommands`. See the exact signatures, event fields and Java examples in [Status line and items](../listeners-commands.md#status-line-and-items), [Commands and action bars](../listeners-commands.md#commands-and-action-bars). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Normal --> Contextual : update with window override / LineChange
    Contextual --> Normal : update after restore / LineChange
```

```mermaid
stateDiagram-v2
    Absent --> Present : update adds item / ADDED
    Present --> Present : update changes sample / CHANGED
    Present --> Absent : update removes item / REMOVED
    Present --> Popup : activate available popup / MENU_OPENED
    Popup --> Present : dismiss / MENU_CLOSED
    Present --> Present : action succeeds / ACTIVATED
```
