# Persistent preferences

Use `Preferences` with a standard desktop when the operator wants to keep appearance, command keys, heading letters, next-launch language and a small public integer. The application supplies the exact file and chooses whether to authorize replacement. Ordinary startup needs no path and performs no preference I/O.

![English Counter with current and proposed settings](../assets/presentation/gb3-english.svg)

## Start Counter

Build the [annotated starter](../getting-started.md) or [direct client](../direct.md). With either client, pass `--preferences` followed by an absolute path in an existing trusted directory. Use a dedicated file. F9 opens Preferences in this mode. The normal F9 settings form remains available on ordinary startup.

The starter registers `counter`, `step`, default 1 and explicit replacement permission. Add increments by the applied step. The selected owner uses the same application commands as before. Both factories supply localized labels and framework messages through `UiOptions`. The generated path uses the compile-time processor. The direct path compiles with `-proc:none`. Neither needs a runtime processor.

=== "Generated"

    ```java
    --8<-- "examples/starter/src/main/java/demo/Counter.java"
    ```

=== "Direct"

    ```java
    --8<-- "examples/starter/direct/demo/DirectCounter.java"
    ```

## Registration and values

Call `Preferences.open(path, namespace, scalar, initial, replace, declarations, factory)` on the future UI owner before running the terminal. The declarations function supplies an `ActionSet` for English and Czech. Use the same localized captions, placement metadata, declared keys and catalogue as the selected desktop. The starter uses `CounterActions.create` or the direct action builder. The desktop factory runs once for the selected language. A rejected Czech desktop can require English fallback. Keep both functions side-effect free.

The six-argument overload accepts only a desktop factory. Use it when separate declarations are unavailable. It constructs one desktop per language and immediately closes the unused one. The selected `application()` owns the registration. Use `run(Screen.Timed)` for the integrated resource loop or call `update()` between turns when driving the root manually. Closing the application retires the controller and listeners.

| Attribute | Type and bounds | Initial or reset value |
| --- | --- | --- |
| path | Required normalized absolute default-filesystem path, at most 4096 UTF-16 units. Existing directory chain, regular file or absent leaf. Leaf 1–128 units, no controls, format characters, separators or reserved `.savrita-` prefix | Caller supplied |
| namespace, scalar | Required stable identifiers matching `[A-Za-z][A-Za-z0-9_-]{0,63}`. The scalar ID is also its form label | Caller supplied |
| initial, scalar value | Integer 0–99 inclusive | Registered initial |
| replace | Explicit boolean. False permits only creation into an absent target | Caller supplied |
| theme | Catalogue ID with the identifier grammar above | `modernDark` |
| glyph | `modern`, `basic`, `extended`, `ascii` or `legacy` | `modern` |
| workspace | `Application.Workspace` with `SOLID`, `LIGHT`, `MEDIUM`, `DARK` | `LIGHT` |
| language | `en` or `cs` for the next launch | `en` |
| commands | Complete immutable map of up to 128 application IDs to `FunctionKey` | Declared keys. Effective typed startup overrides apply when no valid file is loaded |
| headings | Up to 16 marked main group IDs, each with a lowercase ASCII letter or zero | Empty map uses declared letters in each locale |

Command and heading IDs use the B2 contract. Each is nonblank and at most 128 UTF-16 units. Both maps preserve exact code units, including punctuation, spaces and Unicode. The narrower ASCII grammar applies to registration and theme IDs. `Snapshot` copies the maps and checks portable bounds. `defaults()` supplies the reset candidate. `applied()` samples the live desktop including system menu changes. Use registered catalogue themes and glyph sets. Screen restrictions still determine actual rendering.

The [binding transaction](../commands.md) checks both localized declarations, including caption membership, duplicate letters, reserved routes and the last shortcut of a bound status-only command. The live shell also checks current routing and status layout. A missing heading override uses the appropriate declared letter on each launch. In the form use `.` for this default and `-` for removal. A letter override must work in both languages. In Counter, `o` works for Count and Počítání. Language changes leave the live tree in its original language.

## Editing and delivery

The numbered Bindings list presents commands followed by marked headings, sorted by ID within each category. Use Up, Down, Home, End, Page Up, Page Down or a pointer selection. The read-only ID field scrolls with the caret for long names. Control, format, isolated surrogate and line separator characters appear as question marks for display. Numbering distinguishes entries even when captions coincide. The editable Value field holds the selected proposal. Use a function key name or `NONE` for a command. Moving between entries keeps the proposed text, including invalid intermediate values. The list, ID field and value editor use a fixed number of nodes for every supported nonempty map. The ordinary root window and node budgets still apply.

![Narrow form at 40 by 12 cells](../assets/presentation/gb3-narrow.svg)

![Rejected theme with the original desktop still active](../assets/presentation/gb3-invalid.svg)

`dialog()` opens a modal form. Tab and Shift+Tab traverse fields and buttons. Use ordinary editing keys, Enter on a focused button or a pointer click. The form scrolls vertically on narrow terminals. F8 submits Save. Escape or Ctrl+G closes the draft. The modal blocks underlying commands. A second preferences dialog or a pending submission causes refusal.

