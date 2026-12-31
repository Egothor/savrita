# Java API and migration

Use [application configurations](applications.md) to choose an entry point and the [annotation reference](annotations/reference.md) for declaration defaults. The [listener matrix](listeners-matrix.md) links to the typed payloads. For extensions start with a [custom view](applications.md#custom-canvas) or [page source](data/sources.md).

The [published Java API](https://egothor.github.io/savrita/javadoc/core/index.html) corresponds to the released site. For checkout sources run `./gradlew :core:javadoc :terminal:javadoc :graphics:javadoc processorJavadoc` and open the module indexes under `build/docs/javadoc/`.

## Keyboard changes in the development checkout

Use the [keyboard migration guide](keyboard.md#migration) when updating custom input handlers, record patterns and shortcut registrations. The checkout uses numbered function payloads, modifier bits and a separate bracketed paste event.

## Moving from 0.9.5

The local 0.9.6 candidate adds [optional graphics](graphics.md) through `savrita-graphics`. Existing text applications keep their original dependencies. Use `DrawingCanvas` or `ImageView` with `Node.leaf` or an existing `@Part` of type `View`. No new annotations are required. The core adds `Raster`, `RasterScreen` and raster drawing methods on `Frame` and `View.Canvas`. The terminal adapter adds `GraphicsPolicy`, a policy-aware `JLineBackend` overload and `graphicsStatus()`. Keep the annotation processor on the compiler path.

## Moving from 0.9.4

Rebuild generated companions with the matching 0.9.5 processor. Enter on a focused button or a highlighted action now invokes that command once, including Cancel when Save is the default. Use a text field for default activation. A multiline editor can consume Enter.

Escape and Ctrl+G cancel one context at a time. For a modeless window, declare a cancel action or supply `window.onDismiss(policy)` to guard the close. A modeless window without a designated cancellation remains open.

Handle `Screen.Key.FUNCTION` in custom terminal consumers and exhaustive switches. The 0.9.5 payload was a lowercase alias. See [linked labels](widgets/label.md).

## Moving from 0.9.2

Recompile the application and regenerate its companions against matching 0.9.3 core, terminal and processor artifacts. The removed 0.9.2 descriptors require source migration. Delete old generated sources before rebuilding. See [processor setup](annotations/processor.md) for the explicit processor path.

- Replace both reflective `Compose.build(owner)` forms with generated `OwnerRegion.build(owner)` or its options overload. `@Region`, `@Part`, `@Window` and `@Label` have source retention. Use [region declarations](annotations/composition.md) and generated window factories instead of inspecting these annotations at runtime.
- Replace `ActionSet.open(root, owner)` and its options overload with the generated window factory, or pass an assembled `Node` and `WindowOptions` to `ActionSet.open(root, tree, options)`.
- Replace the old `@Action` attributes `menu`, `order`, `status`, `button`, `defaultButton` and `context` with ordered [placements](annotations/actions.md) and `@MenuGroup` declarations. Move the former `@Label.menu` translation key to `@MenuGroup.resource` and supply the fallback with `@MenuGroup.label`. Use `@Place(primary = true, ...)` on the default button placement. Move context membership to `@MenuGroup(context = true, ...)` on the root group. Keep the stable command ID independent of the label.
- For direct Java use `ActionSet.Entry(command, key, cancel)` and an `ActionSet.Layout` of groups and placements. The old entry constructors and presentation accessors are gone. Use the same command for each placement.
- The [application generator](annotations/applications.md) wires the shell and subscriptions. Reserve workspace command IDs for the standard desktop. The [workspace preference](workspace.md) is independent of the selected theme.
- [Persistent preferences](widgets/preferences.md) add an optional owner-bound desktop session and explicit file store. Existing factories and launches retain their defaults.
- `UiOptions` retains its two-argument constructor. Update record patterns to account for the added `Messages` and `ThemeCatalogue` components. Set [shortcut overrides](commands.md) and [locale](translations.md) before constructing the application.

## Moving from 0.9.3

Runtime configuration is opt-in. Recompile generated clients to retain declared keys before typed overrides. `ActionSet.withOverrides(UiOptions)` provides the same startup step for direct code. After a successful [binding transaction](commands.md#change-bindings-in-a-running-application), obtain the effective set through `app.actions()`. Cached command references remain valid. Cached sets and shortcut maps describe their original assignments.

`ActionSet.Group` retains its five-argument constructor. The new sixth component is `char mnemonic`. Update record patterns to account for it. Existing `@MenuGroup` declarations default to zero. A single `~` in a `Controls.menu` caption or an `ActionSet.Group` or `@MenuGroup` label marks the next letter. Escape literal tildes as `~~` in those captions, including translated group resources. See [heading shortcuts](widgets/menu.md#main-heading-shortcuts).

The [preferences controller](widgets/preferences.md) and [workspace layout](widgets/workspace.md) are separate opt-ins. Use application keys for restoration and reacquire live window handles after reopening. [SplitPane](widgets/split-pane.md) separates preferred from effective divider cells. [Document highlighting](widgets/syntax.md) is off by default. [Semantic selectors](automation.md#select-a-live-node) belong to one driver and attachment generation. None of these additions requires a runtime processor.

For new code, use the public factories, scoped subscriptions and explicit owner-thread actions. Regenerate companion classes with the matching processor on each upgrade. Treat generated source layout, internal implementations, capture pixels and diagnostic wording as implementation details. The [widget index](widgets/index.md) and [direct Counter](direct.md) show the runtime surface.
