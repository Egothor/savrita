# Widget reference

[Documents](../documents.md) introduces the plain-text editor, log viewer, session clipboard and document file dialogs.

The [gallery previews](../gallery.md) show the controls in a running Savrita window. The [state comparisons](states.md) show how changing values and settings affects the same view. Use the reference below to reproduce a view, inspect its state or change its appearance.

See [listeners and capabilities](../listeners.md#event-catalogue) for shared interfaces, payloads and passive views.

## Find a widget

### Commands and windows

[Application shells](../applications.md) · [Desktop workspace](../workspace.md)

[Button](button.md) · [Action bar](actions.md) · [Menu](menu.md) · [Status bar](statusbar.md) · [Status reading](status.md) · [Command palette](../commands.md#discovery-and-activation) · [Forms](../forms.md) · [Typed drafts](../forms.md#typed-draft) · [Generated record forms](../annotations/forms.md) · [Windows](window.md) · [Modal dialogs](dialogs.md) · [Preferences](preferences.md)

### Text and form fields

[Single-line text field](input.md) · [Password field](password.md) · [Multiline text field](memo.md) · [CheckBox](check.md) · [Toggle](toggle.md) · [Radio buttons](radio.md) · [Selection list](list.md) · [Fixed combo box](combo.md) · [Editable combo box](editable.md) · [Inline selector](select.md) · [Number spinner](number.md) · [Slider](slider.md) · [DatePicker](calendar.md)

### Collections

[Editable text table](table.md) · [Local tree](tree.md) · [File picker](file.md) · [File selection status](selection.md) · [Virtual list](virtual-list.md) · [Virtual table](virtual-table.md) · [Virtual tree](virtual-tree.md)

### Layouts and drawing

[Java 2D canvas](drawing-canvas.md) · [ImageView](image-view.md) · [Graphics installation and terminal compatibility](../graphics.md)

[Rows](rows.md) · [Columns](columns.md) · [Flow](flow.md) · [Grid](grid.md) · [Dock](dock.md) · [Group](group.md) · [Stack](stack.md) · [Canvas layout](canvas.md) · [Custom View and drawing canvas](custom-view.md) · [Surface](surface.md)

### Navigation

[Scroll bar](scroll-bar.md) · [Horizontal scrolling](horizontal.md) · [Vertical scrolling](scroll-vertical.md) · [Tabs](tabs.md) · [SplitPane](split-pane.md) · [Workspace layout](workspace.md)

### TextChart and percentage gauges

`TextChart` stores a series or a gauge reading. Choose a plot by its kind. `LineGauge` and `Controls.progress` read a live supplier.

[Dual trend](chart-trend.md) · [Horizontal bar chart](chart-bars.md) · [Line chart](chart-line.md) · [Scatter chart](chart-scatter.md) · [Column chart](chart-columns.md) · [Mirrored columns](chart-mirror.md) · [Sparkline](spark.md) · [Percentage gauges](gauge.md) · [Progress indicator](progress.md)

### Text and activity

[Label](label.md) · [Plain text](text.md) · [Labelled value](value.md) · [Paragraph](paragraph.md) · [Syntax highlighting](syntax.md) · [Error display](error.md) · [Busy indicator](busy.md) · [Spinner](spinner.md) · [Wave text](wave.md) · [Logo](logo.md) · [Separator](separator.md)

[Widget styles](styling.md) cover the theme grammar, selectors and shared defaults.

### Document views

[DocumentEditor](../documents.md#editing) · [DocumentViewer](../document-viewer.md) · [File dialogs](../document-files.md) · [RichTextViewer](../rich-text.md) · [HelpBrowser](../help-browser.md) · [Markdown preview](../markdown.md)

## Build a view tree

The examples use Java 25. Import standard widgets from `org.egothor.savrita.ui` and optional Java 2D widgets from `org.egothor.savrita.graphics`. Import the relevant JDK types and, for data sources, `org.egothor.savrita.data`. Snippets that refer to an existing `root` or `data` assume a live `Root` or `Resources` controller on the calling thread.

```java
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Root;

Controls.NumberField volume = Controls.slider("Volume", 0, 100, 65);
Node panel = Node.rows("audio",
        Node.leaf("volume", volume).size(1, 1, 0),
        Node.leaf("level", Controls.progress(volume::value)).size(1, 1, 0));
Root root = new Root(panel, "volume", 20, 2, new Theme("split { separation: none }"));
```

The slider starts at 65. The progress view reads the current value during painting. The initial focus ID is `volume`. Pass the root to `Session.run(screen, root)` for a blocking local session. Use `Session.run(timedScreen, data, root)` for asynchronous work, live updates and animation. The session closes the transferred view and screen, and the timed overload also closes the controller.

## Shared conventions

- **Ownership.** Build a fresh widget for each leaf. Hand the completed tree to a root or window once. A command, a scroll model or a selection can serve multiple independent views. The root owns the views and releases them on removal or closure.
- **Threading.** Configure, read and mutate controls on the creating UI thread. Suppliers used during painting should return promptly from local state. For a change originating on another thread, post the update through `Resources.post` and check its boolean result. Call `root.invalidate()` on the owner thread when an external change affects presentation or command availability.
- **Sizes.** Layout uses terminal cells. Text limits use UTF-16 code units unless stated otherwise. Names used as node IDs start with an ASCII letter and use ASCII letters, digits, underscores or hyphens thereafter. IDs are unique within a tree. The root admits up to 16 trees, 256 nodes in total and 32 levels per tree.
- **Captions.** The common caption check accepts nonblank strings of at most 128 UTF-16 units. Specific controls may impose stricter limits. A narrow allocation clips the painted result.
- **Focus.** Tab and Shift+Tab traverse eligible targets. `root.visible(id, false)` hides a branch and `root.enabled(id, false)` prevents interaction with it. `root.focus(id)` selects an eligible target in the active scope. A window default handles Enter after the focused control and enclosing handlers decline it.
- **Pointer input.** Clicks, wheel movement and dragging require a mouse-capable screen profile. Widget hit coordinates are relative to the content origin. `root.click(x, y)` uses absolute screen coordinates.

The gallery groups each sample with a caption and a blank row. Its outer vertical scroll region uses a three-cell wheel step. Use keyboard navigation within a sample to exercise its own scrolling behavior.

## States, listeners and transitions

The widget pages describe the actual capabilities. View itself has no general value or activation listener. Observe the specific capability or the root for effective focus and exposure. Attachment and invalidation are lifecycle hooks.

**Registration** `Root.observeFocus`, `Root.observeNodes`. See the exact signatures, event fields and Java examples in [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Other --> Focused : focus eligible target or traverse / FocusChange if target differs
    Focused --> Other : move or restore focus / FocusChange if target differs
```
