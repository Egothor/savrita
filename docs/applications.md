# Application configurations

For a formatted report, press **F8** in Documents or choose **Edit → Markdown preview**. **F1** opens help for the current pane. See [rich text](rich-text.md), [Markdown](markdown.md), [context help](help-browser.md) and the [report example](rich-example.md).


[Document examples](documents.md) show a standalone editor and a desktop log window with deferred exit and asynchronous file operations.

Each program uses the same [session](sessions.md). Save a block as the named Java file in the project from [Getting Started](getting-started.md). Use its class name as the Gradle `mainClass` and run `gradle run` from a terminal. The examples use the default package. The existing handover example uses `demo.Handover`.

A **command** names an action, tests availability and runs a handler. The handler owns the change. A [listener](listeners.md) observes the result, for example to update contextual help. It should never rerun the command. `Application.run` delegates to `Session.run`. The session reads input, advances resources, routes commands through the root, paints changed cells and closes its owners on return. Construct and use the application on the UI owner thread.

## Event-driven menu

Choose this when operators need commands above their own content. Ctrl+G sends the logical Escape event. It opens the menu when the focused control leaves it unhandled. Enter runs the highlighted action. The Count action updates the model. The observer invalidates the display after completion. The menu and the content share one root. The five-argument factory adds the standard system heading and F2 Exit without a desktop. The three-argument factory gives just the application menu.

```java
import java.util.List;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class EventsApp {
    public static void main(String[] args) throws Exception {
        int[] count = {0};
        Node content = Node.leaf("counter", canvas -> canvas.text(0, "Count " + count[0]));
        try (var app = Application.events(content, "counter", List.of(
                new Controls.Group("Actions", List.of(
                    new Command("count", "Count", () -> true, () -> count[0]++)))),
                EventsApp.class, org.egothor.savrita.style.ThemeCatalogue.builtIns())) {
            app.root().observeCommands(event -> {
                if (event.result() == Observation.Result.COMPLETED) {
                    app.root().invalidate();
                }
            });
            app.run(new JLineBackend(false).open());
        }
    }
}
```

## Sequential dialogs

Choose this for guided data entry. Each prompt returns an optional ordinary string after the modal closes. Enter confirms, including an empty field. Ctrl+G dismisses. Tab to Cancel and press Space to cancel. A cancelled step ends the workflow. Use `ask` for confirmation and [confidential fields](widgets/password.md) for secrets.

```java
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Application;

public final class DialogApp {
    public static void main(String[] args) throws Exception {
        var answers = new java.util.ArrayList<String>();
        try (var app = Application.dialogs()) {
            app.prompt("Team", first -> {
                if (first.isEmpty()) {
                    app.exit();
                    return;
                }
                app.prompt("Report", second -> {
                    second.ifPresent(report -> answers.add(first.orElseThrow() + " / " + report));
                    app.exit();
                });
            });
            app.run(new JLineBackend(false).open());
        }
        answers.forEach(System.out::println);
    }
}
```

## Standard desktop

Choose this for an application with floating windows. The default shell provides a Savrita system heading, an application menu, a dotted workspace and a status line. Ctrl+G opens the application menu. Select New window to open an editor. Use Alt+Y for the system menu, or F2 for Exit. About reads Implementation-Title, Implementation-Version and Implementation-Vendor from the local JAR containing the explicit anchor. A directory or missing metadata uses development defaults. The library JAR is excluded. Supply the application's own public name and version to the longer factory. Empty groups retain the default menu.

```java
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class DesktopApp {
    public static void main(String[] args) throws Exception {
        try (var app = Application.desktop(DesktopApp.class)) {
            app.run(new JLineBackend(false).open());
        }
    }
}
```

### Directory selection

