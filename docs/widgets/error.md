# Error display

Start with a short summary. Let an operator expand safe diagnostic details on demand.

![Error display in a Savrita terminal](../assets/screens/parts/error.webp)

## Create the view

```java
import org.egothor.savrita.ui.*;
import java.util.List;

ErrorDisplay report = new ErrorDisplay("Import failed", "The file is unavailable.");
Node diagnostic = Node.leaf("report", report).size(3, 3, 0);
```

The report initially presents its summary. Enter toggles the detailed text. `expanded()` reads this state and `expanded(boolean)` sets it. Switching views resets scrolling. Both strings must be nonblank, at most 4096 UTF-16 units each and free of CR. Supply text suitable for the user, including any details that may become visible.

The report delegates scrolling to its paragraph and provides `range()` and `position(index)` for a separate scroll bar. Pointer activation belongs to the surrounding controls. For a modal presentation, pass a fresh report to `root.error(bounds, category, report)`. The dialog supplies a scroll bar, a details command and a close command.

Select the report and press Enter to alternate between summary and details. Use the same navigation as a [paragraph](paragraph.md).

## Inspect the details

Press Enter while the report has focus. The details replace the summary. Press Enter again to return to the summary.

![Expanded report displaying the cause of the failed import](../assets/screens/parts/error-details.webp)
