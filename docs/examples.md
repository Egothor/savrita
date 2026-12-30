# Example and Workbench

These files come directly from the Savrita checkout used to build this guide. Expand an example to read it in context. The generated companion classes appear during compilation. See [development checkout](development-build.md) for local application builds.

## Explore the demonstration

The entry point **Example** starts **Workbench**, a three-pane data explorer that demonstrates shared selection. Choose the controls and layout that fit your own application.

From the Savrita project root, build the example and obtain its runtime classpath. Launch Java directly to keep the terminal attached.

```sh
CP="$(./gradlew -q :terminal:exampleClasspath)"
java -cp "$CP" org.egothor.savrita.example.Example --rgb
```

The default workbench uses Modern Dark. Add `--modern-light` for its light counterpart or `--legacy` for the original presentation. Choose `--rgb` only when the terminal and any intermediary support direct color. Use `--ascii --mono` for the conservative profile. Open **Display → Widget gallery** to explore the controls. Workbench opens WidgetGallery as a window inside this session. Exit via Ctrl+Q and confirm.

## Documents in Workbench

Choose **Display → Documents** to edit a configuration file and follow a log in an isolated directory. Focus the editor and press **F8** or choose **Edit → Markdown preview** to inspect the formatted report. **F1** opens help for the active pane. See [editing and saving](documents.md), [Markdown](markdown.md) and [the report example](rich-example.md). Try [the data workbench](data/workbench.md) for local and loopback HTTP scenarios.

## ReportOptions

A record editor with dependent inputs, a dynamic list of units and a record-level validation rule.

??? example "Show ReportOptions.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/ReportOptions.java"
    ```

## Settings

A custom form with tabs, validation, temporary input and a confirmation callback.

??? example "Show Settings.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/Settings.java"
    ```

## Workbench

The example window tree and its commands, views, resource adapters and shared state.

??? example "Show Workbench.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/Workbench.java"
    ```

## Declared applications

The [counter tutorial](getting-started.md) uses one command. The [listener extension](counter-form.md) observes its outcome. The event-driven report opens a fresh conditional draft on F8. Enabling the limit changes its status message. The canvas example connects a document editor to the file controller and delegates Exit.

??? example "Show ReportDesk.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/ReportDesk.java"
    ```

??? example "Show DocumentDesk.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/DocumentDesk.java"
    ```

## WidgetGallery

Count and Reset share a counter. The archive checkbox and notifications switch use the same `BooleanValue` observer. The spinner and slider report integer changes. Move Volume to update progress and the five gauge styles near the end of the gallery. Editing Token shows only **Token changed**. The file selection status tracks the accepted file.

??? example "Show WidgetGallery.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/WidgetGallery.java"
    ```

## LiveBindingsTest

Integration tests for shared values, periodic callbacks and cleanup when windows close.

??? example "Show LiveBindingsTest.java"

    ```java
    --8<-- "examples/src/test/java/org/egothor/savrita/example/LiveBindingsTest.java"
    ```

## Modern workbench interaction

Start the [workbench](#explore-the-demonstration) with its default Modern Dark presentation or choose `--modern-light`. Alt+Y opens the leading system menu. Choose a theme in Appearance or open Glyph set to change symbols independently. F3 opens the inspector. Navigate its action bar to change the help text. Open About above the inspector, dismiss it and verify restored selection and status. The clock stays at the right edge. The Exit and Close entries ask for confirmation. Start with `--legacy` for the original bar and menu layout.

## Reference form

Start a modern workbench and choose **Display → Reference form**. Enter a recipient. Tab to Delivery and press Down to preview Courier. The status shows the preview while Inbox remains committed. Escape restores the original highlight. Reopen the list and choose Courier with Enter or a click. The address becomes editable.

Choosing **Reference form** again brings the open window to the front with its entries and focus intact. Closing it and choosing the command again starts a fresh form. If the workbench has no room for another form, close a window and retry.

Press Enter with the address empty to see validation, then enter an address and press Enter again. The status reports local validation. The team accepts free text, the optional access key uses confidential input and the switch, spinner and slider update the status. Typing in Access key reports only **Access key changed** in the status bar. The form closes with Ctrl+G. **Display → Report options** opens the generated record editor with dependent units and F8 validation.

??? example "Show ReferenceForm.java"

    ```java
    --8<-- "examples/src/main/java/org/egothor/savrita/example/ReferenceForm.java"
    ```

## Inspect collections in the modern workbench

Move the table highlight with Down, then commit with Enter or click a row. The status shows the preview and then the committed key. F10 opens confirmation when the selection is authorized and current. Dismiss the dialog to restore the previous context. Use Tab to move to the cursor list and drill-down tree. Right descends and Left returns. Only the indexed table shows absolute positions.

In Display, open Editable grid. Space and arrow keys mark a rectangle. Enter begins editing, Enter commits and Escape cancels. Report outline uses a linked vertical bar. Choose file opens a bounded directory listing. The gallery keeps the committed filename when the highlight moves. Settings → Access has a horizontal track. The Text charts strip updates the status as you switch pages. Line and Scatter use Braille dots on detailed profiles. Choose **Alt+Y → Appearance → Basic** to compare the same readings in a cell plot. The trend page identifies imports as A and exports as B. See the [chart gallery](gallery.md#chart-tabs) for units and scales.