Use the [progressive file picker](widgets/file.md#progressive-listings) for a directory service that may block. The worker streams entries through the session resources. A user can select a displayed entry while the spinner runs. In the [document chooser](document-files.md#choosing-a-target), type a filename and press Enter to check the target on a worker during discovery or after quota exhaustion. The check uses the current directory and does not restart discovery.

## Custom canvas

Choose this when you own the complete screen. The content can be a single drawing surface or a composed tree. This one draws a crosshair and handles Enter through a command. There is no menu, status line or desktop.

```java
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class CanvasApp {
    public static void main(String[] args) throws Exception {
        Node content = Node.leaf("plot", canvas -> {
            var box = canvas.box();
            canvas.text(box.height() / 2, box.width() / 2, "+");
        });
        try (var app = Application.canvas(content, "plot")) {
            app.root().bind(Screen.Key.ENTER, new Command("done", "Done", () -> true, app::exit));
            app.run(new JLineBackend(false).open());
        }
    }
}
```

## Replace a system handler and defer Exit

For optional host export, [configure the root](document-clipboard.md#configure-an-application) with the session's resources, provider and shortcut before opening the menu. The shared system heading exposes the command. The default configuration keeps clipboard editing local.

The desktop uses [SystemMenu](widgets/menu.md#optional-system-heading) commands. Replace only the named handler. The example changes About and leaves theme, glyph and window actions available. Use `theme-modernDark`, `theme-modernLight` or `theme-` plus a catalogue ID for a theme choice. Glyph choices use `glyph-modern`, `glyph-basic`, `glyph-extended`, `glyph-ascii` and `glyph-legacy`. Window IDs are `nextWindow`, `previousWindow`, `maximize`, `restoreWindow` and `closeWindow`. An override owns the action it replaces. Use `selectTheme(id)` in a replacement handler to keep the catalogue label and marks current. Glyph choices follow the actual root glyph set.

This example confirms the request, then finishes a background calculation before asking the session to close. The single-use decision prevents a second Exit from starting the work again. The worker only posts a completion. In a larger application handle a full queue explicitly and retain the outstanding request until a completion can be delivered. A failed operation cancels the request. The example uses an otherwise empty controller with one outstanding post. The session owns the terminal and controller for the run.

```java
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.style.ThemeCatalogue;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class DeferredApp {
    public static void main(String[] args) throws Exception {
        try (var app = Application.desktop("Tracker", "2.0", List.of(), ThemeCatalogue.builtIns());
             var data = new Resources("tracker")) {
            app.onSystem("about", a -> a.root().message(new Rect(3, 3, 44, 6), "Tracker 2.0", false));
            app.onExit(request -> app.ask("Finish and leave?", answer -> {
                if (answer != Observation.DialogResult.CONFIRMED) {
                    request.cancel();
                    return;
                }
                CompletableFuture.supplyAsync(() -> java.util.stream.IntStream.range(1, 1000).sum())
                        .whenComplete((total, failure) -> data.post(() -> {
                            if (failure == null) {
                                request.complete();
                            } else {
                                request.cancel();
                            }
                        }));
            }));
            app.run(new JLineBackend(false).open(), data);
        }
    }
}
```

`exit()` requests application shutdown. The default policy completes immediately. An accepted completion calls `Root.requestExit()` after the modal closes. A stale decision returns false. Ctrl+Q and Ctrl+D use the same policy as the Exit command. Ctrl+C and Ctrl+V request local copy and paste. An active modal blocks a new request. An outstanding request blocks duplicates. EOF or transport failure closes the session immediately. Direct Session use retains its original quit behavior. A session shutdown alone does not invent a dialog result.

```mermaid
stateDiagram-v2
    Running --> Pending : exit without modal or pending decision / invoke policy once
    Pending --> Pending : another exit / no action
    Pending --> Running : cancel current decision / no shutdown
    Pending --> Requested : complete current decision after modal removal / requestExit
    Requested --> Closed : Session finishes turn / close owners
    Running --> Pending : user quit shortcut outside modal / invoke policy once
    Running --> Running : user quit during modal / no new decision
    Pending --> Pending : user quit while pending / no second action
    Running --> Closed : EOF or terminal failure / close owners
    Pending --> Closed : EOF or terminal failure / close owners
```
