# Windows and modal dialogs

Use `Window.onDismiss(Runnable)` to defer user dismissal until the application decides whether to [save or discard a document](../document-files.md). Call `window.close()` after the decision. Direct closure bypasses this callback.

Use a modeless window for an inspector that operators can revisit while browsing. Use a modal dialog when they must decide whether to proceed. Both belong to the same `Root` and share the terminal, theme and session thread. Each has an independent view tree and local focus.

![Handover form with its confirmation dialog](../assets/screens/handover.webp)

In the handover application, the Team editor belongs to the base tree. Review opens a bounded confirmation over it. The operator can still see the underlying form while the dialog owns input. The [handover example](../handover.md) captures the team name before opening the dialog and updates the status only after confirmation.

## Open an inspector

![Modeless Inspector with a centered title, editable note and a close shortcut](../assets/screens/parts/window.webp)

Save this class as `src/main/java/demo/Inspector.java` in the [starter project](../handover.md). Set the Gradle main class to `demo.Inspector` and run the installed handover launcher after `gradle installDist`. Press Alt+I to open the inspector, type a note, then press Alt+W to return to the base editor. Press Alt+I again to raise the same inspector with its note intact. Close it with F7 and reopen it to start a fresh note.

```java
package demo;

import java.io.IOException;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Session;

public final class Inspector {
    private final Root root = new Root(Node.leaf("query", Controls.input("Query")),
            "query", 50, 15, new Theme("""
                :root { color: white; background-color: #0000aa }
                .window { background-color: #0044bb; border-style: line; border-color: white; shadow: true }
                .caption:selected { font-weight: bold }
                .caption:disabled { color: #b8d5df }
                .frameControl:selected { color: #00df86 }
                .button { background-color: #006543; color: white; shadow: true }
                .buttonShadow { background-color: black }
                .shadow { background-color: #060c1a; color: #acb7c9 }
                """));
    private Root.Window inspector;

    private void inspect() {
        if (inspector != null && inspector.open()) {
            inspector.raise();
            return;
        }
        Command close = new Command("close", "Close", () -> true, () -> inspector.close());
        Node body = Node.rows("details",
                Node.leaf("note", Controls.input("Note")),
                Node.leaf("button", Controls.button(close))).style("split", "window");
        inspector = root.open(body, "note", new Rect(4, 3, 40, 8), false)
                .title("Inspector")
                .footer("F7 Close").limits(24, 6, 80, 20).defaultButton(close);
    }

    public static void main(String[] args) throws IOException {
        Inspector app = new Inspector();
        try (Root root = app.root) {
            root.mnemonic('i', new Command("inspect", "Inspect", () -> true, app::inspect));
            root.zoomInsets(1, 0, 1, 0);
            Session.run(new JLineBackend(false, Palette.RGB, true).open(), root);
        }
    }
}
```

Run in an xterm-compatible terminal with SGR mouse support. Use the two-argument backend constructor for keyboard-only operation.

```sh
gradle installDist
java -cp 'build/install/handover/lib/*' demo.Inspector
```

## Choose the scope and lifetime

`root.open(content, fallbackId, bounds, modal)` returns a `Root.Window` and selects it immediately. Supply a fresh tree with an eligible focus target. Use a local ID for initial focus or pass null for the first eligible target. The rectangle gives absolute column, row, width and height in cells. The origin is zero-based.

| Operation | Effect |
| --- | --- |
| `root.open(body, "note", box, false)` | Open a modeless window. Operators can switch to another tree and return. |
| `root.open(body, "note", box, true)` | Block lower trees until dismissal. Nested modals are allowed. |
| `root.show(body)` | Open a full-allocation modal with automatic initial focus. Returns void. Use `root.dismiss()` to close it. |
| `root.dismiss()` | Close the active modal and restore the preceding scope. With no active modal this does nothing. |
| `inspector.close()` | Remove the tree and release its views once. Repeating closure is harmless. |
| `root.windows()` | Count live trees including the base. The maximum is 16. |

Use each opening example with a separate tree. Invalid content or geometry raises `IllegalArgumentException`. Exceeding the tree limit or opening a modeless window under a modal raises `IllegalStateException`. A higher modal also blocks changes to lower handles, including closure. Dismiss the top dialog first. Closing the root releases the remaining trees.

