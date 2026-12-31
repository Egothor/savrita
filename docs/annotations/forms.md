---
search:
  boost: 3
---

# Generate a record form

A record annotated with `@Form` defines a draft window. The processor generates an `open` method that constructs the controls, initializes them from the current record and connects Save to validation and confirmation. The application supplies the callback that accepts the new record.

See <a href="../../javadoc/core/org/egothor/savrita/annotation/Form.html">Form</a>, <a href="../../javadoc/core/org/egothor/savrita/annotation/Input.html">Input</a> and <a href="../../javadoc/core/org/egothor/savrita/ui/Draft.html">Draft</a> for the declaration and resulting runtime handle. The generated editor is modeless. The confirmation is modal. The [direct draft](../forms.md#typed-draft) uses the same runtime validation and cancellation path.

## Configuration

| Declaration or factory | Required values and defaults |
| --- | --- |
| `@Form` | Accessible non-generic record with 1–128 components. Required nonblank title up to 128 UTF-16 units. Width defaults to 54 cells (12–256), height to 18 rows (5–256). |
| `@Input` on String | Label defaults to the component name. Required and trim default to false. Max defaults to 128 UTF-16 units (1–128). Empty template disables pattern checking. A supplied pattern uses 1–112 printable ASCII characters. |
| `@Memo`, `@Check`, `@Range` | Memo defaults to three rows (1–128). Boolean defaults to a checkbox. An int requires inclusive min and max with min ≤ max. Spinner is the default and accepts a positive step, initially one. A slider requires the default step. |
| `@Choice` | Default COMBO, maximum one, empty source and inputs. A set of enum values requires LIST and a maximum within the available options (1–256). Supply string options by source or component ID. |
| `@Page`, `@Group`, `@ReadOnly`, `@EnabledBy`, `@VisibleBy`, `@Validate` | Optional structure and checks. Unnamed components use the general page. Conditions name a component or predicate. A record validator returns field errors before confirmation. |
| `BudgetForm.open(root, current, apply)` | Required live owner, current record and commit consumer. Overloads add a choices map and then UiOptions. The short form uses an empty map and UiOptions.DEFAULT. |

Declarations are fixed at compilation. The processor rejects invalid types, limits and dependencies. A new draft initializes from the current record. The owner edits the draft at runtime. Failed validation keeps it open and only confirmation calls the consumer. See [control defaults and legal combinations](reference.md#generated-record-forms) and [draft behavior](../forms.md#typed-draft).

## Edit a report limit

Save this example as `src/main/java/demo/ReportDemo.java` in the [configured application](processor.md). The nested record is named `Budget`, so the generated class is `demo.BudgetForm`.

```java
package demo;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.savrita.annotation.EnabledBy;
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Input;
import org.egothor.savrita.annotation.Range;
import org.egothor.savrita.annotation.Validate;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Draft;
import org.egothor.savrita.ui.FieldError;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

public final class ReportDemo {
    @Form(title = "Report limit", width = 42, height = 12)
    record Budget(
            @Input(label = "Name", required = true, max = 32, trim = true) String name,
            boolean limited,
            @EnabledBy("limited") @Range(min = 0, max = 100) int rows) {

        @Validate
        List<FieldError> check() {
            return limited && rows == 0
                    ? List.of(new FieldError("rows", "Choose at least one row"))
                    : List.of();
        }
    }

    public static void main(String[] args) {
        Root root = new Root(Node.leaf("base", Controls.input("Base")),
                "base", 20, 4, new Theme(""));
        AtomicReference<Budget> saved = new AtomicReference<>();
        try (Automation session = new Automation(new Screen.Profile(80, 24, true), root)) {
            Draft<Budget> invalid = BudgetForm.open(root, new Budget("Daily", true, 0), saved::set);
            session.tick();
            invalid.save();
            if (saved.get() != null || !"rows".equals(root.focused())) {
                throw new AssertionError("Expected a validation error on rows");
            }
            invalid.cancel();

            Draft<Budget> valid = BudgetForm.open(root, new Budget(" Daily ", true, 25), saved::set);
            session.tick();
            valid.save();
            if (saved.get() != null) {
                throw new AssertionError("Unexpected commit before confirmation");
            }
            session.tick();
            session.send(new Screen.Input(Screen.Key.ENTER));
            if (!new Budget("Daily", true, 25).equals(saved.get())) {
                throw new AssertionError("Expected the confirmed, normalized record");
            }
            System.out.println(saved.get());
        }
    }
}
```

Run `gradle run -Pdemo=demo.ReportDemo`. The output is `Budget[name=Daily, limited=true, rows=25]`. The example deliberately starts with an invalid cross-field combination. Zero is within the numeric bounds, but the record requires at least one row when the limit is enabled.

## Follow the save path

![The generated Report limit editor displays a validation error when the row limit is zero](../assets/screens/budget-validation.webp)

```mermaid
flowchart TD
    Edit["Edit draft controls"] --> Save["Request Save"]
    Save --> Refresh["Refresh dependent choices and eligibility"]
    Refresh --> Choice{"Missing eligible choice?"}
    Choice -->|Yes| Focus
    Choice -->|No| Local{"Eligible fields valid?"}
    Local -->|No| Focus["Display error and focus field"]
    Focus --> Edit
    Local -->|Yes| Candidate["Read a new record in component order"]
    Candidate --> Check{"Eligible record error?"}
    Check -->|Yes| Focus
    Check -->|No| Confirm{"Confirm changes?"}
    Confirm -->|Cancel| Edit
    Confirm -->|Accept| Commit["Apply candidate and close draft"]
```

Save first checks eligible choices and local text rules. It constructs a candidate only after those checks pass. The optional record validator runs on that candidate. The first error for an eligible field stops submission and moves focus to the field. Errors on hidden or disabled fields do not block the save. Use component names as `FieldError` IDs.

The draft asks for confirmation before invoking the consumer. Cancel in the confirmation returns to editing. Calling `draft.cancel()` on the active draft closes it without publishing. Dismiss the confirmation first. While it is open, the higher modal blocks closure of the draft and `draft.cancel()` throws `IllegalStateException`. A save request on a closed or inactive draft also raises `IllegalStateException`.

A record's canonical constructor must accept the interim candidate if the annotated validator is to report field errors. A constructor that throws first prevents the validator from running. Keep the application callback short and arrange longer work through the session's resource controller.

## Add dependent fields

A direct dependency names another primitive `boolean` component. For a condition involving more than one component, name a static predicate and declare its inputs in parameter order. For example, `@VisibleBy(value = "showUnit", inputs = {"limited", "rows"})` requires an accessible static `boolean showUnit(boolean limited, int rows)` on the record.

The processor checks exact parameter types, rejects duplicate or unknown input names and detects dependency cycles. A field may refer to a later component. The predicate must be deterministic and should only read its arguments. The draft uses current control values when evaluating dependencies.

Use `@ReadOnly` for a component whose original value must survive the edit. It cannot also carry `@EnabledBy`. A disabled or hidden field can still contribute a value to the candidate. The draft restores the last valid text when an invalid edit becomes ineligible.

## Supply choices and translations

An enum defaults to a combo box. The generated editor uses the enum constant names and declaration order. A set of enum values requires `@Choice(kind = ChoiceKind.LIST, maximum = …)`. A string choice can take a list supplied by the caller or a record method returning `List<String>`.

For a string component named `team` annotated with `@Choice` and no source, the caller supplies `Map.of("team", List.of("Operations", "Support"))` as the fourth argument to `open`. The map key is the component name. For a dependent choice, declare `source` and `inputs` together. The method is called at opening and when its input values change. If a fixed selection disappears, the user must choose an available option before saving.

A fifth argument, `UiOptions`, overrides captions and shortcuts. For example, `new UiOptions(Map.of("report.title", "Daily report"), Map.of("save", FunctionKey.F2))` translates a title marked `@Label("report.title")` and replaces the default F8 save shortcut. Use the original page and group names to identify fields even when their captions are translated.

For a larger example, see [ReportOptions](../examples.md#reportoptions). The [reference](reference.md) lists all supported component types and annotation defaults.

## Observe a generated draft

The returned draft exposes its existing controls by component ID. Use the same interfaces as in a custom editor.

```java
IntValue rows = draft.control("rows", IntValue.class);
rows.observeInt(change -> updateSummary(change.current()));
draft.observeForm(event -> showStatus(event.kind(), event.errors()));
```

`dirty()` compares controls with their initial values. A preview alone leaves the draft clean. `VALIDATED` reports the draft diagnostic pass, including a missing eligible choice, `ACCEPTED` identifies a valid candidate and `SUBMITTED` means the confirmation opened. `APPLIED` follows a successful application callback. Explicit draft cancellation emits `CANCELLED`. Dismissing a confirmation returns to the draft. The processor retains its existing constructors, signatures and validation rules.

## States, listeners and transitions

The generated open method returns a Draft. Use control(id, capability) to observe the retained control. Input and Memo use TextChanges. Check and Toggle use BooleanValue. Range uses IntValue. Choice uses SelectionChanges and editable options also expose TextChanges. Generated validation and dependent bindings use the same transitions as direct edits. The draft reports dirty state and local submission. Read-only and hidden options do not create an alternate value owner.

**Registration** `FormChanges.observeForm`, `TextChanges.observeText`, `Controls.Field.observeAccess`, `Controls.Field.observeValidation`, `BooleanValue.observeBoolean`, `IntValue.observeInt`, `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`, `Controls.Choice.observeValidation`. See the exact signatures, event fields and Java examples in [Standalone form and validated drafts](../listeners-fields.md#standalone-form-and-validated-drafts), [Ordinary text, confidential edits and validation](../listeners-fields.md#ordinary-text-confidential-edits-and-validation), [Boolean and three-state controls](../listeners-fields.md#boolean-and-three-state-controls), [Integer values and slider capture](../listeners-fields.md#integer-values-and-slider-capture), [Choice highlights, membership and viewports](../listeners-fields.md#choice-highlights-membership-and-viewports), [Local access and effective availability](../listeners-fields.md#local-access-and-effective-availability). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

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

```mermaid
stateDiagram-v2
    Clean --> Dirty : first tracked difference / DIRTY
    Dirty --> Clean : restore all original values / DIRTY
```
