# Command palette and configurable shortcuts

![Czech command palette with search field and the effective F3 and F9 bindings](assets/presentation/palette.webp)

The earlier renderer capture shows the [localized starter](translations.md) with F3 assigned to Add. Open `root.palette()` from an application action. Choose a gesture in the application. The palette searches the active action window or application by command label, ID and effective key. Type space-separated fragments, press Tab to move into the list and use arrows and Enter. Click a result to choose it. Ctrl+G closes the palette. Search and highlighting never execute an action.

Only placed commands appear. The palette excludes cancel actions, submenu headings and private unplaced commands. Availability is sampled at opening. The originating scope and attachment must still be current after dismissal. A later modal invalidates the opening. The ordinary command route checks availability again and emits the same activation event.

Use `actions.withShortcuts(Map.of("add", "F3"))` before constructing a direct application. The new set shares command identity and layout. Unknown IDs, collisions and reserved keys reject the entire assignment. F5–F7 belong to window management and F2 remains the system exit. A window's local shortcuts take precedence. No global bindings are installed.

For a generated desktop, pass a `UiOptions` instance to the generated `create` overload. The [localized starter](translations.md) uses F3 instead of F8.

## Change bindings in a running application

![Czech Counter with the n in Počítání highlighted and F8 Přidat in the menu and status bar](assets/presentation/gb2-menu.webp)

The 70 × 18 Czech Counter starts with F3 for Add. This example moves Add to F8, assigns F3 to Reset and moves the Count heading from Alt+P to Alt+N. The same code works with the [generated owner](annotations/actions.md) and [direct Counter](direct.md). Run it on the root owner thread between input turns. Import `java.util.HashMap`, `java.util.Map`, `org.egothor.savrita.terminal.FunctionKey` and `org.egothor.savrita.ui.ActionSet`.

```java
ActionSet.Bindings startup = app.bindings();
Map<String, FunctionKey> commands = new HashMap<>(startup.commands());
commands.put("add", FunctionKey.F8);
commands.put("reset", FunctionKey.F3);
app.rebind(new ActionSet.Bindings(commands, Map.of("count", 'n', "reset", 'v')));
```

The generated Counter also has Settings on F9. Copying the complete command map retains it. To exchange two assigned keys, put both values into the copy before calling `rebind`. To remove a route, use `FunctionKey.NONE` or the character `'\0'` for a heading. Keep the ID in the map. A command also placed in a menu or on a button retains that route. Its status item disappears while unbound. Removing the last shortcut of a status-only command rejects the entire transaction. Reassign it to another supported key instead.

| API | Contract |
| --- | --- |
| `app.bindings()` | Immutable current assignments for the application scope. Save this snapshot before editing to restore it later. |
| `app.defaults()` | Declared function keys and resolved group letters before startup overrides. `app.rebind(app.defaults())` restores F8, unbound Reset and Alt+P in this example. `app.rebind(startup)` restores F3. |
| `new ActionSet.Bindings(commands, headings)` | Copies both maps. Include every application command and every explicitly marked main group. Each namespace uses stable IDs of 1–128 UTF-16 units. Up to 128 commands and 16 headings. |
| `app.rebind(snapshot)` | A complete replacement. An equal snapshot does nothing. The current action set changes. Read `app.actions()` again for current shortcuts. Commands, windows, controls, focus and registrations retain identity. |

Declarations supply defaults. Startup overrides take precedence until a runtime transaction replaces them. Settings last for this session. A new session starts from its own declaration and startup options.

