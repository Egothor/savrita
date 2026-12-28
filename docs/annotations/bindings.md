# Bind a custom region to a record

Use `@BindForm` when you control the layout and the application decides when to validate, read or publish a candidate. The processor generates a package-local companion with three operations.

| Operation | Effect |
| --- | --- |
| `EditorBindings.load(editor, model)` | Checks the configured controls and copies model values into them. |
| `EditorBindings.validation(editor)` | Creates an `InputForm` for declared text rules, including temporary inputs. |
| `EditorBindings.read(editor)` | Constructs a record in model component order from the current controls. |

These operations are independent. In particular, `read` does not run validation or open a confirmation dialog.

## Bind a workspace name and a temporary token

Save as `src/main/java/demo/Editor.java` in the [configured application](processor.md). The editor uses a fixed layout, a field whose name differs from the model component and an optional masked input.

```java
package demo;

import org.egothor.savrita.annotation.BindField;
import org.egothor.savrita.annotation.BindForm;
import org.egothor.savrita.annotation.Part;
import org.egothor.savrita.annotation.Region;
import org.egothor.savrita.annotation.Secret;
import org.egothor.savrita.annotation.Validate;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Compose;
import org.egothor.savrita.ui.InputForm;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.TextField;

@Region(id = "workspace")
@BindForm(model = Editor.Saved.class)
public final class Editor {
    record Saved(String name) {}

    @Part(order = 0, id = "workspaceName")
    @BindField(value = "name", trim = true)
    @Validate(required = 32)
    public final TextField title = new TextField("Workspace");

    @Part(order = 1)
    @Secret
    @Validate(template = "AA-####", optional = true)
    public final TextField token = new TextField("Token", TextField.Kind.PASSWORD);

    public static void main(String[] args) {
        Editor editor = new Editor();
        EditorBindings.load(editor, new Saved("Original"));
        InputForm rules = EditorBindings.validation(editor);
        Root root = new Root(Compose.build(editor), "workspaceName", 20, 4, new Theme(""));
        try (Automation session = new Automation(new Screen.Profile(60, 12, true), root)) {
            editor.title.value("  Operations  ");
            editor.token.value("invalid");
            session.tick();
            if (rules.validate(root)) {
                throw new AssertionError("Expected the token rule to reject invalid input");
            }
            editor.token.value("");
            session.tick();
            if (!rules.validate(root)) {
                throw new AssertionError("Expected an empty optional token to pass");
            }
            Saved saved = EditorBindings.read(editor);
            if (!new Saved("Operations").equals(saved)) {
                throw new AssertionError("Expected the stripped workspace name");
            }
            System.out.println(saved);
        }
    }
}
```

Run `gradle run -Pdemo=demo.Editor`. The output is `Saved[name=Operations]`. The field name `title`, the leaf ID `workspaceName` and the record component `name` have separate roles. The generated validator addresses the leaf ID, while the binding addresses the record component.

## Select the binding type

Declare a public, top-level, non-generic region. Use an accessible, non-generic record model. Each record component needs exactly one binding to a public instance part in that region or a nested region. A nested region contributes its individual fields. A supplied `Node` cannot be bound as a model field.

| Record component | Control | Read and load behavior |
| --- | --- | --- |
| `String` | `Controls.Field` or compatible text field | Read and set the text. |
| `boolean` | `Controls.Check` | Read and set the checked state. |
| `int` | `Controls.NumberField` | Read and set the numeric value. |
| `String` | Non-list `Controls.Choice` | Read the text and load the supplied value. |
| `int` | Choice supporting a committed index | Read and select a zero-based index. |
| `Set<Integer>` | List choice | Read and set the selected indices. |

For a choice, the processor checks the declared control type and the generated loader checks the mode of the actual instance. Use a committed index only for a fixed choice that supports a single selection. Use sets for multi-select lists. Invalid modes or values can fail at load time.

## Separate validation from persistence

A text rule can require a nonblank value with a maximum stripped length, match a fixed-width template, or do both. The template accepts printable ASCII characters. `A` matches a letter, `#` matches a digit and `?` matches either. Other characters match literally. For example, `AB-1234` matches `AA-####`.

With `optional = true`, an empty value skips the template. Do not combine this option with a positive `required` limit. A required rule checks the stripped value. The `trim` binding option separately controls whether the text is stripped when constructing the record.

The `@Secret` marker requires a masked `TextField` part and excludes it from both record bindings and live value bindings. The generated loader checks the mask. The application remains responsible for the lifetime of the input and any data it copies. Avoid logging sensitive contents.

For a real window that validates before requesting confirmation, see [Settings](../examples.md#settings). For automatic draft creation and record-level validation, see [Generate a record editor](forms.md).
