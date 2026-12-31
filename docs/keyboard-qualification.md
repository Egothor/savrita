# Keyboard qualification

**PASS** for the development checkout on 31 December 2026. The baseline was Savrita 0.9.6. The gate covers the supported terminal profiles and the logical events they can report. Owner review remains pending.

## Architecture and compatibility

The former decoder and root used lowercase command aliases for function keys. This made a function assignment conflict with a separate Alt letter. The adapter now produces a numbered FUNCTION event. The root receives it intact, offers it to focused and enclosing handlers, then checks the window registry, status and application bindings. The local action registry runs once with its owning scope and emits a command observation. A modal may reuse an underlying mnemonic. Window move and resize retain keyboard input until they finish.

The [keyboard guide](keyboard.md) contains the inventory, terminal representations, ambiguity rules, dispatch order and migration examples. The executable matrix in `terminal/src/test/java/org/egothor/savrita/terminal/adapter/KeyboardMatrixTest.java` expands the families into 1,298 sequence cases. Each case checks a fragmented report and the next character. Four additional tests exercise malformed reports, confidential input, C1 paste and interrupted Linux sequences. The matrix uses the same decoder as the live adapter.

| Public contract | Compatibility and action |
| --- | --- |
| `Screen.Input` | Adds a modifier component and an overload for explicit masks. Existing constructor calls remain valid. Update record patterns and exhaustive switches. |
| `Screen.Key` | Adds INSERT, CONTROL, CHARACTER, KEYPAD and PASTE_TEXT. Ctrl+G, Ctrl+D and Ctrl+Q now reach the root as controls. Their former cancellation and quit behaviors are defaults. EOF remains QUIT. |
| `FunctionKey` | Adds F11–F20. `input()` constructs FUNCTION with its key name. Historical `mnemonic()` values remain available for F1–F10 during migration. |
| `Root.bind` | Adds exact event bindings alongside the existing key overload. Use `mnemonic` for Alt letters. Duplicate assignments fail before installation. |
| `Command` | The label retains original markup. `displayLabel()` resolves it. Double literal tildes. A marked button invokes its command, while a linked label transfers focus. |
| `Button`, `Controls.actionBar`, `View.Canvas` | Accept separate key hints. The `shortcutKey` theme role styles the designation. Monochrome output uses attribute emphasis. See [status bars](widgets/statusbar.md) and [action bars](widgets/actions.md). |
| Generated applications | Rebuild with the matching processor. F5–F7 are available for commands. Use Alt+M/R/X for window operations. System F2 keeps its Exit role. |

The Workbench explicitly registers Alt+S/I/D for Settings, Inspector and Save. Its F4 switches collections or cycles windows and F9 opens context. The settings editor uses F8 for validation. The external scenario reader accepts `FUNCTION F8`, `CONTROL g` and `MNEMONIC s` as separate commands.

## Automated results

OpenJDK 25.0.5, Gradle 9.9.4, JLine 4.7.1 and PMD 7.31.0. The final build completed 50 tasks, including 40 executed and 10 up to date. Javadoc ran with doclint and warnings as errors. Translation validation passed for both languages. MkDocs built the documentation with strict checks. Counts come from the Gradle JUnit XML reports.

| Module | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Core | 783 | 0 | 0 |
| Terminal and examples | 1,489 | 0 | 0 |
| Graphics | 21 | 0 | 0 |
| Designer | 9 | 0 | 0 |
| Total | 2,302 | 0 | 0 |

Four Python tests for the terminal runner also passed. The Java source scan covered 353 files including 56 changed files. It found no single-line Javadoc, prohibited local `var` or consecutive blank source lines. The scan excluded literal and comment content when checking Java constructs. No remaining legacy violations of these three rules were found. PMD corrections included an unused import in Root, an unused pattern variable in Session and a redundant boolean return in Virtual. `git diff --check` passed.

During regression testing, the original window handler bypassed command observation. Removing the duplicate route restored the event. The host clipboard tests also caught an overly broad modal guard. Export now uses the current authorized selection. Independent review identified modified commands escaping window movement, conflicting status bindings, covered focus and two decoder framing defects. The tests for C1 paste and movement failed before the corrections and passed on the final run.

## Terminal results

Fedora 45, private Xvfb with authenticated TCP, XTEST via xdotool. The emulators ran with their default keyboard reporting. The probe recorded each decoded event, modifier mask, payload, action counts, menu state, focus and editor value. The PTY run used injected bytes. The GUI runs used key events through each emulator.

| Environment | TERM | Display | Result |
| --- | --- | --- | --- |
| XTerm 411 | xterm-256color | ANSI256 | 17 of 17 |
| Kitty 0.48.2 | xterm-kitty | RGB | 17 of 17 |
| Konsole 26.12.0 | xterm-256color | RGB | 17 of 17 |
| Linux PTY | xterm-256color | MONO | 18 of 18 |

Press F1 for Help, Alt+H for History, E for Export and C for CSV. The menu closes and restores the editor. F2 opens a modal. F1 inside it leaves the Help counter unchanged. Escape returns to the editor. The trial then checks Alt+S, F4, Alt+W, F9, Alt+C, F12, Ctrl+Left, Shift+Tab, Tab and lowercase a. The PTY adds bracketed `h€` and verifies the editor contains `ah€`.

The local evidence directory is `build/keyboard-w3rou708/`. Each profile has an event log. The nine PNG captures cover menus, modals and editor focus. Visual inspection confirmed the marked Export and CSV letters in `xterm-menu.png`, distinct F1 styling and editor text in `kitty-editor.png`, and the active modal in `konsole-modal.png`.

