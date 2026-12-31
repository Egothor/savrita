# Savrita

**Build inline CLI displays and interactive terminal applications in Java 25.**

Add [inline progress and managed logs](docs/inline.md) to a CLI or build a full-screen application. Operators can browse records, edit a form, watch live data and confirm a change without leaving the terminal.

![Savrita queue monitor showing utilization history and the last known reading after a connection loss](docs/assets/screens/monitoring.webp)

## What you can build

- **Live dashboards** that update charts and gauges as readings arrive. When a refresh fails, you can keep the last successful reading visible and mark it as stale.
- **Record editors** with validated fields, keyboard shortcuts and confirmation dialogs. The compile-only processor generates forms from Java records, layouts, menu wiring and scoped listeners as direct Java calls without runtime annotation reflection. [Build a desktop counter](docs/getting-started.md#path-b-an-interactive-terminal-application) or browse the [public API](https://egothor.github.io/savrita/javadoc/core/index.html).
- **Document workbenches** with local file selection, undo and redo, paragraph reflow and a read-only Markdown preview. Add contextual help with topics supplied by your application. [Try the Documents example](docs/examples.md#documents-in-workbench).
- **Large data browsers** with paged tables, lists and trees. Fetch visible rows on demand and jump directly to a known offset in an indexed source.
- **Operator consoles** that track the outcome of a command. When a reply is lost, Savrita can guard against duplicate submission within the session while your application checks the original result.

## Built for the terminal

Ctrl+C and Ctrl+V use the [session clipboard](docs/document-clipboard.md). Applications can explicitly enable system clipboard export.

Compose reusable [widgets](docs/widgets/index.md) into layouts that adapt to window size. Style them with themes and choose Unicode or ASCII, color or monochrome. The Linux JLine adapter supports keyboard navigation and optional mouse input.

Use the standalone [Theme Designer](docs/designer.md) to create and preview portable stylesheets. [Localization](docs/translations.md) covers English, Czech and community translations.

Use [typed listeners](docs/listeners.md) to update help, respond to a committed choice and track the outcome of an action. The [workbench](docs/examples.md#modern-workbench-interaction) starts in Modern Dark and offers alternative themes and glyph sets. Use `--legacy` for the original presentation.

Test the same interface in memory. [Automation](docs/automation.md) lets you send input, resize the screen, advance pending work and inspect SVG snapshots without opening a terminal.

**[Build your first application](docs/getting-started.md)** · [Explore the gallery](docs/gallery.md) · [See the data examples](docs/data/index.md)

## Build versions

The root `VERSION` file supplies the default. Use `./gradlew clean build` for a normal build and `./gradlew -q printVersion` to inspect its version. For a local release build, supply `-PreleaseVersion=MAJOR.MINOR.PATCH` to each Gradle invocation. Use three decimal components without leading zeros or suffixes.

The override leaves `VERSION` intact. It can replace a `-SNAPSHOT` default. For a release default, Gradle requires an exact match. For example, `-PreleaseVersion=0.9.2` conflicts with `VERSION` set to `0.9.1`. The [starter](docs/getting-started.md) uses Savrita 0.9.5. Choose Maven Central when the artifacts are available there or use a local repository for a candidate build.

After approving the clean release commit and publication, the owner can create an annotated `release@MAJOR.MINOR.PATCH` tag on that commit and push the tag. The release workflow checks the tag and commit, then passes the extracted version to the same Gradle override. The tag push initiates automatic Maven Central publication and a GitHub release. Ordinary branch builds do not run this workflow.

See the [release notes](RELEASE_NOTES.md) for the supported environment and compatibility details.

Savrita is available under the [BSD 3-Clause License](LICENSE). See the [third-party notices](THIRD_PARTY_NOTICES.md) for the terminal adapter and examples.
