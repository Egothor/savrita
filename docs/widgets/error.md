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

## Configuration

| API | Startup and runtime |
| --- | --- |
| `ErrorDisplay(String, String)` | Required fixed summary and details. Initially collapsed. |
| `expanded(boolean)`, `expanded()` | Toggle or inspect disclosure on the owner thread. |
| `range()`, `position(int)` | Current body viewport, initially at zero. |

Use the direct factory in a [leaf](index.md#build-a-view-tree). The root owns the attached view. See <a href="../../javadoc/core/org/egothor/savrita/ui/ErrorDisplay.html">ErrorDisplay</a> and [styling](styling.md).

## Presentation and observation

Modern reports reserve a status and disclosure row when at least two rows fit. Enter switches between summary and details and resets the body offset. Use `observeDetails` for disclosure transitions and `observableModel()` for the shared body range. Neither event includes the diagnostic text.

## States, listeners and transitions

```java
try (Observation.Subscription changes = report.observeDetails(event ->
        System.out.println(event.expanded()))) {
    report.expanded(true);
}
```

This prints true once. DetailsChanged carries target, cause and expanded. An observable range change can precede disclosure. Equal settings are silent. Delivery runs on the owner without replay. Close the subscription to stop future events. Detach retires it. Nested events queue and observer failures leave other subscriptions active.

Disclosure and scroll position belong to the display. The immutable report body never enters event payloads. A dialog that hosts the display has a separate root disposition. Opening details resets the body position.

**Registration** `ErrorDisplay.observeDetails`, `ScrollBar.ObservableModel.observeRange`, `Root.observeDialogs`. See the exact signatures, event fields and Java examples in [Paragraph and error disclosure](../listeners-displays.md#paragraph-and-error-disclosure), [Scroll bars and linked models](../listeners-displays.md#scroll-bars-and-linked-models), [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Summary --> Details : expand / changed RangeChange then DetailsChanged true
    Details --> Summary : collapse / changed RangeChange then DetailsChanged false
```

```mermaid
stateDiagram-v2
    Top --> Scrolled : position changes / RangeChange
    Scrolled --> Top : disclosure resets position / RangeChange before DetailsChanged
```
