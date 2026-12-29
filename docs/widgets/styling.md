# Widget styles

`Theme` resolves semantic names and transient states into terminal colors, text attributes and layout settings. Construct a complete theme before installing it with `root.theme(theme)`. A malformed stylesheet throws `IllegalArgumentException` during construction, even when the offending rule would never match a view.

```java
import org.egothor.savrita.style.Theme;

Theme theme = new Theme("""
        :root { color: #e1edf9; background-color: #122541; --accent: #73e5d6 }
        split { separation: none }
        .button { background-color: #20486b; color: white; shadow: true }
        .button:focus { background-color: var(--accent); color: black; font-weight: bold }
        .button:pressed { reverse: true }
        .button:disabled { dim: true }
        .record:selected { color: var(--accent) }
        .source { background-color: #102037 }
        .syntaxKeyword { color: var(--accent); font-weight: bold }
        #reading { underline: true }
        """);
root.theme(theme);
```

The example targets the button face, selected record cells and a node identified as `reading`. The `source` class belongs to the enclosing paragraph. Syntax roles style individual spans inside it.

## Choose a selector

A selector matches one semantic element. Combine its type, ID, classes and active states without whitespace. For example, `surface.option:focus` matches a focused option strip. `#reading` matches a node ID. `:root` matches an element resolved without a parent.

A leaf defaults to type `surface` and a container to `split`. Both normally use their ID as the class. Buttons and action bars use `actions` for their allocation. Set the type and space-separated class list with `Node.style(type, classes)` before transferring the tree. The ID stays available independently.

```java
Node reading = Node.leaf("reading", Controls.label("Current rate"))
        .style("surface", "status emphasis");
```

The node matches `#reading`, `.status`, `.emphasis` and `surface.status.emphasis`. A widget's internal strips resolve as `surface` with the role as class and an empty ID. For nonempty role names up to 123 characters the strip also carries `part`. A rule such as `.memo.part:focus` styles the text area even when the enclosing leaf has the default class `memo`. For example, use `.button:focus` for the focused face and `#submit` for a leaf named `submit`. A descendant selector such as `#submit .button` is outside the supported grammar.

Specificity is compared per property. The greatest number of IDs wins, followed by the combined number of classes and states, then the type count. Later declarations win ties. Foreground and text attributes inherit. A transparent background exposes the parent's effective fill. Geometry is local.

Names are case-sensitive. Start with an ASCII letter and continue with ASCII letters, digits, underscores or hyphens. The type, ID and complete class list each allow up to 128 UTF-16 units. A selector allows up to 128 characters and eight components. The entire stylesheet is limited to 16,384 UTF-8 bytes and 128 rules.

Only `:root` can define a variable such as `--accent`. Use `var(--accent)` as a whole value. References can chain up to 16 levels. Missing variables, cycles and unsupported values reject the stylesheet.

## Properties and defaults

| Property | Values | Default |
| --- | --- | --- |
| `color` | `#RRGGBB`, a named color or `default` | Inherited, terminal default at the root |
| `background-color` | Same colors, plus `transparent` | `transparent` |
| `background-extent` | `box`, `text` | `box` |
| `border-color` | Same colors as `color` | `default` |
| `font-weight` | `normal`, `bold` | Inherited, normal at the root |
| `underline`, `reverse`, `dim` | `true`, `false` | Inherited, false at the root |
| `padding` | 0–65,536 cells on each edge | 0 |
| `border-style` | `none`, `line` | `none` |
| `separation` | `none`, `surface`, `space`, `line`, `auto`, `adaptive` | `auto` |
| `gap` | 0–65,536 cells. The same selector must declare `separation: space`. | 1 |
| `shadow` | `true`, `false` | `false` |

For a leaf or a semantic drawing area, `background-extent: text` applies the background only to cells the view writes, including explicit spaces. Unwritten cells retain the enclosing surface. Transparent nested drawing areas inherit that extent. An explicit `Canvas.clear` still writes spaces across its rectangle. Use `box` for a full allocation, including unused space. Window and container surfaces still fill their allocations.

Named colors are `black`, `white`, `red`, `green`, `blue`, `yellow`, `cyan` and `magenta`. `default` requests the terminal default. `transparent` uses inherited fill.

The transient states are `:focus`, `:selected`, `:disabled`, `:loading`, `:error`, `:stale` `:pressed`, `:readOnly` and `:default`. They may change colors, background extent and text attributes. The parser rejects geometry changes on transient selectors, including padding, borders, separation, gaps and shadows.

A line border consumes a cell on each side. Padding adds an inset inside the border. `separation: line` reserves one divider cell and `space` uses the declared gap. `none` and `surface` reserve no divider. `auto` omits the boundary only when the adjacent explicit backgrounds remain distinguishable on the active palette and neither surface is reversed. `adaptive` lets a vertical layout use spare space around actions.

## Widget roles

The table distinguishes internal roles emitted by a widget from classes assigned explicitly to a node. States apply only where the widget supplies them.

