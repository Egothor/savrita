# Listeners and capabilities

Try a [typed listener in Counter](counter-form.md) to observe a completed command.

[Document listeners](listeners-documents.md) cover navigation, editing, search, clipboard and persistence.

Subscribe to a specific control or root when another part of the application needs to react to a change. For example, update a status hint as a menu highlight moves. Keep the operation itself in the command. The [workbench](examples.md#modern-workbench-interaction) uses this pattern for help, dependent fields and guarded actions.

## What changed?

| Term | Meaning |
| --- | --- |
| Focus | The input target in the active scope. A modal temporarily takes control. |
| Highlight | The current option, row or command under navigation. A disabled command can still be highlighted. |
| Preview | A provisional highlight while a popup is open. Escape restores the prior choice. |
| Commitment | The value or key accepted by the control. Some controls commit on movement. A repeated explicit acceptance can report an action without a value change. |
| Activation | An attempt to run a command. An available command can complete or fail, a disabled one can be denied and a gesture can be cancelled. |
| Model event | A change in the data or presentation state. A successful command can start asynchronous work whose outcome arrives later. |

## Observe a shared capability

This complete Java 25 example uses the core artifact. Save it as `Observe.java` and run `java -cp "core/build/libs/savrita-core-$(./gradlew -q printVersion).jar" Observe.java` after `./gradlew :core:jar`. It prints one line for each of four actual changes. The repeated assignment and the change after removal produce no output.

```java
import org.egothor.savrita.ui.*;

public class Observe {
    static Observation.Subscription watch(BooleanValue flag) {
        return flag.observeBoolean(change -> System.out.println(change.current()));
    }

    static Observation.Subscription watch(IntValue reading) {
        return reading.observeInt(change -> System.out.println(change.current()));
    }

    public static void main(String[] args) {
        var archived = Controls.checkbox("Archived", false);
        var alerts = new Toggle("Alerts", true);
        var retries = Controls.spinner("Retries", 0, 10, 2);
        var load = Controls.slider("Load", 0, 100, 65);
        try (var a = watch(archived);
             var b = watch(alerts);
             var c = watch(retries);
             var d = watch(load)) {
            archived.checked(true);
            archived.checked(true);
            alerts.checked(false);
            retries.value(3);
            load.value(70);
        }
        archived.checked(false);
    }
}
```

| Capability | Consumers and limits |
| --- | --- |
| `View` | Common rendering and lifecycle. Focus, editing and interaction depend on the view. |
| `BooleanValue` | `Controls.Check`, `CheckBox` and `Toggle` expose `checked()` and `observeBoolean`. Use `TriStateChanges` for `TriStateCheck` and its separate mixed state. |
| `IntValue` | Spinner and slider share `Controls.NumberField`, `value()` and `observeInt`. Gauges display readings. |
| `TextChanges` | Obtain `textChanges()` from a plain or multiline field or editable choice. For a password use `secretChanges()` and `SecretChanges`. |
| `SelectionChanges` | Local radio, list, combo and inline selector share `highlight()`, `committedOptions()` and `observeSelection`. Remote views use stable keys through `Virtual.Selection`. |
| `FormChanges` | `InputForm`, `Draft` and `Form` expose `observeForm`. See [generated forms](annotations/forms.md) for binding and candidate validation. |
| `ScrollBar.Model` | A linked bar uses the owner's range. `ObservableModel` adds `observeRange`. Cursor pages may have no absolute extent. |
| `Command` | Buttons, action bars, menus, status items and shortcuts can share a command. Observe routed outcomes once on the root. |

The default observation methods on older third-party implementations of `BooleanValue`, `IntValue` and `Controls.ActionBar` can throw `UnsupportedOperationException`. Use the built-in controls or implement the corresponding observation contract.

## Delivery and lifetime

Register, mutate and close on the UI owner thread. New typed observers return an `Observation.Subscription`. Read the current state explicitly because registration has no replay. Most typed signals combine equal callbacks into one registration. Closing either handle removes it. Each typed status subscription instead has independent ownership. Repeated close is safe. Detachment or owner closure retires the affected registrations. A retired page generation cannot deliver a late result. Standalone Form registrations live until closed. Virtual.Selection is shared across views, so close its subscription explicitly. Closing one view does not remove a shared model listener.

Use [declarative listeners](annotations/listeners.md) for compile-time registration. The generated view bindings use `root.own(view, supplier)` to validate the current attachment before registering. A direct status subscription survives detachment until closed unless transferred to the attachment. Use `root.own(handle)` or `window.own(handle)` for session or window ownership of a shared model listener.

An actual transition captures the current listeners in registration order. Adding or removing one during delivery affects later snapshots. A batched transition completes before its notices run. If a callback changes another value, nested notices follow in FIFO order before the next external input. Read the event snapshot for the original transition. Live state may already have advanced. Runtime exceptions from a typed observer are logged by class and remaining callbacks continue. The mutation budget limits causal depth to 16, observer-induced admissions to 128 and pending admissions at 1,024 queued notices.

Where supplied, `Observation.Target` identifies the root scope, node ID and attachment generation. Standalone controls can have a null target. `Observation.Cause` distinguishes keyboard, pointer, programmatic, binding, layout, lifecycle and unknown origin. Actual layout changes can affect exposure and ranges. Repainting, animation ticks and repeated equivalent assignments do not create state changes. Observation itself issues no page requests.

Typed callbacks return void. They cannot consume input, veto a transition or change routing. Use the existing `Node.onInput(Predicate<Screen.Input>)` and `View.handle` routes for input handling. Post worker results through [Resources](data/resources.md#ownership-and-the-event-loop).

### Compatibility listeners

Existing add/remove callbacks remain synchronous and can propagate exceptions. Button, action selection, menu and legacy status registrations deduplicate. Window geometry and frame listeners permit duplicate registrations and remove one at a time. Button press precedes the command and release reports the result. A menu delivers origin before ancestors. A successful leaf dismisses its hierarchy before invocation, then reports activation. Compatibility callbacks are removed with the matching remove method and the same callback. Keep their lifetime within that of the owner. The status bar reports its initial or changed line before removed items in previous order and added or changed items in current order. A clock update affects the item only.

### Confidential data

Plain text observations can contain up to 128 UTF-16 units per value. Local option deltas use caption IDs from a set of up to 256 choices. Treat both as application data. Avoid logging event objects. A password change carries only a capability, attachment and cause. Access the value only in the authorized application operation. Validation uses safe codes. Keep secrets, raw rejected input, lengths and caret positions out of diagnostics. Screenshots can reveal the number of masking characters. Use synthetic values and restrict [capture permissions](automation.md).

## Event catalogue

Each row names the registration or the upstream model to observe. The [signature reference](#listener-signatures-and-examples) covers the exact callbacks and payloads. The [component matrix](#component-matrix) identifies each page and passive boundary. Follow the widget links for controls, settings and examples. A passive view reads its supplier during presentation. Subscribe to the application model when the reading changes.

| Row | Family | Registration | Payload and boundary |
| --- | --- | --- | --- |
| 1 | [Root, focusable controls](widgets/window.md), [states](widgets/states.md) | `Root.observeFocus`, `Root.observeScope` | Previous and current targets or scopes, including overlay restoration. Read `focusTarget()` and `activeScope()` for initial state. |
| 2 | [Node/control availability, visibility](widgets/states.md) | `Root.observeNodes` | Effective enabled and exposed state after reconciliation. Visibility requires an exposed cell. Disabling a target can move focus. |
| 3 | [Window](widgets/window.md) | `Root.observeWindows`, `Window.addGeometryListener`, `Window.addFrameListener` | Open, activate, deactivate, close, zoom and restore. Actual bounds changes and frame gestures have independent callbacks. |
| 4 | [Command](widgets/actions.md) | `Root.observeCommands` | One routed outcome with originating surface, command ID and result. A direct `Command.invoke()` outside routing is independent. |
| 5 | [Button](widgets/button.md) | `Button.addListener` | PRESSED precedes invocation. RELEASED_WITH_ACTION or RELEASED_WITHOUT_ACTION carries the source and reason. A thrown command reports FAILED then propagates. |
| 6 | [ActionBar](widgets/actions.md) | `ActionBar.addSelectionListener`, `ActionBar.observeActivation` | Selection changes after assignment, including unavailable commands. Activation reports actual invocation or capture cancellation. |
| 7 | [Menu/submenu](widgets/menu.md) | `Menu.observeInteractions`, `Menu.observeItems` | Level, ID, old and new highlight, opening, closure, dismissal and activation. Item sampling reports effective availability and check or radio changes. Opening a submenu does not run its parent. |
| 8 | [StatusBar](widgets/statusbar.md) | `StatusBar.observeLine`, `StatusBar.observeItem` | Line mode and layout, item text and availability. ADDED, CHANGED, REMOVED, ACTIVATED, MENU_OPENED and MENU_CLOSED. |
| 9 | [Message/confirmation/error dialog](widgets/window.md), [error](widgets/error.md) | `Root.observeDialogs` | Confirmed, cancelled or dismissed at removal. A confirmation action runs once after dismissal. |
| 10 | [Single-line](widgets/input.md) and [multiline](widgets/memo.md) text fields | `TextChanges.observeText`, `Field.observeValidation`, `Field.observeAccess` | Text, grapheme caret, line and cell viewport, validation and access. Enter can defer to the window. No independent selection range. |
| 11 | [Password field](widgets/password.md) | `SecretChanges.observeSecret`, `Field.observeValidation`, `Field.observeAccess` | Redacted change, safe validation code, enabled and read-only state. Generic text observation is unavailable. |
| 12 | [CheckBox](widgets/check.md) | `BooleanValue.observeBoolean`, `TriStateChanges.observeState` | Previous and current state. Activating MIXED selects CHECKED. Programmatic changes share the same transition. |
| 13 | [Toggle](widgets/toggle.md) | `BooleanValue.observeBoolean` | Committed on or off state. Focus alone leaves the switch unchanged. |
| 14 | [Radio buttons](widgets/radio.md) | `SelectionChanges.observeSelection` | Highlight and immediate option selection. Movement can commit a radio option. |
| 15 | [Selection list](widgets/list.md) | `SelectionChanges.observeSelection` | Highlight, selected membership and option changes. A multiple list reports added and removed IDs separately from movement. |
| 16 | [Fixed combo](widgets/combo.md) | `SelectionChanges.observeSelection` | Popup serial, OPENED, HIGHLIGHT, SELECTION, COMMITTED, PREVIEW_CANCELLED, CLOSED and OPTIONS as applicable. Cancellation reports actual rollback. |
| 17 | [Editable combo](widgets/editable.md) | `SelectionChanges.observeSelection`, `TextChanges.observeText`, `Choice.observeValidation` | Popup and selection events plus editing and validation. Free text can have no committed option. |
| 18 | [Inline selector](widgets/select.md) | `SelectionChanges.observeSelection` | Immediate selection and option refresh. Moving past an endpoint produces no new selection. |
| 19 | [Number spinner](widgets/number.md) | `IntValue.observeInt` | Previous and current bounded integer. Clamping to the current value produces no change. |
| 20 | [Slider](widgets/slider.md) | `IntValue.observeInt`, `NumberField.observeGestures` | Bounded steps and pointer STARTED, FINISHED or CANCELLED. Cancellation preserves already committed steps. |
| 21 | [DatePicker](widgets/calendar.md) | `DatePicker.observeDate` | Old and new highlight, selected date and marks. Visible month follows the highlight. Modern navigation separates highlight and commitment. |
| 22 | [Form/InputForm/Draft/generated forms](forms.md) | `FormChanges.observeForm` | DIRTY and DIAGNOSTICS changes, then actual validation, acceptance, submission, application, failure or cancellation milestones. Errors identify fields. Local success does not establish persistence. |
| 23 | [TextTable](widgets/table.md) | `TextTable.observe` | Active cell, rectangle selection, edit start, commit or cancellation, insertion, columns and viewport. Stable row identity and bounded endpoints. |
| 24 | [Local Tree](widgets/tree.md) | `Tree.observe` | Local selection, expansion, collapse and viewport. Selection identifies the active node. |
| 25 | [FilePicker](widgets/file.md) | `FilePicker.observe`, `FilePicker.observeViewport`, `FilePicker.observeListing` | Directory request, discovery, sorting, filtering, presentation, page adoption, resolution or failure, highlight and selection. Observe the accepted generation. |
| 26 | [File selection status](widgets/selection.md) | `FilePicker.observe` | Passive status follows the accepted name within its scope. Moving the highlight leaves it unchanged. |
| 27 | [VirtualList](widgets/virtual-list.md) | `Virtual.observe`, `Virtual.Selection.observe` | Active entry, selection, viewport, page, query, scope, refresh and retry. Shared selection uses a stable key. Page state includes generation and position. |
| 28 | [VirtualTable](widgets/virtual-table.md) | `Virtual.observe`, `Virtual.Selection.observe` | Shared paging and selection plus column metadata. Indexed seeks report requests and outcomes. Rows are read-only. |
| 29 | [VirtualTree](widgets/virtual-tree.md) | `Virtual.observe`, `Virtual.Selection.observe` | Shared paging plus descent and ascent with parent, depth and cursor identity. |
| 30 | [Scroll bar](widgets/scroll-bar.md), [horizontal](widgets/horizontal.md) and [vertical](widgets/scroll-vertical.md) regions | `ScrollBar.observe`, `ObservableModel.observeRange`, `Root.observeScroll` | Axis, range or viewport and drag lifecycle. Observe remote seek results on the virtual view. |
| 31 | [Tabs](widgets/tabs.md) | `Root.observeTabs` | TabSelection and TabAvailability. Qualified page IDs include layout fallback. Observe focus separately. |
| 32 | [Dual trend](widgets/chart-trend.md), [bars](widgets/chart-bars.md), [line](widgets/chart-line.md), [scatter](widgets/chart-scatter.md), [columns](widgets/chart-columns.md), [mirror](widgets/chart-mirror.md), [sparkline](widgets/spark.md) | `TextChart.observeChart` | DataChanged carries series, generation, counts and a half-open changed interval. AxesChanged and RenderModeChanged describe explicit settings. No sample arrays or point selection. |
| 33 | [Progress](widgets/progress.md), [stored and line gauges](widgets/gauge.md) | `TextChart.observeChart` | Stored gauge ValueChanged and FormatChanged. Progress and LineGauge read suppliers. |
| 34 | [Label](widgets/label.md), [plain text](widgets/text.md), [labelled value](widgets/value.md) | Application binding | Labels, plain text, labelled values and status are passive. |
| 35 | [Paragraph](widgets/paragraph.md), [syntax highlighting](widgets/syntax.md) | `Paragraph.observeParagraph`, `ObservableModel.observeRange` | Revision, setting, lengths and viewport. Syntax highlighting is a strategy without token events. |
| 36 | [ErrorDisplay](widgets/error.md) | `ErrorDisplay.observeDetails`, `ObservableModel.observeRange` | Disclosure and viewport. Diagnostic contents stay private. |
| 37 | [Busy indicator](widgets/busy.md), [spinner](widgets/spinner.md) | `AnimatedView.observeActivity` | Pause and interval changes. Observe supplied busy state upstream. |
| 38 | [WaveText](widgets/wave.md), [logo](widgets/logo.md) | `AnimatedView.observeActivity` | Wave scheduling changes. Logo is passive. |
| 39 | [Separator](widgets/separator.md) | Theme | Passive decoration without a focus or activation event. |
| 40 | [DrawingCanvas](widgets/drawing-canvas.md) | `DrawingCanvas.onPoint` | Optional primary click reports logical x and y. No keyboard focus or activation event. |
| 41 | [ImageView](widgets/image-view.md) | Application model | Passive image with no input or change listener. |

## Listener signatures and examples

Jump to [layout and windows](listeners-layout.md), [commands and status](listeners-commands.md), [fields and forms](listeners-fields.md), [collections](listeners-collections.md), [displays](listeners-displays.md), [generated controls](listeners-generated.md), [documents](listeners-documents.md) or [rich text](listeners-rich.md). For desktop selection see [workspace changes](workspace.md#observe-selection).

The chapters use simple names from `org.egothor.savrita.ui` and `java.util.function.Consumer`. Each example wraps a caller-supplied operation and removes the listener even if the operation fails. Use an operation that includes the relevant update or layout. In a long-running session, keep the subscription until the owner closes. The [delivery rules](#delivery-and-lifetime) apply to every scoped registration. The legacy add/remove pairs use synchronous callbacks. A target includes its scope, node ID and attachment generation. A null target means standalone use. Causes include keyboard, pointer, programmatic, binding, layout, lifecycle and unknown origin.

### Root focus, exposure and windows

[Signatures, payloads and example](listeners-layout.md#root-focus-exposure-and-windows)

### Tabs, stacks, dividers and scroll regions

[Signatures, payloads and example](listeners-layout.md#tabs-stacks-dividers-and-scroll-regions)

### Commands and action bars

[Signatures, payloads and example](listeners-commands.md#commands-and-action-bars)

### Button gestures

[Signatures, payloads and example](listeners-commands.md#button-gestures)

### Menu interaction and sampled items

[Signatures, payloads and example](listeners-commands.md#menu-interaction-and-sampled-items)

### Status line and items

[Signatures, payloads and example](listeners-commands.md#status-line-and-items)

### Window frame and geometry

[Signatures, payloads and example](listeners-layout.md#window-frame-and-geometry)

### Ordinary text, confidential edits and validation

[Signatures, payloads and example](listeners-fields.md#ordinary-text-confidential-edits-and-validation)

### Local access and effective availability

[Signatures, payloads and example](listeners-fields.md#local-access-and-effective-availability)

### Boolean and three-state controls

[Signatures, payloads and example](listeners-fields.md#boolean-and-three-state-controls)

### Choice highlights, membership and viewports

[Signatures, payloads and example](listeners-fields.md#choice-highlights-membership-and-viewports)

### Integer values and slider capture

[Signatures, payloads and example](listeners-fields.md#integer-values-and-slider-capture)

### Calendar

[Signatures, payloads and example](listeners-fields.md#calendar)

### Standalone form and validated drafts

[Signatures, payloads and example](listeners-fields.md#standalone-form-and-validated-drafts)

### Local grid

[Signatures, payloads and example](listeners-collections.md#local-grid)

### Local tree

[Signatures, payloads and example](listeners-collections.md#local-tree)

### File picker

[Signatures, payloads and example](listeners-collections.md#file-picker)

### Virtual collections and shared keys

[Signatures, payloads and example](listeners-collections.md#virtual-collections-and-shared-keys)

### Scroll bars and linked models

[Signatures, payloads and example](listeners-displays.md#scroll-bars-and-linked-models)

### Charts and stored gauges

[Signatures, payloads and example](listeners-displays.md#charts-and-stored-gauges)

### Paragraph and error disclosure

[Signatures, payloads and example](listeners-displays.md#paragraph-and-error-disclosure)

### Animation scheduling

[Signatures, payloads and example](listeners-displays.md#animation-scheduling)

### Concrete implementations and generated controls

[Signatures, payloads and example](listeners-generated.md#concrete-implementations-and-generated-controls)

## Component matrix

[Find a widget, its state diagrams and its observation boundary](listeners-matrix.md#component-matrix).

For rich documents, Markdown adoption and contextual help see [rich text and help listeners](listeners-rich.md).
