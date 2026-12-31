# Keyboard and mouse input

Savrita receives a terminal character stream. The terminal emulator, remote connection and any multiplexer determine which sequences arrive. Test shortcuts through the same path operators use. The [operator guide](operator.md) lists the workbench commands.

## Follow an event

1. **Open the terminal.** The Linux JLine adapter requires UTF-8, terminal input and output, and a supported `TERM` value (`xterm`, `xterm-256color`, `xterm-kitty` or `konsole`). It enters raw mode and enables bracketed paste. Mouse reporting is optional.
2. **Decode input.** A reader queues characters. The session owner decodes them into `Screen.Input` events. An incomplete sequence survives polling until its decoder deadline. Unsupported sequences can produce no event.
3. **Run a turn.** The session advances resources first. It handles `QUIT` and `RESIZE` itself. Below the view's minimum size, the session discards ordinary input. Resize before retrying. See [terminal sessions](sessions.md).
4. **Route and present.** The active scope handles the event and the renderer presents the resulting state.

## Dispatch precedence

1. The session owns resize, EOF, confidential transfers and explicit quit events. A popup, open menu or window move/resize operation owns ordinary navigation until it closes.
2. The focused view receives the original input. A consumed event stops here. Enclosing node handlers and scroll regions then get a chance. Default Enter follows the focused and enclosing handlers.
3. The active window resolves its action set, contextual status shortcuts and dismissal. Clipboard commands use the active selection. A modal blocks underlying commands, even when it declines the key.
4. For Alt letters, resolve the active window's marked controls and headings first. Outside a modal, check the base headings and application commands next. Only an unclaimed letter reaches the built-in actions. Other application bindings use exact event equality. Tab traversal, Ctrl+G cancellation and Ctrl+D/Q quit are defaults. A disabled bound command still owns its gesture.

## Keys and payloads

The event is a logical report. It has a key, payload, pointer coordinates and modifier bits. Ordinary printable characters and Space use `TEXT`. An explicit bracketed paste uses `PASTE_TEXT`. Neither is eligible for application binding. A command has its own stable ID and can have several independent routes.

