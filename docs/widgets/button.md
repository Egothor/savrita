# Button

For a bounded test, see [scoped input](../automation.md#send-scoped-input) and the [Counter scenario](../automation.md#reproduce-a-counter-failure).

Use a button to run a command. The gallery's Count button increments a counter. In the modern gallery it uses the primary appearance.

## Dark and Retro

The same dialog shows a focused default action, a regular button and a disabled button. Pressing Save replaces its outer edges with angle brackets. The action runs on release inside the face.

=== "Dark"

    ![Dark theme with square brackets around Save, Cancel and disabled Apply](../assets/screens/parts/button-dark.webp)

    ![Dark theme while Save is held down, with angle brackets at the edges](../assets/screens/parts/button-dark-pressed.webp)

=== "Retro"

    ![Retro theme with shadows under all three buttons and no square brackets](../assets/screens/parts/button-retro.webp)

    ![Retro theme while Save is held down, with its shadow removed and angle brackets visible](../assets/screens/parts/button-retro-pressed.webp)

The Retro workbench uses the same shadow on the Settings form and its confirmation dialog.

![Retro Settings form with Save and Cancel](../assets/screens/parts/settings-retro.webp)

![Retro confirmation with a focused default and a secondary action](../assets/screens/parts/confirm-retro.webp)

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

![Focused Count button after successful keyboard activation, Modern Dark RGB](../assets/presentation/gb7-count-button.svg)

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Button(Command)`, `Controls.button(Command)` | A shared command is required. The constructor returns Button. The factory exposes View. Default padding is three cells per side. |
| `Button(Command, int)`, `Controls.button(Command, int)` | Both return Button. Padding is fixed at 2–128 cells per side. Invalid padding raises IllegalArgumentException. Null commands fail. |
| `Button(Command, String)` | Draws a separately styled key designation before the caption, using the default padding. The hint is purely visual. |
| `command()` | Returns the original command. The enabled predicate governs activation and traversal. |
| `appearance(Variant, Chrome)` | SECONDARY and BRACKET initially. Change emphasis or decoration at runtime. Both parameters must be non-null. |
| `window.defaultButton(Command)` | No default until configured. A matching command adds a two-cell suffix. Pass null to clear. |

Use `.button` with `.primary`, `.secondary`, `.tertiary` or `.destructive`. Use a [bar](actions.md) for a set of peer actions.

## Edges and shadow

The outermost cells carry the brackets. The text stays in place when the appearance changes.

```text
                        Two cells       Three cells
Without shadow          [ Count ]       [  Count  ]
With shadow               Count            Count
Pressed                 < Count >       <  Count  >
Default without shadow  [ Count ↵ ]     [  Count ↵  ]
```

Retro requests the shadow through `shadow: true`. The full shadow uses one spare cell on the right and a row below the face. A single row can show the right edge alone. With no spare cell on the right the face keeps its brackets. Restricted profiles use simple edges. The legacy preset retains its original color and space requirements. Pressing the button hides the shadow. The shadow itself has no hit target.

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
    Idle --> Pressed : enabled press inside / PRESSED
    Pressed --> Outside : drag outside / no event
    Outside --> Pressed : drag inside / no event
    Outside --> Idle : release outside / RELEASED_WITHOUT_ACTION OUTSIDE
    Pressed --> Idle : release inside / invoke then release outcome
    Pressed --> Idle : cancel capture / RELEASED_WITHOUT_ACTION CANCELLED
    Outside --> Idle : cancel capture / RELEASED_WITHOUT_ACTION CANCELLED
    Idle --> Idle : disabled press / no event
```

Mark one standalone ASCII letter with `~` in the command caption. For example, `new Button(new Command("save", "~Save", () -> true, save), "Alt+S")` displays Alt+S Save and highlights S. Here `save` is a Runnable. Alt+S focuses and invokes the eligible button in the current scope, including a modal dialog. Double a tilde to display it literally. The letters C, M, R, W, X, Y and Z belong to window and system gestures. Use a unique letter among the active labels, buttons, headings and Alt bindings.

Space and Enter activate the focused button. The window default applies after other controls and enclosing handlers decline Enter. A keyboard activation delivers the press and outcome in one input turn. If multiple buttons share the default command, the focused matching button receives the events. Otherwise the first visible matching button receives them. A menu or shortcut can invoke the same command directly without a button gesture.

## Command contract

A command takes an ID, a caption, an availability predicate and an action. Both strings must be nonblank and fit within 128 UTF-16 units. Use `id()` and `label()` to retrieve them. Keep `enabled()` predicates fast and free of side effects. `invoke()` checks availability again and returns true only when the action ran. Invalidate the root when availability changes outside a normal input turn.

## Modern face options

Use `button.appearance(Button.Variant.PRIMARY, Button.Chrome.FLAT)` for a primary action. Secondary with brackets is the default in Modern Dark and Modern Light. Retro requests shadows for regular buttons and action bars. Explicit flat faces stay flat. The modern palettes use amber for primary and default actions. Tertiary and destructive are also available. Bracket and shadow preserve fixed padding and the same hit area. When shadow cannot fit, use the bracketed fallback. The default Enter command is still chosen by the window, independently of emphasis. Legacy faces retain their original presentation.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Button.html">Button</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Command.html">Command</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

Both factories create a button. The single-argument overload exposes View. Use the overload returning Button for gesture registration. Press is distinct from invocation. Moving outside can cancel release. A disabled initial press starts no gesture. Observe routed outcomes on Root and effective availability through node reconciliation.

Use `root.observeCommands` for the routed result `Activation(target, surface, commandId, result, cause)`. It runs after the command attempt. A direct command call has no routed event. See the [generated Counter](../getting-started.md#declare-the-desktop) for the shared command and application listener. For the button itself, use a direct `Button` around that command.

**Registration** `Button.addListener`, `Root.observeCommands`. See the exact signatures, event fields and Java examples in [Button gestures](../listeners-commands.md#button-gestures), [Commands and action bars](../listeners-commands.md#commands-and-action-bars). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Idle --> Pressed : enabled pointer press or activation key / PRESSED
    Pressed --> Idle : invoke succeeds / RELEASED_WITH_ACTION
    Pressed --> Idle : outside or cancelled / RELEASED_WITHOUT_ACTION
    Pressed --> Idle : invoke denied or throws / RELEASED_WITHOUT_ACTION
```
