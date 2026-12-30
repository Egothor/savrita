# Status reading

Use a passive status row for a job or data source. Use the [status bar](statusbar.md) for executable shortcuts and the [error display](error.md) for expandable diagnostics.

![Stale queue capacity in the gallery](../assets/screens/parts/stale.webp)

The Modern Dark RGB gallery shows the last known queue capacity with a warning glyph and the word STALE. The text remains available in monochrome and the glyph follows the active catalogue.

## Create the view

```java
import org.egothor.savrita.ui.*;

String[] reading = {"Queue capacity"};
Node status = Node.leaf("state", Controls.status(Controls.Status.STALE, () -> reading[0]))
        .size(1, 1, 0);
```

Use a fresh leaf in a [row layout](../layout.md). The root owns it. This is a direct Java factory. A generated region can return the same view from a part.

| Factory | Required inputs | Result |
| --- | --- | --- |
| `Controls.status(Supplier<String>)` | Current message, up to 4,088 UTF-16 units | Localized status prefix, e.g. [file selection](selection.md) |
| `Controls.status(Status, Supplier<String>)` | Fixed state and current description | Glyph, localized state and message |

Both require non-null arguments. Keep the complete formatted line within 4,096 UTF-16 units. The supplier runs on the UI owner at paint time. Change the model and invalidate the root between turns. Replace the leaf to change the state. The leaf clips to one row. The status has no keyboard focus, pointer gesture, validation, semantic subscription or activity clock. The surrounding window controls exposure.

| State | Glyph role | Display style |
| --- | --- | --- |
| OK | STATUS_OK | bar |
| WARNING, STALE | STATUS_WARNING | secondaryBar |
| ERROR | STATUS_ERROR | displayError |
| INFO | STATUS_INFO | bar |
| IDLE, UNKNOWN | STATUS_IDLE | bar |

The single-supplier form uses the bar style or the legacy label path. See [theme selectors](styling.md) and <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html#status(org.egothor.savrita.ui.Controls.Status,java.util.function.Supplier)">Controls.status</a>.

```mermaid
stateDiagram-v2
    Reading --> Reading : invalidate and paint current message
    Reading --> Replaced : replace leaf with new fixed state
```
