# Password field

For a bounded test, see [scoped input](../automation.md#send-scoped-input) and the [Counter scenario](../automation.md#reproduce-a-counter-failure).

[Session clipboard](../document-clipboard.md) commands are unavailable on confidential input.

Use a confidential field for a single-line token. The gallery uses synthetic data. Each rendered mark represents a grapheme, so the display can reveal length.

=== "Modern Dark"

    ![Password field in the widget gallery, Modern Dark](../assets/screens/parts/password.webp)

=== "Modern Light"

    ![Password field in the widget gallery, Modern Light](../assets/screens/parts/password-light.webp)

=== "Retro"

    ![Password field in the widget gallery, Retro](../assets/screens/parts/password-retro.webp)

Use `field.secretChanges().observeSecret(listener)`. The record carries only the source capability, attachment and origin. Generic text observation is rejected. Validation exposes safe codes and a generic message. Custom confidential rules return a boolean. Use explicit value access only for the intended application operation. See [form observations](../forms.md#observe-fields-on-the-ui-thread).

## Create the control

Create this control on the owner thread. Attach its leaf once and close the owning session when done.

```java
import org.egothor.savrita.ui.*;

TextField field = new TextField("Token", TextField.Kind.PASSWORD);
field.maxLength(16);
char[] sample = {'a', 'b', 'c'};
Observation.Subscription edits = field.secretChanges().observeSecret(change -> System.out.println(change.cause()));
try {
    field.setSecret(sample);
} finally {
    java.util.Arrays.fill(sample, '\0');
}
Node leaf = Node.leaf("entry", field).size(2, 2, 0);
char[] units = field.copySecret();
try {
    // Use units in the authorized operation.
} finally {
    java.util.Arrays.fill(units, '\0');
    field.clearSecret();
}
```

The equivalent factory is `Controls.password("Token")`, returning a `Controls.Field`. Use a nonblank caption up to 128 UTF-16 units. The field starts empty, enabled and editable. The field owns a bounded mutable buffer. `setSecret(char[])` copies the input and moves the caret to the end. `copySecret()` returns a fresh array. The caller owns both arrays and must fill them with zero after use. `clearSecret()` erases the live value. Replacing and deleting input erase displaced units. Closing the owner erases the editor.

**Compatibility change.** Both `value()` and `value(String)` throw `IllegalStateException` on a password. Their descriptors remain available for ordinary editors. The confidential methods reject ordinary fields. There is no password option that enables String access.

## Configuration

| Setting | Initial value and contract |
| --- | --- |
| `TextField(label, kind)` or `Controls.password(label)` | Required nonblank label, 1–128 UTF-16 units. Mode fixed at construction. Single line, masked. |
| `setSecret(char[]), copySecret(), clearSecret()` | Empty at creation. Mutable copies only. Null input fails. Clear both the field and the caller’s arrays. |
| `maxLength(int)` | 128 UTF-16 units. Use 1–128 before binding. An invalid limit or one below the current length raises IllegalArgumentException. |
| `placeholder(String)` | Empty by default. Supply a nonblank public hint up to 128 units. Only visible when empty and unfocused in modern presentation. |
| `labelWidth(int)` | Zero selects automatic alignment. Use 1–4096 cells for an override. Modern presentation caps the aligned width at half the allocation. Invalid widths raise IllegalArgumentException. |
| `enabled(boolean)`, `readOnly(boolean)` | Initially true and false. Set independently. The field’s local focusability follows enabled. |
| `validation(String)` | Initially null. A non-null message requests the generic invalid indicator. Pass null to clear. |

The modern roles are `.fieldLabel`, `.fieldValue`, `.fieldPlaceholder` and `.fieldError`. Keep the hint public. Use the direct field for secrets. A generated String component retains ordinary text.

## Edit and navigate

The caret inverts the grapheme at the insertion point. At the end it inverts a blank cell. Moving it does not insert a character. Each masked grapheme occupies one cell. The [editor margins](input.md) show overflow and support caret navigation without exposing the original characters.

Left and Right move by grapheme cluster. Home and End move to the current line's endpoints. Backspace and Delete remove the previous and next grapheme respectively. Both CR and LF are forbidden. Invalid assignments throw `IllegalArgumentException`. Invalid insertions preserve the value and show a warning. A discarded paste produces a separate warning.

The [editor capacity](input.md#set-the-editor-capacity) defaults to 128 UTF-16 units. Use `maxLength(16)` before establishing a baseline. Each supplementary character occupies two units. A rejected paste or keystroke leaves the entire secret intact and sends only the rejection notification. An oversized `setSecret` or a limit below the occupied length throws `IllegalArgumentException` before changing the buffer. The caller still clears the input array.

Each displayed grapheme becomes a mask glyph. ASCII uses an asterisk. `masked()` returns true. The display can still reveal length. The field substitutes **Invalid input** in the default locale for any supplied validation message. Enter passes to the enclosing handler or window default.

The JLine adapter delivers keystrokes and bracketed paste through `Screen.Confidential`. Its empty TEXT envelope carries no plaintext. The session takes the mutable payload once and clears it after dispatch. A screen without that capability fails before reading a focused password. Use `root.inputSecret(char[])` or `automation.sendSecret(char[])` for synthetic input. Ordinary TEXT is rejected on a masked field. Keep secrets out of the clipboard, logs, diagnostics and exception messages.

The framework clears buffers it owns. The terminal, operating system, JLine, JVM and application can have other copies. Clearing a field cannot erase those copies. A caller that has already converted a secret to a String cannot undo that conversion.

## Validate a secret

```java
try (InputForm rules = new InputForm().secretField("entry", field, value -> value.length >= 8)) {
    boolean valid = rules.validate(root);
    // Submit only if valid.
}
```

Register the attached leaf ID and validate before submitting. The custom rule borrows a temporary copy that the form clears on return or failure. Built-in required, template and optional rules also work with the existing field registration. A custom String rule is rejected. Baselines compare exact units and survive edits until markClean or disposal. A draft restores its last valid value when a dependent field becomes ineligible. A fresh char[] candidate belongs to the draft until successful application. Rejection, cancellation, failure and teardown erase it. The application owns the transferred array and must clear it. A failure focuses the first eligible invalid field. The diagnostic remains generic for masked input. Disabled fields are skipped.

## Control availability and diagnostics

Use `readOnly(true)` to retain focus and navigation while blocking edits. Use `enabled(false)` to remove the field from traversal. Both permit programmatic assignments. Pass false to `readOnly` and true to `enabled` to restore interaction. The prompt marks read-only mode with `=` and disabled mode with `-`.

Set `validation("Required")` with a public message. The masked field substitutes the localized generic diagnostic for any non-null message. Clear it with `validation(null)`. A user edit that changes the text clears the diagnostic. Reserve a final row for the `:error` state. Use the leaf class to style the field and the diagnostic state for the warning. In a one-row allocation the warning takes the place of the editor.

[Compare settings and rendered states](states.md).

To place this view inside a generated region, use [`@Part` and the region companion](table.md#generated-region).

**Java API** · <a href="../../javadoc/core/org/egothor/savrita/ui/TextField.html">TextField</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/Controls.Field.html">Controls.Field</a> · <a href="../../javadoc/core/org/egothor/savrita/ui/InputForm.html">InputForm</a> · [Theme and glyph choices](../themes.md) · [Owner and layout setup](index.md#build-a-view-tree)

## States, listeners and transitions

The masked editor exposes only a redacted change. Caret movement and viewport shifts never disclose position or length. Rejection carries a safe code. The field reports local enablement and read-only state separately from validation. The placeholder is passive.

The first assignment reports `SecretChange(source, target, cause)`. The observer prints only the cause. The ordinary text channel throws IllegalStateException. No change event exposes the secret, caret or length. Text delivery precedes any resulting `Validation(target, invalid, rejected, cause)`. A refused edit reports rejection without changing the value. `Access(target, enabled, readOnly, cause)` reports local flags only. Close `edits` early with `edits.close()` or let detachment retire it.

**Registration** `SecretChanges.observeSecret`, `Controls.Field.observeValidation`, `Controls.Field.observeAccess`. See the exact signatures, event fields and Java examples in [Ordinary text, confidential edits and validation](../listeners-fields.md#ordinary-text-confidential-edits-and-validation), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

[Root focus, effective availability and exposure](../listeners-layout.md#root-focus-exposure-and-windows) are independent of widget values.

```mermaid
stateDiagram-v2
    Empty --> Filled : inputSecret or setSecret with units / SecretChange
    Filled --> Filled : edit or replace with different units / SecretChange
    Filled --> Empty : clearSecret or remove final grapheme / SecretChange
    Filled --> Filled : move caret or set equal units / no secret event
    Empty --> Empty : clearSecret again / no event
    Filled --> Disposed : owner closes / erase without event
    Empty --> Disposed : owner closes / erase without event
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
