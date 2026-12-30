# Java API and migration

Use [application configurations](applications.md) to choose an entry point and the [annotation reference](annotations/reference.md) for declaration defaults. The [listener matrix](listeners-matrix.md) links to the typed payloads. For extensions start with a [custom view](applications.md#custom-canvas) or [page source](data/sources.md).

The [published Java API](https://egothor.github.io/savrita/javadoc/core/index.html) corresponds to the released site. For checkout sources run `./gradlew :core:javadoc :terminal:javadoc processorJavadoc` and open the module indexes under `build/docs/javadoc/`.

## Moving from 0.9.2

Recompile the application and regenerate its companions against matching 0.9.3 core, terminal and processor artifacts. The removed 0.9.2 descriptors require source migration. Delete old generated sources before rebuilding. See [processor setup](annotations/processor.md) for the explicit processor path.

- Replace both reflective `Compose.build(owner)` forms with generated `OwnerRegion.build(owner)` or its options overload. `@Region`, `@Part`, `@Window` and `@Label` have source retention. Use [region declarations](annotations/composition.md) and generated window factories instead of inspecting these annotations at runtime.
- Replace `ActionSet.open(root, owner)` and its options overload with the generated window factory, or pass an assembled `Node` and `WindowOptions` to `ActionSet.open(root, tree, options)`.
- Replace the old `@Action` attributes `menu`, `order`, `status`, `button`, `defaultButton` and `context` with ordered [placements](annotations/actions.md) and `@MenuGroup` declarations. Move the former `@Label.menu` translation key to `@MenuGroup.resource` and supply the fallback with `@MenuGroup.label`. Use `@Place(primary = true, ...)` on the default button placement. Move context membership to `@MenuGroup(context = true, ...)` on the root group. Keep the stable command ID independent of the label.
- For direct Java use `ActionSet.Entry(command, key, cancel)` and an `ActionSet.Layout` of groups and placements. The old entry constructors and presentation accessors are gone. Use the same command for each placement.
- The [application generator](annotations/applications.md) wires the shell and subscriptions. Reserve workspace command IDs for the standard desktop. The [workspace preference](workspace.md) is independent of the selected theme.
- `UiOptions` retains its two-argument constructor. Update record patterns to account for the added `Messages` and `ThemeCatalogue` components. Set [shortcut overrides](commands.md) and [locale](translations.md) before constructing the application.
