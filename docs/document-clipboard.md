# Session and system clipboards

Use the same commands in keyboard bindings, menus and status actions. The clipboard belongs to one root. It stores one plain text value of at most 65,536 UTF-16 units. Closing the root drops the value and retires the subscriptions. There is no history or persistence.

## Why the clipboards are separate

A graphical application can ask its desktop session for a clipboard. A terminal application normally sees a stream of input and a grid of output cells. The emulator may be local while the application runs on a different computer. The terminal stream alone gives Savrita neither a desktop connection nor a reliable way to discover clipboard permissions.

An editor selection identifies logical text. It can span lines outside the viewport. The emulator selects visible cells and may include a border, a gutter, soft line breaks or text from a neighbouring pane. With overlapping windows the underlying text is partly hidden. A visual selection also has no knowledge of the active modal scope. Use a Savrita selection for structured text.

| Action | Route | Effect |
| --- | --- | --- |
| Ctrl+C, Ctrl+V | Session clipboard | Copy the selection or paste into the active editable target. No desktop access. |
| Ctrl+Shift+V | Emulator paste | The emulator sends text to the focused control. The session clipboard stays independent. |
| Ctrl+Shift+C | Emulator copy | Copies screen cells if the emulator handles the shortcut. With mouse reporting, try Shift while dragging. |
| Ctrl+Alt+C | Explicit system export | With authorization, send the active logical selection to the configured provider. |
| Ctrl+Q | Quit | Request exit through the application policy, including dirty-document confirmation. |

The emulator decides which shortcuts it consumes. In some profiles Ctrl+Shift+C without a terminal selection sends the same byte as Ctrl+C. Savrita treats that byte as local Copy, even when there is nothing to copy. Ctrl+V likewise uses the session value, so editing remains portable and predictable. Ctrl+Q reserves a separate, deliberate exit gesture. A separate export command lets the user decide when text may leave the application. Automatic synchronization could disclose material to other applications or to the wrong end of an SSH connection.

## Bind the commands

Call `Root.clipboard()` after construction. The returned service supplies stable command instances. Choose otherwise unused mnemonics in your application.

```java
TextClipboard clipboard = root.clipboard();
root.mnemonic('a', clipboard.selectAll());
root.mnemonic('y', clipboard.copy());
root.mnemonic('d', clipboard.cut());
root.mnemonic('v', clipboard.paste());
Controls.Group edit = new Controls.Group("Edit", List.of(
        clipboard.selectAll(), clipboard.copy(), clipboard.cut(), clipboard.paste()));
```

In this example Alt+A selects all, Alt+Y copies, Alt+D cuts and Alt+V pastes. Ctrl+C and Ctrl+V already invoke the shared copy and paste commands in the active non-modal scope. With no selection, Ctrl+C leaves the clipboard unchanged. Ctrl+D and Ctrl+Q request exit. Existing modal barriers and window bindings still apply. Use an Edit menu or a context menu for pointer access. An open menu retains its previous editing target. Commands resolve eligibility again at invocation, including after a focus change, removal or a disabled ancestor.

## Select and edit

Drag across an ordinary field or document to select a range. Select all works on ordinary single-line and multiline fields, closed editable combos, document editors and the resident viewer page. A read-only field or viewer can copy. A fixed choice, open combo or confidential field offers none of these commands. A regular field still enforces its own limit of at most 128 units. Pasting replaces an active selection or inserts at the caret. On an editable combo, changing the text also updates the matching option.

Copy uses logical source text, including tabs and line feeds. Soft wraps, padding, markers and fallback glyphs contribute nothing. A missing selection makes copy and cut unavailable. A range containing an incomplete line, malformed UTF-16, a control character other than LF or tab, or over 65,536 units is rejected. Cut first validates the complete value and publishes it only after deletion succeeds. A refused cut or paste preserves the selection, text, history and previous clipboard. An ordinary field may show a validation warning. Pasting the identical selection into a document editor reports rejection when the editor declines the no-op.