Use `Screen.Input.SHIFT` (1), `ALT` (2) and `CTRL` (4) with bitwise OR. For xterm parameters, subtract one from the reported value. The [key reference](#terminal-key-reference) covers all eight masks.

In the modern workbench, **Alt+Y** opens the leading system menu. A modal blocks access. Navigate with arrows, activate with Enter and return with Ctrl+G. See [menu navigation](widgets/menu.md).

### Configure built-in shortcuts

A native heading such as `~Window` or `~Reports` takes priority over the default window action. Use any standalone ASCII letter. When the heading moves to a different letter, the original default becomes available again. A modal can reuse the same letter for its own controls.

| Default | `Root.Builtin` | Active context |
| --- | --- | --- |
| Alt+W | CYCLE | Multiple modeless trees |
| Alt+C | CONTEXT | Nearest context menu. The same letter dismisses it unless the current menu level uses that mnemonic. |
| Alt+X | CLOSE | Active window, subject to its dismissal policy |
| Alt+Z | ZOOM | Window with zoom enabled |
| Alt+M | MOVE | Movable window with normal bounds |
| Alt+R | RESIZE | Resizable window with normal bounds |
| Alt+Y | SYSTEM_MENU | Enabled system menu outside a modal |

Keep the Window and Reports headings and move cycling and resizing to Alt+K and Alt+T. Choose letters unused by explicit bindings in the relevant scope.

```java
Map<Root.Builtin, Character> original = root.builtinMnemonics();
Map<Root.Builtin, Character> keys = new EnumMap<>(Root.Builtin.class);
keys.putAll(original);
keys.put(Root.Builtin.CYCLE, 'k');
keys.put(Root.Builtin.RESIZE, 't');
root.builtinMnemonics(keys);
```

Import `Map` and `EnumMap` from `java.util` and `Root` from `org.egothor.savrita.ui`. The setter replaces the entire map. Omit an action to disable its shortcut. Duplicate letters or invalid assignments reject the change before any binding changes. Restore the earlier map with `root.builtinMnemonics(original)`. This configuration belongs to the root and is separate from the application action snapshot. See [window controls](widgets/window.md).

## Bind a command and test Enter

With imports for `Screen` and `FunctionKey` from the terminal package, register two routes to Review and a separate modified navigation binding. Here `previousRecord` is another command.

```java
root.bind(FunctionKey.F2.input(), review);
root.mnemonic('s', review);
root.bind(new Screen.Input(Screen.Key.LEFT, "", Screen.Input.CTRL), previousRecord);
```

Press F2 and Alt+S separately. Both should invoke Review when the active scope permits it. A plain S sends text. Use `root.bind(Screen.Key.ESCAPE, menuCommand)` for a base-screen menu. An overlay can consume Escape or close before the base binding runs.

For a window with `window.defaultButton(save)`, the root calls the focused view's `handleDefaultEnter()` first. If the view and enclosing handlers decline, the root invokes Save. A disabled default does nothing. A focused ordinary button or highlighted action takes priority. Enter and Space on Cancel activate Cancel. For a custom editor, handle default Enter explicitly if it should insert a line break.

A second registration of the same gesture fails with `IllegalArgumentException`. A status action and a root binding may share the same command object. A different command or popup on that key is a conflict. A heading, linked control and direct Alt binding must have distinct letters in a shared scope. A window-local action can shadow a global function key. Rebinding validates the candidate before replacing existing routes. A shortcut hint is presentation data. For example, `new Button(help, "F1")` displays a styled key alongside Help. See [status bars](widgets/statusbar.md), [buttons](widgets/button.md) and [menus](widgets/menu.md).

## Terminal key reference

The xterm-compatible profiles use ESC followed by `[` for CSI and ESC followed by `O` for SS3. The decoder also accepts their C1 forms. In this table `m` is the modifier parameter from 1 to 8, `n` the key number and `c` a decimal Unicode scalar.

| Gesture | Terminal representation | Expected event and route | Distinguishability and profile |
| --- | --- | --- | --- |
| ASCII 32–126, Unicode | UTF-8 characters | TEXT, focused receiver | All profiles. Case and symbols describe text. Shift and keypad origin generally disappear. |
| Space | 32 | TEXT with one space. Buttons can activate. | All profiles. Identical to a pasted space without brackets. |
| Tab, Shift+Tab | 9, CSI Z or CSI 1;mZ | NEXT or PREVIOUS with Shift, then focus traversal | Backtab requires a separate sequence. Ctrl+I shares Tab. |
| Enter, Backspace | 13 or 10, 8 or 127 | ENTER, BACKSPACE | Ctrl+M/J and Ctrl+H can share these bytes. |
| Escape | 27 and timeout | ESCAPE, contextual dismissal | Ctrl+[ shares the byte. Immediate ESC ESC produces one Escape. |
| Ctrl+A–Z | 1–26 | CONTROL with lowercase letter and Ctrl, except the collisions above and clipboard keys below | All profiles. Ctrl+G defaults to cancellation. Ctrl+D/Q request quit when unclaimed. |
| Ctrl punctuation | 0, 28–31, 127 | CONTROL with space, backslash, ], ^, _ or BACKSPACE | Ctrl+@ shares NUL, Ctrl+? can share DEL. Other punctuation depends on the emulator. |
| Ctrl+C/V, Ctrl+Alt+C/Y | 3, 22, ESC 3, ESC 25 | COPY, PASTE, HOST_COPY, HOST_COPY_ALT | Session clipboard or configured host export. The emulator can intercept these. |
| Alt letters and symbols | ESC followed by printable text | MNEMONIC with lowercase ASCII letter or CHARACTER with Alt | Legacy uppercase Alt letters fold to lowercase. ESC followed by O, [, ], P, X, ^ or _ starts a protocol. |
| Alt with a control byte | ESC followed by a C0 code | CONTROL with Alt and Ctrl, clipboard variants or the corresponding modified editing key | Same control collisions as unprefixed input. |
| Arrows, Home, End | CSI or SS3 A B C D H F, CSI 1;m plus final, SS3 m or 1;m plus final | UP DOWN RIGHT LEFT HOME END with reported modifiers | Normal and application cursor modes. Modified reports depend on the terminal. |
| Editing and paging | CSI n~ or n;m~ with n = 1–8 | HOME INSERT DELETE END PAGE_UP PAGE_DOWN HOME END | Alternate Home/End codes are equivalent. Modified keys require explicit bindings or handlers. |
| F1–F4 | CSI or SS3 P Q R S, also 1;m plus final | FUNCTION with F1–F4 and reported modifiers | CSI 1;mR can also report cursor position. Avoid concurrent cursor queries. |
| F1–F20 | CSI n~ or n;m~ with n = 11, 12, 13, 14, 15, 17, 18, 19, 20, 21, 23, 24, 25, 26, 28, 29, 31, 32, 33, 34 | FUNCTION with sequential F1–F20. Resolve by exact key and mask. | Extended numbers can represent shifted keys on some terminals. Linux console CSI [ A–E also maps to F1–F5. |
| Application keypad | SS3 p–y, j–o, M, X or CSI/SS3 E | KEYPAD 0–9, *, +, comma, minus, period, slash, Enter, = or Begin | Only distinguishable in application reporting. Bind explicitly. |
| Extended character or editing report | CSI c;m u or CSI 27;m;c~ | TEXT, CHARACTER, CONTROL, MNEMONIC or modified editing key | CSI-u and xterm modifyOtherKeys subset. Explicit Ctrl+I, for example, can differ from Tab. |
| Bracketed paste | CSI 200~ through CSI 201~ | PASTE_TEXT or PASTE_LIMIT | Requires terminal support. No menu or shortcut routing. |

These mappings apply to default keyboard reporting in XTerm, Kitty and Konsole. A paste frame uses the same CSI representation at both ends. Savrita accepts the listed extended forms when supplied by the terminal. It leaves protocol negotiation to the host. Kitty private-use key numbers, alternate key fields, key releases, repeat flags and lock states are outside this subset. Standalone Alt, physical scan codes and modifier transitions generally produce no bytes. A terminal may treat Ctrl+Alt as AltGr and send ordinary text.

## Migration

The existing one-, two-, three- and four-argument constructors remain available. The new `Input(Key, String, int)` overload accepts a modifier mask. Record patterns need the fifth component, `modifiers`. Update exhaustive switches for INSERT, CONTROL, CHARACTER, KEYPAD and PASTE_TEXT. Use `FunctionKey.F1.input()` or `new Screen.Input(Screen.Key.FUNCTION, "F1")` instead of a historical letter. `FunctionKey.mnemonic()` retains the old letters for F1–F10 solely for migration. It throws for NONE and F11–F20. Recompile annotated owners with the updated processor. Where both gestures should invoke one command, register both explicitly.

## Escape and paste

The [clipboard guide](document-clipboard.md#why-the-clipboards-are-separate) explains terminal selection, emulator paste and logical copy. The xterm adapter accepts Escape followed by ETX for Ctrl+Alt+C, or Escape followed by byte 25 for Ctrl+Alt+Y. It also recognizes the matching CSI-u and modifyOtherKeys sequences. If the emulator intercepts a chord, use the system menu or select the alternative.

A standalone Escape produces `ESCAPE` after 150 ms by default. The four-argument `JLineBackend(ascii, palette, mouse, escapeMillis)` accepts 10–1000 ms. The delay measures the gap between characters. Incomplete key sequences expire silently. Incomplete control strings and bracketed paste lose their payload after five seconds of inactivity. The adapter discards a late suffix for up to five more seconds or until its terminator. Ctrl+G ends recovery immediately.

Escape followed quickly by a printable character can produce the same bytes as Alt+character. The adapter interprets recognized sequences within the timeout. Use **Ctrl+G** for immediate dismissal or pause before typing.

Use the emulator's paste shortcut with an ordinary editor in focus. GNOME Terminal normally uses **Ctrl+Shift+V** for paste and **Ctrl+Shift+C** for copying a terminal selection. Check the actual emulator and its key bindings. If a copy shortcut sends Ctrl+C (ETX, byte 3) to Savrita, it requests an in-app copy. For example, an emulator may send ETX when no terminal text is selected. With mouse reporting enabled, the emulator may require a modifier to select screen text. See the [session clipboard](document-clipboard.md) for in-app commands.

Bracketed paste delivers one `PASTE_TEXT` event. A confidential editor receives an empty TEXT envelope and a separate mutable array. ISO control characters become question marks, including tabs and newlines. A paste exceeding 1,024 UTF-8 bytes produces `PASTE_LIMIT` instead of partial text. The editor can impose a smaller limit. Test with 513 copies of `é` to exceed the byte limit despite the short character count. Without bracketed paste, pasted characters can arrive as individual keys.

## Enable pointer input

```java
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.terminal.adapter.JLineBackend;

JLineBackend backend = new JLineBackend(false, Palette.ANSI256, true);
```

The third argument enables xterm SGR mouse reporting. The workbench equivalent is `--mouse`. The decoder converts one-based terminal positions to zero-based column and row. Presses and wheel steps outside the usable viewport are dropped. Drag and release reports can reach an existing capture there so the gesture can end safely.

Primary press produces `CLICK`, motion with the button held produces `DRAG`, and release produces `RELEASE`. Vertical scrolling produces `WHEEL_UP` or `WHEEL_DOWN`. The root routes gestures to visible targets and tracks the pressed control. For a button, press and release inside it to activate. Right clicks and unpressed motion have no application mapping.

## Diagnose missing input

| Symptom | Check |
| --- | --- |
| F3 fails | Check whether the emulator intercepts F3 or emits an unsupported sequence. Try the application menu. |
| Arrows fail in one terminal | Compare normal cursor mode with application cursor mode. The decoder accepts CSI and SS3 A–D for arrows. |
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
