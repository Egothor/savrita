# Observe committed changes with a typed listener

Use `@Listen` on an instance method to connect it to a typed observation. The [processor](processor.md) checks the source, channel and event at compilation. The generated companion registers the callbacks on the owner thread. Registration has no replay. Read the initial state explicitly when needed.

## Observe a status line

Save this example as `src/main/java/demo/Tracker.java`. The first update presents the line. A second unchanged update leaves the count at one.

```java
package demo;

import java.util.List;
import org.egothor.savrita.annotation.Listen;
import org.egothor.savrita.layout.Rect;
import org.egothor.savrita.render.Palette;
import org.egothor.savrita.style.Theme;
import org.egothor.savrita.ui.Controls;
import org.egothor.savrita.ui.Node;
import org.egothor.savrita.ui.Observation;
import org.egothor.savrita.ui.Root;
import org.egothor.savrita.ui.StatusBar;

public final class Tracker {
    final StatusBar status = new StatusBar(new StatusBar.Layout(
            List.of(new StatusBar.Text("hint", () -> "Ready")), List.of()));
    private int changes;

    @Listen(source = "status", channel = "observeLine")
    void presented(StatusBar.LineChange event) {
        changes++;
    }

    public static void main(String[] args) {
        Tracker tracker = new Tracker();
        Node tree = Node.rows("screen", Node.leaf("name", Controls.input("Name")),
                Node.leaf("status", tracker.status).size(1, 1, 0));
        try (Root root = new Root(tree, "name", 1, 1, new Theme(""));
             Observation.Subscription binding = TrackerListeners.bind(tracker, root)) {
            Rect box = new Rect(0, 0, 32, 8);
            root.update(box, Palette.MONO);
            root.update(box, Palette.MONO);
            if (tracker.changes != 1) {
                throw new AssertionError(tracker.changes);
            }
        }
    }
}
```

The direct equivalent of the registration is
`root.own(tracker.status, () -> tracker.status.observeLine(tracker::presented))`.
Both paths use the same event, owner and attachment lifetime.

## Select the source

| Attribute | Default | Meaning |
| --- | --- | --- |
| `source` | `""` | The supplied root, or the name of an accessible instance field or parameterless accessor. In desktop and event applications, `app.menu` and `app.statusBar` select the shell surfaces. |
| `channel` | Required | Exact public `observe…` method accepting a `Consumer<E>` and returning `Observation.Subscription`. |
| `control` | `""` | A scoped layout ID for the root or a component name for a generated record draft. |
| `order` | `0` | Unique nonnegative registration position in this controller. Positions are independent of action placement. |

The handler accepts exactly one event of type `E`, returns `void`, and declares no exceptions. Use an accessible, unambiguous instance method. Repeat `@Listen` to connect one handler to distinct sources. Give each declaration a different order.

For a root layout, use `@Listen(channel = "observeTabs", control = "pages")`. For a generated `Draft<Profile> draft` with a string component `name`, use `@Listen(source = "draft", control = "name", channel = "observeText")`. The generated code obtains the field through `draft.control("name", Controls.Field.class)` and subscribes through `textChanges()`. The processor derives the capability from the record component. The live root checks dynamic layout IDs when registration runs.

Use `observeSecret` for confidential input. The processor rejects `observeText` on a declared `@Secret` field. If a factory supplies a password field dynamically, the control enforces the same restriction at runtime. Secret events omit text and length. Validation and access observations remain available.

## Own the registration

A generated window binds after opening. An application binds while creating its shell. For a separately assembled tree, call `OwnerListeners.bind(owner, root)` after attachment. The application companion uses `OwnerListeners.bind(owner, app)`. Registration starts at that call. A listener cannot receive the earlier opening transition.

The returned handle closes registrations in reverse order. A failed installation releases earlier registrations before propagating the failure. Close the handle on the owner thread for early removal. Repeated closure is harmless.

- A view registration belongs to its exact occurrence in a root scope. Replacement, removal and scope disposal retire it. Reattaching the same view requires a fresh binding.
- A model registration belongs to its caller. Transfer a binding to `root.own(binding)` for session disposal or `window.own(binding)` for window disposal. A shared selection can outlive a view.
- A direct `StatusBar.observeLine` or `observeItem` call gives its caller an independent handle. A manual registration can survive detachment. Use `root.own(view, supplier)` to tie it to the view instead.

