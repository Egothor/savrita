# Single-line text field

Collect a short name or reference. The gallery shows Operations in the Name field.

![Single-line text field in the widget gallery](../assets/screens/parts/input.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

TextField field = new TextField("Name", TextField.Kind.LINE);
field.value("Operations");
Node leaf = Node.leaf("entry", field).size(2, 2, 0);
String text = field.value();
```

The equivalent factory is `Controls.input("Name")`, returning a `Controls.Field`. Use a nonblank caption up to 128 UTF-16 units. The field starts empty, enabled and editable. `value(text)` replaces the contents and puts the caret at the end. `value()` returns the original string.

## Edit and navigate

Left and Right move by grapheme cluster. Home and End move to the current line's endpoints. Backspace and Delete remove the previous and next grapheme respectively. The 128 UTF-16 unit limit excludes line breaks because both CR and LF are forbidden. Invalid assignments throw `IllegalArgumentException`. Invalid insertions preserve the value and show a warning. A discarded paste produces a separate warning.

Use `new TextField("Name")` for the default LINE mode. Enter passes to the enclosing handler or window default. A click places the caret. Long values scroll horizontally to keep the insertion point visible.

## Validation on submission

```java
var rules = new InputForm().field("entry", field, InputForm.required(6),
        InputForm.template("AA-###"));
field.value("AB-123");
boolean valid = rules.validate(root);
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
