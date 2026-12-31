# Themes and display profiles

A theme describes semantic roles. A screen profile describes the available terminal features. Keep these decisions separate so the same view tree can run on a monochrome terminal and a direct-color terminal.

## Select a presentation

For the raster sampling rules behind [DrawingCanvas](widgets/drawing-canvas.md) and [ImageView](widgets/image-view.md), see [Graphics installation and terminal compatibility](graphics.md#character-output).

A directly constructed Root starts with legacy decorations. Application factories select Modern glyphs. See [desktop workspace](workspace.md) for the separate texture preference. Choose a theme and a glyph catalogue independently on the root owner thread.

```java
import org.egothor.savrita.render.GlyphSet;
import org.egothor.savrita.style.Theme;

root.theme(Theme.modernDark());
root.glyphs(GlyphSet.MODERN);
root.glyphs(GlyphSet.MODERN.with(java.util.Map.of(GlyphSet.Role.FOCUS, "✓")));
root.theme(Theme.modernLight());
root.glyphs(GlyphSet.LEGACY);
```

The [Example entry point](examples.md#explore-the-demonstration) opens Workbench. The workbench starts in Modern Dark with ANSI256 unless a palette flag overrides it. Use `--modern-dark`, `--modern-light`, `--dark`, `--light`, `--limited` or `--retro` to choose colors. The header reports the active theme. **Alt+Y → Appearance**, **Display → Theme** and **Settings → Access** select colors while retaining the current glyph set.

Use **Appearance → Glyph set** for Modern, Basic, Extended, Custom, ASCII or Legacy. Custom replaces the selection mark with `+`. The selected marks in each menu follow the active choices. **Legacy preset** applies Dark and Legacy glyphs within the running workbench. Start with `--legacy` for the original bar, layout and menu behavior without a system heading.

The immutable catalogue supplies the two core themes. Compose application entries explicitly. Each factory runs when selected on the owner thread.

```java
import org.egothor.savrita.style.ThemeCatalogue;

var themes = ThemeCatalogue.builtIns().with(new ThemeCatalogue.Entry(
        "studio", "Studio", () -> new Theme(":root { color: white; background-color: #203d60 }")));
for (var entry : themes.entries()) {
    System.out.println(entry.id() + " " + entry.displayName());
}
root.theme(themes.entry("studio").create());
```

The workbench adds Dark, Light, Limited and Retro to the core catalogue. IDs are case-sensitive and unique. The list is immutable and the original catalogue remains available after composition.

| Catalogue | Decoration policy |
|---|---|
| `LEGACY` | Original symbols and control presentation |
| `ASCII` | Printable ASCII decorations on either screen |
| `BASIC` | Simple rules and blocks with ASCII substitutes |
| `MODERN` | Narrow graphical marks, including the reserved system-menu mark U+2756 |
| `EXTENDED` | Modern marks with the full Braille and box/block repertoire available for custom roles |

The physical ASCII profile takes precedence. Explicit menu options, gauge styles and border variants retain their supported alternatives. Custom overrides are copied and validated at installation. The system-menu slot resolves to `*` on ASCII, Basic and Legacy. Modern and Extended use ❖ in every theme unless the application overrides the role.

A catalogue change repaints existing layers without remeasuring the tree for a same-mode swap. Switching between legacy and modern can reallocate window chrome and scroll tracks. A character-policy change requires a layout update. Sessions handle this automatically. Direct callers can use `root.updateProfile(profile)` before painting. The original `update(box, palette)` remains available for allocation with the current character policy.

## Compare the workbench

The following frames use the real workbench with the same three data views. Dark and Light show the modern themes. Retro uses the original example palette with Modern glyphs. ASCII changes the character policy while retaining Modern Dark.

=== "Dark"

    ![Dark workbench with an indexed table, cursor list and tree](assets/screens/workbench-dark.webp)

=== "Light"

    ![Light workbench with the same three views](assets/screens/workbench-light.webp)

=== "Retro"

    ![Retro workbench with blue panels and gray menus](assets/screens/workbench-retro.webp)

=== "ASCII"

    ![Dark workbench using ASCII characters](assets/screens/workbench-ascii.webp)

The [gallery](gallery.md) compares individual controls. `Presentation` supplies the original Dark, Light, Retro and Limited stylesheets. The two modern themes are available through the core factories.

### Reduced palettes and narrow screens

The palette limits the colors available to the renderer. The catalogue controls the marks. Compare the same workbench with different profiles. Use Basic or ASCII when a terminal cannot reliably display graphical symbols.

=== "Legacy"

    ![Original workbench presentation](assets/screens/parts/legacy.webp)

=== "Limited"

    ![Limited theme](assets/screens/parts/limited.webp)

=== "ANSI 256"

    ![Modern Dark using indexed colors](assets/screens/parts/ansi256.webp)

=== "ANSI 16"

    ![Modern Dark mapped to 16 colors](assets/screens/parts/ansi16.webp)

=== "Monochrome"

    ![Monochrome workbench with inverse highlights](assets/screens/parts/mono.webp)

=== "Narrow"

    ![Single collection in a narrow workbench](assets/screens/parts/narrow.webp)

    At 40 × 12 the workbench displays fewer headings. Open **Menu** with Ctrl+G to reach the full command list. **Lvl** identifies the record level.

### Compare preview and commitment

The same delivery form shows Courier as a preview. Inbox remains committed until Enter. Compare the markers and borders when color or glyph support changes.

=== "Modern Light"

    ![Modern Light delivery preview](assets/screens/parts/reference-preview-light.webp){ loading=lazy }

    ![Modern Light committed delivery](assets/screens/parts/reference-commit-light.webp){ loading=lazy }

=== "ASCII"

    ![ASCII delivery preview](assets/screens/parts/reference-preview-ascii.webp){ loading=lazy }

    ![ASCII committed delivery](assets/screens/parts/reference-commit-ascii.webp){ loading=lazy }

=== "ANSI 256"

    ![ANSI 256 delivery preview](assets/screens/parts/reference-preview-ansi256.webp){ loading=lazy }

    ![ANSI 256 committed delivery](assets/screens/parts/reference-commit-ansi256.webp){ loading=lazy }

=== "ANSI 16"

    ![ANSI 16 delivery preview](assets/screens/parts/reference-preview-ansi16.webp){ loading=lazy }

    ![ANSI 16 committed delivery](assets/screens/parts/reference-commit-ansi16.webp){ loading=lazy }

=== "Monochrome"

    ![Monochrome delivery preview](assets/screens/parts/reference-preview-mono.webp){ loading=lazy }

    ![Monochrome committed delivery](assets/screens/parts/reference-commit-mono.webp){ loading=lazy }

=== "Basic"

    ![Basic delivery preview](assets/screens/parts/reference-preview-basic.webp){ loading=lazy }

    ![Basic committed delivery](assets/screens/parts/reference-commit-basic.webp){ loading=lazy }

=== "Extended"

    ![Extended delivery preview](assets/screens/parts/reference-preview-extended.webp){ loading=lazy }

    ![Extended committed delivery](assets/screens/parts/reference-commit-extended.webp){ loading=lazy }

=== "Custom"

    ![Custom delivery preview](assets/screens/parts/reference-preview-custom.webp){ loading=lazy }

    ![Custom committed delivery](assets/screens/parts/reference-commit-custom.webp){ loading=lazy }

## Style an application

Start with a root foreground and background. Define an accent variable once and apply it to a semantic role. Style the button face separately from the space around it.

```java
Theme theme = new Theme("""
        :root { color: #e1edf9; background-color: #122541; --accent: #73e5d6 }
        split { separation: none }
        .title { color: var(--accent); font-weight: bold }
        .button { background-color: #20486b; color: white }
        .button:focus { background-color: var(--accent); color: black }
        .button:disabled { dim: true }
        .dialog { border-style: line; shadow: true }
        """);
root.theme(theme);
```

Create the title with `Node.leaf("title", Controls.label("Shift handover"))`. A leaf normally uses its ID as a class, so `.title` matches it. The button role belongs to the face. The surrounding action allocation uses `.actions`. A transient state such as `:focus` can change colors and text attributes without moving the widget. Built-in themes apply focus to the active role, such as `.memo.part:focus`, and use semantic marks and color instead of underlining the whole surface. An application can still set `underline: true` explicitly.

Construct a replacement theme first. Invalid declarations throw `IllegalArgumentException` even if their selector never matches. Apply the validated theme on the UI thread. The [style reference](widgets/styling.md) covers the grammar, cascade, limits, defaults and roles.

## Choose the physical profile

| Palette | Output |
| --- | --- |
| `RGB` | Direct 24-bit color for compatible terminals. |
| `ANSI256` | Nearest entry in the standard xterm palette. |
| `ANSI16` | Nearest of the first 16 entries. |
| `MONO` | Terminal default foreground and background. |
| `UNKNOWN` | Terminal defaults with no assumed color contrast. |

Indexed profiles minimize squared RGB distance and break ties in favor of the lower index. Terminal customization can alter the actual colors. Test selected, focused, disabled and error states on the intended terminal. Include a text or shape cue for important states so a color substitution does not remove the distinction.

```java
var backend = new JLineBackend(true, Palette.MONO, false);
```

The first flag selects ASCII output. The third enables mouse reporting. The one-argument constructor uses monochrome output and keyboard input. For color, choose an explicit palette based on the terminal and any multiplexer. The terminal type alone does not establish true-color support.

Modern form roles include `.fieldLabel`, `.fieldValue`, `.fieldPlaceholder`, `.fieldError`, `.comboArrow`, `.toggleKnob`, `.toggleTrack`, `.sliderFill`, `.sliderHandle`, `.sliderTrack`, `.day`, `.markedDay` and `.today`. Apply state selectors such as `:readOnly`, `:disabled` and `:focus:selected` without changing the layout.

## Modern window and control surfaces

Modern Dark and Modern Light use a distinct title band for active and inactive windows. Their normal titled windows and popups have a one-cell boundary. The original mapped-background separation rule applies to embedded panels and ordinary layout splits. Use the existing frame shape options or explicitly request a frameless panel with the window handle.

The modern menus and status bar distinguish navigation from contextual help. Amber identifies primary commands and preview, green marks committed selection and a violet fill identifies read-only text. Focus, availability and selection also use markers or attributes. Mono and unknown profiles use inverse title, menu and status bands and inverse highlights. ASCII supplies the fallback frame and control characters.

Modern collection surfaces use `.tableHeader`, `.record`, `.optionPreview`, `.treeConnector`, `.scrollTrack`, `.scrollThumb` and `.tab`. Green marks a commitment and amber a preview. The current cell, editor caret, check mark, tree branch and tab brackets remain distinguishable without color. The numeric spinner uses `DECREMENT`, `INCREMENT` and `STEP_UNAVAILABLE` from the glyph catalogue. Its unavailable direction appears as a small circle or an ASCII period. The existing surface separation policy still applies to adjacent panels. Scrollbars share one background across the rail and thumb. Use the thumb glyph and foreground to distinguish position, including when a restricted palette maps two colors to the same value.

## Charts and activity

Modern Dark and Modern Light use `bar` for the primary series, readings and activity peaks, `secondaryBar` for the second series and warnings, and `track` for unfilled spans. `displayLabel` marks captions and gutters. `displayError` marks diagnostics. The four syntax roles distinguish keywords, strings, numbers and comments. The glyph catalogue controls resolution independently of the palette. ASCII and Basic use cell plots and printable animation frames. Legacy keeps its original chart and gauge geometry.
