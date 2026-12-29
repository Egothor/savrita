# Inline selector

Use an inline selector for a short ordered choice. The gallery starts with Daily and shows an arrow toward Weekly.

![Inline selector in the widget gallery](../assets/screens/parts/select.webp)

In modern mode the two direction cells indicate availability. Clicking the centre leaves the value unchanged. `observeSelection` reports actual changes and endpoints produce no selection event. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

var options = java.util.List.of("Daily", "Weekly", "Monthly");
Select period = new Select("Period", options);
Node leaf = Node.leaf("period", period);
period.loadText("Weekly");
```

The first caption is selected initially. Options must fit one line. Navigation commits immediately. The left arrow appears when a previous value exists and the right arrow appears when another value follows. The label disappears when the full prompt does not fit between the two arrow cells. Below three cells the control displays just the current value.

Click the first cell to step back when the line is wider than one cell. Click the last cell to advance. Legacy mode also advances on other clicks. Use `loadText("Weekly")` for an exact match. An unknown caption raises `IllegalArgumentException`. Enter or Space commits the current option without opening a dropdown.

## Navigate and inspect

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step through the options. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly. Invalid indices raise `IndexOutOfBoundsException`. `committedIndex()` returns the selected index or −1 when empty. Both `listMode()` and `opened()` return false. Style the inline selection with `.option` and `.option:focus`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. If the previous caption disappears, the text remains available through `value()` with no committed index. Check the index before submitting.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. The text setter `value(text)` raises `IllegalStateException` for a fixed choice. Use `loadText(text)` instead.

## States, listeners and transitions

Select inherits Choice. An arrow or endpoint click selects immediately. It has no popup or editor. One position is visible at a time. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

**Registration** `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`. See the exact signatures, event fields and Java examples in [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Current --> Other : navigate to different available option / HIGHLIGHT then SELECTION
    Other --> Current : select prior option / changed HIGHLIGHT then SELECTION
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
