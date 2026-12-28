# File picker

![File picker in the widget gallery](../assets/screens/parts/file.webp)

Use an application-owned directory service. The picker accepts opaque keys and passes the chosen entry to your callback.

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

The example supplies a flat listing. A directory-aware source uses the request key to return the appropriate immutable list. Import `org.egothor.savrita.data.Source` and `java.util.concurrent.CompletableFuture`. Use the same `Resources` controller as the timed session.

The constructor starts loading the initial directory. Each `Entry(name, key, directory)` has a display name and opaque application key, both nonblank and at most 128 UTF-16 units. The directory flag controls activation. Supply at most 256 entries. A larger response produces **Too many entries** and the picker exposes no selectable rows.

The first row displays the directory and load status. Up, Down, Home, End, Page Up and Page Down navigate a ready listing. Enter or a click opens a directory or passes a file to the acceptance callback on the UI thread. Backspace returns to the preceding directory. The picker retains up to 16 parent directories. A scope change clears navigation and prevents further interaction with the old listing. Closing the picker disposes its read resource.

The first entry starts under the cursor. A leading `>` marks the current entry and `/` identifies a directory. A successful response shows the entry count. Style rows with `.record` and the current row with `.record:focus`. The heading uses the enclosing surface. If a child directory fails, press Backspace to return to its parent. After an initial failure or a scope change, correct the source or restore access and replace the picker. The old picker retains its original scope.

Create `Resources data = new Resources("reports")` on the owner thread before constructing the picker. With focus on the picker, press Down then Enter to display Weekly.csv in the status row. Validate the selected key in the service before opening a file.

## Recover the initial listing

```java
var replacement = new FilePicker(data, "Reports",
        (key, context) -> Source.Work.direct(CompletableFuture.completedFuture(files)),
        file -> chosen[0] = file.name());
root.replace("file", Node.leaf("file", replacement));
```

The root closes the previous view. Use a fresh picker with the current controller and clear the displayed choice if the scope changed. Keep authorization checks in the directory service.
