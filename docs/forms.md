# Forms and dialogs

Choose the smallest interface that preserves the user's state. A single input and action can use `Form`. A custom editor uses a `Root`, reusable controls and an `InputForm` for validation. A record with dependent fields can use [generated drafts](annotations/forms.md).

## Start with one field

This complete Java 25 example runs with the same classpath as the [first application](getting-started.md). Save it as `src/main/java/demo/Greeting.java` and set `mainClass = 'demo.Greeting'` in the Gradle `application` block.

```java
package demo;

import java.io.IOException;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Form;
import org.egothor.savrita.ui.Session;

public final class Greeting {
    public static void main(String[] args) throws IOException {
        Form form = new Form("Name", "Greet", name -> "Hello, " + name);
        Session.run(new JLineBackend(true).open(), form);
    }
}
```

Build and launch the distribution from the application directory in an interactive terminal.

```sh
gradle installDist
./build/install/handover/bin/handover
```

Type `Alex` and press **Enter** to move focus to Greet. Press **Enter** again to show **Hello, Alex**. You can also use **Tab** to move focus before submitting. Press **Ctrl+Q** to exit.

The field label accepts 1–6 printable ASCII characters and the button label 1–16. The action runs on the UI thread with the original input and returns a non-null status of at most 4,096 UTF-16 units. Input is limited to 128 units. Below 20 × 4 usable cells, the form displays resize guidance. For an operation that can block, use a `Root` with a timed screen and a [worker source](data/sources.md) in the three-argument session overload.

## Validate a custom form

A rule returns a diagnostic or null. Add fields in the order in which the user should correct them. The validation pass refreshes the diagnostics and focuses the first invalid eligible field. Disabled fields are skipped.

```java
Controls.Field name = Controls.input("Name");
Controls.Field code = Controls.input("Code");
InputForm rules = new InputForm()
        .field("name", name, InputForm.required(32))
        .field("code", code, InputForm.optional(InputForm.template("AA-####")));
```

The corresponding leaves must use `name` and `code`. Required validation checks the stripped length. It does not modify the field. The template checks the entered value exactly. `A` matches an ASCII letter, `#` a digit, and `?` either. Other printable characters match literally. For example, `AB-0123` passes. `AB-12` fails. The optional wrapper accepts an empty value.

Reserve a second row under each input for feedback. For a password, use a password field and a generic message. Masking protects the displayed value. Reading the field still returns the original text to your application.

## Confirm a change

The [handover example](getting-started.md#build-the-view) uses a modal confirmation. This variant illustrates the separation between validation and commitment. Here `save` is an application-provided consumer.

```java
if (rules.validate(root)) {
    String candidate = name.value().strip();
    root.confirm(new Rect(2, 2, 36, 6), "Apply changes?", () -> save.accept(candidate));
}
```

A confirmation captures the candidate at the moment the user asks to save. The default Confirm command dismisses the dialog before invoking the action. Cancel dismisses it without invoking the action. For remote writes, capture a stable target before opening the dialog and use [guarded mutations](data/mutations.md) to handle ambiguous outcomes.

```mermaid
flowchart TD
    Edit[Edit fields] --> Check{All eligible fields valid?}
    Check -->|No| Focus[Focus first invalid field]
    Focus --> Edit
    Check -->|Yes| Review[Show confirmation]
    Review -->|Cancel| Edit
    Review -->|Confirm| Close[Dismiss dialog]
    Close --> Apply[Apply captured candidate]
```

## Choose a window

See [windows and modal dialogs](widgets/window.md) for a runnable inspector, focus restoration, frame controls and sizing limits.

| Need | Entry point | Behavior |
| --- | --- | --- |
| A floating inspector | `root.open(content, "details", bounds, false)` | An independent focus scope that can be raised or closed. |
| A custom modal editor | `root.open(content, "name", bounds, true)` | Blocks interaction with the underlying window until dismissed. |
| A short notice | `root.message(bounds, "Saved", false)` | Displays a modal message. The last argument selects error presentation. |
| A diagnostic with details | `root.error(bounds, category, report)` | Offers a summary and expandable details from an `ErrorDisplay`. |
| A yes-or-no action | `root.confirm(bounds, prompt, action)` | Runs the action once after acceptance. |

Use absolute coordinates in cells. Every window requires a fresh tree with a valid fallback target. Keep the returned `Root.Window` when you need to call `raise()`, `place()`, `zoom()` or `close()`. Closing the root releases the remaining windows. Keep the underlying record unchanged until the user accepts.

![Text input, masked password and multiline editor in the gallery](assets/screens/dark-16.webp)

The gallery shows how a short input, a masked input and a multiline field differ in the same window. See [control settings](widgets/input.md) for selection, editing and validation options.
