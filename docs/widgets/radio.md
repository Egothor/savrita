# Radio buttons

Use radio buttons when operators should see every alternative at once. The gallery starts with Daily selected.

=== "Modern Dark"

    ![Radio buttons in the widget gallery, Modern Dark](../assets/screens/parts/radio.webp)

=== "Modern Light"

    ![Radio buttons in the widget gallery, Modern Light](../assets/screens/parts/radio-light.webp)

=== "Retro"

    ![Radio buttons in the widget gallery, Retro](../assets/screens/parts/radio-retro.webp)

Modern groups show the label once. `SelectionChanges.observeSelection` reports highlight and committed option changes as distinct notifications. Navigation selects immediately. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

var options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.radio("Period", options);
Node leaf = Node.leaf("period", period).size(3, 3, 0);
period.select(1);
```

The equivalent constructor is `new ChoiceField("Period", options, ChoiceField.Kind.RADIO, 1)`. The first caption is initially selected. Legacy rows repeat the label and show `(*)` for the committed option or `( )` for an alternative. Navigation commits immediately. Click a row to select it. Enter or Space commits the highlighted row. Use `period.loadText("Weekly")` for an exact caption match. An unknown caption raises `IllegalArgumentException`.

## Navigate and inspect

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step through the options. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly and closes any preview. Invalid indices raise `IndexOutOfBoundsException`. For a fixed choice with maximum one, `committedIndex()` returns the selected index or −1 when empty. `listMode()` identifies lists. Style option rows with `.option`, `.option:focus` and `.option:selected`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. If the previous caption disappears, the text remains available through `value()` with no committed index. Check the index before submitting.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. The text setter `value(text)` raises `IllegalStateException` for a fixed choice. Use `loadText(text)` instead.

## States, listeners and transitions

Movement selects a single option immediately. The selected index and active caption normally move together. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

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
