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
String[] chosen = {"No file selected"};
FilePicker picker = new FilePicker(data, "Reports",
        (key, context) -> Source.Work.direct(CompletableFuture.completedFuture(files)),
        file -> chosen[0] = file.name());
Node browser = Node.rows("browser",
        Node.leaf("file", picker),
        Node.leaf("selection", Controls.status(() -> chosen[0])).size(1, 1, 0));
```

Use a session with `Resources data = new Resources("reports")`. The initial text reads **Status: No file selected**. Down changes the cursor without changing this line. Press Enter to display **Status: Weekly.csv**. The status prefix takes eight UTF-16 units. Supply at most 4,088 units for the value. The supplier runs when the status leaf paints. Invalidate the leaf when changing its value outside the input handler. Long names clip to the available width. The caption and value occupy one row.

