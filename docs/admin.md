# Deploy and support a terminal application

The application owns the terminal for the duration of a session. Deploy the application's launcher and runtime libraries together. Give each interactive process its own terminal and keep diagnostics in a separate file.

## Prepare a release

Use the [handover project](handover.md) as a deployment check. On the build host, install JDK 25 and run the following command from the application directory.

```sh
gradle installDist
```

Transfer the entire `build/install/handover` directory to a versioned location on the target host. Preserve executable permissions on `bin/handover`. The `lib` directory contains the application, Savrita core and terminal artifacts and the resolved JLine runtime. The application distribution supplies the classpath. The target needs Java 25 and a Linux terminal with the required capabilities.

For applications using generated editors, include the compiled generated classes in the application artifact. Keep annotation processors on the build path and include any required runtime dependencies in the distribution. See [processor setup](annotations/processor.md).

Before switching versions, allow active sessions to finish and resolve outstanding writes. Keep the previous directory available. If the new version fails the checks below, direct new sessions to the previous launcher. Confirm that the application's data format and pending operations are compatible before reverting.

## Check the operator's terminal

For applications using Java 2D, check [Graphics installation and terminal compatibility](graphics.md#terminal-compatibility) for the available character and native profiles.

Run these checks in the actual login session, including any remote connection or terminal multiplexer.

```sh
java -version
test -t 0 && test -t 1 && echo 'Input and output are terminals'
printf 'TERM=%s\n' "$TERM"
locale charmap
stty size
```

Expect Java 25, terminal input and output, `xterm` or `xterm-256color`, and UTF-8. The adapter uses JLine's Linux `exec` provider. It verifies alternate-screen entry and exit, cursor positioning and visibility, reverse video, attribute reset and clearing. Configure the emulator and intermediaries to advertise their actual capabilities. A remote shell must allocate a pseudo-terminal for interactive use.

`stty size` prints **rows followed by columns**. Savrita reserves the last physical column to prevent wrap. The remaining width multiplied by the row count must be at most 65,536 cells. The application can impose a higher minimum size.

| Physical columns × rows | Usable cells | Expected behavior |
| --- | --- | --- |
| 120 × 50 | 119 × 50 | Three workbench collections with room for overlays. |
| 91 × 25 | 90 × 25 | Workbench wide layout threshold. |
| 80 × 24 | 79 × 24 | Workbench compact layout. Use F4 to switch collections. |
| 45 × 13 | 44 × 13 | Minimum handover viewport. |
| 37 × 9 | 36 × 9 | Minimum workbench viewport. Individual windows may need more space. |

Resize the terminal when the application requests more room. The adapter handles the resize signal and reads fresh dimensions. Below the view minimum, the session accepts resize and quit while ordinary input is withheld.

## Match the display profile

The handover launcher selects RGB. The workbench defaults to 256 colors. For the workbench, choose at most one of `--mono`, `--16`, `--256` or `--rgb`. Add `--ascii` if the font or terminal mishandles box characters. Enable `--mouse` only when the entire path supports xterm SGR reports. The [terminal guide](sessions.md) shows the equivalent Java settings.

Run the workbench from the Savrita source directory to isolate a terminal problem.

```sh
CP=$(./gradlew -q :terminal:exampleClasspath)
java -cp "$CP" org.egothor.savrita.example.Example --ascii --mono
```

Check keyboard navigation first. Then repeat using the intended colors and characters. Use `--http` only to exercise the loopback fixture. It binds an ephemeral local port and uses generated records. For a test runner without a terminal, use [automation](automation.md) with standard streams.

## Configure diagnostics

Savrita uses `java.util.logging` under `org.egothor.savrita`. The host controls the handlers. Configure them before opening the terminal. The workbench already installs a rotating handler under `~/.savrita/logs`. For the handover application, create a private directory as the operator account.

```sh
umask 077
mkdir -p "$HOME/.savrita/logs"
chmod 700 "$HOME/.savrita/logs"
```

Save this as `logging.properties` in the deployment directory.

```properties
handlers=java.util.logging.FileHandler
.level=INFO
org.egothor.savrita.level=FINE
java.util.logging.FileHandler.level=FINE
java.util.logging.FileHandler.pattern=%h/.savrita/logs/handover-%u-%g.log
java.util.logging.FileHandler.limit=1048576
java.util.logging.FileHandler.count=3
java.util.logging.FileHandler.append=true
java.util.logging.FileHandler.formatter=java.util.logging.SimpleFormatter
```

From the deployed directory, launch with the runtime classpath and an absolute logging configuration path.

```sh
java -Djava.util.logging.config.file="$PWD/logging.properties" \
  -cp 'lib/*' demo.Handover
```

Expect a terminal lease and session lifecycle records at FINE. The file names distinguish concurrent writers and rotations. Three generations of approximately 1 MiB apply per writer. Restrict access to logs because exceptions can contain application data. Follow the [logging guide](logging.md) for logger names, levels and failure phases.

## Check the release

1. Start the handover application and check that Team receives focus. Press **F2** with an empty value and check the validation message.
2. Enter `Operations`, press **Tab** and **Enter**, then cancel with **Ctrl+G**. Confirm that the status still reads **No handover yet**.
3. Press **F2** and **Enter**. Check **Accepted: Operations**. Resize the terminal and confirm the status remains visible.
4. Quit with **Ctrl+Q**. Check that the shell displays a normal cursor and echoes input. Inspect the log for session completion and any cleanup exceptions.

For a data-driven application, also check a known read, a controlled failure and recovery. Confirm that an uncertain write can be reconciled using its original identity before permitting operators to repeat it.

## Diagnose failures

| Symptom | Action |
| --- | --- |
| `UnsupportedClassVersionError` | Check the Java executable used by the launcher and its `JAVA_HOME`. Select Java 25. |
| `NoClassDefFoundError` | Check the complete installed `lib` directory against the build output. Restore the matching distribution. |
| `Savrita needs a TTY on stdin and stdout` | Remove pipes and redirection from the interactive launch. Allocate a terminal or use automation. |
| Incompatible terminal or missing full-screen capability | Check `TERM`, the emulator and each intermediary. Reconnect with a supported profile. |
| Unsupported TTY dimensions | Check `stty size`. Enlarge a zero-size window or reduce the usable area to the supported limit. |
| Errors appear over the interface | Route application diagnostics to a file. Check parent handlers and other processes writing to the same terminal. |
| Workbench exits with status 2 | Correct the options. Use at most one palette and one workbench presentation flag (`--modern-dark`, `--modern-light` or `--legacy`). Reserve capture settings for automation. |
| Workbench exits with status 1 | Check standard error and the log directory. If logging itself failed, verify directory ownership, permissions and available space. |
| Session fails during input, paint or cleanup | Locate the first failure phase, inspect the original exception and any suppressed cleanup failures, then reproduce with the same profile. |

## Recover a terminal after an abrupt stop

Normal exit restores terminal modes. If the application was killed, first confirm that the process has stopped and the shell owns the terminal. Run these commands in the affected shell. If input is invisible, type `stty sane` and press **Ctrl+J**.

```sh
stty sane
printf '\033[?1002l\033[?1006l\033[?2004l\033[0m\033[?25h\033[?1049l'
```

The second command disables mouse reporting and bracketed paste, resets attributes, shows the cursor and leaves the xterm alternate screen. If the terminal still behaves incorrectly, open a fresh session. Retain the failure time, application version, terminal dimensions and relevant log records for diagnosis. For operator procedures, see the [operator guide](operator.md).