A transition takes a membership snapshot. Closing a handle during delivery leaves that snapshot intact. Retiring the attachment also suppresses its stale queued notices. The [delivery rules](../listeners.md#delivery-and-lifetime) describe ordering, nested mutations and failure isolation.

### Attachment lifetime

```mermaid
stateDiagram-v2
    [*] --> Attached: Root creates a view occurrence
    Attached --> Bound: own validates source and subscribes / silence
    Bound --> Bound: committed change / typed event
    Bound --> Attached: explicit close / silence
    Bound --> Retired: replace, remove or close scope / retire handles
    Attached --> Retired: detach / silence
    Retired --> Attached: fresh attachment / new generation
```

A failed registration unwinds earlier handles and emits no setup event. The current callback snapshot finishes in order. A queued notice from the retired generation cannot reach a new attachment. A separately owned manual status listener keeps its registration. An unchanged update produces no line or item event.

## Channel matrix

The handler parameter follows each arrow. All types below belong to `org.egothor.savrita.ui`. The [listener index](../listeners.md) describes the payloads and transitions.

| Source | Channel and event |
| --- | --- |
| `StatusBar` | `observeLine` → `StatusBar.LineChange`<br>`observeItem` → `StatusBar.Event` |
| `Controls.Check` | `observeBoolean` → `Observation.BooleanChange`<br>`observeAccess` → `Observation.Access` |
| `Root` | `observeFocus` → `Observation.FocusChange`<br>`observeScope` → `Observation.ScopeChange`<br>`observeNodes` → `Observation.NodeChange`<br>`observeWindows` → `Observation.WindowChange`<br>`observeDialogs` → `Observation.DialogOutcome`<br>`observeCommands` → `Observation.Activation` |
| `Root` with `control` | `observeStack` → `Observation.StackChange`<br>`observeDivider` → `Observation.DividerChange`<br>`observeTabs` → `Observation.TabChange`<br>`observeScroll` → `Observation.ScrollChange` |
| `Controls.ActionBar` | `observeActivation` → `Observation.Activation` |
| `Controls.Menu` | `observeInteractions` → `Observation.MenuChange`<br>`observeItems` → `Observation.ItemChange` |
| `TextField` (ordinary) | `observeText` → `Observation.TextChange`<br>`observeValidation` → `Observation.Validation`<br>`observeAccess` → `Observation.Access` |
| `TextField` (confidential) | `observeSecret` → `Observation.SecretChange`<br>`observeValidation` → `Observation.Validation`<br>`observeAccess` → `Observation.Access` |
| `Controls.Choice` | `observeSelection` → `Observation.ChoiceChange`<br>`observeText` → `Observation.TextChange`<br>`observeValidation` → `Observation.Validation`<br>`observeAccess` → `Observation.Access`<br>`observeViewport` → `Observation.ListViewportChange` |
| `Controls.NumberField` | `observeInt` → `Observation.IntChange`<br>`observeGestures` → `Observation.Gesture` |
| `TriStateCheck` | `observeState` → `Observation.TriStateChange` |
| `DatePicker` | `observeDate` → `Observation.DateChange` |
| `Form` | `observeFocus` → `Form.FocusChange`<br>`observeValidation` → `Observation.Validation`<br>`observeForm` → `Observation.FormChange` |
| `InputForm` | `observeForm` → `Observation.FormChange` |
| `Draft<Profile>` and its controls | `observeForm` → `Observation.FormChange`<br>`observeText` → `Observation.TextChange`<br>`observeAccess` → `Observation.Access`<br>`observeValidation` → `Observation.Validation`<br>`observeBoolean` → `Observation.BooleanChange`<br>`observeInt` → `Observation.IntChange`<br>`observeGestures` → `Observation.Gesture`<br>`observeSelection` → `Observation.ChoiceChange`<br>`observeViewport` → `Observation.ListViewportChange` |
| `Virtual` | `observe` → `Virtual.Change` |
| `Virtual.Selection` | `observe` → `Virtual.Selection.Change` |
| `Tree` | `observe` → `Tree.Change` |
| `TextTable` | `observe` → `TextTable.Change` |
| `ScrollBar` | `observe` → `ScrollBar.Change` |
| `ScrollBar.ObservableModel` | `observeRange` → `ScrollBar.RangeChange` |
| `Paragraph` | `observeParagraph` → `Paragraph.Change` |
| `ErrorDisplay` | `observeDetails` → `ErrorDisplay.DetailsChanged` |
| `TextChart` | `observeChart` → `TextChart.Change` |
| `AnimatedView` | `observeActivity` → `AnimatedView.ActivityStateChanged` |
| `DocumentViewer` | `observe` → `DocumentSurface.Change`<br>`observePresentation` → `DocumentSurface.PresentationChange`<br>`observeViewer` → `DocumentViewer.Change` |
| `DocumentEditor` | `observe` → `DocumentSurface.Change`<br>`observePresentation` → `DocumentSurface.PresentationChange`<br>`observeEdits` → `DocumentEditor.Edit` |
| `RichTextViewer` | `observe` → `DocumentSurface.Change`<br>`observePresentation` → `DocumentSurface.PresentationChange`<br>`observeRich` → `RichTextViewer.Change` |
| `HelpBrowser` | `observe` → `HelpBrowser.Change` |
| `DocumentFiles` | `observe` → `DocumentFiles.Change`<br>`observePicker` → `DocumentFiles.PickerChange`<br>`observeListing` → `DocumentFiles.ListingChange` |
| `FilePicker` | `observe` → `FilePicker.Change`<br>`observeListing` → `FilePicker.ListingChange`<br>`observeViewport` → `Observation.ListViewportChange` |
| `TextClipboard` | `observe` → `TextClipboard.Change` |
| `HostClipboard` | `observe` → `HostClipboard.Change` |

The same declarations work on a suitable interface such as `TextChanges`, `SecretChanges`, `FormChanges`, `BooleanValue`, `IntValue`, `TriStateChanges` or `SelectionChanges`. Supply the actual source and retain its handle when the interface represents a separate model.

[Document observations](../listeners-documents.md) cover D01–D09. [Rich documents and help](../listeners-rich.md) cover D10–D12. Link actions use the ordinary application callback. The rich viewer or help browser publishes the outcome. A pure Markdown parse has no observer.

The public data package exposes snapshots, operation outcomes and per-call progress. For instance, `SpillableRecordStore.sorted` takes a `LongConsumer` for the sort itself. `Resources.releaseOnRetirement` registers cleanup. These operations have no independent typed observation channel. Use the picker or document controller for UI adoption and disposition events.

Legacy synchronous pairs such as `Button.addListener`, `Controls.ActionBar.addSelectionListener`, `Root.Window.addGeometryListener` and `Root.Window.addFrameListener` remain direct APIs. Pair the corresponding removal with the same callback. Use `observeCommands` for routed command outcomes and `observeWindows` for window lifecycle changes. A highlight, raw key, paint pass, or passive text supplier creates no new observation.
