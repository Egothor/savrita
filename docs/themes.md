# Themes and display profiles

A theme describes semantic roles. A screen profile describes the available terminal features. Keep these decisions separate so the same view tree can run on a monochrome terminal and a direct-color terminal.

## Compare the workbench

The following frames use the real workbench with the same three data views. The Dark, Light and Retro options come from its Display menu. ASCII changes the character policy while retaining the Dark theme.

=== "Dark"

    ![Dark workbench with an indexed table, cursor list and tree](assets/screens/workbench-dark.webp)

=== "Light"

    ![Light workbench with the same three views](assets/screens/workbench-light.webp)

=== "Retro"

    ![Retro workbench with blue panels and gray menus](assets/screens/workbench-retro.webp)

=== "ASCII"

    ![Dark workbench using ASCII characters](assets/screens/workbench-ascii.webp)

The [gallery](gallery.md) compares individual controls. The workbench also offers a Limited theme for constrained displays. These are sample stylesheets in `Presentation`, not built-in theme names accepted by the core library.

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

Create the title with `Node.leaf("title", Controls.label("Shift handover"))`. A leaf normally uses its ID as a class, so `.title` matches it. The button role belongs to the face. The surrounding action allocation uses `.actions`. A transient state such as `:focus` can change colors and text attributes without moving the widget.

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
