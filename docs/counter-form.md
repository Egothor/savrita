---
search:
  boost: 3
---

# Add a typed listener and a record form

Start with the [annotated Counter](getting-started.md). Add a typed listener to record completed additions, then generate a record form to name the counter and set an optional limit.

## Observe the result

Add the following imports to Counter.java. For the listener alone you need only Listen and Observation.

```java
import java.util.List;
import org.egothor.savrita.annotation.EnabledBy;
import org.egothor.savrita.annotation.Form;
import org.egothor.savrita.annotation.Input;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.annotation.Range;
import org.egothor.savrita.annotation.Validate;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.FieldError;
import org.egothor.savrita.ui.Observation;
```

Insert the following inside Counter. The command changes the count. The listener receives the activation after routing and updates a separate audit value only for completed additions. The generated factory binds it to the root before startup. Disposal removes the registration.

```java
private int completed;

@Listen(channel = "observeCommands")
void activated(Observation.Activation event) {
    if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
        completed++;
    }
}
```

Change the return expression in `total()` to `" | Total " + count + " / Added " + completed`. Run `gradle installDist` and `./build/install/counter/bin/counter` again. At this listener-only stage, F8 gives Total 1 / Added 1. Opening the menu alone leaves both values unchanged. Exit with F2.

## Generate a settings window

Add `start = "ready"` to `@SavritaApplication` so the generated factory passes the new application to the controller. Add these members inside Counter.

```java
private Application application;
private Options options = new Options("Entries", false, 10);

void ready(Application app) {
    application = app;
}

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

@Action(id = "settings", label = "Settings", key = FunctionKey.F9,
        place = {@Place(group = "count", order = 1)})
void settings() {
    OptionsForm.open(application.root(), options, accepted -> options = accepted);
}

boolean canAdd() {
    return !options.limited() || count < options.limit();
}
```

Add `enabledBy = "canAdd"` to the Add annotation. Replace the return expression of `total()` with `" | " + options.name() + " " + count + " / Added " + completed`.

```sh
gradle installDist
./build/install/counter/bin/counter
```

The initial status reads Entries 0 / Added 0. Press F8 once for Entries 1 / Added 1. Press F9. Tab to Limited and toggle it with Space to enable Limit. Try zero, then choose Save. The record validator rejects zero. Set a positive limit, choose Save again and confirm. The callback replaces the settings and the status uses the new name. Reopen with F9 and cancel to keep the last confirmed settings. F8 stops adding at the limit. F2 exits after the window closes.

Inspect `OptionsForm.java` and `CounterListeners.java` beside `CounterApplication.java`. For conditional visibility and validation see [record forms](annotations/forms.md). For explicit subscription ownership see [typed listeners](annotations/listeners.md).
