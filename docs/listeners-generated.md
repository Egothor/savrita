# Generated and concrete controls

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime) · [Component matrix](listeners-matrix.md)

## Concrete implementations and generated controls

The [field](listeners-fields.md) and [form](listeners-fields.md#standalone-form-and-validated-drafts) signatures also apply to these public overrides. The same registration and close rules apply to the concrete class. The editor accessors are `Controls.Field.textChanges()`, `Controls.Choice.textChanges()` and `Form.textChanges()` returning `TextChanges`, and `Controls.Field.secretChanges()` returning `SecretChanges`. Only the editable choice exposes ordinary text. The masked field rejects ordinary text observation.

- `Observation.Subscription Controls.Check.observeBoolean(Consumer<Observation.BooleanChange> listener)` inherited by CheckBox and Toggle
- `Observation.Subscription Controls.Choice.observeSelection(Consumer<Observation.ChoiceChange> listener)` inherited by ChoiceField and Select
- `Observation.Subscription Controls.NumberField.observeInt(Consumer<Observation.IntChange> listener)` for the spinner and slider
- `Observation.Subscription TriStateCheck.observeState(Consumer<Observation.TriStateChange> listener)`
- `Observation.Subscription Form.observeForm(Consumer<Observation.FormChange> listener)`
- `Observation.Subscription InputForm.observeForm(Consumer<Observation.FormChange> listener)`
- `Observation.Subscription Draft.observeForm(Consumer<Observation.FormChange> listener)`

A generated draft retains the control instances. The following example accepts a draft with an ordinary text field, an editable choice and a slider. It reads only safe metadata. It observes one operation and releases the handles even on failure. Replace the three IDs with the component names of the corresponding record.

```java
import org.egothor.savrita.ui.*;

final class ObserveDraft {
    static void watch(Draft<?> draft, Runnable operation) {
        TextChanges editor = draft.control("name", TextChanges.class);
        Controls.Choice choice = draft.control("team", Controls.Choice.class);
        Controls.NumberField slider = draft.control("level", Controls.NumberField.class);
        try (var form = draft.observeForm(e -> System.out.println(e.kind()));
             var text = editor.observeText(e -> System.out.println(e.cause()));
             var changes = choice.observeSelection(e -> System.out.println(e.kind()));
             var gesture = slider.observeGestures(e -> System.out.println(e.kind()))) {
            operation.run();
        }
    }
}
```
