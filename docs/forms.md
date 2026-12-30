# Forms and dialogs

For a bounded test, see [scoped input](automation.md#send-scoped-input) and the [Counter scenario](automation.md#reproduce-a-counter-failure).

Choose the smallest interface that preserves the user's state. A single input and action can use `Form`. A custom editor uses a `Root`, reusable controls and an `InputForm` for validation. For a record with dependent fields, [generate a record form](annotations/forms.md) or [add one to Counter](counter-form.md).

## Start with one field

This complete Java 25 example runs with the same classpath as the [handover project](handover.md). Save it as `src/main/java/demo/Greeting.java` and set `mainClass = 'demo.Greeting'` in the Gradle `application` block.

```java
package demo;

import java.io.IOException;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Form;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Session;

public final class Greeting {
    public static void main(String[] args) throws IOException {
        Form form = new Form("Name", "Greet", name -> "Hello, " + name);
        Form.Focus[] last = {Form.Focus.FIELD};
        try (Observation.Subscription focus = form.observeFocus(change -> last[0] = change.current())) {
            Session.run(new JLineBackend(true).open(), form);
        }
        System.out.println(last[0]);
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

![Compact greeting form with the field focused, RGB](assets/presentation/gb7-greeting.svg)

| Form API | Initial setting and changes |
| --- | --- |
| `Form(label, button, action)` | Required captions and synchronous callback. Initial focus FIELD. |
| `Form(label, button, action, messages)` | Explicit startup messages instead of the default bundle. |
| `observeFocus`, `observeForm`, `observeValidation`, `textChanges().observeText` | Owner subscriptions with no replay. Close the returned handle when the standalone session ends. |

The focus observer records BUTTON on the first Enter. The program prints the last focus after restoring the terminal. The field marker moves to the button. The compact form uses keyboard input only. Arrow traversal and Tab switch focus. There is no independent modal or disabled state. The form draws the focused row in reverse video and retains the marker in restricted profiles. FocusChange carries previous, current and cause. FormChange carries source, kind, dirty, errors and cause. This form submits with false dirty and an empty error list. Validation reports target, invalid, rejected and cause. The [text channel](listeners-fields.md#ordinary-text-confidential-edits-and-validation) reports ordinary text and caret changes. Repeated focus is silent. The owner queues nested notifications and isolates observer failures. A failing action reports FAILED and propagates the exception. See <a href="../javadoc/core/org/egothor/savrita/ui/Form.html#observeFocus(java.util.function.Consumer)">Form.observeFocus</a>.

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

### Typed draft

Use a [generated record form](annotations/forms.md) for a typed candidate. The [direct Counter](direct.md) supplies the same fields, rules, read, validate and apply callbacks itself.

![Report limit draft with a rejected zero, Modern Dark](assets/screens/budget-validation.webp)

| API | Required inputs and defaults |
| --- | --- |
| `Draft(root, title, width, height, parts, rules, read, validate, apply)` | Owner root, nonblank title up to 128 units, cell dimensions, ordered parts, local rules, candidate supplier, diagnostic function and commit callback |
| `Draft(..., options)` | Defaults to UiOptions.DEFAULT. Save uses F8 unless overridden. |
| `Draft(..., options, pageLabels, groupLabels, dynamic)` | Empty caption maps and choice list by default. Supply stable identifiers and dependency order. |
| `Draft.Part(node, page, group, enabled, visible)` | Fresh node. Empty page and group for an ungrouped field. Null predicates leave the corresponding condition unrestricted. |
| `window()`, `control(id, capability)`, `dirty()` | Inspect the live draft window, access a compatible control and check changes from the baseline. |
| `save()`, `cancel()` | Validate and request confirmation or discard the draft. |

Invalid dimensions or tree structure fail at construction. The draft is modeless. The confirmation blocks underlying input. Tab traverses eligible fields. Use F8 or the Save button, then Enter to confirm. Cancel the confirmation to return to the draft. Ctrl+G closes the draft. A resized window can constrain the visible fields. Use the [window](widgets/window.md) and [field](widgets/input.md) settings for geometry and colors. Validation uses a textual diagnostic as well as error styling.

```java
import java.util.List;
import org.egothor.savrita.ui.*;

Controls.Field name = Controls.input("Name");
InputForm rules = new InputForm().field("name", name, InputForm.required(16));
Draft.Part part = new Draft.Part(Node.leaf("name", name).size(2, 2, 0), "", "", null, null);
String[] saved = {""};
Draft<String> draft = new Draft<>(root, "Name", 42, 10, List.of(part), rules,
        () -> name.value().strip(), candidate -> List.of(), accepted -> saved[0] = accepted);
Observation.FormKind[] last = {null};
draft.window().own(draft.observeForm(event -> last[0] = event.kind()));
```

With a live root, an empty submission reports rejection and keeps the editor open. A confirmed name updates the saved value once. FormChange reports source, kind, dirty, diagnostic IDs and cause. The window retires the subscription. There is no replay. Nested events queue and observer failure leaves other subscriptions active. See <a href="../javadoc/core/org/egothor/savrita/ui/Draft.html#observeForm(java.util.function.Consumer)">Draft.observeForm</a> and [transitions](#states-listeners-and-transitions).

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
