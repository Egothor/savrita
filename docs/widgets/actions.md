# Action bar

Group related actions in a single focus stop. In the gallery, Count enables Reset and Reset clears the counter.

![Action bar in the widget gallery](../assets/screens/parts/actions.webp)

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

Supply 1–64 commands in display order with distinct IDs. The bar copies the list. It accepts focus when at least one command is enabled. Initially the first entry is highlighted. Disabled entries remain visible.

## Move and invoke

Left or Up moves back. Right or Down moves forward. Navigation wraps and skips disabled commands. Home and End select the first and last enabled entries. The bar scrolls horizontally to keep the current entry visible.

Space activates the highlighted entry. Enter does the same unless a window default takes precedence. Set `window.defaultButton(increment)` to mark Count as the default. A press selects an enabled face and release inside it invokes the command. Dragging outside removes the pressed appearance. Returning inside restores it. Release outside cancels activation.

Each face adds three cells on each side of the caption, with two more for a default marker. Use `Controls.bar(commands, 2)` for a narrower face. The side width includes the outer edge and accepts 2 through 128 cells. The [button appearance](button.md#edges-and-shadow) applies to both controls. The `.button` role supports `:focus`, `:pressed` and `:disabled`. Allow a second row and spare space to the right for optional color shadows. Use `.buttonShadow` to style them.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.

## ActionSet

An `ActionSet` groups commands in declaration order. The four-argument `ActionSet.Entry(command, key, menu, status)` creates an ordinary entry. The full constructor adds four booleans in order for `button`, `defaultButton`, `context` and `cancel`. Use an empty menu caption to omit grouping. A status entry needs an assigned key to appear in the status bar.

```java
import org.egothor.savrita.terminal.FunctionKey;
import java.util.List;

ActionSet counter = new ActionSet(List.of(
        new ActionSet.Entry(increment, FunctionKey.F2, "Counter", true),
        new ActionSet.Entry(reset, FunctionKey.F8, "Counter", true)));
View line = counter.statusBar();
List<Command> entries = counter.group("Counter");
```

The registry rejects duplicate IDs, assigned keys, default actions and cancellation actions. `command(id)` looks up a shared command. `group(name)` returns an immutable list, empty for an absent group. `shortcuts()` exposes the registry's bindings. `handle(input)` consumes matching mnemonics and Escape when a cancel action exists, even if the command is disabled.

For an annotated window, `counter.open(root, owner)` uses its `@Window` declaration. An overload accepts `UiOptions` for the same presentation used when constructing the registry. A button or default role adds a bar and a gap to a vertical split. Context entries produce a menu for the window tree. The registry installs local dispatch and the default action on the resulting window.
