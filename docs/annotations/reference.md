# Annotation reference

All declarations are in `org.egothor.savrita.annotation`. The processor reads the declarations during compilation. `@Region`, `@Part`, `@Window`, `@Label`, `@Action`, `@MenuGroup` and `@Place` use source retention. The Counter starter also uses source retention for `@SavritaApplication`, `@StatusText` and `@Listen`. Its `@Form` and `@Input` declarations have runtime retention. The starter still uses generated code for construction and validation. The unit for text limits is a UTF-16 code unit. Geometry uses terminal cells, with zero-based screen coordinates.

## Generated entry points

The processor emits package-local classes into the owner's package. Each name starts with the owner's simple name. The names below assume an owner named `Editor` and a model named `Report`.

| Declaration | Generated API |
| --- | --- |
| [`@SavritaApplication`, `@SystemHandler`, `@StatusText`](applications.md) | `EditorApplication.create(editor)` or `EditorApplication.run(editor, screen)`. A timed screen accepts an additional resources argument. Desktop startup may set the [workspace preference](../workspace.md). |
| [`@Listen`](listeners.md) | `EditorListeners.bind(editor, root)` or `EditorListeners.bind(editor, app)` for application controllers. Both return an `Observation.Subscription`. |
| `@Region` and `@Part` alone | `EditorRegion.build(editor)` or `EditorRegion.build(editor, ui)` returns a detached `Node`. |
| `@Form` on `Report` | `ReportForm.open(root, current, apply)` returns `Draft<Report>`. Overloads add `Map<String, List<String>> options` and then `UiOptions ui`. |
| `@BindForm` on `Editor` | `EditorBindings.load(editor, model)`, `EditorBindings.read(editor)` and `EditorBindings.validation(editor)`. |
| One or more `@Action` methods | `EditorActions.create(editor)` or `EditorActions.create(editor, ui)` returns `ActionSet`. |
| `@Window` | `EditorWindow.open(root, editor)` returns `Root.Window`. Live declarations add `resources`, then `context` if shared keys exist. A final `ui` argument is optional. |
| At least one `@Watch`, `@Bind` or `@Every` | `EditorLive.attach(editor, root, resources)` returns `Live`. Add `context` when the owner declares a shared key. |

A shared key on its own does not generate an attachment class. A generated window calls the action and live companions when present. The class names must be unique within the package, including names generated from nested owners.

## Regions and parts

### `@Region` on a public class

The generated companion reads the declared instance parts. A nested region in the same package contributes its own node. Use 1–255 parts per region. The complete tree may contain up to 256 nodes and 32 levels.

| Option | Default | Contract |
| --- | --- | --- |
| `id` | Required | Unique node identifier in the composed tree. |
| `layout` | `SPLIT` | `Compose.Layout` supports `SPLIT`, `TABS`, `SCROLL`, `STACK`, `FLOW`, `GRID`, `DOCK` and `CANVAS`. |
| `horizontal` | `false` | Use columns for a split or horizontal scrolling for a scroll region. Other layouts require `false`. |
| `columns` | `0` | Automatic grids require 1–256 columns. Named grids and other layouts require zero. |
| `areas` | `{}` | Named grid template. Each string is a row of whitespace-separated child IDs or dots. The template must be rectangular, with one rectangular area per child. |
| `horizontalGap` | `0` | Empty cells between items, 0–256 in `FLOW` and `GRID`. Other layouts require zero. |
| `verticalGap` | `0` | Empty rows between lines, 0–256 in `FLOW` and `GRID`. Other layouts require zero. |
| `overflow` | `SCROLL` | `Node.Overflow.PAGES` selects page navigation for a canvas. Other layouts require `SCROLL`. |
| `style` | `""` | Space-separated semantic class names. Empty uses the default styling. |

### `@Part` on a field or accessor

Declare an accessible instance field or a non-generic instance method with no parameters or declared exceptions. The declared type must be a `View` type, `Node`, or a nested region type. Supply fresh, non-null instances. Record bindings require public fields.

