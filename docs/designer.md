# Savrita Theme Designer

Create a portable stylesheet in a standalone Savrita application. Test a focused button, a disabled field and a validation error before you use the theme in another program. The screenshots below are Savrita renderer captures from the candidate Designer.

## Launch the standalone application

Use JDK 25 and an attached UTF-8 xterm-compatible terminal. Build the standalone Designer from the 0.9.4 source checkout or use a matching Designer ZIP if available. The checkout uses its own `VERSION`.

```sh
./gradlew :designer:installDist :designer:distZip
```

The ZIP is under `designer/build/distributions/`. Unpack it and run `bin/savrita-designer` from the extracted directory. Keep its `lib` directory with the launcher. For the installed copy, use the command below. Replace the path with an existing directory you authorize for theme files. The optional language tag defaults to English.

```sh
./designer/build/install/savrita-designer/bin/savrita-designer /absolute/path/to/themes en
```

## Create a theme

![Theme Designer editing a stylesheet with variables, window colors and state rules](assets/presentation/editing.webp)

The initial draft is Modern Dark. F1 starts a fresh draft. F3 opens a `.css` file from the directory grant. The distribution includes `samples/cobalt.css`. Use the document editor for existing rules. F8 opens the role form. Choose a selector, enter two `#RRGGBB` colors, choose bold and underline and press Enter. The form appends a rule. Use the source editor for other supported properties, variables and states.

![The Edit role dialog with the window selector, two color fields and bold and underline options](assets/presentation/role.webp)

For a visible change, select `.window`, set the foreground to `#FFFFFF` and the background to `#25476B`, then choose Apply. Use a state selector such as `.button:focus` to distinguish the current action.

## Check the preview

Tab to the profile field and select true color, indexed or ASCII monochrome. F9 opens a live preview with validation, buttons, selection, progress, table and an additional dialog. Ctrl+G returns to the editor. The preview uses the same rendering path with a restricted profile. The contrast and focus indications are diagnostics. Invalid text leaves the last valid preview available. F10 reverts to the last adopted or saved text after confirmation.

![True color preview of a required field, disabled input, radio group, table and progress bar](assets/presentation/preview-0.webp)

[ANSI 16-color preview](assets/presentation/preview-1.webp) · [ASCII monochrome preview](assets/presentation/preview-2.webp)

## Save and recover

F4 opens Save As. Enter a filename including `.css` and confirm replacement only for an existing target you intend to overwrite. Ctrl+G cancels. The document workflow retains later edits, checks target identity and publishes atomically. **Final target-version validation and atomic replacement are separate operations.** They do not form an atomic compare-and-swap. Coordinate independent external writers to prevent a change between the two operations. If a write is unresolved, use Reconcile write in the Theme menu after the worker finishes. The Designer rereads the destination and checks file identity and bytes against the saved snapshot. An unchanged original leaves the draft unsaved. On conflict, choose Reconcile write again and confirm that you want to keep the draft and leave the file untouched. Use Save As for a new destination. An unreadable file stays unresolved.

The format is the existing self-contained stylesheet grammar, strict UTF-8 without BOM, at most 16,384 bytes. The editor additionally limits lines to 512 and each line to 4096 units. External imports and terminal controls are rejected. The file contains no executable callbacks or glyph and workspace selections. The receiving application supplies its unique catalogue ID and display name.

## Import without recompilation

Build the complete [localized starter](translations.md) once, including its application bundles. Save your draft as `cobalt.css` in the granted directory. Run the existing consumer with that path. The file is read at startup, so a new export only requires restarting the consumer.

```sh
java -cp 'target/counter-1.0.jar:target/lib/*' demo.LocalizedCounter cs-CZ /absolute/path/to/themes/cobalt.css
```

For Gradle, use `java -cp 'build/install/counter/lib/*' demo.LocalizedCounter cs-CZ /absolute/path/to/themes/cobalt.css`. The status shows Imported.

`ThemeCatalogue.withFile` reads once at startup and returns a fresh catalogue. The application selects the entry through `selectTheme`. A malformed file or duplicate ID raises an exception before catalogue installation. Use the previous catalogue if the application chooses to recover.