| View | Internal selectors | Meaning |
| --- | --- | --- |
| Button and action bar | `.button`, `.button:focus`, `.button:pressed`, `.button:disabled`, `.buttonShadow` | Face, availability, press and decorative shadow |
| Status bar | `.shortcut`, `.shortcut:disabled` | Individual command hint |
| Menu | `.menuItem`, `.menuItem:focus`, `.menuItem:disabled`, `.menuSeparator` | Command rows and dividers |
| Toggle | `.toggle`, `.toggle:focus`, `.toggle:selected`, `.toggle:disabled` | Switch face |
| TextField | `.memo`, `.track`, `.thumb`, `.scrollTrack`, `.scrollThumb`, `:error` | Multiline text, tracks and diagnostic row |
| Choices | `.option`, `.option:focus`, `.option:selected`, `.comboArrow`, `.comboArrow:focus` | Options and closed dropdown arrow |
| Number spinner and slider | `.button`, `.thumb` | Step buttons and slider handle |
| DatePicker | `.day`, `.markedDay` with `:focus` or `:selected` | Ordinary and marked days |
| TextTable, Tree, FilePicker and Virtual | `.columnHeader`, `.record`, `.record:focus`, `.record:selected` | Table and virtual headers, active or selected data cells and rows |
| ScrollBar | `.track`, `.scrollTrack`, `.thumb`, `.scrollThumb`, `.thumb:focus` | Continuous track fill and thumb foreground |
| TextChart and LineGauge | `.bar`, `.secondaryBar`, `.track` | Primary fill, lower mirror series and gauge remainder |
| SyntaxHighlighter | `.syntaxKeyword`, `.syntaxString`, `.syntaxNumber`, `.syntaxComment` | Highlighted text spans |
| WaveText | `.wavePeak`, `.waveSlope`, `.wave` | Active highlight and surrounding text on color profiles |
| Tabs | `.tab`, `.tab0` through `.tab3`, `.tab:focus`, `.tab:selected`, `.tab:disabled` | Tab faces with a repeating four-class sequence |

A focused record takes the focus state before the selected state. Virtual collections also show a textual stale marker. The existence of a supported state name does not imply that every view emits it.

Progress uses `.bar` and `.track` for the indicator and the enclosing surface for its label. Labels, plain text, checkboxes, ordinary paragraph text, spinners and logos use their enclosing surface style. Assign a descriptive class to the leaf when they need independent styling. The gallery gives its code paragraph the `source` class and its enclosing scroll region the `window` class.

## Modern semantic roles

The modern catalogue enables representative roles for field captions and values (`.fieldLabel`, `.fieldValue`, `.fieldError`), marks (`.checkMark`, `.radioMark`), switches (`.toggleTrack`, `.toggleKnob`), sliders (`.sliderTrack`, `.sliderFill`, `.sliderHandle`), frames (`.windowTitle`, `.windowClose`), scrollbars (`.scrollTrack`, `.scrollThumb`), table headings (`.tableHeader`) and tree connectors (`.treeConnector`). `.fieldPlaceholder` styles hints in empty inputs. The calendar uses the today class alongside day or markedDay. Combine transient selectors such as `.checkMark:focus:selected` without changing geometry.

## Profiles and window decoration

`Palette.RGB` retains explicit colors. `ANSI16` and `ANSI256` map them to the nearest xterm entry. `MONO` and `UNKNOWN` use terminal defaults. ASCII mode independently changes glyph choices. Test a narrow allocation with both color and monochrome profiles, especially when using selected and focused styles.

A bordered window with the `window` class exposes `.window:selected` when active and `.window:disabled` when inactive. The title and footer use `.caption:selected` or `.caption:disabled`. The icons use `.frameControl` with the same states. Modal icons also expose `.dialogControl`. Leave the background transparent to follow the window fill.

Modern titled windows use a one-cell frame and a distinct title band. The theme controls color and the window can explicitly opt out of framing. Legacy active titled windows and modal dialogs use double lines by default. Inactive legacy modeless windows use single lines. To keep a particular shape, use `window.frame(Surface.Border.ROUNDED)` or choose `PLAIN`, `DOUBLE` or `THICK`. See [window decoration and listeners](window.md#decorate-the-frame).

A window shadow requires a bordered, unzoomed window, an explicit color profile and an allocation of at least 12 by 5 cells. Set `shadow: true` on the window and style `.shadow` separately. A button shadow requires a color profile and spare cells below and to the right of the face.


## Cell measurement

`Cells.width(text, ascii)` measures logical columns. UTF-16 limits still apply to source strings. Java 25 grapheme segmentation keeps combining sequences together. A single U+4E00–U+9FFF ideograph occupies two cells in Unicode. ASCII replaces each non-ASCII cluster with one question mark. The supported Latin base and combining sequence uses at most eight UTF-16 units. The checked ballot box accepts the text selector U+FE0E. Emoji presentation, control characters, malformed surrogates, unsupported sequences and oversized clusters display as `?`. Source strings retain their original contents.

Modern and Extended explicitly assume narrow graphical symbols. Select Basic or ASCII for terminals with different ambiguous-width conventions. A custom catalogue can replace individual unavailable glyphs. Savrita does not probe fonts or guarantee physical widths. Clipping preserves complete wide glyphs. Local repaint can repair both halves only within the exposed layer.

## States, listeners and transitions

Style resolution projects existing state. Theme or glyph replacement does not itself produce a control event. If layout alters effective exposure, observe Root. A change to a style rule does not select or activate a control.

**Registration** `Root.observeNodes`. See the exact signatures, event fields and Java examples in [Root focus, exposure and windows](../listeners-layout.md#root-focus-exposure-and-windows). [Delivery and removal](../listeners.md#delivery-and-lifetime) apply to these channels.

```mermaid
stateDiagram-v2
    Model --> Display : resolve style and glyphs / no view event
```
