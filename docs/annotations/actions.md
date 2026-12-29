# Open a window and dispatch commands

`@Action` declares a command on an owner method. The processor generates one `ActionSet` factory per owner. Each registry shares one command instance across keyboard, menu, button and status presentations. `@Window` adds a factory that opens the owner's region and installs its commands.

## Open a counter window

Save as `src/main/java/demo/Counter.java` in the [configured application](processor.md). The window has a default action, a function-key shortcut and a local cancel command.

```java
package demo;

import org.egothor.savrita.annotation.Action;
import org.egothor.savrita.annotation.Part;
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

@Region(id = "counter")
@Window(title = "Counter", width = 30, height = 8, focus = "name")
public final class Counter {
    @Part(order = 0)
    public final TextField name = new TextField("Name");

    private int count;
    private Root.Window window;

    @Action(id = "add", label = "Add", key = FunctionKey.F8,
            menu = "Count", order = 0, defaultButton = true, context = true,
            enabledBy = "canAdd")
    void add() {
        count++;
    }

    boolean canAdd() {
        return count < 2;
    }

    @Action(id = "close", label = "Close", menu = "Count", order = 1,
            button = true, cancel = true)
    void close() {
        window.close();
    }

    public static void main(String[] args) {
        Root root = new Root(Node.leaf("base", Controls.input("Base")),
                "base", 20, 4, new Theme(""));
        try (Automation session = new Automation(new Screen.Profile(80, 24, true), root)) {
            Counter owner = new Counter();
            owner.window = CounterWindow.open(root, owner);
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

Run `gradle run -Pdemo=demo.Counter`. The output is `2`. The third F8 gesture belongs to the window but its command is disabled. Escape invokes the declared callback, which explicitly closes the window.

## Register commands without opening a window

For application-level commands, call `var actions = CounterActions.create(owner)` with a `Counter` instance. Look up `actions.command("add")` by ID, obtain `actions.group("Count")` for a menu, or build a status view with `actions.statusBar()`. To install the application's gestures, call `actions.shortcuts().bind(root)` once. A window factory installs its own local commands, so it does not need this additional registration.

Each action must be an accessible instance method returning `void`, with no parameters or declared exceptions. The optional availability method returns primitive `boolean` and takes no arguments. Keep that method prompt and free of side effects. An action can start work, but the owner thread must remain available for input and painting.

## Understand keyboard routing

A focused control can consume Enter before a window's default command. A default button also appears in the action bar. Escape invokes the cancel action when one is declared. Without one, the window can use its ordinary dismissal behavior.

| Function key | Mnemonic | Role |
| --- | --- | --- |
| F1 | Alt+H | Assignable |
| F2 | Alt+S | Assignable |
| F3 | Alt+I | Assignable |
| F4 | Alt+W | Assignable, subject to window routing |
| F5 | Alt+M | Reserved |
| F6 | Alt+R | Reserved |
| F7 | Alt+X | Reserved |
| F8 | Alt+A | Assignable |
| F9 | Alt+C | Assignable, subject to context routing |
| F10 | Alt+D | Assignable |

The processor rejects duplicate IDs and assigned mnemonics within one owner. It also checks menu positions, duplicate defaults and duplicate cancel actions. At runtime, shortcut overrides can introduce conflicts. Use `UiOptions` to replace a binding or assign `FunctionKey.NONE` to remove it. Pass the same options to the window factory so the displayed labels and shortcuts agree.

## Plan the window geometry

The coordinates and dimensions are requested screen cells. Initial size must fit the declared minimum and maximum bounds. The processor checks the requested area and far edges. The root handles actual placement on the available screen.

An action bar requires a vertical split. Its default ID is `actions`, and the generated spacer uses `actions-gap`. The default horizontal bar sits below the form. Set `barOrientation = Controls.Orientation.VERTICAL` on `@Window` to place the bar on the right. This layout also reserves `actions-row` for the form body. Use `bar` to choose another prefix if the region already owns any of these names. A modal window blocks input to the underlying tree.

See [live updates](live.md) for the additional parameters required when the window subscribes to shared values or starts timers.

## States, listeners and transitions

Generated actions share Command objects across their declared surfaces. Observe command attempts on the owning root. A default, shortcut or cancel command can run without a button press. A generated window does not add another activation event. A standalone registry has no root channel.

**Registration** `Root.observeCommands`, `Root.observeWindows`. See the exact signatures, event fields and Java examples in [Commands and action bars](../listeners-commands.md#commands-and-action-bars), [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Ready --> Ready : routed invocation returns / Activation COMPLETED
    Ready --> Ready : command throws / Activation FAILED
    Blocked --> Blocked : routed invocation rejects / Activation DENIED
    Blocked --> Blocked : disabled menu leaf ignored / no invocation
```
