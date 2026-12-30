# Fixed combo box

Use a dropdown for a single choice when the form has only one row available. The gallery initially displays Daily.

![Fixed combo box in the Modern Dark widget gallery](../assets/screens/parts/combo.webp)

The modern field retains its committed text and changes its arrow while the root positions the popup above or below the anchor. The outline starts at the value column when space permits. Green marks the committed option and amber marks a separate preview. In monochrome the highlight uses reverse video and the selection retains its mark. A one-row field is sufficient. The popup follows movement and resizing. Escape reports a cancellation only when the highlight actually rolls back. The legacy example below reserves rows for preview. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

java.util.List<String> options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.combo("Period", options, false);
Node leaf = Node.leaf("period", period);
Observation.Subscription choices = period.observeSelection(change ->
        System.out.println(change.kind()));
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

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `ChoiceField(label, options, Kind.COMBO, 1)` | Caption and copied, unique options are required. Blank or overlong captions, duplicates and invalid limits raise IllegalArgumentException. Null arguments fail. |
| `index()`, `highlight()` | Zero-based position and caption. Start at the first option. `select(int)` commits one option and closes a preview. |
| `selected()`, `committedOptions()` | Immutable sets of indices and captions. Initially the first option. A set assignment is available only in list mode. |
| `enabled(boolean)` | True by default. False removes local focus eligibility. An open popup closes before the access event. |
| `refreshOn(inputs, source)`, `refresh()` | Off by default. For maximum one, rebuild only when the input snapshot differs. Set the suppliers before use. |
| `opened()`, `labelWidth(int)` | Initially closed. Zero uses shared alignment. Set 1–4096 cells for a local override. Modern labels occupy at most half the field. Other widths raise IllegalArgumentException. |
| `textChanges()`, `validation(String)`, `observeValidation(listener)` | Editable combo only. These calls raise IllegalStateException here. |

The modern prompt and current text use `.fieldLabel` and `.fieldValue`. Arrows use `.comboArrow`, and the popup uses `.option`.

## Navigate and inspect

For typed free text and clipboard editing, use an [editable combo](editable.md).

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step through the options. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly and closes any preview. Invalid indices raise `IndexOutOfBoundsException`. For a fixed choice with maximum one, `committedIndex()` returns the selected index or −1 when empty. `listMode()` identifies lists. Style option rows with `.option`, `.option:focus` and `.option:selected`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. If the previous caption disappears, the text remains available through `value()` with no committed index. Check the index before submitting.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. The text setter `value(text)` raises `IllegalStateException` for a fixed choice. Use `loadText(text)` instead.

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Choice;

@Form(title = "Settings")
record Settings(@Choice(label = "Period") String period) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings("Daily"));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set,
        java.util.Map.of("period", java.util.List.of("Daily", "Weekly", "Monthly")));
```

The options map uses the component name. [Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/ChoiceField.html">ChoiceField</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Choice.html">Controls.Choice</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

The popup holds a provisional highlight. Accepting a choice closes it. Escape restores the prior highlight. A missing fixed option after refresh can leave no selection. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

The assignment moves from Daily to Weekly and reports HIGHLIGHT followed by SELECTION. `ChoiceChange(source, target, popupSerial, kind, previous, current, added, removed, reason, cause)` carries caption IDs and immutable membership deltas. Opening reports OPENED. Movement within the popup can report HIGHLIGHT. Acceptance adds COMMITTED even for an unchanged option, then CLOSED. A changed preview can roll back with PREVIEW_CANCELLED before CLOSED. `ListViewportChange(target, before, after, cause)` follows selection changes when first row, capacity or count changes. A closed popup has zero capacity. `Access(target, enabled, readOnly, cause)` reports local enablement with readOnly false. Close `choices` on early removal or let detachment retire it.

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
