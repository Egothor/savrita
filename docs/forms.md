# Forms and dialogs

Choose the smallest interface that preserves the user's state. A single input and action can use `Form`. A custom editor uses a `Root`, reusable controls and an `InputForm` for validation. For a record with dependent fields, [generate a record form](annotations/forms.md) or [add one to Counter](counter-form.md).

## Start with one field

This complete Java 25 example runs with the same classpath as the [handover project](handover.md). Save it as `src/main/java/demo/Greeting.java` and set `mainClass = 'demo.Greeting'` in the Gradle `application` block.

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

Reserve a second row under each input for feedback. For a password, use a password field and a generic message. Use [confidential operations](widgets/password.md) for mutable storage and explicit copying. Ordinary String access throws on a password. Close standalone validation forms to erase their baselines.

## Confirm a change

The [handover example](handover.md#build-the-view) uses a modal confirmation. This variant illustrates the separation between validation and commitment. Here `save` is an application-provided consumer.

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

## Observe fields on the UI thread

See [listeners and capabilities](listeners.md) for shared interfaces and the event catalogue.

Register at the capability you use. This example updates the address only when the committed delivery option changes. The preview changes the explanatory text independently.

```java
var method = Controls.combo("Delivery", java.util.List.of("Inbox", "Courier"), false);
var address = Controls.input("Address");
address.enabled(false);
method.observeSelection(event -> {
    if (event.kind() == Observation.ChoiceKind.SELECTION) {
        address.enabled("Courier".equals(event.current()));
    }
});
```

| Capability | Subscription | Payload |
| --- | --- | --- |
| `BooleanValue`, `IntValue`, `TriStateChanges` | `observeBoolean`, `observeInt`, `observeState` | Previous and current primitive or explicit three-state value |
| `TextChanges` | `textChanges().observeText` | Up to 128 UTF-16 units per value, grapheme caret and viewport offsets |
| `SecretChanges` | `secretChanges().observeSecret` | Source, attachment and cause |
| Field | `observeAccess`, `observeValidation` | Local availability and read-only state, or safe validation code |
| `SelectionChanges` | `observeSelection` | Highlight, option changes, bounded caption deltas and popup milestones |
| Slider | `observeGestures` | Capture start, finish or cancellation |
| Date picker | `observeDate` | Previous and current highlight, selection and marks |
| `FormChanges` | `observeForm` | Local milestones, dirty state and invalid field IDs |

Each subscription returns a handle. Call `close()` on the owner thread to remove it. Registration has no initial replay. Repeating the same registration shares membership. A transition captures listeners in registration order. A removal during delivery affects subsequent snapshots. The root retires control registrations on detachment. A callback failure leaves the committed state and remaining delivery intact.

Notifications carry a cause such as keyboard, pointer, application assignment, binding, layout or lifecycle. A nested change queues behind the current snapshot. The root bounds observer-induced mutation to depth 16, 128 admissions and a pending threshold of 1,024 notices. Listener fan-out is independent of the admission budget. Rejected reentrant operations fail before mutation. The existing `Node.onInput` route still handles input.

Use `InputForm.dirty()` to compare registered fields with the original values and `markClean()` after loading a new baseline. A draft tracks its initial controls, including choices and numeric values. Local validation reports field IDs and focuses the first eligible error. A successful submission opens confirmation. Only the application's persistence operation can establish that a record was saved.

Modern fields share a label column across the window, including hidden fields. `labelWidth(cells)` sets an explicit width and zero restores automatic sizing. Reserve two rows for single-line feedback and four or more for a memo with tracks. Narrow allocations can put the label above the value. Placeholders are presentation only. The modern workbench's [reference form](examples.md#reference-form) demonstrates this layout.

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

## States, listeners and transitions

Form owns a single ordinary editor. Focus moves between FIELD and BUTTON. Text, caret and rejection belong to that editor. InputForm coordinates validation and dirty state for registered fields. Draft owns the candidate, confirmation and apply path. A field error identifies an eligible field, never its secret. The callback owns persistence.

**Registration** `Form.observeFocus`, `FormChanges.observeForm`, `TextChanges.observeText`, `Form.observeValidation`. See the exact signatures, event fields and Java examples in [Standalone form and validated drafts](listeners-fields.md#standalone-form-and-validated-drafts), [Ordinary text, confidential edits and validation](listeners-fields.md#ordinary-text-confidential-edits-and-validation). [Delivery and removal](listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Field --> Button : Enter or traversal / FocusChange
    Button --> Field : traversal / FocusChange
    Button --> Button : Enter calls action / SUBMITTED
    Button --> Button : action throws / SUBMITTED then FAILED
```

```mermaid
stateDiagram-v2
    Clean --> Dirty : first tracked difference / DIRTY
    Dirty --> Clean : restore all original values / DIRTY
    Dirty --> Clean : InputForm markClean / DIRTY
```

```mermaid
stateDiagram-v2
    Draft --> Invalid : missing eligible choice skips rules / VALIDATED then REJECTED
    Draft --> Invalid : save fails local or record checks / VALIDATED then REJECTED
    Invalid --> Invalid : edit field / control event, no automatic revalidation
    Invalid --> Invalid : save fails again / VALIDATED then REJECTED
    Invalid --> Confirming : corrected save succeeds / VALIDATED then ACCEPTED then SUBMITTED
    Draft --> Confirming : valid save / VALIDATED then ACCEPTED then SUBMITTED
    Draft --> Draft : read or validator throws / FAILED
    Confirming --> Draft : cancel or dismiss / DialogOutcome only
    Confirming --> Applied : confirm and apply returns / DialogOutcome then APPLIED
    Confirming --> Draft : apply throws / DialogOutcome then FAILED
    Draft --> Closed : cancel draft / CANCELLED then close
    Invalid --> Closed : cancel draft / CANCELLED then close
```
