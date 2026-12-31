# Savrita 0.9.5

Java 25 · Linux terminal adapter · BSD 3-Clause License

## Changes since 0.9.4

- [Escape and Ctrl+G](docs/keyboard.md) cancel one active context. The adapter distinguishes standalone Escape after 150 ms by default. Function input retains command aliases and Alt activates [linked labels](docs/widgets/label.md).
- Numeric spinners support custom steps and bounded pointer repetition. Single-line editors reserve overflow cells while preserving input capacity. Updated control states use the existing themes and glyph profiles.
- **Enter now activates the focused button or highlighted action.** A focused Cancel takes priority over default Save. Editors and enclosing handlers retain first refusal before the default.

Use matching core, terminal and processor artifacts. Rebuild generated companions and review [migration](docs/api.md#moving-from-094) for modeless cancellation and physical function events.

## Savrita 0.9.4

Java 25 · Linux terminal adapter · BSD 3-Clause License

### Changes since 0.9.3

- [Navigation and commands](docs/commands.md) support localized menu headings, keyboard fallback and validated runtime key changes. Conflicting assignments leave the current bindings in effect.
- [Preferences](docs/widgets/preferences.md) save selected settings to an application-authorized file. Language changes take effect on restart. [Workspace layouts](docs/widgets/workspace.md) separately restore modeless windows, tabs and split preferences. Tile and cascade use the current desktop size.
- [Document highlighting](docs/widgets/syntax.md) adds optional line-local presentation. [Semantic automation](docs/automation.md) uses scoped selectors tied to live attachments.
- The [starter](docs/getting-started.md) demonstrates generated and direct clients. The [widget reference](docs/widgets/index.md) covers construction, interactions and observations.

## Migration and distribution

Use matching `org.egothor` artifacts at 0.9.4. The JDK-only `savrita-core` supports direct applications. Add `savrita-terminal` for JLine terminal operation. Select `savrita-processor` explicitly on the compiler path for generation and rebuild companions from clean sources. See [processor setup](docs/annotations/processor.md) and [migration](docs/api.md#moving-from-093).

Update six-component `ActionSet.Group` record patterns and escape literal tildes in menu captions as `~~`. Read effective bindings from `app.actions()` after a change. Reacquire window handles and selectors after reopening.

Use the local candidate repository until Maven Central availability is confirmed. The [Designer](docs/designer.md) ZIP includes its own runtime, launcher, sample, license and [notices](THIRD_PARTY_NOTICES.md).

## Operational limits

Use an attached UTF-8 Linux terminal. Key sequences, pointer support, colors and glyph coverage depend on the terminal and font. Inline output requires exclusive ownership and normal scrolling margins. Use plain output for redirection.

Choose dedicated trusted paths. Coordinate external writers and reconcile uncertain saves. [Document saves](docs/document-files.md) check the target before atomic replacement. A later edit remains dirty after an older snapshot is saved. Clipboard export requires explicit authorization.

## Previous releases

### Savrita 0.9.3

Java 25 · Linux terminal adapter · BSD 3-Clause License

## Changes since 0.9.2

- [Getting Started](docs/getting-started.md) covers a passive CLI lease and an interactive desktop, with independent Gradle and Maven builds. The [inline display](docs/inline.md) writes bounded status rows and managed logs in the main buffer.
- [Compile-time composition](docs/annotations/composition.md) generates regions, windows, applications, typed forms, shared actions and listeners. Direct Java remains available. The [desktop](docs/workspace.md) has independent workspace appearance settings.
- The [command palette](docs/commands.md) searches the originating scope. Startup shortcut overrides share the command's effective key across placements. Editable choices can request asynchronous suggestions within the session's resource budget.
- [Localization](docs/translations.md) adds English and Czech framework and Designer bundles with per-application locale selection and resource-only contributions.
- The standalone [Theme Designer](docs/designer.md) creates and previews portable stylesheets. A client can load a saved theme at startup without recompilation.
- [Documentation](docs/index.md) includes actual renderer captures, a ten-million-logical-record Workbench fixture and [automation examples](docs/automation.md). The fixture generates pages on demand and is not a storage or performance benchmark.

## Migration and distribution

Rebuild clients and regenerate companions. Reflective Compose.build and owner-based ActionSet.open overloads, single-surface annotation attributes and older ActionSet.Entry descriptors were removed. The [migration guide](docs/api.md#moving-from-092) covers replacements, source retention and UiOptions record patterns.

The local candidate uses org.egothor coordinates savrita-core, savrita-terminal and savrita-processor at 0.9.3. The processor belongs on the compiler path only. The standalone Designer ZIP includes its launcher, runtime, example theme, license and [third-party notices](THIRD_PARTY_NOTICES.md). Maven Central availability is checked after publication.

## Operational limits

Use an attached UTF-8 Linux terminal. Inline output requires exclusive ownership and normal scrolling margins. Select plain output explicitly for redirection. Terminal reflow, glyph coverage and color support depend on the emulator and font.

[Document saves](docs/document-files.md) check the target version before atomic replacement. These are separate operations, not an atomic compare-and-swap. Coordinate independent external writers. Uncertain outcomes require reconciliation. A later edit remains dirty after an older snapshot is saved.

### Savrita 0.9.2

Savrita provides a compositional Java 25 API for terminal applications. Build an event-driven menu, guide a user through sequential dialogs, start with a desktop shell or supply a custom canvas. These configurations share the session loop and rendering pipeline. The optional system menu supports application-defined handlers and deferred graceful exit.

- Compose layered windows, modal dialogs, controls and status bars. Choose themes and glyph sets independently, including restricted character profiles.
- Validate forms and generate record editors, commands and bindings at compile time. Single-line editors support configurable UTF-16 limits up to 128 units and an inverted caret.
- Observe committed transitions with typed listeners. The widget reference documents payloads, ordering, subscription lifetime and state diagrams.
- Use asynchronous resources and paged lists, tables and trees for bounded retrieval. Charts, gauges and activity indicators display live and stale readings.

### Changes since 0.9.1

- [System clipboard export](docs/document-clipboard.md#copy-to-system-clipboard) is opt-in. The active selection can be exported through a native helper or an authorized OSC 52 transport. The local clipboard remains independent.

- [Documents](docs/documents.md) combines local file operations, search, selection, an internal clipboard, undo and redo, and paragraph reflow. The editor tracks unsaved changes. The [document viewer](docs/document-viewer.md) supports read-only text and log browsing.
- The [file picker](docs/widgets/file.md) loads directory entries progressively. Switch between List and Details and sort by typed columns.
- [Spillable storage](docs/spill-store.md) supports temporary objects and [sorted records](docs/data/spill-records.md) under configured limits. Choose a trusted scratch directory.
- [RichText](docs/rich-text.md) supports structured read-only documents. The [Markdown subset](docs/markdown.md) produces a preview on request. Link activation passes the target to application code.
- [HelpBrowser](docs/help-browser.md) provides contextual help, search and navigation history over application-supplied topics.

### Compatibility and security

Ctrl+C now copies a selection within the session. Ctrl+V pastes from that session. Use Ctrl+Q or Ctrl+D to request exit. The terminal input enum adds `COPY` and `PASTE`. Update exhaustive switches over `Screen.Key` when recompiling. [Keyboard and mouse input](docs/keyboard.md) covers emulator paste.

Password fields reject both String value operations with `IllegalStateException`. Use `setSecret`, `copySecret` and `clearSecret`. Clear caller-owned arrays after use. Framework clearing covers its own buffers. Other copies may exist in the application, JVM, terminal or operating system. See [confidential input](docs/widgets/password.md).

### Qualification boundaries

The terminal adapter targets Linux. Other platforms remain unverified. Unicode widths and Braille depend on the emulator and font. Use a supported full-screen terminal and choose a suitable [profile](docs/sessions.md). Disabled controls in Retro and Legacy can have reduced contrast. The review establishes no accessibility-standard certification.

The two runtime artifacts are `savrita-core` and `savrita-terminal` under `org.egothor`. The existing `savrita-processor` artifact is for compilation. See [Getting Started](docs/getting-started.md).
