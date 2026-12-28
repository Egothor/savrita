# Button

Use a button to run a command. The gallery's Count button increments a counter.

## Dark and Retro

The same dialog shows a focused default action, a regular button and a disabled button. Pressing Save replaces its outer edges with angle brackets. The action runs on release inside the face.

=== "Dark"

    ![Dark theme with square brackets around Save, Cancel and disabled Apply](../assets/screens/parts/button-dark.webp)

    ![Dark theme while Save is held down, with angle brackets at the edges](../assets/screens/parts/button-dark-pressed.webp)

=== "Retro"

    ![Retro theme with shadows under all three buttons and no square brackets](../assets/screens/parts/button-retro.webp)

    ![Retro theme while Save is held down, with its shadow removed and angle brackets visible](../assets/screens/parts/button-retro-pressed.webp)

## Create the control

Create the button on the session owner thread. The second argument sets the number of cells on **each** side of the caption, including the outer edge.

```java
import org.egothor.savrita.ui.*;

int[] count = {0};
Command increment = new Command("increment", "Count", () -> true, () -> count[0]++);
Button button = new Button(increment, 3);
Node leaf = Node.leaf("count", button).size(2, 2, 0);
```

`new Button(increment)` defaults to three cells per side. Use 2 through 128 cells. The factory `Controls.button(increment, 2)` returns a `Button`. The original `Controls.button(increment)` returns it as a `View`. Use `button.command()` to retrieve the shared command.

## Edges and shadow

The outermost cells carry the brackets. The text stays in place when the appearance changes.

```text
                        Two cells       Three cells
Without shadow          [ Count ]       [  Count  ]
With shadow               Count            Count
Pressed                 < Count >       <  Count  >
Default without shadow  [ Count ↵ ]     [  Count ↵  ]
```

A shadow needs a color profile, `shadow: true`, a row below the face and a spare cell to its right. If the shadow cannot be drawn, the face keeps its brackets. Pressing the button hides the shadow. The shadow itself has no hit target.

```css
.button { shadow: true; color: white; background-color: #20486b }
.button:focus { background-color: #ffcc62; color: black }
.button:pressed { reverse: true }
.button:disabled { dim: true }
.buttonShadow { background-color: black }
```

The left padding carries a minus for a disabled command and a focus marker in monochrome. The default action adds two cells for a space and `↵` or an ASCII asterisk. Set `window.defaultButton(increment)` with the same command instance, or pass null to clear it.

## Observe a press

Register a listener on the button whose interaction matters. The command owns the action. The observer can update a status display or forward the event to an application event bus.

```java
String[] status = {"Ready"};
java.util.function.Consumer<Button.Event> listener = event -> {
    status[0] = switch (event.kind()) {
        case PRESSED -> "Pressed";
        case RELEASED_WITHOUT_ACTION -> event.reason().name();
        case RELEASED_WITH_ACTION -> "Count is now " + count[0];
    };
};
button.addListener(listener);
View message = Controls.text(() -> status[0]);
```

Call `button.removeListener(listener)` when the observer is no longer needed. Registering the same listener twice has no extra effect. Delivery is synchronous on the UI owner thread, in registration order. Changes to the listener list take effect on the next event. Keep callbacks short and avoid throwing or starting another gesture from a callback.

| Event | When it arrives |
| --- | --- |
| `PRESSED` | An enabled button accepts a press, before the action runs. |
| `RELEASED_WITHOUT_ACTION` | The gesture ends outside the face (`OUTSIDE`), loses capture (`CANCELLED`) or the command becomes unavailable (`DISABLED`). If the command throws, the listener receives `FAILED` before the exception propagates. |
| `RELEASED_WITH_ACTION` | The command returns successfully, even if it closed the window. |

`event.button()` identifies the control. `event.source()` distinguishes `POINTER` from `KEYBOARD`. The reason is `NONE` on press and successful completion. A disabled button accepts no new press.

## State transitions

Focus and availability are independent of the pointer gesture. The diagram shows an enabled button. A drag outside removes the pressed appearance while retaining capture. Returning inside restores the pressed appearance without another press notification.

```mermaid
stateDiagram-v2
    [*] --> Ready
    Ready --> Pressed: Press inside / PRESSED
    Pressed --> Outside: Drag outside
    Outside --> Pressed: Drag inside
    Outside --> Ready: Release outside / OUTSIDE
    Pressed --> Ready: Release inside / invoke command
    Pressed --> Ready: Loss of capture / CANCELLED
    Outside --> Ready: Loss of capture / CANCELLED
    Ready --> Disabled: Command unavailable
    Disabled --> Ready: Command enabled
    Pressed --> Disabled: Disabled before activation
    Outside --> Disabled: Disabled before activation
```

Space activates the focused button. Enter invokes the window default when one exists. A keyboard activation delivers the press and outcome in one input turn. If multiple buttons share the default command, the focused matching button receives the events. Otherwise the first visible matching button receives them. A menu or shortcut can invoke the same command directly without a button gesture.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Invalidate the root when availability changes outside a normal input turn.
