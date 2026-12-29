# Selection list

Use a list to choose one or more reports. The gallery marks Daily and Monthly.

=== "Modern Dark"

    ![Selection list in the widget gallery, Modern Dark](../assets/screens/parts/list.webp)

=== "Modern Light"

    ![Selection list in the widget gallery, Modern Light](../assets/screens/parts/list-light.webp)

=== "Retro"

    ![Selection list in the widget gallery, Retro](../assets/screens/parts/list-retro.webp)

Modern lists show the group label once. `observeSelection` reports immutable added and removed caption IDs. The highlight is independent of membership for a multiple selection. Each delta contains at most 256 IDs. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

var options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.list("Reports", options, 3);
period.selected(java.util.Set.of(0, 2));
Node leaf = Node.leaf("reports", period).size(3, 3, 0);
```

The equivalent constructor is `new ChoiceField("Reports", options, ChoiceField.Kind.LIST, 3)`. The maximum must be between one and the option count. A list starts empty with the first option highlighted. Legacy rows repeat the label. An asterisk marks a committed item.

With maximum one, navigation commits immediately. With a higher maximum, navigation changes only the highlight. Press Enter or Space or click a row to toggle it. At capacity, remove a selection before adding another. For example, with maximum two and the example selection, unmark Daily before selecting Weekly.

Use `period.selected(indices)` to replace the entire selection. The indices must be valid and within the limit. An empty set clears it. This operation preserves the highlight. Use `period.select(1)` to replace the selection with Weekly and move the highlight. `period.value()` returns the first selected caption in selection order or an empty string when unselected, except for a retained caption after refresh. Use `selected()` for the full set. List mode rejects `loadText`.

## Navigate and inspect

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step through the options. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly and closes any preview. Invalid indices raise `IndexOutOfBoundsException`. For a fixed choice with maximum one, `committedIndex()` returns the selected index or −1 when empty. `listMode()` identifies lists. Style option rows with `.option`, `.option:focus` and `.option:selected`.

## Refresh dependent options

Only a list with maximum one supports refresh. Invoking `refreshOn` with a higher maximum raises `IllegalStateException`. For the example above, create a separate list with maximum one before using this pattern. Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. If the previous caption disappears, the text remains available through `value()` with no committed index. Check the index before submitting.

Calling `committedIndex()` on a list with maximum greater than one raises `IllegalStateException`. Use `selected()` to read the full selection. The `value(text)` setter and `loadText(text)` also reject list mode with `IllegalStateException`.

## States, listeners and transitions

A single list commits on movement. A multiple list moves its highlight independently and toggles membership on acceptance within the limit. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

**Registration** `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`. See the exact signatures, event fields and Java examples in [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Current --> Other : navigate to different available option / HIGHLIGHT then SELECTION
    Other --> Current : select prior option / changed HIGHLIGHT then SELECTION
```

```mermaid
stateDiagram-v2
    Unmarked --> Marked : accept within limit / SELECTION added
    Marked --> Unmarked : accept again / SELECTION removed
    Marked --> Marked : move highlight only / HIGHLIGHT
    Unmarked --> Unmarked : accept at limit / no membership event
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