## Manage focus and actions

Use `root.focus("note")` in the active tree. Use `root.focusBase("query")` to target the base explicitly. `root.focused()` reports active focus. `inspector.focused()` reports the inspector's retained local ID, or null if no focus remains or the handle is closed.

Call `inspector.raise()` to bring the inspector forward with its local focus. `root.cycleWindows()` alternates between the base and modeless windows, rotating the current window to the back when returning to the base. A modal prevents cycling. F4 or Alt+W invokes window cycling when available.

Share a `Command` between a button and `defaultButton(command)`. Enter invokes the default only after the focused control and enclosing handlers decline it. An unavailable command does nothing. Use `inspector.defaultButton(null)` to clear the default. For window-specific shortcuts, use [generated actions](../annotations/processor.md). The active window's commands take precedence over application bindings.

## Decorate the frame

Apply `border-style: line` to the outer node. Legacy presentation uses double lines for active titled windows and modals, and single lines for inactive modeless windows. Modern titled windows reserve one cell on each side for a frame and title band. Active captions use a stronger band than inactive captions. Use window.frameless(true) for an explicitly frameless panel. An explicit `frame(shape)` takes precedence in every state and keeps the same one-cell inset.

The title and footer are centered in terminal cells. In the modern frame, the horizontal rule continues from the controls to the title. The title has one blank cell on each side when space permits. A narrow title ends at a complete character cluster. Legacy retains the original title band. The caption and controls require a bounded, titled window with a visible border, inset content and at least 8 × 3 allocated cells. Narrow frames omit extra icons and clip long labels.

=== "Retro"

    ![The active inspector in Retro](../assets/screens/parts/window-retro.webp)

=== "Dark"

    ![The inspector in Modern Dark](../assets/screens/parts/window-dark.webp)

=== "Modal"

    ![A confirmation dialog above the inactive inspector](../assets/screens/parts/window-modal.webp)

| Setting | Visible result |
| --- | --- |
| `frame(Surface.Border.PLAIN)` | Single strokes with square corners. |
| `frame(Surface.Border.ROUNDED)` | Rounded Unicode corners. |
| `frame(Surface.Border.DOUBLE)` | Double strokes. |
| `frame(Surface.Border.THICK)` | Heavy strokes. |
| `title("Queue details")` | Caption in the top border. Use a nonblank caption up to 128 UTF-16 units. |
| `footer("F7 Close")` | Centered hint on the bottom border. Use one nonblank line up to 128 UTF-16 units. Clear with `footer("")`. |
| `controls(Root.FrameControl.CLOSE, Root.FrameControl.ZOOM)` | Show only the close and zoom targets. Call `controls()` for a plain title. |

ASCII profiles use a common border fallback. Use `.caption:selected` and `.caption:disabled` for the text. The `.frameControl` role inherits caption ink and accepts the same states. Use `.dialogControl:selected` to give modal icons a separate color. Leave the caption background transparent to follow the window fill. Use `shadow: true` on the window style and a `.shadow` rule for the shaded area.

## Control movement, resizing and zoom

By default, the close icon sits at the left, the modeless zoom icon at the right and the resize grip in the lower-right corner. Drag the title bar to move. A modal starts with the close icon and the same drag targets. To show dedicated move and resize icons, call `inspector.controls(Root.FrameControl.values())`.

The `controls` list selects pointer targets. The permission methods also govern keyboard operations and double-click zoom. For example, `controls()` hides the icons and drag targets while `zoomable(false)` disables zoom itself.

| Target | Pointer action | Keyboard action | Configuration |
| --- | --- | --- | --- |
| CLOSE | Press `[■]` or `[X]` | F7 or Alt+X | Hide with `controls` |
| MOVE | Drag the title bar or explicit `[↔]` / `[M]` | F5 or Alt+M, then arrows | `movable(false)` |
| RESIZE | Drag the corner `◢` / `/` or explicit `[↘]` / `[+]` | F6 or Alt+R, then arrows | `resizable(false)` |
| ZOOM | Press `[↑]` / `[Z]` to enlarge or `[↕]` / `[U]` to restore. Double-click the title bar for either action. | Alt+Z when unbound | `zoomable(false)` |

