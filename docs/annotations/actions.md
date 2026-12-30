# Open a window and dispatch commands

`@Action` declares a command on an owner method. The processor generates one `ActionSet` factory per owner. Each registry shares one command instance across keyboard, menu, button and status presentations. `@Window` adds a factory that opens the owner's region and installs its commands.

## Open a counter window

Save as `src/main/java/demo/WindowCounter.java` in the [configured application](processor.md). The window has a default action, a function-key shortcut and a local cancel command.

```java
package demo;

import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.MenuGroup;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Place;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Window;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;

@MenuGroup(id = "count", label = "Count", order = 0, context = true)
@Region(id = "counter")
@Window(title = "WindowCounter", width = 30, height = 8, focus = "name")
public final class WindowCounter {
    @Part(order = 0)
    public final TextField name = new TextField("Name");

    private int count;
    private Root.Window window;

    @Action(id = "add", label = "Add", key = FunctionKey.F8,
            enabledBy = "canAdd", place = {
                @Place(group = "count", order = 0),
                @Place(surface = Place.Surface.BUTTON, order = 0, primary = true),
                @Place(surface = Place.Surface.STATUS, order = 0)})
    void add() {
        count++;
    }

    boolean canAdd() {
        return count < 2;
    }

    @Action(id = "close", label = "Close", cancel = true, place = {
                @Place(group = "count", order = 1, separator = true),
                @Place(surface = Place.Surface.BUTTON, order = 1)})
    void close() {
        window.close();
    }

    public static void main(String[] args) {
        Root root = new Root(Node.leaf("base", Controls.input("Base")),
                "base", 20, 4, new Theme(""));
        try (Automation session = new Automation(new Screen.Profile(80, 24, true), root)) {
            WindowCounter owner = new WindowCounter();
            owner.window = WindowCounterWindow.open(root, owner);
            session.tick();
            session.send(FunctionKey.F8.input());
            session.send(FunctionKey.F8.input());
            session.send(FunctionKey.F8.input());
            if (owner.count != 2) {
                throw new AssertionError("Expected the third invocation to be disabled");
            }
            session.send(new Screen.Input(Screen.Key.ESCAPE));
            if (owner.window.open()) {
                throw new AssertionError("Expected the cancel command to close the window");
            }
            System.out.println(owner.count);
        }
    }
}
```

Run `gradle run -Pdemo=demo.WindowCounter`. The output is `2`. The third F8 gesture belongs to the window but its command is disabled. Escape invokes the declared callback, which explicitly closes the window.

## Register commands without opening a window

For application-level commands, call `var actions = WindowCounterActions.create(owner)` with a `WindowCounter` instance. Look up `actions.command("add")` by ID, obtain `actions.group("count")` by stable group ID, or build the full hierarchy with `actions.menu("WindowCounter")`. Use `actions.statusItems()` in a `StatusBar.Layout` or `actions.statusBar()` for a compact shortcut view. To install the application's gestures, call `actions.shortcuts().bind(root)` once. A window factory installs its own local commands, so it does not need this additional registration.

Each action must be an accessible instance method returning `void`, with no parameters or declared exceptions. The optional availability method returns primitive `boolean` and takes no arguments. Keep that method prompt and free of side effects. An action can start work, but the owner thread must remain available for input and painting.

## Arrange menus, buttons and status items

Declare groups on the owning class. Each group has a stable ID, a visible label and a position among groups at its level. A window uses groups marked `context = true` for its context menu. A child group names its parent command by ID, for example `@MenuGroup(id = "recent", label = "Recent", order = 0, parent = "open")`. The `open` command needs exactly one menu placement. Its caption and availability govern the submenu. Selecting that heading opens the submenu without invoking its action.

Add `@Place(group = "recent", order = 0)` to an existing action's placement list to reuse it in the submenu. The same command may appear at distinct menu levels. An individual level requires unique command IDs. Use `separator = true` on any noninitial menu entry for a rule before it. Each button and status placement has its own order. A status placement requires a function key. Setting the resolved key to `FunctionKey.NONE` removes its status item. A window with status placements uses the host's contextual status line while active. A host without a status bar still accepts the window shortcuts.

