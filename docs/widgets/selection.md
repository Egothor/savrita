# File selection status

![File selection status in the Modern Dark widget gallery](../assets/screens/parts/selection.webp)

The gallery displays the most recently accepted file in a status line. The line is a noninteractive `Controls.status` view. The [file picker](file.md) supplies the chosen name on activation.

```java
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.*;
import org.egothor.savrita.ui.*;

Resources data = new Resources("reports");
List<FilePicker.Entry> files = List.of(
        new FilePicker.Entry("Daily.csv", "daily", false),
        new FilePicker.Entry("Weekly.csv", "weekly", false));
long fileScope = data.epoch();
String[] chosen = {"No file selected"};
FilePicker picker = new FilePicker(data, "reports-key", "Reports",
        (key, context) -> Source.Work.direct(CompletableFuture.completedFuture(files)),
        file -> chosen[0] = file.name());
Node browser = Node.rows("browser",
        Node.leaf("file", picker),
        Node.leaf("selection", Controls.status(() -> data.epoch() == fileScope ? chosen[0] : "No file selected")).size(1, 1, 0));
Observation.Subscription accepted = picker.observe(change -> {
    if (change.kind() == FilePicker.Kind.SELECTED) {
        System.out.println("File accepted");
    }
});
```

Use the same controller for the timed session. Close `accepted` early or let the picker retire the observer at detachment. The initial text reads **Status: No file selected**. Down changes the cursor without changing this line. Press Enter to display **Status: Weekly.csv**. The status prefix takes eight UTF-16 units. Supply at most 4,088 units for the value. The supplier runs when the status leaf paints. Invalidate the leaf when changing its value outside the input handler. Long names clip to the available width. The caption and value occupy one row.

The callback owns the displayed name. The picker exposes the committed key and its directory through `state()` and `Kind.SELECTED` observations. Register on the picker for selection events. The status view is passive. Moving the highlight, opening a directory or repainting this line leaves the committed name alone. Check the original scope before showing it and clear the application model when replacing the picker for a new identity.

Place the direct control in a generated region with [`@Part` and the region companion](table.md#generated-region). The control retains the same ownership and listeners.

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/FilePicker.html">FilePicker</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `Controls.status(Supplier<String>)` | Required supplier. A null supplier fails. Supply a public single-line reading, up to 4,088 units with the default English prefix. |
| `FilePicker.observe(listener)` | Optional. The application updates the name only after acceptance. A scope change hides the old caption. |

For commands use a [status bar](statusbar.md#command-only-lines).

## States, listeners and transitions

The application owns the accepted name and scope. Subscribe to FilePicker for a successful acceptance. The displayed caption has no listener. Moving the highlight does not change it.

The example prints File accepted after the callback returns. `FilePicker.Change(source, target, kind, before, after, cause)` identifies the directory and committed identity in its snapshots. A second acceptance can notify again. The display has no focus, keyboard or pointer route.

**Registration** `FilePicker.observe`. See the exact signatures, event fields and Java examples in [File picker](../listeners-collections.md#file-picker). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Status : accept callback updates name / no view event
```
