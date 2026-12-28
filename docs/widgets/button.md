# Button

Use a button for a single action. The gallery's Count button increments a counter.

![Button in the widget gallery](../assets/screens/parts/button.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

int[] count = {0};
Command increment = new Command("increment", "Count", () -> true, () -> count[0]++);
Command reset = new Command("reset", "Reset", () -> count[0] > 0, () -> count[0] = 0);
Button button = new Button(increment);
Node leaf = Node.leaf("count", button).size(2, 2, 0);
```

The factory `Controls.button(increment)` returns the same type as a `View`. Use `button.command()` to retrieve the action. The button accepts focus only while its command is enabled.

## Activate the face

Press Space or Enter. In a window with a default command, Enter defers to that command. Use Space to invoke the focused button instead. With a mouse, press and release within the face. Dragging outside, losing focus or cancelling capture disarms the press. The shadow has no hit target.

The `.button` style supports `:focus`, `:pressed` and `:disabled`. A color profile can display a shadow with `shadow: true` and spare space below and to the right. Style it with `.buttonShadow`. The pressed caption uses angle brackets. The default face carries a return arrow or an ASCII asterisk. Set `window.defaultButton(increment)` using the identical command instance, or pass null to clear it.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Share one command instance across presentations. Invalidate the root when availability changes outside a normal input turn.