For a standard desktop, pass the registry to `Application.desktop(name, description, actions, ThemeCatalogue.builtIns(), text)`. The status row displays the theme and additional `StatusBar.Text` items on the left. Its right side contains the declared shortcuts followed by F2 Exit. The shell binds the shortcuts and preserves the existing Exit policy. Access the shared commands through `app.actions()`. A window can reuse a shortcut assigned by the desktop because its local actions take priority.

For a desktop, use `label = "Cou~nt"` on the root `@MenuGroup` with ID `count`. The generated factory resolves `resource` before selecting the marked letter. A Czech caption such as `~Počítání` assigns Alt+P to the same group. The processor rejects duplicate letters, reserved aliases and shortcuts on context or child groups. The [Counter example](../getting-started.md#declare-the-desktop) also declares Reset with Alt+E. Recompile the owner to regenerate the companion.

## Understand keyboard routing

A focused control can consume Enter before a window's default command. A default button also appears in the action bar. Escape invokes the cancel action when one is declared. Without one, the window can use its ordinary dismissal behavior.

| Function key | Mnemonic | Role |
| --- | --- | --- |
| F1 | Alt+H | Assignable |
| F2 | Alt+S | Reserved for Exit in a system shell, assignable locally |
| F3 | Alt+I | Assignable |
| F4 | Alt+W | Assignable, subject to window routing |
| F5 | Alt+M | Reserved |
| F6 | Alt+R | Reserved |
| F7 | Alt+X | Reserved |
| F8 | Alt+A | Assignable |
| F9 | Alt+C | Assignable, subject to context routing |
| F10 | Alt+D | Assignable |

The generated factory constructs the declared action set before applying `UiOptions` via `withOverrides`. This preserves the default keys for [runtime reset](../commands.md#change-bindings-in-a-running-application). Use the same `Application.rebind` call as in direct Java. Recompile annotated owners with the matching processor to retain defaults across startup overrides.

The processor rejects duplicate IDs and assigned mnemonics within one owner. It checks group links, cycles, reserved system IDs, repeated positions and duplicate default or cancel roles. At runtime, shortcut overrides can introduce conflicts. Use `UiOptions` to replace a binding or assign `FunctionKey.NONE` to remove it. Pass the same options to the window factory so the displayed labels and shortcuts agree.

## Plan the window geometry

The coordinates and dimensions are requested screen cells. Initial size must fit the declared minimum and maximum bounds. The processor checks the requested area and far edges. The root handles actual placement on the available screen.

An action bar requires a vertical split. Its default ID is `actions`, and the generated spacer uses `actions-gap`. The default horizontal bar sits below the form. Set `barOrientation = Controls.Orientation.VERTICAL` on `@Window` to place the bar on the right. This layout also reserves `actions-row` for the form body. Use `bar` to choose another prefix if the region already owns any of these names. A modal window blocks input to the underlying tree.

See [live updates](live.md) for the additional parameters required when the window subscribes to shared values or starts timers.

## States, listeners and transitions

Generated actions share Command objects across their declared surfaces. Observe command attempts on the owning root. A default, shortcut or cancel command can run without a button press. A generated window does not add another activation event. A standalone registry has no root channel.

**Registration** `Root.observeCommands`, `Root.observeWindows`. See the exact signatures, event fields and Java examples in [Commands and action bars](../listeners-commands.md#commands-and-action-bars), [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Ready --> Ready : highlight changes / no activation
    Ready --> Blocked : availability becomes false / no invocation
    Blocked --> Ready : availability becomes true / no invocation
    Ready --> Ready : routed invocation returns / Activation COMPLETED
    Ready --> Ready : command throws / Activation FAILED
    Blocked --> Blocked : routed invocation rejects / Activation DENIED
    Blocked --> Blocked : disabled menu leaf ignored / no invocation
```
