# Keyboard and mouse input

Savrita receives a terminal character stream. The terminal emulator, remote connection and any multiplexer determine which sequences arrive. Test shortcuts through the same path operators use. The [operator guide](operator.md) lists the workbench commands.

## Follow an event

1. **Open the terminal.** The Linux JLine adapter requires UTF-8, terminal input and output, and a supported `xterm` or `xterm-256color` profile. It enters raw mode and enables bracketed paste. Mouse reporting is optional.
2. **Decode input.** A reader queues characters. The session owner decodes them into `Screen.Input` events. An incomplete sequence survives polling until its decoder deadline. Unsupported sequences can produce no event.
3. **Run a turn.** The session advances resources first. It handles `QUIT` and `RESIZE` itself. Below the view's minimum size, the session discards ordinary input. Resize before retrying. See [terminal sessions](sessions.md).
4. **Route and present.** The active scope handles the event. A modal blocks underlying input. The root checks popups, window operations and shortcuts before ordinary focus handling. It presents the resulting state.

## Keys and payloads

| Physical input | Logical event |
| --- | --- |
| Printable characters | `TEXT` with the character or Unicode surrogate pair. A space is text too. |
| Tab, Shift+Tab | `NEXT`, `PREVIOUS` |
| Enter | `ENTER` from carriage return or line feed |
| Backspace, Delete | `BACKSPACE` from BS or DEL, `DELETE` from the Delete sequence |
| Arrows | `UP`, `DOWN`, `LEFT`, `RIGHT` |
| Home, End, Page Up, Page Down | `HOME`, `END`, `PAGE_UP`, `PAGE_DOWN` |
| Escape or Ctrl+G | `ESCAPE` |
| Alt+ASCII letter | `MNEMONIC` with one lowercase letter |
| Ctrl+C, Ctrl+V | `COPY`, `PASTE` in the session clipboard |
| Ctrl+Alt+C or configured Ctrl+Alt+Y | `HOST_COPY` or `HOST_COPY_ALT` for [explicit export](document-clipboard.md#copy-to-system-clipboard) |
| Ctrl+Q, Ctrl+D, end of input | Session `QUIT` |
| Terminal resize signal | Session `RESIZE` |

F1 through F10 generate `FUNCTION` events with the command aliases below. Alt+letter generates `MNEMONIC`. Both retain command routing. Only the Alt gesture activates a linked label.

| Key | F1 | F2 | F3 | F4 | F5 | F6 | F7 | F8 | F9 | F10 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Letter | h | s | i | w | m | r | x | a | c | d |

In the modern workbench, **Alt+Y** opens the leading system menu. A modal blocks access. Navigate with arrows, activate with Enter and return with Ctrl+G. See [menu navigation](widgets/menu.md).

Window management can consume W, M, R, X and Z. An open context menu handles C as dismissal. See [window controls](widgets/window.md) for the applicable conditions.

## Bind a command and test Enter

Use the same command for the shortcut and button. For example, with an existing `root` and `review` command, register the handover shortcut.

```java
root.mnemonic('s', review);
```

Press F2 and Alt+S separately. Both should invoke Review when the active scope permits it. A plain S sends text. Use `root.bind(Screen.Key.ESCAPE, menuCommand)` for a base-screen menu. An overlay can consume Escape or close before the base binding runs.

For a window with `window.defaultButton(save)`, the root calls the focused view's `handleDefaultEnter()` first. If the view and enclosing handlers decline, the root invokes Save. A disabled default does nothing. A focused ordinary button or highlighted action takes priority. Enter and Space on Cancel activate Cancel. For a custom editor, handle default Enter explicitly if it should insert a line break.

## Escape and paste

The [clipboard guide](document-clipboard.md#why-the-clipboards-are-separate) explains terminal selection, emulator paste and logical copy. The xterm adapter accepts Escape followed by ETX for Ctrl+Alt+C, or Escape followed by byte 25 for Ctrl+Alt+Y. It also recognizes the matching CSI-u and modifyOtherKeys sequences. If the emulator intercepts a chord, use the system menu or select the alternative.

A standalone Escape produces `ESCAPE` after 150 ms by default. The four-argument `JLineBackend(ascii, palette, mouse, escapeMillis)` accepts 10–1000 ms. The delay measures the gap between characters. Incomplete key sequences expire silently. Incomplete control strings and bracketed paste lose their payload after five seconds of inactivity. The adapter discards a late suffix for up to five more seconds or until its terminator. Ctrl+G ends recovery immediately.

Escape followed quickly by a printable character can produce the same bytes as Alt+character. The adapter interprets recognized sequences within the timeout. Use **Ctrl+G** for immediate dismissal or pause before typing.

Use the emulator's paste shortcut with an ordinary editor in focus. GNOME Terminal normally uses **Ctrl+Shift+V** for paste and **Ctrl+Shift+C** for copying a terminal selection. Check the actual emulator and its key bindings. If a copy shortcut sends Ctrl+C (ETX, byte 3) to Savrita, it requests an in-app copy. For example, an emulator may send ETX when no terminal text is selected. With mouse reporting enabled, the emulator may require a modifier to select screen text. See the [session clipboard](document-clipboard.md) for in-app commands.

Bracketed paste delivers one `TEXT` event. ISO control characters become question marks, including tabs and newlines. A paste exceeding 1,024 UTF-8 bytes produces `PASTE_LIMIT` instead of partial text. The editor can impose a smaller limit. Test with 513 copies of `é` to exceed the byte limit despite the short character count. Without bracketed paste, pasted characters can arrive as individual keys.

## Enable pointer input

```java
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.adapter.JLineBackend;

var backend = new JLineBackend(false, Palette.ANSI256, true);
```

The third argument enables xterm SGR mouse reporting. The workbench equivalent is `--mouse`. The decoder converts one-based terminal positions to zero-based column and row. Presses and wheel steps outside the usable viewport are dropped. Drag and release reports can reach an existing capture there so the gesture can end safely.

Primary press produces `CLICK`, motion with the button held produces `DRAG`, and release produces `RELEASE`. Vertical scrolling produces `WHEEL_UP` or `WHEEL_DOWN`. The root routes gestures to visible targets and tracks the pressed control. For a button, press and release inside it to activate. Right clicks and unpressed motion have no application mapping.

## Diagnose missing input

| Symptom | Check |
| --- | --- |
| F3 fails but Alt+I works | Check whether the emulator intercepts F3 or emits an unsupported sequence. Try the application menu. |
| Arrows fail in one terminal | Compare normal cursor mode with application cursor mode. The decoder accepts CSI A–D for arrows. |
| Paste triggers commands | Check bracketed paste support across the connection. Retry with a short single-line value. |
| Mouse selects terminal text | Check the backend flag and SGR support. Try keyboard navigation to isolate the pointer path. |
| A shortcut works in a test but fails interactively | [Automation](automation.md) injects logical events directly. Repeat on a pseudo-terminal to exercise decoding, resize and terminal restoration. |

## Semantic observation

Use [typed observations](listeners.md) for focus, selection and invocation outcomes. They cannot intercept input. Use `Node.onInput(Predicate<Screen.Input>)` or `View.handle` for existing input handling.

## States, listeners and transitions

Observe accepted routing and resulting focus. Input handlers remain the only interception path. Direct command calls and a rejected key that never attempts a command produce no root activation.

**Registration** `Root.observeCommands`, `Root.observeFocus`. See the exact signatures, event fields and Java examples in [Commands and action bars](listeners-commands.md#commands-and-action-bars), [Root focus, exposure and windows](listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Ready --> Ready : routed invocation returns / Activation COMPLETED
    Ready --> Ready : command throws / Activation FAILED
    Blocked --> Blocked : routed invocation rejects / Activation DENIED
    Blocked --> Blocked : disabled menu leaf ignored / no invocation
```

```mermaid
stateDiagram-v2
    Other --> Focused : focus eligible target or traverse / FocusChange if target differs
    Focused --> Other : move or restore focus / FocusChange if target differs
```