Press Enter or Ctrl+G to finish a keyboard move or resize. Both retain the adjusted geometry. Restore a zoomed window before using these gestures. Disabling zoom while enlarged restores the previous rectangle.

```java
inspector.limits(24, 6, 80, 20);
inspector.place(new Rect(6, 4, 42, 9));
root.zoomInsets(1, 0, 1, 0);
inspector.zoom();
boolean enlarged = inspector.zoomed();
inspector.unzoom();
```

`limits` sets inclusive minimum width, minimum height, maximum width and maximum height. It adjusts existing normal bounds immediately. Each dimension must be positive, each maximum must cover its minimum and be at most 65,536, and the minimum area must fit within 65,536 cells. The viewport can clip a smaller allocation without changing the configured minimum.

`place` ends zoom and sets the requested rectangle. Invalid size, area or limits raise `IllegalArgumentException`. A forbidden move or resize raises `IllegalStateException`. A rectangle must have positive dimensions, at most 65,536 cells and right and bottom edges no greater than 65,536.

`zoomInsets` reserves top, right, bottom and left edges for all zoomed windows. Each inset accepts 0–65,535 cells. The area follows terminal resizing, leaves at least one cell per axis and respects maximum dimensions. Zoom before the first update is deferred. Repeated zoom preserves the original rectangle. Unzoom on a normal window leaves it in place.

## Inspect a handle

| Query | Result |
| --- | --- |
| `open()` | True while the root owns the window. |
| `bounds()` | Requested rectangle before clipping. The last rectangle survives closure. |
| `focused()` | Retained local focus ID or null. |
| `exposed()` | Visible cells at the last update, accounting for overlap. Zero before allocation or after closure. |
| `zoomed()` | True while the open window follows the zoom area. |

Configure and mutate windows on the root's owner thread. A closed or blocked handle rejects configuration with `IllegalStateException`. A full-allocation dialog has no independent rectangle for placement, limits or zoom. For a test, inspect `exposed()` after presentation using [automation](../automation.md).

## Window listeners and state transitions

Register callbacks on the window handle. A geometry listener receives the old and new requested rectangles. A frame listener receives pointer actions, including the cell where the action started. Both run on the root's owner thread.

```java
java.util.function.Consumer<Root.GeometryChange> geometry = change -> {
    if (change.moved() || change.resized()) {
        lastBounds = change.after();
    }
};
java.util.function.Consumer<Root.FrameEvent> frame = event -> {
    if (event.action() == Root.FrameAction.TITLE_DOUBLE_CLICK) {
        zoomed = event.window().zoomed();
    }
};
inspector.addGeometryListener(geometry).addFrameListener(frame);
```

In this example `lastBounds` and `zoomed` are application fields of type `Rect` and `boolean`. To stop observing an open window, pass the same callbacks to `removeGeometryListener(geometry)` and `removeFrameListener(frame)`.

### Geometry listener

Each actual rectangle change produces one `GeometryChange`. A single placement can move and resize the window together. A drag emits one change per effective step. Keyboard arrows, `place`, `limits`, zoom and viewport changes while zoomed use the same event. A step clamped to the current bounds produces no event.

```mermaid
stateDiagram-v2
    Normal --> Normal : move or resize changes bounds / GeometryChange
    Normal --> Zoomed : zoom changes bounds / GeometryChange
    Zoomed --> Zoomed : viewport or limit changes bounds / GeometryChange
    Zoomed --> Normal : restore or place changes bounds / GeometryChange
```

The diagram shows transitions that change the rectangle. If zoom leaves the rectangle identical, only the zoom state changes. The event's `zoomed()` flag describes the resulting state. For deferred zoom, the first allocation can produce the geometry event.

### Frame listener

```mermaid
stateDiagram-v2
    Normal --> Normal : press move or resize target / MOVE or RESIZE
    Normal --> Zoomed : zoom target or permitted double click / ZOOM or TITLE_DOUBLE_CLICK
    Zoomed --> Normal : zoom target or permitted double click / ZOOM or TITLE_DOUBLE_CLICK
    Normal --> Normal : double click with zoom disabled / TITLE_DOUBLE_CLICK
    Normal --> Closed : press close target / CLOSE
    Zoomed --> Closed : press close target / CLOSE
```

