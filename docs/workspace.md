# Choose a desktop workspace

Run [Counter](getting-started.md) in a true-color terminal. Press Alt+Y to open the system menu. Select Workspace, press Right, then choose Solid, Light, Medium or Dark with the arrows and Enter. The radio mark shows the preference. You can also click the heading and choice.

![CounterDesktop, Modern Dark RGB, Workspace open over Note](assets/screens/annotations/workspace-menu.webp)

## Configure the initial choice

In the direct factory before returning the application, or in the annotated controller's startup method, call `app.workspace(Application.Workspace.MEDIUM)`. The same desktop handles both. The selection belongs to this application and survives theme and glyph changes. Each new desktop starts at Light.

| Preference | Modern or Extended glyphs with RGB |
| --- | --- |
| Solid | Plain background |
| Light | Fine ░ texture |
| Medium | Intermediate ▒ texture |
| Dark | Dense ▓ texture |

The renderer blends one eighth of the theme foreground into the background. Custom glyph sets can override the three WORKSPACE roles with accepted single-cell symbols. A space suppresses the pattern. ASCII, Basic, Legacy, monochrome, unknown and indexed profiles, or missing theme colors use a solid fill. The preference remains available through `app.workspace()`. Return to RGB and Modern glyphs to see it again.

The standard desktop alone provides this area. Events, dialogs, canvas and the Workbench data explorer supply their own content. The desktop API rejects calls on other shells.

See <a href="../javadoc/core/org/egothor/savrita/ui/Application.html#workspace(org.egothor.savrita.ui.Application.Workspace)">Application.workspace</a> and [workspace restoration](widgets/workspace.md) for window layouts.

## Observe selection

```java
app.root().own(app.observeWorkspace(change ->
        lastChoice = change.current()));
```

Here `lastChoice` is a controller field of type `Application.Workspace`. The owner-thread callback receives `Application.WorkspaceChange(previous, current, cause)` without replay. Close the subscription early to stop listening or let the root retire it. Menu commands use the same setter. The override IDs are `workspace-solid`, `workspace-light`, `workspace-medium` and `workspace-dark`.

```mermaid
stateDiagram-v2
    [*] --> Selected : Light
    Selected --> Selected : different choice / invalidate workspace and notify
    Selected --> Selected : same choice / no action
    Selected --> Selected : theme or profile change / resolve fill without notification
    Selected --> [*] : disposal
```

## Compare the profiles

CounterDesktop with a Note window, 64 × 16 cells, Light preference.

=== "Modern Dark · RGB"

    ![Fine texture behind Note](assets/screens/annotations/workspace-dark.webp)

=== "Modern Light · RGB"

    ![Light theme with the same preference](assets/screens/annotations/workspace-light.webp)

=== "Retro · RGB"

    ![Custom Retro theme with Modern glyphs](assets/screens/annotations/workspace-retro.webp)

=== "Modern Dark · ASCII and mono"

    ![Plain background under the restricted profile](assets/screens/annotations/workspace-ascii.webp)

CounterDesktop, Modern Dark RGB, with Medium and Solid selected.

![Medium shading](assets/screens/annotations/workspace-medium.webp)
![Solid background](assets/screens/annotations/workspace-solid.webp)
