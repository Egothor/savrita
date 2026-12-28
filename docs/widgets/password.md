# Password field

Mask a single-line token on screen. The gallery uses a demonstration value.

![Password field in the widget gallery](../assets/screens/parts/password.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

TextField field = new TextField("Token", TextField.Kind.PASSWORD);
field.value("demo");
Node leaf = Node.leaf("entry", field).size(2, 2, 0);
String text = field.value();
```

The equivalent factory is `Controls.password("Token")`, returning a `Controls.Field`. Use a nonblank caption up to 128 UTF-16 units. The field starts empty, enabled and editable. `value(text)` replaces the contents and puts the caret at the end. `value()` returns the original string.

## Edit and navigate

Left and Right move by grapheme cluster. Home and End move to the current line's endpoints. Backspace and Delete remove the previous and next grapheme respectively. The 128 UTF-16 unit limit excludes line breaks because both CR and LF are forbidden. Invalid assignments throw `IllegalArgumentException`. Invalid insertions preserve the value and show a warning. A discarded paste produces a separate warning.

Each displayed grapheme becomes an asterisk. `masked()` returns true. The display can still reveal length. The field substitutes **Invalid input** for any supplied validation message. Enter passes to the enclosing handler or window default.

Read `value()` only where the application needs the original string. Avoid logging the value or copying it into diagnostics. Clear the field with `field.value("")` after use. This removes its current value from the editor.

## Validate a secret

```java
var rules = new InputForm().field("entry", field, InputForm.required(24));
boolean valid = rules.validate(root);
```

Register the attached leaf ID and validate before submitting. The rule checks the stripped length and rejects blank text. A failure focuses the first eligible invalid field. The diagnostic remains generic for masked input. Disabled fields are skipped.

## Control availability and diagnostics

Use `readOnly(true)` to retain focus and navigation while blocking edits. Use `enabled(false)` to remove the field from traversal. Both permit programmatic assignments. Pass false to `readOnly` and true to `enabled` to restore interaction. The prompt marks read-only mode with `=` and disabled mode with `-`.

Set `validation("Required")` with a nonblank message of at most 128 UTF-16 units. Clear it with `validation(null)`. A user edit that changes the text clears the diagnostic. Reserve a final row for the `:error` state. Use the leaf class to style the field and the diagnostic state for the warning. In a one-row allocation the warning takes the place of the editor.

[Compare settings and rendered states](states.md).
