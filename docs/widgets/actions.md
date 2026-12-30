# Action bar

Group related actions in a single focus stop. Choose a horizontal row below the content or a vertical column beside it. Both layouts give every button the same width.

## Horizontal and vertical layouts

The same form shows Save as the default action, Reset as unavailable and Cancel as an ordinary action.

=== "Horizontal"

    ![Report form with three equal-width buttons below the fields](../assets/screens/parts/actions.webp)

    ```java
    View bar = Controls.bar(commands);
    Node panel = Node.rows("panel", form,
            Node.leaf("actions", bar).size(2, 2, 0));
    ```

=== "Vertical"

    ![Report form with three equal-width buttons to the right of the fields](../assets/screens/parts/actions-vertical.webp)

    ```java
    View bar = Controls.bar(commands, Controls.Orientation.VERTICAL);
    Node panel = Node.columns("panel", form,
            Node.leaf("actions", bar).size(1, 14, 0));
    ```

Here `form` is the content node and `commands` is a list of commands. The vertical example reserves a preferred width of 14 cells for the three illustrated actions. For an annotated window, set `barOrientation = Controls.Orientation.VERTICAL` on `@Window` to place the bar on the right automatically.

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

int[] count = {0};
Command increment = new Command("increment", "Count", () -> true, () -> count[0]++);
Command reset = new Command("reset", "Reset", () -> count[0] > 0, () -> count[0] = 0);
View bar = Controls.bar(java.util.List.of(increment, reset));
Node leaf = Node.leaf("actions", bar).size(2, 2, 0);
```

Supply 1–64 commands in display order with distinct IDs. The bar copies the list. It accepts focus when at least one command is enabled. The first enabled entry is initially selected. Disabled entries remain visible.

## Contextual help

Use `Controls.actionBar` when you need to observe the selection. Show the effect of the selected command before the operator runs it. The example uses the Count and Reset commands above.

After one press of Space on Count, both commands are available. Press Right to select Reset. The help changes immediately and the counter stays at 1.

=== "Count selected"

    ![Clicks is 1. Count is selected and the help says Count adds one click.](../assets/screens/parts/actions-help-count.webp)

=== "Reset selected"

    ![Clicks is still 1. Reset is selected and the help says Reset clears the counter.](../assets/screens/parts/actions-help-reset.webp)

```java
Controls.ActionBar actions = Controls.actionBar(java.util.List.of(increment, reset));
var descriptions = java.util.Map.of(
        increment, "Count adds one click.",
        reset, "Reset clears the counter.");
String[] help = {actions.selected().map(descriptions::get).orElse("No action available.")};
java.util.function.Consumer<Controls.SelectionChange> listener = change ->
        help[0] = change.current().map(descriptions::get).orElse("No action available.");
actions.addSelectionListener(listener);
Node panel = Node.rows("panel",
        Node.leaf("count", Controls.value("Clicks", () -> Integer.toString(count[0]))).size(1, 1, 0),
        Node.leaf("help", Controls.text(() -> help[0])).size(1, 1, 0),
        Node.leaf("actions", actions).size(2, 2, 0));
```

For a vertical bar use `Controls.actionBar(commands, Controls.Orientation.VERTICAL, 3)`. For an annotated window, retrieve the generated bar with `window.actionBar("actions")` or the ID declared in `@Window.bar`.

Read `selected()` once to initialize the help. Registration sends no initial event. The listener receives `previous()` and `current()` as optional commands when keyboard navigation, a pointer press or an availability change selects a different action. An empty selection means all commands are unavailable. A repeated selection, activation alone or a focus change without a new selection sends no event. A cancelled press retains the new selection.

Callbacks run synchronously on the UI owner thread. Keep them short and update the displayed text without invoking the command. Remove an observer with `actions.removeSelectionListener(listener)`.

## Action bar states and listener events

The selection listener observes two states. **Selected** means the bar retains a command index. **Empty** means it has no selected command. Availability can change before the next update. These states are independent of keyboard focus. The selected command is a value within the Selected state, so changing it can return the bar to the same state.

The diagram shows only transitions that notify the listener. The table gives the cause of each transition. `SelectionChange` is delivered **after** the selection changes. The listener receives the old and new values through `previous()` and `current()`.

```mermaid
stateDiagram-v2
    Initial --> Selected : first selection lookup finds enabled command / no event
    Initial --> Empty : none enabled at first lookup / no event
    Selected --> Selected : navigate or replace disabled selection / SelectionChange if index differs
    Selected --> Empty : update finds no enabled action / SelectionChange
    Empty --> Selected : update finds enabled action / SelectionChange