Use F1, F3, F4, F8, F9 or F10. The terminal normalizes them to Alt+H, Alt+I, Alt+W, Alt+A, Alt+C and Alt+D respectively. Explicit F4 and F9 assignments retain priority over the window cycle and context fallbacks. F2 and F5–F7 remain reserved. Alt+Y, Alt+Z, Ctrl+G, Escape, quit and editor gestures keep their existing roles. A heading needs a [supported standalone letter](widgets/menu.md#main-heading-shortcuts) in its resolved caption. The application rejects collisions across its entire scope, including direct root mnemonics. A window-local action can reuse a key and retains priority.

Unknown or missing IDs, conflicting keys, invalid letters and exceeded limits raise `IllegalArgumentException`. Null entries raise `NullPointerException`. A closed root, wrong thread, open menu, popup, modal, palette, window operation, pointer capture, active contextual status, in-progress dispatch or observation, or replaced shell raises `IllegalStateException` for a change. Finish the interaction and retry with a current snapshot. Use the application's own menu and status line. Custom layouts and separately installed shortcut views require application management. Failures leave the effective assignments and hints intact.

A non-system shell that overrides F2 at startup cannot opt into runtime changes. Keep F2 fixed to use snapshots. If an event shell starts without a status line, adding a status shortcut is refused. Supply a status text item when creating that shell to reserve the line. A status-only command already unbound at startup stays outside palette discovery until assigned. Runtime removal of its last shortcut raises `IllegalArgumentException` and preserves the previous keys, headings and hints.

![Czech palette search for přidat f8 returning Přidat F8](assets/presentation/gb2-palette.webp)

After the change, Alt+N opens Count. Ctrl+G dismisses it. Search for **přidat f8** in the palette to find the same command. The new route takes effect before the next dispatch. Status and menu cells repaint during the normal update. Existing layout and item observers receive changes through their usual channels.

## Discovery and activation

Use the [menu mnemonic](widgets/menu.md#main-heading-shortcuts) for a known group or search the palette for a command.

The [main heading shortcut](widgets/menu.md#main-heading-shortcuts) selects a group. Search for the command itself in the palette. For example, in the localized Counter, Alt+P opens Počítání. The Add row and status line show F3, and a palette search for F3 finds the same command. Alt+V highlights Vynulování počítadla, which is disabled until the count is positive.

| Setting | Contract |
| --- | --- |
| `Root.palette()` | Explicit opt-in. Returns an owned modal `Root.Window` with a 56 × 12 cell initial rectangle at (1, 1). The active action set takes precedence. An open popup or window operation prevents opening. A modal needs its own action set. |
| Search | Up to 128 placed commands and 128 UTF-16 units of query. All whitespace-separated terms must match the label, ID or effective function key, ignoring case. Disabled results carry a localized marker. |
| Selection | Enter or a click accepts an available result. Escape cancels. Closing the window retires its text subscription. A replaced origin, changed focused attachment or intervening modal invalidates selection. |

```java
String[] last = {""};
Observation.Subscription commands = root.own(root.observeCommands(event -> {
    if (event.result() == Observation.Result.COMPLETED) {
        last[0] = event.commandId();
    }
}));
Root.Window palette = root.palette();
```

Import `org.egothor.savrita.ui.*` and use the application's root. The command observer reports target, surface, command ID, result and cause. The palette has no independent semantic subscription. Call `commands.close()` to stop future events or leave it with the root. Registration has no replay. Nested changes queue and a failing listener leaves the others active. The search field takes initial focus. Disabled matches remain visible with a textual cue. The modal uses the current theme and glyph profile. See <a href="../javadoc/core/org/egothor/savrita/ui/Root.html#palette()">Root.palette</a>.

For the modal lifetime, register `root.observeWindows(Consumer<Observation.WindowChange>)` before opening the palette. Match its scope to follow opening, activation and closure even on cancellation. The payload carries scope, kind, before and after bounds and cause. Close the returned subscription on the owner thread. See [window observations](listeners-layout.md#root-focus-exposure-and-windows).

Call this on the owner thread with a configured application root, as in the [Counter test](getting-started.md#run-your-first-counter-test). Observe the resulting `Observation.Activation` through `root.observeCommands`. Successful palette selection uses `ACTION_SET`. Cancelled searches and disabled results produce no activation. The [command listener](listeners-commands.md#commands-and-action-bars) covers the other surfaces.

```mermaid
stateDiagram-v2
    Closed --> Searching : open
    Searching --> Searching : edit or preview
    Searching --> Closed : cancel
    Searching --> Closed : accept and recheck origin
```

## Editable suggestions

Use the [checkout example classpath](examples.md#explore-the-demonstration). From the repository root, run

```sh
CP="$(./gradlew -q :terminal:exampleClasspath)"
java -cp "$CP" org.egothor.savrita.example.SearchDemo
```

Type **P**. When the results are ready, press Enter to open the list. Choose Prague or Paris and press Enter to accept. Press F8, type **clear** and press Enter to run Clear city. F3 invokes the same command directly. Exit with F2.

The same editable combo can request suggestions through the session's Resources. An ordinary local source can return a completed work stage. A delayed source must report authoritative termination. Free text remains committed until a choice is accepted. Enter opens a ready list, arrows preview, Enter accepts and Ctrl+G cancels. Pending, empty and failed states do not commit anything.

A query is limited to 128 UTF-16 units. Results contain at most 32 distinct single-line captions of 128 units each. A new query, loss of focus or scope, or disposal invalidates the old read. The controller admits two active jobs, four queued jobs and eight scalar reads. Cancelled workers remain charged until termination. Use ordinary editable controls only.

```java
--8<-- "examples/src/main/java/org/egothor/savrita/example/SearchDemo.java"
```