Use **Ctrl+C** and **Ctrl+V** or **Edit → Copy in app** and **Edit → Paste in app** in Documents to transfer logical text within the session. Copy stays local. Savrita never reads the system clipboard directly. The optional export command uses the current selection independently of the session value.

For host paste, focus the editor and use the [emulator's paste shortcut](keyboard.md#escape-and-paste). With bracketed paste enabled throughout the connection, the decoder delivers up to 1,024 UTF-8 bytes as one text event. The editor applies an accepted insertion or selection replacement as one undo step. Oversized input is rejected whole. This path leaves the session clipboard untouched.

Confidential input uses the [mutable password path](widgets/password.md). Clipboard requests on confidential focus reveal neither a value nor its length.

## Copy to system clipboard

Export starts disabled. In the modern interactive Workbench, add `--host-clipboard=auto` to the [launch command](getting-started.md#explore-the-demonstration). Select ordinary text, then choose **❖ → Copy to system clipboard** or press **Ctrl+Alt+C**. Use `--host-shortcut=ctrl-alt-y` for Ctrl+Alt+Y if the first combination is intercepted. The menu shows the configured shortcut. Ctrl+Shift+C stays available to the emulator.

The system menu stays blocked during a modal dialog. The export shortcut resolves only the topmost active modal's eligible selection. In an ordinary window it uses the active content target, including the focus retained when opening the system menu. A covered window, a lower modal, a confidential field or a revoked document cannot supply text. An empty selection never falls back to the session clipboard. Export does not dismiss a dialog, edit text, move the caret or replace the internal value.

### Provider selection

| Mode | Mechanism | Evidence |
| --- | --- | --- |
| DISABLED | No external operation | Default |
| AUTO | Local provider first, authorized terminal export where appropriate | Controlled selection tests |
| WAYLAND | `wl-copy --type text/plain` | Owner verified the helper on GNOME Wayland. Savrita retest pending. |
| X11 | `xclip -selection clipboard -in` | Controlled fixture |
| MACOS | `pbcopy -pboard general` | Controlled fixture |
| WINDOWS | `clip.exe` | Controlled fixture |
| OSC52 | Write-only terminal control sequence | Controlled transport fixture |

These are provider contracts. The interactive adapter targets Linux. The fixtures do not establish physical compatibility on X11, macOS, Windows or an OSC 52 terminal.

AUTO considers OS, display, remote-session indicators and executable availability on a worker. It prefers Wayland over local X11 on Linux and the corresponding native helper on macOS or Windows. With SSH indicators it considers only authorized client-side OSC 52. It never substitutes the remote desktop clipboard. Environment variables can be missing or forwarded. Confirm the session before enabling export. Choose a specific mode to override local discovery. An unavailable provider leaves internal editing usable.

OSC 52 requires explicit permission and a compatible transport. A terminal may ignore or block writes, and a multiplexer can filter them. `TERM=xterm-256color` alone proves nothing about clipboard support. Savrita sends a single bounded UTF-8 Base64 write to the system selection, without queries or multiplexer passthrough. A transmitted sequence gives no publication acknowledgement. An uncertain result never triggers an automatic retry or a second provider.

### Limits and helper ownership

The worker checks fixed installation paths. Linux uses `/usr/bin/wl-copy` or `/usr/bin/xclip`, macOS uses `/usr/bin/pbcopy` and Windows uses the validated system directory's `System32\clip.exe`. No current-directory or PATH search occurs. The application must trust its installation and inherited environment. The helper receives fixed arguments and text only on standard input. Its output and diagnostics are discarded.

The limit is 65,536 UTF-16 units. Unix helpers receive UTF-8, up to 196,608 bytes, including whitespace and final newlines. Native export rejects a leading BOM. macOS requests `en_US.UTF-8` and rejects RTF and PostScript prefixes to keep the data plain. Windows accepts printable ASCII, tab and LF as BOM-less UTF-16LE. It rejects non-ASCII because the helper offers no explicit encoding switch. OSC 52 accepts at most 65,536 UTF-8 bytes and emits at most 87,393 bytes in one frame. Oversized input is rejected whole.

One export at a time uses the session's resources and a five-second deadline. A supervised helper task covers startup, writing and completion. Cancellation can stop the direct process. A stalled worker retains its slot until it exits. Successful clipboard owners can outlive Savrita. The session does not kill a successful helper's background owner. No clipboard contents are read back.

### Configure an application

Configure once on the owner thread before the session starts. Use the same resources and screen for configuration and execution. This example authorizes automatic native selection and leaves OSC 52 disabled.

```java
import org.egothor.savrita.data.Resources;
import org.egothor.savrita.terminal.Screen;
import org.egothor.savrita.terminal.adapter.HostClipboards;
import org.egothor.savrita.ui.HostClipboard;
import org.egothor.savrita.ui.Root;

public final class ClipboardSetup {
    public static HostClipboard enable(Root root, Resources resources, Screen.Timed screen) {
        return root.hostClipboard(resources,
                HostClipboards.provider(HostClipboards.Mode.AUTO, false, screen),
                Screen.Key.HOST_COPY);
    }
}
```

Use `Screen.Key.HOST_COPY_ALT` for the alternative. To authorize OSC 52 in AUTO, pass `true` only for a trusted terminal profile. The Workbench uses `--host-clipboard=osc52` as its explicit terminal-only option. Use `--host-clipboard=wayland` to choose Wayland directly. A disabled session needs no helper.

### Troubleshooting

If a shortcut has no effect, check the selection and try the menu outside a modal. If the menu works, check the emulator's key bindings or use the alternative. If export is unavailable, check the display, remote session and installed helper. If a sequence was transmitted, test with disposable text by pasting in another application. For an unknown outcome, check the destination before trying again.

## Host operations

The root owns one `HostClipboard`. Its `command()` is the same command used by the system menu and shortcut. `request()` returns the immediate disposition. `outcome()` reports the latest committed state. `cancel()` abandons pending work. A custom owner loop must advance the same `Resources` and update the root to adopt completion.

```java
Observation.Subscription registration = host.observe(change -> {
    status.set(change.after().name());
});
```

The signature is `Observation.Subscription observe(Consumer<HostClipboard.Change> listener)`. Each change carries `long sequence`, `Outcome before`, `Outcome after` and `Observation.Cause cause`. There is no replay or payload. Delivery follows the root's owner-thread queue. Registration and observation never initiate export. Close the subscription on its owner thread. Root closure retires listeners. A busy request returns `BUSY` without replacing the current operation. A disabled command is denied through `Root.observeCommands` before an export request.

```mermaid
stateDiagram-v2
    [*] --> Idle: configure / silent
    Idle --> Idle: no selection or forbidden or invalid / refusal
    Idle --> Idle: admission capacity exhausted / BUSY
    Idle --> Queued: snapshot admitted / QUEUED
    Queued --> Queued: duplicate request / BUSY silent
    Queued --> Running: worker observed / RUNNING
    Queued --> Idle: cancellation before worker / CANCELLED_BEFORE_DISPATCH
    Queued --> Idle: dispatched but cancelled before owner update / UNKNOWN
    Running --> Running: duplicate request / BUSY silent
    Running --> Idle: helper accepted / SUBMITTED
    Running --> Idle: terminal write completed / TRANSMITTED
    Running --> Idle: disabled unavailable or rejected / disposition
    Running --> Idle: shared provider already occupied / BUSY
    Running --> Idle: known failure / FAILED
    Running --> Idle: ambiguous effect or cancellation / UNKNOWN
    Idle --> Closed: root closes / silent
    Queued --> Closed: root closes / retire
    Running --> Closed: root closes / retire
```

Idle means no current operation. The last result remains readable. A cancelled worker may still be retiring, so another request can return `BUSY`. The provider's `prepare(String, Source.Context)` runs on a worker and returns a one-use owner action. Native helpers submit on the worker. OSC 52 stages the frame there and writes it on the active terminal owner. Scope retirement discards pending transmission. A dispatched helper may already have taken effect.

## Observe operations

On the owner thread, `TextClipboard.available()` returns an immutable `Availability(boolean copy, boolean cut, boolean paste, boolean selectAll, boolean occupied)`. The first four flags correspond to the four command predicates. Eligibility does not guarantee that the destination will accept the complete payload.

```java
Observation.Subscription registration = clipboard.observe(change -> {
    if (change.result() == TextClipboard.Result.REJECTED) {
        // Update an application status indicator.
    }
});
TextClipboard.Result outcome = clipboard.request(TextClipboard.Action.PASTE);
registration.close();
```

The public signatures are `TextClipboard.copy()`, `cut()`, `paste()` and `selectAll()`, each returning `Command`, `TextClipboard.request(TextClipboard.Action)` returning `TextClipboard.Result`, and `TextClipboard.observe(Consumer<TextClipboard.Change>)` returning `Observation.Subscription`.

The event is `Change(Action action, Result result, Availability before, Availability after, Observation.Cause cause)`. Action is null for an independent availability change. A request emits one committed disposition with its before and after flags. Repeated copy is a fresh explicit action even when the value is identical. A disabled command is denied by the command route before the clipboard receives a request. Call `request` for an explicit `UNAVAILABLE` result. There is no event on registration, predicate reads, unchanging layout or paint.

The clipboard uses [owner-scoped delivery](listeners.md#delivery-and-lifetime), without replay. Registration snapshots retain their listener order. Nested requests follow the current fan-out. A throwing observer does not prevent later delivery. Close a registration on its owner thread. Root closure releases the text and retires all listeners.

| Owner | Channel |
| --- | --- |
| Root and clipboard | `Root.observeCommands` observes routed attempts. `TextClipboard.observe` reports the actual clipboard operation or eligibility change. Direct requests bypass command routing. |
| Ordinary field, memo and editable combo | `TextChanges.observeText` reports value, caret and viewport changes. `observeValidation` reports rejected input. A selection that changes command availability also reaches the clipboard. |
| Editor and viewer | `DocumentSurface.observe` supplies the logical selection. Clipboard events omit text, position and length. |
| Confidential field | `SecretChanges.observeSecret` remains redacted. Secret typing and paste generate no clipboard event. |

## States and transitions

The clipboard starts empty. Empty and occupied describe storage independently of focus. A root close is terminal.

```mermaid
stateDiagram-v2
    [*] --> Empty : first Root.clipboard on live root / silent
    Empty --> Occupied : accepted copy or cut / APPLIED
    Occupied --> Occupied : accepted copy or cut replaces value / APPLIED
    Occupied --> Occupied : accepted paste / APPLIED
    Empty --> Empty : unavailable request / UNAVAILABLE
    Occupied --> Occupied : unavailable request / UNAVAILABLE
    Empty --> Empty : invalid copy or cut / REJECTED
    Occupied --> Occupied : invalid range or refused edit / REJECTED
    Empty --> Empty : select all on eligible field or eligible document with less than full selection / APPLIED
    Occupied --> Occupied : select all on eligible field or eligible document with less than full selection / APPLIED
    Empty --> Empty : select all on fully selected document / UNCHANGED
    Occupied --> Occupied : select all on fully selected document / UNCHANGED
    Empty --> Closed : root close / retire silently
    Occupied --> Closed : root close / retire silently
    Closed --> [*] : terminal / silent
```

Eligibility is sampled at registration and recalculated at focus, access, selection and layout changes. The observer receives only a changed flag set or a requested disposition.

```mermaid
stateDiagram-v2
    [*] --> Sampled : register / no replay
    Sampled --> Sampled : changed eligibility outside request / AVAILABILITY
    Sampled --> Sampled : admitted operation with changed flags / APPLIED
    Sampled --> Sampled : admitted operation with equal flags / APPLIED
    Sampled --> Sampled : refused eligible operation / REJECTED
    Sampled --> Sampled : select all on fully selected document / UNCHANGED
    Sampled --> Sampled : equal flags outside request or disabled command / silent
    Sampled --> Sampled : explicit unavailable request / UNAVAILABLE
    Sampled --> Retired : last subscription removed or root closed / silent
    Retired --> Sampled : register again while root live / no replay
    Retired --> [*] : root closed / silent
```
