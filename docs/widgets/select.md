# Inline selector

Use an inline selector for a short ordered choice. The gallery starts with Daily and shows an arrow toward Weekly.

![Inline selector in the widget gallery](../assets/screens/parts/select.webp)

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

Click the first cell to step back when the line is wider than one cell. Other clicks advance. Use `loadText("Weekly")` for an exact match. An unknown caption raises `IllegalArgumentException`. Enter or Space commits the current option without opening a dropdown.

## Navigate and inspect

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step through the options. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly. Invalid indices raise `IndexOutOfBoundsException`. `committedIndex()` returns the selected index or −1 when empty. Both `listMode()` and `opened()` return false. Style the inline selection with `.option` and `.option:focus`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. If the previous caption disappears, the text remains available through `value()` with no committed index. Check the index before submitting.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. The text setter `value(text)` raises `IllegalStateException` for a fixed choice. Use `loadText(text)` instead.
