# Terminal sessions

A session owns the input loop, the screen lease and presentation. Create the view on the thread that will run the session. Transfer the view and screen together. Use a resource controller when the screen must update while the user is idle.

## Choose a session

| Call | Use it for | Ownership on exit |
| --- | --- | --- |
| `Session.run(screen, form)` | A single input field and action | Screen |
| `Session.run(screen, view)` | A local root or another `Session.View` | View, then screen |
| `Session.run(timedScreen, resources, view)` | A root with reads, writes or posted updates | View, resources, then screen |
| `new Automation(profile, resources, view, permission)` | In-memory interaction | View, optional resources, then virtual screen |

The interactive overloads block until quit or failure. Application routes user quit through its policy. A low-level Session retains direct quit. EOF and terminal failure close the session without waiting for a decision. A focused confidential field requires Screen.Confidential before the next read. The driver in [automation](automation.md) presents the first frame during construction and then waits for explicit operations.

```java
try (Resources resources = new Resources("operator")) {
    try (Root root = buildRoot(resources)) {
        Session.run(new JLineBackend(false, Palette.ANSI256).open(), resources, root);
    }
}
```

Here `buildRoot` is the application's factory. It must use the supplied controller throughout the tree. The outer scopes protect startup failures. The controller and root tolerate repeated closure. The terminal lease belongs to the session after transfer.

## Follow one turn

```mermaid
flowchart TD
    Start[Read the screen profile] --> Present[Update layout and paint]
    Present --> Emit[Write changed runs and flush]
    Emit --> ExitCheck{Root requested exit?}
    ExitCheck -->|Yes| Close
    ExitCheck -->|No| Wait[Wait for input, a wake-up or a deadline]
    Wait --> Advance[Advance resources on the owner thread]
    Advance --> Event{Input kind}
    Event -->|Quit| Close[Close view, resources and screen]
    Event -->|Resize| Start
    Event -->|Other key or pointer| Handle[Dispatch to the active scope]
    Handle --> Present
    Event -->|No event| Check{Redraw due?}
    Check -->|Yes| Present
    Check -->|No| ExitCheck
```

The renderer keeps the last successfully presented frame. Unchanged runs need no output. A resize or failed write invalidates that baseline. A custom transport should preserve the screen profile until it reports a resize.

A wakeable screen can wait indefinitely when no work is pending. A posted update wakes the session. A timed screen without wake-up support uses bounded polling for data work. A pending redraw takes priority over an idle wait. Keep measurement, painting, command predicates and UI callbacks short.

## Choose a terminal profile

For optional image output, check [Graphics installation and terminal compatibility](graphics.md#terminal-compatibility) before selecting a protocol. The ordinary session retains a character representation.

The JLine adapter uses the Linux `exec` provider. It checks system input and output, accepts `xterm` or `xterm-256color` and verifies the required full-screen capabilities. It enters raw mode, switches to the alternate screen, hides the cursor and enables bracketed paste. Normal release resets the terminal modes, restores the cursor and closes the lease.

Qualification covered Linux PTYs with `xterm-256color` and a UTF-8 locale. Other operating systems remain unverified. Use a monospaced font that renders the selected symbols at their expected cell widths. Check box drawing, wide characters and Braille in the actual emulator. Select ASCII glyphs if the font lacks coverage. Color depth and glyph repertoire are independent.

The terminal advertises its physical dimensions. Savrita reserves the last column to prevent wrap. A 100 × 25 physical terminal provides 99 × 25 usable cells. Profiles require positive dimensions and at most 65,536 usable cells. A root can declare a larger minimum than the current allocation. In that case the session waits for resize or quit rather than passing ordinary input to the view.

```java
JLineBackend keyboard = new JLineBackend(true);
JLineBackend color = new JLineBackend(false, Palette.ANSI256);
JLineBackend pointer = new JLineBackend(false, Palette.RGB, true);
```

Select the palette explicitly. Use the third argument only with a terminal and intermediaries that support xterm SGR mouse reporting. See [themes and profiles](themes.md) for visual comparisons.

## Route input

See [keyboard and mouse input](keyboard.md) for the physical key mappings, paste limits, pointer gestures and diagnostic steps.

| Input | Meaning |
| --- | --- |
| Tab, Shift+Tab | Traverse eligible controls. |
| Enter | Activate a control or invoke the current window's default command. |
| Ctrl+G | Send the logical Escape event. The workbench uses it to dismiss overlays or open its menu. |
| Ctrl+C, Ctrl+V | Copy and paste through the active root’s session clipboard. |
| Ctrl+Alt+C or Ctrl+Alt+Y | [Optional host export](document-clipboard.md#copy-to-system-clipboard) when configured. |
| Ctrl+Q, Ctrl+D | Request session exit. |
| Arrow keys, Home, End, Page Up, Page Down | Navigate within the focused control or its enclosing regions. |
| Alt+letter | Dispatch a mnemonic. A function key creates the corresponding mnemonic event. |
| Primary press, drag, release and wheel | Interact with controls in a mouse-capable profile. |

Standalone Escape resolves after the [keyboard timeout](keyboard.md#escape-and-paste). Ctrl+G dismisses immediately. Bracketed paste produces a text event. ISO control characters become question marks. A paste exceeding 1,024 UTF-8 bytes produces `PASTE_LIMIT`. The control's own length and line-break rules still apply.

| Key | Mnemonic | Key | Mnemonic | Key | Mnemonic |
| --- | --- | --- | --- | --- | --- |
| F2 | S | F3 | I | F4 | W |
| F5 | M | F6 | R | F7 | X |
| F8 | A | F9 | C | F10 | D |

The letter identifies an event. Bind a command with `root.mnemonic('s', command)` or use [Shortcuts](widgets/actions.md). M, R and X are reserved for window operations. With multiple trees open, W cycles windows before a direct `root.mnemonic('w', command)` binding. In a modeless window an explicit W shortcut installed by `Shortcuts.bind(root)` takes precedence over cycling. A modal scope restricts access to underlying commands.

## Diagnose an exit

A transport error or an uncaught callback exception exits the session. The session attempts cleanup and logs the last phase. Inspect the original exception and any suppressed cleanup failures. The [logging guide](logging.md) describes the records. A process killed without running cleanup cannot guarantee terminal restoration.
