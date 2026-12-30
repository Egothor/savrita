# Automate a terminal interface

Test keyboard behavior and rendering without a physical terminal. `Automation` uses the session's input and presentation loop, a memory screen and explicit test actions. Send events on the thread that created the driver. Inspect the result after each step.

Try the [Counter test](getting-started.md#run-your-first-counter-test) to exercise commands, validation and cancellation.

## Start a driver

Import `org.egothor.savrita.ui.Automation`, `org.egothor.savrita.terminal.Screen` and `org.egothor.savrita.render.Palette`. Build a fresh `Session.View` for each test. The constructor immediately updates layout, paints and presents the initial frame.

```java
var profile = new Screen.Profile(60, 16, false, Palette.RGB, true);
try (var driver = new Automation(profile, new Handover().view())) {
    String initial = driver.screenshot();
}
```

The two-argument constructor uses internal capture and no resource controller. The profile specifies usable columns, rows, ASCII mode, palette and mouse support. The four-argument profile in the check below defaults to keyboard only. For a physical terminal of 120 × 50, use 119 × 50 here to match the adapter's reserved last column.

![Initial handover screen with Team focused and no accepted name](assets/screens/automation/initial.webp)

Use the four-argument driver constructor for a data-driven view or an explicit capture policy. Pass the same `Resources` controller that owns the view's reads and posts. Pass `null` for a local view.

```java
try (var driver = new Automation(profile, null, new Handover().view(),
                                 Automation.Capture.DISABLED)) {
    driver.send(new Screen.Input(Screen.Key.NEXT));
}
```

A null profile, view or permission raises `NullPointerException`. Validate the arguments before transferring ownership. If initial presentation fails, the driver attempts cleanup and propagates the failure. Keep the driver in a try-with-resources block.

## Select a live node

Use the owner-thread driver with a `Root`, outside callbacks. `selectCurrent(String id)` pins the active tree, including the base when it owns input. `select(Root.Window window, String id)` pins a particular live window without raising it. Both return an opaque `Automation.Selector`. Keep it within this driver. A local ID is a nonblank string of 1–128 UTF-16 units. Use safe application identifiers. The driver reports fixed status names and flags without echoing IDs.

A root rejects duplicate IDs within a tree at construction or replacement. Two windows may reuse an ID. The selector pins the attachment generation at lookup. A missing selection stays missing. Reacquire after replacement, removal, window closure or workspace restoration. For a durable application key, resolve the application's current window handle first. The [workspace](widgets/workspace.md) is optional. Never persist runtime identities.

`inspect(Selector)` returns `Automation.State` with `status()`, `exists()`, `visible()`, `partial()`, `enabled()`, `focused()` and `eligible()`. It reads the presented layout and traversal without running a turn. Existence refers to the selected generation in the permitted scope. Visibility requires some exposed content. Partial exposure includes clipping or coverage. Enabled includes ancestry and presented control availability. Eligibility means READY, an exposed, enabled leaf in focus traversal. It does not guarantee a button route or command success.

| Status | Meaning |
| --- | --- |
| READY | Eligible for a route check |
| MISSING, RETIRED, REPLACED | Absent at lookup, removed, or a different generation now occupies the ID |
| WRONG_SCOPE, BLOCKED | Another modeless scope owns input, or a modal, popup, window operation or exit prevents the request |
| STALE | Pending presentation or changed route. Inspect again after a tick |
| HIDDEN, COVERED | No projected content or all projected cells covered |
| DISABLED, NONINTERACTIVE | Unavailable or outside supported traversal |

Unresolved, blocked or stale inspections return false flags. A null argument raises `NullPointerException`. Invalid IDs, foreign selectors and foreign or retired window handles raise `IllegalArgumentException`. A closed driver, wrong thread, non-Root view or observer callback raises `IllegalStateException`.

## Send scoped input

`next(Selector)` sends one NEXT from the focused anchor. Inspect the destination separately. `activate(Selector)` sends one Space to a focused [button](widgets/button.md), preserving window default Enter behavior. `click(Selector)` requires mouse support and sends a primary press and release on a currently exposed button face. The driver checks actual hit precedence, including layers, frames, tracks and leaves. It refuses to focus a new button inside a scroll region where focus could move the viewport. Navigate explicitly first.

Each action returns `Automation.Status`. SENT means dispatch completed. Verify the actual command effect in your model or a [typed command observation](listeners-commands.md). NOT_FOCUSED requires ordinary navigation. UNSUPPORTED indicates a missing route or profile capability. NO_HIT means no safe button cell. A pending pointer gesture blocks another action. No action selects another window, closes a modal for you, or retries a failed route. The pump advances resources and rechecks scope, generation, eligibility and the exact route before each event. A refused release cancels only the original capture. An accepted press may already have produced ordinary focus and press observations.

### Reproduce a Counter failure

The following methods run inside the canonical starter's `demo.CounterTest`. They use its existing JUnit assertions, generated application, model and imports. Run the test with the [starter build](getting-started.md#run-your-first-counter-test). The two profiles move the same button to different positions. A third run repeats the first profile. The test checks command identity, observed completions and the model at each validation, commit and cancellation boundary.

```java
@Test
void repeatsSemanticScenarioAcrossProfiles() {
    Screen.Profile wide = new Screen.Profile(80, 24, false, Palette.RGB, true);
    Screen.Profile narrow = new Screen.Profile(56, 16, true, Palette.MONO, true);
    List<String> expected = List.of("add", "add", "invalid", "commit", "cancel");
    assertEquals(expected, scenario(wide));
    assertEquals(expected, scenario(narrow));
    assertEquals(expected, scenario(wide));
}

private List<String> scenario(Screen.Profile profile) {
    Counter counter = new Counter();
    List<String> events = new ArrayList<>();
    try (Application app = CounterApplication.create(counter);
         Automation ui = new Automation(profile, app.root())) {
        Command add = app.actions().command("add");
        app.root().own(app.root().observeCommands(event -> {
            if (event.commandId().equals("add") && event.result() == Observation.Result.COMPLETED) {
                events.add(event.commandId());
            }
        }));
        Automation.Selector button = ui.selectCurrent("button");
        assertTrue(ui.inspect(button).focused(), "button focus");
        assertEquals(Automation.Status.SENT, ui.activate(button));
        assertEquals(1, counter.count());
        assertEquals(1, counter.completed());
        ui.resize(profile.columns() - 4, profile.rows() - 2);
        app.root().activeWindow().orElseThrow().place(new Rect(profile.columns() / 3, 3, 20, 5));
        ui.tick();
        assertTrue(ui.inspect(button).visible(), "button after resize");
        assertEquals(Automation.Status.SENT, ui.click(button));
        assertSame(add, app.actions().command("add"));
        assertEquals(2, counter.count());
        assertEquals(2, counter.completed());

        ui.send(FunctionKey.F9.input());
        Automation.Selector name = ui.selectCurrent("name");
        assertEquals(Automation.Status.WRONG_SCOPE, ui.click(button));
        assertTrue(ui.inspect(name).focused(), "name focus");
        assertEquals(Automation.Status.SENT, ui.next(name));
        assertFalse(ui.inspect(name).focused(), "next field");
        ui.send(new Screen.Input(Screen.Key.PREVIOUS));
        assertTrue(ui.inspect(name).focused(), "previous field");
        ui.send(new Screen.Input(Screen.Key.HOME));
        ui.send(new Screen.Input(Screen.Key.DELETE));
        ui.send(FunctionKey.F8.input());
        assertTrue(ui.inspect(name).focused(), "validation retains focus");
        assertEquals("A", counter.name(), "validation preserves model");
        events.add("invalid");
        ui.send(new Screen.Input(Screen.Key.TEXT, "Books"));
        ui.send(FunctionKey.F8.input());
        ui.send(new Screen.Input(Screen.Key.ENTER));
        assertEquals("Books", counter.name(), "commit");
        events.add("commit");
        ui.send(FunctionKey.F9.input());
        Automation.Selector draft = ui.selectCurrent("name");
        assertTrue(ui.inspect(draft).focused());
        ui.send(new Screen.Input(Screen.Key.TEXT, "X"));
        ui.send(new Screen.Input(Screen.Key.ESCAPE));
        assertEquals("Books", counter.name(), "cancel");
        assertTrue(ui.inspect(button).focused());
        assertEquals(Automation.Status.RETIRED, ui.inspect(draft).status());
        assertTrue(ui.settle(0), "local session did not settle");
        events.add("cancel");
        return List.copyOf(events);
    }
}
```

For a bug report, give the candidate version, initial profile, resize, safe window and node aliases, ordered steps, first differing status or flag and expected model effect. For example, report step 2 after resizing 56 × 16 to 52 × 14 in ASCII MONO with mouse, button expected SENT and count 2, actual NO_HIT and count 1. Include only synthetic fixtures. A keyboard action takes one turn and a click takes at most two. Bound the script itself and use `settle(0)` for a single poll or a timeout up to 10,000 ms for data work. A false result means timeout or interruption. Use the existing capture policy for synthetic SVGs. A [password](widgets/password.md) is masked but its length can be visible. Clear caller-owned arrays after `sendSecret`. Selection exposes no text, model values, clipboard or secret readback. The external adapter keeps its existing narrower interface. Headless results establish synthetic input behavior. Check terminal decoding and physical behavior separately.

## Exercise a form without a TTY

Use the [handover application](handover.md). Save this companion as `src/main/java/demo/HandoverCheck.java`. It checks validation, cancellation, confirmation and resize behavior. A failure throws an assertion error and produces a nonzero process exit.

```java
package demo;

import java.io.StringReader;
import javax.xml.parsers.DocumentBuilderFactory;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.Screen.Input;
import org.egothor.savrita.terminal.Screen.Key;
import org.egothor.savrita.ui.Automation;
import org.xml.sax.InputSource;

public final class HandoverCheck {
    private static String text(Automation driver) throws Exception {
        var parser = DocumentBuilderFactory.newInstance().newDocumentBuilder();
        var svg = parser.parse(new InputSource(new StringReader(driver.screenshot())));
        return svg.getDocumentElement().getTextContent();
    }

    private static void expect(Automation driver, String expected) throws Exception {
        if (!text(driver).contains(expected)) {
            throw new AssertionError("Missing screen text: " + expected);
        }
    }

    public static void main(String[] args) throws Exception {
        var profile = new Screen.Profile(60, 16, false, org.egothor.savrita.render.Palette.RGB);
        try (var driver = new Automation(profile, new Handover().view())) {
            driver.send(new Input(Key.MNEMONIC, "s"));
            expect(driver, "Enter1to24characters");
            driver.send(new Input(Key.TEXT, "Operations"));
            driver.send(new Input(Key.NEXT));
            driver.send(new Input(Key.ENTER));
            expect(driver, "AcceptOperations?");
            driver.send(new Input(Key.ESCAPE));
            expect(driver, "Nohandoveryet");
            driver.send(new Input(Key.MNEMONIC, "s"));
            driver.send(new Input(Key.ENTER));
            expect(driver, "Accepted:Operations");
            driver.resize(72, 18);
            expect(driver, "Accepted:Operations");
        }
    }
}
```

From the handover project, compile both classes and run the check.

```sh
gradle classes
java -cp 'build/classes/java/main:libs/*' demo.HandoverCheck
```

This example parses SVG produced by its own driver. The renderer writes separate text elements and represents blank cells as rectangles. The text assertions therefore omit spaces. For a test sensitive to position, inspect each text element's coordinates. The SVG uses a 9 × 18 unit grid and the text baseline lies 14 units below the top of each row. Avoid comparing a whole screenshot byte for byte when clocks, animation phases or record data vary.

## Send keyboard and text input

`send(Input)` advances resources, dispatches one event to the active scope and presents the result. It returns void. A valid event may have no effect when a command is disabled, another dialog owns focus or the viewport is too small. Assert a visible effect or an application state change.

Use the imports from `HandoverCheck` and start a fresh driver with the mouse-capable profile above. The following steps form a single sequence. Capture a frame between calls to see each transition.

### Invoke a mnemonic and inspect validation

```java
driver.send(new Input(Key.MNEMONIC, "s"));
expect(driver, "Enter1to24characters");
```

The mnemonic runs Review even while Team has focus. An empty field produces an inline validation message. Use exactly one lowercase ASCII letter. The application determines its binding.

![Empty Team field with the validation message](assets/screens/automation/validation.webp)

### Enter text and move focus

```java
driver.send(new Input(Key.TEXT, "Operations"));
expect(driver, "Operations");
driver.send(new Input(Key.NEXT));
```

Text goes to the active editor as a single event. The input limit is 1,024 UTF-16 units. The editor applies its own restrictions. Use `NEXT` for Tab and `PREVIOUS` for Shift+Tab. Check the focus style before activating a command.

![Team contains Operations after the text event](assets/screens/automation/text.webp)

![Review receives focus after NEXT](assets/screens/automation/focus.webp)

### Send a pointer gesture

Coordinates are absolute zero-based cells, with column first. The Review button occupies the cell at column 4, row 4 in this layout. A press alone leaves the button pressed. Release inside the button to invoke Review.

```java
driver.send(new Input(Key.CLICK, 4, 4));
String pressedFrame = driver.screenshot();
driver.send(new Input(Key.RELEASE, 4, 4));
expect(driver, "AcceptOperations?");
```

![Review pressed at column 4, row 4](assets/screens/automation/click.webp)

![Confirmation dialog after release inside Review](assets/screens/automation/release.webp)

For a drag test, start with a fresh view and a primary press. Send one or more `DRAG` events before release. Inspect the result at the destination. For a scrolling control, use `WHEEL_DOWN` or `WHEEL_UP` over the control without a press.

```java
driver.send(new Input(Key.CLICK, 4, 4));
driver.send(new Input(Key.DRAG, 8, 4));
driver.send(new Input(Key.RELEASE, 8, 4));
```

The driver rejects pointer events when mouse support is off or the coordinates fall outside the viewport. A drag or release requires a preceding press. A different event or a resize clears the press sequence. Capture between events with `screenshot()` to preserve the sequence.

### Cancel and confirm

```java
driver.send(new Input(Key.ESCAPE));
expect(driver, "Nohandoveryet");
driver.send(new Input(Key.MNEMONIC, "s"));
expect(driver, "AcceptOperations?");
driver.send(new Input(Key.ENTER));
expect(driver, "Accepted:Operations");
```

Escape dismisses the modal. Check the previous status before reopening it. Enter activates the default confirmation command. Check the accepted value after the dialog closes.

![The editor retains Operations after cancellation](assets/screens/automation/cancel.webp)

![The confirmation dialog reopened with the mnemonic](assets/screens/automation/confirm.webp)

![The accepted team appears in the status row](assets/screens/automation/accepted.webp)

### Exercise other input paths

| Event | Example test |
| --- | --- |
| `LEFT`, `RIGHT`, `HOME`, `END` | Place the caret at the start of a field and insert a prefix. |
| `BACKSPACE`, `DELETE` | Remove the character before or at the caret and compare the remaining value. |
| `UP`, `DOWN`, `PAGE_UP`, `PAGE_DOWN` | Navigate a collection, then use `ENTER` and check its selected key. |
| `COPY`, `PASTE` | Copy the active selection and paste from the root’s session clipboard. |
| `HOST_COPY`, `HOST_COPY_ALT` | Invoke the configured export shortcut on an explicitly enabled root. Use a controlled provider for simulated sessions. |
| `PASTE_LIMIT` | Deliver the oversized-paste notification directly. Test actual byte limits with the terminal adapter. |
| `QUIT` | End the session. Capture the final frame first. |

Construct keys without payloads using `new Input(Key.HOME)` and the corresponding key constant. A null event, key or text raises `NullPointerException`. Invalid payloads or unsupported gestures raise `IllegalArgumentException`. For geometry changes use `resize` instead of sending `Key.RESIZE`.

## Resize the viewport

```java
driver.resize(72, 18);
expect(driver, "Accepted:Operations");
```

The driver retains the palette, character mode and mouse capability. It dispatches the session resize event, recomputes layout and presents the new frame. The method returns void. Both dimensions must be positive and their product must fit within 65,536 cells. Invalid dimensions raise `IllegalArgumentException` before the profile changes.

![The enlarged viewport retains the accepted team](assets/screens/automation/resized.webp)

To test the handover minimum, resize to 43 × 13 and send a text event. Restore 44 × 13 and verify the editor still contains the original value. The session withholds ordinary input below the view's minimum.

## Advance asynchronous work

Use a fresh controller and a view that displays the current read state. In this example the label reads `read.snapshot().state().name()`. Use the same controller for the read and driver. Import `Resources` and `Source` from `org.egothor.savrita.data` and `CompletableFuture` from `java.util.concurrent`.

Add these imports to `HandoverCheck` and use the following setup in a separate check. Put both steps below inside the driver's scope. The input field supplies a focus target for the root.

```java
import java.util.concurrent.CompletableFuture;
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.data.Source;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;
```

```java
var profile = new Screen.Profile(48, 6, false, Palette.RGB);
try (var resources = new Resources("test")) {
    Resources.Read<String, String> read = resources.resource();
    var status = Controls.text(() -> read.snapshot().state().name());
    var content = Node.rows("screen", Node.leaf("state", status),
                            Node.leaf("editor", Controls.input("Team")));
    var root = new Root(content, "editor", 20, 4,
                        new Theme("split { separation: none }"));
    try (var driver = new Automation(profile, resources, root, Automation.Capture.INTERNAL)) {
        expect(driver, "IDLE");
    }
}
```

### Advance a single turn

```java
if (!resources.post(() -> read.bind("probe", "Local OK"))) {
    throw new AssertionError("Post rejected");
}
expect(driver, "IDLE");
driver.tick();
expect(driver, "READY");
```

Posting queues a callback. The first capture still shows the previous state. `tick()` advances one bounded turn without input and presents any resulting change. It returns void. Use it to expose intermediate states or observe a deterministic update. A single tick need not drain a busy queue.

![The read remains idle while the callback is queued](assets/screens/automation/posted.webp)

![One tick publishes the bound value and shows READY](assets/screens/automation/tick.webp)

### Wait for a controlled read

```java
var result = new CompletableFuture<String>();
if (!resources.post(() -> read.load("next", (query, context) -> Source.Work.direct(result)))) {
    throw new AssertionError("Load rejected");
}
driver.tick();
expect(driver, "LOADING");
result.complete("Local OK");
if (!driver.settle(2000)) {
    throw new AssertionError("Work remains after two seconds");
}
expect(driver, "READY");
```

![A pending read shows LOADING](assets/screens/automation/loading.webp)

![The completed read shows READY after settling](assets/screens/automation/settle.webp)

Post the load so the resource revision changes during the turn. The session then invalidates the root and repaints the label. If you call `read.load` directly between turns, call `root.invalidate()` before checking the loading frame.

`settle(timeoutMillis)` performs at least one tick. It returns true when active requests, pending requests and queued posts are all empty. A local driver returns true after its first tick. With work outstanding it returns false on timeout or interruption. Use zero for a single-turn check. Values outside 0–10,000 raise `IllegalArgumentException`.

A false result leaves the driver available. Inspect the pending work or complete a controlled future before trying again. A true result establishes quiescence. Check the read state and value separately because failures can also drain the queue. Periodic timers can still run. Call settle from the scenario owner outside callbacks. See [source contracts](data/sources.md) for the distinction between result and termination.

## Capture the current frame

`screenshot()` returns a standalone SVG string with effective colors and styles. It checks presentation and can repaint an invalidated view. It does not dispatch input or advance queued resource work. Parse the result from a trusted driver as shown above. A screenshot records what the renderer composed. To test the actual font, terminal escape sequences and color support, run a separate integration test with a terminal.

| Policy | Driver capture | External endpoint capture |
| --- | --- | --- |
| `DISABLED` | Denied | Denied |
| `INTERNAL` | Permitted | Denied |
| `EXTERNAL` | Permitted | Permitted |

The two-argument constructor selects internal capture. A denied request throws `SecurityException` and leaves the driver available. Avoid storing screenshots of sensitive sessions. A masked control can still reveal the length of its input.

## Give an adapter access

`external()` returns an `Automation.External` endpoint for a trusted adapter. It shares the session, viewport and owner thread. The endpoint exposes neither the view nor raw frame data. Its capture policy cannot change. Even with capture disabled, the adapter can submit actions and quit the session.

```java
try (var driver = new Automation(profile, null, new Handover().view(),
                                 Automation.Capture.EXTERNAL)) {
    Automation.External endpoint = driver.external();
    endpoint.send(new Input(Key.TEXT, "Operations"));
    endpoint.resize(72, 18);
    endpoint.tick();
    if (!endpoint.settle(0)) {
        throw new AssertionError("Unexpected pending work");
    }
    String svg = endpoint.screenshot();
    endpoint.send(new Input(Key.QUIT));
}
```

| Endpoint method | Result |
| --- | --- |
| `send(input)` | Void. Same validation and dispatch as the driver. Quit closes the entire session. |
| `resize(columns, rows)` | Void. Changes the shared viewport and clears the pointer press. |
| `tick()` | Void. Advances one turn. |
| `settle(timeoutMillis)` | Boolean. Same bounds and completion checks as the driver. |
| `screenshot()` | SVG with `EXTERNAL` permission. Otherwise throws `SecurityException`. |

Use the endpoint on the creating thread. If a reader runs on another thread, transfer the parsed command to the owner for execution. The endpoint has no independent close operation.

## Close and handle failures

Call `close()` on the owner thread or leave the try-with-resources block. A quit event also closes the driver. The view closes first, then the optional controller and finally the memory screen. Cleanup runs once. Repeated closure is harmless. A cleanup exception can propagate with later failures attached as suppressed exceptions.

Using a live driver from another thread or using a closed driver or endpoint raises `IllegalStateException`. A rejected argument or denied capture leaves a live driver available. By contrast, a failure during a turn or presentation triggers cleanup. The driver logs the failure, propagates runtime exceptions and errors, and wraps I/O failures in `UncheckedIOException`. Inspect suppressed cleanup failures and create a fresh session before continuing.

## Run the workbench protocol

The example reads commands from standard input and writes responses to standard output. The virtual screen starts at 100 × 25 usable cells with mouse support. Run from the Savrita project directory. Keep [diagnostics](logging.md) in a separate file.

```sh
CP=$(./gradlew -q :terminal:exampleClasspath)
printf '%s\n' 'WAIT 2000' ENTER SNAP QUIT |
  java -cp "$CP" org.egothor.savrita.example.Example --automation --capture=external --rgb
```

Expect `OK` for the wait if data work drains, `OK` for the selection event and a single line of SVG. If the wait returns `TIMEOUT`, the remaining commands still run. For a dependent test, send one request at a time and check each response before proceeding. Use `--http` to exercise the loopback fixture.

### Exchange commands and responses

Send UTF-8 lines terminated by LF. Command names are case-sensitive. Use one space between arguments. The reader accepts up to 1,056 UTF-16 units per line, including the command. An oversized line is consumed and rejected. The text payload has a separate limit of 1,024 UTF-16 units.

| Request | Response and use |
| --- | --- |
| `WAIT 2000` | `OK` after quiescence or `TIMEOUT` while work remains. Use 0–10,000 milliseconds. |
| `TICK` | `OK` after one turn. Use it to advance posted work without changing focus. |
| `SNAP` | Standalone SVG on one line with external capture, otherwise `DENIED`. |
| `RESIZE 119 50` | `OK` after changing the virtual viewport to match a 120 × 50 physical terminal. |
| `TEXT Operations` | `OK` after sending the entire nonempty remainder of the line to the active scope. |
| `MNEMONIC i` | `OK` after sending the inspector shortcut. Use one lowercase ASCII letter. |
| `NEXT`, `PREVIOUS`, `ENTER`, `ESCAPE` | `OK` after the named key. Use these to traverse, activate or dismiss. |
| `UP`, `DOWN`, `LEFT`, `RIGHT`, `HOME`, `END`, `PAGE_UP`, `PAGE_DOWN` | `OK` after navigation. Inspect the new position with `SNAP`. |
| `BACKSPACE`, `DELETE`, `COPY`, `PASTE`, `PASTE_LIMIT` | `OK` after dispatching the editing or paste-limit event. |
| `CLICK 7 3`, `DRAG 8 3`, `RELEASE 8 3` | One `OK` per valid event. Choose cells from the current layout. |
| `WHEEL_UP 5 10`, `WHEEL_DOWN 5 10` | `OK` after a wheel event at the specified cell. |
| `QUIT` or end of input | Close the session without a reply. Read the process exit status. |

An `OK` acknowledges dispatch. For example, a disabled command can still produce `OK`. Check the resulting screen for the expected application state. Unknown keys, bad arguments and unsupported gestures return `INVALID` while the driver remains usable. A failed callback can instead terminate the process. Check standard error and the log if the response stream ends early. The workbench exits with status 0 on normal completion, 1 on startup or session failure and 2 for invalid launch options.

### Test rejection and recovery

Omit the capture option to select the default internal policy. This sequence tests authorization, pointer validation, geometry validation and recovery in one session.

```sh
printf '%s\n' SNAP 'RELEASE 4 4' 'RESIZE 0 25' 'WAIT 10001' TICK QUIT |
  java -cp "$CP" org.egothor.savrita.example.Example --automation
```

Expect the following lines. The final acknowledgment demonstrates that the driver remains usable.

```text
DENIED
INVALID
INVALID
INVALID
OK
```

Use a physical terminal or a pseudo-terminal to test raw mode, decoded escape sequences, resize signals and restoration. See the [operator guide](operator.md) for a manual workflow and the [administrator guide](admin.md) for terminal recovery.

## Generate the documentation captures

From the repository root, use Java 25, Python 3, the Gradle wrapper, librsvg's `rsvg-convert`, WebP's `cwebp`, FFmpeg and a monospace font with the required Unicode glyphs. Run the following command after installing these tools.

```sh
python3 examples/src/capture/render.py
```

For a populated local Gradle cache, append `-g /path/to/gradle-cache --offline`. The script builds `:terminal:exampleClasspath`, compiles the examples from the guides and drives the real workbench with local fixtures. It recreates `build/doc-frames/` and replaces the screenshots under `docs/assets/screens/` after generation succeeds. The existing screenshots use lossless WebP. The moving example uses a 20-frame animated PNG.

The workbench uses a fixed UTC clock at 09:30 on 29 December 2026. Its screenshot path paints a settled root into a fresh frame and calls the same SVG exporter as `Automation.screenshot()`. This keeps the static animation phase fixed. The animation fixture advances the spinner every 100 ms and the wave every 160 ms using explicit steps. The other guides use the automation driver, including a deliberate pending read for the loading example.

The gallery uses a 100 × 25 screen. Its 64 × 18 windows and individual samples are located by window bounds and section headings. Numeric suffixes preserve the original asset names. The manifest records actual scroll positions, profile, crop geometry, source and image digests. The generated SVGs and PNGs stay in `build/doc-frames/`. Compare `docs/assets/screens/manifest.json` across runs with the same renderer, font and encoder versions. Check each crop against the full frame for focus, selection, clipping and contrast. Use synthetic values throughout and check that masks and diagnostics expose no confidential data.

After generation, run the smoke checks from the same directory.

```sh
python3 -B -m unittest discover -s examples/src/capture
```

The checks compare the manifest against the files, reject out-of-bounds crops and inspect selected cell text within the exported rectangles.
