# Fields, choices and forms

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime) · [Component matrix](listeners-matrix.md)

## Ordinary text, confidential edits and validation

Get textChanges() from an ordinary Field, editable Choice or standalone Form. The shared editor compares text, grapheme caret, top row and left cell. Text changes precede validation in an edit. A rejected edit reports a safe REJECTED code without returning its input. Clearing a warning reports CLEAR. An application error reports INVALID. Password fields expose only secretChanges() for value observation. Use setSecret, copySecret and clearSecret for explicit access. The ordinary String accessors reject confidential fields. SecretChange carries no text, length, caret or rejected input. The wrong capability throws IllegalStateException. Ordinary values are bounded to 128 UTF-16 units. Do not log them. Plain validation messages and confidential diagnostics stay out of these events.

- `Observation.Subscription TextChanges.observeText(Consumer<Observation.TextChange> listener)`
- `Observation.Subscription SecretChanges.observeSecret(Consumer<Observation.SecretChange> listener)`
- `Observation.Subscription Controls.Field.observeValidation(Consumer<Observation.Validation> listener)`
- `Observation.Subscription Controls.Choice.observeValidation(Consumer<Observation.Validation> listener)`
- `Observation.Subscription Form.observeValidation(Consumer<Observation.Validation> listener)`

Payload components in declaration order

- `Observation.TextChange(TextChanges source, Target target, String previous, String current, int priorCaret, int caret, int priorTop, int top, int priorLeft, int left, Cause cause)`
- `Observation.SecretChange(SecretChanges source, Target target, Cause cause)`
- `Observation.Validation(Target target, boolean invalid, boolean rejected, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveText {
    static void observeTextField(Controls.Field source, Consumer<Observation.TextChange> listener, Runnable operation) {
        try (var subscription = source.textChanges().observeText(listener)) {
            operation.run();
        }
    }

    static void observeSecretField(Controls.Field source, Consumer<Observation.SecretChange> listener, Runnable operation) {
        try (var subscription = source.secretChanges().observeSecret(listener)) {
            operation.run();
        }
    }

    static void observeValidationField(Controls.Field source, Consumer<Observation.Validation> listener, Runnable operation) {
        try (var subscription = source.observeValidation(listener)) {
            operation.run();
        }
    }

    static void observeValidationChoice(Controls.Choice source, Consumer<Observation.Validation> listener, Runnable operation) {
        try (var subscription = source.observeValidation(listener)) {
            operation.run();
        }
    }

    static void observeValidationForm(Form source, Consumer<Observation.Validation> listener, Runnable operation) {
        try (var subscription = source.observeValidation(listener)) {
            operation.run();
        }
    }
}
```

## Local access and effective availability

Local enabled changes report the resulting state synchronously through owner delivery. Field also supports readOnly. Check and Choice always report false for readOnly. Disabling an open choice first rolls back any changed preview and closes the popup. Ancestor disablement and clipping belong to Root.observeNodes. Repeated local assignments are silent. A disabled check can still receive a programmatic value.

- `Observation.Subscription Controls.Field.observeAccess(Consumer<Observation.Access> listener)`
- `Observation.Subscription Controls.Check.observeAccess(Consumer<Observation.Access> listener)`
- `Observation.Subscription Controls.Choice.observeAccess(Consumer<Observation.Access> listener)`

Payload components in declaration order

- `Observation.Access(Target target, boolean enabled, boolean readOnly, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveAccess {
    static void observeAccessField(Controls.Field source, Consumer<Observation.Access> listener, Runnable operation) {
        try (var subscription = source.observeAccess(listener)) {
            operation.run();
        }
    }

    static void observeAccessCheck(Controls.Check source, Consumer<Observation.Access> listener, Runnable operation) {
        try (var subscription = source.observeAccess(listener)) {
            operation.run();
        }
    }

    static void observeAccessChoice(Controls.Choice source, Consumer<Observation.Access> listener, Runnable operation) {
        try (var subscription = source.observeAccess(listener)) {
            operation.run();
        }
    }
}
```

## Boolean and three-state controls

Enter, Space, a valid click or the setter changes the committed value. The boolean and three-state channels are separate. A mixed control activates to CHECKED. Programmatic state assignment can restore MIXED. Values change before dirty tracking. Repeating the value or changing focus emits no value event.

- `Observation.Subscription BooleanValue.observeBoolean(Consumer<Observation.BooleanChange> listener)`
- `Observation.Subscription TriStateChanges.observeState(Consumer<Observation.TriStateChange> listener)`

Payload components in declaration order

- `Observation.BooleanChange(BooleanValue source, Target target, boolean previous, boolean current, Cause cause)`
- `Observation.TriStateChange(TriStateChanges source, Target target, TriStateChanges.State previous, TriStateChanges.State current, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveBoolean {
    static void observeBooleanBooleanValue(BooleanValue source, Consumer<Observation.BooleanChange> listener, Runnable operation) {
        try (var subscription = source.observeBoolean(listener)) {
            operation.run();
        }
    }

    static void observeStateTriStateChanges(TriStateChanges source, Consumer<Observation.TriStateChange> listener, Runnable operation) {
        try (var subscription = source.observeState(listener)) {
            operation.run();
        }
    }
}
```

## Choice highlights, membership and viewports