| Option | Default | Contract |
| --- | --- | --- |
| `order` | Required | Unique nonnegative integer among the siblings. |
| `id` | `""` | Leaf ID. Empty uses the Java field or method name. Leave empty for a supplied node or nested region. |
| `label` | `""` | Group caption. A nonempty caption wraps the child in a group with the suffix `-group`. |
| `tabCaption` | `""` | Single-line caption for a direct child of `TABS`. |
| `dock` | `CENTER` | `Node.Dock` positions are `TOP`, `LEFT`, `CENTER`, `RIGHT`, `BOTTOM`. A dock requires one center and unique positions. Other layouts require `CENTER`. |
| `cells` | `0` | Fixed allocation along the parent axis, 1–65,536. Zero selects normal allocation. |
| `tab` | `-1` | Nonnegative traversal rank for a leaf. Use `-1` for default order and for non-leaf parts. |
| `style` | `""` | Semantic classes for a generated leaf or nested region. A supplied node must carry its own style. |

See [Compose a region](composition.md) for a complete example.

## Generated record forms

### `@Form` on a record

Use an accessible, non-generic record with 1–128 components. Component names begin with an ASCII letter and contain only ASCII letters, digits and underscores. Each component may have at most one control annotation.

| Option | Default | Contract |
| --- | --- | --- |
| `title` | Required | Nonblank caption of at most 128 units. |
| `width` | `54` | Requested width of 12–256 cells. |
| `height` | `18` | Requested height of 5–256 rows. |

String, primitive boolean and enum components have implicit controls. An `int` requires `@Range`. A set of enum values requires `@Choice` with list mode. The processor does not infer a control for boxed numbers or arbitrary object types.

### Record component controls

The `label` option on each control defaults to `""`, which uses the component name. An explicit label must be nonblank and at most 128 units.

| Annotation | Component | Additional options |
| --- | --- | --- |
| `@Input` | `String` | `required = false`, `max = 128`, `trim = false`, `template = ""`. Single-line text. |
| `@Memo` | `String` | `rows = 3`, from 1 through 128. Multiline text. |
| `@Check` | `boolean` | `kind = CheckKind.CHECKBOX` or `CheckKind.TOGGLE`. |
| `@Range` | `int` | Required inclusive `min` and `max`, with `min <= max`. `kind = RangeKind.SPINNER` accepts a positive `step`, defaulting to one. `RangeKind.SLIDER` requires the default step. |
| `@Choice` | Enum, `Set<EnumType>` or `String` | `kind = ChoiceKind.COMBO`, `maximum = 1`, `source = ""`, `inputs = {}`. |

