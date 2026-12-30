# Java API and migration

Use [application configurations](applications.md) to choose an entry point and the [annotation reference](annotations/reference.md) for declaration defaults. The [listener matrix](listeners-matrix.md) links to the typed payloads. For extensions start with a [custom view](applications.md#custom-canvas) or [page source](data/sources.md).

The [published Java API](https://egothor.github.io/savrita/javadoc/core/index.html) corresponds to the released site. For checkout sources run `./gradlew :core:javadoc :terminal:javadoc processorJavadoc` and open the module indexes under `build/docs/javadoc/`.

## Moving from 0.9.2

Compile all modules together against matching artifacts. Replace reflective `Compose.build(owner)` with generated `OwnerRegion.build(owner)` from [region declarations](annotations/composition.md). Replace the former single-surface action attributes with ordered [placements](annotations/actions.md). The [application generator](annotations/applications.md) wires the shell and subscriptions. Reserve workspace command IDs for the standard desktop. The [workspace preference](workspace.md) is independent of the selected theme.
