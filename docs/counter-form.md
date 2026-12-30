---
search:
  boost: 3
---

# Add a typed listener and a record form

Start with the [annotated Counter](getting-started.md#declare-the-desktop). It already observes completed additions and opens a required name field. Extend that form with a conditional limit.

## Observe the result

The generated factory binds the listener to the root before startup. Disposal removes the registration. F8 gives A 1 / Added 1. Opening the menu alone leaves both values unchanged.

## Generate a settings window

Add these imports.

```java
import java.util.List;
import org.egothor.savrita.annotation.EnabledBy;
import org.egothor.savrita.annotation.Range;
import org.egothor.savrita.annotation.Validate;
import org.egothor.savrita.ui.FieldError;
```

Replace the existing options initializer and record with the following.

```java
private Options options = new Options("Entries", false, 10);

@Form(title = "Counter settings", width = 42, height = 12)
record Options(
        @Input(label = "Name", required = true, max = 16, trim = true) String name,
        boolean limited,
        @EnabledBy("limited") @Range(min = 0, max = 100) int limit) {

    @Validate
    List<FieldError> check() {
        return limited && limit == 0
                ? List.of(new FieldError("limit", "Choose a positive limit"))
                : List.of();
    }
}

boolean canAdd() {
    return !options.limited() || count < options.limit();
}
```

Update CounterTest for the new initial name. Replace the single Delete input with seven Delete inputs after Home and expect Entries instead of A after rejection.

Add `enabledBy = "canAdd"` to Add. The existing settings action and status text already use the record.

```sh
gradle -PsavritaRepo="$REPO" installDist
./build/install/counter/bin/counter
```

The initial status reads Entries 0 / Added 0. Press F8 once for Entries 1 / Added 1. Press F9. Tab to Limited and toggle it with Space to enable Limit. Try zero, then choose Save. The record validator rejects zero. Set a positive limit, choose Save again and confirm. The callback replaces the settings and the status uses the new name. Reopen with F9 and press Ctrl+G to keep the last confirmed settings. F8 stops adding at the limit. F2 exits after the window closes.

Inspect `OptionsForm.java` and `CounterListeners.java` beside `CounterApplication.java`. For conditional visibility and validation see [record forms](annotations/forms.md). For explicit subscription ownership see [typed listeners](annotations/listeners.md).