SelectionChanges reports OPTIONS, OPENED, HIGHLIGHT and SELECTION in that order when applicable. An explicit popup acceptance adds COMMITTED even if membership stayed equal. Rollback of a changed preview reports PREVIEW_CANCELLED. CLOSED carries the reason. Popup serial distinguishes sessions. Single options use captions, multiple membership uses immutable added and removed sets. Free text can have no matching option. A local range change follows selection milestones. A picker reports the range on its next update after current adoption and reveal. Retired listings produce no viewport callback. A closed combo has zero option rows. Inline selection shows one position. Allocation can change a range without changing membership. Caption IDs are application data.

- `Observation.Subscription SelectionChanges.observeSelection(Consumer<Observation.ChoiceChange> listener)`
- `Observation.Subscription Controls.Choice.observeViewport(Consumer<Observation.ListViewportChange> listener)`
- `Observation.Subscription FilePicker.observeViewport(Consumer<Observation.ListViewportChange> listener)`

Payload components in declaration order

- `Observation.ChoiceChange(SelectionChanges source, Target target, long popupSerial, ChoiceKind kind, String previous, String current, Set<String> added, Set<String> removed, Dismissal reason, Cause cause)`
- `Observation.ListViewport(int first, int capacity, int count)`
- `Observation.ListViewportChange(Target target, ListViewport before, ListViewport after, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveChoice {
    static void observeSelectionSelectionChanges(SelectionChanges source, Consumer<Observation.ChoiceChange> listener, Runnable operation) {
        try (var subscription = source.observeSelection(listener)) {
            operation.run();
        }
    }

    static void observeViewportChoice(Controls.Choice source, Consumer<Observation.ListViewportChange> listener, Runnable operation) {
        try (var subscription = source.observeViewport(listener)) {
            operation.run();
        }
    }

    static void observeViewportFilePicker(FilePicker source, Consumer<Observation.ListViewportChange> listener, Runnable operation) {
        try (var subscription = source.observeViewport(listener)) {
            operation.run();
        }
    }
}
```

## Integer values and slider capture

Setter, key steps, wheel and pointer input share the bounded integer transition. A step clamped to the current value is silent. A spinner press and each eligible repeat emit a change only when the integer changes. Release adds no step. Track press starts slider capture before any value change. Release finishes it. Cancellation preserves already committed steps. A number spinner rejects observeGestures. The slider handle role is presentation only.

- `Observation.Subscription IntValue.observeInt(Consumer<Observation.IntChange> listener)`
- `Observation.Subscription Controls.NumberField.observeGestures(Consumer<Observation.Gesture> listener)`

Payload components in declaration order

- `Observation.IntChange(IntValue source, Target target, int previous, int current, Cause cause)`
- `Observation.Gesture(IntValue source, Target target, GestureKind kind, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveNumber {
    static void observeIntIntValue(IntValue source, Consumer<Observation.IntChange> listener, Runnable operation) {
        try (var subscription = source.observeInt(listener)) {
            operation.run();
        }
    }

    static void observeGesturesNumberField(Controls.NumberField source, Consumer<Observation.Gesture> listener, Runnable operation) {
        try (var subscription = source.observeGestures(listener)) {
            operation.run();
        }
    }
}
```

## Calendar

The calendar compares the navigation date, committed selection and immutable marked set at the same update. The visible month follows the highlight. Modern navigation previews a date. Enter, Space or a day click commits it. Legacy navigation immediately selects. Mark changes are independent of selection. The reference day and locale affect display only.

- `Observation.Subscription DatePicker.observeDate(Consumer<Observation.DateChange> listener)`

Payload components in declaration order

- `Observation.DateChange(DatePicker source, Target target, LocalDate priorHighlight, LocalDate highlight, LocalDate previous, LocalDate current, Set<LocalDate> priorMarks, Set<LocalDate> marks, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveDate {
    static void observeDateDatePicker(DatePicker source, Consumer<Observation.DateChange> listener, Runnable operation) {
        try (var subscription = source.observeDate(listener)) {
            operation.run();
        }
    }
}
```

## Standalone form and validated drafts

The standalone form switches focus between FIELD and BUTTON. Enter on the field moves focus. Enter on the button records SUBMITTED before the synchronous callback and FAILED if it throws. The editor uses the ordinary text and validation channels. InputForm and Draft report DIRTY on a baseline crossing. DIAGNOSTICS precedes VALIDATED when the field ID list changes. A missing eligible choice skips the local rules but still records Draft diagnostics, VALIDATED and REJECTED. InputForm reports its own validation only when reached. An exception while reading or checking a candidate reports FAILED before the draft diagnostic pass. Draft rejection keeps the window open. ACCEPTED precedes confirmation and SUBMITTED follows opening it. Successful apply reports APPLIED before closing. A callback failure reports FAILED. Explicit draft cancellation reports CANCELLED. Dismissing confirmation alone leaves the draft open. No callback returns secret values or error messages.

- `Observation.Subscription Form.observeFocus(Consumer<Form.FocusChange> listener)`
- `Observation.Subscription FormChanges.observeForm(Consumer<Observation.FormChange> listener)`

Payload components in declaration order

- `Form.FocusChange(Focus previous, Focus current, Observation.Cause cause)`
- `Observation.FormChange(FormChanges source, FormKind kind, boolean dirty, List<String> errors, Cause cause)`

```java
import java.util.function.Consumer;
import org.egothor.savrita.ui.*;

final class ObserveForm {
    static void observeFocusForm(Form source, Consumer<Form.FocusChange> listener, Runnable operation) {
        try (var subscription = source.observeFocus(listener)) {
            operation.run();
        }
    }

    static void observeFormFormChanges(FormChanges source, Consumer<Observation.FormChange> listener, Runnable operation) {
        try (var subscription = source.observeForm(listener)) {
            operation.run();
        }
    }
}
```
