# Fixed combo box

Use a dropdown for a single choice when the form has only one row available. The gallery initially displays Daily.

![Fixed combo box in the widget gallery](../assets/screens/parts/combo.webp)

The modern field retains its committed text and changes its arrow while the root positions the popup above or below the anchor. The outline starts at the value column when space permits. Green marks the committed option and amber marks a separate preview. In monochrome the highlight uses reverse video and the selection retains its mark. A one-row field is sufficient. The popup follows movement and resizing. Escape reports a cancellation only when the highlight actually rolls back. The legacy example below reserves rows for preview. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

var options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.combo("Period", options, false);
Node leaf = Node.leaf("period", period);
period.loadText("Weekly");
```

The equivalent constructor is `new ChoiceField("Period", options, ChoiceField.Kind.COMBO, 1)`. The first caption is selected initially. Use `loadText("Weekly")` to match a caption exactly. An unknown caption raises `IllegalArgumentException`. The closed control shows its label, current value and a downward arrow. The final cell uses `.comboArrow` or `.comboArrow:focus` when the width exceeds two cells. ASCII displays `v`.

Click, press Enter or Space, or navigate to open a preview. Move to Monthly and compare `period.index()` with `period.committedIndex()`. Only the highlight changes. Press Enter or Space or click an option to commit. Escape or loss of focus restores the original highlight. Use `period.opened()` to check preview visibility. Allow enough rows for the choices or navigate the visible range.

## Preview and commit

Start with Daily and reserve three rows. Press Down to highlight Weekly while Daily remains committed. Press Enter to close the preview and commit Weekly. The closed field occupies the first row.

=== "Preview"

    ![Weekly highlighted while Daily remains selected](../assets/screens/parts/combo-preview.webp)

=== "Committed"

    ![Weekly displayed after Enter](../assets/screens/parts/combo-committed.webp)

## Navigate and inspect

For an editable combo with its list closed, the [session clipboard](../document-clipboard.md) can select all and edit the free text. Preview and fixed choices remain separate from text operations.

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step through the options. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly and closes any preview. Invalid indices raise `IndexOutOfBoundsException`. For a fixed choice with maximum one, `committedIndex()` returns the selected index or −1 when empty. `listMode()` identifies lists. Style option rows with `.option`, `.option:focus` and `.option:selected`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. If the previous caption disappears, the text remains available through `value()` with no committed index. Check the index before submitting.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. The text setter `value(text)` raises `IllegalStateException` for a fixed choice. Use `loadText(text)` instead.

## States, listeners and transitions

The popup holds a provisional highlight. Accepting a choice closes it. Escape restores the prior highlight. A missing fixed option after refresh can leave no selection. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

**Registration** `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`. See the exact signatures, event fields and Java examples in [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Closed --> Preview : open popup / OPENED then changed HIGHLIGHT
    Preview --> Preview : move to different option / HIGHLIGHT
    Preview --> Closed : accept / changed SELECTION then COMMITTED and CLOSED
    Preview --> Closed : Escape or blur after movement / changed HIGHLIGHT then PREVIEW_CANCELLED and CLOSED
    Preview --> Closed : Escape without movement / CLOSED
    Preview --> Closed : select or replace options / changed states then CLOSED
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
