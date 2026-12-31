# Menu

A menu presents commands in a dropdown or a context popup. Each level can contain ordinary commands, disabled items, separators and submenus. A listener can show what an item does as soon as the user highlights it.

=== "File menu"

    ![Modern Dark File menu with Open highlighted, Edit disabled, Export leading to a submenu and Exit below a separator](../assets/screens/parts/menu-open.webp)

=== "Export submenu"

    ![Modern Dark Export submenu with CSV highlighted and its help line visible](../assets/screens/parts/menu-export.webp)

=== "Retro"

    ![Retro Export submenu overlapping the parent menu with a dark shadow](../assets/screens/parts/menu-retro.webp)

## Create the menu

The example uses plain labels, a border and three shortcut hints. Continue with the same imports and variables in the examples below. The shared commands supply the actions. Replace the sample callbacks with application logic.

```java
import org.egothor.savrita.ui.*;
import java.util.List;
import java.util.Map;

Command open = new Command("open", "Open", () -> true, () -> {});
Command edit = new Command("edit", "Edit", () -> true, () -> {});
Command export = new Command("export", "~Export", () -> true, () -> {});
Command exit = new Command("exit", "Exit", () -> true, () -> {});
Controls.Group files = new Controls.Group("File", List.of(open, edit, export, exit));
Controls.Menu menu = Controls.menu("~File", List.of(files))
        .belowHeading().showGroups(false).bordered(true)
        .separatorBefore("exit")
        .shortcuts(Map.of("open", "F2", "edit", "⌘-A", "exit", "Alt-X"))
        .enabled("edit", false);

Command csv = new Command("csv", "~CSV", () -> true, () -> {});
Command text = new Command("text", "Plain text", () -> true, () -> {});
Controls.Menu formats = menu.submenu("export",
        List.of(new Controls.Group("Format", List.of(csv, text))));
Node heading = Node.leaf("file", menu).size(1, 1, 0);
```

Use nonblank captions of at most 128 UTF-16 units. Each group copies 1–64 commands. Each level accepts 1–16 groups and up to 64 commands with unique IDs. The tree allows four levels and 256 items including separators. Call `formats.submenu(id, groups)` to nest another level. The captured File menu uses Ctrl-A for Edit. The example uses a different display hint to demonstrate ASCII conversion.

From an editor, press Alt+F to open File, E to open Export and C to run CSV. Lowercase letters work too. Each menu level owns its own letters. Escape closes one level at a time. Activating a leaf closes the entire menu and restores the previous focus. A disabled item can receive the highlight. Its action stays inactive.

The menu reads one marked letter at a time. A single plain letter works only while its menu is open. An Alt letter also works at that level. Bracketed paste and function keys cannot select items by letter. Duplicate letters in the same level fail when you construct the menu. A child can reuse a parent's letter. At the main level a marked item takes priority over a matching group heading. A heading letter alone moves the highlight to that group's first item.

## Responsive menu bar

Use `Node.menuBar` for an ordered row of ordinary menu leaves. The bar measures the captions in terminal cells. It shows the full text when it fits, then shares the remaining cells across the headings. A shortened caption keeps its marked letter, even when the letter occurs near the end.

```java
Controls.Menu recording = Controls.menu("~Recording", List.of(
        new Controls.Group("Recording", List.of(
                new Command("start", "Start", () -> true, () -> {})))));
Node bar = Node.menuBar("navigation", heading, Node.leaf("recording", recording))
        .minimumCaptionLength(2);
```

The default minimum is three meaningful graphemes. Choose 1–128 before attaching the tree. Spaces, ellipses and mnemonic markers do not count. A short caption such as Go needs only two letters. The bar can shorten a single heading further when the terminal is exceptionally narrow.

When the minimum captions exceed the available width, the last cell shows a right arrow (`>` in ASCII). Click the arrow or press Page Down on a focused, closed heading to advance to the next group. The last group wraps to the first. Widening the terminal restores the complete row as soon as all minimum captions fit.

Tab reaches each heading in traversal order. Left and Right move between headings and reveal them as needed. With a dropdown open, Right opens the selected submenu first. Left inside a submenu returns to its parent. Escape closes the dropdown and returns to the previous focus. Alt+R opens Recording even when it is on another page. The usual modal and active menu rules apply.

To keep the system menu at the left, pass it as the first leaf. It reserves three cells and stays in place as the other headings rotate. The Workbench uses this arrangement. The widget gallery shows a two-heading bar under Menu.

## Main heading shortcuts

