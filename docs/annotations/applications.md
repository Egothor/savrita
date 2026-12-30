# Build an annotated application

For a first terminal session start with [Counter](../getting-started.md). Use a direct [application factory](../applications.md) when the shell changes at runtime. Use a controller declaration for a conventional shell. A [record editor](forms.md) can open from either. The [processor](processor.md) generates Java source in the controller's package. The resulting application runs with the core library and its chosen terminal adapter.

## Desktop counter

Use the [processor setup](processor.md). Save this complete example as `src/main/java/demo/CounterDesktop.java`. It uses a terminal supplied by the caller. With no terminal, run its main method to exercise the same shortcut through the in-memory session.

```java
package demo;

import java.io.IOException;
import org.egothor.savrita.annotation.*;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.FunctionKey;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.ui.Application;
import org.egothor.savrita.ui.Automation;
import org.egothor.savrita.ui.Observation;

@SavritaApplication(name = "Counter", about = "Count accepted entries")
@MenuGroup(id = "count", label = "Count", order = 0)
public final class CounterDesktop {
    private int count;
    private int activations;

    @Action(id = "add", label = "Add", key = FunctionKey.F8, enabledBy = "canAdd",
            place = {@Place(group = "count", order = 0),
                     @Place(surface = Place.Surface.STATUS, order = 0)})
    void add() {
        count++;
    }

    boolean canAdd() {
        return count < 10;
    }

    @StatusText(id = "total", order = 0)
    String total() {
        return " | Total " + count;
    }

    @Listen(channel = "observeCommands")
    void activated(Observation.Activation event) {
        activations++;
    }

    public static void run(Screen screen) throws IOException {
        CounterDesktopApplication.run(new CounterDesktop(), screen);
    }

    public static void main(String[] args) {
        CounterDesktop owner = new CounterDesktop();
        Screen.Profile profile = new Screen.Profile(64, 16, false, Palette.RGB, true);
        try (Application app = CounterDesktopApplication.create(owner);
             Automation ui = new Automation(profile, app.root())) {
            ui.send(FunctionKey.F8.input());
            if (owner.count != 1 || owner.activations != 1) {
                throw new IllegalStateException("Expected one activation");
            }
            System.out.println(owner.total());
        }
    }
}
```

Run `gradle run -Pdemo=demo.CounterDesktop` to print the total after one addition. The menu and F8 status action share the command. The listener observes its outcome. The predicate is evaluated during ordinary availability checks and again on invocation. The theme and F2 Exit remain part of the standard desktop.

![CounterDesktop, Modern Dark RGB, Count open with F8 Add, total two and F2 Exit](../assets/screens/annotations/counter-dark.webp)

## Choose a shell

`@SavritaApplication` is a source-retained type annotation. Use an accessible non-generic controller. Each call to `OwnerApplication.create(owner)` returns a new `Application`. Supply fresh controls for each tree. Close it on the creating thread. The two `run` overloads accept `(owner, Screen)` or `(owner, Screen.Timed, Resources)` and transfer the terminal and resources to the session.

| Mode | Content and settings |
| --- | --- |
| `DESKTOP` (default) | Standard menu, workspace and status. An empty action set gives the default application menu. |
| `EVENTS` | Supply content and application menu groups. Set `system = true` to include the system heading and F2. |
| `DIALOGS` | Use a startup method to call `app.ask` or `app.prompt`. Open the next dialog from the result callback. |
| `CANVAS` | Supply the content tree. Use ordinary commands or declared shortcuts with custom views. |

For events or canvas, set `content` to the name of a parameterless instance method returning `Node`, or leave it empty to use [generated region composition](composition.md). Set `focus` to a fallback ID, or leave it empty for normal focus selection. A dynamic factory is checked when its tree is installed. The processor checks known region IDs. Use `start` for an accessible `void method(Application app)` called after listener registration. All string options default to the empty string. The `system` flag defaults to false and applies only to events.

System shells accept `name` (default controller name), `about` (public description) and `theme` (default theme, `modernDark` or `modernLight`). Use the ordinary root glyph API for custom glyphs. A menu shell can supply `@StatusText(id = "note", order = 0)` on a parameterless instance method returning a non-null String. The method is sampled by the status bar. Give each text item a distinct ID and order. The standard theme precedes application text. Include any desired spacing in the supplied text.

## System handlers and deferred Exit

Use `@SystemHandler("about")` on an instance method accepting `Application` and returning void. Other IDs are `nextWindow`, `previousWindow`, `maximize`, `restoreWindow`, `closeWindow`, `theme-modernDark`, `theme-modernLight` and `glyph-` followed by `modern`, `basic`, `extended`, `ascii` or `legacy`. Desktop handlers also accept the four [workspace IDs](../workspace.md#observe-selection). Declare one replacement per ID.

In any mode, `@SystemHandler("exit")` selects a void method accepting the single-use `Application.ExitRequest`. The [document controller example](../examples.md#declared-applications) passes it to `DocumentFiles.exit`. A document needs explicit ownership and a policy. The existing controller handles save, discard, cancellation and uncertain publication. A later edit can keep the document dirty after a successful write.

```mermaid
stateDiagram-v2
    [*] --> Installed: create / factory attaches content
    Installed --> Bound: bind observers / no replay
    Bound --> Running: optional start then run / normal session
    Bound --> Closed: close before run / release handles
    Running --> Closed: end of input or session disposal / release handles
    Installed --> Closed: setup failure / unwind
    Bound --> Closed: startup failure / unwind
```

The constructors may establish initial focus before binding. Only later committed events reach the new observers. A startup callback may open a dialog or window through the ordinary root. Setup failure closes the partially configured application.

```mermaid
stateDiagram-v2
    [*] --> Ready
    Ready --> Pending: Application.exit / issue request
    Pending --> Pending: defer or repeat exit / no new request
    Pending --> Ready: cancel / retain session
    Pending --> Stopping: complete / Root.requestExit
    Stopping --> [*]: session closes root
```

The default policy completes immediately. A custom policy can defer a decision and later call `complete()` or `cancel()` on the owner thread. A consumed request returns false on another decision. The request itself emits no new observer event. Existing dialog and document channels report their own transitions.

## Migrate and diagnose

Replace `Compose.build(owner)` with `OwnerRegion.build(owner)`. Move the former single menu and status attributes to [ordered placements](actions.md). Use [typed listeners](listeners.md) for committed changes. Keep `@Watch` for shared values. A generated window attaches listeners after opening. For a manually opened draft, bind a controller holding the draft and transfer the returned handle to its window.

If compilation reports an unknown source, check the field or accessor name and its declared type. If the event is rejected, use the exact event type in the [channel matrix](listeners.md). For duplicate order, choose distinct positions within each surface or listener set. A missing companion usually indicates a missing processor path or a declaration error earlier in the compiler output.
