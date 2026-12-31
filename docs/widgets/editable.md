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

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

java.util.List<String> options = java.util.List.of("Daily", "Weekly", "Monthly");
Controls.Choice period = Controls.combo("Period", options, true);
Node leaf = Node.leaf("period", period);
Observation.Subscription choices = period.observeSelection(change ->
        System.out.println(change.kind()));
period.value("Every two weeks");
```

The equivalent constructor is `new ChoiceField("Period", options, ChoiceField.Kind.EDITABLE, 1)`. Options must fit one line. The first caption is the initial text. Use `value(text)` or `loadText(text)` to assign a single line of up to 128 UTF-16 units. CR and LF are rejected. An exact match selects the corresponding option. Free text can have no committed option.

While closed, type text including spaces. The current grapheme or a blank at the end is inverted. Left, Right, Home and End move the caret. Backspace and Delete remove graphemes. The first and last editable cells reserve space for [overflow indicators](input.md). Click an indicator to move one grapheme. The separate expansion arrow uses `.comboArrow` or `.comboArrow:focus` at the right edge. ASCII displays `v`.

Press Enter, click the arrow or use Up or Down to open a preview. A click inside the closed text area positions the caret. Space or Enter accepts the highlighted option while open. Click a row to commit it. Escape or loss of focus discards the preview. Check `opened()` for visibility. Use `value()` for the text and `selected()` for a matching option. `committedIndex()` is unavailable in editable mode.

## Preview and commit

Start with Daily and reserve three rows. Press Down to highlight Weekly while Daily remains committed. Press Enter to close the preview and commit Weekly. The closed field occupies the first row.

=== "Preview"

    ![Weekly highlighted while Daily remains selected](../assets/screens/parts/editable-preview.webp)

=== "Committed"

    ![Weekly displayed after Enter](../assets/screens/parts/editable-committed.webp)

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `ChoiceField(label, options, Kind.EDITABLE, 1)` | Caption and copied, unique options are required. Blank or overlong captions, duplicates and invalid limits raise IllegalArgumentException. Null arguments fail. |
| `index()`, `highlight()` | Zero-based position and caption. Start at the first option. `select(int)` commits one option and closes a preview. |
| `selected()`, `committedOptions()` | Immutable sets of indices and captions. Initially the first option. A set assignment is available only in list mode. |
| `enabled(boolean)` | True by default. False removes local focus eligibility. An open popup closes before the access event. |
| `refreshOn(inputs, source)`, `refresh()` | Off by default. For maximum one, rebuild only when the input snapshot differs. Mutually exclusive with suggestions. |
| `opened()`, `labelWidth(int)` | Initially closed. Zero uses shared alignment. Set 1–4096 cells for a local override. Modern labels occupy at most half the field. Other widths raise IllegalArgumentException. |
| `value(String)`, `validation(String)` | Free text up to 128 units. The initial text is the first caption. A public error caption of 1–128 units replaces the initial null diagnostic. Pass null to clear. |
| `suggest(Resources, Source)` | Off by default. Call once before attachment, without refreshOn. The controller belongs to the session. Repeating or combining these modes raises IllegalStateException. |

The modern prompt and current text use `.fieldLabel` and `.fieldValue`. Arrows use `.comboArrow`, and the popup uses `.option`.

## Navigate and inspect

Supply a nonblank label and 1–256 distinct nonblank captions. Each string is limited to 128 UTF-16 units. The control copies the options. Up and Down step through them. Left and Right also step while the preview is open. Home and End jump to the endpoints during option navigation. Page Up and Page Down move by the visible height. The wheel moves one option. Navigation stops at the bounds. In a window with a default command, Enter defers to the default unless an open preview consumes it.

Use `period.index()` for the zero-based highlight, `period.selected()` for an immutable set of committed indices and `period.value()` for the current text. `period.select(2)` commits Monthly and closes any preview. Invalid indices raise `IndexOutOfBoundsException`. `listMode()` identifies lists. Style option rows with `.option`, `.option:focus` and `.option:selected`.

## Refresh dependent options

Register `period.refreshOn(inputs, source)` with a supplier of immutable input snapshots and a supplier of replacement captions. The constructor supplies the initial options. Call `period.refresh()` after changing dependencies. Equal snapshots skip the source. Replacement options must satisfy the original constructor constraints. Changed captions close the preview and reset the highlight to the matching caption or the first row. Free text survives the refresh.

Only lists accept the set setter `selected(indices)`. Here it raises `IllegalArgumentException`. An editable combo rejects `committedIndex()` with `IllegalStateException`. Typing while closed and programmatic `value(text)` compare the text against all available captions. An exact match selects the first matching option.

## Asynchronous suggestions

For a searchable field, use a fresh editable combo instead of the earlier `period`. Configure it before placing it in a leaf. This provider returns only matching labels from the immutable example list.

```java
org.egothor.savrita.data.Resources data = new org.egothor.savrita.data.Resources("periods");
Controls.Choice search = Controls.combo("Period", options, true);
search.value("");
search.suggest(data, (query, context) -> org.egothor.savrita.data.Source.Work.direct(
        java.util.concurrent.CompletableFuture.completedFuture(
                options.stream().filter(name -> name.startsWith(query)).toList())));
Node searchLeaf = Node.leaf("search", search);
```

Run the same controller in a timed session. Type `W` to request Weekly. A ready result replaces the options, leaving free text committed until acceptance. Each nonblank query has at most 128 units. Return 0–32 unique public captions, each 1–128 units without control characters. New input, blur or scope retirement invalidates old results. Pending, empty and failed queries cannot commit an old answer. See the [complete suggestion example](../commands.md#editable-suggestions).

![Editable combo with W and a preview of Weekly, Modern Dark RGB](../assets/presentation/gb7-suggestions.svg)

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Choice;
import org.egothor.savrita.annotation.ChoiceKind;

@Form(title = "Settings")
record Settings(@Choice(label = "Period", kind = ChoiceKind.EDITABLE) String period) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings("Every two weeks"));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set,
        java.util.Map.of("period", java.util.List.of("Daily", "Weekly", "Monthly")));
```

The options map uses the component name. [Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/ChoiceField.html">ChoiceField</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Choice.html">Controls.Choice</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.html">Controls</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

Free text can have no matching option. A matching caption selects its option. The text editor and its validation channel are independent of popup preview. Use observeSelection for highlight and commitment, observeViewport for option rows and observeAccess for local enablement. Refresh uses the existing binding inputs. An unchanged option set is silent.

The assignment removes the initial matching option and reports SELECTION. Free text remains available through value(). `TextChange(source, target, previous, current, priorCaret, caret, priorTop, top, priorLeft, left, cause)` precedes any resulting `Validation(target, invalid, rejected, cause)` and selection notifications. `ChoiceChange(source, target, popupSerial, kind, previous, current, added, removed, reason, cause)` carries caption IDs and immutable membership deltas. Opening reports OPENED. Movement within the popup can report HIGHLIGHT. Acceptance adds COMMITTED even for an unchanged option, then CLOSED. A changed preview can roll back with PREVIEW_CANCELLED before CLOSED. `ListViewportChange(target, before, after, cause)` follows selection changes when first row, capacity or count changes. A closed popup has zero capacity. `Access(target, enabled, readOnly, cause)` reports local enablement with readOnly false. Close `choices` on early removal or let detachment retire it.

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