![Modern Dark Workbench at 100 × 28 cells with Browse open and Table highlighted](../assets/presentation/gb1-browse.webp)

In the modern Workbench, Alt+B opens Browse and Alt+Q opens Query. The first entry is highlighted. Press Down to preview the next command, Enter to invoke it, or Ctrl+G to return to the previous focus. A click on a heading opens the same menu. Use the [keyboard walkthrough](../operator.md#use-workbench-commands) when the terminal intercepts Alt.

| Configuration | Contract |
| --- | --- |
| `Controls.menu("~Browse", groups)` | Prefix one ASCII letter with `~` in the main caption. The base leaf ID identifies the menu. Alt+B opens it at the first entry. |
| `Controls.Menu.heading(char)` | Optional alternative for an unmarked caption, once before attachment. The first matching letter is highlighted. |
| `ActionSet.Group(id, label, order, parent, context, mnemonic)` | Mark a letter in the group label. The optional sixth argument defaults to zero and must agree with the marker if supplied. Use an empty parent and `false` for context. The group ID resolves the first command in placement order. |
| `@MenuGroup.mnemonic` | Source-retained `char`, default zero. The generated factory resolves a marked label from `resource` or the declared fallback. |

Use any lowercase ASCII letter from `a` through `z`. Each heading must be unique within its tree. A window heading can reuse a base letter. Explicit assignments take priority over [built-in shortcuts](../keyboard.md#configure-built-in-shortcuts). Function keys use independent bindings. The root also rejects collisions with direct mnemonic bindings, including on replacement. Invalid letters, duplicate assignments in a layout, or use in a child, context or status menu fail during configuration. Reassigning an attached or already configured heading raises `IllegalStateException`.

The marker occupies no cell. The highlighted letter uses the shortcut key style in color and reverses the surrounding row’s video in monochrome. The command shortcut remains aligned on the right. In a combined menu the first row of each group highlights the letter in its group caption. A repeated group and command caption appears once. Clipping can hide the letter. Use Ctrl+G and the arrows as a fallback.

Use `~~` for a literal tilde in a marked caption. A trailing marker, multiple markers, a marked combining sequence or a conflicting explicit letter raises `IllegalArgumentException`. Application titles are literal. In command captions, use `~~` for a literal tilde. The `label()` accessor preserves the original markup and `displayLabel()` returns the visible caption.

A heading explicitly hidden by the application or disabled is ineligible. An off-page heading remains eligible. With a modeless window active, a main shortcut activates the base for the menu command. Escape restores the original window if still live. An open popup, window operation or modal retains priority.

The [Counter starter](../getting-started.md#declare-the-desktop) supplies the shared setup. The direct example uses the same translated caption and command ID. Put the annotation on the Counter class.

```java
Messages captions = Messages.load(Counter.class, "demo.messages", java.util.Locale.ENGLISH);
ActionSet.Group count = new ActionSet.Group("count", captions.text("counter.menu"), 0, "", false);
```

```java
@MenuGroup(id = "count", label = "Cou~nt", resource = "counter.menu", order = 0)
```

The generated `CounterActions.create(owner, options)` resolves the label at startup. The desktop installs the menu. Opening emits `OPENED` with the first command ID and keyboard cause. The ordinary [menu listener](../listeners-commands.md#menu-interaction-and-sampled-items) observes dismissal and activation. A disabled first item can be highlighted but cannot run.

A [runtime transaction](../commands.md#change-bindings-in-a-running-application) can move a marked main group letter to another supported standalone letter in the same resolved caption. Zero removes the route and its highlight. Close the menu first. The open and selection listeners remain attached. A standalone `Controls.Menu.heading(char)` remains a detached configuration operation.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Controls.menu(label, groups)` | Required caption and 1–16 groups. Each group copies 1–64 commands. Each level holds at most 64 commands with unique IDs. Blank or overlong captions, duplicates and invalid counts raise IllegalArgumentException. |
| `submenu(id, groups)`, `separatorBefore(id)` | No children or separators initially. Use at most four levels and 256 total items including rules. Configure while closed. Separators require fixed order and a noninitial command. |
| `open()`, `opened()`, `highlighted()` | Initially closed, no highlight. Use root.openMenu(id) for focus routing. Read the optional highlighted command while open. |
| `enabled(id, boolean)` | No local exclusions initially. Unknown IDs fail. A disabled item retains its mark and can still be highlighted. |
| `shortcuts(Map<String, String>)` | Initially empty. Supply hints up to 128 units for local IDs. Invalid captions or unknown IDs fail. Hints do not bind keys. |

Use the [action bar](actions.md) when every command should remain visible. For a generated menu, [declare groups and placements](../annotations/actions.md) once and share the resulting command instances.

## Availability and appearance

Use `menu.enabled("edit", true)` to enable Edit in this menu. Call it with `false` to disable the item. These changes apply while the menu is open or closed. The command's own availability predicate must also return true. A disabled item remains visible and can be highlighted for help, but it cannot run or open a submenu. To change availability across all presentations, update the shared predicate's state and invalidate the root.

| Method | Effect |
| --- | --- |
| `bordered(true)` | Draw a one-cell frame around the open menu. Use `bordered(false)` for an explicitly frameless menu. A viewport too small for a frame and an item uses the frameless layout. |
| `dialog(id)` | Mark a leaf as opening a dialog. The marker is visual only. Unknown IDs and submenu IDs raise IllegalArgumentException. |
| `showGroups(false)` | Show the label alone. By default the group name precedes it. |
| `submenu("export", groups)` | Return the child menu. The parent supplies its label and availability. Its action is bypassed. |
| `separatorBefore("exit")` | Insert a rule before a noninitial entry in fixed order. |
| `check("edit", checked)` | Draw a check marker using a boolean supplier. |
| `checkState(id, supplier)` | Use a non-null CheckState instead of a boolean. The application owns the value. |
| `checkStyle(style)`, `radioStyle(style)` | Initial styles BALLOT and CIRCLES. Change the Unicode presentation at this level and for future children. |
| `radioGroup(ids, selectedId)` | Mark the ID supplied by a string supplier. Null or an unmatched ID leaves all clear. |
| `rotate(true)` | Keep the current entry at the top and retain selection across openings. Fixed order starts at the first entry. |
| `belowHeading()` | Place the dropdown beneath the heading. |
| `shortcuts(hints)` | Replace display hints keyed by command ID. |
| `withShortcuts(keys)` | Add function-key hints for shared commands and retain unrelated hints. |

Configure borders, marks, separators and children while the level is closed. All themes reserve an outline for popups with current glyph sets. Legacy keeps the original frameless default. A very short menu uses reverse video to keep its selectable rows. New submenus inherit the border and group-caption settings from their parent. Choose one mark or submenu per entry. Use `.popup`, `.menuItem`, `.menuItem:focus`, `.menuItem:disabled` and `.menuSeparator` to style the surface and rows.

Submenus overlap the parent by three columns when space permits. They open to the right or, near the right edge, to the left. The Retro theme sets `.popup { shadow: true }` for both levels. The shadow uses the same `.shadow` colors as a window and extends two cells to the right and one below. It preserves the underlying text and clips at the viewport edge. Monochrome profiles omit the shadow.

Labels align left and shortcuts align right. Color themes style the key separately with `.menuHint` and `.menuHint:focus`. Monochrome and legacy presentations use the shortcut key emphasis. A narrow row clips the label to make room for the hint. The macOS Command symbol `⌘` appears as `@` in ASCII. These strings are display hints. Bind supported keys separately, for example through `Shortcuts.bind(root)`. Showing `⌘-A` does not add a key mapping to the terminal.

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
Command all = new Command("all", "All options", () -> true, () -> {
    boolean enable = !(wrap[0] && numbers[0]);
    wrap[0] = enable;
    numbers[0] = enable;
});
Controls.Menu editor = Controls.menu("Editor options", List.of(
        new Controls.Group("Editor", List.of(wordWrap, lineNumbers, all))))
        .check("wrap", () -> wrap[0])
        .check("numbers", () -> numbers[0]);
```

Each `check` takes the local command ID and a boolean supplier. Unicode uses one cell for the checked box `☑` or the empty box `☐`. ASCII uses `[x]` and `[ ]`. A disabled command keeps its mark.

The checked box includes U+FE0E (Text Presentation Selector) to request a text glyph. The terminal and font determine whether that request is honored.

### Optional partial selection

Use `checkState` for an item that represents several settings. Here the command enables both options when either is off and disables both when both are on. The preceding example includes the All options command. Register its mark before opening the menu.

```java
editor.checkState("all", () -> {
    if (wrap[0] != numbers[0]) {
        return Controls.Menu.CheckState.MIXED;
    }
    return wrap[0] ? Controls.Menu.CheckState.CHECKED : Controls.Menu.CheckState.UNCHECKED;
});
```

With only Line numbers enabled, All options shows `⊟` or `[-]` in ASCII. The supplier determines the mark on each paint. The command determines what happens on activation. Individual `check` entries still have two states.

![Editor options with a mixed All options mark, Modern Dark RGB](../assets/presentation/gb7-mixed-menu.svg)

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

Start with the original Dark skin. Open **Display → Theme** and move down to Light. The highlighted row shows where Enter will act. The circle with a central dot still marks Dark, the active theme. Press Enter to apply Light.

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
Map<String, String> hints = Map.of("open", "Open a report.", "edit", "Edit this report.",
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
Observation.Subscription interactions = menu.observeInteractions(change ->
        System.out.println(change.kind() + " " + change.level()));
Observation.Subscription samples = menu.observeItems(change ->
        System.out.println(change.commandId() + " " + change.current().enabled()));
Node panel = Node.rows("panel", heading,
        Node.leaf("body", Controls.text(() -> "")),
        Node.leaf("hint", Controls.text(() -> help[0])).size(1, 1, 0));
```

`event.menu()` identifies the level, `event.command()` identifies the item and `event.enabled()` reports its availability. IDs are local to each level. If levels reuse IDs, use the menu or command instance to disambiguate them. Callbacks run synchronously on the UI owner thread. Use the generated [Counter](../getting-started.md#declare-the-desktop) for the application-wide command listener or [typed listeners](../annotations/listeners.md#channel-matrix) for the two menu channels.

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
    Closed --> Open : open current level / OPENED
    Open --> Open : change index / HIGHLIGHTED
    Open --> Closed : dismiss / CLOSED
    Open --> Closed : activate enabled leaf / CLOSED then ACTIVATED on success
```

| Transition | Event | Cause and payload |
| --- | --- | --- |
| Closed → Open | `OPENED` | The menu opens. The event carries its initial item. |
| Open → Open | `HIGHLIGHTED` | Navigation, scrolling or pointer down changes the highlight. The event carries the new item. |
| Open → Closed | `CLOSED` | The level closes through dismissal, loss of focus or activation. The event carries its last item. |
| Closed → Closed | `ACTIVATED` | An enabled leaf command returns successfully after the tree closes. Only the originating level sends this event to its observers and ancestors. |

Opening a child sends its own `OPENED`. Closing the tree sends `CLOSED` from the deepest level outward, then `ACTIVATED` for a successful command. A repeated highlight, a separator or a cancelled pointer press sends no activation event. A listener can query `menu.highlighted()` for the current item, or an empty result while closed.

## Navigate and invoke

Enter opens the focused heading. Up and Down cycle past separators. Home and End jump to endpoints. Page Up and Page Down move by a viewport. Enter runs an enabled action. Right or Enter opens a submenu. Left or Escape dismisses the current level in a standalone menu. On a responsive bar, Left at the top level switches headings. Tab and Shift+Tab dismiss and traverse.

Pressing the mouse button on a row highlights it immediately. Releasing over the same enabled item runs it or opens its submenu. Releasing elsewhere cancels activation and retains the highlight. The frame and separators have no action. The wheel moves the highlight and dismisses any open child menu.

Use `menu.opened()` to inspect visibility. `root.openMenu("file")` focuses an eligible menu and remembers previous focus. For context actions, register a fresh menu with `root.context("table", menu)`. Call `root.popup()` to open the nearest association on the focused region or its ancestors. Dismissal restores focus.

### Context popup

Use the earlier commands and a fresh menu. Register once on the current tree. The owner rejects an unknown node, a duplicate association, an attached menu or a main heading shortcut.

```java
Root root = new Root(Node.leaf("report", Controls.input("Report")), "report", 20, 4,
        Theme.modernDark());
root.glyphs(GlyphSet.MODERN);
Controls.Menu context = Controls.menu("Report", List.of(new Controls.Group("File", List.of(open, edit))));
root.context("report", context);
root.popup();
```

Import `org.egothor.savrita.style.Theme` and `org.egothor.savrita.render.GlyphSet`. In a running session use the existing root and call `popup()` from the command that requests context actions. Escape returns focus to Report.

![Report context popup with Open highlighted, Modern Dark RGB](../assets/presentation/gb7-context-popup.svg)

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.

## Optional system heading

When the application enables [system clipboard export](../document-clipboard.md#copy-to-system-clipboard), the system heading includes **Copy to system clipboard** and its configured shortcut. Modal isolation still blocks the heading. The shortcut can act on the topmost modal's own selection.

![System menu with window actions and the Appearance submenu](../assets/screens/parts/system-appearance.webp)

Place the system menu first in the existing menu bar. Supply an ordered list of ordinary commands. Omit entries freely or add application commands. The factory uses the current root supplied at invocation time, so the heading can be built before the root. Menu limits and unique IDs apply.

```java
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.layout.Rect;

SystemMenu system = new SystemMenu(application::root);
Command about = system.about("Reports", "Version 1", new Rect(2, 2, 34, 6));
Command appearance = new Command("appearance", "Appearance", () -> true, () -> {});
Controls.Menu systemHeading = system.menu(List.of(about, appearance, system.next(), system.previous(),
        system.maximize(), system.restore(), system.close(Root.Window::close), exit));
systemHeading.dialog(about.id());
systemHeading.submenu("appearance", List.of(new Controls.Group("Appearance", List.of(
        system.appearance("dark", "Dark", Theme::modernDark, GlyphSet.MODERN),
        system.appearance("light", "Light", Theme::modernLight, GlyphSet.MODERN)))));
Node leading = Node.leaf("system", systemHeading).size(3, 3, 0);
```

Use the earlier Exit command and your live `Application application`. The built-in About command combines two public captions. The resulting message including the prefix must fit 128 UTF-16 units. Close delegates to the supplied policy, which can ask for confirmation or decline. Exit can call `root.requestExit()` after the application has completed its checks. Session exits through normal cleanup. The system menu uses Alt+Y by default. Change its fallback with `Root.Builtin.SYSTEM_MENU` or call `root.openSystemMenu("system")` from a command. The workbench uses separate theme and glyph commands. The factory method `system.appearance` above applies a combined preset.

The workbench centers ❖ in a three-cell heading with a clickable space on each side. The entire heading highlights while open. ASCII, Basic and Legacy use `*`. Enter or a click opens it. Arrows navigate and Enter or a pointer release selects an enabled item. Escape returns to the preceding focus. The same heading remains available above modeless windows where exposed. A modal blocks it. Next and Previous follow creation order including the base. Maximize and Restore follow the window's zoom capability. The app supplies the close policy and exit action.

## Observe menu state

`observeInteractions` reports level, previous and current IDs, opening, preview, closing reason and successful activation. `observeItems` reports changed availability, check and radio state from existing item samples. A first sample establishes the baseline. An explicitly disabled sampled item changes immediately. An enabled item still requires its command predicate at the next normal sample. Neither observer invokes a command or polls suppliers. Explicit `dialog(id)` adds an ellipsis in modern mode. Legacy menu, item and aggregate observers retain their existing delivery order and exceptions.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Menu.html">Controls.Menu</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/SystemMenu.html">SystemMenu</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/ActionSet.html">ActionSet</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

The system heading is an ordinary menu. Each level has its own open state and highlight. Check, radio and availability are sampled item state. Keyboard and pointer previews can highlight an unavailable item without running it. Menu style, frame, shortcut hints and indicators have no event of their own.

Opening the File menu reports OPENED. `MenuChange(target, level, menuId, kind, previous, current, dismissal, cause)` identifies a level and its transition. `ItemChange(target, menuId, commandId, previous, current, cause)` compares sampled enabled, check and radio state. The first sample is silent. Close `interactions` and `samples` early or let detachment retire them. Remove synchronous listeners with their matching remove methods. Compatibility callback failures can propagate.

**Registration** `Controls.Menu.observeInteractions`, `Controls.Menu.observeItems`, `Controls.Menu.addListener`, `Controls.Menu.addMenuListener`, `Controls.Menu.addItemListener`, `Root.observeCommands`. See the exact signatures, event fields and Java examples in [Menu interaction and sampled items](../listeners-commands.md#menu-interaction-and-sampled-items), [Commands and action bars](../listeners-commands.md#commands-and-action-bars). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Closed --> Open : open / OPENED
    Open --> Open : navigate to different item / HIGHLIGHTED
    Open --> Closed : Escape / CLOSED
    Open --> Closed : accept enabled leaf / CLOSED then ACTIVATED on success
    Open --> Open : Enter on disabled leaf / no activation
```

```mermaid
stateDiagram-v2
    Unchecked --> Checked : sample changed model / ItemChange
    Checked --> Mixed : sample changed model / ItemChange
    Mixed --> Unchecked : sample changed model / ItemChange
    Checked --> Unchecked : sample changed model / ItemChange
    Unchecked --> Mixed : sample changed model / ItemChange
    Mixed --> Checked : sample changed model / ItemChange
```
