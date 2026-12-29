# Editable combo box

Offer common values while accepting a custom entry. The gallery starts with Daily.

=== "Modern Dark"

    ![Editable combo box in the widget gallery, Modern Dark](../assets/screens/parts/editable.webp)

=== "Modern Light"

    ![Editable combo box in the widget gallery, Modern Light](../assets/screens/parts/editable-light.webp)

=== "Retro"

    ![Editable combo box in the widget gallery, Retro](../assets/screens/parts/editable-retro.webp)

Use `textChanges().observeText` for editor changes and `observeSelection` for option events. Free text can leave `committedOptions()` empty. In modern mode click the text to place the caret and the arrow to open the popup. `validation(message)` sets a local error. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

var options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.combo("Period", options, true);
Node leaf = Node.leaf("period", period);
period.value("Every two weeks");
```

The equivalent constructor is `new ChoiceField("Period", options, ChoiceField.Kind.EDITABLE, 1)`. Options must fit one line. The first caption is the initial text. Use `value(text)` or `loadText(text)` to assign a single line of up to 128 UTF-16 units. CR and LF are rejected. An exact match selects the corresponding option. Free text can have no committed option.

While closed, type text including spaces. The current grapheme or a blank at the end is inverted. Left, Right, Home and End move the caret. Backspace and Delete remove graphemes. The closed arrow uses `.comboArrow` or `.comboArrow:focus` when the width exceeds two cells. ASCII displays `v`.

Press Enter, click or use Up or Down to open a preview. Space or Enter accepts the highlighted option while open. Click a row to commit it. Escape or loss of focus discards the preview. Check `opened()` for visibility. Use `value()` for the text and `selected()` for a matching option. `committedIndex()` is unavailable in editable mode.

## Preview and commit

Start with Daily and reserve three rows. Press Down to highlight Weekly while Daily remains committed. Press Enter to close the preview and commit Weekly. The closed field occupies the first row.

=== "Preview"

    ![Weekly highlighted while Daily remains selected](../assets/screens/parts/editable-preview.webp)

=== "Committed"

    ![Weekly displayed after Enter](../assets/screens/parts/editable-committed.webp)

## Navigate and inspect

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step while the preview is open. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly and closes any preview. Invalid indices raise `IndexOutOfBoundsException`. `listMode()` identifies lists. Style option rows with `.option`, `.option:focus` and `.option:selected`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. Free text survives the refresh.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. An editable combo rejects `committedIndex()` with `IllegalStateException`. Typing while closed and programmatic `value(text)` compare the text against all available captions. An exact match selects the first matching option.

## States, listeners and transitions

Free text can have no matching option. A matching caption selects its option. The text editor and its validation channel are independent of popup preview. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

**Registration** `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`, `TextChanges.observeText`, `Controls.Choice.observeValidation`. See the exact signatures, event fields and Java examples in [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability), [Ordinary text, confidential edits and validation](../listeners-fields.md#ordinary-text-confidential-edits-and-validation). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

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
    Matched --> FreeText : edit to unmatched text / TextChange then SELECTION
    FreeText --> Matched : type exact caption / TextChange then SELECTION
    FreeText --> FreeText : reject input / Validation REJECTED
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
