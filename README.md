# Savrita

**Build interactive terminal applications in Java 25.**

Savrita gives your application a full-screen interface for the work that follows a command. Operators can browse records, edit a form, watch live data and confirm a change without leaving the terminal.

![Savrita queue monitor showing utilization history and the last known reading after a connection loss](docs/assets/screens/monitoring.webp)

## What you can build

- **Live dashboards** that update charts and gauges as readings arrive. When a refresh fails, you can keep the last successful reading visible and mark it as stale.
- **Record editors** with validated fields, keyboard shortcuts and confirmation dialogs. Optional annotations let you generate an editor from a Java record.
- **Large data browsers** with paged tables, lists and trees. Fetch visible rows on demand and jump directly to a known offset in an indexed source.
- **Operator consoles** that track the outcome of a command. When a reply is lost, Savrita can guard against duplicate submission within the session while your application checks the original result.

## Built for the terminal

Compose reusable [widgets](docs/widgets/index.md) into layouts that adapt to window size. Style them with themes and choose Unicode or ASCII, color or monochrome. The Linux JLine adapter supports keyboard navigation and optional mouse input.

Test the same interface in memory. [Automation](docs/automation.md) lets you send input, resize the screen, advance pending work and inspect SVG snapshots without opening a terminal.

**[Build your first application](docs/getting-started.md)** · [Explore the gallery](docs/gallery.md) · [See the data examples](docs/data/index.md)

Savrita is available under the [BSD 3-Clause License](LICENSE).
