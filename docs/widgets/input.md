# Single-line text field

Collect a short name or reference. The gallery shows Operations in the Name field.

=== "Modern Dark"

    ![Single-line text field in the widget gallery, Modern Dark](../assets/screens/parts/input.webp)

=== "Modern Light"

    ![Single-line text field in the widget gallery, Modern Light](../assets/screens/parts/input-light.webp)

=== "Retro"

    ![Single-line text field in the widget gallery, Retro](../assets/screens/parts/input-retro.webp)

Use `field.placeholder("Full name")` for the unfocused empty field. `field.textChanges().observeText(listener)` reports actual value, caret and viewport deltas. Enter can defer to the default command. `observeAccess` reports local enabled and read-only changes. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

TextField field = new TextField("Name", TextField.Kind.LINE);
field.maxLength(16);
Observation.Subscription edits = field.textChanges().observeText(change -> System.out.println(change.caret()));
field.value("Operations");
Node leaf = Node.leaf("entry", field).size(2, 2, 0);
String text = field.value();
```

The equivalent factory is `Controls.input("Name")`, returning a `Controls.Field`. Use a nonblank caption up to 128 UTF-16 units. The field starts empty, enabled and editable. `value(text)` replaces the contents and puts the caret at the end. `value()` returns the original string.

## Set the editor capacity

Call `maxLength(int units)` on an individual field before binding it to a form. The default is 128 UTF-16 units. Choose 1 through 128. A supplementary character such as 🙂 takes two units. A combining sequence such as `e\u0301` also takes two units, even though Backspace removes the whole grapheme. Spaces count. A limit below the current length throws `IllegalArgumentException` and leaves the previous limit and value intact.

The editor checks the whole insertion before changing text. A rejected keystroke or paste reports a validation rejection without a value change. An oversized `value(text)` throws `IllegalArgumentException`. Deleting a grapheme frees all its units. [Annotation validation](../annotations/reference.md) runs separately on the entered value.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `TextField(label, kind)` or `Controls.input(label)` | Required nonblank label, 1–128 UTF-16 units. Mode fixed at construction. Single line, default for the one-argument constructor. |
| `value(String), value()` | Empty at creation. String replacement places the caret at the end. Null input fails. |
| `maxLength(int)` | 128 UTF-16 units. Use 1–128 before binding. An invalid limit or one below the current length raises IllegalArgumentException. |
| `placeholder(String)` | Empty by default. Supply a nonblank public hint up to 128 units. Only visible when empty and unfocused in modern presentation. |
| `labelWidth(int)` | Zero selects automatic alignment. Use 1–4096 cells for an override. Modern presentation caps the aligned width at half the allocation. Invalid widths raise IllegalArgumentException. |
| `enabled(boolean)`, `readOnly(boolean)` | Initially true and false. Set independently. The field’s local focusability follows enabled. |
| `validation(String)` | Initially null. Use a nonblank caption up to 128 units. A blank or oversized caption fails. Pass null to clear. |

The modern roles are `.fieldLabel`, `.fieldValue`, `.fieldPlaceholder` and `.fieldError`. Do not store secrets in this editor. Use a [password field](password.md) for confidential input.

## Edit and navigate

Drag across ordinary text to select graphemes. Use the [session clipboard](../document-clipboard.md) to copy, cut or paste the selection. A read-only field allows copying.

The caret inverts the grapheme at the insertion point. At the end it inverts a blank cell. Moving it does not insert a character. A wide grapheme occupies two cells and both invert together. A click on either cell selects the same insertion boundary.

Left and Right move by grapheme cluster. Home and End move to the current line's endpoints. Backspace and Delete remove the previous and next grapheme respectively. Both CR and LF are forbidden. Invalid assignments throw `IllegalArgumentException`. Invalid insertions preserve the value and show a warning. A discarded paste produces a separate warning.

Use `new TextField("Name")` for the default LINE mode. Enter passes to the enclosing handler or window default. A click places the caret. Long values scroll horizontally to keep the insertion point visible.

The editable width includes two reserved cells. The first and last cells stay blank unless text continues past that edge. The current glyph set supplies ‹ and › or the ASCII alternatives `<` and `>`. Clicking a visible indicator moves the caret one grapheme in that direction without editing the value. With two cells only the edge indicators fit. With one cell the left indicator has priority when both directions are hidden. The editor retains its value and logical limit at every size.

## Validation on submission

```java
InputForm rules = new InputForm().field("entry", field, InputForm.required(6),
        InputForm.template("AA-###"));
field.value("AB-123");
boolean valid = rules.validate(root);
rules.close();
```

Register the same ID as the attached leaf. Validation focuses the first invalid eligible field and skips disabled fields. The template matches the entire value. Each A accepts an ASCII letter and each # accepts a digit. Use the boolean result to decide whether to submit.

A form accepts up to 256 distinct field IDs and instances, with 1–16 rules per field. Rules run in registration order until the first error for each field. A custom `InputForm.Rule` returns `null` on success or a nonblank diagnostic of at most 128 units.

- `required(maximum)` checks the stripped length and rejects blank text. The maximum is 1–128.
- `template(pattern)` matches the entire entered value against 1–112 printable ASCII characters. `A` matches an ASCII letter, `#` an ASCII digit and `?` either. Other characters match literally. For example, `AB-123` matches the template above.
- `optional(rule)` skips the rule for an empty string. Whitespace still reaches the supplied rule.

## Control availability and diagnostics

Use `readOnly(true)` to retain focus and navigation while blocking edits. Use `enabled(false)` to remove the field from traversal. Both permit programmatic assignments. Pass false to `readOnly` and true to `enabled` to restore interaction. The prompt marks read-only mode with `=` and disabled mode with `-`.

Set `validation("Required")` with a nonblank message of at most 128 UTF-16 units. Clear it with `validation(null)`. A user edit that changes the text clears the diagnostic. Reserve a final row for the `:error` state. Use the leaf class to style the field and the diagnostic state for the warning. In a one-row allocation the warning takes the place of the editor.

=== "Editable"

    ![Team field with a visible caret](../assets/screens/settings-initial.webp)

=== "Read-only"

    ![The Team field retains its value and shows a read-only marker](../assets/screens/settings-changed.webp)

=== "Validation"

    ![The required field displays a diagnostic and receives focus](../assets/screens/settings-validation.webp)

## Generated form

For a draft with Save, confirmation and Cancel, use the [record form processor](../annotations/forms.md). Add the imports at file scope and put the declaration inside your application class.

```java
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Input;

@Form(title = "Settings")
record Settings(@Input(label = "Name", max = 16, required = true) String name) {}
```

Keep the model holder in the application. Open the draft from a command with the live `root`. Confirmation replaces the saved record. Cancel leaves it unchanged.

```java
java.util.concurrent.atomic.AtomicReference<Settings> saved =
        new java.util.concurrent.atomic.AtomicReference<>(new Settings("Operations"));
Draft<Settings> draft = SettingsForm.open(root, saved.get(), saved::set);
```

The annotation limits validation after stripping. The direct `maxLength` limits every edit. [Defaults and declaration rules](../annotations/reference.md#record-component-controls).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/TextField.html">TextField</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Field.html">Controls.Field</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/InputForm.html">InputForm</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

A single line has a grapheme caret and horizontal viewport. Enter can defer to a default command. The field reports local enablement and read-only state separately from validation. Use the matching editor capability. A placeholder is passive.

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
