# Widget coverage

[Document listeners](listeners-documents.md) map the editor, viewer, clipboard, picker and file operations.

[Event catalogue](listeners.md#event-catalogue) · [Delivery and lifetime](listeners.md#delivery-and-lifetime)

## Component matrix

Each page links to the relevant signatures and examples. The catalogue rows identify the shared owners. The last column identifies behavior that has no independent listener.

| Component | Rows | State diagrams | Observation boundary |
| --- | --- | --- | --- |
| Application desktop | Workspace | [Preference](workspace.md#observe-selection) | `Application.observeWorkspace` reports changes of selection. Profile fallback is silent. |
| DrawingCanvas | 40 | [States and transitions](widgets/drawing-canvas.md#states-and-transitions) | `DrawingCanvas.onPoint` · Optional point observation |
| ImageView | 41 | [States and transitions](widgets/image-view.md#states-and-transitions) | Application model · Passive |
| HostClipboard, Provider, HostClipboards | D07 | [Host operations](document-clipboard.md#host-operations) | `HostClipboard.observe` and `Root.observeCommands`. Provider selection and transport are silent. |
| RichTextViewer, HelpBrowser, RichText, Markdown | D01–D03, D07, D10–D12 | [Rich documents and help](listeners-rich.md) | Viewer navigation, presentation and rich operations. Browser help transitions. Immutable model, builder and pure parser are silent. |
| DocumentSurface, DocumentEditor, DocumentViewer, Presentation, Display, TabStop and StatusField | D01–D06 | [Display and reflow](listeners-documents.md#presentation-and-reflow) | `DocumentSurface.observePresentation`, `DocumentSurface.observe`, `DocumentEditor.observeEdits`, `DocumentViewer.observeViewer`. Status text and ruler are passive. |
| SpillableObjectStore, Handle, Reader, Blob and Reservation | Data | [Object lifetime](spill-store.md#object-lifetime) | Explicit worker-side operations and statistics. No UI observer. |
| SpillableRecordStore, Codec, SortLimits, SortStats and PageSource adapter | Data | [Sort](data/spill-records.md#sort-a-captured-sequence) | Worker progress callback and explicit statistics. The virtual table owns observation. |
| Generated actions, ActionSet, Window | 4–8 | [States and transitions](annotations/actions.md#states-listeners-and-transitions) | `Root.observeCommands`, `Root.observeWindows` · Standalone registry has no listener |
| Generated bindings, @Secret, @BindField | 10–20, 22 | [States and transitions](annotations/bindings.md#states-listeners-and-transitions) | `FormChanges.observeForm`, `TextChanges.observeText`, `SecretChanges.observeSecret`, `Controls.Field.observeValidation`, `Controls.Field.observeAccess`, `BooleanValue.observeBoolean`, `IntValue.observeInt`, `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`, `Controls.Choice.observeValidation` · Read passive |
| Generated regions, OwnerRegion.build, Node | 1, 2, 30, 31 | [States and transitions](annotations/composition.md#states-listeners-and-transitions) | `Root.observeNodes`, `Root.observeFocus`, `Root.observeTabs`, `Root.observeStack`, `Root.observeDivider`, `Root.observeScroll` · Composition passive |
| Generated record form, Draft.control | 22, 10–20 | [States and transitions](annotations/forms.md#states-listeners-and-transitions) | `FormChanges.observeForm`, `TextChanges.observeText`, `Controls.Field.observeAccess`, `Controls.Field.observeValidation`, `BooleanValue.observeBoolean`, `IntValue.observeInt`, `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`, `Controls.Choice.observeValidation` |
| Generated live bindings, Live.watch, Live.every | 34, 37, 38 | [States and transitions](annotations/live.md#states-listeners-and-transitions) | Application model · Upstream subscription |
| Virtual modes and Selection | 27–29 | [States and transitions](data/collections.md#states-listeners-and-transitions) | `Virtual.observe`, `Virtual.Selection.observe` |
| Live, supplied views | 34, 37 | [States and transitions](data/live.md#states-listeners-and-transitions) | Application model · Upstream subscription |
| Form, FormChanges, InputForm, Draft | 22, 10 | [States and transitions](forms.md#states-listeners-and-transitions) | `Form.observeFocus`, `FormChanges.observeForm`, `TextChanges.observeText`, `Form.observeValidation` |
| Command, Shortcuts, Node.onInput, View.handle | 1, 4 | [States and transitions](keyboard.md#states-listeners-and-transitions) | `Root.observeCommands`, `Root.observeFocus` · Raw input excluded |
| Node factories, Region, Root | 1, 2, 30, 31 | [States and transitions](layout.md#states-listeners-and-transitions) | `Root.observeFocus`, `Root.observeScope`, `Root.observeNodes`, `Root.observeTabs`, `Root.observeScroll`, `Root.observeStack`, `Root.observeDivider` · Static containers passive |
| Command, Controls.bar, Controls.actionBar, Shortcuts, ActionSet | 4, 6 | [States and transitions](widgets/actions.md#states-listeners-and-transitions) | `Root.observeCommands`, `Controls.ActionBar.observeActivation`, `Controls.ActionBar.addSelectionListener` |
| Controls.busy overloads | 37 | [States and transitions](widgets/busy.md#states-listeners-and-transitions) | Application model · Passive |
| Button, Controls.button overloads | 4, 5 | [States and transitions](widgets/button.md#states-listeners-and-transitions) | `Button.addListener`, `Root.observeCommands` |
| DatePicker | 21 | [States and transitions](widgets/calendar.md#states-listeners-and-transitions) | `DatePicker.observeDate` |
| TextChart.Kind.BARS | 32 | [States and transitions](widgets/chart-bars.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| TextChart.Kind.COLUMNS | 32 | [States and transitions](widgets/chart-columns.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| TextChart.Kind.LINE | 32 | [States and transitions](widgets/chart-line.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| TextChart.Kind.MIRROR | 32 | [States and transitions](widgets/chart-mirror.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| TextChart.Kind.SCATTER | 32 | [States and transitions](widgets/chart-scatter.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| TextChart.Kind.DUAL | 32 | [States and transitions](widgets/chart-trend.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| Controls.checkbox, Check, CheckBox, TriStateCheck | 12 | [States and transitions](widgets/check.md#states-listeners-and-transitions) | `BooleanValue.observeBoolean`, `TriStateChanges.observeState`, `Controls.Check.observeAccess` |
| Controls.combo, ChoiceField.Kind.COMBO, Controls.Choice | 16 | [States and transitions](widgets/combo.md#states-listeners-and-transitions) | `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess` |
| Controls.combo, ChoiceField.Kind.EDITABLE, Controls.Choice | 17 | [States and transitions](widgets/editable.md#states-listeners-and-transitions) | `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess`, `TextChanges.observeText`, `Controls.Choice.observeValidation` |
| ErrorDisplay, Root.error | 36, 9, 30 | [States and transitions](widgets/error.md#states-listeners-and-transitions) | `ErrorDisplay.observeDetails`, `ScrollBar.ObservableModel.observeRange`, `Root.observeDialogs` |
| FilePicker, Entry, Metadata, DirectorySource, MetadataSource, Options, browse and progressive factories | 25 | [States and transitions](widgets/file.md#states-listeners-and-transitions) | `FilePicker.observe`, `FilePicker.observeViewport`, `FilePicker.observeListing`. The source publishes entries to the picker. D08 relays milestones via `DocumentFiles.observePicker` and `DocumentFiles.observeListing`. Spinner frames are silent. |
| TextChart.Kind.GAUGE, LineGauge, GaugeFormat | 33 | [States and transitions](widgets/gauge.md#states-listeners-and-transitions) | `TextChart.observeChart`, `IntValue.observeInt` · LineGauge and format passive |
| Node.scroll horizontal | 30 | [States and transitions](widgets/horizontal.md#states-listeners-and-transitions) | `Root.observeScroll` |
| View and factory overview | 1–39 | [States and transitions](widgets/index.md#states-listeners-and-transitions) | `Root.observeFocus`, `Root.observeNodes` · View has no general event |
| Controls.input, TextField.Kind.LINE, Controls.Field | 10 | [States and transitions](widgets/input.md#states-listeners-and-transitions) | `TextChanges.observeText`, `Controls.Field.observeValidation`, `Controls.Field.observeAccess` |
| Controls.label | 34 | [States and transitions](widgets/label.md#states-listeners-and-transitions) | Application model · Passive |
| Controls.list, ChoiceField.Kind.LIST, Controls.Choice | 15 | [States and transitions](widgets/list.md#states-listeners-and-transitions) | `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess` |
| Logo | 38 | [States and transitions](widgets/logo.md#states-listeners-and-transitions) | Application model · Passive |
| Controls.multiline, TextField.Kind.MULTILINE, Controls.Field | 10 | [States and transitions](widgets/memo.md#states-listeners-and-transitions) | `TextChanges.observeText`, `Controls.Field.observeValidation`, `Controls.Field.observeAccess` |
| Controls.menu, Menu, submenus, SystemMenu | 4, 7 | [States and transitions](widgets/menu.md#states-listeners-and-transitions) | `Controls.Menu.observeInteractions`, `Controls.Menu.observeItems`, `Controls.Menu.addListener`, `Controls.Menu.addMenuListener`, `Controls.Menu.addItemListener`, `Root.observeCommands` |
| Controls.spinner, NumberField | 19 | [States and transitions](widgets/number.md#states-listeners-and-transitions) | `IntValue.observeInt` |
| Paragraph, Paragraph.observableModel | 35, 30 | [States and transitions](widgets/paragraph.md#states-listeners-and-transitions) | `Paragraph.observeParagraph`, `ScrollBar.ObservableModel.observeRange` |
| Controls.password, TextField.Kind.PASSWORD, Controls.Field | 11 | [States and transitions](widgets/password.md#states-listeners-and-transitions) | `SecretChanges.observeSecret`, `Controls.Field.observeValidation`, `Controls.Field.observeAccess` |
| Controls.progress overloads | 33 | [States and transitions](widgets/progress.md#states-listeners-and-transitions) | Application model · Passive |
| Controls.radio, ChoiceField.Kind.RADIO, Controls.Choice | 14 | [States and transitions](widgets/radio.md#states-listeners-and-transitions) | `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess` |
| ScrollBar, Model, ObservableModel | 30 | [States and transitions](widgets/scroll-bar.md#states-listeners-and-transitions) | `ScrollBar.observe`, `ScrollBar.ObservableModel.observeRange` |
| Node.scroll vertical | 30 | [States and transitions](widgets/scroll-vertical.md#states-listeners-and-transitions) | `Root.observeScroll` |
| Select, Controls.Choice | 18 | [States and transitions](widgets/select.md#states-listeners-and-transitions) | `SelectionChanges.observeSelection`, `Controls.Choice.observeViewport`, `Controls.Choice.observeAccess` |
| Controls.status for accepted files | 26, 34 | [States and transitions](widgets/selection.md#states-listeners-and-transitions) | `FilePicker.observe` · Passive caption |
| Controls.separator overloads | 39 | [States and transitions](widgets/separator.md#states-listeners-and-transitions) | Application model · Passive |
| Controls.slider, NumberField | 20 | [States and transitions](widgets/slider.md#states-listeners-and-transitions) | `IntValue.observeInt`, `Controls.NumberField.observeGestures` |
| TextChart.Kind.SPARKLINE | 32 | [States and transitions](widgets/spark.md#states-listeners-and-transitions) | `TextChart.observeChart` |
| Spinner, AnimatedView | 37 | [States and transitions](widgets/spinner.md#states-listeners-and-transitions) | `AnimatedView.observeActivity` · Activity predicate and frames passive |
| Root, Node, Region, View | 1, 2 | [States and transitions](widgets/states.md#states-listeners-and-transitions) | `Root.observeFocus`, `Root.observeNodes`, `Root.observeScope` |
| StatusBar, Controls.statusBar, ActionSet.statusBar | 4, 8 | [States and transitions](widgets/statusbar.md#states-listeners-and-transitions) | `StatusBar.observeLine`, `StatusBar.observeItem`, `Root.observeCommands` |
| Theme, GlyphSet, Screen.Profile | 1, 2 | [States and transitions](widgets/styling.md#states-listeners-and-transitions) | `Root.observeNodes` · Presentation only |
| SyntaxHighlighter, Paragraph.highlight | 35 | [States and transitions](widgets/syntax.md#states-listeners-and-transitions) | `Paragraph.observeParagraph` · Passive strategy |
| TextTable, Columns | 23 | [States and transitions](widgets/table.md#states-listeners-and-transitions) | `TextTable.observe` |
| Node.tabs, Root.select | 31 | [States and transitions](widgets/tabs.md#states-listeners-and-transitions) | `Root.observeTabs` |
| Controls.text overloads | 34 | [States and transitions](widgets/text.md#states-listeners-and-transitions) | Application model · Passive |
| Toggle, Controls.Check | 13 | [States and transitions](widgets/toggle.md#states-listeners-and-transitions) | `BooleanValue.observeBoolean`, `Controls.Check.observeAccess` |
| Tree, Tree.scrollModel | 24, 30 | [States and transitions](widgets/tree.md#states-listeners-and-transitions) | `Tree.observe`, `ScrollBar.ObservableModel.observeRange` |
| Controls.value overloads, Controls.status overloads | 34 | [States and transitions](widgets/value.md#states-listeners-and-transitions) | Application model · Passive |
| Virtual.Mode.LIST, Virtual.Selection | 27 | [States and transitions](widgets/virtual-list.md#states-listeners-and-transitions) | `Virtual.observe`, `Virtual.Selection.observe` |
| Virtual.Mode.TABLE, Virtual.Selection | 28 | [States and transitions](widgets/virtual-table.md#states-listeners-and-transitions) | `Virtual.observe`, `Virtual.Selection.observe` |
| Virtual.Mode.TREE, Virtual.Selection | 29 | [States and transitions](widgets/virtual-tree.md#states-listeners-and-transitions) | `Virtual.observe`, `Virtual.Selection.observe` |
| WaveText, AnimatedView | 38 | [States and transitions](widgets/wave.md#states-listeners-and-transitions) | `AnimatedView.observeActivity` · Activity predicate and frames passive |
| Root, Root.Window, message, error and confirmation | 1, 3, 9 | [States and transitions](widgets/window.md#states-listeners-and-transitions) | `Root.observeFocus`, `Root.observeScope`, `Root.observeNodes`, `Root.observeWindows`, `Root.observeDialogs`, `Root.Window.addFrameListener`, `Root.Window.addGeometryListener` |
