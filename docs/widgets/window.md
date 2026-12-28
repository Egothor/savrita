# Windows and modal dialogs

Use a modeless window for an inspector that operators can revisit while browsing. Use a modal dialog when they must decide whether to proceed. Both belong to the same `Root` and share the terminal, theme and session thread. Each has an independent view tree and local focus.

![Handover form with its confirmation dialog](../assets/screens/handover.webp)

In the handover application, the Team editor belongs to the base tree. Review opens a bounded confirmation over it. The operator can still see the underlying form while the dialog owns input. The [handover example](../getting-started.md) captures the team name before opening the dialog and updates the status only after confirmation.

## Open an inspector

![Modeless Inspector window with an editable note, a rounded border and a close shortcut](../assets/screens/parts/window.webp)

Save this class as `src/main/java/demo/Inspector.java` in the [starter project](../getting-started.md). Press F3 to open the inspector, type a note, then press F4 to return to the base editor. Press F3 again to raise the same inspector with its note intact. Close it with F7 and reopen it to start a fresh note.

```java
package demo;

import java.io.IOException;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.layout.Surface;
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
                .window { border-style: line; border-color: white; shadow: true }
                .caption:selected { color: black; background-color: #b8d5df }
                .caption:disabled { color: white; background-color: #003f78 }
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
                .title("Inspector").frame(Surface.Border.ROUNDED)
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

Apply a line border through the theme on the outer node. `frame(shape)` changes the stroke without adding a border or changing dimensions. The caption and its controls require a bounded, titled window with a visible border, inset content and at least 8 × 3 allocated cells.

| Setting | Visible result |
| --- | --- |
| `frame(Surface.Border.PLAIN)` | Single strokes with square corners. |
| `frame(Surface.Border.ROUNDED)` | Rounded Unicode corners. |
| `frame(Surface.Border.DOUBLE)` | Double strokes. |
| `frame(Surface.Border.THICK)` | Heavy strokes. |
| `title("Queue details")` | Caption in the top border. Use a nonblank caption up to 128 UTF-16 units. |
| `footer("F7 Close")` | Centered bracketed hint on the bottom border. Use one nonblank line up to 128 UTF-16 units. Clear with `footer("")`. |
| `controls(Root.FrameControl.CLOSE, Root.FrameControl.ZOOM)` | Show only the close and zoom targets. Call `controls()` for a plain title. |

ASCII profiles use a common border fallback. Long captions and hints are clipped. Narrow frames omit targets to preserve caption space. All four targets are selected by default. The theme's `.caption:selected` and `.caption:disabled` rules distinguish active and inactive captions. Use `shadow: true` on the window style and a `.shadow` rule for the shaded area.

## Control movement, resizing and zoom

Visibility and permission are separate. Hiding a target with `controls` does not disable its keyboard operation. Use the permission methods to restrict geometry changes.

| Target | Pointer action | Keyboard action | Configuration |
| --- | --- | --- | --- |
| CLOSE | Press `[×]` or `[X]` | F7 or Alt+X | Hide with `controls` |
| MOVE | Drag the caption or `[↔]` | F5 or Alt+M, then arrows | `movable(false)` |
| RESIZE | Drag `[↕]` or the lower-right corner | F6 or Alt+R, then arrows | `resizable(false)` |
| ZOOM | Press `[□]` to enlarge or `[▣]` to restore | Alt+Z when unbound | `zoomable(false)` |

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