| Action | Effect |
| --- | --- |
| Reset | Copies declared defaults into the draft. No immediate adoption or deletion |
| Apply | Validates and dismisses, then adopts in an idle owner turn |
| Save | Applies the candidate, requests a guarded write and reopens the form for status |
| Cancel | Discards unsubmitted edits. Prior applications and dispatched writes retain their effects |

The owner queue rechecks the original scope, attachment, modal sequence and generation after dismissal. A superseded proposal is available on the next opening. Invalid settings reopen with a safe diagnostic. Draft indicates edits against the opening values. Unsaved indicates a generation without confirmed persistence. A failed save retains applied values and the editable form. A later edit can remain dirty while an earlier save succeeds.

`apply(snapshot)` and `save()` require an idle owner for changes. Use the dialog from a command. Invalid settings raise `IllegalArgumentException`. A busy or retired shell can raise `IllegalStateException`. `cancelSave()` requests cancellation. A dispatched operation may become unknown.

`observe(Consumer<Preferences.Change>)` returns an `Observation.Subscription`. Close it on the owner for early removal. The root retires it at shutdown. There is no replay. Equal listeners share a registration. Changed applications and save transitions deliver `applied`, `generation`, `status` and `dirty` on the owner. Equal applications and duplicate outstanding saves are silent. Draft edits use the ordinary form machinery. System changes are sampled independently. Workspace changes retain their own observer channel. Listener failures follow normal root delivery rules.

![Confirmed English session with Czech selected for next launch](../assets/presentation/gb3-saved.svg)

![Reopened Czech session with the saved keys and appearance](../assets/presentation/gb3-czech.svg)

Use the controller on the UI owner between turns. For example, with `Preferences settings` from the starter, register before opening the dialog.

```java
String[] status = {""};
settings.application().root().own(settings.observe(change ->
        status[0] = change.status() + " " + change.dirty()));
settings.dialog();
```

This records the disposition and dirty flag on changes, without the file contents. See <a href="../../javadoc/core/org/egothor/savrita/ui/Preferences.html#dialog()">Preferences.dialog</a> and [delivery](../listeners.md#delivery-and-lifetime).

```mermaid
stateDiagram-v2
    Closed --> Draft : F9
    Draft --> Draft : invalid proposal
    Draft --> Closed : cancel
    Draft --> Applied : apply after validation
    Applied --> Saving : save request
    Saving --> Draft : status and recovery
```

## File format and recovery

Version 3 uses UTF-8 with ASCII tokens, one `key=value` per line and mandatory LF including the last line. The writer sorts keys lexically. No BOM, whitespace or comments. After `key.` or `heading.`, encode each UTF-16 unit as four lowercase hexadecimal digits, without normalization. Other keys use ASCII letters, digits, dot, underscore and hyphen. Values use the same alphabet without dot. The scalar is canonical decimal. Command values use enum names including `NONE`.

The maximum is 81,303 bytes and 160 distinct fields. Keys permit 520 characters and values 128. Seven standard records use at most 269 bytes. The 128 command records use at most 522 bytes each, the 16 heading records 523 each and nine extension records 650 each. These sizes include the separator and LF.

```text
app=counter
glyph=ascii
heading.0063006f0075006e0074=o
key.006100640064=F3
key.00720065007300650074=NONE
key.00730065007400740069006e00670073=F9
language=cs
scalar.step=7
theme=modernLight
version=3
workspace=DARK
```

Versions 1 and 2 use the original ASCII ID tokens. Version 1 omits the scalar and receives its registered default. The next changed save writes version 3. Additive `x.` fields with a nonempty suffix are ignored and omitted on rewrite. Duplicate fields, unknown schema fields, stale IDs, wrong namespace, malformed UTF-8, incompatible versions, missing themes and excessive input reject the entire file. A missing file gives `MISSING`. A valid load gives `LOADED`. Invalid or inaccessible targets give `INVALID`, use startup settings and disable saves. Preserve original bytes for independent inspection.

Writes use a bounded resource mutation with private same-directory staging and initial POSIX mode `rw-------`. Replacement preserves the selected permission bits. New targets use a no-clobber hard link. Authorized replacements use atomic move. Unsupported publication fails without a non-atomic fallback. The adapter checks the directory chain, file identity, size, modification time and permissions and verifies the published identity and bytes. Use a stable trusted directory, a provider with file keys and POSIX permissions, and coordinate independent writers. A version check cannot guarantee atomic compare-and-swap. Publication confirmation does not guarantee crash durability or preserve ownership and ACLs.

`SAVING` denotes outstanding work. `SAVED` confirms the captured generation. `FAILED`, `CONFLICT` and `CANCELLED` leave unsaved changes available. Resolve a changed target before reopening. `UNKNOWN` blocks further writes. Wait for worker retirement, independently inspect the authorized path and reconcile the actual file before starting a fresh session. Closing the UI can abandon outstanding work. Wait for confirmation before exiting.

Keep secrets, domain records, clipboard data, transient forms, paths and live window state outside this schema. The file contains only public settings. See [forms](../forms.md), [windows](window.md), [workspace appearance](../workspace.md) and [translations](../translations.md).