```

| Transition | Cause | `previous()` | `current()` |
| --- | --- | --- | --- |
| Selected → Selected | Navigation or a press selects a different command, or the selected command becomes unavailable and another is enabled. | Old command | New command |
| Selected → Empty | The last enabled command becomes unavailable. | Old command | Empty |
| Empty → Selected | At least one command becomes available. | Empty | First enabled command |

The initial selection sends no event. Availability changes are reconciled on the next update. An activation that leaves the selection unchanged sends no event. A press on a different command sends the event immediately. Releasing outside cancels activation and retains that selection.

In the counter example, moving from Count to Reset is an **Selected → Selected** transition. Pressing Space on Reset clears the counter and disables Reset. The next update selects Count and sends another **Selected → Selected** notification.

## Move and invoke

Left or Up moves back. Right or Down moves forward. Navigation wraps and skips disabled commands. Home and End select the first and last enabled entries. When space runs out, the bar scrolls along its own axis to keep the current entry visible. A vertical bar with enough height reserves a row below each face for the shadow. In a shorter allocation the faces occupy consecutive rows.

Space activates the highlighted entry. Enter does the same unless a window default takes precedence. Set `window.defaultButton(increment)` to mark Count as the default. A press selects an enabled face and release inside it invokes the command. Dragging outside removes the pressed appearance. Returning inside restores it. Release outside cancels activation.

The widest caption determines the common width. Count two extra cells for the default marker and at least three cells on each side. Shorter captions are centered. Use `Controls.bar(commands, Controls.Orientation.VERTICAL, 2)` for narrower padding. The side width includes the outer edge and accepts 2 through 128 cells. The [button appearance](button.md#edges-and-shadow) applies to both controls. The `.button` role supports `:focus`, `:pressed` and `:disabled`. Allow spare space to the right and below for the full shadow. Use `.buttonShadow` to style them.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.

## ActionSet

An `ActionSet` binds commands to a shortcut map and an optional layout. Each entry supplies a command, its function key and whether it handles Escape in a window. The layout identifies the same commands by ID and orders their presentations independently.

```java
import java.util.List;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.ui.ActionSet.Placement;
import org.egothor.savrita.ui.ActionSet.Placement.Surface;

ActionSet.Layout layout = new ActionSet.Layout(
        List.of(new ActionSet.Group("counter", "Counter", 0, "", false)),
        List.of(new Placement(increment.id(), Surface.MENU, "counter", 0, false, false),
                new Placement(reset.id(), Surface.MENU, "counter", 1, true, false),
                new Placement(increment.id(), Surface.STATUS, "", 0, false, false),
                new Placement(reset.id(), Surface.STATUS, "", 1, false, false)));
ActionSet counter = new ActionSet(List.of(
        new ActionSet.Entry(increment, FunctionKey.F2, false),
        new ActionSet.Entry(reset, FunctionKey.F8, false)), layout);
View line = counter.statusBar();
List<Command> entries = counter.group("counter");
```

The registry rejects duplicate IDs, assigned keys, default actions and cancellation actions. `command(id)` looks up a shared command. `group(id)` returns an immutable list, empty for an absent group. `menu(label)` creates a fresh menu hierarchy. `buttons()` and `statusItems()` return ordered presentations. `shortcuts()` exposes the registry's bindings. `handle(input)` consumes matching mnemonics and Escape when a cancel action exists, even if the command is disabled.

Use `counter.open(root, tree, options)` with a fresh `Node` and resolved `WindowOptions`. An [annotated window](../annotations/actions.md) supplies these arguments through its generated companion. The form uses a vertical split. A button placement adds a bar and a gap below the form by default, or to its right with `Controls.Orientation.VERTICAL`. Context groups produce a menu for the window tree. The registry installs local dispatch and the default action on the resulting window.

## Observe action results

Use `bar.observeActivation(event -> ...)` on built-in bars. The event identifies the command and actual completion, denial, failure or cancelled capture. A highlighted command can be unavailable. Selection remains independent of invocation. An external implementation of the original ActionBar interface can continue using its existing methods. Its default observation method reports unsupported operation until implemented.

`root.observeCommands` observes the same routed invocation once across command surfaces. A normal return means the action ran, including an action that started asynchronous work. It does not certify persistence. Direct calls to `Command.invoke()` outside a routed surface retain the original independent behavior.

## States, listeners and transitions

The four bar overloads return View. The two actionBar overloads expose the selection and activation channels of the same implementation. Navigation can select a different command without invoking it. Availability is sampled during normal routing and update. A bar may have no enabled command. Use Root for a shared command across surfaces. Shortcuts and ActionSet do not own independent command listeners.

**Registration** `Root.observeCommands`, `Controls.ActionBar.observeActivation`, `Controls.ActionBar.addSelectionListener`. See the exact signatures, event fields and Java examples in [Commands and action bars](../listeners-commands.md#commands-and-action-bars). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Initial --> Selected : first selection lookup finds enabled command / no event
    Initial --> Empty : none enabled at first lookup / no event
    Selected --> Selected : navigate or replace disabled selection / SelectionChange if index differs
    Selected --> Empty : update finds no enabled action / SelectionChange
    Empty --> Selected : update finds enabled action / SelectionChange
```

```mermaid
stateDiagram-v2
    Ready --> Ready : routed invocation returns / Activation COMPLETED
    Ready --> Ready : command throws / Activation FAILED
    Blocked --> Blocked : routed invocation rejects / Activation DENIED
    Blocked --> Blocked : disabled menu leaf ignored / no invocation
```
