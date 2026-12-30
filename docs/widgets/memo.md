# Multiline text field

Edit a short note across several lines. The gallery shows a five-row allocation with scrolling.

=== "Modern Dark"

    ![Multiline text field in the widget gallery, Modern Dark](../assets/screens/parts/memo.webp)

=== "Modern Light"

    ![Multiline text field in the widget gallery, Modern Light](../assets/screens/parts/memo-light.webp)

=== "Retro"

    ![Multiline text field in the widget gallery, Retro](../assets/screens/parts/memo-retro.webp)

Use `field.textChanges().observeText(listener)` to observe text, caret and viewport changes. The vertical offset counts lines and the horizontal offset counts cells. The modern memo reserves a feedback row when at least four rows are available. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

TextField field = new TextField("Notes", TextField.Kind.MULTILINE);
Observation.Subscription edits = field.textChanges().observeText(change -> System.out.println(change.caret()));
field.value("First line\nSecond line\nThird line\nFourth line\nLast line");
Node leaf = Node.leaf("entry", field).size(6, 6, 0);
String text = field.value();
```

The equivalent factory is `Controls.multiline("Notes")`, returning a `Controls.Field`. Use a nonblank caption up to 128 UTF-16 units. The field starts empty, enabled and editable. `value(text)` replaces the contents and puts the caret at the end. `value()` returns the original string.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `TextField(label, kind)` or `Controls.multiline(label)` | Required nonblank label, 1–128 UTF-16 units. Mode fixed at construction. Multiline, LF counts as one unit. |
| `value(String), value()` | Empty at creation. String replacement places the caret at the end. Null input fails. |
| `maxLength(int)` | 128 UTF-16 units. Use 1–128 before binding. An invalid limit or one below the current length raises IllegalArgumentException. |
| `placeholder(String)` | Empty by default. Supply a nonblank public hint up to 128 units. Only visible when empty and unfocused in modern presentation. |
| `labelWidth(int)` | Zero selects automatic alignment. Use 1–4096 cells for an override. Modern presentation caps the aligned width at half the allocation. Invalid widths raise IllegalArgumentException. |
| `enabled(boolean)`, `readOnly(boolean)` | Initially true and false. Set independently. The field’s local focusability follows enabled. |
| `validation(String)` | Initially null. Use a nonblank caption up to 128 units. A blank or oversized caption fails. Pass null to clear. |

The modern roles are `.fieldLabel`, `.fieldValue`, `.fieldPlaceholder` and `.fieldError`. Do not store secrets in this editor. Use a [password field](password.md) for confidential input.

## Edit and navigate

Drag between text positions to select a logical range. The [session clipboard](../document-clipboard.md) preserves internal line feeds and respects the memo limit.

The caret inverts the grapheme at the insertion point. At the end it inverts a blank cell. Moving it does not insert a character. A wide grapheme occupies two cells and both invert together. A click on either cell selects the same insertion boundary.

Left and Right move by grapheme cluster. Home and End move to the current line's endpoints. Backspace and Delete remove the previous and next grapheme respectively. The default limit is 128 UTF-16 units. Use `maxLength(int units)` to set a [smaller capacity](input.md#set-the-editor-capacity). Each LF takes one unit. CR is forbidden. Invalid assignments throw `IllegalArgumentException`. Invalid insertions preserve the value and show a warning. A discarded paste produces a separate warning.

Enter inserts LF. Up and Down move between lines. Page Up and Page Down scroll by the visible row count when at least two text rows are available. The wheel scrolls vertically. Click the text to place the caret or use the scroll tracks to move the viewport.

The editor reserves a bottom row and a right column for tracks when space permits. With at least three usable rows and two text columns, the memo presentation shows tracks and draggable thumbs. Use `.memo`, `.track` and `.thumb` to style them. A diagnostic consumes another row. Assigning a value resets the viewport offsets.

## Validate notes

```java
InputForm rules = new InputForm().field("entry", field, InputForm.required(128));
boolean valid = rules.validate(root);
rules.close();
```

Use the attached leaf ID. The rule rejects blank text and measures the stripped value. On failure the first invalid eligible field receives focus. Disabled fields are skipped. The editor checks its configured capacity against the original text, including line feeds.

## Control availability and diagnostics

Use `readOnly(true)` to retain focus and navigation while blocking edits. Use `enabled(false)` to remove the field from traversal. Both permit programmatic assignments. Pass false to `readOnly` and true to `enabled` to restore interaction. The prompt marks read-only mode with `=` and disabled mode with `-`.

Set `validation("Required")` with a nonblank message of at most 128 UTF-16 units. Clear it with `validation(null)`. A user edit that changes the text clears the diagnostic. Reserve a final row for the `:error` state. Use the leaf class to style the field and the diagnostic state for the warning. In a one-row allocation the warning takes the place of the editor.

[Compare settings and rendered states](states.md).

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Memo;

@Form(title = "Settings")
record Settings(@Memo(label = "Notes", rows = 5) String notes) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings("First line"));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set);
```

[Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/TextField.html">TextField</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Field.html">Controls.Field</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/InputForm.html">InputForm</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

Line breaks, caret movement, horizontal and vertical reveal update one shared editor snapshot. Enter inserts a line break when allowed. The field reports local enablement and read-only state separately from validation. Use the matching editor capability. A placeholder is passive.

The first assignment reports `TextChange(source, target, previous, current, priorCaret, caret, priorTop, top, priorLeft, left, cause)`. The example prints the caret. Movement alone can notify. The confidential channel throws IllegalStateException. Text delivery precedes any resulting `Validation(target, invalid, rejected, cause)`. A refused edit reports rejection without changing the value. `Access(target, enabled, readOnly, cause)` reports local flags only. Close `edits` early with `edits.close()` or let detachment retire it.

**Registration** `TextChanges.observeText`, `Controls.Field.observeValidation`, `Controls.Field.observeAccess`. See the exact signatures, event fields and Java examples in [Ordinary text, confidential edits and validation](../listeners-fields.md#ordinary-text-confidential-edits-and-validation), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Empty --> Filled : insert or set nonempty text / TextChange
    Filled --> Filled : edit or replace with different text / TextChange
    Filled --> Empty : delete last grapheme or set empty text / TextChange
    Filled --> Filled : move caret or viewport / TextChange if position differs
    Filled --> Filled : unchanged value and position / no event
```

```mermaid
stateDiagram-v2
    Clear --> Invalid : validation sets diagnostic / Validation INVALID
    Clear --> Invalid : refused input sets warning / Validation REJECTED
    Invalid --> Invalid : reject another edit / Validation REJECTED
    Invalid --> Clear : clear last warning or diagnostic / Validation CLEAR
```

```mermaid
stateDiagram-v2
    Editable --> ReadOnly : readOnly true / Access
    ReadOnly --> Editable : readOnly false / Access
```

```mermaid
stateDiagram-v2
    Enabled --> Disabled : enabled false / Access
    Disabled --> Enabled : enabled true / Access
```
