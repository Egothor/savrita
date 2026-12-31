# Radio buttons

Use radio buttons when operators should see every alternative at once. The gallery starts with Daily selected.

=== "Modern Dark"

    ![Radio buttons in the widget gallery, Modern Dark](../assets/screens/parts/radio.webp)

=== "Modern Light"

    ![Radio buttons in the widget gallery, Modern Light](../assets/screens/parts/radio-light.webp)

=== "Retro"

    ![Radio buttons in the widget gallery, Retro](../assets/screens/parts/radio-retro.webp)

The group label occupies a separate column beside the first row. All options start at the same column. `SelectionChanges.observeSelection` reports highlight and committed option changes as distinct notifications. Navigation selects immediately. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

java.util.List<String> options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.radio("Period", options);
Node leaf = Node.leaf("period", period).size(3, 3, 0);
Observation.Subscription choices = period.observeSelection(change ->
        System.out.println(change.kind()));
period.select(1);
```

The equivalent constructor is `new ChoiceField("Period", options, ChoiceField.Kind.RADIO, 1)`. The first caption is initially selected. Legacy rows show `(*)` for the committed option or `( )` for an alternative. Navigation commits immediately. Click a row to select it. Enter or Space commits the highlighted row. Use `period.loadText("Weekly")` for an exact caption match. An unknown caption raises `IllegalArgumentException`.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `ChoiceField(label, options, Kind.RADIO, 1)` | Caption and copied, unique options are required. Blank or overlong captions, duplicates and invalid limits raise IllegalArgumentException. Null arguments fail. |
| `index()`, `highlight()` | Zero-based position and caption. Start at the first option. `select(int)` commits one option and closes a preview. |
| `selected()`, `committedOptions()` | Immutable sets of indices and captions. Initially the first option. A set assignment is available only in list mode. |
| `enabled(boolean)` | True by default. False removes local focus eligibility. Use the parent node for inherited availability. |
| `refreshOn(inputs, source)`, `refresh()` | Off by default. For maximum one, rebuild only when the input snapshot differs. Set the suppliers before use. |
| `labelWidth(int)` | Combo only. Any call here raises IllegalArgumentException. |
| `textChanges()`, `validation(String)`, `observeValidation(listener)` | Editable combo only. These calls raise IllegalStateException here. |

Use a [fixed combo](combo.md) when a popup makes better use of space. Use `.option:focus` for the highlighted row and `.option:selected` for membership.

## Navigate and inspect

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
import org.egothor.savrita.annotation.ChoiceKind;

@Form(title = "Settings")
record Settings(@Choice(label = "Period", kind = ChoiceKind.RADIO) String period) {}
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

Movement selects a single option immediately. The selected index and active caption normally move together. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

The assignment moves from Daily to Weekly and reports HIGHLIGHT followed by SELECTION. `ChoiceChange(source, target, popupSerial, kind, previous, current, added, removed, reason, cause)` carries caption IDs and immutable membership deltas. `ListViewportChange(target, before, after, cause)` follows selection changes when first row, capacity or count changes. `Access(target, enabled, readOnly, cause)` reports local enablement with readOnly false. Close `choices` on early removal or let detachment retire it.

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
