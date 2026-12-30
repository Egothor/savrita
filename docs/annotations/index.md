# Savrita annotations

Use annotations to describe a screen, bind it to a record, or generate the code that connects commands and updates to a session. The distinction that matters for deployment is **when Savrita reads the declaration**.

- [Build an application](applications.md) with a standard shell, commands and system handlers.
- [Observe committed changes](listeners.md) with typed, scoped listeners.
- [Compose a region](composition.md) with `@Region` and `@Part`. The processor generates direct layout calls. Start here if you already have controls and want to arrange them declaratively.
- [Configure annotation processing](processor.md) for a separate Java 25 application. This step is required for every generated companion.
- [Generate a record editor](forms.md) with `@Form`. Use this path when the record defines the fields and the draft should manage validation and confirmation.
- [Bind a custom editor](bindings.md) with `@BindForm` and `@BindField`. Use this path when you need an explicit layout, temporary inputs, or custom save behavior.
- [Open windows and dispatch commands](actions.md) with `@Window` and `@Action`.
- [Connect shared values and timers](live.md) with `@Shared`, `@Bind`, `@Watch` and `@Every`.
- [Look up a declaration](reference.md) by annotation or enum, including option defaults, limits and generated entry points.

## Choose a path

| Requirement | Declaration | Entry point |
| --- | --- | --- |
| Arrange a tree of existing controls | `@Region`, `@Part` | `OwnerRegion.build(owner)` |
| Edit a record in a generated draft | `@Form` on `Report` | `ReportForm.open(root, current, apply)` |
| Read and write a record through your own controls | `@BindForm` on `Editor` | `EditorBindings.load(editor, model)`, `EditorBindings.read(editor)` |
| Register commands for an application or a window | `@Action` on methods of `Editor` | `EditorActions.create(editor)` |
| Open a region as a window | `@Window` on `Editor` | `EditorWindow.open(root, editor)` |
| Attach callbacks to the active tree | `@Watch`, `@Every` or `@Bind` on `Editor` | `EditorLive.attach(editor, root, resources, context)` for a shared key |

A generated window can combine actions and live updates. Its `open` method accepts the additional dependencies that its declarations require. The processor generates package-local classes. Keep the application code that calls them in the declaring package.

## Follow one session

Create the controls and the root on the UI thread. Supply fresh control instances for each tree. The root owns the views after attachment. Keep the application model separate from the controls, and publish changes only after the application accepts a valid candidate.

The tutorials use an in-memory `Automation` session. Each complete example runs without a terminal, checks its result and releases session resources. See the [external build instructions](processor.md) for file locations and commands. The [workbench](../examples.md#workbench) combines the same mechanisms in an interactive application.