| Action | When the listener runs |
| --- | --- |
| `MOVE` | Pressing an explicit move icon starts capture. Dragging the plain title bar generates geometry changes only. |
| `RESIZE` | Pressing the corner or resize icon starts capture. Actual size changes follow as the pointer moves. |
| `ZOOM` | The zoom icon has switched the window between normal and zoomed. |
| `TITLE_DOUBLE_CLICK` | Two presses on the same title bar cell within 400 ms, outside the icons, with no intervening drag or other action. When zoom is allowed the window has already toggled. |
| `CLOSE` | The close icon has closed the window. The handle still exposes the final bounds. |

Pointer zoom reports the rectangle change first when applicable, followed by one frame event. Keyboard and programmatic operations can change geometry without activating an icon.

## Use built-in dialogs

```java
root.message(new Rect(3, 5, 38, 6), "Report ready", false);
```

The message has an OK default command. Pass true for error styling and an explicit error prefix. For a diagnostic with a scrollable summary and expandable details, supply a fresh `org.egothor.savrita.ui.ErrorDisplay`.

```java
root.error(new Rect(3, 5, 44, 9), "Unavailable",
           new org.egothor.savrita.ui.ErrorDisplay("Read failed", "Retry after reconnecting"));
```

Toggle details to expand the report and move focus to it. Use a safe single-line category and keep confidential data out of both texts.

```java
String candidate = team.value().strip();
root.confirm(new Rect(3, 5, 38, 6), "Accept " + candidate + "?", () -> {
    accepted = "Accepted: " + candidate;
    root.invalidate();
});
```

In the handover class, Confirm dismisses the modal before running the callback once. Cancel or Ctrl+G dismisses it without invoking the callback. These helpers return modal handles for further configuration. Keep callbacks short and use [asynchronous sources](../data/sources.md) for work that could block the session.

## Observe scope and lifecycle

`root.activeScope()` and `root.focusTarget()` read the current qualified identity. `root.activeWindow()` is empty for the base. Scope identity includes an opaque root token and a serial. A replacement gets a fresh attachment generation even when its local ID is reused.

`observeScope`, `observeFocus`, `observeNodes`, `observeWindows` and `observeDialogs` are owner-thread subscriptions. Window notifications distinguish open, activation, deactivation, closure and actual zoom changes. Geometry and frame listeners remain separate and retain repeated registration. Node changes report effective availability and exposure after layout, with no visibility mask telemetry. The built-in dialogs report confirmation, explicit cancellation or dismissal without sending prompt text or diagnostic details. Confirmation dismisses before calling the application action once.

A modern window defaults to thin rounded edges. A requested frame variant still takes precedence. Closing an active window returns to the appropriate retained scope. The system heading is opt-in and does not add a frame button.

## States, listeners and transitions

Root owns the active scope, focus, window lifetime and dialog outcomes. Window owns geometry and frame gestures. A window may be open and inactive. A modal prevents switching to the underlying scope. A completed confirmation is an action, separate from a changed rectangle. A generic show dialog has window lifetime but no built-in disposition. On confirmation, the built-in result is queued after removal. The application continuation runs before queued observers. The next scope and focus reflect its changes.

**Registration** `Root.observeFocus`, `Root.observeScope`, `Root.observeNodes`, `Root.observeWindows`, `Root.observeDialogs`, `Root.Window.addFrameListener`, `Root.Window.addGeometryListener`. See the exact signatures, event fields and Java examples in [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows), [Window frame and geometry](../listeners-layout.md#window-frame-and-geometry). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Absent --> Active : open window / OPENED then scope change and ACTIVATED
    Open --> Active : raise inactive window / scope change then ACTIVATED
    Active --> Open : activate another scope / DEACTIVATED
    Active --> Closed : close / DEACTIVATED then CLOSED
    Open --> Closed : close inactive window / CLOSED
    Normal --> Zoomed : zoom changes state / ZOOMED
    Zoomed --> Normal : restore or place / RESTORED
```

```mermaid
stateDiagram-v2
    Prompt --> Closed : confirm or acknowledge / DialogOutcome CONFIRMED
    Prompt --> Closed : choose Cancel / DialogOutcome CANCELLED
    Prompt --> Closed : dismiss or close / DialogOutcome DISMISSED
```
