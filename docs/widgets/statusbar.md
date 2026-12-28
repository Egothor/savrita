# Status bar

Expose shortcut hints as clickable commands in a footer. The gallery shows Reset with its availability tied to the counter.

![Status bar in the widget gallery](../assets/screens/parts/statusbar.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

int[] count = {0};
Command increment = new Command("increment", "Count", () -> true, () -> count[0]++);
Command reset = new Command("reset", "Reset", () -> count[0] > 0, () -> count[0] = 0);
var hints = new java.util.LinkedHashMap<Command, String>();
hints.put(increment, "F2");
hints.put(reset, "F8");
Node leaf = Node.leaf("status", Controls.statusBar(hints)).size(1, 1, 0);
```

The factory copies 1–64 mappings in iteration order. Each nonblank hint is limited to 128 UTF-16 units. A complete entry uses the cell widths of the hint and command label plus three cells. Rendering stops at the first entry that would overflow. The bar is excluded from keyboard traversal. Click a visible enabled entry to run it. Use `.shortcut` and `.shortcut:disabled` for styling. Monochrome output prefixes disabled entries with a minus sign.

## Register the advertised shortcuts

The map supplies display text. To bind the keys and derive the hints from the same mappings, use this alternative.

```java
var keys = new Shortcuts(java.util.Map.of(
        org.egothor.savrita.terminal.FunctionKey.F2, increment,
        org.egothor.savrita.terminal.FunctionKey.F8, reset));
keys.bind(root);
View line = keys.statusBar();
```

The generated line follows function-key order. Use `keys.label(reset)` for the registered command's key name. Supply at least one mapping with distinct command IDs. Binding conflicts are rejected. For an explicit F4 shortcut, a modeless window can dispatch the command before cycling windows. See [keyboard input](../keyboard.md) for reserved window keys.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.