The GUI trials establish delivery through actual emulators on a virtual display. Hardware keyboard input and desktop clipboard paste remain unverified. Extended reporting, application keypad and other modifier combinations were qualified by deterministic injection. The adapter leaves Kitty keyboard enhancements and modifyOtherKeys disabled. Unbracketed pasted bytes are indistinguishable from typed input. A lone Alt key, intercepted shortcuts, ambiguous control bytes and Escape timing remain terminal limitations.

## Reproduce

From the checkout root, use JDK 25 and Python 3. For the GUI trials install Xvfb, xauth, xdpyinfo, xdotool, ImageMagick import, dbus-run-session and the selected emulators. The following Python block passes explicit HTTP and HTTPS proxy arguments when present. It builds the checkout, checks the runner and launches all profiles.

```python
import os
import subprocess
from urllib.parse import urlsplit

gradle = ["./gradlew", "--no-daemon"]
for scheme in ("http", "https"):
    proxy = urlsplit(os.getenv(scheme.upper() + "_PROXY", ""))
    if proxy.hostname and proxy.port:
        gradle.extend([f"-D{scheme}.proxyHost={proxy.hostname}",
                       f"-D{scheme}.proxyPort={proxy.port}"])
subprocess.run(gradle + ["build", "processorJavadoc"], check=True)
classpath = subprocess.check_output(
    gradle + ["-q", ":terminal:exampleClasspath"], text=True).strip()
subprocess.run(["python3", "-B", "-m", "unittest", "discover",
                "-s", "examples/src/capture", "-p", "test_keyboard.py"], check=True)
subprocess.run(["python3", "-B", "examples/src/capture/keyboard.py", classpath], check=True)
```

The runner prints its evidence directory. Append `--profiles pty` for a headless PTY-only run or select available emulators with `--profiles xterm kitty`. Use `--tcp` on a trusted network if local Unix sockets are unavailable. The qualification run used an existing Gradle cache and offline mode.

## Acceptance gate

| Criterion | Verdict | Evidence |
| --- | --- | --- |
| a. Inventory and matrix | PASS | [Gesture families and terminal profiles](keyboard.md#terminal-qualification-matrix) |
| b. Decoding | PASS | 1,298 sequence cases and four additional matrix tests |
| c. Distinct gestures | PASS | Independent function and Alt assignments, exact modifier dispatch and emulator traces |
| d. Mnemonics | PASS | Nested menus, linked labels, buttons, modal actions, focus restoration and eight palette/ASCII combinations |
| e. Presentation | PASS | Theme-aware key labels in status, command, menu, button and generic views |
| f. Isolation | PASS | Focused editor, paste, modal, popup, window operation and application routing tests |
| g. Regression | PASS | All four Gradle modules and example integration tests |
| h. Build quality | PASS | Gradle build, JUnit, PMD, Javadoc and processor Javadoc |
| i. Terminal qualification | PASS | 51 emulator events and 18 PTY events |
| j. Documentation | PASS | [Migration](keyboard.md#migration), [menus](widgets/menu.md), [commands](commands.md), [operator guide](operator.md) and executable trial |

## Changed Java sources

- `core/src/main/java/org/egothor/savrita/annotation/` `Action.java`, `MenuGroup.java`
- `core/src/main/java/org/egothor/savrita/terminal/` `FunctionKey.java`, `Screen.java`
- `core/src/main/java/org/egothor/savrita/ui/` `ActionSet.java`, `Application.java`, `Button.java`, `Command.java`, `CommandPalette.java`, `Controls.java`, `DatePicker.java`, `DocumentEditor.java`, `DocumentSurface.java`, `Editor.java`, `ErrorDisplay.java`, `FilePicker.java`, `Form.java`, `HelpBrowser.java`, `Paragraph.java`, `Root.java`, `ScrollBar.java`, `Session.java`, `Shortcuts.java`, `StatusBar.java`, `TextTable.java`, `Tree.java`, `TriStateCheck.java`, `View.java`, `Virtual.java`
- `core/src/test/java/org/egothor/savrita/consumer/` `ApplicationTest.java`, `CommandTest.java`, `ErgonomicsTest.java`, `HeadingNavigationTest.java`, `KeyboardDispatchTest.java`, `MnemonicTest.java`, `RootTest.java`, `StatusBarTest.java`, `ViewTest.java`
- `core/src/test/java/org/egothor/savrita/terminal/` `ScreenTest.java`
- `core/src/test/java/org/egothor/savrita/ui/` `AdoptionTest.java`, `BindingTransactionTest.java`
- `examples/src/capture/` `KeyboardTrial.java`
- `examples/src/main/java/org/egothor/savrita/example/` `Scenario.java`, `SearchDemo.java`, `Workbench.java`
- `examples/src/test/java/org/egothor/savrita/example/` `AutomationIT.java`, `FormProcessorTest.java`, `WorkbenchIT.java`, `WorkbenchNavigationTest.java`
- `gradle/processor/src/main/java/org/egothor/savrita/processor/` `ActionGenerator.java`
- `terminal/src/main/java/org/egothor/savrita/terminal/adapter/` `JLineBackend.java`, `KeyDecoder.java`
- `terminal/src/test/java/org/egothor/savrita/terminal/adapter/` `GraphicsTransportTest.java`, `JLineBackendTest.java`, `KeyDecoderTest.java`, `KeyboardMatrixTest.java`
