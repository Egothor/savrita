# Multiline text field

Edit a short note across several lines. The gallery shows a five-row allocation with scrolling.

![Multiline text field in the widget gallery](../assets/screens/parts/memo.webp)

## Create the control

Use the following code on the session owner thread.

```java
import org.egothor.savrita.ui.*;

TextField field = new TextField("Notes", TextField.Kind.MULTILINE);
field.value("First line\nSecond line\nThird line\nFourth line\nLast line");
Node leaf = Node.leaf("entry", field).size(6, 6, 0);
String text = field.value();
```

The equivalent factory is `Controls.multiline("Notes")`, returning a `Controls.Field`. Use a nonblank caption up to 128 UTF-16 units. The field starts empty, enabled and editable. `value(text)` replaces the contents and puts the caret at the end. `value()` returns the original string.

## Edit and navigate

Left and Right move by grapheme cluster. Home and End move to the current line's endpoints. Backspace and Delete remove the previous and next grapheme respectively. The 128 UTF-16 unit limit includes line feeds. CR is forbidden. Invalid assignments throw `IllegalArgumentException`. Invalid insertions preserve the value and show a warning. A discarded paste produces a separate warning.

Enter inserts LF. Up and Down move between lines. Page Up and Page Down scroll by the visible row count when at least two text rows are available. The wheel scrolls vertically. Click the text to place the caret or use the scroll tracks to move the viewport.

The editor reserves a bottom row and a right column for tracks when space permits. With at least three usable rows and two text columns, the memo presentation shows tracks and draggable thumbs. Use `.memo`, `.track` and `.thumb` to style them. A diagnostic consumes another row. Assigning a value resets the viewport offsets.

## Validate notes

```java
var rules = new InputForm().field("entry", field, InputForm.required(128));
boolean valid = rules.validate(root);
```

Use the attached leaf ID. The rule rejects blank text and measures the stripped value. On failure the first invalid eligible field receives focus. Disabled fields are skipped. The field itself limits the original text to 128 UTF-16 units, including line feeds.

## Control availability and diagnostics

Use `readOnly(true)` to retain focus and navigation while blocking edits. Use `enabled(false)` to remove the field from traversal. Both permit programmatic assignments. Pass false to `readOnly` and true to `enabled` to restore interaction. The prompt marks read-only mode with `=` and disabled mode with `-`.

Set `validation("Required")` with a nonblank message of at most 128 UTF-16 units. Clear it with `validation(null)`. A user edit that changes the text clears the diagnostic. Reserve a final row for the `:error` state. Use the leaf class to style the field and the diagnostic state for the warning. In a one-row allocation the warning takes the place of the editor.

[Compare settings and rendered states](states.md).
