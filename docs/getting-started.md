# Build your first application

Build a small handover form with [Savrita 0.9.2](https://central.sonatype.com/artifact/org.egothor/savrita-terminal/0.9.2) from Maven Central. The operator enters a team name, reviews a confirmation dialog and sees the accepted name in a status row.

## Prepare the environment

Use JDK 25 and Gradle 9 on your PATH. The example was tested with Gradle 9.2.1. Use a Linux terminal with UTF-8 and an xterm-compatible profile. Run the application directly from a shell with both standard input and output attached to the terminal. The [automation guide](automation.md) covers environments without a terminal.

## Create the Gradle project

In a POSIX shell, create a new project outside any Savrita checkout.

```sh
mkdir handover
cd handover
mkdir -p src/main/java/demo
```

Save this as `settings.gradle`.

```groovy
rootProject.name = 'handover'
```

Save this as `build.gradle`. Gradle resolves `savrita-core` for compilation and JLine for the runtime through `savrita-terminal`.

```groovy
plugins {
    id 'application'
}

repositories {
    mavenCentral()
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

dependencies {
    implementation 'org.egothor:savrita-terminal:0.9.2'
}

application {
    mainClass = 'demo.Handover'
}

tasks.withType(JavaCompile).configureEach {
    options.encoding = 'UTF-8'
    options.release = 25
}
```

## Build the view

Save `src/main/java/demo/Handover.java`. The example uses a compact retro theme with a blue workspace, an editable field and a status line. The Review button and Alt+S invoke the same validation and confirmation workflow.

```java
package demo;

import java.io.IOException;
import java.util.Map;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.terminal.adapter.JLineBackend;
import org.egothor.savrita.ui.Command;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.InputForm;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.Session;

public final class Handover {
    private final Controls.Field team = Controls.input("Team");
    private final InputForm rules = new InputForm()
            .field("team", team, InputForm.required(24));
    private String accepted = "No handover yet";
    private final Root root;

    public Handover() {
        Command submit = new Command("submit", "Review", () -> true, this::review);
        Node editor = Node.rows("editor",
                Node.leaf("team", team).style("surface", "entry").size(2, 2, 0),
                Node.leaf("review", Controls.button(submit)).size(2, 2, 0))
                .style("split", "panel");
        Node content = Node.dock("handover", Map.of(
                Node.Dock.TOP, Node.leaf("title", Controls.label("Shift handover"))
                        .size(1, 1, 0),
                Node.Dock.CENTER, editor,
                Node.Dock.BOTTOM, Node.leaf("status", Controls.status(() -> accepted))
                        .size(1, 1, 0)));
        Theme theme = new Theme("""
                :root { color: white; background-color: #0000aa }
                split { separation: none }
                .title { color: black; background-color: #b8d5df }
                .status { color: black; background-color: #b8d5df }
                .title { font-weight: bold }
                .panel { padding: 1 }
                .entry { background-color: #003f78 }
                .dialog { color: black; background-color: #d7d7d7;
                          border-color: #0000aa; border-style: line; shadow: true }
                .caption:selected { font-weight: bold }
                .frameControl:selected { color: #006543 }
                .shadow { background-color: #060c1a }
                .button { background-color: #006543; color: white }
                .button:focus { background-color: #00c472; color: black; font-weight: bold }
                """);
        root = new Root(content, "team", 44, 13, theme);
        root.mnemonic('s', submit);
    }

    private void review() {
        if (!rules.validate(root)) {
            return;
        }
        String candidate = team.value().strip();
        root.confirm(new Rect(3, 5, 38, 6), "Accept " + candidate + "?", () -> {
            accepted = "Accepted: " + candidate;
            root.invalidate();
        });
    }

    public Root view() {
        return root;
    }

    public static void main(String[] args) throws IOException {
        try (Root root = new Handover().view()) {
            Session.run(new JLineBackend(false, Palette.RGB).open(), root);
        }
    }
}
```

The first argument of each leaf identifies it within the tree. The validation rule uses the same ID as the input leaf. The root starts with focus on `team` and needs 44 usable columns by 13 rows. A dock places the title at the top and the status at the bottom. The center holds the editor. Each selector has its own rule. The theme parser does not accept comma-separated selectors.

The callback copies the stripped team name before opening the dialog. Cancel leaves the last accepted name unchanged. Confirm dismisses the modal before invoking the callback. That callback updates the local state and invalidates the root for presentation.

## Run and verify

From the project directory, build the distribution and run its launcher. The launcher loads the application and its dependencies from the installation directory.

```sh
gradle installDist
./build/install/handover/bin/handover
```

1. Press **F2** or **Alt+S** with an empty input. The field receives a validation message.
2. Enter `Operations`, press **Tab** to focus Review and press **Enter**.
3. Press **Ctrl+G** to cancel. The status still reads “No handover yet”.
4. Review again and press **Enter** to accept. The status changes to “Accepted: Operations”.
5. Press **Ctrl+Q** to leave the session. The shell should regain its normal input mode and cursor.

The adapter reserves the final column to avoid wrapping. Use at least 45 physical columns and 13 rows. The example requests direct RGB and Unicode. For a terminal with fewer capabilities, change the backend to `new JLineBackend(false, Palette.ANSI256)` or use `new JLineBackend(true)` for monochrome ASCII. If startup reports a missing TTY, run the launcher from an interactive shell with both streams attached.

=== "Confirmation"

    ![A modal dialog displays the captured team name and offers Confirm and Cancel](assets/screens/handover.webp)

=== "Accepted"

    ![The status row displays Accepted: Operations after the dialog closes](assets/screens/accepted.webp)

## Release resources

`Session.run` takes ownership of the screen and root. It closes the view before the screen on both normal and exceptional exits. The outer `try` protects the root if opening the terminal fails. Reclosing a closed root is harmless. Avoid an independent second close of the screen lease.

For asynchronous work, construct a `Resources` controller on the UI thread and pass it to the three-argument session overload. The session then closes the root, controller and screen in that order. See [terminal sessions](sessions.md) for the ownership boundary.

Use `gradle clean` in the application directory to remove the generated build and installation directories.

## Build from source for contributors

To try local changes in the same form, append this block to the application's `settings.gradle`. Replace the path with the absolute path to your Savrita checkout.

```groovy
includeBuild('/path/to/savrita') {
    dependencySubstitution {
        substitute module('org.egothor:savrita-terminal') using project(':terminal')
    }
}
```

Run `gradle installDist` again from the application directory. Gradle builds the checkout’s terminal and core modules and includes them in the distribution. Run the same launcher to test your changes.

## Choose an application configuration

| What the operator needs | Start with | What you provide |
| --- | --- | --- |
| Commands over a work area | [Event-driven menu](applications.md#event-driven-menu) | A content tree, focus ID and command groups |
| A sequence of decisions | [Sequential dialogs](applications.md#sequential-dialogs) | A text prompt or confirmation and a callback for each result |
| A workspace with floating windows | [Standard desktop](applications.md#standard-desktop) | Optional application metadata, menus and [system policies](applications.md#replace-a-system-handler-and-defer-exit) |
| Full control of the screen | [Custom canvas](applications.md#custom-canvas) | A view or tree, focus ID and your own actions |

All four use the same event loop. For password entry use [confidential fields](widgets/password.md) and erase application-owned arrays after use. You can also construct a root directly, as in the handover example above. Use the same environment for the five complete programs in the application guide.

For an in-memory application, use `org.egothor:savrita-core:0.9.2` alone. For generated editors or live bindings, follow [processor setup](annotations/processor.md).

## Explore the demonstration

The workbench is a demonstration of several possible views and interactions. Its three-pane layout illustrates shared selection. Choose the controls and layout that fit your own application.

From the Savrita project root, build the example and obtain its runtime classpath. Launch Java directly to keep the terminal attached.

```sh
CP="$(./gradlew -q :terminal:exampleClasspath)"
java -cp "$CP" org.egothor.savrita.example.Example --rgb
```

The default workbench uses Modern Dark. Add `--modern-light` for its light counterpart or `--legacy` for the original presentation. Choose `--rgb` only when the terminal and any intermediary support direct color. Use `--ascii --mono` for the conservative profile. Open **Display → Widget gallery** to explore the controls. Try [the data workbench](data/workbench.md) for local and loopback HTTP scenarios.
