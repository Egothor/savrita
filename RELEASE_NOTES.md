# Savrita 0.9.1

Savrita provides a compositional Java 25 API for terminal applications. Build an event-driven menu, guide a user through sequential dialogs, start with a desktop shell or supply a custom canvas. These configurations share the session loop and rendering pipeline. The optional system menu supports application-defined handlers and deferred graceful exit.

- Compose layered windows, modal dialogs, controls and status bars. Choose themes and glyph sets independently, including restricted character profiles.
- Validate forms and generate record editors, commands and bindings at compile time. Single-line editors support configurable UTF-16 limits up to 128 units and an inverted caret.
- Observe committed transitions with typed listeners. The widget reference documents payloads, ordering, subscription lifetime and state diagrams.
- Use asynchronous resources and paged lists, tables and trees for bounded retrieval. Charts, gauges and activity indicators display live and stale readings.

## Compatibility and security

Password fields reject both String value operations with `IllegalStateException`. Use `setSecret`, `copySecret` and `clearSecret`. Clear caller-owned arrays after use. Framework clearing covers its own buffers. Other copies may exist in the application, JVM, terminal or operating system. See [confidential input](docs/widgets/password.md).

## Qualification boundaries

The terminal adapter was qualified on Linux. Other platforms remain unverified. Unicode widths and Braille depend on the emulator and font. Use a supported full-screen terminal and choose a suitable [profile](docs/sessions.md). Disabled controls in Retro and Legacy can have reduced contrast. The review establishes no accessibility-standard certification.

The two runtime artifacts are `savrita-core` and `savrita-terminal` under `org.egothor`. The existing `savrita-processor` artifact is for compilation. See [Getting Started](docs/getting-started.md).
