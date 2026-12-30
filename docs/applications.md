# Application configurations

For a CLI that only needs progress and logs, start with [passive inline output](inline.md). It uses `JLineBackend.inline(rows)` on the main buffer. The interactive factories below own a session and receive input.

Choose a shell by what the operator needs to do. Each factory creates an Application with one Root. The root owns the view tree, focus and windows. Running the application starts a Session that reads terminal input, routes commands, paints changes and closes the terminal on return.

| What the operator needs | Start with | What you provide |
| --- | --- | --- |
| Commands over a work area | [Event-driven menu](applications.md#event-driven-menu) | A content tree, focus ID and command groups |
| A sequence of decisions | [Sequential dialogs](applications.md#sequential-dialogs) | A text prompt or confirmation and a callback for each result |
| A workspace with floating windows | [Standard desktop](applications.md#standard-desktop) | Optional application metadata, menus and [system policies](applications.md#replace-a-system-handler-and-defer-exit) |
| Full control of the screen | [Custom canvas](applications.md#custom-canvas) | A view or tree, focus ID and your own actions |

Use [the Counter project](getting-started.md#prepare-a-separate-project) for all five programs. Save each block as its class name plus `.java` directly under `src/main/java/` (default package). Run `gradle installDist -Pdemo=EventsApp` and `./build/install/counter/bin/counter` in a terminal. Substitute the corresponding class name for the other shells. For a direct-only project use the processor-free compilation in [Direct Java](direct.md).

A **command** names an action, tests availability and runs a handler. The handler owns the change. A [listener](listeners.md) observes the result, for example to update contextual help. It should never rerun the command. `Application.run` delegates to `Session.run`. The session reads input, advances resources, routes commands through the root, paints changed cells and closes its owners on return. Construct and use the application on the UI owner thread.

For a conventional shell, [generate the application and listener bindings](annotations/applications.md). The same factories also accept explicitly assembled commands and status items.

## Shell configuration

| Factory | Required inputs | Initial behavior |
| --- | --- | --- |
| `canvas(content, focus)` | Fresh Node and focus ID | No chrome, empty action set |
| `canvas(content, focus, actions)` | Same tree with ActionSet | Shared shortcuts, no automatic menu |
| `events(content, focus, groups)` | Content, focus ID and command groups | Application heading only |
| `events(content, focus, actions, text)` | ActionSet and status text list | Adds a status line for text or placed shortcuts |
| `events(content, focus, groups, anchor, catalogue)` | Local metadata anchor and ThemeCatalogue | Adds system heading and exit |
| `events(content, focus, name, version, actions, catalogue, text)` | Explicit metadata, action set, theme catalogue and text | Both headings and optional status |
| `desktop()`, `desktop(anchor)` | None or local metadata anchor | Default system and application commands |
| `desktop(name, version, groups, catalogue)` | Metadata, groups and catalogue | Empty groups select the default menu |
| `desktop(name, version, actions, catalogue, text)` | Metadata, ActionSet, catalogue and status text | Explicit placements and dynamic text |

Build each shell once. Supply distinct node IDs, including reserved shell IDs. Invalid trees or conflicting commands fail during construction. The root owns the tree and windows. Use [window controls](widgets/window.md) for sizing and modal barriers. Use [themes](themes.md) for glyph and palette choices. A narrow terminal clips content. The [desktop workspace](workspace.md) falls back to solid on restricted profiles.

The shell has no general paint listener. Use `root.observeCommands` for target, surface, command ID, result and cause, and `root.observeFocus` for effective focus. See [delivery](listeners.md#delivery-and-lifetime) and [command events](listeners-commands.md#commands-and-action-bars). Register on the UI owner without replay. Close the subscription or transfer it to the root. Nested changes queue and observer failure leaves other subscriptions active. See <a href="../javadoc/core/org/egothor/savrita/ui/Application.html">Application</a>.

## Event-driven menu

![Modern Dark menu over the work area with an enabled command highlighted](assets/presentation/gb1-browse.webp)

Choose this when operators need commands above their own content. Ctrl+G sends the logical Escape event. It opens the menu when the focused control leaves it unhandled. Enter runs the highlighted action. The Count action updates the model. The observer invalidates the display after completion. The menu and the content share one root. The five-argument factory adds the standard system heading and F2 Exit without a desktop. The three-argument factory gives just the application menu.

```java
import java.util.List;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class EventsApp {
    public static void main(String[] args) throws Exception {
        int[] count = {0};
        Node content = Node.leaf("counter", canvas -> canvas.text(0, "Count " + count[0]));
        try (Application app = Application.events(content, "counter", List.of(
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
        java.util.List<String> answers = new java.util.ArrayList<String>();
        try (Application app = Application.dialogs()) {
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

![Desktop workspace with the system menu open, Modern Dark RGB](assets/screens/annotations/workspace-menu.webp)

Choose this for an application with floating windows. The default shell provides a Savrita system heading, an application menu, a workspace and a status line. This launcher uses monochrome, so the workspace appears solid. Use the [RGB launcher in Counter](getting-started.md#declare-the-desktop) to see the texture. Ctrl+G opens the application menu. Select New window to open an editor. Use Alt+Y for the system menu, or F2 for Exit. About reads Implementation-Title, Implementation-Version and Implementation-Vendor from the local JAR containing the explicit anchor. A directory or missing metadata uses development defaults. The library JAR is excluded. Supply the application's own public name and version to the longer factory. Empty groups retain the default menu.

```java
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class DesktopApp {
    public static void main(String[] args) throws Exception {
        try (Application app = Application.desktop(DesktopApp.class)) {
            app.run(new JLineBackend(false).open());
        }
    }
}
```

### Directory selection

Use the [progressive file picker](widgets/file.md#progressive-listings) for a directory service that may block. The worker streams entries through the session resources. A user can select a displayed entry while the spinner runs. In the [document chooser](document-files.md#choosing-a-target), type a filename and press Enter to check the target on a worker during discovery or after quota exhaustion. The check uses the current directory and does not restart discovery.

## Custom canvas

Use the [custom view](widgets/custom-view.md#count-explicit-input) for a production ASCII MONO frame and the drawing API. The canvas below draws a plus at the center of the allocated cells. Resize moves the mark. Enter exits. The application supplies its own pointer behavior if needed.

Choose this when you own the complete screen. The content can be a single drawing surface or a composed tree. This one draws a crosshair and handles Enter through a command. There is no menu, status line or desktop.

```java
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.*;

public final class CanvasApp {
    public static void main(String[] args) throws Exception {
        Node content = Node.leaf("plot", canvas -> {
            org.egothor.savrita.layout.Rect box = canvas.box();
            canvas.text(box.height() / 2, box.width() / 2, "+");
        });
        try (Application app = Application.canvas(content, "plot")) {
            app.root().bind(Screen.Key.ENTER, new Command("done", "Done", () -> true, app::exit));
            app.run(new JLineBackend(false).open());
        }
    }
}
```

## Replace a system handler and defer Exit

For optional host export, [configure the root](document-clipboard.md#configure-an-application) with the session's resources, provider and shortcut before opening the menu. The shared system heading exposes the command. The default configuration keeps clipboard editing local.

For the [workspace menu and observation contract](workspace.md), use a desktop shell. The desktop uses [SystemMenu](widgets/menu.md#optional-system-heading) commands. Replace only the named handler. The example changes About and leaves theme, glyph and window actions available. Use `theme-modernDark`, `theme-modernLight` or `theme-` plus a catalogue ID for a theme choice. Glyph choices use `glyph-modern`, `glyph-basic`, `glyph-extended`, `glyph-ascii` and `glyph-legacy`. Window IDs are `nextWindow`, `previousWindow`, `maximize`, `restoreWindow` and `closeWindow`. An override owns the action it replaces. Use `selectTheme(id)` in a replacement handler to keep the catalogue label and marks current. Glyph choices follow the actual root glyph set.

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
        try (Application app = Application.desktop("Tracker", "2.0", List.of(), ThemeCatalogue.builtIns());
             Resources data = new Resources("tracker")) {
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