For `@Input`, `max` must be in the range 1–128. With `required = true`, validation rejects blank values and measures the stripped text. With optional input, a limit below 128 adds a check on the entered text. The default optional limit does not install a separate length rule. The annotation controls validation. To enforce a hard limit on typing, paste and assignment, configure [the field capacity](../widgets/input.md#set-the-editor-capacity) before binding.

An empty `template` omits pattern validation. A nonempty template contains 1–112 printable ASCII characters. Use `A` for an ASCII letter, `#` for a digit and `?` for either. Other characters match literally. The pattern checks the entire raw input before `trim` strips the candidate. For example, `template = "A##"` accepts `R17` and rejects ` R17` even with `trim = true`. Optional input may be empty.

### Choice modes

| `ChoiceKind` | Enum | Set of enum values | String |
| --- | --- | --- | --- |
| `COMBO` | Yes | No | Yes |
| `RADIO` | Yes | No | Yes |
| `LIST` | Yes, one selection | Yes | No |
| `EDITABLE` | No | No | Yes, including free text |

The `maximum` is exactly one for a single value. For sets it ranges from 1 to 256 and cannot exceed the number of available options. Options must contain 1–256 distinct, nonblank captions of at most 128 units each. A fixed string must match a supplied caption when loaded.

Enum options use constant names. For strings, a nonempty `source` names an accessible static method returning exactly `List<String>`. With empty `inputs`, it takes no arguments and supplies options at opening. With inputs, it accepts each named component's exact type in order and supplies refreshed options when those values change. Use a non-generic method with no declared exceptions. Without a source, the caller supplies the options map keyed by component name.

### Structure and dependencies

| Annotation | Options and behavior |
| --- | --- |
| `@Page` | Required `value` identifies the page. Unnamed components use the general page. |
| `@Group` | Required `value` groups components under one heading within a page. |
| `@ReadOnly` | Marker. Disables editing and preserves the original value. Incompatible with `@EnabledBy`. |
| `@EnabledBy` | Required `value` identifies the condition. Optional `inputs = {}` supplies predicate arguments. |
| `@VisibleBy` | Same options as `@EnabledBy`, controlling visibility instead of editability. |

Page and group captions are nonblank and at most 128 units. The processor uses the original captions as identities. With empty `inputs`, a condition must name a different primitive boolean component. Otherwise, `value` names an accessible, non-generic static method returning primitive `boolean`, with exact parameter types in input order and no declared exceptions. Dependencies must be acyclic. Duplicate inputs, self-references and missing components are invalid.

See [Generate a record editor](forms.md) for confirmation and error handling.

## Custom record bindings

| Annotation | Target | Options and behavior |
| --- | --- | --- |
| `@BindForm` | Public top-level non-generic region | Required `model` is an accessible, non-generic record class. |
| `@BindField` | Public instance `@Part` | `value = ""` uses the field name. Supply another component name when needed. `trim = false` can be enabled for string bindings only. |
| `@Secret` | Temporary masked `TextField` part | Marker. Excludes the field from record and live bindings. The generated loader checks the mask. |

Bind every component once. A model field can be reached through nested regions. Use `Controls.Field` with `String`, `Controls.Check` with `boolean`, `Controls.NumberField` with `int`, or a choice with a compatible string, integer index or `Set<Integer>`. The generated loader checks choice mode before copying values. See [Bind a custom editor](bindings.md).

### `@Validate` on a text part or record method

| Option | Default | Field rule |
| --- | --- | --- |
| `required` | `0` | Zero omits the rule. A value from 1 through 128 requires nonblank text within that stripped length. |
| `template` | `""` | A fixed-width pattern of 1–112 printable ASCII characters. Empty omits the rule. |
| `optional` | `false` | Allows an empty value to skip the template. Requires a nonempty template and `required = 0`. |

For a custom form, annotate a text part with at least one rule. The template symbols are `A` for an ASCII letter, `#` for a digit and `?` for either. Other characters are literal. The generated `validation` method creates the rules, and the application calls `validate(root)`.

For a generated record form, annotate at most one accessible instance method with `@Validate` without arguments. The method takes no parameters, declares no exceptions and returns exactly `List<FieldError>`. Return an empty list for success. Supply component names in errors so the draft can locate the corresponding control.

## Commands and windows

The generated application resolves group resources and declared keys before applying startup overrides. Use [application bindings](../commands.md#change-bindings-in-a-running-application) to change placed commands and marked main group letters between input turns. Local window assignments retain priority.

### `@Action` on a method

The method must be accessible, non-static, parameterless, return `void` and declare no exceptions. Commands are local to the owner.

| Option | Default | Contract |
| --- | --- | --- |
| `id` | Required | Unique nonblank command ID of at most 128 units. |
| `label` | Required | Nonblank caption of at most 128 units. |
| `key` | `FunctionKey.NONE` | Optional function key. Assigned mnemonics must be unique. F5, F6 and F7 are reserved. A system shell also reserves F2 for Exit. |
| `place` | `{}` | Ordered menu, button and status placements. |
| `enabledBy` | `""` | Name of an accessible no-argument boolean method with no declared exceptions. Empty means always enabled. |
| `cancel` | `false` | Invoke the window command on Escape. At most one per owner. |

### MenuGroup on an action owner

A menu group declares a heading shared by the action placements. Use its stable ID in each `@Place`.

Repeat the annotation for each menu group. Each level contains 1–16 groups and up to 64 commands. The tree has up to four levels and 256 items including separators.

| Option | Default | Contract |
| --- | --- | --- |
| `id`, `label` | Required | Stable group ID and visible heading of at most 128 units each. Group IDs are unique. |
| `order` | Required | Unique nonnegative position among the groups at this level. |
| `resource` | `""` | Translation key for the heading in `UiOptions.labels`. |
| `mnemonic` | `'\0'` | Optional lowercase ASCII Alt letter for a main group. Zero uses the letter after `~` in the resolved label, if present. See [reserved letters and conflicts](../widgets/menu.md#main-heading-shortcuts). |
| `parent` | `""` | Parent command ID for a submenu. The parent must have exactly one menu placement. |
| `context` | `false` | Include this root group and its descendants in a window context menu. |

### `@Place` within `@Action.place`

| Option | Default | Contract |
| --- | --- | --- |
| `surface` | `Place.Surface.MENU` | Use `BUTTON` for a window action bar or `STATUS` for an assigned shortcut. |
| `group` | `""` | Required stable group ID for a menu entry. Leave empty on other surfaces. |
| `order` | Required | Unique nonnegative position in the group, button bar or status line. |
| `separator` | `false` | Insert a rule before a noninitial menu entry. |
| `primary` | `false` | Make this button the unique window default for Enter. |

### `@Window` on a public region

| Option | Default | Contract |
| --- | --- | --- |
| `title` | Required | Nonblank caption of at most 128 units. |
| `x`, `y` | `2`, `1` | Nonnegative left and top coordinates. |
| `width`, `height` | Required | Positive initial dimensions within the declared bounds. |
| `minWidth`, `minHeight` | `1`, `1` | Minimum dimensions, at least one cell. |
| `maxWidth`, `maxHeight` | `65536`, `65536` | Maximum dimensions, each at most 65,536 cells. |
| `movable`, `resizable`, `zoomable` | All `true` | Independent permissions for manual movement, resizing and zoom. |
| `focus` | `""` | Initial target ID. Empty selects the first available target. |
| `footer` | `""` | Optional lower-frame hint of at most 128 units. |
| `modal` | `false` | Block underlying input while the window is modal. |
| `bar` | `"actions"` | Nonblank action-bar ID of at most 124 units. Reserve the ID and its `-gap` variant. |
| `barOrientation` | `Controls.Orientation.HORIZONTAL` | Place actions below the form. Use `Controls.Orientation.VERTICAL` for a right-hand column and reserve the bar ID with the suffix `-row` for the form body. |

The generated opener calls the region companion. For windows with actions it passes the resulting tree and resolved `WindowOptions` to `ActionSet.open(root, tree, options)`. The initial area and each exclusive far edge must not exceed 65,536. Buttons require a vertical split. Where the processor can resolve all part IDs, it checks the requested focus target. A supplied node tree can defer that check until opening. See [Open a window and dispatch commands](actions.md).

## Shared values and periodic callbacks

| Annotation | Target | Options and behavior |
| --- | --- | --- |
| `@Shared` | Accessible static final `conflux.Key<T>` field | Marker. Refer to its Java field name, not the key's internal string. |
| `@Bind` | Accessible non-static control field | Required `key` refers to a shared field on the same owner. String binds to text, Boolean to a check, Integer to a number field. A secret cannot be bound. |
| `@Watch` | Accessible instance method | Required `key` and `targets`. `update = UpdateKind.CONTENT`. Accept exactly one argument matching the key's value type. |
| `@Every` | Accessible instance method | Required `milliseconds` from 1 through 86,400,000 inclusive. Optional `targets = {}`. Takes no arguments. |

A watch or timer callback returns `void`, declares no exceptions and cannot carry both annotations. Supply 1–256 distinct nonblank leaf IDs of at most 128 units each when targets are present. A timer may omit targets and invalidate its own content. The processor checks known region targets and the live group checks attachment to the active tree.

`UpdateKind.CONTENT` repaints content. `ELIGIBILITY` also rechecks availability and focus traversal. `LAYOUT` requests layout and focus recalculation. Choose the scope that covers the callback's effects. See [Connect live data](live.md).

## Caption keys

`@Label` accepts `value`, `page`, `group` and `footer`. All four strings default to `""`. Set `mnemonic = true` on a record form component to interpret tilde markup after caption resolution. The default is false. Use a key that resolves through the `UiOptions.labels` map. Missing translations fall back to the original caption.

| Target | Keys used |
| --- | --- |
| Record form or window type | `value` for the title. Windows also use `footer`. |
| Action method | `value` for the command caption. Use `@MenuGroup.resource` for its group. |
| Record component | `value` for the field, `page` for a declared page and `group` for a declared group. |
| Region part | `value` for the group heading and `page` for the tab caption. |

Use consistent translation keys for components that share a page or group. A translation changes presentation, while stable IDs remain available for validation, focus, bindings and command lookup.
