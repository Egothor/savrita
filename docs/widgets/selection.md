# File selection status

![File selection status in the widget gallery](../assets/screens/parts/selection.webp)

The gallery displays the most recently accepted file in a status line. The line is a noninteractive `Controls.status` view. The [file picker](file.md) supplies the chosen name on activation.

```java
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.*;
import org.egothor.savrita.ui.*;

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
```

Use a session with `Resources data = new Resources("reports")`. The initial text reads **Status: No file selected**. Down changes the cursor without changing this line. Press Enter to display **Status: Weekly.csv**. The status prefix takes eight UTF-16 units. Supply at most 4,088 units for the value. The supplier runs when the status leaf paints. Invalidate the leaf when changing its value outside the input handler. Long names clip to the available width. The caption and value occupy one row.


The callback owns the displayed name. The picker exposes the committed key and its directory through `state()` and `Kind.SELECTED` observations. Register on the picker for selection events. The status view is passive. Moving the highlight, opening a directory or repainting this line leaves the committed name alone. Check the original scope before showing it and clear the application model when replacing the picker for a new identity.

## States, listeners and transitions

The application owns the accepted name and scope. Subscribe to FilePicker for a successful acceptance. The displayed caption has no listener. Moving the highlight does not change it.

**Registration** `FilePicker.observe`. See the exact signatures, event fields and Java examples in [File picker](../listeners-collections.md#file-picker). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Model --> Status : accept callback updates name / no view event
```
